// Package query 把缓存快照转成各命令的输出载荷。
//
// 这是终端界面**唯一**的数据出口：页面渲染、`--json` 输出、LLM 工具调用
// 三处都调用同一批方法，因此三者永远不会给出不一致的数字。
//
// 口径与 `BetterHRBUSTCLI` 对齐：字段名 camelCase、成功 / 失败结构一致、
// 退出码一致。唯一有意的差异是学籍一律打码（CLI 的 summary 会带出原始证件号，
// 那是需要修正的泄露面，不应该被复制）。
package query

import (
	"fmt"
	"math"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

// Clock 是查询用的时间基准。所有涉及"今天""当前周"的判断都走它，
// 便于测试与 `--date` 复现。
type Clock struct {
	Today       academic.Date
	MinuteOfDay int
	Location    *time.Location
}

// SystemClock 返回本机当前时间。
//
// 这是整个程序里唯一读系统时钟的地方（除 doctor 的文件时间外）。
func SystemClock() Clock {
	today, minutes := academic.Now()
	return Clock{Today: today, MinuteOfDay: minutes, Location: time.Local}
}

// At 返回指定日期 00:00 的时钟，用于 `--date`。
func (c Clock) At(date academic.Date) Clock {
	return Clock{Today: date, MinuteOfDay: 0, Location: c.Location}
}

// Service 是查询入口。
type Service struct {
	// Snapshot 是只读缓存快照。
	Snapshot *model.Snapshot
	// Clock 是可注入的时间基准。
	Clock Clock
	// GeneratedAt 是本次输出的生成时刻，写进 envelope。
	GeneratedAt time.Time
	// Version 是本程序版本，写进 status / doctor。
	Version string
}

// New 构造查询服务。
func New(snapshot *model.Snapshot, clock Clock, version string) *Service {
	return &Service{
		Snapshot:    snapshot,
		Clock:       clock,
		GeneratedAt: time.Now(),
		Version:     version,
	}
}

// Readiness 返回当前就绪状态。
func (s *Service) Readiness() store.Readiness { return store.Evaluate(s.Snapshot) }

// Offline 返回是否处于「无登录态、只有本地缓存」的状态。
func (s *Service) Offline() bool { return s.Readiness().Offline }

// LoggedIn 返回是否记录了登录态。
func (s *Service) LoggedIn() bool { return s.Snapshot.LoggedIn() }

// Account 返回账号。
func (s *Service) Account() string { return s.Snapshot.Account() }

// LastSyncText 返回上次同步时间文本。
func (s *Service) LastSyncText() string {
	meta := s.Snapshot.SyncMeta()
	if meta.LastSyncAt > 0 {
		return academic.FormatTimestamp(int64(meta.LastSyncAt), s.location())
	}
	if meta.LastSyncDate != "" {
		return meta.LastSyncDate + "（仅日期）"
	}
	return "未记录"
}

// location 返回时区，缺省用本机时区。
func (s *Service) location() *time.Location {
	if s.Clock.Location != nil {
		return s.Clock.Location
	}
	return time.Local
}

// GeneratedAtText 返回 `2006-01-02 15:04` 形式的生成时刻。
func (s *Service) GeneratedAtText() string {
	return s.GeneratedAt.In(s.location()).Format("2006-01-02 15:04")
}

// Options 是命令参数，与 `BetterHRBUSTCLI` 的选项一一对应。
type Options struct {
	// Week 指定教学周（1..26）。
	Week *int
	// Day 指定星期（1..7）。
	Day *int
	// Today 只看今天剩余的课。
	Today bool
	// SingleDay 只看基准日期当天的课程（CLI `--date` / `--today` 使用）。
	SingleDay bool
	// Base 使用小节课表。
	Base bool
	// IncludeInactive 保留非本周课程。
	IncludeInactive bool
	// IncludeOverrides 保留调出与停课标注，以及本周新建和调入课程。
	IncludeOverrides bool
	// Date 指定基准日期。
	Date *academic.Date
	// Course 课程关键字。
	Course string
	// Year 成绩学年筛选。
	Year string
	// Term 成绩学期筛选。
	Term string
	// Property 选课属性筛选。
	Property *academic.Property
	// Failed 只看挂科。
	Failed bool
	// Merged 输出去重合并后的课程清单。
	Merged bool
	// Days 考试窗口天数。
	Days *int
	// All 考试返回全部。
	All bool
	// Limit 限制条数。
	Limit *int
	// Query 公告 / 课程名录关键字。
	Query string
	// Group 培养方案课组关键字。
	Group string
	// Strict 检查严格模式。
	Strict bool
}

// Validate 校验参数范围，返回可直接展示的中文错误。
func (o Options) Validate() error {
	if o.Week != nil && (*o.Week < 1 || *o.Week > 26) {
		return fmt.Errorf("--week 取值范围为 1..26")
	}
	if o.Day != nil && (*o.Day < 1 || *o.Day > 7) {
		return fmt.Errorf("--day 取值范围为 1..7")
	}
	if o.Days != nil && (*o.Days < 1 || *o.Days > 3650) {
		return fmt.Errorf("--days 取值范围为 1..3650")
	}
	if o.Limit != nil && *o.Limit < 1 {
		return fmt.Errorf("--limit 必须大于 0")
	}
	return nil
}

// anchor 返回本次查询的基准日期，以及它是否就是「今天」。
//
// `--date` 把基准日挪到指定日期；此时不再裁剪已下课的课程
// （指定日期查询的是「那一天有什么课」，不是「还剩下什么课」）。
func (s *Service) anchor(options Options) (academic.Date, bool) {
	if options.Date != nil {
		return *options.Date, options.Date.DayNumber() == s.Clock.Today.DayNumber()
	}
	return s.Clock.Today, true
}

// dayCourses 返回某天的课程（默认大节且不按课程筛选）。
func (s *Service) dayCourses(date academic.Date, dropEnded bool) []model.TimetableCell {
	week, ok := academic.TeachingWeekOn(date)
	if !ok {
		return nil
	}
	return s.dayCoursesInWeek(date, week, false, dropEnded, "")
}

// dayCoursesInWeek 返回指定日期与教学周的课程，支持大小节、已下课过滤与课程关键字筛选。
func (s *Service) dayCoursesInWeek(date academic.Date, week int, base bool, dropEnded bool, courseKeyword string) []model.TimetableCell {
	if week <= 0 {
		return nil
	}
	weekday := date.Weekday()
	minutes := 0
	if dropEnded {
		minutes = s.Clock.MinuteOfDay
	}
	keyword := strings.TrimSpace(courseKeyword)

	cells := make([]model.TimetableCell, 0, 8)
	table := academic.NormalizeTimetable(s.Snapshot.Timetable(base))
	effectiveCells := academic.BuildEffectiveTimetableCells(
		table.Cells,
		week,
		base,
		s.Snapshot.Reschedules(),
		s.Snapshot.CustomCourses(),
		s.Snapshot.CancelledCourses(),
	)
	for _, cell := range effectiveCells {
		if cell.IsMovedOut || cell.IsCancelled || cell.Day != weekday || !academic.IsCourseActiveInWeek(cell.Weeks, week) {
			continue
		}
		if keyword != "" && !containsFold(cell.CourseName, keyword) && !containsFold(cell.CourseID, keyword) {
			continue
		}
		if dropEnded && !base && academic.HasCombineSlotEnded(cell.SectionIndex, minutes) {
			continue
		}
		cells = append(cells, cell)
	}
	sortBySection(cells)
	return cells
}

// examStatus 返回考试的相对状态。
//
// 基准日是**本次查询的锚点**而不是系统当前日期：`--date` 把基准挪到
// 2026-11-13 时，倒计时也必须相对那天计算，否则脚本拿到的数字是错的。
func (s *Service) examStatus(parsed academic.ExamTime, ok bool, today academic.Date) string {
	if !ok {
		return "时间未知"
	}
	days := parsed.Date.DayNumber() - today.DayNumber()
	switch {
	case days < 0:
		return "已结束"
	case days == 0:
		return "今日考试"
	default:
		return fmt.Sprintf("%d 天后", days)
	}
}

// recentExams 返回近期考试：未来全部 + 过去 days 天，按时间升序。
//
// 时间无法解析的记录一并返回——宁可显示「时间未知」也不隐藏。
func (s *Service) recentExams(today academic.Date, days int) []ExamWithStatus {
	todayNumber := today.DayNumber()
	window := int64(days)

	type entry struct {
		item   model.ExamRecord
		parsed academic.ExamTime
		ok     bool
		order  int64
	}
	entries := make([]entry, 0, len(s.Snapshot.Exams()))
	for _, exam := range s.Snapshot.Exams() {
		parsed, ok := academic.ParseExamTime(exam.Time)
		if exam.Time != "" {
			if ok && parsed.Date.DayNumber() < todayNumber-window {
				continue
			}
		}
		order := int64(1<<62 - 1)
		if ok {
			order = parsed.Date.DayNumber()
		}
		entries = append(entries, entry{item: exam, parsed: parsed, ok: ok, order: order})
	}
	sortEntries(entries, func(left, right entry) bool { return left.order < right.order })

	out := make([]ExamWithStatus, 0, len(entries))
	for _, item := range entries {
		out = append(out, ExamWithStatus{
			Exam:   item.item,
			Status: s.examStatus(item.parsed, item.ok, today),
		})
	}
	return out
}

// allExams 返回全部考试，按考试日期倒序（越新越靠上，时间未知的排在最后）。
// 倒计时相对 `today` 计算。
func (s *Service) allExams(today academic.Date) []ExamWithStatus {
	type entry struct {
		item   model.ExamRecord
		parsed academic.ExamTime
		ok     bool
		order  int64
	}
	entries := make([]entry, 0, len(s.Snapshot.Exams()))
	for _, exam := range s.Snapshot.Exams() {
		parsed, ok := academic.ParseExamTime(exam.Time)
		order := int64(-1 << 62)
		if ok {
			order = parsed.Date.DayNumber()
		}
		entries = append(entries, entry{item: exam, parsed: parsed, ok: ok, order: order})
	}
	sortEntries(entries, func(left, right entry) bool {
		if left.order == right.order {
			return left.item.Time > right.item.Time
		}
		return left.order > right.order
	})

	out := make([]ExamWithStatus, 0, len(entries))
	for _, item := range entries {
		out = append(out, ExamWithStatus{
			Exam:   item.item,
			Status: s.examStatus(item.parsed, item.ok, today),
		})
	}
	return out
}

// sortBySection 按大节序号升序排列。
func sortBySection(cells []model.TimetableCell) {
	for outer := 1; outer < len(cells); outer++ {
		for inner := outer; inner > 0 && cells[inner].SectionIndex < cells[inner-1].SectionIndex; inner-- {
			cells[inner], cells[inner-1] = cells[inner-1], cells[inner]
		}
	}
}

// sortEntries 是泛型插入排序，输入规模很小（考试最多几十条）。
func sortEntries[T any](items []T, less func(T, T) bool) {
	for outer := 1; outer < len(items); outer++ {
		for inner := outer; inner > 0 && less(items[inner], items[inner-1]); inner-- {
			items[inner], items[inner-1] = items[inner-1], items[inner]
		}
	}
}

// FestivalTheme 描述单个节日彩蛋的日期匹配规则与展示文案。
type FestivalTheme struct {
	ID       string
	Title    string
	Subtitle string
	Badge    string
	Match    func(academic.Date) bool
}

func fixedDateMatch(month, day int) func(academic.Date) bool {
	return func(d academic.Date) bool {
		return d.Month == month && d.Day == day
	}
}

// easterSunday 计算公历 year 年的复活节主日（Meeus/Jones/Butcher 算法）。
func easterSunday(year int) (month, day int) {
	a := year % 19
	b := year / 100
	c := year % 100
	d := b / 4
	e := b % 4
	f := (b + 8) / 25
	g := (b - f + 1) / 3
	h := (19*a + b - d - g + 15) % 30
	i := c / 4
	k := c % 4
	l := (32 + 2*e + 2*i - h - k) % 7
	m := (a + 11*h + 22*l) / 451
	n := h + l - 7*m + 114
	return n / 31, (n % 31) + 1
}

// 1900-2100 年农历压缩表：bit 0..3 为闰月（0 表示无闰月），bit 4..15 为 12..1 月大小月，bit 16 为闰月大小月。
var lunarInfo = [201]uint32{
	0x04bd8, 0x04ae0, 0x0a570, 0x054d5, 0x0d260, 0x0d950, 0x16554, 0x056a0, 0x09ad0, 0x055d2,
	0x04ae0, 0x0a5b6, 0x0a4d0, 0x0d250, 0x1d255, 0x0b540, 0x0d6a0, 0x0ada2, 0x095b0, 0x14977,
	0x04970, 0x0a4b0, 0x0b4b5, 0x06a50, 0x06d40, 0x1ab54, 0x02b60, 0x09570, 0x052f2, 0x04970,
	0x06566, 0x0d4a0, 0x0ea50, 0x16a95, 0x05ad0, 0x02b60, 0x186e3, 0x092e0, 0x1c8d7, 0x0c950,
	0x0d4a0, 0x1d8a6, 0x0b550, 0x056a0, 0x1a5b4, 0x025d0, 0x092d0, 0x0d2b2, 0x0a950, 0x0b557,
	0x06ca0, 0x0b550, 0x15355, 0x04da0, 0x0a5b0, 0x14573, 0x052b0, 0x0a9a8, 0x0e950, 0x06aa0,
	0x0aea6, 0x0ab50, 0x04b60, 0x0aae4, 0x0a570, 0x05260, 0x0f263, 0x0d950, 0x05b57, 0x056a0,
	0x096d0, 0x04dd5, 0x04ad0, 0x0a4d0, 0x0d4d4, 0x0d250, 0x0d558, 0x0b540, 0x0b6a0, 0x195a6,
	0x095b0, 0x049b0, 0x0a974, 0x0a4b0, 0x0b27a, 0x06a50, 0x06d40, 0x0af46, 0x0ab60, 0x09570,
	0x04af5, 0x04970, 0x064b0, 0x074a3, 0x0ea50, 0x06b58, 0x05ac0, 0x0ab60, 0x096d5, 0x092e0,
	0x0c960, 0x0d954, 0x0d4a0, 0x0da50, 0x07552, 0x056a0, 0x0abb7, 0x025d0, 0x092d0, 0x0cab5,
	0x0a950, 0x0b4a0, 0x0baa4, 0x0ad50, 0x055d9, 0x04ba0, 0x0a5b0, 0x15176, 0x052b0, 0x0a930,
	0x07954, 0x06aa0, 0x0ad50, 0x05b52, 0x04b60, 0x0a6e6, 0x0a4e0, 0x0d260, 0x0ea65, 0x0d530,
	0x05aa0, 0x076a3, 0x096d0, 0x04afb, 0x04ad0, 0x0a4d0, 0x1d0b6, 0x0d250, 0x0d520, 0x0dd45,
	0x0b5a0, 0x056d0, 0x055b2, 0x049b0, 0x0a577, 0x0a4b0, 0x0aa50, 0x1b255, 0x06d20, 0x0ada0,
	0x14b63, 0x09370, 0x049f8, 0x04970, 0x064b0, 0x168a6, 0x0ea50, 0x06b20, 0x1a6c4, 0x0aae0,
	0x092e0, 0x0d2e3, 0x0c960, 0x0d557, 0x0d4a0, 0x0da50, 0x05d55, 0x056a0, 0x0a6d0, 0x055d4,
	0x052d0, 0x0a9b8, 0x0a950, 0x0b4a0, 0x0b6a6, 0x0ad50, 0x055a0, 0x0aba4, 0x0a5b0, 0x052b0,
	0x0b273, 0x06930, 0x07337, 0x06aa0, 0x0ad50, 0x14b55, 0x04b60, 0x0a570, 0x054e4, 0x0d260,
	0x0e968, 0x0d520, 0x0daa0, 0x16aa6, 0x056d0, 0x04ae0, 0x0a9d4, 0x0a4d0, 0x0d150, 0x0f252,
	0x0d520,
}

func lunarYearDays(year int) int {
	info := lunarInfo[year-1900]
	sum := 348
	for m := 1; m <= 12; m++ {
		if info&(1<<(16-m)) != 0 {
			sum++
		}
	}
	if info&0xf != 0 {
		if info&0x10000 != 0 {
			sum += 30
		} else {
			sum += 29
		}
	}
	return sum
}

// lunarToSolar 将 1900-2100 年范围内的非闰农历月日换算为公历日期。
func lunarToSolar(lunarYear, lunarMonth, lunarDay int) (academic.Date, bool) {
	if lunarYear < 1900 || lunarYear > 2100 || lunarMonth < 1 || lunarMonth > 12 {
		return academic.Date{}, false
	}
	offset := 0
	for y := 1900; y < lunarYear; y++ {
		offset += lunarYearDays(y)
	}
	info := lunarInfo[lunarYear-1900]
	leap := int(info & 0xf)
	for m := 1; m < lunarMonth; m++ {
		if info&(1<<(16-m)) != 0 {
			offset += 30
		} else {
			offset += 29
		}
		if leap > 0 && m == leap {
			if info&0x10000 != 0 {
				offset += 30
			} else {
				offset += 29
			}
		}
	}
	offset += lunarDay - 1
	return academic.Date{Year: 1900, Month: 1, Day: 31}.AddDays(offset), true
}

func lunarDateMatch(lunarMonth, lunarDay int) func(academic.Date) bool {
	return func(d academic.Date) bool {
		target, ok := lunarToSolar(d.Year, lunarMonth, lunarDay)
		return ok && target == d
	}
}

func thanksgivingDay(year int) int {
	nov1 := academic.Date{Year: year, Month: 11, Day: 1}
	return 22 + ((4 - nov1.Weekday() + 7) % 7)
}

// setsubunDate 计算公历 year 年日本节分日期（日本标准时 UTC+9 立春前一日）。
func setsubunDate(year int) academic.Date {
	jd := 2440587.5 + float64(academic.Date{Year: year, Month: 2, Day: 1}.DayNumber())
	for i := 0; i < 12; i++ {
		t := (jd - 2451545.0) / 36525.0
		l0 := math.Mod(280.46646+36000.76983*t+0.0003032*t*t, 360.0)
		m := (357.52911 + 35999.05029*t - 0.0001537*t*t) * math.Pi / 180.0
		c := (1.914602-0.004817*t-0.000014*t*t)*math.Sin(m) +
			(0.019993-0.000101*t)*math.Sin(2*m) +
			0.000289*math.Sin(3*m)
		omega := (125.04 - 1934.136*t) * math.Pi / 180.0
		lon := l0 + c - 0.00569 - 0.00478*math.Sin(omega)
		diff := math.Mod(315.0-lon, 360.0)
		if diff > 180.0 {
			diff -= 360.0
		} else if diff < -180.0 {
			diff += 360.0
		}
		jd += diff / 0.9856
	}
	jstDayNum := int64(math.Floor((jd + 9.0/24.0) - 2440587.5))
	return academic.FromDayNumber(jstDayNum - 1)
}

// yiPengDate 计算公历 year 年泰国天灯节/水灯节日期（泰历十二月十五满月夜，UTC+7 减 6 小时对齐传统夜算日）。
func yiPengDate(year int) academic.Date {
	k0 := math.Round((float64(year) + 10.6/12.0 - 2000.0) * 12.3685)
	for dk := -1; dk <= 1; dk++ {
		k := k0 + float64(dk) + 0.5
		t := k / 1236.85
		jde := 2451550.09766 + 29.530588861*k + 0.00015437*t*t - 0.000000150*t*t*t
		m := (2.5534 + 29.10535670*k - 0.0000014*t*t) * math.Pi / 180.0
		mp := (201.5643 + 385.81693528*k + 0.0107582*t*t) * math.Pi / 180.0
		f := (160.7108 + 390.67050284*k - 0.0016118*t*t) * math.Pi / 180.0
		jde += -0.40614*math.Sin(mp) + 0.17302*math.Sin(m) + 0.01614*math.Sin(2*mp) +
			0.01043*math.Sin(2*f) + 0.00734*math.Sin(mp-m) - 0.00515*math.Sin(mp+m)
		dayNum := int64(math.Floor((jde + 1.0/24.0) - 2440587.5))
		d := academic.FromDayNumber(dayNum)
		if d.Year == year && d.Month == 11 {
			return d
		}
	}
	return academic.Date{}
}

var festivalThemes = []FestivalTheme{
	{
		ID:       "new_year",
		Title:    "元旦快乐",
		Subtitle: "新年伊始，万事胜意，祝你元旦快乐！",
		Badge:    "元旦彩蛋",
		Match:    fixedDateMatch(1, 1),
	},
	{
		ID:       "chuxi",
		Title:    "除夕快乐",
		Subtitle: "辞旧迎新，阖家团圆，祝你除夕夜平安顺遂！",
		Badge:    "除夕彩蛋",
		Match: func(d academic.Date) bool {
			cny, ok := lunarToSolar(d.Year, 1, 1)
			return ok && cny.AddDays(-1) == d
		},
	},
	{
		ID:       "spring_festival",
		Title:    "春节快乐",
		Subtitle: "岁岁常欢愉，年年皆胜意，祝你新春快乐！",
		Badge:    "春节彩蛋",
		Match:    lunarDateMatch(1, 1),
	},
	{
		ID:       "setsubun",
		Title:    "节分快乐",
		Subtitle: "福气临门，驱邪纳吉，祝你节分迎春顺遂！",
		Badge:    "节分彩蛋",
		Match: func(d academic.Date) bool {
			return setsubunDate(d.Year) == d
		},
	},
	{
		ID:       "lantern_festival",
		Title:    "元宵节快乐",
		Subtitle: "花好月圆，灯火可亲，祝你元宵节快乐！",
		Badge:    "元宵彩蛋",
		Match:    lunarDateMatch(1, 15),
	},
	{
		ID:       "easter",
		Title:    "复活节快乐",
		Subtitle: "春意盎然，愿惊喜与好运常伴！",
		Badge:    "复活节彩蛋",
		Match: func(d academic.Date) bool {
			m, day := easterSunday(d.Year)
			return d.Month == m && d.Day == day
		},
	},
	{
		ID:       "dragon_boat",
		Title:    "端午安康",
		Subtitle: "粽香飘溢，龙舟竞渡，祝你端午安康顺遂！",
		Badge:    "端午彩蛋",
		Match:    lunarDateMatch(5, 5),
	},
	{
		ID:       "mid_autumn",
		Title:    "中秋快乐",
		Subtitle: "但愿人长久，千里共婵娟，祝你中秋快乐！",
		Badge:    "中秋彩蛋",
		Match:    lunarDateMatch(8, 15),
	},
	{
		ID:       "halloween",
		Title:    "万圣节快乐",
		Subtitle: "不给糖就捣蛋，祝你今晚开心！",
		Badge:    "万圣节彩蛋",
		Match:    fixedDateMatch(10, 31),
	},
	{
		ID:       "yi_peng",
		Title:    "天灯节快乐",
		Subtitle: "万盏天灯祈愿，水灯随波照夜，祝你岁岁平安！",
		Badge:    "天灯节彩蛋",
		Match: func(d academic.Date) bool {
			return yiPengDate(d.Year) == d
		},
	},
	{
		ID:       "thanksgiving",
		Title:    "感恩节快乐",
		Subtitle: "心怀感恩，岁岁温暖，祝你感恩节快乐！",
		Badge:    "感恩节彩蛋",
		Match: func(d academic.Date) bool {
			return d.Month == 11 && d.Day == thanksgivingDay(d.Year)
		},
	},
	{
		ID:       "christmas_eve",
		Title:    "平安夜快乐",
		Subtitle: "岁岁平安，夜夜好梦，祝你平安夜快乐！",
		Badge:    "平安夜彩蛋",
		Match:    fixedDateMatch(12, 24),
	},
	{
		ID:       "christmas",
		Title:    "圣诞快乐",
		Subtitle: "愿冬日暖意与好运常伴，祝你圣诞快乐！",
		Badge:    "圣诞彩蛋",
		Match:    fixedDateMatch(12, 25),
	},
}

// ActiveFestivalOn 返回指定日期命中的节日彩蛋 ID（未命中返回空字符串）。
func ActiveFestivalOn(today academic.Date) string {
	for _, f := range festivalThemes {
		if f.Match != nil && f.Match(today) {
			return f.ID
		}
	}
	return ""
}

// FestivalThemeByID 根据节日 ID 查询主题元数据。
func FestivalThemeByID(id string) (FestivalTheme, bool) {
	for _, f := range festivalThemes {
		if f.ID == id {
			return f, true
		}
	}
	return FestivalTheme{}, false
}

// ScheduleAdvanceStatus 描述今天/本周/本学期课程是否已全部结束及自动切至下一天/下周的目标。
type ScheduleAdvanceStatus struct {
	TodayFinished           bool
	WeekFinished            bool
	SemesterCoursesFinished bool
	HasUpcomingExams        bool
	HolidaySeason           string
	ActiveFestival          string
	NextDay                 academic.Date
	NextDayWeek             int
	HasNextDayWeek          bool
	NextDayCourses          []model.TimetableCell
	NextWeek                int
	HasNextWeek             bool
}

// ScheduleAdvance 计算今天、本周与本学期的课程结束状态及推荐的下一天/下周目标。
func (s *Service) ScheduleAdvance(today academic.Date, minuteOfDay int) ScheduleAdvanceStatus {
	season := holidaySeasonOf(today)
	festival := ActiveFestivalOn(today)
	hasExams := s.hasUpcomingExamsAt(today, minuteOfDay)
	curWeek, hasWeek := academic.TeachingWeekOn(today)
	if !hasWeek {
		return ScheduleAdvanceStatus{
			TodayFinished:           true,
			WeekFinished:            true,
			SemesterCoursesFinished: true,
			HasUpcomingExams:        hasExams,
			HolidaySeason:           season,
			ActiveFestival:          festival,
			NextDay:                 today.AddDays(1),
		}
	}

	todayCourses := s.dayCoursesInWeek(today, curWeek, false, false, "")
	todayRemaining := 0
	for _, cell := range todayCourses {
		if !hasCellEndedAt(cell, minuteOfDay) {
			todayRemaining++
		}
	}
	todayFinished := todayRemaining == 0

	weekFinished := todayFinished && !s.hasCoursesInWeekAfterDay(curWeek, today.Weekday())
	totalWeeks := academic.TeachingWeeks(today)
	if totalWeeks < curWeek {
		totalWeeks = curWeek
	}
	semesterFinished := weekFinished && !s.hasCoursesInWeeksRange(curWeek+1, totalWeeks)

	nextDay := today.AddDays(1)
	nextDayWeek, hasNextDayWeek := academic.TeachingWeekOn(nextDay)
	var nextDayCourses []model.TimetableCell
	if hasNextDayWeek {
		nextDayCourses = s.dayCoursesInWeek(nextDay, nextDayWeek, false, false, "")
	}

	nextWeek := curWeek + 1
	hasNextWeek := nextWeek <= totalWeeks && !semesterFinished

	return ScheduleAdvanceStatus{
		TodayFinished:           todayFinished,
		WeekFinished:            weekFinished,
		SemesterCoursesFinished: semesterFinished,
		HasUpcomingExams:        hasExams,
		HolidaySeason:           season,
		ActiveFestival:          festival,
		NextDay:                 nextDay,
		NextDayWeek:             nextDayWeek,
		HasNextDayWeek:          hasNextDayWeek,
		NextDayCourses:          nextDayCourses,
		NextWeek:                nextWeek,
		HasNextWeek:             hasNextWeek,
	}
}

func holidaySeasonOf(today academic.Date) string {
	if sem, ok := academic.SemesterOn(today); ok {
		if strings.Contains(sem.Label, "秋") {
			return "winter"
		}
		if strings.Contains(sem.Label, "春") {
			return "summer"
		}
	}
	if today.Month >= 11 || today.Month <= 3 {
		return "winter"
	}
	return "summer"
}

func (s *Service) hasUpcomingExamsAt(today academic.Date, minuteOfDay int) bool {
	todayNum := today.DayNumber()
	for _, exam := range s.Snapshot.Exams() {
		parsed, ok := academic.ParseExamTime(exam.Time)
		if !ok {
			if strings.TrimSpace(exam.Time) == "" {
				return true
			}
			continue
		}
		days := parsed.Date.DayNumber() - todayNum
		if days > 0 {
			return true
		}
		if days == 0 {
			if !parsed.HasEnd || parsed.EndHour*60+parsed.EndMinute >= minuteOfDay {
				return true
			}
		}
	}
	return false
}

func (s *Service) hasCoursesInWeekAfterDay(week int, afterDay int) bool {
	if week <= 0 || afterDay >= 7 {
		return false
	}
	table := academic.NormalizeTimetable(s.Snapshot.Timetable(false))
	effectiveCells := academic.BuildEffectiveTimetableCells(
		table.Cells,
		week,
		false,
		s.Snapshot.Reschedules(),
		s.Snapshot.CustomCourses(),
		s.Snapshot.CancelledCourses(),
	)
	for _, cell := range effectiveCells {
		if cell.IsMovedOut || cell.IsCancelled || cell.Day <= afterDay {
			continue
		}
		if academic.IsCourseActiveInWeek(cell.Weeks, week) {
			return true
		}
	}
	return false
}

func (s *Service) hasCoursesInWeeksRange(startWeek, endWeek int) bool {
	if startWeek > endWeek {
		return false
	}
	table := academic.NormalizeTimetable(s.Snapshot.Timetable(false))
	reschedules := s.Snapshot.Reschedules()
	customCourses := s.Snapshot.CustomCourses()
	cancelled := s.Snapshot.CancelledCourses()
	for week := startWeek; week <= endWeek; week++ {
		effectiveCells := academic.BuildEffectiveTimetableCells(
			table.Cells,
			week,
			false,
			reschedules,
			customCourses,
			cancelled,
		)
		for _, cell := range effectiveCells {
			if !cell.IsMovedOut && !cell.IsCancelled && academic.IsCourseActiveInWeek(cell.Weeks, week) {
				return true
			}
		}
	}
	return false
}

func hasCellEndedAt(cell model.TimetableCell, minuteOfDay int) bool {
	if text := strings.TrimSpace(cell.CustomTime); text != "" {
		if idx := strings.LastIndex(text, "-"); idx >= 0 {
			endPart := strings.TrimSpace(text[idx+1:])
			if parts := strings.SplitN(endPart, ":", 2); len(parts) == 2 {
				var h, m int
				if _, err := fmt.Sscanf(endPart, "%d:%d", &h, &m); err == nil && h >= 0 && h <= 23 && m >= 0 && m <= 59 {
					return minuteOfDay >= h*60+m
				}
			}
		}
	}
	return academic.HasCombineSlotEnded(cell.SectionIndex, minuteOfDay)
}
