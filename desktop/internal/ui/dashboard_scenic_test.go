package ui

import (
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
)

func TestDashboardScenicIslandDayNightFestivalAndReduceMotion(t *testing.T) {
	s := newFixtureState(t, true)

	// 1. 冬季夜晚普通日（12 月 13 日 21:00）：验证风景岛渲染、主标题与 ReduceMotion 无残留动画帧。
	s.Clock.Today = academic.Date{Year: 2026, Month: 12, Day: 13}
	s.Clock.MinuteOfDay = 21 * 60
	s.Query = query.New(s.Snapshot, s.Clock, app.AppVersion)

	tt := ui.NewTester(BuildView(s), 1280, 820)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()
	if !tt.HasText("概览") {
		t.Fatalf("expected scenic island title '概览'")
	}
	if !tt.HasText("12月13日") {
		t.Fatalf("expected formatted date in scenic island")
	}
	tt.Advance(500 * time.Millisecond)
	if tt.FramePending() {
		t.Fatalf("expected ReduceMotion scenic island to leave no pending frames")
	}

	// 2. 圣诞节（12 月 25 日 14:00）：验证节日标题与副标题替换。
	s.Clock.Today = academic.Date{Year: 2026, Month: 12, Day: 25}
	s.Clock.MinuteOfDay = 14 * 60
	s.Query = query.New(s.Snapshot, s.Clock, app.AppVersion)
	tt.Frame()
	if !tt.HasText("圣诞快乐") {
		t.Fatalf("expected festival title '圣诞快乐' on Christmas")
	}

	// 3. 春节夜晚（2026-02-17 20:30）：验证农历节日与全局氛围主题色板联动。
	dayThemeBg := s.CurrentTheme().Colors.Background
	s.Clock.Today = academic.Date{Year: 2026, Month: 2, Day: 17}
	s.Clock.MinuteOfDay = 20*60 + 30
	s.Query = query.New(s.Snapshot, s.Clock, app.AppVersion)
	tt.Frame()
	if !tt.HasText("春节快乐") {
		t.Fatalf("expected festival title '春节快乐' on Spring Festival")
	}
	if s.CurrentTheme().Colors.Background == dayThemeBg {
		t.Fatalf("expected ambient theme background to respond to night/festival transition")
	}
}
