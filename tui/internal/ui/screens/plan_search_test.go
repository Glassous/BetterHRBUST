package screens

import (
	tea "charm.land/bubbletea/v2"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"strings"
	"testing"
)

func TestPlanSearchPasteOpenAndRecoverFromNoMatches(t *testing.T) {
	for _, width := range []int{50, 112} {
		deps := wave2TestDeps(t)
		deps.Service = query.New(model.NewFromPairs(t.TempDir(), map[string]string{model.KeyPlan: `{"totalRequiredCredits":155,"groups":[{"id":"G","name":"专业必修","courses":[{"code":"CS207","name":"数据库原理"},{"code":"B01","name":"操作系统"}]}]}`}), query.Clock{}, "test")
		s := NewPlan(deps)
		s.SetSize(width, 30)
		s = runSyncCmd(s, s.Init())
		search := func(q string) {
			s, _ = s.Update(tea.KeyPressMsg{Code: '/', Text: "/"})
			s, _ = s.Update(tea.PasteMsg{Content: q})
			var cmd tea.Cmd
			s, cmd = s.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
			s = runSyncCmd(s, cmd)
		}
		search("cs207")
		s, _ = s.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
		v := s.View()
		if !strings.Contains(v, "数据库原理") || strings.Contains(v, "操作系统") {
			t.Fatal(v)
		}
		s, cmd := s.Update(tea.KeyPressMsg{Code: tea.KeyEsc})
		s = runSyncCmd(s, cmd)
		search("不存在")
		if !strings.Contains(s.View(), "没有匹配") {
			t.Fatal(s.View())
		}
		s, cmd = s.Update(tea.KeyPressMsg{Code: tea.KeyEsc})
		s = runSyncCmd(s, cmd)
		if !strings.Contains(s.View(), "专业必修") {
			t.Fatal(s.View())
		}
	}
}

// The app handles Esc before the screen's ordinary key events. Exercise that route too.
func TestPlanSearchEscInApplication(t *testing.T) {
	deps := wave2TestDeps(t)
	deps.Service = query.New(model.NewFromPairs(t.TempDir(), map[string]string{model.KeyPlan: `{"totalRequiredCredits":155,"groups":[{"id":"G","name":"专业必修","courses":[{"code":"CS207","name":"数据库原理"}]}]}`}), query.Clock{}, "test")
	app := ui.NewApp(deps, Registry(), ui.ScreenPlan)
	_ = app.Init() // Create the real page; synthetic snapshot supplies its load result below.
	app.Update(tea.WindowSizeMsg{Width: 110, Height: 36})
	app.Update(ui.DataMsg{Screen: ui.ScreenPlan, Data: deps.Service.Plan(query.Options{})})
	app.Update(tea.KeyPressMsg{Code: '/', Text: "/"})
	app.Update(tea.PasteMsg{Content: "不存在"})
	_, cmd := app.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
	if cmd == nil {
		t.Fatal("no search command")
	}
	app.Update(cmd())
	if !strings.Contains(app.View().Content, "没有匹配") {
		t.Fatal(app.View().Content)
	}
	_, cmd = app.Update(tea.KeyPressMsg{Code: tea.KeyEsc})
	if cmd == nil {
		t.Fatal("app did not clear search")
	}
	app.Update(cmd())
	if !strings.Contains(app.View().Content, "专业必修") {
		t.Fatal(app.View().Content)
	}
}
