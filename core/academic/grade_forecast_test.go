package academic

import (
	"encoding/json"
	"math"
	"os"
	"reflect"
	"strconv"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestGradeForecastSharedVectors(t *testing.T) {
	var cases struct {
		Assessments []struct {
			Raw, Target, Unknown string
			Values               map[string]string
			Parts                [][]any
			Total                *float64
			Need                 *int
		}
		Manual []struct {
			Raw   string
			Total *float64
		}
		Projection []struct {
			Name                 string
			Scores               []model.ScoreRecord
			Course               model.CurrentCourse
			Total, Before, After *float64
			Repeated             bool
		}
	}
	b, e := os.ReadFile("../../shared/grade-forecast-vectors.json")
	if e != nil {
		t.Fatal(e)
	}
	if e = json.Unmarshal(b, &cases); e != nil {
		t.Fatal(e)
	}
	near := func(a, b *float64) bool {
		return a == nil && b == nil || a != nil && b != nil && math.Abs(*a-*b) < 1e-8
	}
	for _, row := range cases.Assessments {
		parts := AssessmentParts(row.Raw)
		got := [][]any{}
		for _, p := range parts {
			got = append(got, []any{p.Label, float64(p.Weight)})
		}
		if !reflect.DeepEqual(got, row.Parts) || !near(ForecastWeightedTotal(parts, row.Values), row.Total) || !reflect.DeepEqual(ForecastTarget(parts, row.Values, row.Target, row.Unknown), row.Need) {
			t.Fatalf("%q: %+v", row.Raw, parts)
		}
	}
	for _, row := range cases.Manual {
		if !near(ForecastManualTotal(row.Raw), row.Total) {
			t.Fatal(row.Raw)
		}
	}
	for _, row := range cases.Projection {
		row.Course.CreditKnown = true
		got := ForecastGPA(row.Scores, &row.Course, row.Total)
		if !near(got.Before, row.Before) || !near(got.After, row.After) || got.Repeated != row.Repeated {
			t.Fatalf("%s: %+v", row.Name, got)
		}
	}
}
func TestForecastTargetAgainstIntegerEnumeration(t *testing.T) {
	parts := AssessmentParts("报告33.33%+期末66.67%")
	for a := 0; a <= 100; a += 4 {
		for goal := 0; goal <= 100; goal++ {
			got := ForecastTarget(parts, map[string]string{"报告": strconv.Itoa(a)}, strconv.Itoa(goal), "期末")
			first := 101
			for x := 0; x <= 100; x++ {
				if a*3333+x*6667 >= goal*10000 {
					first = x
					break
				}
			}
			if got == nil || first <= 100 && *got != first || first > 100 && *got <= 100 {
				t.Fatalf("a=%d goal=%d need=%v", a, goal, got)
			}
		}
	}
}

func TestForecastCourseCreditKnownFromSource(t *testing.T) {
	snap := model.NewFromPairs("fixture", map[string]string{model.KeyProfile: `{"studentNumber":"A"}`, model.KeyCurrentCourses: `[
        {"courseId":"A","courseName":"甲","credit":true,"property":"必修"},
        {"courseId":"B","courseName":"乙","credit":"NaN","property":"必修"},
        {"courseId":"C","courseName":"丙","credit":2,"property":"必修"}]`})
	courses := ForecastSources(snap).Courses
	if len(courses) != 3 {
		t.Fatal(courses)
	}
	for _, course := range courses[:2] {
		if course.CreditKnown || course.Credit != 0 {
			t.Fatal(course)
		}
		total := 80.0
		if ForecastGPA(nil, &course, &total).After != nil {
			t.Fatal("invented credit")
		}
	}
	if !courses[2].CreditKnown || courses[2].Credit != 2 {
		t.Fatal(courses[2])
	}
	if snap.CurrentCourses()[0].Credit != 1 {
		t.Fatal("existing raw model was mutated")
	}
}
