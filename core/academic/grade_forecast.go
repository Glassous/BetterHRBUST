package academic

import (
	"encoding/json"
	"math"
	"regexp"
	"strconv"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/model"
	"golang.org/x/text/unicode/norm"
)

type AssessmentPart struct {
	Label  string `json:"label"`
	Weight int    `json:"weight"` // hundredths of one percent
}

var forecastNumber = regexp.MustCompile(`^[0-9]{1,3}(?:\.[0-9]{1,2})?$`)
var forecastHeader = regexp.MustCompile(`^(?:分散考核|集中考核|考核方式|成绩构成)\s*:\s*`)
var forecastPart = regexp.MustCompile(`^([\p{L}]{1,15})\s*:?\s*([0-9]{1,3}(?:\.[0-9]{1,2})?)\s*%`)

// ForecastHundredths rejects unknown grades and keeps 0 distinct from absent.
func ForecastHundredths(raw string) (int, bool) {
	s := strings.TrimSpace(raw)
	if !forecastNumber.MatchString(s) {
		return 0, false
	}
	parts := strings.SplitN(s, ".", 2)
	whole, _ := strconv.Atoi(parts[0])
	fraction := 0
	if len(parts) == 2 {
		fraction, _ = strconv.Atoi(parts[1] + strings.Repeat("0", 2-len(parts[1])))
	}
	n := whole*100 + fraction
	return n, n <= 10000
}
func ForecastManualTotal(raw string) *float64 {
	n, ok := ForecastHundredths(raw)
	if !ok {
		return nil
	}
	v := float64(n) / 100
	return &v
}

// AssessmentParts reads only complete, explicit additive formulas totaling 100%.
// Conditions such as a separate passing threshold cannot be silently discarded.
func AssessmentParts(raw string) []AssessmentPart {
	text := forecastHeader.ReplaceAllString(strings.TrimSpace(norm.NFKC.String(raw)), "")
	out := []AssessmentPart{}
	seen := map[string]bool{}
	sum := 0
	for text != "" {
		match := forecastPart.FindStringSubmatch(text)
		if match == nil {
			return []AssessmentPart{}
		}
		label := match[1]
		weight, ok := ForecastHundredths(match[2])
		if !ok || weight <= 0 || seen[label] {
			return []AssessmentPart{}
		}
		seen[label] = true
		sum += weight
		out = append(out, AssessmentPart{label, weight})
		text = strings.TrimSpace(text[len(match[0]):])
		if text != "" {
			r := []rune(text)
			if strings.ContainsRune("+,、;，；", r[0]) {
				text = strings.TrimSpace(string(r[1:]))
				if text == "" {
					return []AssessmentPart{}
				}
			}
		}
	}
	if sum != 10000 {
		return []AssessmentPart{}
	}
	return out
}

func ForecastWeightedTotal(parts []AssessmentPart, values map[string]string) *float64 {
	if len(parts) == 0 {
		return nil
	}
	numerator := 0
	for _, p := range parts {
		score, ok := ForecastHundredths(values[p.Label])
		if !ok {
			return nil
		}
		numerator += score * p.Weight
	}
	total := float64(numerator) / 1000000
	return &total
}

func ForecastTarget(parts []AssessmentPart, values map[string]string, target, unknown string) *int {
	goal, ok := ForecastHundredths(target)
	if !ok {
		return nil
	}
	need := goal * 10000
	weight := 0
	for _, p := range parts {
		if p.Label == unknown {
			weight = p.Weight
			continue
		}
		score, ok := ForecastHundredths(values[p.Label])
		if !ok {
			return nil
		}
		need -= score * p.Weight
	}
	if weight <= 0 {
		return nil
	}
	answer := max(0, (need+weight*100-1)/(weight*100))
	return &answer
}

type GradeProjection struct {
	Before   *float64 `json:"before"`
	After    *float64 `json:"after"`
	Repeated bool     `json:"repeated"`
}

func forecastRecordKey(id, name string) string {
	if key := strings.TrimSpace(id); key != "" {
		return key
	}
	return name
}
func forecastKnown(scores []model.ScoreRecord) []model.ScoreRecord {
	result := make([]model.ScoreRecord, 0, len(scores))
	for _, r := range scores {
		if !r.Pending && ParseScoreValue(r.Score).Estimated != nil {
			result = append(result, r)
		}
	}
	return result
}
func forecastRequired(scores []model.ScoreRecord) []model.ScoreRecord {
	result := []model.ScoreRecord{}
	for _, r := range Dedupe(scores) {
		if IsRequired(r.Property) && r.Credit > 0 && !math.IsInf(r.Credit, 0) && !math.IsNaN(r.Credit) {
			result = append(result, r)
		}
	}
	return result
}
func ForecastGPA(scores []model.ScoreRecord, course *model.CurrentCourse, total *float64) GradeProjection {
	known := forecastKnown(scores)
	actual := forecastRequired(known)
	result := GradeProjection{}
	if len(actual) > 0 {
		v := GPAOf(actual)
		result.Before = &v
	}
	if course == nil || total == nil || math.IsNaN(*total) || math.IsInf(*total, 0) || *total < 0 || *total > 100 ||
		forecastRecordKey(course.CourseID, course.CourseName) == "" || !IsRequired(course.Property) || !course.CreditKnown || course.Credit <= 0 || math.IsNaN(course.Credit) || math.IsInf(course.Credit, 0) {
		return result
	}
	key := forecastRecordKey(course.CourseID, course.CourseName)
	for _, r := range known {
		if forecastRecordKey(r.CourseID, r.CourseName) == key {
			result.Repeated = true
			break
		}
	}
	scenario := model.ScoreRecord{CourseID: course.CourseID, CourseSeq: course.CourseSeq, CourseName: course.CourseName, Property: course.Property, Credit: course.Credit,
		Score: strconv.FormatFloat(*total, 'f', -1, 64), Passed: *total >= 60}
	v := GPAOf(forecastRequired(append(known, scenario)))
	result.After = &v
	return result
}

type GradeForecastResult struct {
	Course     model.CurrentCourse `json:"course"`
	Parts      []AssessmentPart    `json:"parts"`
	Total      *float64            `json:"total"`
	Point      *float64            `json:"point"`
	TargetNeed *int                `json:"targetNeed"`
	Projection GradeProjection     `json:"projection"`
}

func GradeForecast(scores []model.ScoreRecord, course model.CurrentCourse, values map[string]string, manual, target, unknown string) GradeForecastResult {
	result := GradeForecastResult{Course: course, Parts: AssessmentParts(course.ExamWay)}
	if len(result.Parts) > 0 {
		result.Total = ForecastWeightedTotal(result.Parts, values)
		result.TargetNeed = ForecastTarget(result.Parts, values, target, unknown)
	} else {
		result.Total = ForecastManualTotal(manual)
	}
	if result.Total != nil {
		v := GradePoint(strconv.FormatFloat(*result.Total, 'f', -1, 64))
		result.Point = &v
	}
	result.Projection = ForecastGPA(scores, &course, result.Total)
	return result
}

// ForecastSnapshotSources independently establishes whether the cached lists
// can be read. A missing/corrupt score cache must not be treated as a true empty history.
type ForecastSnapshotSources struct {
	Courses          []model.CurrentCourse
	Scores           []model.ScoreRecord
	CoursesAvailable bool
	ScoresAvailable  bool
}

func ForecastSources(snapshot *model.Snapshot) ForecastSnapshotSources {
	var out ForecastSnapshotSources
	if snapshot == nil || strings.TrimSpace(snapshot.Profile().StudentNumber) == "" {
		return out
	}
	arrayLength := func(key string) (int, bool) {
		raw, ok := snapshot.Get(key)
		if !ok || !strings.HasPrefix(strings.TrimSpace(raw), "[") {
			return 0, false
		}
		var rows []map[string]any
		if json.Unmarshal([]byte(raw), &rows) != nil {
			return 0, false
		}
		for _, row := range rows {
			if row == nil {
				return 0, false
			}
		}
		return len(rows), true
	}
	out.Courses = append([]model.CurrentCourse{}, snapshot.CurrentCourses()...)
	// The historical generic decoder permits bool→number for other views.
	// Only verified numeric, finite credits may participate in this forecast.
	for i := range out.Courses {
		c := &out.Courses[i]
		if !c.CreditKnown || c.Credit < 0 || math.IsNaN(c.Credit) || math.IsInf(c.Credit, 0) {
			c.CreditKnown = false
			c.Credit = 0
		}
	}
	out.Scores = snapshot.Scores()
	if n, ok := arrayLength(model.KeyCurrentCourses); ok && n == len(out.Courses) {
		out.CoursesAvailable = true
	}
	if n, ok := arrayLength(model.KeyScores); ok && n == len(out.Scores) {
		out.ScoresAvailable = true
	}
	return out
}
