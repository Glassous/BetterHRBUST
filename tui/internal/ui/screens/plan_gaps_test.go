package screens

import (
	tea "charm.land/bubbletea/v2"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"strings"
	"testing"
)

func TestPlanGroupGapInWideAndNarrowTerminal(t *testing.T) {
	deps := wave2TestDeps(t)
	deps.Service = query.New(model.NewFromPairs(t.TempDir(), map[string]string{model.KeyProfile: `{"major":"信息与计算科学"}`, model.KeyPlan: `{"groups":[{"id":"G","name":"专业选修","requiredCredits":3,"requiredCourses":2,"courses":[{"code":"A","name":"数据库原理","credit":3},{"code":"B","name":"数据库原理","credit":1}]}]}`, model.KeyScores: `[{"courseId":"A","courseName":"数据库原理","credit":3,"score":"80","passed":true,"property":"限选"}]`}), query.Clock{}, "test")
	s := NewPlan(deps)
	s.SetSize(116, 28)
	s = runSyncCmd(s, s.Init())
	if !strings.Contains(s.View(), "按已出成绩还差 1 门") {
		t.Fatal(s.View())
	}
	s.SetSize(48, 21)
	s, _ = s.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
	if !strings.Contains(s.View(), "还差 1 门") {
		t.Fatal(s.View())
	}
}
