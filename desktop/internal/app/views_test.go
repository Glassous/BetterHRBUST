package app

import (
	"testing"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
)

func viewTestState() *State {
	clock := query.Clock{Today: academic.Date{Year: 2026, Month: 11, Day: 13}, MinuteOfDay: 9 * 60}
	snap := model.NewFromPairs("", map[string]string{
		model.KeyTimetableCombine: `{"cells":[{"id":"one","courseName":"Math","day":5,"sectionIndex":1,"weeks":"11周"}]}`,
	})
	return &State{Clock: clock, Snapshot: snap, Query: query.New(snap, clock, "")}
}

func TestViewCacheInvalidation(t *testing.T) {
	s := viewTestState()
	s.DashboardData()
	first := s.views.dashboard
	s.DashboardData()
	if first == nil || first != s.views.dashboard {
		t.Fatal("dashboard rebuilt")
	}
	if s.ScheduleAdvance().TodayFinished {
		t.Fatal("morning class missing")
	}
	cells, _ := s.EffectiveWeekCells(11, false, true)
	if len(cells) != 1 {
		t.Fatal("week 11 class missing")
	}
	if other, _ := s.EffectiveWeekCells(12, false, true); len(other) != 0 {
		t.Fatal("stale week")
	}
	if other, _ := s.EffectiveWeekCells(12, false, false); len(other) != 1 {
		t.Fatal("stale active filter")
	}
	if other, _ := s.EffectiveWeekCells(12, true, false); len(other) != 0 {
		t.Fatal("stale section mode")
	}
	s.Clock.MinuteOfDay = 12 * 60
	if !s.ScheduleAdvance().TodayFinished {
		t.Fatal("stale clock")
	}
	s.Clock.MinuteOfDay = 9 * 60
	s.DashboardData()
	s.Query = query.New(model.NewFromPairs("", nil), s.Clock, "")
	if !s.ScheduleAdvance().TodayFinished || s.views.dashboard != nil {
		t.Fatal("previous snapshot retained")
	}
}

func BenchmarkRepeatedViews(b *testing.B) {
	s := viewTestState()
	for b.Loop() {
		s.DashboardData()
		s.ScheduleAdvance()
		s.EffectiveWeekCells(11, false, true)
	}
}

func TestAcademicViewFilters(t *testing.T) {
	s := viewTestState()
	s.ScoreData()
	s.ScoreCharts()
	first, charts := s.views.scores, s.views.charts
	s.Academic.ScoreQuery = "Math"
	s.Academic.MergedScores = true
	s.Academic.PropertyFilter = 1
	changed := s.ScoreData()
	s.ScoreCharts()
	if first == s.views.scores || !changed.Filters.Merged || charts != s.views.charts {
		t.Fatal("score filter invalidation")
	}
	if s.ExamData().All {
		t.Fatal("unexpected all exams")
	}
	s.Academic.ExamsAll = true
	if !s.ExamData().All {
		t.Fatal("stale exam filter")
	}
}
