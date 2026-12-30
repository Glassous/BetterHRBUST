package app

import (
	"path/filepath"
	"testing"

	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
	"github.com/imicola/mygo-md3e/tokens"
)

func TestInterfacePaletteIsAReversibleOverride(t *testing.T) {
	for _, source := range []theme.ColorSource{theme.ColorSourceBrand, theme.ColorSourceMonet, theme.ColorSourceSystem} {
		t.Run(string(source), func(t *testing.T) {
			d := t.TempDir()
			opts := Options{DataDir: d, ConfigPath: filepath.Join(d, "config.json")}
			s := New(opts)
			s.SetThemeMode(ThemeModeDark)
			s.SetSeedColor(ui.Hex("#A42C69"))
			s.SetColorVariant(tokens.Expressive)
			s.SetColorSource(source)
			s.SystemAccent = ui.Hex("#648E31")
			s.Dashboard.Layout.Appearance.Font = 1.25
			s.Dashboard.Layout.Appearance.Radius = 0.8
			s.ChooseLandscape("forest")
			for _, linked := range []bool{false, true} {
				a := &s.Dashboard.Layout.Appearance
				a.LandscapeMonet = linked
				s.SaveAppearance()
				before := *a
				colors := s.CurrentTheme().Colors
				cfg := s.Config.UI
				for _, p := range theme.InterfacePalettes {
					a.InterfacePalette = p.ID
					s.SaveAppearance()
					expected := theme.BuildThemeWithConfig(theme.ThemeConfig{Dark: true, Source: theme.ColorSourceMonet, Seed: p.Seed, Variant: p.Variant, InterfacePalette: true})
					if s.CurrentTheme().Colors != expected.Colors || s.CurrentTheme() != s.CurrentTheme() {
						t.Fatal("preset/cache not applied", p.ID)
					}
					r := New(opts)
					r.SystemAccent = s.SystemAccent
					if r.CurrentTheme().Colors != expected.Colors || r.Dashboard.Layout.Appearance != *a || r.Config.UI != cfg {
						t.Fatal("settings not persisted independently", p.ID)
					}
					r.Dashboard.Layout.Appearance.InterfacePalette = ""
					r.SaveAppearance()
					if r.Dashboard.Layout.Appearance != before || r.CurrentTheme().Colors != colors {
						t.Fatal("restoring previous configuration changed data", p.ID)
					}
				}
				a.InterfacePalette = "invalid-future-key"
				s.SaveAppearance()
				if a.InterfacePalette != "" || *a != before || s.CurrentTheme().Colors != colors {
					t.Fatal("unknown id should preserve existing configuration")
				}
			}
			s.Dashboard.Layout.Appearance.InterfacePalette = "rose"
			s.ResetAppearance()
			if s.Dashboard.Layout.Appearance.InterfacePalette != "" {
				t.Fatal("global reset retained palette")
			}
		})
	}
}

func TestInterfacePaletteCacheDistinguishesLegacySameSeed(t *testing.T) {
	s := New(Options{DisableIO: true})
	p := theme.InterfacePalettes[2]
	s.SetSeedColor(p.Seed)
	s.SetColorVariant(p.Variant)
	before := s.CurrentTheme()
	if before.SurfaceStyle != tokens.SurfaceTonal {
		t.Fatal("legacy custom scheme changed")
	}
	s.Dashboard.Layout.Appearance.InterfacePalette = p.ID
	during := s.CurrentTheme()
	if during == before || during.SurfaceStyle != tokens.SurfaceNeutral || during.Colors == before.Colors {
		t.Fatal("same seed must not reuse legacy cache")
	}
	s.Dashboard.Layout.Appearance.InterfacePalette = ""
	after := s.CurrentTheme()
	if after == during || after.SurfaceStyle != before.SurfaceStyle || after.Colors != before.Colors {
		t.Fatal("legacy cache not restored")
	}
}
