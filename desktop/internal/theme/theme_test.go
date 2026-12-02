package theme

import (
	"github.com/Glassous/BetterHRBUST/core/academic"
	"testing"
	"time"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"
)

func TestBuildThemeExactAndroidColorsAndShapes(t *testing.T) {
	light := BuildTheme(false, false)
	if light.Dark {
		t.Fatalf("expected light theme")
	}
	if light.Colors.Surface != ui.Hex("#F5F6FA") {
		t.Fatalf("light surface = %v, want #F5F6FA", light.Colors.Surface)
	}
	if light.Colors.SurfaceContainer != ui.Hex("#FFFFFF") {
		t.Fatalf("light surfaceContainer = %v, want #FFFFFF", light.Colors.SurfaceContainer)
	}
	if light.Colors.Primary != ui.Hex("#4355B9") {
		t.Fatalf("light primary = %v, want #4355B9", light.Colors.Primary)
	}
	if light.Shapes.Radius(tokens.ShapeExtraLarge) != 28 {
		t.Fatalf("ShapeExtraLarge = %v, want 28", light.Shapes.Radius(tokens.ShapeExtraLarge))
	}
	if light.Shapes.Radius(tokens.ShapeExtraLargeIncreased) != 32 {
		t.Fatalf("ShapeExtraLargeIncreased = %v, want 32", light.Shapes.Radius(tokens.ShapeExtraLargeIncreased))
	}
	if light.Shapes.Radius(tokens.ShapeExtraExtraLarge) != 48 {
		t.Fatalf("ShapeExtraExtraLarge = %v, want 48", light.Shapes.Radius(tokens.ShapeExtraExtraLarge))
	}

	dark := BuildTheme(true, true)
	if !dark.Dark || !dark.ReduceMotion {
		t.Fatalf("expected dark + reduceMotion theme")
	}
	if dark.Colors.Surface != ui.Hex("#0E1117") {
		t.Fatalf("dark surface = %v, want #0E1117", dark.Colors.Surface)
	}
	if dark.Colors.SurfaceContainerLowest != ui.Hex("#161A23") {
		t.Fatalf("dark surfaceContainerLowest = %v, want #161A23", dark.Colors.SurfaceContainerLowest)
	}
	if dark.Colors.Primary != ui.Hex("#B8C4FF") {
		t.Fatalf("dark primary = %v, want #B8C4FF", dark.Colors.Primary)
	}
}

func TestThemeScopeAndExpressiveComponents(t *testing.T) {
	th := BuildTheme(false, true)
	var observedPrimary ui.Color
	clicked := false

	tt := ui.NewTester(func(c *ui.Context) {
		md3e.ThemeScope(c, th, func() {
			observedPrimary = md3e.CurrentTheme(c).Colors.Primary
			ui.Column(c).Fill().Padding(16).Gap(12).Children(func() {
				BentoAccentCard(c.Key("accent-test"), func() {
					ui.Row(c).Gap(8).AlignItems(ui.Center).Children(func() {
						OrganicIconBadge(c, symbols.Schedule.Draw, OrganicIconBadgeOptions{
							Shape: OrganicSoftBurst,
						})
						MetricPill(c, "第 5 周", MetricPillOptions{TabularNums: true})
					})
				}, BentoAccentCardOptions{
					Shape: OrganicSoftBurst,
					Label: "AccentCard",
					OnClick: func() {
						clicked = true
					},
				})
				TonalSurfaceCard(c.Key("tonal-test"), func() {
					md3e.TextWith(c, "普通卡片内容", md3e.TextOptions{Role: tokens.BodyMedium})
				})
				WarningBanner(c, "会话已过期", "离线浏览缓存", "重新登录", func() {})
			})
		}).Fill()
	}, 800, 600)

	if observedPrimary != ui.Hex("#4355B9") {
		t.Fatalf("ThemeScope primary = %v, want #4355B9", observedPrimary)
	}
	if !tt.HasText("第 5 周") || !tt.HasText("普通卡片内容") || !tt.HasText("会话已过期") {
		t.Fatalf("expected expressive components text to render, got %v", tt.Texts())
	}
	if err := tt.Click("AccentCard"); err != nil {
		t.Fatalf("click AccentCard: %v", err)
	}
	if !clicked {
		t.Fatalf("expected BentoAccentCard OnClick to run")
	}
	tt.Advance(500 * time.Millisecond)
	if tt.FramePending() {
		t.Fatalf("expected ReduceMotion components to settle with no pending frames")
	}
}

func TestCoursePaletteGoldenAngleDeterminism(t *testing.T) {
	p1 := NewCoursePalette()
	p2 := NewCoursePalette()

	p1.Register([]string{"高等数学", "数据结构", "大学物理"})
	p2.Register([]string{"大学物理", "高等数学", "数据结构"})

	for _, name := range []string{"高等数学", "数据结构", "大学物理"} {
		if p1.HueOf(name) != p2.HueOf(name) {
			t.Fatalf("hue mismatch for %s: %d vs %d", name, p1.HueOf(name), p2.HueOf(name))
		}
	}
	if p1.HueOf("") != academic.FallbackCourseHue {
		t.Fatalf("empty key hue = %d, want %d", p1.HueOf(""), academic.FallbackCourseHue)
	}
	if p1.HueOf("高等数学") == p1.HueOf("数据结构") {
		t.Fatalf("expected distinct hues for different courses")
	}

	mutedLight := p1.CardColors("高等数学", false, true)
	if mutedLight.Container != CourseMutedBgLight || mutedLight.Content != CourseMutedTextLight {
		t.Fatalf("unexpected muted light colors: %+v", mutedLight)
	}
	mutedDark := p1.CardColors("高等数学", true, true)
	if mutedDark.Container != CourseMutedBgDark || mutedDark.Content != CourseMutedTextDark {
		t.Fatalf("unexpected muted dark colors: %+v", mutedDark)
	}

	examLight := ProcessStageColors("exam", "exam", false)
	neutralLight := ProcessStageColors("class", "class", false)
	if examLight.Container == neutralLight.Container {
		t.Fatalf("expected process stage hue colors to differ from neutral class colors")
	}
	if ClassroomOccupancyColors("course", false).Accent == ClassroomOccupancyColors("", false).Accent {
		t.Fatalf("expected occupied course color to differ from free classroom color")
	}
}
