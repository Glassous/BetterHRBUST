package ui

import (
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func TestScenicGeometryFollowsResize(t *testing.T) {
	var cache scenicGeometry
	spec := theme.DashboardSceneSpec{}
	now := time.Unix(1000, 0)
	start := cache.get(spec, 900, 320, now)
	for _, w := range []float32{940, 980, 980, 1030} {
		now = now.Add(30 * time.Millisecond)
		if cache.get(spec, w, 320, now) != start {
			t.Fatal("repeated paints during a resize must reuse the original paths")
		}
	}
	now = now.Add(time.Second)
	end := cache.get(spec, 1030, 320, now)
	if end == start || end.key.width != 1030 || cache.get(spec, 1030, 320, now) != end {
		t.Fatal("expected one rebuild at the final width")
	}
	spec.DailySeed++
	if cache.get(spec, 900, 320, now) == end {
		t.Fatal("a different scene must not reuse the previous day's paths")
	}
}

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

	// 3. 春节夜晚（2026-02-17 20:30）：验证农历节日只影响风景岛调色，全局主题背景保持与 Web 一致。
	dayThemeBg := s.CurrentTheme().Colors.Background
	daySceneColors := theme.ComputeSceneColors(s.DashboardSceneSpec())
	s.Clock.Today = academic.Date{Year: 2026, Month: 2, Day: 17}
	s.Clock.MinuteOfDay = 20*60 + 30
	s.Query = query.New(s.Snapshot, s.Clock, app.AppVersion)
	tt.Frame()
	if !tt.HasText("春节快乐") {
		t.Fatalf("expected festival title '春节快乐' on Spring Festival")
	}
	if s.CurrentTheme().Colors.Background != dayThemeBg || s.CurrentTheme().Colors.Background != theme.LightColorScheme().Background {
		t.Fatalf("expected global theme background to stay consistent across night/festival transitions, got %v", s.CurrentTheme().Colors.Background)
	}
	nightSceneColors := theme.ComputeSceneColors(s.DashboardSceneSpec())
	if nightSceneColors.Base == daySceneColors.Base && nightSceneColors.Accent == daySceneColors.Accent {
		t.Fatalf("expected scenic island colors to respond to night/festival transition")
	}
}
