package ui

import (
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/egoist/mygo/ui"
	"testing"
)

func TestProcessSheetHeaderUsesItsOwnDates(t *testing.T) {
	for _, tc := range []struct {
		d, title string
		active   bool
	}{
		{"2031-08-31", "该学期尚未开始", false}, {"2031-09-01", "当前教学进程第 1 周", true},
		{"2031-09-13", "原表未覆盖今天", false}, {"2031-09-15", "当前教学进程第 3 周", true},
		{"2032-01-01", "该学期已结束", false},
	} {
		s := newFixtureState(t, true)
		s.Navigate("process")
		s.Clock.Today, _ = academic.ParseISODate(tc.d)
		p := &s.Process
		p.Data = academic.TeachingProcessData{Patterns: []string{"|：|＝|⊕"}, Semesters: []academic.ProcessSemester{{ID: "test", Label: "演示学期", Weeks: []academic.ProcessWeek{{W: 1, Mon: "2031-09-01", Sun: "2031-09-07"}, {W: 3, Mon: "2031-09-15", Sun: "2031-09-21"}}, Campuses: []academic.ProcessCampus{{Name: "示例校区", Classes: []academic.ProcessClass{{Name: "示例班", PatternIndex: 0}}}}}}}
		p.Semester, p.Campus, p.ClassName = 0, 0, "示例班"
		tt := ui.NewTester(BuildView(s), 1280, 1120)
		if !tt.HasText(tc.title) {
			t.Fatalf("%s missing %s", tc.d, tc.title)
		}
		if tt.HasText("距放假倒计时") != tc.active {
			t.Fatalf("out-of-term countdown: %s", tc.d)
		}
	}
}
