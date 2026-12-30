package screens_test

import (
	"encoding/json"
	"fmt"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/screens"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
	"strings"
	"testing"
	"time"
)

func TestRecommendPolicyTerminalStates(t *testing.T) {
	cases := []struct {
		status                 string
		known, pending, passed bool
	}{{"当前两项符合", true, false, true}, {"有条件未满足", true, false, false}, {"待确认", true, true, false}, {"规则待确认", false, false, true}}
	for _, c := range cases {
		for _, width := range []int{80, 120} {
			t.Run(fmt.Sprintf("%s/%d", c.status, width), func(t *testing.T) {
				profile := model.Profile{StudentNumber: "SYNTHETIC-ID", College: "计算机科学与技术学院", Grade: "2024级"}
				if c.known {
					profile.StudentType = "本科"
				}
				grade := "0"
				if c.passed {
					grade = "83"
				}
				if c.pending {
					grade = "99"
				}
				p, _ := json.Marshal(profile)
				r, _ := json.Marshal([]model.ScoreRecord{{CourseID: "SYN-A", CourseName: "合成课程甲", Year: "2026", Term: "秋", Score: grade, Credit: 2, Property: "必修", Pending: c.pending, Passed: c.passed}})
				snapshot := model.NewFromPairs("/synthetic", map[string]string{model.KeySessionFlag: "true", model.KeySavedNumber: "SYNTHETIC-ID", model.KeyProfile: string(p), model.KeyScores: string(r)})
				clock := query.Clock{Today: academic.Date{Year: 2026, Month: 11, Day: 13}, Location: time.FixedZone("CST", 8*3600)}
				service := query.New(snapshot, clock, "test")
				deps := ui.Deps{Service: service, Toolset: query.NewToolset(service), Config: config.Default(), Version: "test", Clock: clock, Themes: ui.NewThemeState(theme.New(theme.ANSI16, theme.TierASCII)), Readiness: service.Readiness()}
				screen := screens.NewScores(deps)
				screen.SetSize(width, 40)
				if cmd := screen.Init(); cmd != nil {
					screen, _ = screen.Update(cmd())
				}
				view := screen.View()
				if !strings.Contains(view, c.status) {
					t.Fatalf("missing %s in actual TUI: %s", c.status, view)
				}
				if c.known && width == 120 && !strings.Contains(view, "https://cs.hrbust.edu.cn/2026/1026/c3708a109329/pagem.htm") {
					t.Fatal("published source missing")
				}
				if !c.known && strings.Contains(view, "当前两项符合") {
					t.Fatal("unknown profile became qualified")
				}
				checkWidth(t, view, width)
			})
		}
	}
}
