package theme

import (
	"image"
	"image/color"
	"image/png"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"
)

func TestBuildThemeExactAndroidColorsAndShapes(t *testing.T) {
	if BrandSeedColor != ui.Hex("#6366F1") {
		t.Fatalf("BrandSeedColor = %v, want #6366F1", BrandSeedColor)
	}
	if len(MonetPresets) == 0 || MonetPresets[0].Color != ui.Hex("#6366F1") {
		t.Fatalf("MonetPresets[0].Color = %v, want #6366F1", MonetPresets[0].Color)
	}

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
	if light.Colors.PrimaryContainer != ui.Hex("#E0E4FF") {
		t.Fatalf("light primaryContainer = %v, want #E0E4FF", light.Colors.PrimaryContainer)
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
	if dark.Colors.SurfaceContainer != ui.Hex("#1A1F29") {
		t.Fatalf("dark surfaceContainer = %v, want #1A1F29", dark.Colors.SurfaceContainer)
	}
	if dark.Colors.Primary != ui.Hex("#B8C4FF") {
		t.Fatalf("dark primary = %v, want #B8C4FF", dark.Colors.Primary)
	}
	if dark.Colors.PrimaryContainer != ui.Hex("#2B397A") {
		t.Fatalf("dark primaryContainer = %v, want #2B397A", dark.Colors.PrimaryContainer)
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

func TestHarmonizedSuccessColorsContrastAndMonetAdaptation(t *testing.T) {
	lightBrand := BuildTheme(false, true)
	okLight := SuccessColorsFor(lightBrand)
	if okLight.Accent != ui.Hex("#0D9668") {
		t.Fatalf("light brand success accent = %s, want #0D9668", FormatHexColor(okLight.Accent))
	}
	if okLight.Container != ui.Hex("#E2F7F0") {
		t.Fatalf("light brand success container = %s, want #E2F7F0", FormatHexColor(okLight.Container))
	}
	if ratio := tokens.ContrastRatio(okLight.Accent, lightBrand.Colors.SurfaceContainerLow); ratio < 3.0 {
		t.Fatalf("light brand success accent contrast on SurfaceContainerLow = %.2f, want >= 3.0 (accent=%s)", ratio, FormatHexColor(okLight.Accent))
	}
	if ratio := tokens.ContrastRatio(okLight.Content, okLight.Container); ratio < 4.5 {
		t.Fatalf("light brand success content/container contrast = %.2f, want >= 4.5", ratio)
	}

	darkBrand := BuildTheme(true, true)
	okDark := SuccessColorsFor(darkBrand)
	if okDark.Accent != ui.Hex("#34D399") {
		t.Fatalf("dark brand success accent = %s, want #34D399", FormatHexColor(okDark.Accent))
	}
	if okDark.Container != ui.Hex("#183837") {
		t.Fatalf("dark brand success container = %s, want #183837", FormatHexColor(okDark.Container))
	}
	if ratio := tokens.ContrastRatio(okDark.Accent, darkBrand.Colors.SurfaceContainerLow); ratio < 4.5 {
		t.Fatalf("dark brand success accent contrast = %.2f, want >= 4.5", ratio)
	}
	if ratio := tokens.ContrastRatio(okDark.Content, okDark.Container); ratio < 4.5 {
		t.Fatalf("dark brand success content/container contrast = %.2f, want >= 4.5", ratio)
	}

	// 不同种子色在莫奈模式下将成功绿轻度向各自色相协调（暖橘偏向苔绿，冷蓝偏向青翠），并满足 WCAG AA 对比度
	warmTheme := BuildThemeWithConfig(ThemeConfig{
		Source:  ColorSourceMonet,
		Seed:    ui.Hex("#B85D3B"),
		Variant: tokens.TonalSpot,
	})
	coolTheme := BuildThemeWithConfig(ThemeConfig{
		Source:  ColorSourceMonet,
		Seed:    ui.Hex("#2B6CB0"),
		Variant: tokens.TonalSpot,
	})
	if warmTheme.Colors.Primary == coolTheme.Colors.Primary {
		t.Fatalf("expected distinct Monet primary colors for distinct seeds")
	}
	okWarm := SuccessColorsFor(warmTheme)
	if ratio := tokens.ContrastRatio(okWarm.Accent, warmTheme.Colors.SurfaceContainerLow); ratio < 4.5 {
		t.Fatalf("monet success accent contrast = %.2f, want >= 4.5 (accent=%s)", ratio, FormatHexColor(okWarm.Accent))
	}
	if ratio := tokens.ContrastRatio(okWarm.Content, okWarm.Container); ratio < 4.5 {
		t.Fatalf("monet success content/container contrast = %.2f, want >= 4.5", ratio)
	}
	warmGreen := tokens.HCTFromColor(okWarm.Accent)
	if warmGreen.Chroma > 44 {
		t.Fatalf("monet success accent chroma = %.1f, expected restrained chroma <= 44", warmGreen.Chroma)
	}
	coolGreen := tokens.HCTFromColor(SuccessColorsFor(coolTheme).Accent)
	if warmGreen.Hue == coolGreen.Hue {
		t.Fatalf("expected harmonized green hue to shift subtly between warm and cool seeds")
	}
	if warmGreen.Hue < 120 || warmGreen.Hue > 180 || coolGreen.Hue < 120 || coolGreen.Hue > 180 {
		t.Fatalf("harmonized green hues escaped green range: warm=%.1f cool=%.1f", warmGreen.Hue, coolGreen.Hue)
	}

	// 莫奈风格切换（Neutral vs Vibrant）应产生明显不同的主色色度
	neutralTh := BuildThemeWithConfig(ThemeConfig{Source: ColorSourceMonet, Seed: ui.Hex("#3B7A57"), Variant: tokens.Neutral})
	vibrantTh := BuildThemeWithConfig(ThemeConfig{Source: ColorSourceMonet, Seed: ui.Hex("#3B7A57"), Variant: tokens.Vibrant})
	if tokens.HCTFromColor(neutralTh.Colors.Primary).Chroma >= tokens.HCTFromColor(vibrantTh.Colors.Primary).Chroma {
		t.Fatalf("expected Neutral variant primary chroma < Vibrant variant primary chroma")
	}
}

func TestExtractMonetPaletteFromFile(t *testing.T) {
	img := image.NewRGBA(image.Rect(0, 0, 32, 32))
	for y := range 32 {
		for x := range 32 {
			if x < 16 {
				img.Set(x, y, color.RGBA{R: 0x3B, G: 0x7A, B: 0x57, A: 0xFF})
			} else {
				img.Set(x, y, color.RGBA{R: 0xB8, G: 0x5D, B: 0x3B, A: 0xFF})
			}
		}
	}
	path := filepath.Join(t.TempDir(), "wallpaper.png")
	f, err := os.Create(path)
	if err != nil {
		t.Fatal(err)
	}
	if err := png.Encode(f, img); err != nil {
		_ = f.Close()
		t.Fatal(err)
	}
	if err := f.Close(); err != nil {
		t.Fatal(err)
	}

	pal, err := ExtractMonetPaletteFromFile(path)
	if err != nil {
		t.Fatalf("ExtractMonetPaletteFromFile failed: %v", err)
	}
	if len(pal) == 0 || pal[0].A == 0 {
		t.Fatalf("expected non-empty extracted palette, got %+v", pal)
	}
}

func TestAlertDialogGlassMaterialAndFallback(t *testing.T) {
	light := BuildTheme(false, true)
	dark := BuildTheme(true, true)
	appliedScrim := ui.RGB(0, 0, 0).Alpha(dialogScrimAlpha)

	lightMat := dialogGlassMaterial(light, 28, appliedScrim)
	if lightMat.Effects.Blur != 26 || lightMat.Effects.Lens.Height != 16 || lightMat.Effects.Lens.Amount != 22 || !lightMat.Effects.Lens.Depth {
		t.Fatalf("unexpected light glass effects: %+v", lightMat.Effects)
	}
	if lightMat.Surface != md3e.SurfaceColorForElevation(light, tokens.Level3).Alpha(0.76) {
		t.Fatalf("unexpected light surface tint: %+v", lightMat.Surface)
	}

	darkMat := dialogGlassMaterial(dark, 28, appliedScrim)
	if darkMat.Surface != md3e.SurfaceColorForElevation(dark, tokens.Level3).Alpha(0.72) {
		t.Fatalf("unexpected dark surface tint: %+v", darkMat.Surface)
	}

	// 验证在明暗主题与 ReduceTransparency 降级下均可正常渲染并响应按钮点击
	for _, tc := range []struct {
		name               string
		dark               bool
		reduceTransparency bool
	}{
		{name: "light-glass", dark: false, reduceTransparency: false},
		{name: "dark-glass", dark: true, reduceTransparency: false},
		{name: "light-opaque-fallback", dark: false, reduceTransparency: true},
	} {
		t.Run(tc.name, func(t *testing.T) {
			th := BuildTheme(tc.dark, true)
			open := true
			confirmed := false
			tt := ui.NewTester(func(c *ui.Context) {
				md3e.ThemeScope(c, th, func() {
					ui.Box(c).Fill().Background(ui.RGB(48, 92, 210)).Children(func() {
						AlertDialog(c.Key("test-dialog"), &open, md3e.AlertDialogOptions{
							Headline:       "液态玻璃弹窗测试",
							SupportingText: "验证模糊、折射与降级渲染。",
							DismissOnScrim: true,
							Confirm: &md3e.DialogAction{
								Label: "确定",
								OnClick: func() {
									confirmed = true
								},
							},
						})
					})
				}).Fill()
			}, 560, 360)
			tt.SetDark(tc.dark)
			tt.SetPreferences(ui.Preferences{ReduceMotion: true, ReduceTransparency: tc.reduceTransparency})
			tt.Frame()
			if !tt.HasText("液态玻璃弹窗测试") {
				t.Fatalf("expected dialog headline to render")
			}
			// 玻璃模式下，弹窗中心像素不应被压暗（应由 SurfaceContainerHigh + scrimLift 还原后的蓝色背板混色）
			if !tc.reduceTransparency && !tc.dark {
				r, g, b, _ := tt.Image().At(280, 180).RGBA()
				if b>>8 <= r>>8 || g>>8 < 200 {
					t.Fatalf("expected light glass dialog center to preserve bright blue-tinted backdrop, got rgb=(%d,%d,%d)", r>>8, g>>8, b>>8)
				}
			}
			if err := tt.Click("确定"); err != nil {
				t.Fatalf("click confirm: %v", err)
			}
			tt.Frame()
			if !confirmed || open {
				t.Fatalf("expected dialog to confirm and close: confirmed=%v open=%v", confirmed, open)
			}
		})
	}
}

func TestAlertDialogExpandAndCollapseAnimation(t *testing.T) {
	th := BuildTheme(false, false)
	open := false
	underClicks := 0

	tt := ui.NewTester(func(c *ui.Context) {
		md3e.ThemeScope(c, th, func() {
			ui.Box(c).Fill().Background(ui.RGB(40, 80, 180)).Children(func() {
				if md3e.Button(c.Key("open-dlg-btn"), "打开弹窗").Clicked() {
					open = true
				}
				if md3e.Button(c.Key("under-btn"), "底层按钮").Clicked() {
					underClicks++
				}
				AlertDialog(c.Key("anim-dialog"), &open, md3e.AlertDialogOptions{
					Headline:       "展开动画测试",
					SupportingText: "验证 DefaultSpatial 展开与 160ms 折叠。",
					DismissOnScrim: true,
					Dismiss:        &md3e.DialogAction{Label: "关闭"},
				})
			})
		}).Fill()
	}, 640, 420)
	tt.SetPreferences(ui.Preferences{ReduceMotion: false})
	tt.Frame()

	if tt.HasText("展开动画测试") {
		t.Fatalf("closed dialog should not be visible initially")
	}

	open = true
	tt.Frame()
	if !tt.HasText("展开动画测试") || !tt.FramePending() {
		t.Fatalf("expected entering dialog to be visible and animating")
	}

	tt.Advance(500 * time.Millisecond)
	if !tt.HasText("展开动画测试") || tt.FramePending() {
		t.Fatalf("expected dialog enter animation to settle within 500ms")
	}

	// 关闭后进入 160ms 折叠动画：80ms 时仍应可见且不再阻塞底层卸载判断，200ms 后彻底退场
	if err := tt.Click("关闭"); err != nil {
		t.Fatalf("click close: %v", err)
	}
	tt.Frame()
	if open {
		t.Fatalf("expected *open to become false immediately on dismiss")
	}
	tt.Advance(80 * time.Millisecond)
	if !tt.HasText("展开动画测试") {
		t.Fatalf("expected dialog to remain visible mid-exit at 80ms")
	}

	// 半途重新打开应直接从当前进度折返展开
	open = true
	tt.Frame()
	if !tt.HasText("展开动画测试") || !tt.FramePending() {
		t.Fatalf("expected mid-exit reopen to stay visible and animate")
	}
	tt.Advance(500 * time.Millisecond)

	// 再次关闭并等待 160ms 折叠结束
	open = false
	tt.Frame()
	tt.Advance(220 * time.Millisecond)
	if tt.HasText("展开动画测试") {
		t.Fatalf("expected dialog to finish collapsing after 220ms")
	}
	if err := tt.Click("底层按钮"); err != nil {
		t.Fatalf("click underlying button after collapse: %v", err)
	}
	if underClicks != 1 {
		t.Fatalf("underClicks = %d, want 1", underClicks)
	}
}

func dragMouse(tt *ui.Tester, x0, y0, x1, y1 float32) {
	tt.Move(x0, y0)
	tt.Press(x0, y0)
	steps := 5
	for i := 1; i <= steps; i++ {
		f := float32(i) / float32(steps)
		tt.Move(x0+(x1-x0)*f, y0+(y1-y0)*f)
	}
	tt.Release(x1, y1)
}

func TestLiquidGlassSwitchClickDragKeyboardAndFallback(t *testing.T) {
	th := BuildTheme(true, false)
	persistentConsent := false
	changedSeen := 0

	tt := ui.NewTester(func(c *ui.Context) {
		md3e.ThemeScope(c, th, func() {
			ui.Column(c).Fill().Padding(24).Background(csSurfaceOrDark(th)).Children(func() {
				consent := persistentConsent
				sw := LiquidGlassSwitch(c.Key("test-sw"), &consent, md3e.SwitchOptions{
					Label: "同意数据出网",
				})
				if sw.Changed() {
					persistentConsent = consent
					changedSeen++
				}
			})
		}).Fill()
	}, 420, 160)
	tt.SetDark(true)
	tt.SetPreferences(ui.Preferences{ReduceMotion: false})
	tt.Frame()

	// 1. 点击文字标签应触发切换并更新局部值 + Changed()
	if err := tt.Click("同意数据出网"); err != nil {
		t.Fatalf("click switch: %v", err)
	}
	tt.Frame()
	if !persistentConsent || changedSeen != 1 {
		t.Fatalf("after click: persistentConsent=%v changedSeen=%d, want true / 1", persistentConsent, changedSeen)
	}
	tt.Advance(500 * time.Millisecond)

	// 2. 向左拖动拨动滑块应关闭
	dragMouse(tt, 64, 48, 28, 48)
	tt.Frame()
	if persistentConsent || changedSeen != 2 {
		t.Fatalf("after drag left: persistentConsent=%v changedSeen=%d, want false / 2", persistentConsent, changedSeen)
	}
	tt.Advance(500 * time.Millisecond)

	// 3. 向右拖动拨动滑块应开启
	dragMouse(tt, 32, 48, 74, 48)
	tt.Frame()
	if !persistentConsent || changedSeen != 3 {
		t.Fatalf("after drag right: persistentConsent=%v changedSeen=%d, want true / 3", persistentConsent, changedSeen)
	}

	// 4. 键盘 Tab + Space 切换与 ReduceTransparency 降级
	tt.SetPreferences(ui.Preferences{ReduceMotion: true, ReduceTransparency: true})
	tt.Frame()
	tt.TypeKey(0, ui.KeyTab, "")
	tt.Frame()
	tt.TypeKey(0, ui.KeySpace, " ")
	tt.Frame()
	if persistentConsent || changedSeen != 4 {
		t.Fatalf("after Space key: persistentConsent=%v changedSeen=%d, want false / 4", persistentConsent, changedSeen)
	}
}

func TestGlassSegmentedTabsClickDragKeyboardAndFallback(t *testing.T) {
	th := BuildTheme(false, false)
	selected := 0
	var lastChanged []int

	tt := ui.NewTester(func(c *ui.Context) {
		md3e.ThemeScope(c, th, func() {
			ui.Column(c).Fill().Padding(24, 24, 24, 220).Background(csSurfaceOrDark(th)).Children(func() {
				GlassSegmentedTabs(c.Key("test-seg"), []md3e.TabItem{
					{Key: "auto", Label: "跟随系统", Icon: symbols.Contrast.Draw},
					{Key: "light", Label: "浅色", Icon: symbols.LightMode.Draw},
					{Key: "dark", Label: "深色", Icon: symbols.DarkMode.Draw},
				}, md3e.PillTabsOptions{
					Selected: &selected,
					Label:    "主题切换",
					Changed: func(i int) {
						lastChanged = append(lastChanged, i)
					},
				})
			})
		}).Fill()
	}, 640, 160)
	tt.SetPreferences(ui.Preferences{ReduceMotion: false})
	tt.Frame()

	// 1. 右侧偏移容器内点击“深色”选中第 3 项，验证 HandleInput 局部坐标与全局偏移无关
	if err := tt.Click("深色"); err != nil {
		t.Fatalf("click seg tab: %v", err)
	}
	tt.Frame()
	if selected != 2 || len(lastChanged) == 0 || lastChanged[len(lastChanged)-1] != 2 {
		t.Fatalf("after click dark: selected=%d changed=%v", selected, lastChanged)
	}
	if err := tt.Click("浅色"); err != nil {
		t.Fatalf("click seg tab light: %v", err)
	}
	tt.Frame()
	if selected != 1 {
		t.Fatalf("after click light: selected=%d, want 1", selected)
	}
	tt.Advance(250 * time.Millisecond)

	// 2. 从“浅色”向左侧拖动应滑到第 1 项
	dragMouse(tt, 380, 45, 250, 45)
	tt.Frame()
	if selected != 0 {
		t.Fatalf("expected horizontal drag left to move selection to 0, got %d", selected)
	}
	tt.Advance(250 * time.Millisecond)

	// 3. 聚焦并键盘左右切换 + ReduceTransparency 降级
	tt.SetPreferences(ui.Preferences{ReduceMotion: true, ReduceTransparency: true})
	tt.Frame()
	beforeKey := selected
	tt.TypeKey(0, ui.KeyTab, "")
	tt.Frame()
	if beforeKey > 0 {
		tt.TypeKey(0, ui.KeyLeft, "")
		tt.Frame()
		if selected != beforeKey-1 {
			t.Fatalf("after KeyLeft: selected=%d, want %d", selected, beforeKey-1)
		}
	} else {
		tt.TypeKey(0, ui.KeyRight, "")
		tt.Frame()
		if selected != beforeKey+1 {
			t.Fatalf("after KeyRight: selected=%d, want %d", selected, beforeKey+1)
		}
	}
}

func csSurfaceOrDark(th *md3e.Theme) ui.Color {
	return th.Colors.Surface
}

func TestThemePopoverGlassAndFallback(t *testing.T) {
	for _, reduceTrans := range []bool{false, true} {
		th := BuildTheme(false, false)
		open := false
		picked := ""

		tt := ui.NewTester(func(c *ui.Context) {
			md3e.ThemeScope(c, th, func() {
				ui.Box(c).Fill().Padding(20).Background(csSurfaceOrDark(th)).Children(func() {
					trig := md3e.Button(c.Key("pop-trig"), "打开浮层")
					if trig.Clicked() {
						open = !open
					}
					Popover(c.Key("test-pop"), trig, &open, func() {
						if md3e.Button(c.Key("pop-opt"), "选项A").Clicked() {
							picked = "选项A"
							open = false
						}
					}, md3e.PopoverOptions{
						Label:    "测试浮层",
						MinWidth: 200,
					})
				})
			}).Fill()
		}, 480, 320)
		tt.SetPreferences(ui.Preferences{ReduceMotion: true, ReduceTransparency: reduceTrans})
		tt.Frame()

		if err := tt.Click("打开浮层"); err != nil {
			t.Fatalf("open popover (reduceTrans=%v): %v", reduceTrans, err)
		}
		tt.Frame()
		if !open || !tt.HasText("选项A") {
			t.Fatalf("expected popover open with option text (reduceTrans=%v), open=%v", reduceTrans, open)
		}
		if err := tt.Click("选项A"); err != nil {
			t.Fatalf("click option (reduceTrans=%v): %v", reduceTrans, err)
		}
		tt.Frame()
		if open || picked != "选项A" {
			t.Fatalf("expected option clicked and closed (reduceTrans=%v), open=%v picked=%q", reduceTrans, open, picked)
		}
	}
}
