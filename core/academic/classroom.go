package academic

import (
	"fmt"
	"sort"
	"strconv"
	"strings"
)

const (
	// ClassroomDayCount 默认统计一周 7 天。
	ClassroomDayCount = 7
	// ClassroomSectionCount 默认一天 12 小节。
	ClassroomSectionCount = 12
	// ClassroomMinFreeSpan 默认连续空闲最短小节数（过滤零散单节，保留可自习连堂）。
	ClassroomMinFreeSpan = 2
)

// 空教室格子状态。
const (
	ClassroomCellFree     = "free"
	ClassroomCellOccupied = "occupied"
)

// ClassroomOccupancy 表示一条教室占用记录（day: 1=周一..7=周日，start: 小节 1..12，span: 连续节数）。
type ClassroomOccupancy struct {
	Day    int    `json:"day"`
	Start  int    `json:"start"`
	Span   int    `json:"span"`
	Type   string `json:"type,omitempty"`
	Label  string `json:"label,omitempty"`
	Reason string `json:"reason,omitempty"`
}

// ClassroomFreeRange 表示一段连续空闲小节。
type ClassroomFreeRange struct {
	Day   int `json:"day"`
	Start int `json:"start"`
	End   int `json:"end"`
	Span  int `json:"span"`
}

// ClassroomDaySegment 是合并相邻同状态小节后的色块分段。
type ClassroomDaySegment struct {
	Section int    `json:"section"`
	Span    int    `json:"span"`
	State   string `json:"state"`
	Label   string `json:"label"`
}

// ClassroomScheduleOptions 控制范围裁剪与空闲筛选。零值字段将采用各自函数的默认值。
type ClassroomScheduleOptions struct {
	DayCount     int
	SectionCount int
	MinSpan      int
}

// ClassroomRoom 描述单间教室及其占用记录。
type ClassroomRoom struct {
	ID               string               `json:"id"`
	Name             string               `json:"name"`
	Seats            int                  `json:"seats"`
	ScheduleCapacity int                  `json:"scheduleCapacity"`
	ExamCapacity     int                  `json:"examCapacity"`
	DeskType         string               `json:"deskType"`
	RoomType         string               `json:"roomType"`
	Occupancy        []ClassroomOccupancy `json:"occupancy"`
}

// ClassroomRoomSummary 是汇总后的教室视图（含分段矩阵、空闲时段与占用统计）。
type ClassroomRoomSummary struct {
	ClassroomRoom
	Days           [][]ClassroomDaySegment `json:"days"`
	FreeSlots      []ClassroomFreeRange    `json:"freeSlots"`
	FreeSlotLabels []string                `json:"freeSlotLabels"`
	FreeSpan       int                     `json:"freeSpan"`
	OccupiedCount  int                     `json:"occupiedCount"`
}

var classroomWeekdays = [7]string{"周一", "周二", "周三", "周四", "周五", "周六", "周日"}

func resolveClassroomRange(opts ClassroomScheduleOptions, defaultMinSpan int) (dayCount, sectionCount, minSpan int) {
	dayCount = clampInt(opts.DayCount, 1, 7, ClassroomDayCount)
	if opts.DayCount <= 0 {
		dayCount = ClassroomDayCount
	}
	sectionCount = clampInt(opts.SectionCount, 1, 24, ClassroomSectionCount)
	if opts.SectionCount <= 0 {
		sectionCount = ClassroomSectionCount
	}
	minSpan = clampInt(opts.MinSpan, 1, 24, defaultMinSpan)
	if opts.MinSpan <= 0 {
		minSpan = defaultMinSpan
	}
	return dayCount, sectionCount, minSpan
}

// OccupancyKey 生成「星期-小节」集合键。
func OccupancyKey(day, section int) string {
	return fmt.Sprintf("%d-%d", day, section)
}

// ExpandClassroomOccupancy 把占用记录展开为小节集合键。
func ExpandClassroomOccupancy(occupancy []ClassroomOccupancy) map[string]bool {
	occupied := make(map[string]bool, len(occupancy)*2)
	for _, item := range occupancy {
		if item.Day < 1 || item.Start < 1 {
			continue
		}
		span := item.Span
		if span < 1 {
			span = 1
		}
		for offset := 0; offset < span; offset++ {
			occupied[OccupancyKey(item.Day, item.Start+offset)] = true
		}
	}
	return occupied
}

// NormalizeClassroomOccupancy 规整占用记录：裁剪越界、合并重叠与相邻区间、按天升序排列。
func NormalizeClassroomOccupancy(occupancy []ClassroomOccupancy, opts ClassroomScheduleOptions) []ClassroomOccupancy {
	dayCount, sectionCount, _ := resolveClassroomRange(opts, ClassroomMinFreeSpan)
	byDay := make(map[int][]ClassroomOccupancy)
	for _, item := range occupancy {
		if item.Day < 1 || item.Day > dayCount {
			continue
		}
		rawSpan := item.Span
		if rawSpan < 1 {
			rawSpan = 1
		}
		start := item.Start
		if start < 1 {
			start = 1
		}
		if start > sectionCount {
			continue
		}
		// Clamp before adding to avoid overflow on an unusually large span.
		end := sectionCount
		if item.Start <= sectionCount-(rawSpan-1) {
			end = item.Start + (rawSpan - 1)
		}
		if end < start {
			continue
		}
		byDay[item.Day] = append(byDay[item.Day], ClassroomOccupancy{
			Day:    item.Day,
			Start:  start,
			Span:   end - start + 1,
			Type:   item.Type,
			Label:  item.Label,
			Reason: item.Reason,
		})
	}

	days := make([]int, 0, len(byDay))
	for day := range byDay {
		days = append(days, day)
	}
	sort.Ints(days)

	result := make([]ClassroomOccupancy, 0, len(occupancy))
	for _, day := range days {
		segments := byDay[day]
		sort.SliceStable(segments, func(i, j int) bool {
			return segments[i].Start < segments[j].Start
		})
		merged := make([]ClassroomOccupancy, 0, len(segments))
		for _, seg := range segments {
			if len(merged) == 0 {
				merged = append(merged, seg)
				continue
			}
			last := &merged[len(merged)-1]
			lastEnd := last.Start + last.Span - 1
			if seg.Start <= lastEnd+1 {
				newEnd := seg.Start + seg.Span - 1
				if lastEnd > newEnd {
					newEnd = lastEnd
				}
				last.Span = newEnd - last.Start + 1
				if last.Label == "" && seg.Label != "" {
					last.Label = seg.Label
				}
				if last.Reason == "" && seg.Reason != "" {
					last.Reason = seg.Reason
				}
				if last.Type == "" && seg.Type != "" {
					last.Type = seg.Type
				}
			} else {
				merged = append(merged, seg)
			}
		}
		result = append(result, merged...)
	}
	return result
}

// scanFreeDay consumes sorted, clipped, non-overlapping occupied ranges.
// Each gap can be emitted directly without creating a string key per section.
func scanFreeDay(normalized []ClassroomOccupancy, day, sectionCount, minSpan int) []ClassroomFreeRange {
	var slots []ClassroomFreeRange
	cursor := 1
	addGap := func(end int) {
		span := end - cursor + 1
		if span >= minSpan {
			slots = append(slots, ClassroomFreeRange{Day: day, Start: cursor, End: end, Span: span})
		}
	}
	for _, item := range normalized {
		if item.Day < day {
			continue
		}
		if item.Day > day {
			break
		}
		addGap(item.Start - 1)
		cursor = item.Start + item.Span
	}
	addGap(sectionCount)
	return slots
}

// ClassroomDayFreeRanges 计算单日内的连续空闲区间（MinSpan 缺省为 1）。
func ClassroomDayFreeRanges(occupancy []ClassroomOccupancy, day int, opts ClassroomScheduleOptions) []ClassroomFreeRange {
	_, sectionCount, minSpan := resolveClassroomRange(opts, 1)
	if day < 1 || day > ClassroomDayCount {
		return nil
	}
	normalized := NormalizeClassroomOccupancy(occupancy, ClassroomScheduleOptions{
		DayCount:     ClassroomDayCount,
		SectionCount: sectionCount,
	})
	return scanFreeDay(normalized, day, sectionCount, minSpan)
}

// FindClassroomFreeSlots 计算整周内长度 >= MinSpan（缺省 2）的连续空闲时段。
func FindClassroomFreeSlots(occupancy []ClassroomOccupancy, opts ClassroomScheduleOptions) []ClassroomFreeRange {
	dayCount, sectionCount, minSpan := resolveClassroomRange(opts, ClassroomMinFreeSpan)
	normalized := NormalizeClassroomOccupancy(occupancy, ClassroomScheduleOptions{
		DayCount:     dayCount,
		SectionCount: sectionCount,
	})
	return findNormalizedFreeSlots(normalized, dayCount, sectionCount, minSpan)
}

func findNormalizedFreeSlots(normalized []ClassroomOccupancy, dayCount, sectionCount, minSpan int) []ClassroomFreeRange {
	var slots []ClassroomFreeRange
	for day := 1; day <= dayCount; day++ {
		slots = append(slots, scanFreeDay(normalized, day, sectionCount, minSpan)...)
	}
	return slots
}

// BuildClassroomDaySegments 构建按星期 1..dayCount 排列的合并状态矩阵。
func BuildClassroomDaySegments(occupancy []ClassroomOccupancy, opts ClassroomScheduleOptions) [][]ClassroomDaySegment {
	dayCount, sectionCount, _ := resolveClassroomRange(opts, ClassroomMinFreeSpan)
	normalized := NormalizeClassroomOccupancy(occupancy, ClassroomScheduleOptions{
		DayCount:     dayCount,
		SectionCount: sectionCount,
	})
	return buildNormalizedDaySegments(normalized, dayCount, sectionCount)
}

func buildNormalizedDaySegments(normalized []ClassroomOccupancy, dayCount, sectionCount int) [][]ClassroomDaySegment {
	matrix := make([][]ClassroomDaySegment, dayCount)
	next := 0
	for index := 0; index < dayCount; index++ {
		day := index + 1
		segments := make([]ClassroomDaySegment, 0, 4)
		cursor := 1
		for next < len(normalized) && normalized[next].Day == day {
			item := normalized[next]
			next++
			if item.Start > cursor {
				segments = append(segments, ClassroomDaySegment{
					Section: cursor,
					Span:    item.Start - cursor,
					State:   ClassroomCellFree,
				})
			}
			segments = append(segments, ClassroomDaySegment{
				Section: item.Start,
				Span:    item.Span,
				State:   ClassroomCellOccupied,
				Label:   item.Label,
			})
			cursor = item.Start + item.Span
		}
		if cursor <= sectionCount {
			segments = append(segments, ClassroomDaySegment{
				Section: cursor,
				Span:    sectionCount - cursor + 1,
				State:   ClassroomCellFree,
			})
		}
		matrix[index] = segments
	}
	return matrix
}

// CountOccupiedSections 返回教室在范围内的已占用小节总数。
func CountOccupiedSections(occupancy []ClassroomOccupancy, opts ClassroomScheduleOptions) int {
	return countNormalizedOccupiedSections(NormalizeClassroomOccupancy(occupancy, opts))
}

func countNormalizedOccupiedSections(normalized []ClassroomOccupancy) int {
	count := 0
	for _, item := range normalized {
		count += item.Span
	}
	return count
}

// FormatFreeSlot 将单个空闲区间格式化为「周一 3-4 节」或「周日 9 节」。
func FormatFreeSlot(slot ClassroomFreeRange) string {
	if slot.Day < 1 || slot.Start < 1 {
		return ""
	}
	dayName := fmt.Sprintf("周%d", slot.Day)
	if slot.Day >= 1 && slot.Day <= len(classroomWeekdays) {
		dayName = classroomWeekdays[slot.Day-1]
	}
	end := slot.End
	if end <= 0 {
		span := slot.Span
		if span < 1 {
			span = 1
		}
		end = slot.Start + span - 1
	}
	if slot.Start == end {
		return fmt.Sprintf("%s %d 节", dayName, slot.Start)
	}
	return fmt.Sprintf("%s %d-%d 节", dayName, slot.Start, end)
}

// SummarizeClassrooms 为教室列表补充占用矩阵、空闲时段与占用计数。
func SummarizeClassrooms(rooms []ClassroomRoom, opts ClassroomScheduleOptions) []ClassroomRoomSummary {
	dayCount, sectionCount, minSpan := resolveClassroomRange(opts, ClassroomMinFreeSpan)
	return summarizeClassrooms(rooms, dayCount, sectionCount, minSpan, false, 0)
}

// SummarizeDayClassrooms 仅针对单个星期汇总教室占用与空闲时段（避免将未查询日算作全天空闲）。
func SummarizeDayClassrooms(rooms []ClassroomRoom, day int, opts ClassroomScheduleOptions) []ClassroomRoomSummary {
	_, sectionCount, minSpan := resolveClassroomRange(opts, 1)
	return summarizeClassrooms(rooms, ClassroomDayCount, sectionCount, minSpan, true, day)
}

func summarizeClassrooms(rooms []ClassroomRoom, dayCount, sectionCount, minSpan int, singleDay bool, day int) []ClassroomRoomSummary {
	resolved := ClassroomScheduleOptions{DayCount: dayCount, SectionCount: sectionCount, MinSpan: minSpan}
	out := make([]ClassroomRoomSummary, 0, len(rooms))
	for _, room := range rooms {
		// Normalize once per room; all three views consume the same clipped intervals.
		normalized := NormalizeClassroomOccupancy(room.Occupancy, resolved)
		var freeSlots []ClassroomFreeRange
		if !singleDay {
			freeSlots = findNormalizedFreeSlots(normalized, dayCount, sectionCount, minSpan)
		} else if day >= 1 && day <= dayCount {
			freeSlots = scanFreeDay(normalized, day, sectionCount, minSpan)
		}
		labels := make([]string, 0, len(freeSlots))
		freeSpan := 0
		for _, slot := range freeSlots {
			labels = append(labels, FormatFreeSlot(slot))
			freeSpan += slot.Span
		}
		roomCopy := room
		roomCopy.Occupancy = normalized
		out = append(out, ClassroomRoomSummary{
			ClassroomRoom:  roomCopy,
			Days:           buildNormalizedDaySegments(normalized, dayCount, sectionCount),
			FreeSlots:      freeSlots,
			FreeSlotLabels: labels,
			FreeSpan:       freeSpan,
			OccupiedCount:  countNormalizedOccupiedSections(normalized),
		})
	}
	return out
}

// IsRoomFreeAllWeek 判断教室在指定范围内是否完全无排课。
func IsRoomFreeAllWeek(occupancy []ClassroomOccupancy, opts ClassroomScheduleOptions) bool {
	return CountOccupiedSections(occupancy, opts) == 0
}

// SortClassroomsByFreeTime 按空闲小节降序、占用小节升序、教室名称升序排序（不改入参）。
func SortClassroomsByFreeTime(rooms []ClassroomRoomSummary) []ClassroomRoomSummary {
	sorted := make([]ClassroomRoomSummary, len(rooms))
	copy(sorted, rooms)
	sort.SliceStable(sorted, func(i, j int) bool {
		if sorted[i].FreeSpan != sorted[j].FreeSpan {
			return sorted[i].FreeSpan > sorted[j].FreeSpan
		}
		if sorted[i].OccupiedCount != sorted[j].OccupiedCount {
			return sorted[i].OccupiedCount < sorted[j].OccupiedCount
		}
		return sorted[i].Name < sorted[j].Name
	})
	return sorted
}

// PickClassroomBuildingID 选择初始教学楼：优先 preferred，其次 fallback，最后首个可用项。
func PickClassroomBuildingID(available []string, preferred, fallback string) string {
	contains := func(target string) bool {
		if strings.TrimSpace(target) == "" {
			return false
		}
		for _, item := range available {
			if item == target {
				return true
			}
		}
		return false
	}
	if contains(preferred) {
		return preferred
	}
	if contains(fallback) {
		return fallback
	}
	if len(available) > 0 {
		return available[0]
	}
	return ""
}

// ParseSectionRange 解析「第 3-4 节 / 5~6 / 第 9 节」为小节范围。
func ParseSectionRange(text string) (start, end, span int, ok bool) {
	runes := []rune(text)
	for i := 0; i < len(runes); i++ {
		if !isASCIIDigit(runes[i]) {
			continue
		}
		sBegin := i
		for i < len(runes) && i-sBegin < 2 && isASCIIDigit(runes[i]) {
			i++
		}
		first, err := strconv.Atoi(string(runes[sBegin:i]))
		if err != nil || first < 1 {
			continue
		}
		j := i
		for j < len(runes) && isSpace(runes[j]) {
			j++
		}
		if j < len(runes) && (runes[j] == '-' || runes[j] == '~' || runes[j] == '至') {
			j++
			for j < len(runes) && isSpace(runes[j]) {
				j++
			}
			eBegin := j
			for j < len(runes) && j-eBegin < 2 && isASCIIDigit(runes[j]) {
				j++
			}
			if j > eBegin {
				second, err := strconv.Atoi(string(runes[eBegin:j]))
				if err == nil && second >= first {
					return first, second, second - first + 1, true
				}
				return 0, 0, 0, false
			}
		}
		return first, first, 1, true
	}
	return 0, 0, 0, false
}
