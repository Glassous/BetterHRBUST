package llm

import (
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"regexp"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
)

// NoticeSystemPrompt 对齐 Web noticeImport.js 与 Android DeepSeekNotices.kt 的结构化通知提取提示词。
const NoticeSystemPrompt = `你是教务调课通知提取器。仅从用户提供的一条教务通知中提取结构化排课变更，只返回严格 JSON 对象（不要输出 Markdown 代码块或额外说明）。
字段说明：
- action: 仅可为 "move"（一次调课或同时间更换教室）、"add"（一次新增补课或实验课）、"cancel"（停课或取消课程）、"multiple"（通知含多项不同排课变更）、"unknown"（纯聊天、信息缺失、日期缺失或相对日期存在歧义）。
- course: 课程名字符串，保留通知原文。
- classes: 适用班级数组（如 ["软件24-3","软件24-4"]），通知未限定班级时为空数组 []。
- source: 仅 action="move" 或 "cancel" 时填写原上课时段对象；action="add" 时省略或为 null。
- target: action="move" 或 "add" 时填写目标上课时段对象。
- room: 调整后或新增课程的教室/地点，未注明时为空字符串 ""。
- reason: 仅当 action 为 "unknown"、"cancel" 或 "multiple" 时简短说明需要用户核对的原因。

source / target 对象字段：
- date: 必须为 ISO 年月日 "YYYY-MM-DD"。必须严格区分「通知发布日期」和「实际调课日期」；若通知使用“本周五”“下周一”等相对表述，仅在基于给出的通知发布日期能唯一确定时换算，存在歧义或缺少具体日期时返回 action="unknown" 并说明原因，绝不可猜测。
- weekday: 仅填写通知原文明确提到的星期（周一=1..周日=7）；原文未写星期时省略。
- unit: "combine"（大节，period 为 1..6）或 "base"（小节，period 为 1..12）。
- period: 节次整数（若原文为连续小节如“第9-10节”可写 unit="combine", period=5 或 unit="base", period=9, span=2）。
- span: 选填，连续小节数（1..4），大节或单小节可省略。
- start / end: 选填，仅当原文明确给出起止时刻时填写 "HH:mm"（如 "18:00"、"19:40"），否则省略。`

// NoticeDraftSlot 表示模型提取的原排课或目标上课时段。
type NoticeDraftSlot struct {
	Date    string `json:"date"`
	Weekday int    `json:"weekday,omitempty"`
	Unit    string `json:"unit,omitempty"`
	Period  int    `json:"period"`
	Span    int    `json:"span,omitempty"`
	Start   string `json:"start,omitempty"`
	End     string `json:"end,omitempty"`
}

// NoticeDraft 表示大模型返回的结构化通知草稿。
type NoticeDraft struct {
	Action  string           `json:"action"`
	Course  string           `json:"course"`
	Classes []string         `json:"classes"`
	Source  *NoticeDraftSlot `json:"source,omitempty"`
	Target  *NoticeDraftSlot `json:"target,omitempty"`
	Room    string           `json:"room"`
	Reason  string           `json:"reason,omitempty"`
}

// NoticeImportRequest 表示一次调课/补课通知提取请求（支持文本与截图 DataURL）。
type NoticeImportRequest struct {
	NoticeText   string                `json:"noticeText"`
	ImageDataURL string                `json:"imageDataUrl,omitempty"`
	PublishDate  string                `json:"publishDate,omitempty"`
	CurrentWeek  int                   `json:"currentWeek,omitempty"`
	RawCells     []model.TimetableCell `json:"rawCells,omitempty"`
	NowMillis    int64                 `json:"nowMillis,omitempty"`
}

// NoticeImportResult 表示校验匹配后可直接写入课表覆写的通知草稿结果。
type NoticeImportResult struct {
	Action     string                           `json:"action"`
	CourseName string                           `json:"courseName"`
	Classes    []string                         `json:"classes"`
	Summary    string                           `json:"summary"`
	Entry      *model.CustomCourseRecord        `json:"entry,omitempty"`
	Record     *model.TimetableRescheduleRecord `json:"record,omitempty"`
	Cancel     *model.CancelledCourseRecord     `json:"cancel,omitempty"`
	Draft      NoticeDraft                      `json:"draft"`
}

var noticeCodeFenceRe = regexp.MustCompile("(?is)```(?:json)?\\s*([\\s\\S]*?)```")

// EncodeImageDataURL 把本地图片字节编码为 OpenAI 多模态接口可识别的 data URL。
func EncodeImageDataURL(mimeType string, raw []byte) string {
	mime := strings.TrimSpace(mimeType)
	if mime == "" {
		mime = "image/png"
	}
	return "data:" + mime + ";base64," + base64.StdEncoding.EncodeToString(raw)
}

// BuildNoticeMessages 构造发送给 OpenAI 兼容接口的调课通知提取消息（支持文本或图片 DataURL）。
func BuildNoticeMessages(req NoticeImportRequest, now time.Time) ([]Message, error) {
	clean := strings.TrimSpace(req.NoticeText)
	imageURL := strings.TrimSpace(req.ImageDataURL)
	if clean == "" && imageURL == "" {
		return nil, errors.New("请粘贴调课/补课通知正文或上传通知截图")
	}
	publishDate := strings.TrimSpace(req.PublishDate)
	if publishDate == "" {
		if now.IsZero() {
			now = time.Now()
		}
		publishDate = now.Format("2006-01-02")
	}
	bodyText := clean
	if bodyText == "" {
		bodyText = "请识别图片中的调课或补课通知。"
	}
	promptText := fmt.Sprintf("通知发布日期：%s\n%s", publishDate, bodyText)

	var userMsg Message
	if imageURL != "" {
		userMsg = Message{
			Role: RoleUser,
			Parts: []ContentPart{
				{Type: "text", Text: promptText},
				{Type: "image_url", ImageURL: &ImageURL{URL: imageURL}},
			},
		}
	} else {
		userMsg = Message{Role: RoleUser, Content: promptText}
	}
	return []Message{
		{Role: RoleSystem, Content: NoticeSystemPrompt},
		userMsg,
	}, nil
}

// ExtractNoticeDraft 从模型回复文本（兼容 ```json 代码块）中提取结构化 NoticeDraft JSON。
func ExtractNoticeDraft(rawContent string) (NoticeDraft, error) {
	text := strings.TrimSpace(rawContent)
	candidate := text
	if m := noticeCodeFenceRe.FindStringSubmatch(text); len(m) == 2 {
		candidate = strings.TrimSpace(m[1])
	}
	start := strings.IndexByte(candidate, '{')
	end := strings.LastIndexByte(candidate, '}')
	if start < 0 || end <= start {
		return NoticeDraft{}, errors.New("模型未返回有效 JSON 对象")
	}
	var draft NoticeDraft
	if err := json.Unmarshal([]byte(candidate[start:end+1]), &draft); err != nil {
		return NoticeDraft{}, fmt.Errorf("模型返回的通知 JSON 解析失败：%w", err)
	}
	if draft.Classes == nil {
		draft.Classes = []string{}
	}
	return draft, nil
}

// DateToWeekDay 根据校历将 YYYY-MM-DD 换算为教学周与星期（1=周一..7=周日）。
func DateToWeekDay(isoDate string, fallbackWeek int) (week int, day int, ok bool) {
	parsed, valid := academic.ParseISODate(strings.TrimSpace(isoDate))
	if !valid {
		return 0, 0, false
	}
	day = parsed.Weekday()
	if sem, found := academic.SemesterOn(parsed); found {
		if start, startOK := academic.ParseISODate(sem.StartDate); startOK {
			diffDays := int(parsed.DayNumber() - start.DayNumber())
			maxWeeks := sem.TeachingWeeks
			if maxWeeks <= 0 {
				maxWeeks = 26
			}
			w := diffDays/7 + 1
			if diffDays < 0 || w < 1 {
				w = 1
			} else if w > maxWeeks {
				w = maxWeeks
			}
			return w, day, true
		}
	}
	if fallbackWeek < 1 {
		fallbackWeek = 1
	}
	return fallbackWeek, day, true
}

// ResolveNoticeDraft 把模型提取的草稿与当前课表对齐，生成可持久化的自定义课程、调课或停课记录。
func ResolveNoticeDraft(
	draft NoticeDraft,
	currentWeek int,
	rawCells []model.TimetableCell,
	nowMillis int64,
) (NoticeImportResult, error) {
	action := strings.TrimSpace(draft.Action)
	if action == "" {
		action = "unknown"
	}
	if action == "unknown" || action == "multiple" {
		msg := strings.TrimSpace(draft.Reason)
		if msg == "" {
			msg = "通知信息不完整或包含多项变更，请补充说明或在 AI 对话中分步处理"
		}
		return NoticeImportResult{}, errors.New(msg)
	}

	courseName := strings.TrimSpace(draft.Course)
	if courseName == "" {
		return NoticeImportResult{}, errors.New("未能识别课程名称")
	}
	if nowMillis <= 0 {
		nowMillis = time.Now().UnixMilli()
	}
	classes := append([]string(nil), draft.Classes...)
	if classes == nil {
		classes = []string{}
	}

	if action == "add" {
		if draft.Target == nil {
			return NoticeImportResult{}, errors.New("未能确定补课/实验课的具体日期")
		}
		tgt := draft.Target
		w, d, ok := DateToWeekDay(tgt.Date, currentWeek)
		if !ok {
			return NoticeImportResult{}, errors.New("未能确定补课/实验课的具体日期")
		}
		unit := "combine"
		if tgt.Unit == "base" {
			unit = "base"
		}
		period := tgt.Period
		if period < 1 {
			period = 1
		}
		span := tgt.Span
		if span < 1 {
			span = 1
		} else if span > 4 {
			span = 4
		}
		timeMode := "slot"
		if strings.TrimSpace(tgt.Start) != "" && strings.TrimSpace(tgt.End) != "" && unit == "base" && span == 1 {
			timeMode = "custom"
		}
		entry := academic.NormalizeCustomCourse(model.CustomCourseRecord{
			CourseName: courseName,
			Category:   "custom",
			Week:       w,
			Day:        d,
			TimeMode:   timeMode,
			SlotType:   unit,
			SlotPeriod: period,
			SlotSpan:   span,
			StartTime:  tgt.Start,
			EndTime:    tgt.End,
			Location:   strings.TrimSpace(draft.Room),
			Note:       "AI 通知导入",
		}, nowMillis)

		locSuffix := ""
		if entry.Location != "" {
			locSuffix = " · " + entry.Location
		}
		return NoticeImportResult{
			Action:     "add",
			CourseName: courseName,
			Classes:    classes,
			Summary:    fmt.Sprintf("第 %d 周 · %s%s", entry.Week, academic.FormatDaySectionLabel(entry.Day, entry.SlotPeriod, entry.SlotType), locSuffix),
			Entry:      &entry,
			Draft:      draft,
		}, nil
	}

	if action != "cancel" && action != "move" {
		return NoticeImportResult{}, fmt.Errorf("暂不支持的操作类型：%s", action)
	}

	if draft.Source == nil {
		return NoticeImportResult{}, errors.New("未能确定原课程日期")
	}
	srcWeek, srcDay, ok := DateToWeekDay(draft.Source.Date, currentWeek)
	if !ok {
		return NoticeImportResult{}, errors.New("未能确定原课程日期")
	}
	srcPeriod := draft.Source.Period
	if srcPeriod < 1 {
		srcPeriod = 1
	}
	srcCombine := srcPeriod
	if draft.Source.Unit == "base" {
		srcCombine = (srcPeriod + 1) / 2
	}

	matchedCell, found := matchNoticeSourceCell(rawCells, courseName, srcWeek, srcDay, srcCombine)
	if !found {
		return NoticeImportResult{}, fmt.Errorf("未在第 %d 周课表中找到「%s」的原排课，无法自动匹配", srcWeek, courseName)
	}

	sourceMatch := academic.BuildSourceMatchFromCell(matchedCell, false)
	if action == "cancel" {
		reason := strings.TrimSpace(draft.Reason)
		if reason == "" {
			reason = "通知停课"
		}
		rec := academic.NormalizeCancelledCourse(model.CancelledCourseRecord{
			Week:        srcWeek,
			SourceMatch: sourceMatch,
			Reason:      reason,
		}, nowMillis)
		return NoticeImportResult{
			Action:     "cancel",
			CourseName: matchedCell.CourseName,
			Classes:    classes,
			Summary:    fmt.Sprintf("第 %d 周 · %s 停课", srcWeek, academic.FormatDaySectionLabel(matchedCell.Day, matchedCell.SectionIndex, "combine")),
			Cancel:     &rec,
			Draft:      draft,
		}, nil
	}

	// action == "move"
	var tgtWeek, tgtDay int
	tgtUnit := "combine"
	tgtPeriod := 1
	if draft.Target != nil {
		// 只改节次或地点时允许沿用原日；明确写了日期却无效时不能这样回退。
		if date := strings.TrimSpace(draft.Target.Date); date != "" {
			tw, td, ok := DateToWeekDay(date, srcWeek)
			if !ok {
				return NoticeImportResult{}, errors.New("调课目标日期无效，请核对通知中的年月日")
			}
			tgtWeek, tgtDay = tw, td
		}
		if draft.Target.Unit == "base" {
			tgtUnit = "base"
		}
		if draft.Target.Period > 0 {
			tgtPeriod = draft.Target.Period
		}
	}
	if tgtWeek == 0 {
		tgtWeek, tgtDay = srcWeek, srcDay
	}

	tgtCombine := tgtPeriod
	tgtBase := (tgtPeriod-1)*2 + 1
	if tgtUnit == "base" {
		tgtBase = tgtPeriod
		tgtCombine = (tgtPeriod + 1) / 2
	}
	room := strings.TrimSpace(draft.Room)
	if room == "" {
		room = strings.TrimSpace(matchedCell.Location)
	}

	rec := academic.NormalizeTimetableReschedule(model.TimetableRescheduleRecord{
		Week:                 srcWeek,
		TargetWeek:           tgtWeek,
		SourceMatch:          sourceMatch,
		TargetDay:            tgtDay,
		TargetSectionMode:    tgtUnit,
		TargetCombineSection: tgtCombine,
		TargetBaseSection:    tgtBase,
		Location:             room,
		Teacher:              strings.TrimSpace(matchedCell.Teacher),
		Note:                 "AI 通知导入",
	}, nowMillis)

	weekLabel := fmt.Sprintf("第 %d 周", rec.Week)
	if rec.TargetWeek != rec.Week {
		weekLabel = fmt.Sprintf("第 %d→%d 周", rec.Week, rec.TargetWeek)
	}
	locSuffix := ""
	if rec.Location != "" {
		locSuffix = " · " + rec.Location
	}
	return NoticeImportResult{
		Action:     "move",
		CourseName: matchedCell.CourseName,
		Classes:    classes,
		Summary:    fmt.Sprintf("%s · 调至 %s%s", weekLabel, academic.FormatDaySectionLabel(rec.TargetDay, tgtPeriod, tgtUnit), locSuffix),
		Record:     &rec,
		Draft:      draft,
	}, nil
}

func matchNoticeSourceCell(
	rawCells []model.TimetableCell,
	courseName string,
	week, day, combineSection int,
) (model.TimetableCell, bool) {
	for _, c := range rawCells {
		if strings.Contains(c.CourseName, courseName) &&
			c.Day == day &&
			c.SectionIndex == combineSection &&
			academic.IsCourseActiveInWeek(c.Weeks, week) {
			return c, true
		}
	}
	for _, c := range rawCells {
		if strings.Contains(c.CourseName, courseName) &&
			academic.IsCourseActiveInWeek(c.Weeks, week) {
			return c, true
		}
	}
	return model.TimetableCell{}, false
}

// ParseNoticeWithAI 调用大模型解析调课/补课通知正文或截图，并生成可确认应用的课表草稿。
func ParseNoticeWithAI(
	ctx context.Context,
	client *Client,
	req NoticeImportRequest,
) (NoticeImportResult, error) {
	if client == nil {
		return NoticeImportResult{}, errors.New("未配置 AI 客户端")
	}
	messages, err := BuildNoticeMessages(req, time.Now())
	if err != nil {
		return NoticeImportResult{}, err
	}
	reqClient := *client
	reqClient.Temperature = 0
	msg, _, err := reqClient.ChatStream(ctx, messages, nil, nil)
	if err != nil {
		return NoticeImportResult{}, err
	}
	draft, err := ExtractNoticeDraft(msg.Content)
	if err != nil {
		return NoticeImportResult{}, err
	}
	return ResolveNoticeDraft(draft, req.CurrentWeek, req.RawCells, req.NowMillis)
}
