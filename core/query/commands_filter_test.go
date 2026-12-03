package query_test

import (
	"testing"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
)

func TestQueryFilterParityEnhancements(t *testing.T) {
	storage := loadFixture(t, "fixtures/storage-full.json")
	snap := snapshotOf(t, map[string]any{"storage": storage})
	today, _ := academic.ParseISODate("2026-11-13")
	svc := query.New(snap, query.Clock{Today: today, MinuteOfDay: 600}, "test")

	// 1. Scores --year & --term filtering (while keeping full Stats)
	scores := svc.Scores(query.Options{Year: "2025", Term: "春"})
	if len(scores.Scores) != 1 || scores.Scores[0].CourseID != "E1" {
		t.Fatalf("expected only E1 for 2025 春, got %+v", scores.Scores)
	}
	if scores.Filters.Year == nil || *scores.Filters.Year != "2025" || scores.Filters.Term == nil || *scores.Filters.Term != "春" {
		t.Fatalf("filters year/term not populated: %+v", scores.Filters)
	}
	if scores.Stats.RawCourseCount != 3 {
		t.Fatalf("stats must still reflect all 3 records, got %d", scores.Stats.RawCourseCount)
	}

	// 2. Timetable --course filtering (week view & unarranged)
	week := 5
	tb := svc.Timetable(query.Options{Week: &week, Course: "示例课程B"})
	if tb.CourseFilter == nil || *tb.CourseFilter != "示例课程B" {
		t.Fatalf("expected courseFilter set, got %v", tb.CourseFilter)
	}
	matchedCells := 0
	for _, d := range tb.Days {
		matchedCells += len(d.Courses)
	}
	if matchedCells != 1 || len(tb.Unarranged) != 0 {
		t.Fatalf("expected 1 matched cell and 0 unarranged, got %d cells, %d unarranged", matchedCells, len(tb.Unarranged))
	}
	tbUnarranged := svc.Timetable(query.Options{Week: &week, Course: "示例课程C"})
	if len(tbUnarranged.Unarranged) != 1 || tbUnarranged.Unarranged[0].CourseName != "示例课程C" {
		t.Fatalf("expected 1 matched unarranged course, got %+v", tbUnarranged.Unarranged)
	}

	// 3. Timetable SingleDay (--date) on today preserves ended classes unless Today=true
	lateSvc := query.New(snap, query.Clock{Today: today, MinuteOfDay: 1300}, "test")
	singleDate := lateSvc.Timetable(query.Options{Date: &today, SingleDay: true})
	if !singleDate.SingleDay || len(singleDate.Days) != 1 || len(singleDate.Days[0].Courses) != 1 {
		t.Fatalf("SingleDay --date should include classes on that day regardless of current time: %+v", singleDate)
	}
	singleToday := lateSvc.Timetable(query.Options{Today: true})
	if !singleToday.SingleDay || len(singleToday.Days) != 1 || len(singleToday.Days[0].Courses) != 0 {
		t.Fatalf("--today should filter out ended classes: %+v", singleToday)
	}

	// 4. Exams --course filtering + metadata
	allExams := svc.Exams(query.Options{All: true})
	if len(allExams.Exams) != 2 ||
		allExams.Exams[0].Exam.CourseName != "高等数学" ||
		allExams.Exams[1].Exam.CourseName != "线性代数" {
		t.Fatalf("全部考试应按时间倒序（越新越上），实际：%+v", allExams.Exams)
	}
	exams := svc.Exams(query.Options{All: true, Course: "线性"})
	if exams.Filter != "all" || exams.WindowDays != nil || exams.Total != 2 || len(exams.Exams) != 1 {
		t.Fatalf("unexpected exams filtered result: %+v", exams)
	}
	recentExams := svc.Exams(query.Options{})
	if recentExams.Filter != "recent" || recentExams.WindowDays == nil || *recentExams.WindowDays != 7 {
		t.Fatalf("unexpected recent exams metadata: %+v", recentExams)
	}

	// 5. Doctor calendar metadata
	doc := svc.Doctor()
	if doc.Calendar.Label == nil || *doc.Calendar.Label != "2026 秋" || doc.Calendar.TeachingWeek == nil || *doc.Calendar.TeachingWeek != 11 {
		t.Fatalf("unexpected doctor calendar: %+v", doc.Calendar)
	}
	_ = model.DataCounts{}
}
