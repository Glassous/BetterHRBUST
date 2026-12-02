package query

import (
	"encoding/json"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestTimetableDesktopOptionsPreserveDefaultProjection(t *testing.T) {
	regular := model.TimetableCell{ID: "regular", Day: 1, SectionIndex: 1, CourseName: "常规课", Weeks: "1-16周"}
	inactive := model.TimetableCell{ID: "inactive", Day: 2, SectionIndex: 2, CourseName: "非本周", Weeks: "8-16周"}
	cancelled := model.TimetableCell{ID: "cancelled", Day: 3, SectionIndex: 3, CourseName: "停课", Weeks: "1-16周"}
	table, err := json.Marshal(model.Timetable{Cells: []model.TimetableCell{regular, inactive, cancelled}})
	if err != nil {
		t.Fatal(err)
	}
	cancellations, err := json.Marshal([]model.CancelledCourseRecord{{
		ID: "cancellation", Week: 7, SourceMatch: academic.BuildSourceMatchFromCell(cancelled, false),
	}})
	if err != nil {
		t.Fatal(err)
	}
	service := New(model.NewFromPairs("", map[string]string{
		model.KeyTimetableCombine: string(table), model.KeyTimetableCancelled: string(cancellations),
	}), Clock{Today: academic.Date{Year: 2026, Month: 10, Day: 12}}, "")
	week := 7
	for _, tc := range []struct {
		options             Options
		inactive, cancelled bool
	}{
		{options: Options{Week: &week}},
		{options: Options{Week: &week, IncludeInactive: true}, inactive: true},
		{options: Options{Week: &week, IncludeOverrides: true}, cancelled: true},
		{options: Options{Week: &week, IncludeInactive: true, IncludeOverrides: true}, inactive: true, cancelled: true},
	} {
		data := service.Timetable(tc.options)
		if len(data.Days[0].Courses) != 1 || (len(data.Days[1].Courses) > 0) != tc.inactive ||
			(len(data.Days[2].Courses) > 0) != tc.cancelled {
			t.Fatalf("unexpected timetable projection: options=%+v days=%+v", tc.options, data.Days)
		}
		if tc.cancelled && !data.Days[2].Courses[0].IsCancelled {
			t.Fatal("desktop projection lost cancellation marker")
		}
	}
}
