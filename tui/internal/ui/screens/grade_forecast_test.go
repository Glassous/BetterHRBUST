package screens

import (
	"strings"
	"testing"

	tea "charm.land/bubbletea/v2"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

func TestTUIGradeForecastScoreEntry(t *testing.T) {
	snap := model.NewFromPairs(t.TempDir(), map[string]string{
		model.KeyProfile: `{"studentNumber":"A"}`, model.KeySessionFlag: "true",
		model.KeyCurrentCourses: `[{"courseId":"Q","courseName":"软件质量","property":"必修","credit":2,"examWay":"平时20%+期末60%+实验20%"}]`,
		model.KeyScores:         `[{"courseId":"B","courseName":"算法","score":"70","property":"必修","credit":3,"passed":true}]`,
	})
	screen := NewScores(ui.Deps{Service: query.New(snap, query.SystemClock(), "test"), Themes: ui.NewThemeState(theme.New(theme.ANSI16, theme.TierASCII))})
	screen.SetSize(100, 28)
	screen = runSyncCmd(screen, screen.Init())
	update := func(msg tea.Msg) { next, cmd := screen.Update(msg); screen = runSyncCmd(next, cmd) }
	down := func() { update(tea.KeyPressMsg{Code: tea.KeyDown}) }
	enter := func() { update(tea.KeyPressMsg{Code: tea.KeyEnter}) }
	typeValue := func(value string) {
		enter()
		for _, r := range value {
			update(keyRune(r))
		}
		enter()
	}
	update(keyRune('g'))
	if !strings.Contains(screen.View(), "成绩试算") {
		t.Fatal(screen.View())
	}
	typeValue("90")
	down()
	down()
	typeValue("80")
	if !strings.Contains(screen.View(), "期末 至少 77 分") {
		t.Fatal(screen.View())
	}
	update(tea.KeyPressMsg{Code: tea.KeyUp})
	typeValue("77")
	text := screen.View()
	for _, want := range []string{"80.20 分", "试算必修 GPA 2.41", "已出分 2.00"} {
		if !strings.Contains(text, want) {
			t.Fatal(want, text)
		}
	}
	if len(snap.Scores()) != 1 || snap.Scores()[0].Score != "70" {
		t.Fatal("score mutated")
	}
	screen.SetSize(54, 20)
	if !strings.Contains(screen.View(), "成绩试算") {
		t.Fatal(screen.View())
	}
	update(tea.KeyPressMsg{Code: tea.KeyEscape})
	if strings.Contains(screen.View(), "试算总评") {
		t.Fatal("failed to go back")
	}
}
