package ui

import (
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"
	"strings"
	"testing"
)

func TestPlanSearchEntryFindsCodeAndShowsOnlyMatchingRows(t *testing.T) {
	for _, dark := range []bool{false, true} {
		s := newFixtureState(t, true)
		s.Snapshot = model.NewFromPairs(t.TempDir(), map[string]string{model.KeySessionFlag: "true", model.KeyPlan: `{"totalRequiredCredits":155,"groups":[{"id":"G","name":"专业必修","courses":[{"code":"CS207","name":"数据库原理"},{"code":"B01","name":"操作系统"}]}]}`})
		s.Query = query.New(s.Snapshot, s.Clock, "fixture")
		s.Navigate("plan")
		width := 1280
		if dark {
			width = 750
		}
		screen := ui.NewTester(BuildView(s), width, 1000)
		screen.SetDark(dark)
		screen.Frame()
		field, ok := screen.AccessByRole(ui.RoleTextField, "查找培养方案课程")
		if !ok {
			t.Fatal(screen.Texts())
		}
		r := field.Bounds
		screen.ClickAt(r.X+r.W/2, r.Y+r.H/2)
		screen.Type("cs207")
		screen.Frame()
		text := strings.Join(screen.Texts(), "\n")
		if !strings.Contains(text, "数据库原理  CS207") || strings.Contains(text, "操作系统") || !strings.Contains(text, "155") {
			t.Fatalf("filter=%q %s", s.PlanCourses.PlanQuery, text)
		}
		screen.Type("XX")
		screen.Frame()
		if !screen.HasText("没有匹配的课组或课程，换一个名称或课号试试") {
			t.Fatal(screen.Texts())
		}
		clear, ok := screen.Access("清除搜索")
		if !ok {
			t.Fatal("clear action missing")
		}
		r = clear.Bounds
		screen.ClickAt(r.X+r.W/2, r.Y+r.H/2)
		screen.Frame()
		if s.PlanCourses.PlanQuery != "" {
			t.Fatal(s.PlanCourses.PlanQuery)
		}
	}
}
