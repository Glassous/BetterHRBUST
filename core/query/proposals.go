package query

import (
	"fmt"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

// TimetableProposal 是 AI 生成的课表变更提案，需用户确认后写入 storage.json。
type TimetableProposal struct {
	AcademicScope string                           `json:"academicScope,omitempty"`
	ID            string                           `json:"id"`
	Type          string                           `json:"type"` // add_course | move_course | delete_or_restore
	Action        string                           `json:"action,omitempty"`
	Status        string                           `json:"status"` // pending | applied | cancelled
	Title         string                           `json:"title"`
	Summary       string                           `json:"summary"`
	Entries       []model.CustomCourseRecord       `json:"entries,omitempty"`
	Record        *model.TimetableRescheduleRecord `json:"record,omitempty"`
	CancelRecord  *model.CancelledCourseRecord     `json:"cancelRecord,omitempty"`
	TargetID      string                           `json:"targetId,omitempty"`
}

func (s *Service) proposeAddCourse(args map[string]any) (ToolResult, error) {
	courseName := strings.TrimSpace(strArg(args, "course_name"))
	if courseName == "" {
		return ToolResult{}, fmt.Errorf("请提供课程名称 course_name")
	}
	today, _ := s.anchor(Options{})
	curWeek, hasWeek := academic.TeachingWeekOn(today)
	if !hasWeek || curWeek <= 0 {
		curWeek = 1
	}

	week := curWeek
	day := 1
	if dateStr := strings.TrimSpace(strArg(args, "date")); dateStr != "" {
		if parsed, ok := parseISODate(dateStr); ok {
			if w, wok := academic.TeachingWeekOn(parsed); wok {
				week = w
			}
			day = parsed.Weekday()
		}
	}
	if w, ok := intArg(args, "week"); ok && w >= 1 && w <= 26 {
		week = w
	}
	if d, ok := intArg(args, "day"); ok && d >= 1 && d <= 7 {
		day = d
	}

	weeks := []int{week}
	if rawWeeks, ok := args["weeks"].([]any); ok && len(rawWeeks) > 0 {
		weeks = weeks[:0]
		for _, rw := range rawWeeks {
			if f, ok := rw.(float64); ok {
				wi := int(f)
				if wi >= 1 && wi <= 26 {
					weeks = append(weeks, wi)
				}
			}
		}
		if len(weeks) == 0 {
			weeks = []int{week}
		}
	}

	timeMode := "slot"
	slotType := "combine"
	slotPeriod := 1
	slotSpan := 1
	startTime := strings.TrimSpace(strArg(args, "start_time"))
	endTime := strings.TrimSpace(strArg(args, "end_time"))

	if cs, ok := intArg(args, "combine_section"); ok && cs >= 1 && cs <= 6 {
		slotType = "combine"
		slotPeriod = cs
	} else if bs, ok := intArg(args, "base_section"); ok && bs >= 1 && bs <= 12 {
		span := 2
		if sp, ok2 := intArg(args, "base_span"); ok2 && sp >= 1 && sp <= 4 {
			span = sp
		}
		if bs%2 == 1 && span == 2 {
			slotType = "combine"
			slotPeriod = (bs + 1) / 2
		} else {
			slotType = "base"
			slotPeriod = bs
			slotSpan = span
		}
	} else if startTime != "" && endTime != "" {
		timeMode = "custom"
	}

	category := "custom"
	if strings.TrimSpace(strArg(args, "category")) == "lab" {
		category = "lab"
	}
	location := strings.TrimSpace(strArg(args, "location"))
	teacher := strings.TrimSpace(strArg(args, "teacher"))
	note := strings.TrimSpace(strArg(args, "note"))
	now := time.Now().UnixMilli()

	entries := make([]model.CustomCourseRecord, 0, len(weeks))
	for _, w := range weeks {
		entries = append(entries, model.CustomCourseRecord{
			ID:         academic.NewOverrideID("custom"),
			Kind:       "custom",
			Category:   category,
			CourseName: courseName,
			Location:   location,
			Teacher:    teacher,
			Week:       w,
			Day:        day,
			TimeMode:   timeMode,
			SlotType:   slotType,
			SlotPeriod: slotPeriod,
			SlotSpan:   slotSpan,
			StartTime:  startTime,
			EndTime:    endTime,
			Note:       note,
			CreatedAt:  now,
			UpdatedAt:  now,
		})
	}

	unitLabel := "大节"
	if slotType == "base" {
		unitLabel = "节"
	}
	summary := fmt.Sprintf("第 %d 周 · %s 第 %d %s", entries[0].Week, WeekdayNames[day], slotPeriod, unitLabel)
	if location != "" {
		summary += " · " + location
	}
	proposal := TimetableProposal{
		AcademicScope: s.Snapshot.VerifiedStudyScopeAt(s.Clock.Today.String()),
		ID:            academic.NewOverrideID("prop_add"),
		Type:          "add_course",
		Status:        "pending",
		Title:         "新增课程：" + courseName,
		Summary:       summary,
		Entries:       entries,
	}
	return s.wrap(map[string]any{
		"ok":        true,
		"status":    "awaiting_user_confirmation",
		"summary":   summary,
		"_proposal": proposal,
	}, 1, false), nil
}

func (s *Service) proposeMoveCourse(args map[string]any) (ToolResult, error) {
	courseName := strings.TrimSpace(strArg(args, "course_name"))
	if courseName == "" {
		return ToolResult{}, fmt.Errorf("请提供课程名称 course_name")
	}
	today, _ := s.anchor(Options{})
	curWeek, hasWeek := academic.TeachingWeekOn(today)
	if !hasWeek || curWeek <= 0 {
		curWeek = 1
	}

	sourceWeek := curWeek
	if w, ok := intArg(args, "source_week"); ok && w >= 1 && w <= 26 {
		sourceWeek = w
	}
	srcDay, _ := intArg(args, "source_day")
	srcSec, _ := intArg(args, "source_combine_section")
	srcCellID := strings.TrimSpace(strArg(args, "source_cell_id"))

	table := academic.NormalizeTimetable(s.Snapshot.Timetable(false))
	var matched *model.TimetableCell
	for i := range table.Cells {
		c := &table.Cells[i]
		if srcCellID != "" && c.ID == srcCellID {
			matched = c
			break
		}
		if strings.Contains(c.CourseName, courseName) &&
			(srcDay == 0 || c.Day == srcDay) &&
			(srcSec == 0 || c.SectionIndex == srcSec) &&
			academic.IsCourseActiveInWeek(c.Weeks, sourceWeek) {
			matched = c
			break
		}
	}
	if matched == nil {
		return ToolResult{}, fmt.Errorf("未在第 %d 周课表中找到「%s」", sourceWeek, courseName)
	}

	targetWeek := sourceWeek
	targetDay := matched.Day
	if dateStr := strings.TrimSpace(strArg(args, "target_date")); dateStr != "" {
		if parsed, ok := parseISODate(dateStr); ok {
			if w, wok := academic.TeachingWeekOn(parsed); wok {
				targetWeek = w
			}
			targetDay = parsed.Weekday()
		}
	}
	if w, ok := intArg(args, "target_week"); ok && w >= 1 && w <= 26 {
		targetWeek = w
	}
	if d, ok := intArg(args, "target_day"); ok && d >= 1 && d <= 7 {
		targetDay = d
	}

	targetMode := "combine"
	targetCombine := matched.SectionIndex
	targetBase := (targetCombine-1)*2 + 1
	if cs, ok := intArg(args, "target_combine_section"); ok && cs >= 1 && cs <= 6 {
		targetCombine = cs
		targetBase = (cs-1)*2 + 1
	} else if bs, ok := intArg(args, "target_base_section"); ok && bs >= 1 && bs <= 12 {
		targetMode = "base"
		targetBase = bs
		targetCombine = (bs + 1) / 2
	}

	location := strings.TrimSpace(strArg(args, "location"))
	if _, hasLoc := args["location"]; !hasLoc {
		location = matched.Location
	}
	teacher := strings.TrimSpace(strArg(args, "teacher"))
	if teacher == "" {
		teacher = matched.Teacher
	}
	note := strings.TrimSpace(strArg(args, "note"))
	now := time.Now().UnixMilli()

	rec := &model.TimetableRescheduleRecord{
		ID:                   academic.NewOverrideID("resched"),
		Week:                 sourceWeek,
		TargetWeek:           targetWeek,
		SourceMatch:          academic.BuildSourceMatchFromCell(*matched, false),
		TargetDay:            targetDay,
		TargetSectionMode:    targetMode,
		TargetCombineSection: targetCombine,
		TargetBaseSection:    targetBase,
		Location:             location,
		Teacher:              teacher,
		Note:                 note,
		CreatedAt:            now,
		UpdatedAt:            now,
	}

	weekLabel := fmt.Sprintf("第 %d 周", sourceWeek)
	if targetWeek != sourceWeek {
		weekLabel = fmt.Sprintf("第 %d→%d 周", sourceWeek, targetWeek)
	}
	secLabel := fmt.Sprintf("第 %d 大节", targetCombine)
	if targetMode == "base" {
		secLabel = fmt.Sprintf("第 %d 节", targetBase)
	}
	summary := fmt.Sprintf("%s · 调至 %s %s", weekLabel, WeekdayNames[targetDay], secLabel)
	if location != "" {
		summary += " · " + location
	}

	proposal := TimetableProposal{
		AcademicScope: s.Snapshot.VerifiedStudyScopeAt(s.Clock.Today.String()),
		ID:            academic.NewOverrideID("prop_move"),
		Type:          "move_course",
		Status:        "pending",
		Title:         "调课：" + matched.CourseName,
		Summary:       summary,
		Record:        rec,
	}
	return s.wrap(map[string]any{
		"ok":        true,
		"status":    "awaiting_user_confirmation",
		"summary":   summary,
		"_proposal": proposal,
	}, 1, false), nil
}

func (s *Service) proposeDeleteOrRestoreCourse(args map[string]any) (ToolResult, error) {
	action := strings.TrimSpace(strArg(args, "action"))
	courseName := strings.TrimSpace(strArg(args, "course_name"))
	if action == "" || courseName == "" {
		return ToolResult{}, fmt.Errorf("请提供 action 与 course_name")
	}
	today, _ := s.anchor(Options{})
	curWeek, hasWeek := academic.TeachingWeekOn(today)
	if !hasWeek || curWeek <= 0 {
		curWeek = 1
	}
	week := curWeek
	if w, ok := intArg(args, "week"); ok && w >= 1 && w <= 26 {
		week = w
	}
	targetID := strings.TrimSpace(strArg(args, "target_id"))

	switch action {
	case "delete_custom":
		for _, c := range s.Snapshot.CustomCourses() {
			if (targetID != "" && c.ID == targetID) || (strings.Contains(c.CourseName, courseName) && c.Week == week) {
				proposal := TimetableProposal{
					AcademicScope: s.Snapshot.VerifiedStudyScopeAt(s.Clock.Today.String()),
					ID:            academic.NewOverrideID("prop_del"),
					Type:          "delete_or_restore",
					Action:        action,
					Status:        "pending",
					Title:         "删除自定义课程：" + c.CourseName,
					Summary:       fmt.Sprintf("第 %d 周 · %s", c.Week, WeekdayNames[c.Day]),
					TargetID:      c.ID,
				}
				return s.wrap(map[string]any{"ok": true, "status": "awaiting_user_confirmation", "_proposal": proposal}, 1, false), nil
			}
		}
		return ToolResult{}, fmt.Errorf("未找到自定义课程「%s」", courseName)
	case "restore_reschedule":
		for _, r := range s.Snapshot.Reschedules() {
			if (targetID != "" && r.ID == targetID) || (strings.Contains(r.SourceMatch.CourseName, courseName) && r.Week == week) {
				proposal := TimetableProposal{
					AcademicScope: s.Snapshot.VerifiedStudyScopeAt(s.Clock.Today.String()),
					ID:            academic.NewOverrideID("prop_rest"),
					Type:          "delete_or_restore",
					Action:        action,
					Status:        "pending",
					Title:         "还原调课：" + r.SourceMatch.CourseName,
					Summary:       fmt.Sprintf("第 %d 周调课将还原为原排课", r.Week),
					TargetID:      r.ID,
				}
				return s.wrap(map[string]any{"ok": true, "status": "awaiting_user_confirmation", "_proposal": proposal}, 1, false), nil
			}
		}
		return ToolResult{}, fmt.Errorf("未找到第 %d 周「%s」的调课记录", week, courseName)
	case "restore_cancelled":
		for _, c := range s.Snapshot.CancelledCourses() {
			if (targetID != "" && c.ID == targetID) || (strings.Contains(c.SourceMatch.CourseName, courseName) && c.Week == week) {
				proposal := TimetableProposal{
					AcademicScope: s.Snapshot.VerifiedStudyScopeAt(s.Clock.Today.String()),
					ID:            academic.NewOverrideID("prop_uncancel"),
					Type:          "delete_or_restore",
					Action:        action,
					Status:        "pending",
					Title:         "恢复停课：" + c.SourceMatch.CourseName,
					Summary:       fmt.Sprintf("第 %d 周将恢复原排课", c.Week),
					TargetID:      c.ID,
				}
				return s.wrap(map[string]any{"ok": true, "status": "awaiting_user_confirmation", "_proposal": proposal}, 1, false), nil
			}
		}
		return ToolResult{}, fmt.Errorf("未找到第 %d 周「%s」的停课记录", week, courseName)
	case "cancel_scheduled":
		table := academic.NormalizeTimetable(s.Snapshot.Timetable(false))
		dayArg, _ := intArg(args, "day")
		secArg, _ := intArg(args, "combine_section")
		for _, c := range table.Cells {
			if (targetID != "" && c.ID == targetID) ||
				(strings.Contains(c.CourseName, courseName) &&
					(dayArg == 0 || c.Day == dayArg) &&
					(secArg == 0 || c.SectionIndex == secArg) &&
					academic.IsCourseActiveInWeek(c.Weeks, week)) {
				reason := strings.TrimSpace(strArg(args, "reason"))
				if reason == "" {
					reason = "停课"
				}
				rec := &model.CancelledCourseRecord{
					ID:          academic.NewOverrideID("cancel"),
					Week:        week,
					SourceMatch: academic.BuildSourceMatchFromCell(c, false),
					Reason:      reason,
					CreatedAt:   time.Now().UnixMilli(),
				}
				proposal := TimetableProposal{
					AcademicScope: s.Snapshot.VerifiedStudyScopeAt(s.Clock.Today.String()),
					ID:            academic.NewOverrideID("prop_cancel"),
					Type:          "delete_or_restore",
					Action:        action,
					Status:        "pending",
					Title:         "停课：" + c.CourseName,
					Summary:       fmt.Sprintf("第 %d 周 · %s 第 %d 大节 (%s)", week, WeekdayNames[c.Day], c.SectionIndex, reason),
					CancelRecord:  rec,
				}
				return s.wrap(map[string]any{"ok": true, "status": "awaiting_user_confirmation", "_proposal": proposal}, 1, false), nil
			}
		}
		return ToolResult{}, fmt.Errorf("未在第 %d 周找到排课「%s」", week, courseName)
	default:
		return ToolResult{}, fmt.Errorf("不支持的操作：%s", action)
	}
}

// ApplyTimetableProposal 将用户确认后的提案写入 storage.json 并通知桌面端热刷新。
func ApplyTimetableProposal(proposal *TimetableProposal, snap *model.Snapshot) error {
	if proposal == nil || snap == nil {
		return fmt.Errorf("无效提案或数据目录")
	}
	writer := store.NewWriter(snap.Dir)
	if snap.HasKey(model.KeyAcademicTerm) && (proposal.AcademicScope == "" || proposal.AcademicScope != snap.VerifiedStudyScopeAt(model.CampusDateString(time.Now()))) {
		return fmt.Errorf("此提案不属于当前已确认学期，请重新发起")
	}

	switch proposal.Type {
	case "add_course":
		for _, entry := range proposal.Entries {
			entry.AcademicScope = proposal.AcademicScope
			if _, _, err := writer.UpsertCustomCourse(entry); err != nil {
				return err
			}
		}
		return nil
	case "move_course":
		if proposal.Record == nil {
			return fmt.Errorf("缺少调课记录")
		}
		record := *proposal.Record
		record.AcademicScope = proposal.AcademicScope
		_, _, err := writer.UpsertTimetableReschedule(record)
		return err
	case "delete_or_restore":
		switch proposal.Action {
		case "delete_custom":
			_, _, err := writer.RemoveCustomCourseScoped(proposal.TargetID, proposal.AcademicScope)
			return err
		case "restore_reschedule":
			_, _, err := writer.RemoveTimetableRescheduleScoped(proposal.TargetID, proposal.AcademicScope)
			return err
		case "restore_cancelled":
			_, _, err := writer.RemoveCancelledCourseScoped(proposal.TargetID, proposal.AcademicScope)
			return err
		case "cancel_scheduled":
			if proposal.CancelRecord == nil {
				return fmt.Errorf("缺少停课记录")
			}
			record := *proposal.CancelRecord
			record.AcademicScope = proposal.AcademicScope
			_, _, err := writer.AddCancelledCourse(record)
			return err
		}
	default:
		return fmt.Errorf("未知提案类型：%s", proposal.Type)
	}
	return nil
}

func strArg(args map[string]any, key string) string {
	v, ok := args[key]
	if !ok || v == nil {
		return ""
	}
	s, _ := v.(string)
	return s
}

func intArg(args map[string]any, key string) (int, bool) {
	v, ok := args[key]
	if !ok || v == nil {
		return 0, false
	}
	f, ok := v.(float64)
	if !ok {
		return 0, false
	}
	return int(f), true
}

func parseISODate(text string) (academic.Date, bool) {
	t, err := time.Parse("2006-01-02", text)
	if err != nil {
		return academic.Date{}, false
	}
	return academic.Date{Year: t.Year(), Month: int(t.Month()), Day: t.Day()}, true
}
