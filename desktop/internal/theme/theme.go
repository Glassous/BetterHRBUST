package theme

import (
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/motion"
	"github.com/imicola/mygo-md3e/tokens"
)

// Android Color.kt 中性色阶与语义色（1:1 复刻）。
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

	Emerald400 = ui.Hex("#34D399")
	Emerald500 = ui.Hex("#10B981")
	Emerald700 = ui.Hex("#047857")
	Emerald950 = ui.Hex("#064E3B")

	CourseMutedBgLight   = ui.Hex("#E9ECF4")
	CourseMutedTextLight = ui.Hex("#6E7382")
	CourseMutedBgDark    = ui.Hex("#212734")
	CourseMutedTextDark  = ui.Hex("#B3B8C7")
)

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

// SemanticPalette 为成绩/资格/风险卡片提供 Emerald / Amber / Rose 语义色对。
type SemanticPalette struct {
	Container ui.Color
	Content   ui.Color
	Accent    ui.Color
}

// SuccessColors 返回 Emerald 语义容器色对。
func SuccessColors(dark bool) SemanticPalette {
	if dark {
		return SemanticPalette{
			Container: ui.Hex("#0B2A21"),
			Content:   ui.Hex("#A7F3D0"),
			Accent:    Emerald400,
		}
	}
	return SemanticPalette{
		Container: ui.Hex("#E7F9F1"),
		Content:   ui.Hex("#065F46"),
		Accent:    Emerald500,
	}
}

// WarningColors 返回 Amber 语义容器色对。
func WarningColors(dark bool) SemanticPalette {
	if dark {
		return SemanticPalette{
			Container: Amber950,
			Content:   ui.Hex("#FFE0B2"),
			Accent:    Amber400,
		}
	}
	return SemanticPalette{
		Container: ui.Hex("#FFF4E5"),
		Content:   Amber700,
		Accent:    Amber600,
	}
}

// DangerColors 返回 Rose 语义容器色对。
func DangerColors(dark bool) SemanticPalette {
	if dark {
		return SemanticPalette{
			Container: ui.Hex("#3B0D18"),
			Content:   Rose100,
			Accent:    Rose400,
		}
	}
	return SemanticPalette{
		Container: Rose100,
		Content:   Rose800,
		Accent:    Rose600,
	}
}

// Shapes 返回与 Android Shapes.kt 8 档完全对齐的 MD3E 圆角刻度。
func Shapes() md3e.ShapeScale {
	return md3e.ShapeScale{
		None:                0,
		ExtraSmall:          RadiusExtraSmall,
		Small:               RadiusSmall,
		Medium:              RadiusMedium,
		Large:               RadiusLarge,
		LargeIncreased:      RadiusLargeIncreased,
		ExtraLarge:          RadiusExtraLarge,
		ExtraLargeIncreased: RadiusExtraLargeIncreased,
		ExtraExtraLarge:     RadiusExtraExtraLarge,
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

// BuildTheme 基于 md3e.ThemeFromColorScheme 构造 BetterHRBUST 专属 MD3E 主题。
func BuildTheme(dark, reduceMotion bool) *md3e.Theme {
	shapes := Shapes()
	if dark {
		return md3e.ThemeFromColorScheme(DarkColorScheme(), md3e.ThemeOptions{
			Dark:               true,
			Motion:             motion.Expressive,
			Density:            tokens.DensityDesktop,
			ReduceMotion:       reduceMotion,
			Shapes:             &shapes,
			Success:            Emerald400,
			OnSuccess:          Emerald950,
			SuccessContainer:   ui.Hex("#0B2A21"),
			OnSuccessContainer: ui.Hex("#A7F3D0"),
			Warning:            Amber400,
			OnWarning:          Amber950,
			WarningContainer:   Amber950,
			OnWarningContainer: Amber400,
		})
	}
	return md3e.ThemeFromColorScheme(LightColorScheme(), md3e.ThemeOptions{
		Dark:               false,
		Motion:             motion.Expressive,
		Density:            tokens.DensityDesktop,
		ReduceMotion:       reduceMotion,
		Shapes:             &shapes,
		Success:            Emerald700,
		OnSuccess:          ui.Hex("#FFFFFF"),
		SuccessContainer:   ui.Hex("#E7F9F1"),
		OnSuccessContainer: ui.Hex("#065F46"),
		Warning:            Amber700,
		OnWarning:          ui.Hex("#FFFFFF"),
		WarningContainer:   ui.Hex("#FFF4E5"),
		OnWarningContainer: Amber700,
	})
}
