package cli

import (
	"encoding/json"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"strings"
	"testing"
)

func TestRecommendPolicyTextAndJSON(t *testing.T) {
	raw, _ := json.Marshal([]model.ScoreRecord{{CourseID: "SYN-A", CourseName: "合成课程甲", Score: "83", Credit: 2, Property: "必修", Passed: true}})
	for _, known := range []bool{false, true} {
		profile := model.Profile{StudentNumber: "SYNTHETIC-ID", College: "计算机科学与技术学院", Grade: "2024级"}
		if known {
			profile.StudentType = "本科"
		}
		p, _ := json.Marshal(profile)
		snapshot := model.NewFromPairs("/synthetic", map[string]string{model.KeySessionFlag: "true", model.KeySavedNumber: "SYNTHETIC-ID", model.KeyProfile: string(p), model.KeyScores: string(raw)})
		service := query.New(snapshot, query.Clock{Today: academic.Date{Year: 2026, Month: 11, Day: 13}}, "test")
		data := service.Scores(query.Options{})
		out, buffer := CapturePrinter()
		renderScoresText(out, service, data)
		text := buffer.String()
		payload, _ := json.Marshal(data.Stats.Recommend)
		if !strings.Contains(string(payload), `"gpa":null`) {
			t.Fatal("ordinary GPA cannot stand in for recommendation GPA")
		}
		if known {
			if !strings.Contains(text, "当前两项符合") || !strings.Contains(text, "https://cs.hrbust.edu.cn/2026/1026/c3708a109329/pagem.htm") || !strings.Contains(string(payload), `"qualified":true`) || !strings.Contains(string(payload), `"retakeLimit":2`) || !strings.Contains(string(payload), `"retakeWithinLimit":true`) {
				t.Fatalf("known policy missing from CLI/JSON: %s", text)
			}
		} else if !strings.Contains(text, "规则待确认") || strings.Contains(text, "当前两项符合") || strings.Contains(text, "https://cs.hrbust.edu.cn") || !strings.Contains(string(payload), `"qualified":null`) || !strings.Contains(string(payload), `"retakeLimit":null`) || !strings.Contains(string(payload), `"retakeWithinLimit":null`) {
			t.Fatalf("unknown policy became qualification: %s", text)
		}
	}
}
