package academic

import (
	"testing"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestSemesterGPATrendAndScoreDistribution(t *testing.T) {
	scores := []model.ScoreRecord{
		{Year: "2024", Term: "秋", CourseID: "C1", CourseName: "高数", Score: "92", Credit: 4, Property: "必修", Passed: true},
		{Year: "2025", Term: "春", CourseID: "C2", CourseName: "线代", Score: "82", Credit: 3, Property: "必修", Passed: true},
		{Year: "2025", Term: "春", CourseID: "C3", CourseName: "离散", Score: "55", Credit: 3, Property: "必修", Passed: false},
	}

	trend := SemesterGPATrend(scores)
	if len(trend) != 2 {
		t.Fatalf("expected 2 semesters in GPA trend, got %d", len(trend))
	}
	if trend[0].Label != "24秋" || trend[1].Label != "25春" {
		t.Fatalf("unexpected semester ordering: %+v", trend)
	}

	labels, counts := ScoreDistribution(scores)
	if len(labels) != 5 || counts[0] != 1 || counts[3] != 1 || counts[4] != 1 {
		t.Fatalf("unexpected score distribution: labels=%v counts=%v", labels, counts)
	}
}
