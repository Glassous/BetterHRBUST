package theme

import (
	"fmt"
	"math"
	"testing"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/tokens"
)

func TestInterfacePaletteRoles(t *testing.T) {
	for _, p := range InterfacePalettes {
		for _, dark := range []bool{false, true} {
			t.Run(fmt.Sprintf("%s/dark=%t", p.ID, dark), func(t *testing.T) {
				th := BuildThemeWithConfig(ThemeConfig{Source: ColorSourceMonet, Seed: p.Seed, Variant: p.Variant, Dark: dark, InterfacePalette: true})
				s := th.Colors
				hi := th.WithPreferences(ui.Preferences{HighContrast: true, ReduceMotion: true})
				if hi.Colors == s || hi.Colors.OnSurface == hi.Colors.Surface || tokens.ContrastRatio(hi.Colors.OnSurface, hi.Colors.Surface) < 7 || !hi.ReduceMotion {
					t.Fatal("lost high contrast / reduced motion")
				}
				if !usesPaletteGlass(th) {
					t.Fatal("preset must opt in to palette-aware controls")
				}
				lowest := math.Inf(1)
				minOutline := math.Inf(1)
				n := 0
				check := func(name string, fg, bg ui.Color, min float64) {
					t.Helper()
					r := tokens.ContrastRatio(fg, bg)
					n++
					if fg.A != 255 || bg.A != 255 || r < min {
						t.Errorf("%s: %s on %s ratio %.2f < %.1f or not opaque", name, FormatHexColor(fg), FormatHexColor(bg), r, min)
					}
					if min == 4.5 {
						lowest = math.Min(lowest, r)
					} else {
						minOutline = math.Min(minOutline, r)
					}
				}
				for _, v := range []struct {
					name   string
					fg, bg ui.Color
				}{
					{"background", s.OnBackground, s.Background}, {"inverse", s.InverseOnSurface, s.InverseSurface}, {"inversePrimary", s.InversePrimary, s.InverseSurface},
					{"primary", s.OnPrimary, s.Primary}, {"primaryContainer", s.OnPrimaryContainer, s.PrimaryContainer},
					{"secondary", s.OnSecondary, s.Secondary}, {"secondaryContainer", s.OnSecondaryContainer, s.SecondaryContainer},
					{"tertiary", s.OnTertiary, s.Tertiary}, {"tertiaryContainer", s.OnTertiaryContainer, s.TertiaryContainer},
					{"error", s.OnError, s.Error}, {"errorContainer", s.OnErrorContainer, s.ErrorContainer},
					{"success", th.OnSuccess, th.Success}, {"successContainer", th.OnSuccessContainer, th.SuccessContainer},
					{"warning", th.OnWarning, th.Warning}, {"warningContainer", th.OnWarningContainer, th.WarningContainer},
				} {
					check(v.name, v.fg, v.bg, 4.5)
				}
				for _, v := range []struct {
					name                      string
					fixed, dim, on, onVariant ui.Color
				}{
					{"primary", s.PrimaryFixed, s.PrimaryFixedDim, s.OnPrimaryFixed, s.OnPrimaryFixedVariant},
					{"secondary", s.SecondaryFixed, s.SecondaryFixedDim, s.OnSecondaryFixed, s.OnSecondaryFixedVariant},
					{"tertiary", s.TertiaryFixed, s.TertiaryFixedDim, s.OnTertiaryFixed, s.OnTertiaryFixedVariant},
				} {
					for _, bg := range []ui.Color{v.fixed, v.dim} {
						check(v.name+" fixed", v.on, bg, 4.5)
						check(v.name+" fixed variant", v.onVariant, bg, 4.5)
					}
				}
				surfaces := []ui.Color{s.SurfaceContainerLowest, s.SurfaceContainerLow, s.SurfaceContainer, s.SurfaceContainerHigh, s.SurfaceContainerHighest}
				for i, bg := range surfaces {
					if i > 0 && (tokens.RelativeLuminance(bg) > tokens.RelativeLuminance(surfaces[i-1])) != dark {
						t.Fatalf("lost layer ordering %d", i)
					}
					if i > 0 && bg == surfaces[i-1] {
						t.Fatalf("collapsed layers %d", i)
					}
				}
				for _, bg := range append(surfaces, s.Surface, s.SurfaceDim, s.SurfaceBright, s.SurfaceVariant) {
					check("onSurface", s.OnSurface, bg, 4.5)
					check("onSurfaceVariant", s.OnSurfaceVariant, bg, 4.5)
					if p.ID == "graphite" && (bg.R != bg.G || bg.G != bg.B) {
						t.Errorf("graphite surface is tinted: %s", FormatHexColor(bg))
					}
				}
				for _, bg := range append(surfaces, s.Surface) {
					check("accent text", s.Primary, bg, 4.5)
					check("error text", s.Error, bg, 4.5)
					check("outline", s.Outline, bg, 3)
				}
				t.Logf("%d checks: text %.2f:1 (floor), outline %.2f:1 (floor); background=%s card=%s high=%s selected=%s text=%s muted=%s", n, lowest, minOutline, FormatHexColor(s.Background), FormatHexColor(s.SurfaceContainer), FormatHexColor(s.SurfaceContainerHigh), FormatHexColor(s.SecondaryContainer), FormatHexColor(s.OnSurface), FormatHexColor(s.OnSurfaceVariant))
			})
		}
	}
}

func TestLegacyGlassUnchanged(t *testing.T) {
	for _, source := range []ColorSource{ColorSourceBrand, ColorSourceMonet, ColorSourceSystem} {
		for _, p := range InterfacePalettes {
			for _, dark := range []bool{false, true} {
				th := BuildThemeWithConfig(ThemeConfig{Source: source, Seed: p.Seed, Variant: p.Variant, Dark: dark})
				for _, v := range []*md3e.Theme{th, th.WithPreferences(ui.Preferences{HighContrast: true})} {
					if usesPaletteGlass(v) {
						t.Fatalf("legacy %s / %s accidentally activated palette-aware controls", source, p.ID)
					}
				}
			}
		}
	}
}
