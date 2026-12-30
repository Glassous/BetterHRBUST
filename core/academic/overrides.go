package academic

import (
	"fmt"
	"math"
	"strconv"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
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
		if (len(weekCancelled) != 0 || len(movedOut) != 0) && IsCourseActiveInWeek(cell.Weeks, week) {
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
	if entry.TimeMode == "custom" {
		if customTime != "" {
			secLabel = fmt.Sprintf("自定义时段 (%s)", customTime)
		} else {
			secLabel = "自定义时段 (未定)"
		}
	} else if entry.SlotType == "base" {
		span := clampInt(entry.SlotSpan, 1, 4, 1)
		endPeriod := clampInt(baseSec+span-1, baseSec, len(BaseSlots), baseSec)
		if span > 1 {
			secLabel = fmt.Sprintf("第 %d-%d 节", baseSec, endPeriod)
		} else {
			secLabel = fmt.Sprintf("第 %d 节", baseSec)
		}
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

// ResolveCustomTimeAnchor 将自定义起止时间（HH:mm）锚定到最匹配的大节（1..6）与小节（1..12）。
// 优先按最大重叠分钟数匹配，无重叠时退回区间中点最近距离。
func ResolveCustomTimeAnchor(startTime, endTime string) (combineSection, baseSection int) {
	startMin, okStart := parseHHMM(startTime)
	endMin, okEnd := parseHHMM(endTime)
	if !okStart {
		return 1, 1
	}
	if !okEnd || endMin <= startMin {
		return anchorSlotFromTime(startTime, false), anchorSlotFromTime(startTime, true)
	}
	return anchorSlotByRange(startMin, endMin, false), anchorSlotByRange(startMin, endMin, true)
}

// ResolveCustomSchedule 计算自定义课程的大节/小节归属与自定义起止时间文本。
func ResolveCustomSchedule(entry model.CustomCourseRecord) (combineSec int, baseSec int, customTime string) {
	if entry.TimeMode == "custom" {
		startText := strings.TrimSpace(entry.StartTime)
		endText := strings.TrimSpace(entry.EndTime)
		if startText != "" && endText != "" {
			customTime = startText + " - " + endText
		}
		cs, bs := ResolveCustomTimeAnchor(startText, endText)
		return cs, bs, customTime
	}
	if entry.SlotType == "base" {
		bs := clampInt(entry.SlotPeriod, 1, len(BaseSlots), 1)
		span := clampInt(entry.SlotSpan, 1, 4, 1)
		endPeriod := bs + span - 1
		if endPeriod > len(BaseSlots) {
			endPeriod = len(BaseSlots)
		}
		isStandardCombinePair := span == 2 && bs%2 == 1
		if !isStandardCombinePair {
			startClock, _ := slotEndpoints(BaseSlots[bs-1])
			_, endClock := slotEndpoints(BaseSlots[endPeriod-1])
			if startClock != "" && endClock != "" {
				customTime = startClock + " - " + endClock
			}
		}
		return (bs + 1) / 2, bs, customTime
	}
	cs := clampInt(entry.SlotPeriod, 1, len(CombineSlots), 1)
	return cs, (cs-1)*2 + 1, ""
}

func slotEndpoints(raw string) (string, string) {
	parts := strings.SplitN(raw, "-", 2)
	if len(parts) != 2 {
		return "", ""
	}
	return strings.TrimSpace(parts[0]), strings.TrimSpace(parts[1])
}

func anchorSlotByRange(startMin, endMin int, base bool) int {
	slots := CombineSlots[:]
	if base {
		slots = BaseSlots[:]
	}
	bestOverlapSlot := 0
	bestOverlap := 0
	for idx, raw := range slots {
		s, e, ok := parseSlotMinutes(raw)
		if !ok {
			continue
		}
		low := startMin
		if s > low {
			low = s
		}
		high := endMin
		if e < high {
			high = e
		}
		if overlap := high - low; overlap > bestOverlap {
			bestOverlap = overlap
			bestOverlapSlot = idx + 1
		}
	}
	if bestOverlapSlot > 0 {
		return bestOverlapSlot
	}
	targetMid := float64(startMin+endMin) / 2.0
	best := 1
	bestDist := math.MaxFloat64
	for idx, raw := range slots {
		s, e, ok := parseSlotMinutes(raw)
		if !ok {
			continue
		}
		mid := float64(s+e) / 2.0
		dist := math.Abs(targetMid - mid)
		if dist < bestDist {
			bestDist = dist
			best = idx + 1
		}
	}
	return best
}

func parseSlotMinutes(raw string) (int, int, bool) {
	startText, endText := slotEndpoints(raw)
	s, ok1 := parseHHMM(startText)
	e, ok2 := parseHHMM(endText)
	if !ok1 || !ok2 {
		return 0, 0, false
	}
	return s, e, true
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
		startMin, endMin, okRange := parseSlotMinutes(raw)
		if !okRange {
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

func clampRange(v, low, high, fallback int) int {
	if v == 0 {
		return fallback
	}
	if v < low {
		return low
	}
	if v > high {
		return high
	}
	return v
}

// MatchesRescheduleSource 判断课表单元格是否匹配调课/停课指纹。
func MatchesRescheduleSource(cell model.TimetableCell, match model.RescheduleSourceMatch, base bool) bool {
	return matchesSource(cell, match, base)
}

// IsDifferentRescheduleTarget 校验调课目标位置是否与原排课不同（跨周调课允许同星期同节次）。
func IsDifferentRescheduleTarget(
	match model.RescheduleSourceMatch,
	targetDay, targetPeriod int,
	base bool,
	sourceWeek, targetWeek int,
) bool {
	if sourceWeek > 0 && targetWeek > 0 && sourceWeek != targetWeek {
		return true
	}
	day := clampRange(targetDay, 1, 7, 1)
	maxPeriod := 6
	if base {
		maxPeriod = 12
	}
	period := clampRange(targetPeriod, 1, maxPeriod, 1)
	if day != match.OriginDay {
		return true
	}
	if base {
		if len(match.OriginBaseSections) > 0 {
			for _, sec := range match.OriginBaseSections {
				if sec == period {
					return false
				}
			}
			return true
		}
		return (period+1)/2 != match.OriginCombineSection
	}
	return period != match.OriginCombineSection
}

func normalizeSourceMatch(raw model.RescheduleSourceMatch) model.RescheduleSourceMatch {
	baseSecs := make([]int, 0, len(raw.OriginBaseSections))
	for _, n := range raw.OriginBaseSections {
		baseSecs = append(baseSecs, clampRange(n, 1, 12, 1))
	}
	if len(baseSecs) == 0 {
		baseSecs = []int{1, 2}
	}
	return model.RescheduleSourceMatch{
		CellID:               strings.TrimSpace(raw.CellID),
		CourseID:             strings.TrimSpace(raw.CourseID),
		CourseName:           strings.TrimSpace(raw.CourseName),
		CourseSeq:            strings.TrimSpace(raw.CourseSeq),
		OriginDay:            clampRange(raw.OriginDay, 1, 7, 1),
		OriginCombineSection: clampRange(raw.OriginCombineSection, 1, 6, 1),
		OriginBaseSections:   baseSecs,
		OriginLocation:       strings.TrimSpace(raw.OriginLocation),
		OriginTeacher:        strings.TrimSpace(raw.OriginTeacher),
	}
}

// NormalizeCustomCourse 规范化待保存的手动实验/自定义课程记录。
func NormalizeCustomCourse(raw model.CustomCourseRecord, nowMillis int64) model.CustomCourseRecord {
	category := "lab"
	if raw.Category == "custom" {
		category = "custom"
	}
	timeMode := "slot"
	if raw.TimeMode == "custom" {
		timeMode = "custom"
	}
	slotType := "combine"
	if raw.SlotType == "base" {
		slotType = "base"
	}
	slotPeriod := clampRange(raw.SlotPeriod, 1, len(CombineSlots), 1)
	slotSpan := 1
	if slotType == "base" {
		slotPeriod = clampRange(raw.SlotPeriod, 1, len(BaseSlots), 1)
		slotSpan = clampRange(raw.SlotSpan, 1, 4, 1)
	}
	id := strings.TrimSpace(raw.ID)
	if id == "" {
		id = NewOverrideID("custom")
	}
	createdAt := raw.CreatedAt
	if createdAt <= 0 {
		createdAt = nowMillis
	}
	updatedAt := nowMillis
	if updatedAt <= 0 {
		updatedAt = createdAt
	}
	return model.CustomCourseRecord{
		AcademicScope: raw.AcademicScope,
		ID:            id,
		Kind:          "custom",
		Category:      category,
		CourseName:    strings.TrimSpace(raw.CourseName),
		Location:      strings.TrimSpace(raw.Location),
		Teacher:       strings.TrimSpace(raw.Teacher),
		Week:          clampRange(raw.Week, 1, 26, 1),
		Day:           clampRange(raw.Day, 1, 7, 1),
		TimeMode:      timeMode,
		SlotType:      slotType,
		SlotPeriod:    slotPeriod,
		SlotSpan:      slotSpan,
		StartTime:     strings.TrimSpace(raw.StartTime),
		EndTime:       strings.TrimSpace(raw.EndTime),
		Note:          strings.TrimSpace(raw.Note),
		CreatedAt:     createdAt,
		UpdatedAt:     updatedAt,
	}
}

// NormalizeTimetableReschedule 规范化待保存的临时调课记录（支持跨周）。
func NormalizeTimetableReschedule(raw model.TimetableRescheduleRecord, nowMillis int64) model.TimetableRescheduleRecord {
	match := normalizeSourceMatch(raw.SourceMatch)
	mode := "combine"
	if raw.TargetSectionMode == "base" {
		mode = "base"
	}
	var targetCombine, targetBase int
	if mode == "base" {
		targetBase = clampRange(raw.TargetBaseSection, 1, 12, 1)
		targetCombine = (targetBase + 1) / 2
	} else {
		targetCombine = clampRange(raw.TargetCombineSection, 1, 6, 1)
		targetBase = (targetCombine-1)*2 + 1
	}
	week := clampRange(raw.Week, 1, 26, 1)
	targetWeek := week
	if raw.TargetWeek > 0 {
		targetWeek = clampRange(raw.TargetWeek, 1, 26, week)
	}
	id := strings.TrimSpace(raw.ID)
	if id == "" {
		id = NewOverrideID("resched")
	}
	teacher := strings.TrimSpace(raw.Teacher)
	if teacher == "" {
		teacher = match.OriginTeacher
	}
	createdAt := raw.CreatedAt
	if createdAt <= 0 {
		createdAt = nowMillis
	}
	updatedAt := nowMillis
	if updatedAt <= 0 {
		updatedAt = createdAt
	}
	return model.TimetableRescheduleRecord{
		AcademicScope:        raw.AcademicScope,
		ID:                   id,
		Week:                 week,
		TargetWeek:           targetWeek,
		SourceMatch:          match,
		TargetDay:            clampRange(raw.TargetDay, 1, 7, 1),
		TargetSectionMode:    mode,
		TargetCombineSection: targetCombine,
		TargetBaseSection:    targetBase,
		Location:             strings.TrimSpace(raw.Location),
		Teacher:              teacher,
		Note:                 strings.TrimSpace(raw.Note),
		CreatedAt:            createdAt,
		UpdatedAt:            updatedAt,
	}
}

// NormalizeCancelledCourse 规范化待保存的停课/取消排课记录。
func NormalizeCancelledCourse(raw model.CancelledCourseRecord, nowMillis int64) model.CancelledCourseRecord {
	id := strings.TrimSpace(raw.ID)
	if id == "" {
		id = NewOverrideID("cancel")
	}
	createdAt := raw.CreatedAt
	if createdAt <= 0 {
		createdAt = nowMillis
	}
	return model.CancelledCourseRecord{
		AcademicScope: raw.AcademicScope,
		ID:            id,
		Week:          clampRange(raw.Week, 1, 26, 1),
		SourceMatch:   normalizeSourceMatch(raw.SourceMatch),
		Reason:        strings.TrimSpace(raw.Reason),
		CreatedAt:     createdAt,
	}
}

// UpsertCustomCourse 新增或更新自定义/实验课程（不改入参）。
func UpsertCustomCourse(
	list []model.CustomCourseRecord,
	raw model.CustomCourseRecord,
	nowMillis int64,
) ([]model.CustomCourseRecord, model.CustomCourseRecord) {
	record := NormalizeCustomCourse(raw, nowMillis)
	out := make([]model.CustomCourseRecord, len(list))
	copy(out, list)
	for i := range out {
		if out[i].ID == record.ID {
			if out[i].CreatedAt > 0 {
				record.CreatedAt = out[i].CreatedAt
			}
			out[i] = record
			return out, record
		}
	}
	out = append(out, record)
	return out, record
}

func removeOverrideByID[T any](list []T, id string, getID func(T) string) ([]T, bool) {
	if strings.TrimSpace(id) == "" {
		out := append([]T(nil), list...)
		return out, false
	}
	out := make([]T, 0, len(list))
	removed := false
	for _, item := range list {
		if getID(item) == id {
			removed = true
			continue
		}
		out = append(out, item)
	}
	return out, removed
}

// RemoveCustomCourse 删除指定 ID 的自定义/实验课程（不改入参）。
func RemoveCustomCourse(list []model.CustomCourseRecord, id string) ([]model.CustomCourseRecord, bool) {
	return removeOverrideByID(list, id, func(item model.CustomCourseRecord) string { return item.ID })
}

// UpsertTimetableReschedule 新增或更新临时调课记录（不改入参）。
func UpsertTimetableReschedule(
	list []model.TimetableRescheduleRecord,
	raw model.TimetableRescheduleRecord,
	nowMillis int64,
) ([]model.TimetableRescheduleRecord, model.TimetableRescheduleRecord) {
	record := NormalizeTimetableReschedule(raw, nowMillis)
	out := make([]model.TimetableRescheduleRecord, len(list))
	copy(out, list)
	for i := range out {
		if out[i].ID == record.ID {
			if out[i].CreatedAt > 0 {
				record.CreatedAt = out[i].CreatedAt
			}
			out[i] = record
			return out, record
		}
	}
	out = append(out, record)
	return out, record
}

// RemoveTimetableReschedule 删除（还原）指定 ID 的调课记录（不改入参）。
func RemoveTimetableReschedule(list []model.TimetableRescheduleRecord, id string) ([]model.TimetableRescheduleRecord, bool) {
	return removeOverrideByID(list, id, func(item model.TimetableRescheduleRecord) string { return item.ID })
}

// AddCancelledCourse 新增停课记录，若同周同课同源位置已存在则去重跳过。
func AddCancelledCourse(
	list []model.CancelledCourseRecord,
	raw model.CancelledCourseRecord,
	nowMillis int64,
) ([]model.CancelledCourseRecord, model.CancelledCourseRecord, bool) {
	record := NormalizeCancelledCourse(raw, nowMillis)
	out := make([]model.CancelledCourseRecord, 0, len(list)+1)
	out = append(out, list...)
	for _, item := range list {
		if item.Week == record.Week &&
			item.SourceMatch.CourseName == record.SourceMatch.CourseName &&
			item.SourceMatch.OriginDay == record.SourceMatch.OriginDay &&
			item.SourceMatch.OriginCombineSection == record.SourceMatch.OriginCombineSection {
			return out, item, false
		}
	}
	out = append(out, record)
	return out, record, true
}

// RemoveCancelledCourse 删除（恢复）指定 ID 的停课记录（不改入参）。
func RemoveCancelledCourse(list []model.CancelledCourseRecord, id string) ([]model.CancelledCourseRecord, bool) {
	return removeOverrideByID(list, id, func(item model.CancelledCourseRecord) string { return item.ID })
}

// NewOverrideID 生成本地唯一 ID。
func NewOverrideID(prefix string) string {
	return fmt.Sprintf("%s_%d", prefix, time.Now().UnixNano())
}

// FormatDaySectionLabel 格式化星期与节次标签（如 `周一 第 2 大节`、`周三 第 5 小节`）。
func FormatDaySectionLabel(day, period int, slotType string) string {
	dayLabel := "未知星期"
	if day >= 1 && day <= 7 {
		dayLabel = classroomWeekdays[day-1]
	}
	if slotType == "base" {
		return fmt.Sprintf("%s 第 %d 小节", dayLabel, period)
	}
	return fmt.Sprintf("%s 第 %d 大节", dayLabel, period)
}
