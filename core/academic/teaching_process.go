package academic

import (
	_ "embed"
	"encoding/json"
	"fmt"
	"math"
	"sort"
	"strings"
	"sync"
)

// teaching-process.json 是 `shared/teaching-process.json` 的副本。
//
// `snapshots_embed_test.go` 逐字节校验两者一致，防止副本漂移。
//
//go:embed teaching-process.json
var teachingProcessJSON []byte

// TeachingProcessData 是本科教学进程表离线快照。
type TeachingProcessData struct {
	SchemaVersion   int               `json:"schemaVersion"`
	Source          string            `json:"source"`
	SourceUpdatedAt string            `json:"sourceUpdatedAt"`
	UpdatedAt       string            `json:"updatedAt"`
	Patterns        []string          `json:"patterns"`
	Semesters       []ProcessSemester `json:"semesters"`
	Warnings        []string          `json:"warnings"`
}

// ProcessSemester 是教学进程表中的一个学期。
type ProcessSemester struct {
	ID           string          `json:"id"`
	Label        string          `json:"label"`
	AcademicYear string          `json:"academicYear"`
	Term         int             `json:"term"`
	Weeks        []ProcessWeek   `json:"weeks"`
	Legend       []string        `json:"legend"`
	Campuses     []ProcessCampus `json:"campuses"`
}

// ProcessWeek 是学期内的一个教学周起止日期。
type ProcessWeek struct {
	W   int    `json:"w"`
	Mon string `json:"mon"`
	Sun string `json:"sun"`
}

// ProcessCampus 是校区的班级列表。
type ProcessCampus struct {
	Name    string         `json:"name"`
	Classes []ProcessClass `json:"classes"`
}

// ProcessClass 是进程表中的一个班级条目；JSON 中以 `[名称, 周学时, patterns索引]` 三元组保存。
type ProcessClass struct {
	Name         string `json:"name"`
	Hours        int    `json:"hours"`
	PatternIndex int    `json:"patternIndex"`
}

// UnmarshalJSON 同时兼容三元数组 `[name, hours, patternIndex]` 与对象结构。
func (c *ProcessClass) UnmarshalJSON(data []byte) error {
	trimmed := strings.TrimSpace(string(data))
	if strings.HasPrefix(trimmed, "[") {
		var tuple []json.RawMessage
		if err := json.Unmarshal(data, &tuple); err != nil {
			return err
		}
		if len(tuple) < 3 {
			return fmt.Errorf("班级元组长度不足：%d", len(tuple))
		}
		var name string
		var hours, patternIdx int
		if err := json.Unmarshal(tuple[0], &name); err != nil {
			return err
		}
		if err := json.Unmarshal(tuple[1], &hours); err != nil {
			return err
		}
		if err := json.Unmarshal(tuple[2], &patternIdx); err != nil {
			return err
		}
		c.Name = name
		c.Hours = hours
		c.PatternIndex = patternIdx
		return nil
	}
	type alias ProcessClass
	var obj alias
	if err := json.Unmarshal(data, &obj); err != nil {
		return err
	}
	*c = ProcessClass(obj)
	return nil
}

var (
	teachingProcessOnce sync.Once
	teachingProcessData TeachingProcessData
	teachingProcessErr  error
)

// LoadTeachingProcess 返回内嵌的本科教学进程离线快照。
func LoadTeachingProcess() (TeachingProcessData, error) {
	teachingProcessOnce.Do(func() {
		teachingProcessErr = json.Unmarshal(teachingProcessJSON, &teachingProcessData)
	})
	return teachingProcessData, teachingProcessErr
}

// DecodeProcessPattern 解码 `"|a|b|c"` 形式的周次字形串；首字符必须为哨兵 `|`。
func DecodeProcessPattern(encoded string) []string {
	if !strings.HasPrefix(encoded, "|") {
		return nil
	}
	return strings.Split(encoded[1:], "|")
}

// ProcessNode 表示阶段区间的一个半周/整周边界节点。
type ProcessNode struct {
	Week  int `json:"week"`
	Idx   int `json:"idx"`
	Count int `json:"count"`
}

// ProcessSegment 是合并连续相同符号后得到的教学阶段区间。
type ProcessSegment struct {
	Key        string      `json:"key"`
	Label      string      `json:"label"`
	Short      string      `json:"short"`
	Group      string      `json:"group"`
	Note       string      `json:"note"`
	Start      ProcessNode `json:"start"`
	End        ProcessNode `json:"end"`
	StartWeek  int         `json:"startWeek"`
	EndWeek    int         `json:"endWeek"`
	StartValue float64     `json:"startValue"`
	EndValue   float64     `json:"endValue"`
	WeekCount  float64     `json:"weekCount"`
	Partial    bool        `json:"partial"`
}

func isProcessContiguous(end, start ProcessNode) bool {
	if end.Week == start.Week {
		return end.Idx+1 == start.Idx
	}
	return end.Week+1 == start.Week && end.Idx == end.Count-1 && start.Idx == 0
}

func processSegmentStartValue(node ProcessNode) float64 {
	if node.Count > 1 {
		return float64(node.Week-1) + float64(node.Idx)/float64(node.Count)
	}
	return float64(node.Week - 1)
}

func processSegmentEndValue(node ProcessNode) float64 {
	if node.Count > 1 {
		return float64(node.Week-1) + float64(node.Idx+1)/float64(node.Count)
	}
	return float64(node.Week)
}

// BuildProcessSegments 把逐周字形单元合并为连续阶段区间，保留斜杠周半周精度。
func BuildProcessSegments(cells []string) []ProcessSegment {
	segments := make([]ProcessSegment, 0, len(cells))
	for weekIndex, cell := range cells {
		parts := ProcessCellParts(cell)
		for idx, part := range parts {
			node := ProcessNode{Week: weekIndex + 1, Idx: idx, Count: len(parts)}
			if len(segments) > 0 {
				last := &segments[len(segments)-1]
				if last.Key == part.Key && last.Note == part.Note && isProcessContiguous(last.End, node) {
					last.End = node
					continue
				}
			}
			segments = append(segments, ProcessSegment{
				Key:   part.Key,
				Label: part.Label,
				Short: part.Short,
				Group: part.Group,
				Note:  part.Note,
				Start: node,
				End:   node,
			})
		}
	}

	for i := range segments {
		seg := &segments[i]
		seg.StartWeek = seg.Start.Week
		seg.EndWeek = seg.End.Week
		seg.StartValue = processSegmentStartValue(seg.Start)
		seg.EndValue = processSegmentEndValue(seg.End)
		seg.WeekCount = math.Round((seg.EndValue-seg.StartValue)*100) / 100
		seg.Partial = seg.Start.Idx > 0 || seg.End.Idx < seg.End.Count-1
	}
	return segments
}

func processHalfLabel(node ProcessNode) string {
	if node.Count <= 1 {
		return ""
	}
	switch node.Idx {
	case 0:
		return "前半"
	case 1:
		return "后半"
	default:
		return fmt.Sprintf("第 %d 段", node.Idx+1)
	}
}

// FormatProcessWeekRange 格式化阶段周次区间（如「第 12–19 周」「第 3 周后半」）。
func FormatProcessWeekRange(segment ProcessSegment) string {
	if segment.StartWeek == segment.EndWeek {
		if !segment.Partial {
			return fmt.Sprintf("第 %d 周", segment.StartWeek)
		}
		return fmt.Sprintf("第 %d 周%s", segment.StartWeek, processHalfLabel(segment.Start))
	}
	if !segment.Partial {
		return fmt.Sprintf("第 %d–%d 周", segment.StartWeek, segment.EndWeek)
	}
	if segment.Start.Idx > 0 {
		return fmt.Sprintf("第 %d–%d 周（首周%s）", segment.StartWeek, segment.EndWeek, processHalfLabel(segment.Start))
	}
	return fmt.Sprintf("第 %d–%d 周（末周%s）", segment.StartWeek, segment.EndWeek, processHalfLabel(segment.End))
}

// SummarizeProcessSegments 生成单行阶段摘要，保留末段（通常为放假时间）。
func SummarizeProcessSegments(segments []ProcessSegment, max int, includeIdle bool) string {
	if max <= 0 {
		max = 4
	}
	items := make([]ProcessSegment, 0, len(segments))
	for _, seg := range segments {
		if includeIdle || seg.Group != "idle" {
			items = append(items, seg)
		}
	}
	if len(items) == 0 {
		return "全学期未安排"
	}
	formatItem := func(seg ProcessSegment) string {
		rangeText := FormatProcessWeekRange(seg)
		if idx := strings.Index(rangeText, "（"); idx >= 0 {
			rangeText = rangeText[:idx]
		}
		return seg.Short + " " + rangeText
	}
	if len(items) <= max {
		parts := make([]string, len(items))
		for i, seg := range items {
			parts[i] = formatItem(seg)
		}
		return strings.Join(parts, " · ")
	}
	parts := make([]string, 0, max+1)
	for i := 0; i < max-1; i++ {
		parts = append(parts, formatItem(items[i]))
	}
	parts = append(parts, "…", formatItem(items[len(items)-1]))
	return strings.Join(parts, " · ")
}

// ProcessTermProgress refers to the selected teaching-process sheet, not the account timetable.
type ProcessTermProgress struct {
	Phase string
	Week  int
}

func (p ProcessTermProgress) Label() string {
	switch p.Phase {
	case "active":
		return fmt.Sprintf("第 %d 周", p.Week)
	case "upcoming":
		return "该学期尚未开始"
	case "ended":
		return "该学期已结束"
	default:
		return "原表未覆盖今天"
	}
}
func ProcessTermOn(weeks []ProcessWeek, today Date) ProcessTermProgress {
	iso := today.String()
	first, last := "", ""
	for _, w := range weeks {
		if w.W < 1 || w.Mon == "" || w.Sun < w.Mon {
			continue
		}
		if iso >= w.Mon && iso <= w.Sun {
			return ProcessTermProgress{"active", w.W}
		}
		if first == "" || w.Mon < first {
			first = w.Mon
		}
		if w.Sun > last {
			last = w.Sun
		}
	}
	if first != "" && iso < first {
		return ProcessTermProgress{Phase: "upcoming"}
	}
	if last != "" && iso > last {
		return ProcessTermProgress{Phase: "ended"}
	}
	return ProcessTermProgress{Phase: "unknown"}
}

// ProcessWeekIndexOn returns the original one-based W column, not a slice offset.
func ProcessWeekIndexOn(weeks []ProcessWeek, today Date) (int, bool) {
	p := ProcessTermOn(weeks, today)
	return p.Week, p.Phase == "active"
}

// ProcessSnapshotEntry 是某一周各阶段在全校班级中的分布计数。
type ProcessSnapshotEntry struct {
	Key   string `json:"key"`
	Label string `json:"label"`
	Group string `json:"group"`
	Count int    `json:"count"`
}

// ProcessSnapshotAt 统计指定教学周各阶段的班级分布，按班级数降序排列。
func ProcessSnapshotAt(classes []ProcessClass, patterns []string, week int) []ProcessSnapshotEntry {
	if week < 1 {
		return nil
	}
	counts := make(map[string]*ProcessSnapshotEntry)
	for _, item := range classes {
		if item.PatternIndex < 0 || item.PatternIndex >= len(patterns) {
			continue
		}
		cells := DecodeProcessPattern(patterns[item.PatternIndex])
		if week-1 >= len(cells) {
			continue
		}
		rawCell := cells[week-1]
		parts := ProcessCellParts(rawCell)
		seen := make(map[string]bool, len(parts))
		for _, part := range parts {
			if seen[part.Key] {
				continue
			}
			seen[part.Key] = true
			entry, ok := counts[part.Key]
			if !ok {
				entry = &ProcessSnapshotEntry{
					Key:   part.Key,
					Label: part.Short,
					Group: part.Group,
				}
				counts[part.Key] = entry
			}
			entry.Count++
		}
	}
	out := make([]ProcessSnapshotEntry, 0, len(counts))
	for _, entry := range counts {
		out = append(out, *entry)
	}
	sort.SliceStable(out, func(i, j int) bool {
		if out[i].Count != out[j].Count {
			return out[i].Count > out[j].Count
		}
		return out[i].Key < out[j].Key
	})
	return out
}

// ProcessStageInsights 描述当前教学周所处阶段、下一阶段及距离放假的周数。
type ProcessStageInsights struct {
	Current          *ProcessSegment `json:"current"`
	CurrentRemaining int             `json:"currentRemaining"`
	CurrentElapsed   int             `json:"currentElapsed"`
	Next             *ProcessSegment `json:"next"`
	NextIn           int             `json:"nextIn"`
	Vacation         *ProcessSegment `json:"vacation"`
	VacationIn       int             `json:"vacationIn"`
	Remaining        int             `json:"remaining"`
}

// AnalyzeProcessStageInsights 计算当前周的阶段概览。
func AnalyzeProcessStageInsights(segments []ProcessSegment, week, weekCount int) ProcessStageInsights {
	var current *ProcessSegment
	if week > 0 {
		var fallback *ProcessSegment
		for i := range segments {
			seg := &segments[i]
			if week >= seg.StartWeek && week <= seg.EndWeek {
				if fallback == nil {
					fallback = seg
				}
				if seg.Group != "idle" {
					current = seg
					break
				}
			}
		}
		if current == nil {
			current = fallback
		}
	}

	var next *ProcessSegment
	var vacation *ProcessSegment
	for i := range segments {
		seg := &segments[i]
		if next == nil && seg.StartWeek > week && seg.Group != "idle" && seg.Key != "vacation" {
			next = seg
		}
		if vacation == nil && seg.Key == "vacation" && seg.EndWeek >= week {
			vacation = seg
		}
	}

	insights := ProcessStageInsights{
		Current:  copySegmentPtr(current),
		Next:     copySegmentPtr(next),
		Vacation: copySegmentPtr(vacation),
	}
	if current != nil {
		insights.CurrentRemaining = current.EndWeek - week + 1
		insights.CurrentElapsed = week - current.StartWeek + 1
	}
	if next != nil {
		insights.NextIn = next.StartWeek - week
	}
	if vacation != nil {
		insights.VacationIn = vacation.StartWeek - week
	}
	if weekCount > 0 {
		insights.Remaining = weekCount - week + 1
	}
	return insights
}

func copySegmentPtr(seg *ProcessSegment) *ProcessSegment {
	if seg == nil {
		return nil
	}
	copied := *seg
	return &copied
}

// ProcessStageStatus 返回阶段相对于给定周次的状态：unknown / past / upcoming / current。
func ProcessStageStatus(segment ProcessSegment, week int) string {
	if week <= 0 {
		return "unknown"
	}
	if week > segment.EndWeek {
		return "past"
	}
	if week < segment.StartWeek {
		return "upcoming"
	}
	return "current"
}

// ProcessPatternGroup 是按教学进程图案合并后的班级分组。
type ProcessPatternGroup struct {
	PatternIndex int              `json:"patternIndex"`
	Cells        []string         `json:"cells"`
	Segments     []ProcessSegment `json:"segments"`
	Classes      []ProcessClass   `json:"classes"`
	Summary      string           `json:"summary"`
	HasMine      bool             `json:"hasMine"`
	FirstWeek    int              `json:"firstWeek"`
}

// GroupClassesByPattern 按进程图案分组，按「我的班级置顶 → 班级数降序 → 首个有效周升序」排列。
func GroupClassesByPattern(classes []ProcessClass, patterns []string, myClassName string) []ProcessPatternGroup {
	byPattern := make(map[int]*ProcessPatternGroup)
	order := make([]int, 0)
	for _, item := range classes {
		idx := item.PatternIndex
		group, ok := byPattern[idx]
		if !ok {
			var encoded string
			if idx >= 0 && idx < len(patterns) {
				encoded = patterns[idx]
			}
			cells := DecodeProcessPattern(encoded)
			segs := BuildProcessSegments(cells)
			firstWeek := math.MaxInt
			for _, seg := range segs {
				if seg.Group != "idle" {
					firstWeek = seg.StartWeek
					break
				}
			}
			group = &ProcessPatternGroup{
				PatternIndex: idx,
				Cells:        cells,
				Segments:     segs,
				Summary:      SummarizeProcessSegments(segs, 4, false),
				FirstWeek:    firstWeek,
			}
			byPattern[idx] = group
			order = append(order, idx)
		}
		group.Classes = append(group.Classes, item)
		if myClassName != "" && item.Name == myClassName {
			group.HasMine = true
		}
	}

	out := make([]ProcessPatternGroup, 0, len(order))
	for _, idx := range order {
		out = append(out, *byPattern[idx])
	}
	sort.SliceStable(out, func(i, j int) bool {
		if out[i].HasMine != out[j].HasMine {
			return out[i].HasMine
		}
		if len(out[i].Classes) != len(out[j].Classes) {
			return len(out[i].Classes) > len(out[j].Classes)
		}
		return out[i].FirstWeek < out[j].FirstWeek
	})
	return out
}
