package ui

import (
	"fmt"
	"image/png"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/egoist/mygo/ui"

	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
)

func TestScoreVisualMatrix(t *testing.T) {
	for _, v := range []struct {
		w, h int
		dark bool
	}{{1280, 960, false}, {1000, 1100, true}, {760, 1400, false}, {520, 1600, true}} {
		t.Run(fmt.Sprint(v.w), func(t *testing.T) {
			s := newFixtureState(t, true)
			if v.dark {
				s.SetThemeMode(app.ThemeModeDark)
			} else {
				s.SetThemeMode(app.ThemeModeLight)
			}
			s.Navigate("academic")
			tt := ui.NewTester(BuildView(s), v.w, v.h)
			tt.SetPreferences(ui.Preferences{ReduceMotion: true})
			tt.Frame()
			tt.Advance(time.Second)
			for _, title := range []string{"各学期 GPA 走势", "分数段分布（去重后）"} {
				if !tt.HasText(title) {
					t.Errorf("missing %s", title)
				}
			}
			// 每个非空分数段只有一门课，纵轴的零刻度只能出现一次。
			zeros := 0
			for _, text := range tt.Texts() {
				if text == "0 门" {
					zeros++
				}
			}
			if zeros != 1 {
				t.Errorf("zero tick count = %d, want 1", zeros)
			}
			if tt.FramePending() {
				t.Error("scores page did not settle with reduced motion")
			}
			if dir := os.Getenv("BETTERHRBUST_VISUAL_DIR"); dir != "" {
				if err := os.MkdirAll(dir, 0755); err != nil {
					t.Fatal(err)
				}
				f, err := os.Create(filepath.Join(dir, fmt.Sprintf("scores-%d.png", v.w)))
				if err != nil {
					t.Fatal(err)
				}
				defer f.Close()
				if err := png.Encode(f, tt.Image()); err != nil {
					t.Fatal(err)
				}
			}
		})
	}
}

func TestScoresPendingHasNoDistribution(t *testing.T) {
	dir := t.TempDir()
	snap := model.NewFromPairs(dir, map[string]string{
		model.KeySessionFlag: "true", model.KeySavedNumber: "2023010101",
		model.KeyScores: mustJSON(t, []model.ScoreRecord{{CourseID: "pending", CourseName: "未出分课程", Score: "", Pending: true, Credit: 3}}),
	})
	s := app.New(app.Options{DataDir: dir, ConfigPath: filepath.Join(dir, "config.json"), Snapshot: snap, ReduceMotion: true, DisableIO: true, RunAsync: func(f func()) { f() }})
	s.Navigate("academic")
	tt := ui.NewTester(BuildView(s), 1280, 960)
	tt.Frame()
	if !tt.HasText("暂无可统计的分数") || !tt.HasText("暂无可绘制的学期绩点数据") {
		t.Fatalf("missing chart empty states: %v", tt.Texts())
	}
}
