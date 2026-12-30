package academic

import (
	"fmt"
	"regexp"
	"strconv"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/model"
)

// RecommendPolicy is a cohort-specific published policy, not a school-wide assumption.
type RecommendPolicy struct {
	ID        string `json:"id"`
	Title     string `json:"title"`
	Date      string `json:"date"`
	Reference string `json:"reference"`
}

var recommendGradePattern = regexp.MustCompile(`^(\d{4})\s*级?$`)

func RecommendPolicyFor(profile model.Profile) *RecommendPolicy {
	grade := recommendGradePattern.FindStringSubmatch(strings.TrimSpace(profile.Grade))
	studentType := strings.TrimSpace(profile.StudentType)
	if strings.TrimSpace(profile.College) != "计算机科学与技术学院" || len(grade) != 2 || !strings.Contains(studentType, "本科") || strings.Contains(studentType, "非本科") || strings.Contains(studentType, "研究生") {
		return nil
	}
	year, _ := strconv.Atoi(grade[1])
	if year < 2024 {
		return nil
	}
	return &RecommendPolicy{ID: "hrbust-cs-2024", Title: "计算机学院 · 2024级起", Date: "2026-10-26", Reference: "https://cs.hrbust.edu.cn/2026/1026/c3708a109329/pagem.htm"}
}

func recommendCourseType(row model.ScoreRecord) string {
	p := strings.TrimSpace(row.Property)
	switch {
	case strings.Contains(p, "必修"):
		return "required"
	case strings.Contains(p, "限选"):
		return "limited"
	case strings.Contains(p, "任选") || strings.Contains(p, "公选"):
		return "elective"
	default:
		return "unknown"
	}
}
func knownBool(value bool) *bool { return &value }

// BuildRecommendStatus checks only the two academic requirements in Article 4.
// Pending records never replace a released attempt; retake markers still use the full history.
func BuildRecommendStatus(scores []model.ScoreRecord, profile model.Profile) RecommendStats {
	deduped := Dedupe(scores)
	released := map[string][]model.ScoreRecord{}
	for _, row := range scores {
		if !row.Pending {
			released[CourseKey(row)] = append(released[CourseKey(row)], row)
		}
	}
	for i, row := range deduped {
		if row.Pending && len(released[CourseKey(row)]) > 0 {
			best := Dedupe(released[CourseKey(row)])[0]
			best.IsRetake = row.IsRetake
			best.RecordCount = row.RecordCount
			deduped[i] = best
		}
	}
	result := RecommendStats{Policy: RecommendPolicyFor(profile), Status: "rule-unknown"}
	retakes := map[string]bool{}
	checkedPending := false
	for _, row := range deduped {
		typ := recommendCourseType(row)
		checked := IsRequired(row.Property) && row.Credit > 0
		if result.Policy != nil {
			checked = typ == "required" || typ == "limited"
			if typ == "unknown" || strings.TrimSpace(row.CourseID) == "" {
				result.UnknownCount++
			}
		}
		if result.Policy != nil || checked {
			if row.Pending {
				result.PendingCount++
			}
			if row.IsRetake {
				retakes[CourseKey(row)] = true
			}
		}
		if !checked {
			continue
		}
		result.CourseCount++
		if row.Pending {
			checkedPending = true
			continue
		}
		result.ConfirmedCount++
		if !row.Passed {
			result.FailedCount++
		}
	}
	if result.Policy != nil {
		for _, row := range scores {
			if CourseKey(row) == "" {
				result.UnknownCount++
			}
			if recommendCourseType(row) == "elective" && !row.Pending && !row.Passed {
				retakes[CourseKey(row)] = true
			}
		}
	}
	delete(retakes, "")
	result.RetakeCount = len(retakes)
	if result.Policy != nil {
		limit := RecommendRetakeLimit
		result.RetakeLimit = &limit
		result.RetakeWithinLimit = knownBool(result.RetakeCount <= limit)
	}
	if result.FailedCount > 0 {
		result.AllPassed = knownBool(false)
	} else if result.ConfirmedCount > 0 && !checkedPending && result.UnknownCount == 0 {
		result.AllPassed = knownBool(true)
	}
	if result.Policy != nil && ((result.AllPassed != nil && !*result.AllPassed) || !*result.RetakeWithinLimit) {
		result.Qualified = knownBool(false)
	} else if result.Policy != nil && result.AllPassed != nil && *result.AllPassed && result.PendingCount == 0 && result.UnknownCount == 0 {
		result.Qualified = knownBool(true)
	}
	if result.Policy != nil {
		result.Status = "pending"
		if result.Qualified != nil {
			if *result.Qualified {
				result.Status = "met"
			} else {
				result.Status = "unmet"
			}
		}
	}
	return result
}
func (r RecommendStats) StatusLabel() string {
	switch r.Status {
	case "met":
		return "当前两项符合"
	case "unmet":
		return "有条件未满足"
	case "pending":
		return "待确认"
	default:
		return "规则待确认"
	}
}
func (r RecommendStats) ScopeLabel() string {
	if r.Policy != nil {
		return r.Policy.Title
	}
	return "未匹配学院细则 · 必修记录"
}
func (r RecommendStats) RetakeText() string {
	if r.CourseCount == 0 && r.RetakeCount == 0 {
		return "—"
	}
	if r.RetakeLimit != nil {
		return fmt.Sprintf("%d/%d 门", r.RetakeCount, *r.RetakeLimit)
	}
	return fmt.Sprintf("%d 门", r.RetakeCount)
}
func (r RecommendStats) RetakeLabel() string {
	if r.Policy != nil {
		return "补考/重修（含不合格任选）"
	}
	return "已记录必修补考/重修"
}
func (r RecommendStats) PassText() string {
	if r.FailedCount > 0 {
		return fmt.Sprintf("%d 门未通过", r.FailedCount)
	}
	if r.ConfirmedCount > 0 {
		return "已确认成绩均合格"
	}
	return "暂无已确认成绩"
}
func (r RecommendStats) PendingText() string {
	parts := []string{}
	if r.PendingCount > 0 {
		parts = append(parts, fmt.Sprintf("待出分 %d 门", r.PendingCount))
	}
	if r.UnknownCount > 0 {
		parts = append(parts, fmt.Sprintf("课程信息待核对 %d 门", r.UnknownCount))
	}
	return strings.Join(parts, " · ")
}
