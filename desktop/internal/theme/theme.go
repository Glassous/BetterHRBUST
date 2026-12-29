package theme

import (
	"fmt"
	"image"
	_ "image/gif"
	_ "image/jpeg"
	_ "image/png"
	"math"
	"os"
	"strconv"
	"strings"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/motion"
	"github.com/imicola/mygo-md3e/tokens"
	_ "golang.org/x/image/webp"
)

// Android Color.kt 中性色阶与语义色（其中绿色语义经 HCT 克制调色并支持莫奈协调）。
var (
	Zinc50  = ui.Hex("#FAFAFA")
	Zinc100 = ui.Hex("#F4F4F5")
	Zinc200 = ui.Hex("#E4E4E7")
	Zinc300 = ui.Hex("#D4D4D8")
	Zinc400 = ui.Hex("#A1A1AA")
	Zinc500 = ui.Hex("#71717A")
	Zinc600 = ui.Hex("#52525B")
	Zinc700 = ui.Hex("#3F3F46")
	Zinc800 = ui.Hex("#27272A")
	Zinc900 = ui.Hex("#18181B")
	Zinc950 = ui.Hex("#09090B")

	// BrandSeedColor 是 BetterHRBUST 品牌靛蓝种子色（与 Web / Android / 官网 #6366F1 一致）。
	BrandSeedColor = ui.Hex("#6366F1")

	AppBackgroundLight = ui.Hex("#F5F6FA")
	AppBackgroundDark  = ui.Hex("#0E1117")
	AppSurfaceLight    = ui.Hex("#FFFFFF")
	AppSurfaceDark     = ui.Hex("#161A23")

	Rose100 = ui.Hex("#FFDAD6")
	Rose200 = ui.Hex("#FECDD3")
	Rose400 = ui.Hex("#FB7185")
	Rose500 = ui.Hex("#F43F5E")
	Rose600 = ui.Hex("#BA1A1A")
	Rose800 = ui.Hex("#93000A")
	Rose950 = ui.Hex("#4C0519")

	Amber400 = ui.Hex("#FFB95E")
	Amber500 = ui.Hex("#F0A03C")
	Amber600 = ui.Hex("#D97706")
	Amber700 = ui.Hex("#8A5100")
	Amber950 = ui.Hex("#2E2115")

	// 对齐 Web app-tokens.css 的翡翠绿语义色阶。
	Emerald400 = ui.Hex("#34D399")
	Emerald500 = ui.Hex("#10B981")
	Emerald700 = ui.Hex("#0D9668")
	Emerald950 = ui.Hex("#052E22")

	CourseMutedBgLight   = ui.Hex("#E9ECF4")
	CourseMutedTextLight = ui.Hex("#6E7382")
	CourseMutedBgDark    = ui.Hex("#212734")
	CourseMutedTextDark  = ui.Hex("#B3B8C7")
)

// ColorSource 描述桌面端配色来源。
type ColorSource string

const (
	// ColorSourceBrand 保持 BetterHRBUST 精确品牌靛蓝 MD3E 配色。
	ColorSourceBrand ColorSource = "brand"
	// ColorSourceMonet 基于用户选定或从图片提取的种子色生成莫奈（Material You HCT）动态配色。
	ColorSourceMonet ColorSource = "monet"
	// ColorSourceSystem 跟随操作系统强调色进行莫奈动态派生（无系统强调色时优雅回退至当前种子色）。
	ColorSourceSystem ColorSource = "system"
)

// NormalizeColorSource 将任意字符串归一化为合法的 ColorSource。
func NormalizeColorSource(raw string) ColorSource {
	switch strings.ToLower(strings.TrimSpace(raw)) {
	case string(ColorSourceMonet):
		return ColorSourceMonet
	case string(ColorSourceSystem):
		return ColorSourceSystem
	default:
		return ColorSourceBrand
	}
}

// MonetPreset 描述内置精选莫奈色系预设。
type MonetPreset struct {
	ID    string
	Name  string
	Hex   string
	Color ui.Color
	Brand bool // true 表示使用精确品牌色表，而非动态派生
}

// MonetPresets 提供 8 组耐看、低视觉疲劳的桌面端精选色系（含经典品牌靛蓝）。
var MonetPresets = []MonetPreset{
	{ID: "brand", Name: "品牌靛蓝", Hex: "#6366F1", Color: BrandSeedColor, Brand: true},
	{ID: "lake", Name: "青黛湖蓝", Hex: "#3B6C9E", Color: ui.Hex("#3B6C9E")},
	{ID: "pine", Name: "松烟苔绿", Hex: "#456E5B", Color: ui.Hex("#456E5B")},
	{ID: "wisteria", Name: "暮山紫韵", Hex: "#6E56A6", Color: ui.Hex("#6E56A6")},
	{ID: "terracotta", Name: "陶土暖橘", Hex: "#B06043", Color: ui.Hex("#B06043")},
	{ID: "camellia", Name: "山茶绯红", Hex: "#A64D68", Color: ui.Hex("#A64D68")},
	{ID: "celadon", Name: "海盐青碧", Hex: "#2D7073", Color: ui.Hex("#2D7073")},
	{ID: "amber", Name: "琥珀麦金", Hex: "#966B2F", Color: ui.Hex("#966B2F")},
}

// MonetVariantOption 描述可选的莫奈色彩风格（tokens.Variant）。
type MonetVariantOption struct {
	Key     string
	Label   string
	Variant tokens.Variant
}

// MonetVariants 列出桌面端支持的 5 档 Material You 莫奈色彩风格。
var MonetVariants = []MonetVariantOption{
	{Key: "tonal_spot", Label: "标准", Variant: tokens.TonalSpot},
	{Key: "expressive", Label: "表现力", Variant: tokens.Expressive},
	{Key: "vibrant", Label: "鲜活", Variant: tokens.Vibrant},
	{Key: "fidelity", Label: "还原", Variant: tokens.Fidelity},
	{Key: "neutral", Label: "克制", Variant: tokens.Neutral},
}

// VariantFromKey 将配置键映射到 tokens.Variant。
func VariantFromKey(key string) tokens.Variant {
	switch strings.ToLower(strings.TrimSpace(key)) {
	case "expressive":
		return tokens.Expressive
	case "vibrant":
		return tokens.Vibrant
	case "fidelity":
		return tokens.Fidelity
	case "neutral":
		return tokens.Neutral
	default:
		return tokens.TonalSpot
	}
}

// KeyForVariant 返回 tokens.Variant 对应的稳定配置键。
func KeyForVariant(v tokens.Variant) string {
	switch v {
	case tokens.Expressive:
		return "expressive"
	case tokens.Vibrant:
		return "vibrant"
	case tokens.Fidelity:
		return "fidelity"
	case tokens.Neutral:
		return "neutral"
	default:
		return "tonal_spot"
	}
}

// VariantIndex 返回 variant 在 MonetVariants 中的下标。
func VariantIndex(v tokens.Variant) int {
	for i, opt := range MonetVariants {
		if opt.Variant == v {
			return i
		}
	}
	return 0
}

// ParseHexColor 解析 #RRGGBB 或 RRGGBB 十六进制颜色字符串。
func ParseHexColor(raw string) (ui.Color, bool) {
	s := strings.TrimPrefix(strings.TrimSpace(raw), "#")
	if len(s) != 6 {
		return ui.Color{}, false
	}
	v, err := strconv.ParseUint(s, 16, 32)
	if err != nil {
		return ui.Color{}, false
	}
	return ui.RGBA(uint8(v>>16), uint8((v>>8)&0xFF), uint8(v&0xFF), 1), true
}

// FormatHexColor 将 ui.Color 格式化为大写 #RRGGBB。
func FormatHexColor(c ui.Color) string {
	return fmt.Sprintf("#%02X%02X%02X", c.R, c.G, c.B)
}

// ExtractMonetPaletteFromImage 从已解码图像中提取最多 5 个莫奈种子候选色。
func ExtractMonetPaletteFromImage(img image.Image) []ui.Color {
	if img == nil {
		return []ui.Color{BrandSeedColor}
	}
	pal := tokens.PaletteFromImage(img, tokens.ExtractOptions{
		Desired:  5,
		Fallback: BrandSeedColor,
	})
	if len(pal) == 0 {
		return []ui.Color{BrandSeedColor}
	}
	return pal
}

// ExtractMonetPaletteFromFile 从本地图片（PNG/JPEG/GIF/WebP）中提取最多 5 个莫奈种子候选色。
func ExtractMonetPaletteFromFile(path string) ([]ui.Color, error) {
	f, err := os.Open(path)
	if err != nil {
		return nil, err
	}
	defer f.Close()

	img, _, err := image.Decode(f)
	if err != nil {
		return nil, fmt.Errorf("不支持的图片格式或文件已损坏：%w", err)
	}
	return ExtractMonetPaletteFromImage(img), nil
}

// Android Shapes.kt 对齐的桌面圆角常量（DIP）。
const (
	RadiusExtraSmall          float32 = 4
	RadiusSmall               float32 = 8
	RadiusBentoTag            float32 = 10
	RadiusMedium              float32 = 12
	RadiusLarge               float32 = 16
	RadiusLargeIncreased      float32 = 20
	RadiusBentoCard           float32 = 24
	RadiusCard                float32 = 28
	RadiusExtraLarge          float32 = 28
	RadiusHero                float32 = 32
	RadiusExtraLargeIncreased float32 = 32
	RadiusExtraExtraLarge     float32 = 48
	RadiusPill                float32 = 9999
)

// WarningBannerPalette 对应 Android Color.kt 的 WarningBannerColors。
type WarningBannerPalette struct {
	Container ui.Color
	Border    ui.Color
	Content   ui.Color
	Accent    ui.Color
}

// WarningBannerColors 返回明暗两套警告提示横幅配色。
func WarningBannerColors(dark bool) WarningBannerPalette {
	if dark {
		return WarningBannerPalette{
			Container: ui.Hex("#2E2115"),
			Border:    ui.Hex("#6B4A1C"),
			Content:   Amber400,
			Accent:    Amber500,
		}
	}
	return WarningBannerPalette{
		Container: ui.Hex("#FFF4E5"),
		Border:    ui.Hex("#F0C48A"),
		Content:   Amber700,
		Accent:    Amber600,
	}
}

// SemanticPalette 为成绩/资格/风险卡片提供经 HCT 调色与莫奈协调的语义色对。
type SemanticPalette struct {
	Container ui.Color
	Content   ui.Color
	Accent    ui.Color
}

// harmonizeHue 复刻 Material Color Utilities Blend.harmonize 的色相协调算法：
// 将语义设计色相向当前主题种子色相轻度旋转（最大 ±14°），在保持绿/琥珀/红语义辨识度的同时
// 消除与主色系割裂的廉价突兀感。
func harmonizeHue(designHue, sourceHue, maxShift float64) float64 {
	diff := math.Mod(sourceHue-designHue+540.0, 360.0) - 180.0
	shift := math.Min(math.Abs(diff)*0.42, maxShift)
	if diff < 0 {
		shift = -shift
	}
	return tokens.SanitizeDegrees(designHue + shift)
}

// harmonizedSemanticPalette 基于 HCT TonalPalette 生成耐看、对比度合规且与主色协调的语义色阶。
func harmonizedSemanticPalette(designHue, accentChroma, containerChroma float64, seed ui.Color, dark bool) (pal SemanticPalette, onAccent ui.Color) {
	if seed.A == 0 {
		seed = BrandSeedColor
	}
	src := tokens.HCTFromColor(seed)
	hue := designHue
	if src.Chroma >= 8 {
		hue = harmonizeHue(designHue, src.Hue, 14.0)
	}
	accentTP := tokens.NewTonalPalette(hue, accentChroma)
	softTP := tokens.NewTonalPalette(hue, containerChroma)

	if dark {
		return SemanticPalette{
			Container: softTP.Tone(21),
			Content:   softTP.Tone(88),
			Accent:    accentTP.Tone(76),
		}, accentTP.Tone(16)
	}
	return SemanticPalette{
		Container: softTP.Tone(94),
		Content:   accentTP.Tone(24),
		Accent:    accentTP.Tone(36),
	}, ui.Hex("#FFFFFF")
}

// HarmonizedSuccessColors 返回经 HCT 调色并与 seed 莫奈协调的克制松烟玉绿语义色对。
func HarmonizedSuccessColors(seed ui.Color, dark bool) (SemanticPalette, ui.Color) {
	// 152° 沉静松烟绿，低-中色度（Accent 28 / Container 14）杜绝荧光薄荷感，浅色 Accent Tone=36 在浅灰底上保持高对比度。
	return harmonizedSemanticPalette(152.0, 28.0, 14.0, seed, dark)
}

// HarmonizedWarningColors 返回经 HCT 调色并与 seed 莫奈协调的暖琥珀语义色对。
func HarmonizedWarningColors(seed ui.Color, dark bool) (SemanticPalette, ui.Color) {
	return harmonizedSemanticPalette(66.0, 44.0, 24.0, seed, dark)
}

// HarmonizedDangerColors 返回经 HCT 调色并与 seed 莫奈协调的绯红语义色对。
func HarmonizedDangerColors(seed ui.Color, dark bool) (SemanticPalette, ui.Color) {
	return harmonizedSemanticPalette(24.0, 48.0, 24.0, seed, dark)
}

// BrandSuccessColors 返回与 Web app-tokens.css 一致的品牌默认成功语义色对。
// 浅色 Container 采用 rgba(16, 185, 129, 0.12) 在 #FFFFFF 上的不透明复合色 #E2F7F0，
// 深色 Container 采用 rgba(16, 185, 129, 0.16) 在 #1A1F29 上的不透明复合色 #183837。
func BrandSuccessColors(dark bool) (SemanticPalette, ui.Color) {
	if dark {
		return SemanticPalette{
			Container: ui.Hex("#183837"),
			Content:   Emerald400,
			Accent:    Emerald400,
		}, Emerald950
	}
	return SemanticPalette{
		Container: ui.Hex("#E2F7F0"),
		Content:   ui.Hex("#096E4B"),
		Accent:    Emerald700,
	}, ui.Hex("#FFFFFF")
}

// SuccessColors 返回与 Web 品牌默认一致的翡翠绿语义容器色对。
func SuccessColors(dark bool) SemanticPalette {
	pal, _ := BrandSuccessColors(dark)
	return pal
}

// WarningColors 返回基于默认品牌色协调的暖琥珀语义容器色对。
func WarningColors(dark bool) SemanticPalette {
	pal, _ := HarmonizedWarningColors(BrandSeedColor, dark)
	return pal
}

// DangerColors 返回基于默认品牌色协调的绯红语义容器色对。
func DangerColors(dark bool) SemanticPalette {
	pal, _ := HarmonizedDangerColors(BrandSeedColor, dark)
	return pal
}

// SuccessColorsFor 从当前运行主题读取已与莫奈色系协调并支持平滑动画插值的成功语义色对。
func SuccessColorsFor(th *md3e.Theme) SemanticPalette {
	if th == nil {
		return SuccessColors(false)
	}
	if th.Success.A > 0 && th.SuccessContainer.A > 0 && th.OnSuccessContainer.A > 0 {
		return SemanticPalette{
			Container: th.SuccessContainer,
			Content:   th.OnSuccessContainer,
			Accent:    th.Success,
		}
	}
	return SuccessColors(th.Dark)
}

// WarningColorsFor 从当前运行主题读取已与莫奈色系协调并支持平滑动画插值的警告语义色对。
func WarningColorsFor(th *md3e.Theme) SemanticPalette {
	if th == nil {
		return WarningColors(false)
	}
	if th.Warning.A > 0 && th.WarningContainer.A > 0 && th.OnWarningContainer.A > 0 {
		return SemanticPalette{
			Container: th.WarningContainer,
			Content:   th.OnWarningContainer,
			Accent:    th.Warning,
		}
	}
	return WarningColors(th.Dark)
}

// DangerColorsFor 从当前运行主题读取错误/风险语义色对。
func DangerColorsFor(th *md3e.Theme) SemanticPalette {
	if th == nil {
		return DangerColors(false)
	}
	cs := th.Colors
	if cs.Error.A > 0 && cs.ErrorContainer.A > 0 && cs.OnErrorContainer.A > 0 {
		return SemanticPalette{
			Container: cs.ErrorContainer,
			Content:   cs.OnErrorContainer,
			Accent:    cs.Error,
		}
	}
	return DangerColors(th.Dark)
}

// ThemeConfig 描述构建 BetterHRBUST MD3E 主题的完整外观参数。
type ThemeConfig struct {
	Dark         bool
	ReduceMotion bool
	Source       ColorSource
	Seed         ui.Color
	Variant      tokens.Variant
	// InterfacePalette opts into softer, neutral-chroma surfaces with matching glass controls.
	InterfacePalette bool
}

// Shapes 返回与 Android Shapes.kt 8 档完全对齐的 MD3E 圆角刻度。
func Shapes() md3e.ShapeScale { return ScaledShapes(1) }

// ScaledRadius leaves circular controls and full pills unchanged.
func ScaledRadius(c *ui.Context, radius float32) float32 {
	if radius >= RadiusPill {
		return radius
	}
	return radius * md3e.CurrentTheme(c).Shapes.Large / RadiusLarge
}

func ScaledShapes(scale float32) md3e.ShapeScale {
	return md3e.ShapeScale{
		None:                0,
		ExtraSmall:          RadiusExtraSmall * scale,
		Small:               RadiusSmall * scale,
		Medium:              RadiusMedium * scale,
		Large:               RadiusLarge * scale,
		LargeIncreased:      RadiusLargeIncreased * scale,
		ExtraLarge:          RadiusExtraLarge * scale,
		ExtraLargeIncreased: RadiusExtraLargeIncreased * scale,
		ExtraExtraLarge:     RadiusExtraExtraLarge * scale,
		Full:                RadiusPill,
	}
}

// LightColorScheme 返回与 Android Color.kt 1:1 对齐的浅色 ColorScheme。
func LightColorScheme() tokens.ColorScheme {
	return tokens.ColorScheme{
		Primary:                 ui.Hex("#4355B9"),
		OnPrimary:               ui.Hex("#FFFFFF"),
		PrimaryContainer:        ui.Hex("#E0E4FF"),
		OnPrimaryContainer:      ui.Hex("#0E1B5E"),
		InversePrimary:          ui.Hex("#B8C4FF"),
		PrimaryFixed:            ui.Hex("#E0E4FF"),
		PrimaryFixedDim:         ui.Hex("#B8C4FF"),
		OnPrimaryFixed:          ui.Hex("#09144B"),
		OnPrimaryFixedVariant:   ui.Hex("#2A3B9E"),
		Secondary:               ui.Hex("#565E71"),
		OnSecondary:             ui.Hex("#FFFFFF"),
		SecondaryContainer:      ui.Hex("#E6E9F8"),
		OnSecondaryContainer:    ui.Hex("#171E30"),
		SecondaryFixed:          ui.Hex("#E6E9F8"),
		SecondaryFixedDim:       ui.Hex("#C4C9DD"),
		OnSecondaryFixed:        ui.Hex("#131A2C"),
		OnSecondaryFixedVariant: ui.Hex("#3E4659"),
		Tertiary:                ui.Hex("#6B538C"),
		OnTertiary:              ui.Hex("#FFFFFF"),
		TertiaryContainer:       ui.Hex("#EDE2FF"),
		OnTertiaryContainer:     ui.Hex("#251244"),
		TertiaryFixed:           ui.Hex("#EDE2FF"),
		TertiaryFixedDim:        ui.Hex("#D6BFF7"),
		OnTertiaryFixed:         ui.Hex("#251244"),
		OnTertiaryFixedVariant:  ui.Hex("#523B72"),
		Error:                   ui.Hex("#BA1A1A"),
		OnError:                 ui.Hex("#FFFFFF"),
		ErrorContainer:          ui.Hex("#FFDAD6"),
		OnErrorContainer:        ui.Hex("#93000A"),
		Background:              AppBackgroundLight,
		OnBackground:            ui.Hex("#171923"),
		Surface:                 AppBackgroundLight,
		SurfaceDim:              ui.Hex("#DDE0EA"),
		SurfaceBright:           ui.Hex("#FFFFFF"),
		OnSurface:               ui.Hex("#171923"),
		OnSurfaceVariant:        ui.Hex("#4A4E5C"),
		SurfaceVariant:          ui.Hex("#E4E7F0"),
		SurfaceContainerLowest:  ui.Hex("#FFFFFF"),
		SurfaceContainerLow:     ui.Hex("#F0F2F8"),
		SurfaceContainer:        ui.Hex("#FFFFFF"),
		SurfaceContainerHigh:    ui.Hex("#E9ECF4"),
		SurfaceContainerHighest: ui.Hex("#E1E5F0"),
		SurfaceTint:             ui.Hex("#4355B9"),
		Outline:                 ui.Hex("#757988"),
		OutlineVariant:          ui.Hex("#D8DCE8"),
		InverseSurface:          ui.Hex("#2B2E38"),
		InverseOnSurface:        ui.Hex("#F3F4F8"),
		Scrim:                   ui.Hex("#000000"),
		Shadow:                  ui.Hex("#000000"),
	}
}

// DarkColorScheme 返回与 Android Color.kt 1:1 对齐的深色 ColorScheme。
func DarkColorScheme() tokens.ColorScheme {
	return tokens.ColorScheme{
		Primary:                 ui.Hex("#B8C4FF"),
		OnPrimary:               ui.Hex("#10206D"),
		PrimaryContainer:        ui.Hex("#2B397A"),
		OnPrimaryContainer:      ui.Hex("#E0E4FF"),
		InversePrimary:          ui.Hex("#4355B9"),
		PrimaryFixed:            ui.Hex("#E0E4FF"),
		PrimaryFixedDim:         ui.Hex("#B8C4FF"),
		OnPrimaryFixed:          ui.Hex("#09144B"),
		OnPrimaryFixedVariant:   ui.Hex("#2A3B9E"),
		Secondary:               ui.Hex("#C4C9DD"),
		OnSecondary:             ui.Hex("#283041"),
		SecondaryContainer:      ui.Hex("#272D3C"),
		OnSecondaryContainer:    ui.Hex("#E2E6F5"),
		SecondaryFixed:          ui.Hex("#E6E9F8"),
		SecondaryFixedDim:       ui.Hex("#C4C9DD"),
		OnSecondaryFixed:        ui.Hex("#131A2C"),
		OnSecondaryFixedVariant: ui.Hex("#3E4659"),
		Tertiary:                ui.Hex("#D6BFF7"),
		OnTertiary:              ui.Hex("#3A255A"),
		TertiaryContainer:       ui.Hex("#483369"),
		OnTertiaryContainer:     ui.Hex("#EDE2FF"),
		TertiaryFixed:           ui.Hex("#EDE2FF"),
		TertiaryFixedDim:        ui.Hex("#D6BFF7"),
		OnTertiaryFixed:         ui.Hex("#251244"),
		OnTertiaryFixedVariant:  ui.Hex("#523B72"),
		Error:                   ui.Hex("#FFB4AB"),
		OnError:                 ui.Hex("#690005"),
		ErrorContainer:          ui.Hex("#93000A"),
		OnErrorContainer:        ui.Hex("#FFDAD6"),
		Background:              AppBackgroundDark,
		OnBackground:            ui.Hex("#E6E8F0"),
		Surface:                 AppBackgroundDark,
		SurfaceDim:              AppBackgroundDark,
		SurfaceBright:           ui.Hex("#323846"),
		OnSurface:               ui.Hex("#E6E8F0"),
		OnSurfaceVariant:        ui.Hex("#B3B8C7"),
		SurfaceVariant:          ui.Hex("#2A2F3C"),
		SurfaceContainerLowest:  AppSurfaceDark,
		SurfaceContainerLow:     ui.Hex("#1B202B"),
		SurfaceContainer:        ui.Hex("#1A1F29"),
		SurfaceContainerHigh:    ui.Hex("#232936"),
		SurfaceContainerHighest: ui.Hex("#2C3342"),
		SurfaceTint:             ui.Hex("#B8C4FF"),
		Outline:                 ui.Hex("#8C91A1"),
		OutlineVariant:          ui.Hex("#2D3342"),
		InverseSurface:          ui.Hex("#E6E8F0"),
		InverseOnSurface:        ui.Hex("#1E222B"),
		Scrim:                   ui.Hex("#000000"),
		Shadow:                  ui.Hex("#000000"),
	}
}

// BuildThemeWithConfig 根据主题配置构造 BetterHRBUST MD3E 主题。
//   - ColorSourceBrand：精确复用与 Android 1:1 对齐的品牌靛蓝 ColorScheme，同时注入经 HCT 调色协调的高雅语义色；
//   - ColorSourceMonet / ColorSourceSystem：基于 seed + variant 通过 Material You HCT 莫奈引擎动态派生整套色板，
//     并将成功/警告语义色同步协调至同一色系。
func BuildThemeWithConfig(cfg ThemeConfig) *md3e.Theme {
	shapes := Shapes()
	seed := cfg.Seed
	if seed.A == 0 {
		seed = BrandSeedColor
	}
	source := NormalizeColorSource(string(cfg.Source))
	semanticAnchor := seed
	if source == ColorSourceBrand {
		semanticAnchor = BrandSeedColor
	}

	var (
		okPal SemanticPalette
		onOK  ui.Color
	)
	if source == ColorSourceBrand {
		okPal, onOK = BrandSuccessColors(cfg.Dark)
	} else {
		okPal, onOK = HarmonizedSuccessColors(semanticAnchor, cfg.Dark)
	}
	warnPal, onWarn := HarmonizedWarningColors(semanticAnchor, cfg.Dark)

	opts := md3e.ThemeOptions{
		Dark:               cfg.Dark,
		Variant:            cfg.Variant,
		SurfaceStyle:       tokens.SurfaceTonal,
		Motion:             motion.Expressive,
		Density:            tokens.DensityDesktop,
		ReduceMotion:       cfg.ReduceMotion,
		Shapes:             &shapes,
		Success:            okPal.Accent,
		OnSuccess:          onOK,
		SuccessContainer:   okPal.Container,
		OnSuccessContainer: okPal.Content,
		Warning:            warnPal.Accent,
		OnWarning:          onWarn,
		WarningContainer:   warnPal.Container,
		OnWarningContainer: warnPal.Content,
	}

	// Only explicit interface presets opt into the neutral surface style,
	// palette-aware glass controls and the new seeded high-contrast path.
	// Preserve the exact legacy factory for saved brand/Monet/system/cover settings.
	if cfg.InterfacePalette && source != ColorSourceBrand {
		opts.SurfaceStyle = tokens.SurfaceNeutral
		return md3e.ThemeFromSeed(seed, opts)
	}

	var baseScheme tokens.ColorScheme
	if source == ColorSourceBrand {
		if cfg.Dark {
			baseScheme = DarkColorScheme()
		} else {
			baseScheme = LightColorScheme()
		}
	} else {
		baseScheme = md3e.ThemeFromSeed(seed, opts).Colors
	}
	return md3e.ThemeFromColorScheme(baseScheme, opts)
}

// BuildTheme 基于 md3e.ThemeFromColorScheme 构造 BetterHRBUST 专属 MD3E 品牌主题。
func BuildTheme(dark, reduceMotion bool) *md3e.Theme {
	return BuildThemeWithConfig(ThemeConfig{
		Dark:         dark,
		ReduceMotion: reduceMotion,
		Source:       ColorSourceBrand,
		Seed:         BrandSeedColor,
	})
}
