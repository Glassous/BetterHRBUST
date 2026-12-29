package ui

import (
	"fmt"
	"image/color"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
)

func TestInterfacePaletteKeyboardAndPersistence(t *testing.T) {
	s := newFixture(t, true, true)
	s.SetThemeMode(app.ThemeModeDark)
	s.Navigate("settings")
	tt := ui.NewTester(BuildView(s), 1280, 900)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()
	for _, p := range theme.InterfacePalettes {
		if _, ok := tt.AccessByRole(ui.RoleRadio, p.Label); !ok {
			t.Fatal("preset not discoverable", p.ID)
		}
	}
	clickText(t, tt, "石墨灰")
	tt.Frame()
	tt.Key(0, ui.KeyRight)
	tt.Frame()
	if s.Dashboard.Layout.Appearance.InterfacePalette != "forest" {
		t.Fatalf("keyboard selected %q", s.Dashboard.Layout.Appearance.InterfacePalette)
	}
	reload := app.New(app.Options{DataDir: s.DataDir, ConfigPath: filepath.Join(s.DataDir, "config.json")})
	if reload.Dashboard.Layout.Appearance.InterfacePalette != "forest" {
		t.Fatal("clicked theme not saved")
	}
	clickText(t, tt, "原有配色")
	tt.Frame()
	if s.Dashboard.Layout.Appearance.InterfacePalette != "" || !tt.HasText("具体风格设置") {
		t.Fatal("old settings not restored")
	}
}

// Verify the rendered segmented selector, not just the theoretical roles:
// the previous translucent glass drew black text on a dark gray-blue pill.
func TestInterfacePaletteSelectedControlActualPixels(t *testing.T) {
	for _, mode := range []app.ThemeMode{app.ThemeModeLight, app.ThemeModeDark} {
		s := newFixture(t, true, false)
		s.SetThemeMode(mode)
		s.Dashboard.Layout.Appearance.InterfacePalette = "graphite"
		s.SaveAppearance()
		s.Navigate("settings")
		tt := ui.NewTester(BuildView(s), 1180, 820)
		tt.SetPreferences(ui.Preferences{ReduceMotion: true})
		tt.Frame()
		tt.Advance(time.Second)
		tt.Frame()
		label := "浅色"
		if mode == app.ThemeModeDark {
			label = "深色"
		}
		el, ok := tt.AccessByRole(ui.RoleTab, label)
		if !ok || !el.Selected {
			t.Fatal("missing active segment", label)
		}
		ink := s.CurrentTheme().Colors.OnSecondaryContainer
		fill := s.CurrentTheme().Colors.SecondaryContainer
		b := el.Bounds
		img := tt.Image()
		inkPixels, fillPixels := 0, 0
		for y := int(b.Y) + 3; y < int(b.Y+b.H)-3; y++ {
			for x := int(b.X) + 3; x < int(b.X+b.W)-3; x++ {
				v := color.NRGBAModel.Convert(img.At(x, y)).(color.NRGBA)
				if v.R == fill.R && v.G == fill.G && v.B == fill.B {
					fillPixels++
				}
				if v.R == ink.R && v.G == ink.G && v.B == ink.B {
					inkPixels++
				}
			}
		}
		if fillPixels < 40 || inkPixels < 4 {
			t.Fatalf("%s: expected readable selected tab, got %d fill / %d ink pixels, bounds=%v", label, fillPixels, inkPixels, b)
		}
		t.Logf("%s: sampled %d fill / %d ink pixels", label, fillPixels, inkPixels)
	}
}

func TestInterfacePaletteScreens(t *testing.T) {
	if os.Getenv("BHR_APPEARANCE_SHOTS") == "" {
		t.Skip("set BHR_APPEARANCE_SHOTS to write comparison frames")
	}
	s := newFixture(t, true, false)
	for _, dark := range []bool{false, true} {
		for _, id := range []string{"", "graphite", "forest", "sand", "rose"} {
			m := app.ThemeModeLight
			if dark {
				m = app.ThemeModeDark
			}
			s.SetThemeMode(m)
			s.Dashboard.Layout.Appearance.InterfacePalette = id
			s.SaveAppearance()
			for _, route := range []string{"settings", "exams"} {
				s.Navigate(route)
				tt := ui.NewTester(BuildView(s), 1180, 820)
				tt.SetPreferences(ui.Preferences{ReduceMotion: true})
				tt.Frame()
				tt.Advance(time.Second)
				tt.Frame()
				label := id
				if label == "" {
					label = "original"
				}
				captureAppearance(t, tt, fmt.Sprintf("%s-%s-dark_%t.png", route, label, dark))
			}
		}
	}
}
