package screens

import (
	tea "charm.land/bubbletea/v2"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
	"strings"
	"testing"
)

func TestClassroomEverySlotReachable(t *testing.T) {
	for _, width := range []int{50, 104} {
		deps := ui.Deps{Themes: ui.NewThemeState(theme.New(theme.ANSI16, theme.TierASCII))}
		s := NewClassroom(deps).(*Classroom)
		room := academic.ClassroomRoom{Name: "测试自习室"}
		for day := 1; day <= 7; day++ {
			for section := 2; section <= 12; section += 2 {
				room.Occupancy = append(room.Occupancy, academic.ClassroomOccupancy{Day: day, Start: section, Span: 1})
			}
		}
		s.sched.Rooms = []academic.ClassroomRoom{room}
		s.minSpan = 1
		s.recomputeSummaries()
		s.SetSize(width, 15)
		s.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
		first := s.View()
		if !strings.Contains(first, "教室占用详情") || strings.Contains(first, "周日 11 节") {
			t.Fatalf("detail must open above the last slot at width %d", width)
		}
		s.Update(tea.KeyPressMsg{Code: tea.KeyEnd})
		if s.detailOffset == 0 || s.detailOffset != s.detailMax || !strings.Contains(s.View(), "周日") || !strings.Contains(s.View(), "11 节") {
			t.Fatalf("last slot is unreachable at width %d", width)
		}
		s.Update(tea.KeyPressMsg{Code: tea.KeyHome})
		if s.detailOffset != 0 || s.View() != first {
			t.Fatalf("home did not restore the top at width %d", width)
		}
		s.Update(tea.KeyPressMsg{Code: tea.KeyPgDown})
		if s.detailOffset == 0 {
			t.Fatal("page down did not scroll")
		}
		s.Update(keyRune('m'))
		if s.detailOffset != 0 {
			t.Fatal("changed period threshold retained stale scroll")
		}
		s.CycleFocus(1)
		if s.focus.Is(int(paneClassroomDetail)) {
			t.Fatal("cannot return to list")
		}
	}
}
