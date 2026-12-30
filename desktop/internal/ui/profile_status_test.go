package ui

import (
	"path/filepath"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/egoist/mygo/ui"
)

func TestProfileStatusOnlyDisplaysVerifiedEvidence(t *testing.T) {
	for _, tc := range []struct {
		name    string
		profile model.Profile
		want    string
		forbid  string
	}{
		{"legacy", model.Profile{StudentNumber: "synthetic", RealName: "测试同学", Status: "在籍（注册）"}, "未记录", "在籍（注册）"},
		{"verified", model.Profile{StudentNumber: "synthetic", RealName: "测试同学", Status: "休学", StatusKnown: true}, "休学", "在籍（注册）"},
	} {
		t.Run(tc.name, func(t *testing.T) {
			dir := t.TempDir()
			s := app.New(app.Options{DataDir: dir, ConfigPath: filepath.Join(dir, "config.json"),
				Snapshot:     model.NewFromPairs(dir, map[string]string{model.KeySessionFlag: "true", model.KeyProfile: mustJSON(t, tc.profile)}),
				ReduceMotion: true, DisableIO: true, RunAsync: func(run func()) { run() }})
			s.Navigate("profile")
			for _, width := range []int{800, 1280} {
				for _, mode := range []app.ThemeMode{app.ThemeModeLight, app.ThemeModeDark} {
					s.SetThemeMode(mode)
					tt := ui.NewTester(BuildView(s), width, 900)
					if !tt.HasText("学籍状态") || !tt.HasText(tc.want) || tt.HasText(tc.forbid) {
						t.Fatalf("width=%d theme=%v unexpected status text", width, mode)
					}
					s.ProfileReveal = true
					tt.Frame()
					if !tt.HasText(tc.want) || tt.HasText(tc.forbid) {
						t.Fatal("reveal mode must also honor provenance")
					}
					s.ProfileReveal = false
				}
			}
		})
	}
}
