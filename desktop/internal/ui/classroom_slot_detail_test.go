package ui

import (
	"testing"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/egoist/mygo/ui"
)

func TestRoomSlotDetailShortPeriods(t *testing.T) {
	for _, mode := range []app.ThemeMode{app.ThemeModeLight, app.ThemeModeDark} {
		s := newFixtureState(t, true)
		s.DisableIO = true
		s.ThemeMode = mode
		room := academic.ClassroomRoom{ID: "demo-a", Name: "示例甲"}
		for section := 2; section <= 12; section += 2 {
			room.Occupancy = append(room.Occupancy, academic.ClassroomOccupancy{Day: 1, Start: section, Span: 1})
		}
		rooms := []academic.ClassroomRoom{room}
		s.Classroom.Schedule.Ready = true
		s.Classroom.Schedule.Value = campus.ClassroomWeekSchedule{Week: 1, Rooms: rooms, Days: []campus.ClassroomDaySchedule{{Day: 1, Rooms: rooms}}}
		s.Classroom.Day = 1
		s.Classroom.MinSpan = 2
		s.Navigate("classrooms")
		tt := ui.NewTester(BuildView(s), 1280, 920)
		clickText(t, tt, room.Name)
		if !s.Classroom.DetailOpen {
			t.Fatal("could not open room detail")
		}
		clickText(t, tt, "空闲时段")
		if !tt.HasText("所查时段没有符合条件的空档") {
			t.Fatal("threshold mismatch is missing")
		}
		clickText(t, tt, "查看单节空档")
		if s.Classroom.MinSpan != 2 || !tt.HasText("连续至少 1 节 · 6 段") || !tt.HasText("周一 1 节 · 3 节 · 5 节 · 7 节 · 9 节 · 11 节") {
			t.Fatal("last single period must be visible in the detail tab")
		}
		clickText(t, tt, "占用矩阵")
		if s.Classroom.DetailTab != 0 || !tt.HasText("未查") {
			t.Fatal("cannot return to occupancy grid")
		}
		clickText(t, tt, "关闭")
		if s.Classroom.DetailOpen {
			t.Fatal("close did not return to room list")
		}
	}
}

func TestRoomSlotDetailOnlyShowsReturnedRoomDays(t *testing.T) {
	a := academic.ClassroomRoom{ID: "example-a", Name: "相同名字"}
	b := academic.ClassroomRoom{ID: "example-b", Name: "相同名字"}
	state := &app.ClassroomState{Selected: a, MinSpan: 1}
	state.Schedule.Value.Days = []campus.ClassroomDaySchedule{{Day: 1, Rooms: []academic.ClassroomRoom{a}}, {Day: 2, Rooms: []academic.ClassroomRoom{b}}}
	shell := &app.State{}
	shell.Config.UI.Language = "zh-CN"
	total, known, lines := classroomSlotDayLines(shell, state, 1)
	if total != 1 || known != 1 || len(lines) != 1 || lines[0] != "周一 1–12 节" {
		t.Fatalf("week included data not returned for this room: %d %d %q", total, known, lines)
	}
	state.Day = 2
	total, known, lines = classroomSlotDayLines(shell, state, 1)
	if total != 0 || known != 0 || len(lines) != 0 {
		t.Fatalf("missing room should have no observed record: %d %d %q", total, known, lines)
	}
}
