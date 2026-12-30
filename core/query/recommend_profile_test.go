package query_test

import (
	"encoding/json"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"testing"
)

func TestRecommendPolicyRejectsDifferentCachedProfile(t *testing.T) {
	rows, _ := json.Marshal([]model.ScoreRecord{{CourseID: "SYN-A", CourseName: "合成课程", Score: "88", Credit: 2, Property: "必修", Passed: true}})
	profile, _ := json.Marshal(model.Profile{StudentNumber: "SYNTHETIC-OLD-ID", College: "计算机科学与技术学院", Grade: "2024级", StudentType: "本科"})
	snapshot := model.NewFromPairs("/synthetic", map[string]string{model.KeySessionFlag: "true", model.KeySavedNumber: "SYNTHETIC-NEW-ID", model.KeyProfile: string(profile), model.KeyScores: string(rows)})
	s := query.New(snapshot, query.Clock{}, "test")
	for _, r := range []struct {
		status    string
		qualified *bool
	}{{s.Scores(query.Options{}).Stats.Recommend.Status, s.Scores(query.Options{}).Stats.Recommend.Qualified}, {s.Summary(query.Options{}).Stats.Recommend.Status, s.Summary(query.Options{}).Stats.Recommend.Qualified}} {
		if r.status != "rule-unknown" || r.qualified != nil {
			t.Fatal("previous account policy applied to new profile")
		}
	}
}
