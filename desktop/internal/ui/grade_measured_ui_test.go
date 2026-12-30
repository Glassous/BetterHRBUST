package ui

import (
	"fmt"
	"image/png"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/egoist/mygo/ui"
)

// The same production score page must show a missing measurement separately
// from released zero in both an expanded and a compact desktop window.
func TestMeasuredGradeVisualStates(t *testing.T) {
	for _, window := range []struct {
		width, height int
		dark          bool
	}{{1280, 960, false}, {520, 1600, true}} {
		for _, released := range []bool{false, true} {
			t.Run(fmt.Sprintf("%d/released=%t", window.width, released), func(t *testing.T) {
				dir := t.TempDir()
				records := []model.ScoreRecord{{CourseID: "SYN-PENDING", CourseName: "合成待出分课", Year: "2026", Term: "秋", Score: "99", Pending: true, Credit: 3, Property: "必修"}}
				if released {
					records = append(records, model.ScoreRecord{CourseID: "SYN-ZERO", CourseName: "合成零分课", Year: "2026", Term: "春", Score: "0", Credit: 2, Property: "必修"})
				}
				snap := model.NewFromPairs(dir, map[string]string{model.KeySessionFlag: "true", model.KeySavedNumber: "SYNTHETIC-ID", model.KeyScores: mustJSON(t, records)})
				s := app.New(app.Options{DataDir: dir, ConfigPath: filepath.Join(dir, "config.json"), Snapshot: snap, ReduceMotion: true, DisableIO: true, RunAsync: func(f func()) { f() }})
				if window.dark {
					s.SetThemeMode(app.ThemeModeDark)
				} else {
					s.SetThemeMode(app.ThemeModeLight)
				}
				s.Navigate("academic")
				tester := ui.NewTester(BuildView(s), window.width, window.height)
				tester.SetPreferences(ui.Preferences{ReduceMotion: true})
				tester.Frame()
				tester.Advance(time.Second)
				if !tester.HasText("99·待出分") {
					t.Fatalf("pending score label absent: %v", tester.Texts())
				}
				if released {
					if !tester.HasText("0.00") || !tester.HasText("已出分 1 / 2 门必修课") || tester.HasText("暂无可统计的分数") {
						t.Fatalf("real zero hidden: %v", tester.Texts())
					}
				} else {
					if tester.HasText("0.00") || !tester.HasText("全部通过：待出分") || !tester.HasText("已出分 0 / 1 门必修课") || !tester.HasText("暂无可绘制的学期绩点数据") || !tester.HasText("暂无可统计的分数") {
						t.Fatalf("pending presented as zero: %v", tester.Texts())
					}
				}
				if dir := os.Getenv("BETTERHRBUST_VISUAL_DIR"); dir != "" {
					f, e := os.Create(filepath.Join(dir, fmt.Sprintf("measured-%d-%t.png", window.width, released)))
					if e != nil {
						t.Fatal(e)
					}
					defer f.Close()
					if e = png.Encode(f, tester.Image()); e != nil {
						t.Fatal(e)
					}
				}
			})
		}
	}
}
