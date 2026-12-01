package academic

import (
	"fmt"
	"math"
	"strconv"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/tui/internal/model"
)

// BaseSlots 是小节（1~12）的起止时间。
var BaseSlots = [12]string{
	"08:10 - 08:55",
	"09:05 - 09:50",
	"10:10 - 10:55",
	"11:05 - 11:50",
	"13:30 - 14:15",
	"14:25 - 15:10",
	"15:30 - 16:15",
	"16:25 - 17:10",
	"18:00 - 18:45",
	"18:55 - 19:40",
	"19:50 - 20:35",
	"20:45 - 21:30",
}

// BuildEffectiveTimetableCells 计算指定教学周与视图模式下的有效课表单元格（叠加调课/自定义课/停课）。
func BuildEffectiveTimetableCells(
	rawCells []model.TimetableCell,
	week int,
	base bool,
	reschedules []model.TimetableRescheduleRecord,
	customCourses []model.CustomCourseRecord,
	cancelled []model.CancelledCourseRecord,
) []model.TimetableCell {
	movedOut := make([]model.TimetableRescheduleRecord, 0)
	movedIn := make([]model.TimetableRescheduleRecord, 0)
	for _, r := range reschedules {
		if r.Week == week {
			movedOut = append(movedOut, r)
		}
		targetW := r.TargetWeek
		if targetW <= 0 {
			targetW = r.Week
		}
		if targetW == week {
			movedIn = append(movedIn, r)
		}
	}

	weekCancelled := make([]model.CancelledCourseRecord, 0)
	for _, c := range cancelled {
		if c.Week == week {
			weekCancelled = append(weekCancelled, c)
		}
	}

	triggeredMovedOut := map[string]model.TimetableCell{}
	triggeredCancelled := map[string]bool{}
	cells := make([]model.TimetableCell, 0, len(rawCells)+len(movedIn)+len(customCourses))

	for _, cell := range rawCells {
		active := IsCourseActiveInWeek(cell.Weeks, week)
		if active {
			if cancelRec, ok := findCancelledMatch(cell, weekCancelled, base); ok {
				if !triggeredCancelled[cancelRec.ID] {
					triggeredCancelled[cancelRec.ID] = true
					c := cell
					c.ID = fmt.Sprintf("%s__cancelled__%s", cell.ID, cancelRec.ID)
					c.IsCancelled = true
					c.CancelledID = cancelRec.ID
					c.Note = cancelRec.Reason
					cells = append(cells, c)
				}
				continue
			}
			if resRec, ok := findRescheduleMatch(cell, movedOut, base); ok {
				if _, seen := triggeredMovedOut[resRec.ID]; !seen {
					triggeredMovedOut[resRec.ID] = cell
					c := cell
					c.ID = fmt.Sprintf("%s__moved_out__%s", cell.ID, resRec.ID)
					c.IsMovedOut = true
					c.RescheduleID = resRec.ID
					cells = append(cells, c)
				}
				continue
			}
		}
		cells = append(cells, cell)
	}

	for _, rec := range movedIn {
		originCell, ok := triggeredMovedOut[rec.ID]
		if !ok {
			for _, cell := range rawCells {
				if matchesSource(cell, rec.SourceMatch, base) {
					originCell = cell
					break
				}
			}
		}
		targetSection := rec.TargetCombineSection
		sectionLabel := fmt.Sprintf("第 %d 大节", targetSection)
		if base {
			targetSection = rec.TargetBaseSection
			sectionLabel = fmt.Sprintf("第 %d 节", targetSection)
		}
		targetW := rec.TargetWeek
		if targetW <= 0 {
			targetW = rec.Week
		}
		teacher := strings.TrimSpace(rec.Teacher)
		if teacher == "" {
			teacher = originCell.Teacher
		}
		if teacher == "" {
			teacher = rec.SourceMatch.OriginTeacher
		}
		hoursType := originCell.HoursType
		if hoursType == "" {
			hoursType = "临时调课"
		}
		c := originCell
		c.ID = "reschedule_" + rec.ID
		if c.CourseName == "" {
			c.CourseName = rec.SourceMatch.CourseName
		}
		if c.CourseID == "" {
			c.CourseID = rec.SourceMatch.CourseID
		}
		if c.CourseSeq == "" {
			c.CourseSeq = rec.SourceMatch.CourseSeq
		}
		c.Day = rec.TargetDay
		c.SectionIndex = targetSection
		c.SectionLabel = sectionLabel
		c.Location = rec.Location
		c.Teacher = teacher
		c.Weeks = fmt.Sprintf("第%d周", targetW)
		c.HoursType = hoursType
		c.IsMovedOut = false
		c.IsCancelled = false
		c.IsRescheduled = true
		c.RescheduleID = rec.ID
		c.Note = rec.Note
		cells = append(cells, c)
	}

	for _, custom := range customCourses {
		if custom.Week != week {
			continue
		}
		cells = append(cells, CustomCourseToCell(custom, base))
	}

	return cells
}

// CustomCourseToCell 将手动实验/自定义课程转为课表单元格。
func CustomCourseToCell(entry model.CustomCourseRecord, base bool) model.TimetableCell {
	combineSec, baseSec, customTime := ResolveCustomSchedule(entry)
	sec := combineSec
	if base {
		sec = baseSec
	}
	catLabel := "实验"
	if entry.Category == "custom" {
		catLabel = "自定义"
	}
	secLabel := fmt.Sprintf("第 %d 大节", sec)
	if base {
		secLabel = fmt.Sprintf("第 %d 节", sec)
	}
	if entry.TimeMode == "custom" && customTime != "" {
		secLabel = fmt.Sprintf("自定义时段 (%s)", customTime)
	}
	return model.TimetableCell{
		ID:           entry.ID,
		CourseID:     entry.ID,
		Day:          entry.Day,
		SectionIndex: sec,
		SectionLabel: secLabel,
		CourseName:   entry.CourseName,
		Location:     entry.Location,
		Teacher:      entry.Teacher,
		Weeks:        fmt.Sprintf("第%d周", entry.Week),
		HoursType:    catLabel,
		IsCustom:     true,
		Category:     entry.Category,
		CustomTime:   customTime,
		Note:         entry.Note,
	}
}

// ResolveCustomSchedule 计算自定义课程的大节/小节归属。
func ResolveCustomSchedule(entry model.CustomCourseRecord) (combineSec int, baseSec int, customTime string) {
	if entry.TimeMode == "custom" {
		customTime = ""
		if entry.StartTime != "" && entry.EndTime != "" {
			customTime = entry.StartTime + " - " + entry.EndTime
		}
		return anchorSlotFromTime(entry.StartTime, false), anchorSlotFromTime(entry.StartTime, true), customTime
	}
	if entry.SlotType == "base" {
		bs := clampInt(entry.SlotPeriod, 1, 12, 1)
		return (bs + 1) / 2, bs, ""
	}
	cs := clampInt(entry.SlotPeriod, 1, 6, 1)
	return cs, (cs-1)*2 + 1, ""
}

func anchorSlotFromTime(hhmm string, base bool) int {
	mins, ok := parseHHMM(hhmm)
	if !ok {
		return 1
	}
	var slots []string
	if base {
		slots = BaseSlots[:]
	} else {
		slots = CombineSlots[:]
	}
	best := 1
	bestDist := math.MaxInt
	for idx, raw := range slots {
		parts := strings.SplitN(raw, "-", 2)
		if len(parts) != 2 {
			continue
		}
		startMin, ok1 := parseHHMM(parts[0])
		endMin, ok2 := parseHHMM(parts[1])
		if !ok1 || !ok2 {
			continue
		}
		mid := (startMin + endMin) / 2
		dist := mins - mid
		if dist < 0 {
			dist = -dist
		}
		if dist < bestDist {
			bestDist = dist
			best = idx + 1
		}
	}
	return best
}

func parseHHMM(text string) (int, bool) {
	parts := strings.Split(strings.TrimSpace(text), ":")
	if len(parts) != 2 {
		return 0, false
	}
	h, err1 := strconv.Atoi(parts[0])
	m, err2 := strconv.Atoi(parts[1])
	if err1 != nil || err2 != nil || h < 0 || h > 23 || m < 0 || m > 59 {
		return 0, false
	}
	return h*60 + m, true
}

func findRescheduleMatch(cell model.TimetableCell, list []model.TimetableRescheduleRecord, base bool) (model.TimetableRescheduleRecord, bool) {
	for _, r := range list {
		if matchesSource(cell, r.SourceMatch, base) {
			return r, true
		}
	}
	return model.TimetableRescheduleRecord{}, false
}

func findCancelledMatch(cell model.TimetableCell, list []model.CancelledCourseRecord, base bool) (model.CancelledCourseRecord, bool) {
	for _, c := range list {
		if matchesSource(cell, c.SourceMatch, base) {
			return c, true
		}
	}
	return model.CancelledCourseRecord{}, false
}

func matchesSource(cell model.TimetableCell, match model.RescheduleSourceMatch, base bool) bool {
	if cell.Day != match.OriginDay {
		return false
	}
	if base {
		if len(match.OriginBaseSections) > 0 {
			found := false
			for _, sec := range match.OriginBaseSections {
				if cell.SectionIndex == sec {
					found = true
					break
				}
			}
			if !found {
				return false
			}
		} else if (cell.SectionIndex+1)/2 != match.OriginCombineSection {
			return false
		}
	} else if cell.SectionIndex != match.OriginCombineSection {
		return false
	}

	if !base && match.CellID != "" && cell.ID != "" {
		return cell.ID == match.CellID && cell.CourseName == match.CourseName
	}
	if cell.CourseName != match.CourseName {
		return false
	}
	if match.CourseSeq != "" && cell.CourseSeq != "" {
		return cell.CourseSeq == match.CourseSeq
	}
	if match.CourseID != "" && cell.CourseID != "" {
		return cell.CourseID == match.CourseID
	}
	return true
}

// BuildSourceMatchFromCell 提取稳定指纹。
func BuildSourceMatchFromCell(cell model.TimetableCell, base bool) model.RescheduleSourceMatch {
	combineSec := cell.SectionIndex
	baseSecs := []int{(combineSec-1)*2 + 1, combineSec * 2}
	if base {
		combineSec = (cell.SectionIndex + 1) / 2
		baseSecs = []int{cell.SectionIndex}
	}
	return model.RescheduleSourceMatch{
		CellID:               cell.ID,
		CourseID:             cell.CourseID,
		CourseName:           cell.CourseName,
		CourseSeq:            cell.CourseSeq,
		OriginDay:            cell.Day,
		OriginCombineSection: clampInt(combineSec, 1, 6, 1),
		OriginBaseSections:   baseSecs,
		OriginLocation:       cell.Location,
		OriginTeacher:        cell.Teacher,
	}
}

func clampInt(v, low, high, fallback int) int {
	if v < low || v > high {
		return fallback
	}
	return v
}

// NewOverrideID 生成本地唯一 ID。
func NewOverrideID(prefix string) string {
	return fmt.Sprintf("%s_%d", prefix, time.Now().UnixNano())
}
