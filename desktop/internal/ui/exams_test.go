package ui

import (
	"path/filepath"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
)

func TestExamIsFinishedUsesEndTimeOnExamDay(t *testing.T) {
	today := academic.Date{Year: 2026, Month: 12, Day: 24}
	cases := []struct {
		name        string
		timeText    string
		status      string
		minuteOfDay int
		want        bool
	}{
		{name: "当天结束时刻已过", timeText: "2026-12-24 14:00-16:00", status: "今日考试", minuteOfDay: 16*60 + 1, want: true},
		{name: "当天结束时刻刚好到达仍未结束", timeText: "2026-12-24 14:00-16:00", status: "今日考试", minuteOfDay: 16 * 60, want: false},
		{name: "当天尚未开考", timeText: "2026-12-24 14:00-16:00", status: "今日考试", minuteOfDay: 13 * 60, want: false},
		{name: "当天只有日期没有结束时刻", timeText: "2026-12-24", status: "今日考试", minuteOfDay: 23 * 60, want: false},
		{name: "昨天的考试", timeText: "2026-12-23 14:00-16:00", status: "已结束", minuteOfDay: 9 * 60, want: true},
		{name: "明天的考试", timeText: "2026-12-25 14:00-16:00", status: "1 天后", minuteOfDay: 23 * 60, want: false},
		{name: "时间无法解析", timeText: "待定", status: "时间未知", minuteOfDay: 18 * 60, want: false},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			got := examIsFinished(tc.timeText, tc.status, query.Clock{Today: today, MinuteOfDay: tc.minuteOfDay})
			if got != tc.want {
				t.Fatalf("examIsFinished(%q, %q, %d) = %v, want %v", tc.timeText, tc.status, tc.minuteOfDay, got, tc.want)
			}
		})
	}
}

func examFixtureState(t *testing.T, minuteOfDay int, exams []model.ExamRecord) *app.State {
	t.Helper()
	dir := t.TempDir()
	pairs := map[string]string{
		model.KeySessionFlag: "true",
		model.KeySavedNumber: "2023010101",
		model.KeyExams:       mustJSON(t, exams),
	}
	snap := model.NewFromPairs(dir, pairs)
	clk := query.Clock{Today: academic.Date{Year: 2026, Month: 12, Day: 24}, MinuteOfDay: minuteOfDay}
	return app.New(app.Options{
		DataDir:      dir,
		ConfigPath:   filepath.Join(dir, "config.json"),
		Snapshot:     snap,
		Clock:        &clk,
		ReduceMotion: true,
		DisableIO:    true,
		RunAsync:     func(run func()) { run() },
	})
}

func TestTodayFinishedExamLeavesPendingFilter(t *testing.T) {
	s := examFixtureState(t, 17*60, []model.ExamRecord{
		{CourseID: "CS101", CourseName: "操作系统原理", Time: "2026-12-24 14:00-16:00", Location: "西区一号楼101", Property: "必修"},
	})
	s.Navigate("exams")
	tt := ui.NewTester(BuildView(s), 1280, 820)
	tt.Frame()

	if !tt.HasText("操作系统原理") || !tt.HasText("已考") {
		t.Fatalf("today finished exam should render as 已考, got %v", tt.Texts())
	}

	if err := tt.Click("待考试"); err != nil {
		t.Fatalf("click 待考试: %v", err)
	}
	tt.Frame()
	if tt.HasText("操作系统原理") {
		t.Fatalf("today finished exam should leave 待考试, got %v", tt.Texts())
	}

	if err := tt.Click("已结束"); err != nil {
		t.Fatalf("click 已结束: %v", err)
	}
	tt.Frame()
	if !tt.HasText("操作系统原理") || !tt.HasText("已考") {
		t.Fatalf("today finished exam should appear under 已结束, got %v", tt.Texts())
	}
}

func TestTodayUnfinishedExamStaysPending(t *testing.T) {
	s := examFixtureState(t, 15*60, []model.ExamRecord{
		{CourseID: "CS101", CourseName: "操作系统原理", Time: "2026-12-24 14:00-16:00", Location: "西区一号楼101", Property: "必修"},
	})
	s.Navigate("exams")
	tt := ui.NewTester(BuildView(s), 1280, 820)
	tt.Frame()

	if !tt.HasText("操作系统原理") || !tt.HasText("今天") {
		t.Fatalf("in-progress today exam should still show 今天, got %v", tt.Texts())
	}
	if tt.HasText("已考") {
		t.Fatalf("in-progress today exam should not show 已考, got %v", tt.Texts())
	}

	if err := tt.Click("待考试"); err != nil {
		t.Fatalf("click 待考试: %v", err)
	}
	tt.Frame()
	if !tt.HasText("操作系统原理") {
		t.Fatalf("in-progress today exam should stay in 待考试, got %v", tt.Texts())
	}
}

func TestDashboardDropsTodayFinishedExam(t *testing.T) {
	s := examFixtureState(t, 17*60, []model.ExamRecord{
		{CourseID: "CS101", CourseName: "操作系统原理", Time: "2026-12-24 14:00-16:00", Location: "西区一号楼101", Property: "必修"},
	})
	tt := ui.NewTester(BuildView(s), 1280, 900)
	tt.Frame()
	if !tt.HasText("近期暂无待考科目") {
		t.Fatalf("dashboard should drop today's finished exam, got %v", tt.Texts())
	}
	if tt.HasText("操作系统原理") {
		t.Fatalf("dashboard countdown should not keep today's finished exam, got %v", tt.Texts())
	}
}
