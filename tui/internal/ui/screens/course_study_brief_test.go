package screens

import (
	tea "charm.land/bubbletea/v2"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"strings"
	"testing"
	"time"
)

func TestCourseBriefReadFromSnapshotToTerminal(t *testing.T) {
	deps := wave2TestDeps(t)
	snap := model.NewFromPairs(t.TempDir(), map[string]string{model.KeyCurrentCourses: `[{"courseId":"A","courseName":"测试课程","examWay":"课堂40% + 期末60%"}]`, model.KeyExams: `[{"courseId":"A","courseName":"测试课程","time":"2026-12-30 15:30--17:10","location":"H407"}]`})
	clock := query.Clock{Today: academic.Date{Year: 2026, Month: 12, Day: 30}, MinuteOfDay: 8 * 60, Location: time.UTC}
	deps.Service = query.New(snap, clock, "test")
	scr := NewCourses(deps)
	scr.SetSize(116, 28)
	scr = runSyncCmd(scr, scr.Init())
	for _, line := range []string{"课堂40% + 期末60%", "正在考试", "H407"} {
		if !strings.Contains(scr.View(), line) {
			t.Fatalf("missing %q in %s", line, scr.View())
		}
	}
	scr.SetSize(42, 20)
	scr, _ = scr.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
	if !strings.Contains(scr.View(), "H407") {
		t.Fatal(scr.View())
	}
}
