package ui

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"
)

func longExamFixture() model.ExamRecord {
	return model.ExamRecord{
		CourseID: "DEMO-CS01", CourseName: "分布式数据库系统设计与分析（实验）",
		Time: "2026-12-24 14:00-16:00", Location: "西区新教学楼西-新H407（教学实验室）", Property: "必修",
	}
}

func TestExamCardReflowsImportantDetails(t *testing.T) {
	cases := []struct {
		name                          string
		w, h                          int
		font, scale                   float32
		stacked, wraps, dark, reduced bool
	}{
		{"wide", 1280, 820, 1, 1, false, false, false, true},
		{"compact-large-text", 480, 920, 1.5, 1, true, true, false, true},
		{"sidebar-scaled-dark", 640, 1000, 1.5, 1.5, true, true, true, true},
		{"medium-large-text-motion", 850, 920, 1.5, 1, true, false, false, false},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			exam := longExamFixture()
			s := examFixtureState(t, 10*60, []model.ExamRecord{exam})
			s.Dashboard.Layout.Appearance.Font = float64(tc.font)
			s.ReduceMotion, s.SystemDark = tc.reduced, tc.dark
			s.Navigate("exams")
			tt := ui.NewTester(BuildView(s), tc.w, tc.h)
			tt.SetScale(tc.scale)
			tt.SetDark(tc.dark)
			tt.Advance(300 * time.Millisecond)
			tt.Frame()

			// The card must retain all of its important fields inside the
			// viewport, including the end time and the room suffix.
			title, titleOK := tt.Find(exam.CourseName)
			examTime, timeOK := tt.Find(exam.Time)
			location, locationOK := tt.Find(exam.Location)
			if !titleOK || !timeOK || !locationOK {
				t.Fatalf("exam title, time or location missing: %v", tt.Texts())
			}
			for _, r := range []ui.Rect{title, examTime, location} {
				if r.X < 0 || r.W <= 0 || r.X+r.W > float32(tc.w)+1 {
					t.Fatalf("exam information exceeds viewport: %+v", r)
				}
			}
			if tc.stacked && (examTime.X >= title.X || location.X >= title.X) {
				t.Fatalf("narrow/large-text card should use the full detail width: title=%+v time=%+v location=%+v", title, examTime, location)
			}
			if tc.wraps && location.H < 50 {
				t.Fatalf("long classroom must wrap, not be ellipsized: %+v", location)
			}
			if !tc.stacked && location.W < 280 {
				t.Fatalf("wide cards should give full room text adequate width: %+v", location)
			}
			if s.Academic.ExamsAll || s.Academic.ExamStatus != 0 || s.Academic.ExamQuery != "" || s.ReduceMotion != tc.reduced {
				t.Fatal("layout changed exam filters or motion preference")
			}
		})
	}
}

func TestExamCardKeyboardExportNameAndAction(t *testing.T) {
	exam := longExamFixture()
	other := model.ExamRecord{CourseID: "DEMO-CS02", CourseName: "计算机系统原理",
		Time: "2026-12-28 18:00-19:40", Location: "示例教学楼E1329", Property: "必修"}
	s := examFixtureState(t, 10*60, []model.ExamRecord{exam, other})
	s.Dashboard.Layout.Appearance.Font = 1.5
	s.Navigate("exams")
	path := filepath.Join(t.TempDir(), "fixture.ics")
	calls := 0
	s.SaveFile = func(options mygo.SaveDialogOptions) (string, error) {
		calls++
		return path, nil
	}
	tt := ui.NewTester(BuildView(s), 480, 1120)
	tt.Frame()
	label := "加到日历：" + exam.CourseName
	button, ok := tt.AccessByRole(ui.RoleButton, label)
	if !ok || !button.Focusable || button.Disabled || button.Bounds.H < 48 {
		t.Fatalf("calendar button should have its exam's accessible name, focus, and a 48 DIP target: %+v", button)
	}
	if _, ok := tt.AccessByRole(ui.RoleButton, "加到日历："+other.CourseName); !ok {
		t.Fatal("other exam has no distinct accessible calendar button")
	}

	tt.SetFocused(true)
	for i := 0; i < 80 && !tt.Focused(label); i++ {
		tt.Key(0, ui.KeyTab)
	}
	if !tt.Focused(label) {
		t.Fatalf("calendar button is not reachable by keyboard focus: %+v", tt.AccessAll())
	}
	tt.Key(0, ui.KeyEnter)
	tt.Frame()
	content, err := os.ReadFile(path)
	if err != nil || calls != 1 || !strings.Contains(string(content), "BEGIN:VCALENDAR") ||
		!strings.Contains(string(content), exam.CourseName) || strings.Contains(string(content), other.CourseName) {
		t.Fatalf("keyboard export must write exactly the selected synthetic exam, calls=%d err=%v content=%q", calls, err, content)
	}
}
