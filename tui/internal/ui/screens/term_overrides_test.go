package screens

import (
	tea "charm.land/bubbletea/v2"
	"encoding/json"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"strings"
	"testing"
	"time"
)

func TestTimetableLegacyRecovery(t *testing.T) {
	deps := wave2TestDeps(t)
	dir := t.TempDir()
	w := store.NewWriter(dir)
	date := model.CampusDateString(time.Now())
	scope := model.MakeAcademicScope("synthetic", "1", "2026", "1")
	encode := func(v any) string { b, _ := json.Marshal(v); return string(b) }
	table := model.Timetable{CompleteGrid: true, VerifiedStudyScope: scope}
	if _, err := w.Apply(store.Patch{Set: map[string]string{model.KeyProfile: encode(model.Profile{StudentNumber: "synthetic", InternalID: "1"})}}); err != nil {
		t.Fatal(err)
	}
	if _, err := w.Apply(store.Patch{Set: map[string]string{
		model.KeyProfile:          encode(model.Profile{StudentNumber: "synthetic", InternalID: "1"}),
		model.KeyAcademicTerm:     encode(model.AcademicTermContext{Scope: scope, StartDate: date, ThroughDate: date}),
		model.KeyTimetableCombine: encode(table), model.KeyTimetableBase: encode(table),
		model.KeyTimetableCustom: encode([]model.CustomCourseRecord{{ID: "legacy", CourseName: "旧实验", Week: 3}}),
	}}); err != nil {
		t.Fatal(err)
	}
	deps.Reload = func(old ui.Deps) ui.Deps {
		raw, err := w.ReadKeys()
		if err != nil {
			t.Fatal(err)
		}
		old.Service = query.New(model.NewFromPairs(dir, raw), old.Clock, "test")
		return old
	}
	deps = deps.Reload(deps)
	// Other account must not see the legacy list, not merely fail the write.
	otherScope := model.MakeAcademicScope("other", "2", "2026", "1")
	otherTable := model.Timetable{CompleteGrid: true, VerifiedStudyScope: otherScope}
	if _, err := w.Apply(store.Patch{Set: map[string]string{model.KeyProfile: encode(model.Profile{StudentNumber: "other", InternalID: "2"}),
		model.KeyAcademicTerm:     encode(model.AcademicTermContext{Scope: otherScope, StartDate: date, ThroughDate: date}),
		model.KeyTimetableCombine: encode(otherTable), model.KeyTimetableBase: encode(otherTable)}}); err != nil {
		t.Fatal(err)
	}
	other := NewTimetable(deps.Reload(deps))
	other.SetSize(110, 30)
	other, _ = other.Update(other.Init()())
	other, _ = other.Update(tea.KeyPressMsg{Code: 'e', Text: "e"})
	if strings.Contains(other.View(), "旧实验") || strings.Contains(other.View(), "旧版本的本地课程") {
		t.Fatal("other account legacy disclosure")
	}
	if _, err := w.Apply(store.Patch{Set: map[string]string{model.KeyProfile: encode(model.Profile{StudentNumber: "synthetic", InternalID: "1"}),
		model.KeyAcademicTerm:     encode(model.AcademicTermContext{Scope: scope, StartDate: date, ThroughDate: date}),
		model.KeyTimetableCombine: encode(table), model.KeyTimetableBase: encode(table)}}); err != nil {
		t.Fatal(err)
	}
	deps = deps.Reload(deps)
	screen := NewTimetable(deps)
	screen.SetSize(110, 30)
	screen, _ = screen.Update(screen.Init()())
	screen, _ = screen.Update(tea.KeyPressMsg{Code: 'e', Text: "e"})
	if !strings.Contains(screen.View(), "旧实验") {
		t.Fatal("legacy list missing")
	}
	_, cmd := screen.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
	if cmd == nil {
		t.Fatal("no adoption action")
	}
	screen, load := screen.Update(cmd())
	if load == nil {
		t.Fatal("cache was not reloaded")
	}
	screen, _ = screen.Update(load())
	reloaded := deps.Reload(deps)
	if len(reloaded.Service.Snapshot.CustomCourses()) != 1 {
		t.Fatal("legacy record not adopted")
	}
	if strings.Contains(screen.View(), "旧版本的本地课程") {
		t.Fatal("empty modal should close")
	}
}
