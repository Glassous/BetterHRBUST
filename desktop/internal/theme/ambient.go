package theme

import (
	"github.com/egoist/mygo/ui"
	"github.com/imicola/mygo-md3e/tokens"
)

// AmbientThemeOptions 描述叠加在全局主题色板上的哈尔滨昼夜与节日氛围参数。
type AmbientThemeOptions struct {
	Night      float32  // 0=完全白昼，1=深夜（来自 CelestialState.Darkness()）
	Tint       ui.Color // 季节或节日氛围色（来自 SceneAccent）
	IsFestival bool     // 是否命中节日彩蛋
}

func readableOn(fg, bg ui.Color, minRatio float64) ui.Color {
	if minRatio <= 0 {
		minRatio = 4.5
	}
	// 根据背景相对亮度选择向纯黑或纯白逼近，确保满足目标对比度。
	target := ui.Hex("#FFFFFF")
	if tokens.ContrastRatio(ui.Hex("#000000"), bg) > tokens.ContrastRatio(ui.Hex("#FFFFFF"), bg) {
		target = ui.Hex("#000000")
	}
	for i := 0; i <= 20; i++ {
		candidate := LerpColor(fg, target, float32(i)/20.0)
		if tokens.ContrastRatio(candidate, bg) >= minRatio {
			return candidate
		}
	}
	return target
}

// ApplyAmbientColorScheme 复刻 Android AppAmbientColors.kt：
// 在保留原色板核心语义与可读性的前提下，按哈尔滨昼夜暗度与季节/节日氛围色进行克制着色。
func ApplyAmbientColorScheme(original tokens.ColorScheme, dark bool, ambient AmbientThemeOptions) tokens.ColorScheme {
	night := clamp32(ambient.Night, 0, 1)
	if !dark && night <= 0.001 {
		return original
	}

	tint := ambient.Tint
	if tint.A == 0 {
		tint = BrandSeedColor
	}

	strength := float32(0.045)
	if ambient.IsFestival {
		strength = 0.075
	}
	if !dark {
		strength *= night
	}

	surface := func(initial, lightNight, darkDay, darkNight ui.Color) ui.Color {
		dayCol := initial
		nightCol := lightNight
		if dark {
			dayCol = darkDay
			nightCol = darkNight
		}
		return LerpColor(LerpColor(dayCol, nightCol, night), tint, strength)
	}

	background := surface(original.Background, ui.Hex("#C5CCDD"), ui.Hex("#111722"), ui.Hex("#090F19"))
	card := surface(original.SurfaceContainerLowest, ui.Hex("#D7DDEB"), ui.Hex("#1C2432"), ui.Hex("#131C2B"))
	tile := surface(original.SurfaceContainerLow, ui.Hex("#CBD2E2"), ui.Hex("#222C3D"), ui.Hex("#192334"))
	primary := surface(original.PrimaryContainer, ui.Hex("#BDBDDE"), ui.Hex("#383655"), ui.Hex("#292A46"))
	secondary := surface(original.SecondaryContainer, ui.Hex("#C6C6DA"), ui.Hex("#323749"), ui.Hex("#242B3D"))
	tertiary := surface(original.TertiaryContainer, ui.Hex("#D3C6DD"), ui.Hex("#40334B"), ui.Hex("#302638"))

	textTarget := ui.Hex("#182337")
	mutedTarget := ui.Hex("#46516A")
	if dark {
		textTarget = ui.Hex("#DCE3F1")
		mutedTarget = ui.Hex("#A5B0C5")
	}
	text := LerpColor(original.OnSurface, textTarget, night)
	muted := LerpColor(original.OnSurfaceVariant, mutedTarget, night)
	raised := LerpColor(tile, text, 0.12)
	dim := surface(original.SurfaceDim, ui.Hex("#BFC7DA"), ui.Hex("#0D131E"), ui.Hex("#080D16"))
	bright := surface(original.SurfaceBright, ui.Hex("#DFE4F0"), ui.Hex("#263142"), ui.Hex("#1D283B"))

	primaryAccent := readableOn(readableOn(original.Primary, primary, 3.3), raised, 4.5)
	secondaryAccent := readableOn(readableOn(original.Secondary, secondary, 3.3), raised, 4.5)
	tertiaryAccent := readableOn(readableOn(original.Tertiary, tertiary, 3.3), raised, 4.5)
	errorAccent := readableOn(original.Error, raised, 4.5)

	out := original
	out.Background = background
	out.OnBackground = readableOn(text, background, 4.5)
	// 桌面端侧边栏与主窗口页面底色使用 Surface，保持与 Background 同色阶以便卡片层次清晰。
	out.Surface = background
	out.OnSurface = readableOn(text, raised, 4.5)
	out.SurfaceVariant = raised
	out.OnSurfaceVariant = readableOn(muted, raised, 4.5)
	out.SurfaceDim = dim
	out.SurfaceBright = bright
	out.SurfaceTint = primaryAccent
	out.Outline = readableOn(original.Outline, tile, 3.0)
	out.OutlineVariant = LerpColor(raised, muted, 0.22)
	out.SurfaceContainer = card
	out.SurfaceContainerLowest = card
	out.SurfaceContainerLow = tile
	out.SurfaceContainerHigh = tile
	out.SurfaceContainerHighest = raised
	out.PrimaryContainer = primary
	out.OnPrimaryContainer = readableOn(original.OnPrimaryContainer, primary, 6.0)
	out.SecondaryContainer = secondary
	out.OnSecondaryContainer = readableOn(original.OnSecondaryContainer, secondary, 6.0)
	out.TertiaryContainer = tertiary
	out.OnTertiaryContainer = readableOn(original.OnTertiaryContainer, tertiary, 6.0)
	out.Primary = primaryAccent
	out.OnPrimary = readableOn(original.OnPrimary, primaryAccent, 4.5)
	out.Secondary = secondaryAccent
	out.OnSecondary = readableOn(original.OnSecondary, secondaryAccent, 4.5)
	out.Tertiary = tertiaryAccent
	out.OnTertiary = readableOn(original.OnTertiary, tertiaryAccent, 4.5)
	out.Error = errorAccent
	out.OnError = readableOn(original.OnError, errorAccent, 4.5)
	return out
}
