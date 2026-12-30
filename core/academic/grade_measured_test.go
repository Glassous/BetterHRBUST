package academic

import (
	"encoding/json"
	"math"
	"os"
	"reflect"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/model"
)

// All calculator implementations run the same language-neutral cases. The chart
// assertions execute the actual Go implementation used by desktop and TUI.
func TestMeasuredGradesSharedVectors(t *testing.T) {
	raw, err := os.ReadFile("../../shared/grade-measured-vectors.json")
	if err != nil {
		t.Fatal(err)
	}
	type point struct {
		Label   string
		GPA     float64
		Count   int
		Credits float64
	}
	type expected struct {
		GPAAvailable               bool
		GPA, WeightedAvg           float64
		GradedCourseCount          int
		GradedCredits              float64
		ExcellentRate, FailedCount int
		DegreeIDs                  []string
		DegreeGPA                  float64
		Trend                      []point
		Distribution               []float64
		BestScore                  map[string]string
	}
	var vectors []struct {
		Name     string
		Records  []model.ScoreRecord
		Expected expected
	}
	if err := json.Unmarshal(raw, &vectors); err != nil {
		t.Fatal(err)
	}
	for _, v := range vectors {
		t.Run(v.Name, func(t *testing.T) {
			e := v.Expected
			s := BuildAcademicStats(v.Records)
			close := func(name string, got, want float64) {
				t.Helper()
				if math.Abs(got-want) > 1e-8 {
					t.Errorf("%s: got %v, want %v", name, got, want)
				}
			}
			if s.GPAAvailable != e.GPAAvailable || s.GradedCourseCount != e.GradedCourseCount || s.ExcellentRate != e.ExcellentRate || s.FailedCount != e.FailedCount {
				t.Errorf("stats: %+v, expected %+v", s, e)
			}
			close("gpa", s.GPA, e.GPA)
			close("avg", s.WeightedAvg, e.WeightedAvg)
			close("credits", s.GradedCredits, e.GradedCredits)
			close("degree GPA", s.Degree.GPA, e.DegreeGPA)
			ids := []string{}
			for _, rec := range DegreeCourses(v.Records) {
				ids = append(ids, rec.CourseID)
			}
			if !reflect.DeepEqual(ids, e.DegreeIDs) {
				t.Errorf("degree ids %v, expected %v", ids, e.DegreeIDs)
			}
			for _, rec := range Dedupe(v.Records) {
				if best, ok := e.BestScore[rec.CourseID]; ok && rec.Score != best {
					t.Errorf("best %s grade %q not %q", rec.CourseID, rec.Score, best)
				}
			}
			trend := SemesterGPATrend(v.Records)
			if len(trend) != len(e.Trend) {
				t.Fatalf("trend %v, want %v", trend, e.Trend)
			}
			for i, pt := range trend {
				w := e.Trend[i]
				if pt.FullLabel != w.Label || pt.Count != w.Count {
					t.Errorf("trend point %v want %v", pt, w)
				}
				close("trend gpa", pt.GPA, w.GPA)
				close("trend credits", pt.Credits, w.Credits)
			}
			_, counts := ScoreDistribution(v.Records)
			if !reflect.DeepEqual(counts, e.Distribution) {
				t.Errorf("distribution %v, want %v", counts, e.Distribution)
			}
		})
	}
}
