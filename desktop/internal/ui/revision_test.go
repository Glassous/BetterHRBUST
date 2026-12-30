package ui

import (
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/egoist/mygo/ui"
	"path/filepath"
	"testing"
	"time"
)

func TestRevisionPlanExamEntry(t *testing.T) {
	dir := t.TempDir()
	snap := model.NewFromPairs(dir, map[string]string{
		model.KeySessionFlag: "true", model.KeyProfile: mustJSON(t, model.Profile{StudentNumber: "fixture"}),
		model.KeyExams:          mustJSON(t, []model.ExamRecord{{CourseID: "Q", CourseName: "软件质量", Time: "2026-12-30 15:30-17:10"}}),
		model.KeyCurrentCourses: `[{"courseId":"Q","courseName":"软件质量","credit":2,"examWay":"平时20%+期末60%+实验20%"}]`,
	})
	clk := query.Clock{Today: academic.Date{Year: 2026, Month: 12, Day: 30}, MinuteOfDay: 13*60 + 8, Location: time.FixedZone("Asia/Shanghai", 8*3600)}
	s := app.New(app.Options{DataDir: dir, ConfigPath: filepath.Join(dir, "config.json"), Snapshot: snap, Clock: &clk, ReduceMotion: true, DisableIO: true, RunAsync: func(f func()) { f() }})
	s.Navigate("exams")
	tt := ui.NewTester(BuildView(s), 1280, 1200)
	tt.Frame()
	if err := tt.Click("打开复习计划"); err != nil {
		t.Fatal(err)
	}
	tt.Frame()
	for _, text := range []string{"期末复习计划", "复习进度 0 / 180 分钟", "112 / 180 分钟", "完成 60 分钟", "考核方式：平时20%+期末60%+实验20%"} {
		if !tt.HasText(text) {
			t.Fatalf("missing %q: %v", text, tt.Texts())
		}
	}
	if err := tt.Click("完成 60 分钟"); err != nil {
		t.Fatal(err)
	}
	tt.Frame()
	if !tt.HasText("复习进度 60 / 180 分钟") {
		t.Fatal(tt.Texts())
	}
	if len(s.RevisionData().Exams) != 1 {
		t.Fatal("missing exam")
	}
	s.Revision.DraftTitle = "补做黑盒用例"
	if !s.AddRevisionTask(s.RevisionData().Exams[0]) {
		t.Fatal(s.Revision.Error)
	}
	tt.Frame()
	if !tt.HasText("补做黑盒用例") {
		t.Fatal(tt.Texts())
	}
	s.Snapshot = model.NewFromPairs(dir, map[string]string{model.KeyProfile: mustJSON(t, model.Profile{StudentNumber: "other"})})
	tt.Frame()
	if tt.HasText("补做黑盒用例") {
		t.Fatal("old account plan leaked")
	}
}
