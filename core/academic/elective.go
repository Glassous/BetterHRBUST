package academic

import (
	"fmt"
	"sort"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/model"
)

// ElectiveSlotInput 表示待检测冲突的一段上课安排（由 campus.ElectiveArrangement 投影，避免 core/academic 依赖 core/campus）。
type ElectiveSlotInput struct {
	Day          int    `json:"day"`          // 1..7（周一..周日）
	SectionIndex int    `json:"sectionIndex"` // 大节序号 1..6（对应课表 COMBINE 模式）
	Weeks        string `json:"weeks"`        // 原文如 "2-17周" / "3-17单周"
	Room         string `json:"room"`
}

// ElectiveCourseInput 表示参与预检或冲突分析的候选课程摘要。
type ElectiveCourseInput struct {
	EPID             string              `json:"epid"`
	CourseCode       string              `json:"courseCode"`
	CourseName       string              `json:"courseName"`
	Prop             int                 `json:"prop"` // 0=必修, 1=限选, 2=任选
	Credit           float64             `json:"credit"`
	AreaID           string              `json:"areaId"`
	HasCapacity      bool                `json:"hasCapacity"`
	RemainCapability int                 `json:"remainCapability"`
	AlreadyTaken     bool                `json:"alreadyTaken"`
	Slots            []ElectiveSlotInput `json:"slots"`
}

// ElectiveConflict 描述一条精确的时间冲突。
type ElectiveConflict struct {
	Source       string `json:"source"` // "timetable" | "staged"
	OtherName    string `json:"otherName"`
	Day          int    `json:"day"`
	SectionIndex int    `json:"sectionIndex"`
	OverlapWeeks []int  `json:"overlapWeeks"`
}

// ElectiveCheckResult 描述一组候选课程的联合预检结论。
type ElectiveCheckResult struct {
	OK        bool               `json:"ok"`
	Blockers  []string           `json:"blockers"`
	Warnings  []string           `json:"warnings"`
	Conflicts []ElectiveConflict `json:"conflicts"`
}

// ElectiveGridCell 标识迷你冲突热力周网格里的单元格状态。
type ElectiveGridCell uint8

const (
	GridEmpty ElectiveGridCell = iota
	GridExisting
	GridCandidate
	GridConflict
)

// ParseElectiveWeekday 将中文星期（周一/周二/.../星期六/周日）转成 1..7；无法识别返回 0。
func ParseElectiveWeekday(raw string) int {
	text := strings.TrimSpace(raw)
	switch {
	case strings.Contains(text, "一"), text == "1":
		return 1
	case strings.Contains(text, "二"), text == "2":
		return 2
	case strings.Contains(text, "三"), text == "3":
		return 3
	case strings.Contains(text, "四"), text == "4":
		return 4
	case strings.Contains(text, "五"), text == "5":
		return 5
	case strings.Contains(text, "六"), text == "6":
		return 6
	case strings.Contains(text, "日"), strings.Contains(text, "天"), text == "7":
		return 7
	default:
		return 0
	}
}

// ParseElectiveSection 将「第一大节」..「第六大节」转成大节索引 1..6；无法识别返回 0。
func ParseElectiveSection(raw string) int {
	text := strings.TrimSpace(raw)
	switch {
	case strings.Contains(text, "第一") || strings.Contains(text, "1-2") || text == "1":
		return 1
	case strings.Contains(text, "第二") || strings.Contains(text, "3-4") || text == "2":
		return 2
	case strings.Contains(text, "第三") || strings.Contains(text, "5-6") || text == "3":
		return 3
	case strings.Contains(text, "第四") || strings.Contains(text, "7-8") || text == "4":
		return 4
	case strings.Contains(text, "第五") || strings.Contains(text, "9-10") || text == "5":
		return 5
	case strings.Contains(text, "第六") || strings.Contains(text, "11-12") || text == "6":
		return 6
	default:
		return 0
	}
}

// ParseElectiveGroupLetter 提取通识任选课组简称（A/B/C/D/E），非通识组返回空串。
func ParseElectiveGroupLetter(groupName string) string {
	for _, letter := range []string{"A", "B", "C", "D", "E"} {
		if strings.Contains(groupName, "简称"+letter+"类") || strings.Contains(groupName, "("+letter+"类)") {
			return letter
		}
	}
	return ""
}

// OverlapWeeks 计算两段周次表达式的交集教学周（1..26）。
func OverlapWeeks(exprA, exprB string) []int {
	var overlap []int
	for w := 1; w <= 26; w++ {
		if IsCourseActiveInWeek(exprA, w) && IsCourseActiveInWeek(exprB, w) {
			overlap = append(overlap, w)
		}
	}
	return overlap
}

// FormatWeekRanges 把离散教学周压缩成可读区间（如 [2,3,4,6] → "2-4,6周"）。
func FormatWeekRanges(weeks []int) string {
	if len(weeks) == 0 {
		return ""
	}
	sorted := append([]int(nil), weeks...)
	sort.Ints(sorted)
	var parts []string
	start, prev := sorted[0], sorted[0]
	for i := 1; i < len(sorted); i++ {
		if sorted[i] == prev+1 {
			prev = sorted[i]
			continue
		}
		if start == prev {
			parts = append(parts, fmt.Sprintf("%d", start))
		} else {
			parts = append(parts, fmt.Sprintf("%d-%d", start, prev))
		}
		start, prev = sorted[i], sorted[i]
	}
	if start == prev {
		parts = append(parts, fmt.Sprintf("%d", start))
	} else {
		parts = append(parts, fmt.Sprintf("%d-%d", start, prev))
	}
	return strings.Join(parts, ",") + "周"
}

// DetectElectiveConflicts 检测一门候选课程与已有课表、已暂存课程之间的时间冲突。
func DetectElectiveConflicts(
	candidate ElectiveCourseInput,
	timetableCells []model.TimetableCell,
	staged []ElectiveCourseInput,
) []ElectiveConflict {
	var conflicts []ElectiveConflict
	for _, slot := range candidate.Slots {
		if slot.Day < 1 || slot.Day > 7 || slot.SectionIndex < 1 || slot.SectionIndex > 6 {
			continue
		}
		for _, cell := range timetableCells {
			if cell.IsMovedOut || cell.IsCancelled {
				continue
			}
			if cell.Day != slot.Day || cell.SectionIndex != slot.SectionIndex {
				continue
			}
			overlap := OverlapWeeks(slot.Weeks, cell.Weeks)
			if len(overlap) > 0 {
				conflicts = append(conflicts, ElectiveConflict{
					Source:       "timetable",
					OtherName:    cell.CourseName,
					Day:          slot.Day,
					SectionIndex: slot.SectionIndex,
					OverlapWeeks: overlap,
				})
			}
		}
		for _, other := range staged {
			if other.EPID == candidate.EPID {
				continue
			}
			for _, os := range other.Slots {
				if os.Day != slot.Day || os.SectionIndex != slot.SectionIndex {
					continue
				}
				overlap := OverlapWeeks(slot.Weeks, os.Weeks)
				if len(overlap) > 0 {
					conflicts = append(conflicts, ElectiveConflict{
						Source:       "staged",
						OtherName:    other.CourseName,
						Day:          slot.Day,
						SectionIndex: slot.SectionIndex,
						OverlapWeeks: overlap,
					})
				}
			}
		}
	}
	return conflicts
}

// BuildConflictGrid 投影 5×7（或 6×7）迷你周网格，供 TUI 右栏与 CLI show 渲染。
// 返回索引 [sectionIdx 0..5][dayIdx 0..6]。
func BuildConflictGrid(timetableCells []model.TimetableCell, candidate ElectiveCourseInput) [6][7]ElectiveGridCell {
	var grid [6][7]ElectiveGridCell
	for _, cell := range timetableCells {
		if cell.IsMovedOut || cell.IsCancelled {
			continue
		}
		if cell.Day < 1 || cell.Day > 7 || cell.SectionIndex < 1 || cell.SectionIndex > 6 {
			continue
		}
		grid[cell.SectionIndex-1][cell.Day-1] = GridExisting
	}
	for _, slot := range candidate.Slots {
		if slot.Day < 1 || slot.Day > 7 || slot.SectionIndex < 1 || slot.SectionIndex > 6 {
			continue
		}
		r, c := slot.SectionIndex-1, slot.Day-1
		conflict := false
		for _, cell := range timetableCells {
			if cell.IsMovedOut || cell.IsCancelled {
				continue
			}
			if cell.Day == slot.Day && cell.SectionIndex == slot.SectionIndex && len(OverlapWeeks(slot.Weeks, cell.Weeks)) > 0 {
				conflict = true
				break
			}
		}
		if conflict {
			grid[r][c] = GridConflict
		} else if grid[r][c] == GridEmpty {
			grid[r][c] = GridCandidate
		}
	}
	return grid
}

// CheckElectiveSelection 执行零写入联合预检。
func CheckElectiveSelection(
	candidates []ElectiveCourseInput,
	batchMaxNum int,
	canAdd bool,
	crossCampusAllowed bool,
	studentAreaID string,
	maxFreeCredits float64,
	maxFreeAmount int,
	alreadyFreeCredits float64,
	alreadyFreeAmount int,
	timetableCells []model.TimetableCell,
) ElectiveCheckResult {
	res := ElectiveCheckResult{OK: true}
	if !canAdd {
		res.Blockers = append(res.Blockers, "当前选课阶段不允许新增选课")
	}
	if len(candidates) == 0 {
		res.Blockers = append(res.Blockers, "未指定任何候选课程")
	}
	if batchMaxNum > 0 && len(candidates) > batchMaxNum {
		res.Blockers = append(res.Blockers, fmt.Sprintf("超过单次批量上限（最多 %d 门，当前 %d 门）", batchMaxNum, len(candidates)))
	}

	var addFreeCredits float64
	addFreeAmount := 0
	for i, c := range candidates {
		if c.HasCapacity && c.RemainCapability <= 0 {
			res.Blockers = append(res.Blockers, fmt.Sprintf("「%s」课余量为 0，已满员", c.CourseName))
		}
		if !c.HasCapacity {
			res.Warnings = append(res.Warnings, fmt.Sprintf("「%s」服务端未返回容量，可能未排课或未开放", c.CourseName))
		}
		if c.AlreadyTaken {
			res.Warnings = append(res.Warnings, fmt.Sprintf("「%s」命中已修/已选课程清单", c.CourseName))
		}
		if !crossCampusAllowed && studentAreaID != "" && c.AreaID != "" && c.AreaID != studentAreaID {
			res.Blockers = append(res.Blockers, fmt.Sprintf("「%s」为跨校区课程，当前禁止跨校区选课", c.CourseName))
		}
		if c.Prop == 2 {
			addFreeCredits += c.Credit
			addFreeAmount++
		}
		conflicts := DetectElectiveConflicts(c, timetableCells, candidates[:i])
		res.Conflicts = append(res.Conflicts, conflicts...)
		for _, cf := range conflicts {
			label := "课表"
			if cf.Source == "staged" {
				label = "同批候选"
			}
			res.Warnings = append(res.Warnings, fmt.Sprintf("「%s」与%s「%s」在周%d第%d大节冲突（%s）",
				c.CourseName, label, cf.OtherName, cf.Day, cf.SectionIndex, FormatWeekRanges(cf.OverlapWeeks)))
		}
	}

	if maxFreeCredits > 0 && alreadyFreeCredits+addFreeCredits > maxFreeCredits+1e-9 {
		res.Blockers = append(res.Blockers, fmt.Sprintf("任选学分超限：当前 %.1f + 新增 %.1f > 上限 %.1f",
			alreadyFreeCredits, addFreeCredits, maxFreeCredits))
	}
	if maxFreeAmount > 0 && alreadyFreeAmount+addFreeAmount > maxFreeAmount {
		res.Blockers = append(res.Blockers, fmt.Sprintf("任选门数超限：当前 %d + 新增 %d > 上限 %d",
			alreadyFreeAmount, addFreeAmount, maxFreeAmount))
	}
	res.OK = len(res.Blockers) == 0
	return res
}
