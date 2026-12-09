package query

import (
	"encoding/json"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestScheduleAdvance(t *testing.T) {
	// 2026-11-13 is Friday of week 11 (2026 秋, 19 weeks)
	friday := academic.Date{Year: 2026, Month: 11, Day: 13}
	sunday := academic.Date{Year: 2026, Month: 11, Day: 15}

	table, err := json.Marshal(model.Timetable{
		Cells: []model.TimetableCell{
			{ID: "c1", CourseName: "高等数学", Day: 5, SectionIndex: 1, Weeks: "1-12周"},
			{ID: "c2", CourseName: "大学英语", Day: 1, SectionIndex: 2, Weeks: "1-12周"},
		},
	})
	if err != nil {
		t.Fatal(err)
	}
	snap := model.NewFromPairs("", map[string]string{
		model.KeyTimetableCombine: string(table),
	})
	svc := New(snap, Clock{Today: friday, MinuteOfDay: 12 * 60}, "")

	// Friday 12:00: section 1 ended (09:50), no more classes on Fri/Sat/Sun -> week finished, next week = 12
	adv := svc.ScheduleAdvance(friday, 12*60)
	if !adv.TodayFinished {
		t.Fatalf("expected TodayFinished=true on Friday 12:00")
	}
	if !adv.WeekFinished || !adv.HasNextWeek || adv.NextWeek != 12 {
		t.Fatalf("expected WeekFinished=true, HasNextWeek=true, NextWeek=12, got %+v", adv)
	}
	if adv.SemesterCoursesFinished {
		t.Fatalf("expected SemesterCoursesFinished=false when week 12 has classes")
	}

	// Friday 09:00: section 1 not ended yet
	advMorning := svc.ScheduleAdvance(friday, 9*60)
	if advMorning.TodayFinished || advMorning.WeekFinished {
		t.Fatalf("expected TodayFinished=false at 09:00, got %+v", advMorning)
	}

	// Sunday of week 12 after classes: week 12 is last active week -> SemesterCoursesFinished=true
	sundayW12 := sunday.AddDays(7)
	advLast := svc.ScheduleAdvance(sundayW12, 20*60)
	if !advLast.TodayFinished || !advLast.WeekFinished || !advLast.SemesterCoursesFinished {
		t.Fatalf("expected SemesterCoursesFinished=true after week 12, got %+v", advLast)
	}
	if advLast.HasNextWeek {
		t.Fatalf("expected HasNextWeek=false when semester courses finished")
	}
}

func TestActiveFestivalOn(t *testing.T) {
	cases := []struct {
		date academic.Date
		want string
	}{
		{academic.Date{Year: 2025, Month: 2, Day: 2}, "setsubun"},
		{academic.Date{Year: 2026, Month: 1, Day: 1}, "new_year"},
		{academic.Date{Year: 2026, Month: 2, Day: 3}, "setsubun"},
		{academic.Date{Year: 2026, Month: 2, Day: 16}, "chuxi"},
		{academic.Date{Year: 2026, Month: 2, Day: 17}, "spring_festival"},
		{academic.Date{Year: 2030, Month: 2, Day: 3}, "spring_festival"},
		{academic.Date{Year: 2026, Month: 3, Day: 3}, "lantern_festival"},
		{academic.Date{Year: 2026, Month: 4, Day: 5}, "easter"},
		{academic.Date{Year: 2027, Month: 3, Day: 28}, "easter"},
		{academic.Date{Year: 2026, Month: 6, Day: 19}, "dragon_boat"},
		{academic.Date{Year: 2026, Month: 9, Day: 25}, "mid_autumn"},
		{academic.Date{Year: 2026, Month: 10, Day: 31}, "halloween"},
		{academic.Date{Year: 2025, Month: 11, Day: 5}, "yi_peng"},
		{academic.Date{Year: 2026, Month: 11, Day: 24}, "yi_peng"},
		{academic.Date{Year: 2027, Month: 11, Day: 14}, "yi_peng"},
		{academic.Date{Year: 2026, Month: 11, Day: 26}, "thanksgiving"},
		{academic.Date{Year: 2027, Month: 11, Day: 25}, "thanksgiving"},
		{academic.Date{Year: 2026, Month: 12, Day: 24}, "christmas_eve"},
		{academic.Date{Year: 2026, Month: 12, Day: 25}, "christmas"},
		{academic.Date{Year: 2026, Month: 12, Day: 26}, ""},
	}
	for _, tc := range cases {
		if got := ActiveFestivalOn(tc.date); got != tc.want {
			t.Fatalf("ActiveFestivalOn(%+v) = %q, want %q", tc.date, got, tc.want)
		}
	}
}
