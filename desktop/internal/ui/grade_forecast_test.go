package ui

import (
	"image/png"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/egoist/mygo/ui"
)

func TestDesktopGradeForecastEntry(t *testing.T) {
	dir := t.TempDir()
	pairs := map[string]string{
		model.KeyProfile: `{"studentNumber":"A"}`, model.KeySessionFlag: "true",
		model.KeyCurrentCourses: `[{"courseId":"Q","courseName":"软件质量","property":"必修","credit":2,"examWay":"平时20%+期末60%+实验20%"}]`,
		model.KeyScores:         `[{"courseId":"B","courseName":"算法","score":"70","property":"必修","credit":3,"passed":true}]`,
	}
	s := app.New(app.Options{DataDir: dir, ConfigPath: filepath.Join(dir, "config.json"), Snapshot: model.NewFromPairs(dir, pairs), ReduceMotion: true, DisableIO: true, RunAsync: func(f func()) { f() }})
	s.Navigate("academic")
	tt := ui.NewTester(BuildView(s), 1280, 1400)
	tt.Frame()
	if err := tt.Click("打开成绩试算"); err != nil {
		t.Fatal(err, tt.Texts())
	}
	tt.Frame()
	if !tt.HasText("期末要考多少？") || !tt.HasText("目标总评") {
		t.Fatal(tt.Texts())
	}
	input := func(label, value string) {
		t.Helper()
		b, ok := tt.Find(label)
		if !ok {
			t.Fatal(label, tt.Texts())
		}
		tt.ClickAt(b.X+b.W*.5, b.Y+b.H+20)
		tt.Frame()
		if active, _ := tt.TextInputActive(); !active {
			t.Fatal("forecast input not focused", label, b, tt.Texts())
		}
		tt.Type(value)
		tt.Frame()
	}
	input("平时 · 20%", "90")
	input("实验 · 20%", "80")
	tt.Advance(100 * time.Millisecond)
	tt.Frame()
	if s.GradeForecast.ComponentScores()["平时"] != "90" || s.GradeForecast.ComponentScores()["实验"] != "80" || !tt.HasText("期末 至少 77 分") {
		t.Fatal(s.GradeForecast.ComponentScores(), tt.Texts())
	}
	input("期末 · 60%", "77")
	tt.Frame()
	for _, want := range []string{"80.20 分", "试算必修 GPA", "2.41", "已出分必修 GPA · 2.00"} {
		if !tt.HasText(want) {
			t.Fatal(want, tt.Texts())
		}
	}
	capture := func(name string) {
		t.Helper()
		if dir := os.Getenv("BETTERHRBUST_VISUAL_DIR"); dir != "" {
			if err := os.MkdirAll(dir, 0755); err != nil {
				t.Fatal(err)
			}
			f, err := os.Create(filepath.Join(dir, name))
			if err != nil {
				t.Fatal(err)
			}
			if err = png.Encode(f, tt.Image()); err != nil {
				t.Fatal(err)
			}
			if err = f.Close(); err != nil {
				t.Fatal(err)
			}
		}
	}
	capture("forecast-light.png")
	s.SetThemeMode(app.ThemeModeDark)
	tt.SetSize(800, 1250)
	tt.Frame()
	if !tt.HasText("80.20 分") || !tt.HasText("试算必修 GPA") {
		t.Fatal("compact result missing", tt.Texts())
	}
	capture("forecast-dark-compact.png")
	if len(s.Snapshot.Scores()) != 1 || s.Snapshot.Scores()[0].Score != "70" {
		t.Fatal("score mutated")
	}
	pairs[model.KeyProfile] = `{"studentNumber":"B"}`
	s.Snapshot = model.NewFromPairs(dir, pairs)
	tt.Frame()
	if tt.HasText("80.20 分") || s.GradeForecast.ComponentScores()["平时"] != "" {
		t.Fatal("old inputs leaked")
	}
}
