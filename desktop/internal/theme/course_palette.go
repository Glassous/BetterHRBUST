package theme

import (
	"math"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/egoist/mygo/ui"
)

// CourseCardColors 与 Android CourseColorPalette.kt 的 CourseCardColors 一致。
type CourseCardColors struct {
	Container ui.Color
	Content   ui.Color
	Border    ui.Color
	Accent    ui.Color
}

// CoursePalette converts the shared course hues to native card colors.
type CoursePalette struct {
	*academic.CourseColorPalette
}

func NewCoursePalette() *CoursePalette {
	return &CoursePalette{CourseColorPalette: academic.NewCourseColorPalette()}
}

// CardColors 返回课程卡片的容器/文字/边框/强调色；muted=true 返回非本周中性灰样式。
func (p *CoursePalette) CardColors(key string, dark, muted bool) CourseCardColors {
	if muted {
		if dark {
			return CourseCardColors{
				Container: CourseMutedBgDark,
				Content:   CourseMutedTextDark,
				Border:    Zinc800,
				Accent:    Zinc500,
			}
		}
		return CourseCardColors{
			Container: CourseMutedBgLight,
			Content:   CourseMutedTextLight,
			Border:    Zinc200,
			Accent:    Zinc400,
		}
	}
	hue := float64(p.HueOf(key))
	if dark {
		return CourseCardColors{
			Container: hslColor(hue, 0.35, 0.20, 1.0),
			Content:   hslColor(hue, 0.55, 0.88, 1.0),
			Border:    hslColor(hue, 0.45, 0.60, 0.35),
			Accent:    hslColor(hue, 0.70, 0.64, 1.0),
		}
	}
	return CourseCardColors{
		Container: hslColor(hue, 0.70, 0.92, 1.0),
		Content:   hslColor(hue, 0.45, 0.26, 1.0),
		Border:    hslColor(hue, 0.60, 0.80, 0.90),
		Accent:    hslColor(hue, 0.65, 0.55, 1.0),
	}
}

// hslColor 将 HSL（H∈[0,360), S,L,A∈[0,1]）转换为 ui.Color（与 CSS/Compose Color.hsl 一致）。
func hslColor(h, s, l, a float64) ui.Color {
	h = math.Mod(h, 360.0)
	if h < 0 {
		h += 360.0
	}
	c := (1.0 - math.Abs(2.0*l-1.0)) * s
	x := c * (1.0 - math.Abs(math.Mod(h/60.0, 2.0)-1.0))
	m := l - c/2.0

	var r1, g1, b1 float64
	switch {
	case h < 60:
		r1, g1, b1 = c, x, 0
	case h < 120:
		r1, g1, b1 = x, c, 0
	case h < 180:
		r1, g1, b1 = 0, c, x
	case h < 240:
		r1, g1, b1 = 0, x, c
	case h < 300:
		r1, g1, b1 = x, 0, c
	default:
		r1, g1, b1 = c, 0, x
	}
	toByte := func(v float64) uint8 {
		n := math.Round((v + m) * 255.0)
		if n < 0 {
			return 0
		}
		if n > 255 {
			return 255
		}
		return uint8(n)
	}
	return ui.RGBA(toByte(r1), toByte(g1), toByte(b1), float32(a))
}

// ProcessStageColors 将 core/academic.ProcessStageHue 转换为柔和的 MD3E 阶段色板。
// 中性阶段（如上课/无色相项）返回柔和中性色，其余按 HSL 色相生成明暗自适应色块。
func ProcessStageColors(group, key string, dark bool) CourseCardColors {
	hue, ok := academic.ProcessStageHue(group, key)
	if !ok {
		if dark {
			return CourseCardColors{
				Container: ui.Hex("#232936"),
				Content:   ui.Hex("#D4D8E5"),
				Border:    ui.Hex("#353D4F"),
				Accent:    ui.Hex("#8C91A1"),
			}
		}
		return CourseCardColors{
			Container: ui.Hex("#EEF1F8"),
			Content:   ui.Hex("#363B48"),
			Border:    ui.Hex("#D8DCE8"),
			Accent:    ui.Hex("#6B7280"),
		}
	}
	h := float64(hue)
	if dark {
		return CourseCardColors{
			Container: hslColor(h, 0.36, 0.22, 1.0),
			Content:   hslColor(h, 0.62, 0.88, 1.0),
			Border:    hslColor(h, 0.48, 0.56, 0.45),
			Accent:    hslColor(h, 0.72, 0.64, 1.0),
		}
	}
	return CourseCardColors{
		Container: hslColor(h, 0.68, 0.91, 1.0),
		Content:   hslColor(h, 0.48, 0.26, 1.0),
		Border:    hslColor(h, 0.55, 0.78, 0.90),
		Accent:    hslColor(h, 0.68, 0.48, 1.0),
	}
}

// ClassroomOccupancyColors 返回空教室占用格子的语义色板：
// "course"（课程=Rose）、"exam"（考试=Amber）、"other"（其它=Sky）、
// "occupied"（一般占用=Indigo）、""（空闲=Emerald）、"unknown"（未查询=中性灰）。
func ClassroomOccupancyColors(occType string, dark bool) SemanticPalette {
	switch occType {
	case "course":
		return DangerColors(dark)
	case "exam":
		return WarningColors(dark)
	case "other":
		if dark {
			return SemanticPalette{
				Container: ui.Hex("#0F2940"),
				Content:   ui.Hex("#BAE6FD"),
				Accent:    ui.Hex("#38BDF8"),
			}
		}
		return SemanticPalette{
			Container: ui.Hex("#E0F2FE"),
			Content:   ui.Hex("#075985"),
			Accent:    ui.Hex("#0284C7"),
		}
	case "occupied":
		if dark {
			return SemanticPalette{
				Container: ui.Hex("#2B397A"),
				Content:   ui.Hex("#E0E4FF"),
				Accent:    ui.Hex("#B8C4FF"),
			}
		}
		return SemanticPalette{
			Container: ui.Hex("#E0E4FF"),
			Content:   ui.Hex("#0E1B5E"),
			Accent:    ui.Hex("#4355B9"),
		}
	case "unknown":
		if dark {
			return SemanticPalette{
				Container: ui.Hex("#1E232E"),
				Content:   Zinc500,
				Accent:    Zinc600,
			}
		}
		return SemanticPalette{
			Container: ui.Hex("#ECEEF4"),
			Content:   Zinc500,
			Accent:    Zinc400,
		}
	default: // free
		return SuccessColors(dark)
	}
}
