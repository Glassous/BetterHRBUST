package screens

import (
	tea "charm.land/bubbletea/v2"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
	"strings"
	"testing"
	"time"
)

func TestTUIRevisionExamEntryAndPersistence(t *testing.T) {
	dir := t.TempDir()
	writer := store.NewWriter(dir)
	_, err := writer.Apply(store.Patch{Set: map[string]string{
		model.KeyProfile:        `{"studentNumber":"A"}`,
		model.KeySessionFlag:    "true",
		model.KeyExams:          `[{"courseId":"Q","courseName":"软件质量","time":"2026-12-30 15:30-17:10"}]`,
		model.KeyCurrentCourses: `[{"courseId":"Q","courseName":"软件质量","credit":2,"examWay":"平时20%+期末60%+实验20%"}]`,
	}})
	if err != nil {
		t.Fatal(err)
	}
	clk := query.Clock{Today: academic.Date{Year: 2026, Month: 12, Day: 30}, MinuteOfDay: 13*60 + 8, Location: time.FixedZone("CST", 8*3600)}
	deps := ui.Deps{Service: query.New(store.ReadSnapshot(dir), clk, "test"), Clock: clk, Themes: ui.NewThemeState(theme.New(theme.ANSI16, theme.TierASCII))}
	screen := NewExams(deps)
	screen.SetSize(100, 28)
	screen = runSyncCmd(screen, screen.Init())
	update := func(msg tea.Msg) { next, cmd := screen.Update(msg); screen = runSyncCmd(next, cmd) }
	update(keyRune('r'))
	text := screen.View()
	for _, want := range []string{"期末复习计划", "复习进度 0 / 180 分钟", "今天 112 / 180 分钟", "梳理考点"} {
		if !strings.Contains(text, want) {
			t.Fatalf("missing %q\n%s", want, text)
		}
	}
	update(tea.KeyPressMsg{Code: ' ', Text: " "})
	if !strings.Contains(screen.View(), "复习进度 60 / 180 分钟") {
		t.Fatal(screen.View())
	}
	update(keyRune('t'))
	if !strings.Contains(screen.View(), "平时20%+期末60%+实验20%") {
		t.Fatal(screen.View())
	}
	update(keyRune('n'))
	update(tea.KeyPressMsg{Code: '补', Text: "补做黑盒题"})
	update(tea.KeyPressMsg{Code: tea.KeyEnter})
	p, err := writer.LoadRevisionPlan("A")
	if err != nil {
		t.Fatal(err)
	}
	for _, rec := range p.Exams {
		if rec.Tasks[0].Done != 60 || rec.Tasks[3].Title != "补做黑盒题" {
			t.Fatalf("%+v", rec)
		}
	}
	update(keyRune('t'))
	update(keyRune('-'))
	p, err = writer.LoadRevisionPlan("A")
	if err != nil || p.Budget != 165 {
		t.Fatal(p, err)
	}
	screen.SetSize(56, 20)
	if !strings.Contains(screen.View(), "期末复习计划") {
		t.Fatal(screen.View())
	}
}
