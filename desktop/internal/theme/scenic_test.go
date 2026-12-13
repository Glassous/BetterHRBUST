package theme

import (
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/imicola/mygo-md3e/tokens"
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

func TestSceneSeasonAndAmbientColorSchemeContrast(t *testing.T) {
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

	// 浅色白昼（night=0）应原样返回基线色板。
	lightBase := LightColorScheme()
	unchanged := ApplyAmbientColorScheme(lightBase, false, AmbientThemeOptions{
		Night:      0,
		Tint:       SceneAccent(SeasonSummer, ""),
		IsFestival: false,
	})
	if unchanged.Background != lightBase.Background || unchanged.Primary != lightBase.Primary {
		t.Fatalf("expected light daytime ambient scheme to preserve base palette")
	}

	// 浅色深夜、深色白昼、深色深夜与节日模式均应产生着色并满足 WCAG 对比度。
	cases := []struct {
		name     string
		dark     bool
		night    float32
		festival string
	}{
		{name: "light-night", dark: false, night: 1.0},
		{name: "dark-day", dark: true, night: 0.0},
		{name: "dark-night-spring-festival", dark: true, night: 1.0, festival: "spring_festival"},
		{name: "light-dusk-mid-autumn", dark: false, night: 0.65, festival: "mid_autumn"},
	}

	for _, tc := range cases {
		base := LightColorScheme()
		if tc.dark {
			base = DarkColorScheme()
		}
		season := SceneSeason(academic.Date{Year: 2026, Month: 12, Day: 13}, tc.festival)
		out := ApplyAmbientColorScheme(base, tc.dark, AmbientThemeOptions{
			Night:      tc.night,
			Tint:       SceneAccent(season, tc.festival),
			IsFestival: tc.festival != "",
		})
		if out.Background == base.Background {
			t.Fatalf("%s: expected background to shift with ambient theme", tc.name)
		}
		if r := tokens.ContrastRatio(out.OnBackground, out.Background); r < 4.5 {
			t.Fatalf("%s: OnBackground contrast = %.2f, want >= 4.5", tc.name, r)
		}
		if r := tokens.ContrastRatio(out.OnSurface, out.SurfaceContainerHighest); r < 4.5 {
			t.Fatalf("%s: OnSurface contrast = %.2f, want >= 4.5", tc.name, r)
		}
		if r := tokens.ContrastRatio(out.OnPrimaryContainer, out.PrimaryContainer); r < 5.5 {
			t.Fatalf("%s: OnPrimaryContainer contrast = %.2f, want >= 5.5", tc.name, r)
		}
		if r := tokens.ContrastRatio(out.Primary, out.SurfaceContainerHighest); r < 4.5 {
			t.Fatalf("%s: Primary contrast on raised surface = %.2f, want >= 4.5", tc.name, r)
		}
	}
}
