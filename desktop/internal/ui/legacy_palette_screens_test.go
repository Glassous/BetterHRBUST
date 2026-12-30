package ui

import (
	"fmt"
	"os"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
	"github.com/imicola/mygo-md3e/tokens"
)

// Compare frames with this same capture test on the original baseline tree.
// All scenes use the demo fixture; no school account or real data is involved.
func TestLegacyPaletteScreens(t *testing.T) {
	if os.Getenv("BHR_APPEARANCE_SHOTS") == "" {
		t.Skip("set BHR_APPEARANCE_SHOTS to capture baseline-comparison frames")
	}
	for _, name := range []string{"brand", "monet", "system", "landscape", "cover"} {
		s := newFixture(t, true, false)
		s.ColorSource = theme.ColorSourceBrand
		if name != "brand" {
			if name == "system" {
				s.SetColorSource(theme.ColorSourceSystem)
				s.SystemAccent = ui.Hex("#915647")
			} else {
				s.SetSeedColor(ui.Hex("#147D72"))
			}
			s.SetColorVariant(tokens.Expressive)
		}
		if name == "landscape" {
			s.Dashboard.Layout.Appearance.LandscapeMonet = true
			s.ChooseLandscape("stars")
		}
		if name == "cover" {
			s.Dashboard.Layout.CoverMonet = true
			s.Dashboard.Layout.CoverFile = "demo-cover.png"
			s.Dashboard.Layout.Appearance.Landscape = "custom"
			s.SaveAppearance()
		}
		for _, dark := range []bool{false, true} {
			mode := app.ThemeModeLight
			if dark {
				mode = app.ThemeModeDark
			}
			s.SetThemeMode(mode)
			for _, high := range []bool{false, true} {
				for _, route := range []string{"exams", "appearance"} {
					s.Navigate(route)
					tt := ui.NewTester(BuildView(s), 1180, 900)
					tt.SetPreferences(ui.Preferences{ReduceMotion: true, HighContrast: high})
					tt.Frame()
					tt.Advance(time.Second)
					tt.Frame()
					captureAppearance(t, tt, fmt.Sprintf("%s-%s-dark-%t-high-%t.png", name, route, dark, high))
				}
			}
		}
	}
}
