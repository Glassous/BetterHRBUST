package ui

import (
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/egoist/mygo/ui"
	"strings"
	"testing"
)

func TestCourseMaterialJourney(t *testing.T) {
	for _, width := range []int{700, 1280} {
		s := newFixtureState(t, true)
		s.Snapshot = model.NewFromPairs(t.TempDir(), map[string]string{model.KeySessionFlag: "true", model.KeyCurrentCourses: mustJSON(t, []model.CurrentCourse{
			{CourseID: "DB101", CourseName: "C++ & 数据库", CourseSeq: "01"}, {CourseID: "DB201", CourseName: "C++ & 数据库", CourseSeq: "02"},
		})})
		s.Navigate("courses")
		s.PlanCourses.CourseQuery = "DB101"
		var opened string
		s.OpenExternalFn = func(raw string) error { opened = raw; return nil }
		tview := ui.NewTester(BuildView(s), width, 970)
		tview.SetDark(width == 700)
		tview.Frame()
		if err := tview.Click("查看C++ & 数据库的课程资料"); err != nil {
			t.Fatal(err)
		}
		tview.Frame()
		if opened != "" || !tview.HasText("理工猫咖 · 同学分享") || !tview.HasText("没有与完整课名或课程号匹配的资料。") || !tview.HasText("名录里有同名课程；到猫咖后请核对班级。") {
			t.Fatal("dialog missing empty/ambiguous states or made an early external request")
		}
		clickText(t, tview, "历年真题")
		want := academic.CommunityCourseLinks("C++ & 数据库")[0].URL
		if opened != want || strings.Contains(opened, "DB101") {
			t.Fatalf("opened %q; want name+tag", opened)
		}
		clickText(t, tview, "返回课程名录")
		if s.PlanCourses.CourseQuery != "DB101" || s.PlanCourses.MaterialKey != "" {
			t.Fatal("lost course search")
		}
		if err := tview.Click("查看C++ & 数据库的课程资料"); err != nil {
			t.Fatal(err)
		}
		tview.Frame()
		clickText(t, tview, "浏览教务处全部资料")
		if s.NavID != "resources" || s.PlanCourses.MaterialKey != "" {
			t.Fatal("school catalog route did not open")
		}
	}
}
