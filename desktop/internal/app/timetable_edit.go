package app

import (
	"context"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/llm"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/egoist/mygo"
)

const (
	TimetableAdd    = "add"
	TimetableMove   = "move"
	TimetableCancel = "cancel"
)

type TimetableEditState struct {
	Scope, Account                                                     string
	Open                                                               bool
	Action                                                             string
	Source                                                             model.TimetableCell
	SourceBase                                                         bool
	FirstWeek, LastWeek, TargetWeek, Day, Period, Span, Unit, Category int
	Name, Room, Teacher, Note                                          string
	Error                                                              string
}

type TimetableOverridesState struct {
	Scope  string
	Legacy store.TimetableOverrides
	Open   bool
	Items  store.TimetableOverrides
	Error  string
}

type NoticeState struct {
	Open                    bool
	Text, Date              string
	ImageName, ImageDataURL string
	Picking                 bool
	Error                   string
	Result                  LoadState[llm.NoticeImportResult]
	Account, Scope          string
	Applied                 bool
}

func (s *State) OpenTimetableEdit(action string, cell model.TimetableCell) {
	t := &s.Timetable
	week := t.Week
	t.DetailOpen = false
	draft := TimetableEditState{
		Open: true, Action: action, Source: cell, SourceBase: t.BaseMode,
		Scope: s.Snapshot.VerifiedStudyScopeAt(model.CampusDateString(time.Now())), Account: s.Snapshot.Account(),
		FirstWeek: week, LastWeek: week, TargetWeek: week, Span: 1,
		Day: max(1, cell.Day), Period: max(1, cell.SectionIndex),
		Name: cell.CourseName, Room: cell.Location, Teacher: cell.Teacher,
	}
	if t.BaseMode {
		draft.Unit = 1
	}
	if action == TimetableAdd {
		draft.Day = max(1, t.SelectedDay)
	}
	s.TimetableEdit = draft
}

func (s *State) SaveTimetableEdit() {
	draft := &s.TimetableEdit
	draft.Error = ""
	var updated int
	fail := func(err error) {
		if updated > 0 {
			draft.Error = fmt.Sprintf("已保存 %d 条，剩余记录保存失败：%v", updated, err)
			s.ReloadSnapshot()
		} else {
			draft.Error = err.Error()
		}
	}
	if draft.Account != "" && draft.Account != s.Snapshot.Account() || s.Snapshot.HasKey(model.KeyAcademicTerm) &&
		(draft.Scope == "" || draft.Scope != s.Snapshot.VerifiedStudyScopeAt(model.CampusDateString(time.Now()))) {
		fail(errors.New("账号或学期已变化，请重新打开编辑界面"))
		return
	}
	if s.DisableIO {
		fail(errors.New("当前模式无法写入课表"))
		return
	}
	if draft.FirstWeek < 1 || draft.LastWeek < draft.FirstWeek || draft.LastWeek > 26 {
		fail(errors.New("请检查起止周次"))
		return
	}
	base := draft.Unit == 1
	periods := 6
	mode := "combine"
	if base {
		periods, mode = 12, "base"
	}
	if draft.Action != TimetableCancel && (draft.Day < 1 || draft.Day > 7 || draft.Period < 1 || draft.Period > periods) {
		fail(errors.New("请选择有效的星期和节次"))
		return
	}
	match := academic.BuildSourceMatchFromCell(draft.Source, draft.SourceBase)
	switch draft.Action {
	case TimetableAdd:
		if strings.TrimSpace(draft.Name) == "" {
			fail(errors.New("请输入课程名称"))
			return
		}
		if base && (draft.Span < 1 || draft.Period+draft.Span-1 > periods) {
			fail(errors.New("连续小节数超出当天节次"))
			return
		}
	case TimetableMove:
		if draft.TargetWeek < 1 || draft.TargetWeek+draft.LastWeek-draft.FirstWeek > 26 {
			fail(errors.New("调课目标超出第 1–26 周"))
			return
		}
		if !academic.IsDifferentRescheduleTarget(match, draft.Day, draft.Period, base, draft.FirstWeek, draft.TargetWeek) &&
			strings.TrimSpace(draft.Room) == strings.TrimSpace(draft.Source.Location) {
			fail(errors.New("请更改上课周、星期、节次或教室"))
			return
		}
	case TimetableCancel:
	default:
		fail(errors.New("无效课表操作"))
		return
	}
	category := "custom"
	if draft.Category == 1 {
		category = "lab"
	}

	for week := draft.FirstWeek; week <= draft.LastWeek; week++ {
		if draft.Action != TimetableAdd && !academic.IsCourseActiveInWeek(draft.Source.Weeks, week) {
			continue
		}
		var err error
		switch draft.Action {
		case TimetableAdd:
			_, _, err = s.Writer.UpsertCustomCourse(model.CustomCourseRecord{
				AcademicScope: draft.Scope, CourseName: draft.Name, Category: category, Week: week, Day: draft.Day,
				SlotType: mode, SlotPeriod: draft.Period, SlotSpan: draft.Span,
				Location: draft.Room, Teacher: draft.Teacher, Note: draft.Note,
			})
		case TimetableMove:
			_, _, err = s.Writer.UpsertTimetableReschedule(model.TimetableRescheduleRecord{
				AcademicScope: draft.Scope, Week: week, TargetWeek: draft.TargetWeek + week - draft.FirstWeek, SourceMatch: match,
				TargetDay: draft.Day, TargetSectionMode: mode,
				TargetCombineSection: draft.Period, TargetBaseSection: draft.Period,
				Location: draft.Room, Teacher: draft.Teacher, Note: draft.Note,
			})
		case TimetableCancel:
			_, _, err = s.Writer.AddCancelledCourse(model.CancelledCourseRecord{
				AcademicScope: draft.Scope, Week: week, SourceMatch: match, Reason: draft.Note,
			})
		}
		if err != nil {
			// Keep the draft on the first unwritten week to make retries safe.
			if draft.Action == TimetableMove {
				draft.TargetWeek += week - draft.FirstWeek
			}
			draft.FirstWeek = week
			fail(err)
			return
		}
		updated++
	}
	if updated == 0 {
		fail(errors.New("所选周次没有这门课的原排课"))
		return
	}
	draft.Open = false
	s.ReloadSnapshot()
	s.Toast(fmt.Sprintf("已保存 %d 条课表记录", updated))
}

func (s *State) OpenTimetableOverrides() {
	s.Overrides.Open = true
	s.refreshTimetableOverrides()
}

func (s *State) refreshTimetableOverrides() {
	items, err := s.Writer.LoadTimetableOverrides()
	s.Overrides.Error = ""
	if err != nil {
		s.Overrides.Error = err.Error()
		return
	}
	s.Overrides.Items = items
	s.Overrides.Scope = items.Scope
	s.Overrides.Legacy, err = s.Writer.LoadLegacyTimetableOverrides()
	if err != nil {
		s.Overrides.Error = err.Error()
	}
}

func (s *State) RemoveTimetableOverride(action, id string) {
	if s.DisableIO {
		return
	}
	var removed bool
	var err error
	switch action {
	case TimetableAdd:
		removed, _, err = s.Writer.RemoveCustomCourseScoped(id, s.Overrides.Scope)
	case TimetableMove:
		removed, _, err = s.Writer.RemoveTimetableRescheduleScoped(id, s.Overrides.Scope)
	case TimetableCancel:
		removed, _, err = s.Writer.RemoveCancelledCourseScoped(id, s.Overrides.Scope)
	}
	s.refreshTimetableOverrides()
	if err != nil {
		s.Overrides.Error = err.Error()
		s.Toast("更新课表失败：" + err.Error())
		return
	}
	if removed {
		s.ReloadSnapshot()
		s.Timetable.DetailOpen = false
		s.Toast("已更新课表")
	}
}

func (s *State) AdoptLegacyTimetableOverride(key, id string) {
	if s.DisableIO {
		return
	}
	_, err := s.Writer.AdoptLegacyOverride(key, id, s.Overrides.Legacy.Scope)
	if err != nil {
		s.Overrides.Error = err.Error()
		s.Toast(err.Error())
		return
	}
	s.ReloadSnapshot()
	s.refreshTimetableOverrides()
	s.Toast("已恢复到本学期")
}

func (s *State) PickNoticeImage() {
	draft := &s.NoticeImport
	if draft.Picking || draft.Result.Busy {
		return
	}
	draft.Error = ""
	draft.Picking = true
	options := mygo.OpenDialogOptions{
		Parent: s.Win, Title: "选择通知截图",
		Filters: []mygo.FileFilter{{Name: "截图", Extensions: []string{"png", "jpg", "jpeg", "webp"}}},
	}
	s.runAsync(func() {
		paths, err := s.OpenFile(options)
		var name, data string
		if err == nil && len(paths) != 0 {
			name = filepath.Base(paths[0])
			data, err = noticeImage(paths[0])
		}
		s.Dispatch(func() {
			draft.Picking = false
			if err != nil {
				draft.Error = err.Error()
			} else if name != "" {
				draft.ImageName, draft.ImageDataURL = name, data
				draft.Result = LoadState[llm.NoticeImportResult]{}
			}
		})
	})
}

func noticeImage(path string) (string, error) {
	const maxBytes = 10 << 20
	file, err := os.Open(path)
	if err != nil {
		return "", err
	}
	defer file.Close()
	raw, err := io.ReadAll(io.LimitReader(file, maxBytes+1))
	if err != nil {
		return "", err
	}
	if len(raw) > maxBytes {
		return "", errors.New("截图不能超过 10 MiB")
	}
	switch mime := http.DetectContentType(raw); mime {
	case "image/png", "image/jpeg", "image/webp":
		return llm.EncodeImageDataURL(mime, raw), nil
	default:
		return "", errors.New("请选择 PNG、JPEG 或 WebP 截图")
	}
}

func (s *State) ParseNotice() {
	draft := &s.NoticeImport
	cfg := s.Config
	ok, reason := cfg.Ready(os.Getenv)
	if !ok {
		draft.Error = reason
		return
	}
	if strings.TrimSpace(draft.Text) == "" && draft.ImageDataURL == "" {
		draft.Error = "请输入通知文字或选择截图"
		return
	}
	date := strings.TrimSpace(draft.Date)
	if date == "" {
		date = s.Clock.Today.String()
	} else if _, ok := academic.ParseISODate(date); !ok {
		draft.Error = "通知日期格式应为 YYYY-MM-DD"
		return
	}
	draft.Error, draft.Applied = "", false
	draft.Account = s.Snapshot.Account()
	draft.Scope = s.Snapshot.VerifiedStudyScopeAt(model.CampusDateString(time.Now()))
	week, _ := academic.TeachingWeekOn(s.Clock.Today)
	request := llm.NoticeImportRequest{
		NoticeText: draft.Text, ImageDataURL: draft.ImageDataURL, PublishDate: date,
		CurrentWeek: week, RawCells: academic.NormalizeTimetable(s.Snapshot.Timetable(false)).Cells,
		NowMillis: time.Now().UnixMilli(),
	}
	timeout := time.Duration(cfg.LLM.TimeoutSecond) * time.Second
	client := llm.NewClient(cfg.LLM.BaseURL, cfg.ResolvedAPIKey(os.Getenv), cfg.LLM.Model, cfg.LLM.Temperature, timeout)
	load(s, &draft.Result, timeout, func(ctx context.Context) (llm.NoticeImportResult, error) {
		return llm.ParseNoticeWithAI(ctx, client, request)
	}, nil)
}

func (s *State) ApplyNotice() {
	d := &s.NoticeImport
	if !d.Result.Ready || d.Applied || s.DisableIO {
		return
	}
	if d.Account != s.Snapshot.Account() {
		d.Error = "教务账号已切换，请重新解析通知"
		return
	}
	result := d.Result.Value
	p := query.TimetableProposal{AcademicScope: d.Scope}
	switch {
	case result.Entry != nil:
		p.Type, p.Entries = "add_course", []model.CustomCourseRecord{*result.Entry}
	case result.Record != nil:
		p.Type, p.Record = "move_course", result.Record
	case result.Cancel != nil:
		p.Type, p.Action, p.CancelRecord = "delete_or_restore", "cancel_scheduled", result.Cancel
	default:
		d.Error = "通知没有可应用的课表变更"
		return
	}
	if err := query.ApplyTimetableProposal(&p, s.Snapshot); err != nil {
		d.Error = err.Error()
		return
	}
	d.Applied = true
	s.ReloadSnapshot()
	s.Toast("通知变更已应用到本地课表")
}
