package academic

import (
	"math"
	"strconv"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/model"
)

// PlanGroupGap compares explicit catalogue targets with passing transcript
// entries by course code. A nil gap means the source set no target in that unit.
type PlanGroupGap struct {
	State     string   `json:"state"`
	CreditGap *float64 `json:"creditGap"`
	CountGap  *int     `json:"countGap"`
}

func PlanGroupKey(g model.PlanGroup) string {
	if s := strings.TrimSpace(g.ID); s != "" {
		return s
	}
	return strings.TrimSpace(g.Name)
}
func creditCents(x float64) (int, bool) {
	if math.IsNaN(x) || math.IsInf(x, 0) || x < 0 || x > 1e5 {
		return 0, false
	}
	v := x * 100
	r := math.Round(v)
	return int(r), math.Abs(v-r) < 1e-5
}
func PublishedPlanScore(s model.ScoreRecord) bool {
	if s.Pending {
		return false
	}
	switch strings.TrimSpace(s.Score) {
	case "", "未出", "待出", "待出分", "未出分", "待公布", "未录入", "缓考", "-", "--", "—":
		return false
	}
	return true
}
func IsPlanSummaryGroup(g model.PlanGroup) bool {
	switch strings.TrimSpace(g.Name) {
	case "总计", "合计", "全部课程", "毕业要求", "培养方案总计":
		return true
	}
	return false
}

func mayUseSoftwareRule(major string) bool {
	name := strings.ToLower(strings.TrimSpace(major))
	switch name {
	case "", "-", "--", "—", "未知", "未同步", "未登记", "080902":
		return true
	}
	return strings.Contains(name, "软件工程") || strings.Contains(name, "software engineering")
}
func ComparePlanGroups(groups []model.PlanGroup, scores []model.ScoreRecord, major string) map[string]PlanGroupGap {
	out := map[string]PlanGroupGap{}
	var passed []model.ScoreRecord
	known := false
	for _, s := range scores {
		if PublishedPlanScore(s) {
			known = true
			if s.Passed {
				passed = append(passed, s)
			}
		}
	}
	if !known {
		return out
	}
	owners := map[string]map[string]bool{}
	ids := map[string]int{}
	var active []model.PlanGroup
	for _, g := range groups {
		id := PlanGroupKey(g)
		if id == "" {
			continue
		}
		if IsPlanSummaryGroup(g) {
			continue
		}
		active = append(active, g)
		ids[id]++
		for _, c := range g.Courses {
			code := strings.TrimSpace(c.Code)
			if code != "" {
				if owners[code] == nil {
					owners[code] = map[string]bool{}
				}
				owners[code][id] = true
			}
		}
	}
	for _, g := range active {
		id := PlanGroupKey(g)
		out[id] = PlanGroupGap{State: "review"}
		target, valid := creditCents(g.RequiredCredits)
		if ids[id] != 1 || !valid || g.RequirementsKnown != nil && !*g.RequirementsKnown || g.RequiredCourses < 0 || target == 0 && g.RequiredCourses == 0 {
			continue
		}
		if IsProfessionalElectiveGroup(g.Name) && mayUseSoftwareRule(major) && g.RequiredCourses != 4 {
			state := "countPolicy"
			if g.RequiredCourses == 0 {
				state = "countUnknown"
			}
			out[id] = PlanGroupGap{State: state}
			continue
		}
		listed := map[string]int{}
		names := map[string]bool{}
		earned := map[string]int{}
		sum := 0
		good := true
		for _, c := range g.Courses {
			code := strings.TrimSpace(c.Code)
			v, ok := creditCents(c.Credit)
			names[strings.TrimSpace(c.Name)] = true
			prev, dup := listed[code]
			if code == "" || !ok || len(owners[code]) != 1 || dup && prev != v {
				good = false
				break
			}
			if !dup {
				listed[code] = v
				sum += v
			}
		}
		if !good || len(listed) == 0 || len(listed) < g.RequiredCourses || sum < target {
			continue
		}
		total := 0
		for _, s := range passed {
			code := strings.TrimSpace(s.CourseID)
			planned, inGroup := listed[code]
			if !inGroup {
				name, group := strings.TrimSpace(s.CourseName), strings.TrimSpace(s.CourseGroup)
				if code == "" && name != "" && names[name] || group != "" && group == strings.TrimSpace(g.Name) {
					good = false
					break
				}
				continue
			}
			v, ok := creditCents(s.Credit)
			prev, dup := earned[code]
			if !ok || v == 0 && planned > 0 || dup && prev != v {
				good = false
				break
			}
			if !dup {
				earned[code] = v
				total += v
			}
		}
		if !good {
			continue
		}
		row := PlanGroupGap{State: "met"}
		if target > 0 {
			x := float64(max(0, target-total)) / 100
			row.CreditGap = &x
			if x > 0 {
				row.State = "gap"
			}
		}
		if g.RequiredCourses > 0 {
			x := max(0, g.RequiredCourses-len(earned))
			row.CountGap = &x
			if x > 0 {
				row.State = "gap"
			}
		}
		out[id] = row
	}
	return out
}
func (g PlanGroupGap) Label() string {
	switch g.State {
	case "review":
		return "课组要求或课程归属待核对"
	case "countPolicy":
		return "教务门数与软件工程旧版的 4 门口径不同，需核对本届方案"
	case "countUnknown":
		return "教务只列了学分，软件工程旧版另有门数要求，需核对本届方案"
	case "met":
		return "已达到本组列明的要求"
	case "gap":
		var parts []string
		if g.CreditGap != nil && *g.CreditGap > 0 {
			parts = append(parts, strconv.FormatFloat(*g.CreditGap, 'f', -1, 64)+" 学分")
		}
		if g.CountGap != nil && *g.CountGap > 0 {
			parts = append(parts, strconv.Itoa(*g.CountGap)+" 门")
		}
		return "按已出成绩还差 " + strings.Join(parts, "、")
	}
	return ""
}

// PlanGroupRequirementLabel names only the targets actually present in the curriculum.
func PlanGroupRequirementLabel(g model.PlanGroup) string {
	fields := []string{}
	if g.RequirementsKnown == nil || *g.RequirementsKnown {
		if g.RequiredCredits > 0 {
			fields = append(fields, strconv.FormatFloat(g.RequiredCredits, 'f', -1, 64)+" 学分")
		}
		if g.RequiredCourses > 0 {
			label := strconv.Itoa(g.RequiredCourses) + " 门"
			known := true
			codes := map[string]bool{}
			for _, c := range g.Courses {
				code := strings.TrimSpace(c.Code)
				if code == "" {
					known = false
					break
				}
				codes[code] = true
			}
			if known && IsProfessionalElectiveGroup(g.Name) && len(codes) > g.RequiredCourses {
				label = strconv.Itoa(len(codes)) + " 选 " + strconv.Itoa(g.RequiredCourses)
			}
			fields = append(fields, label)
		}
	}
	if len(fields) == 0 {
		return "教务方案未列明学分或门数要求"
	}
	return strings.Join(fields, " · ")
}
