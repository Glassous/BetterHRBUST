package ui

import (
	"fmt"
	"path/filepath"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/egoist/mygo/ui"
)

// Exercise the production grade screen and source-link click using only fictional records.
func TestRecommendConditionVisualStates(t *testing.T) {
	cases := []struct {
		name, status string
		records      []model.ScoreRecord
		matched      bool
	}{
		{"pass", "当前两项符合", []model.ScoreRecord{{CourseID: "SYN-R", CourseName: "合成课甲", Score: "81", Credit: 3, Property: "必修", Passed: true}}, true},
		{"fail", "有条件未满足", []model.ScoreRecord{{CourseID: "SYN-L", CourseName: "合成限选课乙", Score: "35", Credit: 2, Property: "限选"}}, true},
		{"pending", "待确认", []model.ScoreRecord{{CourseID: "SYN-P", CourseName: "合成待出分课丙", Score: "99", Credit: 2, Property: "必修", Pending: true}}, true},
		{"unknown", "规则待确认", []model.ScoreRecord{{CourseID: "SYN-R", CourseName: "合成课甲", Score: "81", Credit: 3, Property: "必修", Passed: true}}, false},
	}
	for _, c := range cases {
		for _, window := range []struct {
			w, h int
			dark bool
		}{{1280, 960, false}, {520, 1600, true}} {
			t.Run(fmt.Sprintf("%s/%d", c.name, window.w), func(t *testing.T) {
				dir := t.TempDir()
				profile := model.Profile{StudentNumber: "SYNTHETIC-ID", RealName: "合成学生", College: "计算机科学与技术学院", Grade: "2024级", StudentType: "本科"}
				if !c.matched {
					profile.StudentType = ""
				}
				snap := model.NewFromPairs(dir, map[string]string{model.KeySessionFlag: "true", model.KeySavedNumber: "SYNTHETIC-ID", model.KeyProfile: mustJSON(t, profile), model.KeyScores: mustJSON(t, c.records)})
				s := app.New(app.Options{DataDir: dir, ConfigPath: filepath.Join(dir, "config.json"), Snapshot: snap, ReduceMotion: true, DisableIO: true, RunAsync: func(f func()) { f() }})
				if window.dark {
					s.SetThemeMode(app.ThemeModeDark)
				} else {
					s.SetThemeMode(app.ThemeModeLight)
				}
				var opened string
				s.OpenInAppFn = func(url, title string) error { opened = url; return nil }
				s.Navigate("academic")
				tt := ui.NewTester(BuildView(s), window.w, window.h)
				tt.SetPreferences(ui.Preferences{ReduceMotion: true})
				tt.Frame()
				tt.Advance(time.Second)
				if !tt.HasText(c.status) {
					t.Fatalf("expected %s: %v", c.status, tt.Texts())
				}
				if c.matched {
					if !tt.HasText("计算机学院 · 2024级起") || !tt.HasText("不含排名及其他资格条件") {
						t.Fatalf("rule scope missing: %v", tt.Texts())
					}
					if err := tt.Click("学院细则 · 2026-10-26"); err != nil {
						t.Fatal(err)
					}
					if opened != "https://cs.hrbust.edu.cn/2026/1026/c3708a109329/pagem.htm" {
						t.Errorf("incorrect policy source %s", opened)
					}
				} else if tt.HasText("学院细则 · 2026-10-26") || tt.HasText("当前两项符合") {
					t.Fatal("unknown profile presented a published qualification")
				}
			})
		}
	}
}
