package screens

import (
	"fmt"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"strings"
	"testing"
	"time"
)

func TestDashboardExamCardOffersToCheckMissingRoom(t *testing.T) {
	deps := wave2TestDeps(t)
	now := time.Date(2026, 12, 30, 8, 0, 0, 0, time.UTC)
	deps.Clock = query.Clock{Today: academic.Date{Year: 2026, Month: 12, Day: 30}, MinuteOfDay: 480, Location: time.UTC}
	deps.Service = query.New(model.NewFromPairs(t.TempDir(), map[string]string{
		model.KeySessionFlag: "true", model.KeyExams: `[{"courseId":"TEST","courseName":"示例课程","time":"2026-12-31 10:10--11:50","location":""}]`, model.KeySyncMeta: fmt.Sprintf(`{"lastSyncAt":%d}`, now.UnixMilli()),
	}), deps.Clock, "test")
	s := NewDashboard(deps)
	s.SetSize(136, 42)
	s = runSyncCmd(s, s.Init())
	if !strings.Contains(s.View(), "未给考场") {
		t.Fatal(s.View())
	}
}

func TestDashboardExamCardShowsOverlapBeforeMissingRoom(t *testing.T) {
	deps := wave2TestDeps(t)
	now := time.Date(2026, 12, 30, 8, 0, 0, 0, time.UTC)
	deps.Clock = query.Clock{Today: academic.Date{Year: 2026, Month: 12, Day: 30}, MinuteOfDay: 480, Location: time.UTC}
	deps.Service = query.New(model.NewFromPairs(t.TempDir(), map[string]string{
		model.KeySessionFlag: "true", model.KeyExams: `[{"courseId":"TEST","courseName":"示例课程","time":"2026-12-31 10:10--11:50","location":""},{"courseId":"B","courseName":"数据库","time":"2026-12-31 11:00--12:00","location":"A310"}]`, model.KeySyncMeta: fmt.Sprintf(`{"lastSyncAt":%d}`, now.UnixMilli()),
	}), deps.Clock, "test")
	s := NewDashboard(deps)
	s.SetSize(136, 42)
	s = runSyncCmd(s, s.Init())
	if !strings.Contains(s.View(), "考试重叠 11:00–11:50") {
		t.Fatal(s.View())
	}
}
