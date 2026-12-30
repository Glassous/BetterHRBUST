package screens

import (
	tea "charm.land/bubbletea/v2"
	"fmt"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"strings"
	"testing"
)

func TestCourseMaterialPanelOnSmallTerminal(t *testing.T) {
	deps := wave2TestDeps(t)
	s := NewCourses(deps)
	s.SetSize(58, 17)
	s = runSyncCmd(s, s.Init())
	c := s.(*Courses)
	if len(c.data.Courses) == 0 {
		t.Fatal("fixture courses missing")
	}
	want := academic.CommunityCourseLinks(c.data.Courses[0].CourseName)[0].URL
	_, cmd := s.Update(keyRune('f'))
	if cmd != nil || !strings.Contains(s.View(), "历年真题") || !strings.Contains(s.View(), "教务处") {
		t.Fatal("must show links locally before user action")
	}
	_, cmd = s.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
	if cmd == nil || fmt.Sprint(cmd()) != want {
		t.Fatalf("wrong copied target: want %s", want)
	}
	s, _ = s.Update(keyRune('u'))
	if !strings.Contains(s.View(), "完整链接") || !strings.Contains(s.View(), want[len(want)-5:]) {
		t.Fatal("full link not visible at 58 columns")
	}
	if handled, _ := c.HandleEsc(); !handled || c.materials == nil || c.materials.showURL {
		t.Fatal("must return from URL preview to same selection")
	}
	if handled, _ := c.HandleEsc(); !handled || c.materials != nil {
		t.Fatal("Esc did not return to same course")
	}
	s, _ = s.Update(keyRune('f'))
	for i := 0; i < 8; i++ {
		s, _ = s.Update(keyRune('j'))
	}
	_, cmd = s.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
	if cmd == nil {
		t.Fatal("missing directory command")
	}
	if msg, ok := cmd().(ui.NavigateMsg); !ok || msg.To != ui.ScreenResources {
		t.Fatal("wrong source destination")
	}
}
