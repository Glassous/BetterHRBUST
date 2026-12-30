package academic

import (
	"encoding/json"
	"os"
	"reflect"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestRecommendStatusSharedVectors(t *testing.T) {
	raw, err := os.ReadFile("../../shared/recommend-status-vectors.json")
	if err != nil {
		t.Fatal(err)
	}
	type expected struct {
		PolicyID                                                                          *string
		Status                                                                            string
		Qualified, AllPassed, RetakeWithinLimit                                           *bool
		RetakeLimit                                                                       *int
		GPA                                                                               *float64
		CourseCount, ConfirmedCount, FailedCount, PendingCount, UnknownCount, RetakeCount int
	}
	var cases []struct {
		Name     string
		Profile  model.Profile
		Records  []model.ScoreRecord
		Expected expected
	}
	if err = json.Unmarshal(raw, &cases); err != nil {
		t.Fatal(err)
	}
	for _, c := range cases {
		t.Run(c.Name, func(t *testing.T) {
			stats := BuildAcademicStats(c.Records, c.Profile)
			r := stats.Recommend
			var policy *string
			if r.Policy != nil {
				policy = &r.Policy.ID
			}
			got := expected{policy, r.Status, r.Qualified, r.AllPassed, r.RetakeWithinLimit, r.RetakeLimit, r.GPA, r.CourseCount, r.ConfirmedCount, r.FailedCount, r.PendingCount, r.UnknownCount, r.RetakeCount}
			if !reflect.DeepEqual(got, c.Expected) {
				t.Errorf("got %+v, want %+v", got, c.Expected)
			}
			without := BuildAcademicStats(c.Records)
			if stats.GPA != without.GPA || stats.WeightedAvg != without.WeightedAvg || stats.FailedCount != without.FailedCount {
				t.Error("policy changed ordinary GPA or risk facts")
			}
		})
	}
}
