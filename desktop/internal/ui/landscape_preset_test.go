package ui

import (
	"testing"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/egoist/mygo/ui"
	"github.com/imicola/mygo-md3e/tokens"
)

func TestLandscapePresetRender(t *testing.T) {
	s := newFixture(t, true, false)
	s.Clock.Today = academic.Date{Year: 2026, Month: 10, Day: 14}
	for _, v := range []struct {
		id     string
		minute int
		dark   bool
	}{
		{"mountain", 12 * 60, false}, {"stars", 21 * 60, true},
		{"aurora", 12 * 60, false}, {"aurora", 21 * 60, true},
		{"meadow", 12 * 60, false}, {"meadow", 21 * 60, true},
	} {
		t.Run(v.id+map[bool]string{true: "-night", false: "-day"}[v.dark], func(t *testing.T) {
			s.Clock.MinuteOfDay = v.minute
			if v.dark {
				s.SetThemeMode(app.ThemeModeDark)
			} else {
				s.SetThemeMode(app.ThemeModeLight)
			}
			s.Query = query.New(s.Snapshot, s.Clock, app.AppVersion)
			s.ChooseLandscape(v.id)
			if s.Dashboard.Layout.Appearance.Landscape != v.id {
				t.Fatalf("preset %q missing", v.id)
			}
			tt := ui.NewTester(BuildView(s), 1280, 820)
			tt.SetPreferences(ui.Preferences{ReduceMotion: true})
			tt.Frame()
			if !tt.HasText("概览") {
				t.Fatalf("dashboard missing")
			}
			captureAppearance(t, tt, t.Name()[len("TestLandscapePresetRender/"):]+".png")
		})
	}
}

func TestLandscapePresetMonetContrastAndPersistence(t *testing.T) {
	s := newFixture(t, true, true)
	for _, id := range []string{"aurora", "meadow"} {
		for _, mode := range []app.ThemeMode{app.ThemeModeLight, app.ThemeModeDark} {
			s.SetThemeMode(mode)
			s.Dashboard.Layout.Appearance.LandscapeMonet = true
			s.ChooseLandscape(id)
			colors := s.CurrentTheme().Colors
			for _, pair := range []struct {
				name string
				a, b ui.Color
			}{
				{"primary", colors.Primary, colors.OnPrimary},
				{"container", colors.PrimaryContainer, colors.OnPrimaryContainer},
				{"surface", colors.Surface, colors.OnSurface},
			} {
				if cr := tokens.ContrastRatio(pair.a, pair.b); cr < 4.5 {
					t.Errorf("%s %v %s contrast %.2f", id, mode, pair.name, cr)
				}
			}
			reload := app.New(app.Options{DataDir: s.DataDir})
			if reload.Dashboard.Layout.Appearance.Landscape != id || !reload.Dashboard.Layout.Appearance.LandscapeMonet {
				t.Fatalf("preset/palette lost on reload for %s", id)
			}
		}
	}
	s.ResetAppearance()
	if s.Dashboard.Layout.Appearance.Landscape != "auto" {
		t.Fatal("default changed")
	}
}

func TestNewLandscapePresetsAreSelectable(t *testing.T) {
	s := newFixture(t, true, false)
	for _, v := range []struct{ label, id string }{{"北境极光", "aurora"}, {"金色原野", "meadow"}} {
		s.Navigate("dashboard")
		s.Dashboard.LandscapeOpen = true
		tt := ui.NewTester(BuildView(s), 780, 900)
		tt.SetPreferences(ui.Preferences{ReduceMotion: true})
		tt.Frame()
		if !tt.HasText(v.label) {
			t.Fatalf("preset %q missing from picker: %v", v.label, tt.Texts())
		}
		captureAppearance(t, tt, "picker-"+v.id+".png")
		clickText(t, tt, v.label)
		tt.Frame()
		if s.Dashboard.Layout.Appearance.Landscape != v.id {
			t.Fatalf("picker did not choose %q", v.id)
		}
	}
}
