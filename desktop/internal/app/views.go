package app

import (
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
)

// UI 线程独占。只保留当前快照、时间和最近一次课表选项的只读结果。
type viewCache struct {
	service           *query.Service
	clock, queryClock query.Clock
	dashboard         *dashboardData
	advance           *query.ScheduleAdvanceStatus
	week              *weekData
	scores            *query.ScoresData
	scoreFilter       scoreFilter
	charts            *scoreCharts
	exams             *query.ExamsData
}

type dashboardData struct {
	summary query.SummaryData
	plan    query.PlanData
	notices query.NoticesData
}

type weekData struct {
	week             int
	base, activeOnly bool
	cells            []model.TimetableCell
	unarranged       []model.UnarrangedCourse
}

func (s *State) currentViews() *viewCache {
	v := &s.views
	if v.service != s.Query || v.clock != s.Clock || v.queryClock != s.Query.Clock {
		*v = viewCache{service: s.Query, clock: s.Clock, queryClock: s.Query.Clock}
	}
	return v
}

func (s *State) DashboardData() (query.SummaryData, query.PlanData, query.NoticesData) {
	v := s.currentViews()
	if v.dashboard == nil {
		v.dashboard = &dashboardData{
			summary: s.Query.Summary(query.Options{}),
			plan:    s.Query.Plan(query.Options{}),
			notices: s.Query.Notices(query.Options{}),
		}
	}
	return v.dashboard.summary, v.dashboard.plan, v.dashboard.notices
}

func (s *State) ScheduleAdvance() query.ScheduleAdvanceStatus {
	v := s.currentViews()
	if v.advance == nil {
		adv := s.Query.ScheduleAdvance(s.Clock.Today, s.Clock.MinuteOfDay)
		v.advance = &adv
	}
	return *v.advance
}

// EffectiveWeekCells 返回指定教学周与大/小节模式下的全部有效课表单元格。
// 当 activeOnly 为 true 时仅保留本周激活课程（保留调课/停课标注由调用方决定）。
func (s *State) EffectiveWeekCells(week int, base, activeOnly bool) ([]model.TimetableCell, []model.UnarrangedCourse) {
	v := s.currentViews()
	if w := v.week; w != nil && w.week == week && w.base == base && w.activeOnly == activeOnly {
		return w.cells, w.unarranged
	}
	data := s.Query.Timetable(query.Options{
		Week: &week, Base: base, IncludeInactive: !activeOnly, IncludeOverrides: true,
	})
	count := 0
	for _, day := range data.Days {
		count += len(day.Courses)
	}
	cells := make([]model.TimetableCell, 0, count)
	for _, day := range data.Days {
		cells = append(cells, day.Courses...)
	}
	v.week = &weekData{week: week, base: base, activeOnly: activeOnly, cells: cells, unarranged: data.Unarranged}
	return cells, data.Unarranged
}

type scoreFilter struct {
	course   string
	merged   bool
	property int
}

func (s *State) ScoreData() query.ScoresData {
	v := s.currentViews()
	key := scoreFilter{s.Academic.ScoreQuery, s.Academic.MergedScores, s.Academic.PropertyFilter}
	if v.scores != nil && v.scoreFilter == key {
		return *v.scores
	}
	opts := query.Options{
		Course: key.course,
		Merged: key.merged,
	}
	switch key.property {
	case 1:
		p := academic.PropertyRequired
		opts.Property = &p
	case 2:
		p := academic.PropertyLimited
		opts.Property = &p
	case 3:
		p := academic.PropertyElective
		opts.Property = &p
	case 4:
		p := academic.PropertyOther
		opts.Property = &p
	}

	data := s.Query.Scores(opts)
	v.scores, v.scoreFilter = &data, key
	return data
}

type scoreCharts struct {
	trend  []academic.SemesterGPAPoint
	labels []string
	counts []float64
}

func (s *State) ScoreCharts() ([]academic.SemesterGPAPoint, []string, []float64) {
	v := s.currentViews()
	if v.charts == nil {
		scores := s.Snapshot.Scores()
		labels, counts := academic.ScoreDistribution(scores)
		v.charts = &scoreCharts{academic.SemesterGPATrend(scores), labels, counts}
	}
	return v.charts.trend, v.charts.labels, v.charts.counts
}

func (s *State) ExamData() query.ExamsData {
	v := s.currentViews()
	if v.exams == nil || v.exams.All != s.Academic.ExamsAll {
		data := s.Query.Exams(query.Options{All: s.Academic.ExamsAll})
		v.exams = &data
	}
	return *v.exams
}
