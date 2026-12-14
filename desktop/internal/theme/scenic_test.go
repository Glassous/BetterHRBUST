package theme

import (
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
)

func TestHarbinAstronomySolsticeAndMoonPhase(t *testing.T) {
	loc := HarbinLocation()

	// 夏至正午（哈尔滨 45.75°N）：太阳高度角应高于 60°，处于白昼且星空不可见。
	summerNoon := time.Date(2026, 6, 21, 11, 35, 0, 0, loc)
	sSummer := HarbinCelestialAt(summerNoon)
	if sSummer.Sun.Altitude < 60 || sSummer.Sun.Altitude > 70 {
		t.Fatalf("summer solstice noon sun altitude = %.2f, want in [60, 70]", sSummer.Sun.Altitude)
	}
	if sSummer.LightPhase() != LightDay {
		t.Fatalf("summer noon LightPhase = %v, want LightDay", sSummer.LightPhase())
	}
	if sSummer.Stars() != 0 || sSummer.Darkness() != 0 {
		t.Fatalf("summer noon expected stars=0, darkness=0; got stars=%.3f darkness=%.3f", sSummer.Stars(), sSummer.Darkness())
	}

	// 冬至深夜：太阳高度角远低于 -12°，处于深夜且星空完全可见。
	winterMidnight := time.Date(2026, 12, 22, 0, 30, 0, 0, loc)
	sWinter := HarbinCelestialAt(winterMidnight)
	if sWinter.Sun.Altitude > -50 {
		t.Fatalf("winter midnight sun altitude = %.2f, want < -50", sWinter.Sun.Altitude)
	}
	if sWinter.LightPhase() != LightNight {
		t.Fatalf("winter midnight LightPhase = %v, want LightNight", sWinter.LightPhase())
	}
	if sWinter.Stars() < 0.99 || sWinter.Darkness() < 0.99 {
		t.Fatalf("winter midnight expected stars≈1, darkness≈1; got stars=%.3f darkness=%.3f", sWinter.Stars(), sWinter.Darkness())
	}
	if sWinter.Fraction < 0 || sWinter.Fraction > 1 {
		t.Fatalf("moon fraction out of [0,1]: %.3f", sWinter.Fraction)
	}

	// 日出与日落顺序及方位角合理性（东升西落）
	ev := HarbinDailyEvents(academic.Date{Year: 2026, Month: 6, Day: 21})
	if !ev.Sunrise.Before(ev.Noon) || !ev.Noon.Before(ev.Sunset) {
		t.Fatalf("invalid daily event order: rise=%v noon=%v set=%v", ev.Sunrise, ev.Noon, ev.Sunset)
	}
	if ev.SunriseAzimuth >= 120 || ev.SunsetAzimuth <= 240 {
		t.Fatalf("unexpected summer solstice azimuths: rise=%.1f set=%.1f", ev.SunriseAzimuth, ev.SunsetAzimuth)
	}
}

func TestSceneSeasonAndColors(t *testing.T) {
	if got := SceneSeason(academic.Date{Year: 2026, Month: 12, Day: 13}, ""); got != SeasonWinter {
		t.Fatalf("Dec season = %v, want SeasonWinter", got)
	}
	if got := SceneSeason(academic.Date{Year: 2026, Month: 4, Day: 20}, ""); got != SeasonSpring {
		t.Fatalf("Apr season = %v, want SeasonSpring", got)
	}
	if got := SceneSeason(academic.Date{Year: 2026, Month: 7, Day: 10}, ""); got != SeasonSummer {
		t.Fatalf("Jul season = %v, want SeasonSummer", got)
	}
	if got := SceneSeason(academic.Date{Year: 2026, Month: 10, Day: 1}, ""); got != SeasonAutumn {
		t.Fatalf("Oct season = %v, want SeasonAutumn", got)
	}
	if got := SceneSeason(academic.Date{Year: 2026, Month: 7, Day: 10}, "christmas"); got != SeasonWinter {
		t.Fatalf("christmas festival season = %v, want SeasonWinter", got)
	}

	loc := HarbinLocation()
	dayDate := academic.Date{Year: 2026, Month: 12, Day: 13}
	daySky := HarbinCelestialAt(time.Date(2026, 12, 13, 12, 0, 0, 0, loc))
	nightSky := HarbinCelestialAt(time.Date(2026, 12, 13, 22, 0, 0, 0, loc))

	dayColors := ComputeSceneColors(BuildDashboardSceneSpec(dayDate, daySky, "", false, true))
	nightColors := ComputeSceneColors(BuildDashboardSceneSpec(dayDate, nightSky, "", false, true))
	festColors := ComputeSceneColors(BuildDashboardSceneSpec(dayDate, nightSky, "spring_festival", false, true))

	if dayColors.Sky == nightColors.Sky {
		t.Fatalf("expected scenic sky color to differ between noon and night")
	}
	if nightColors.Base == festColors.Base || nightColors.Accent == festColors.Accent {
		t.Fatalf("expected festival scenic colors to differ from regular night")
	}
}
