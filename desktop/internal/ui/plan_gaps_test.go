package ui

import (
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"
	"testing"
)

func TestPlanChecksCreditAndCourseCountInRenderedCard(t *testing.T) {
	for _, dark := range []bool{false, true} {
		s := newFixtureState(t, true)
		s.Snapshot = model.NewFromPairs(t.TempDir(), map[string]string{model.KeySessionFlag: "true", model.KeyProfile: `{"major":"信息与计算科学"}`, model.KeyPlan: `{"groups":[{"id":"G","name":"专业选修","requiredCredits":3,"requiredCourses":2,"courses":[{"code":"A","name":"数据库原理","credit":3},{"code":"B","name":"数据库原理","credit":1}]}]}`, model.KeyScores: `[{"courseId":"A","courseName":"数据库原理","credit":3,"score":"80","passed":true,"property":"限选"}]`})
		s.Query = query.New(s.Snapshot, s.Clock, "test")
		s.Navigate("plan")
		width := 1280
		if dark {
			width = 750
		}
		screen := ui.NewTester(BuildView(s), width, 1000)
		screen.SetDark(dark)
		screen.Frame()
		if !screen.HasText("按已出成绩还差 1 门") || !screen.HasText("课组要求：3 学分 · 2 门") {
			t.Fatal(screen.Texts())
		}
		if e := screen.Click("查看课组内课程（2 门）"); e != nil {
			t.Fatal(e)
		}
		screen.Frame()
		if !screen.HasText("已通过") || !screen.HasText("暂无通过记录") {
			t.Fatal(screen.Texts())
		}
	}
}
