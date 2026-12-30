package screens

import (
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
	"strings"
	"testing"
)

func TestSelectedProcessTermNeverAdvancesOrInventsAWeek(t *testing.T) {
	campus := []academic.ProcessCampus{{Name: "示例校区", Classes: []academic.ProcessClass{{Name: "示例班", PatternIndex: 0}}}}
	data := academic.TeachingProcessData{Patterns: []string{"|：|＝|⊕"}, Semesters: []academic.ProcessSemester{
		{ID: "new", Label: "新学期", Weeks: []academic.ProcessWeek{{W: 1, Mon: "2031-09-01", Sun: "2031-09-07"}, {W: 3, Mon: "2031-09-15", Sun: "2031-09-21"}}, Campuses: campus},
		{ID: "old", Label: "往期", Weeks: []academic.ProcessWeek{{W: 1, Mon: "2030-09-02", Sun: "2030-09-08"}}, Campuses: campus},
	}}
	for _, c := range []struct {
		d, want   string
		noCurrent bool
	}{
		{"2031-09-01", "当前第1周", false}, {"2031-09-15", "当前第3周", false},
		{"2031-09-14", "原表未覆盖今天", true}, {"2031-08-31", "该学期尚未开始", true}, {"2032-01-01", "该学期已结束", true},
	} {
		date, _ := academic.ParseISODate(c.d)
		deps := ui.Deps{Clock: query.Clock{Today: date}, Themes: ui.NewThemeState(theme.New(theme.ANSI16, theme.TierASCII))}
		scr := NewProcess(deps).(*Process)
		scr.SetSize(130, 48)
		scr.Update(processLoadedMsg{data: data})
		got := scr.View()
		if !strings.Contains(got, c.want) || scr.semIdx != 0 {
			t.Fatalf("%s missing %q, selected %d: %s", c.d, c.want, scr.semIdx, got)
		}
		if c.noCurrent && (strings.Contains(got, "当前第") || strings.Contains(got, "距离放假：")) {
			t.Fatalf("%s labels a past week as current", c.d)
		}
		scr.Update(keyRune('h'))
		if scr.semIdx != 1 {
			t.Fatal("previous semester should select the older sheet")
		}
		scr.Update(keyRune('h'))
		if scr.semIdx != 0 {
			t.Fatal("previous semester should wrap from oldest to newest")
		}
		scr.Update(keyRune('l'))
		if scr.semIdx != 1 {
			t.Fatal("next semester should wrap from newest to oldest")
		}
		scr.Update(keyRune('l'))
		if scr.semIdx != 0 {
			t.Fatal("next semester should select the newer sheet")
		}
	}
}
