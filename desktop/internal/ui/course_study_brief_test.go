package ui

import (
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/egoist/mygo/ui"
	"testing"
)

func TestCourseBriefInDesktopCourseDirectory(t *testing.T) {
	s := newFixtureState(t, true)
	s.Snapshot = model.NewFromPairs(t.TempDir(), map[string]string{
		model.KeySessionFlag:    "true",
		model.KeyCurrentCourses: `[{"courseId":"A","courseName":"测试课程","examWay":"课堂 40% + 期末 60%"}]`,
		model.KeyExams:          `[{"courseId":"A","courseName":"测试课程","time":"2026-12-30 15:30--17:10","location":"H407"},{"courseId":"X","courseName":"测试课程","time":"2026-12-30 15:25--16:25","location":"错误地点"}]`,
	})
	s.Clock.Today = academic.Date{Year: 2026, Month: 12, Day: 30}
	s.Clock.MinuteOfDay = 16 * 60
	s.Navigate("courses")
	view := ui.NewTester(BuildView(s), 1280, 1000)
	if !view.HasText("考核方式：课堂 40% + 期末 60%") || !view.HasText("正在考试：2026-12-30 15:30--17:10 · H407") {
		t.Fatalf("course detail: %v", view.Texts())
	}
}
