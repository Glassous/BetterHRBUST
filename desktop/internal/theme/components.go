package theme

import (
	"sync"

	liquidglass "github.com/Glassous/mygo-liquid-glass"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/shape"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"
)

// OrganicKind 选择 MD3E Expressive 常用有机几何形状（零 init / 惰性构造）。
type OrganicKind uint8

const (
	OrganicNone OrganicKind = iota
	OrganicSoftBurst
	OrganicCookie9Sided
	OrganicClover4Leaf
	OrganicArch
)

var (
	softBurstOnce sync.Once
	softBurstPoly *shape.RoundedPolygon
	cookie9Once   sync.Once
	cookie9Poly   *shape.RoundedPolygon
	clover4Once   sync.Once
	clover4Poly   *shape.RoundedPolygon
	archOnce      sync.Once
	archPoly      *shape.RoundedPolygon
)

// OrganicPolygon 按需惰性获取对应有机多边形，避免包级 init 或 sync.OnceValue。
func OrganicPolygon(kind OrganicKind) *shape.RoundedPolygon {
	switch kind {
	case OrganicSoftBurst:
		softBurstOnce.Do(func() { softBurstPoly = shape.SoftBurst() })
		return softBurstPoly
	case OrganicCookie9Sided:
		cookie9Once.Do(func() { cookie9Poly = shape.Cookie9Sided() })
		return cookie9Poly
	case OrganicClover4Leaf:
		clover4Once.Do(func() { clover4Poly = shape.Clover4Leaf() })
		return clover4Poly
	case OrganicArch:
		archOnce.Do(func() { archPoly = shape.Arch() })
		return archPoly
	default:
		return nil
	}
}

// TonalSurfaceCardOptions 配置常规页面/分组 Tonal 卡片（对齐 Android TonalSurfaceCard）。
type TonalSurfaceCardOptions struct {
	Padding        float32
	Radius         float32
	ContainerColor ui.Color
	ContentColor   ui.Color
	Hairline       bool
	OnClick        func()
	Disabled       bool
	Label          string
}

// TonalSurfaceCard 渲染对齐 Android TonalSurfaceCard 的桌面端容器卡片。
// 可点击时默认启用 PressedScale: 0.975 的 Expressive 按压缩放与涟漪。
func TonalSurfaceCard(c *ui.Context, content func(), opts ...TonalSurfaceCardOptions) ui.Element {
	var o TonalSurfaceCardOptions
	if len(opts) > 0 {
		o = opts[0]
	}
	th := md3e.CurrentTheme(c)
	bg := o.ContainerColor
	if bg.A == 0 {
		bg = th.Colors.SurfaceContainer
	}
	radius := o.Radius
	if radius <= 0 {
		radius = RadiusBentoCard
	}
	pad := o.Padding
	if pad <= 0 {
		pad = 18
	}
	var pressedScale float32
	if o.OnClick != nil {
		pressedScale = 0.975
	}
	return md3e.Card(c, content, md3e.CardOptions{
		Variant:        md3e.CardFilled,
		ContainerColor: bg,
		ContentColor:   o.ContentColor,
		Padding:        pad,
		Radius:         ScaledRadius(c, radius),
		Hairline:       o.Hairline,
		HairlineColor:  th.Colors.OutlineVariant.Alpha(0.55),
		OnClick:        o.OnClick,
		Disabled:       o.Disabled,
		Label:          o.Label,
		PressedScale:   pressedScale,
	})
}

// BentoAccentCardOptions 配置带有机角落底纹的 Bento 强调卡片（对齐 Android BentoAccentCard）。
type BentoAccentCardOptions struct {
	ContainerColor ui.Color
	ContentColor   ui.Color
	WatermarkColor ui.Color
	Shape          OrganicKind
	Corner         shape.Corner
	ShapeScale     float32
	ShapeRotation  float32
	Padding        float32
	Radius         float32
	OnClick        func()
	Disabled       bool
	Label          string
}

// BentoAccentCard 渲染带 shape.DrawCornerDecoration 有机底纹与按压缩放的 MD3E Bento 强调卡。
func BentoAccentCard(c *ui.Context, content func(), opts ...BentoAccentCardOptions) ui.Element {
	var o BentoAccentCardOptions
	if len(opts) > 0 {
		o = opts[0]
	}
	th := md3e.CurrentTheme(c)
	bg := o.ContainerColor
	if bg.A == 0 {
		bg = th.Colors.PrimaryContainer
	}
	fg := o.ContentColor
	if fg.A == 0 {
		fg = th.ContentColorFor(bg)
	}
	wm := o.WatermarkColor
	if wm.A == 0 {
		if th.Dark {
			wm = fg.Alpha(0.10)
		} else {
			wm = fg.Alpha(0.08)
		}
	}
	radius := o.Radius
	if radius <= 0 {
		radius = RadiusBentoCard
	}
	pad := o.Padding
	if pad <= 0 {
		pad = 20
	}
	scale := o.ShapeScale
	if scale <= 0 {
		scale = 0.78
	}
	poly := OrganicPolygon(o.Shape)
	rtl := c.Direction() == ui.RightToLeft

	var backdrop func(p *ui.Painter, r ui.Rect)
	if poly != nil {
		corner := o.Corner
		rot := o.ShapeRotation
		backdrop = func(p *ui.Painter, r ui.Rect) {
			shape.DrawCornerDecoration(p, r, poly, wm, shape.CornerDecorationOptions{
				Corner:   corner,
				RTL:      rtl,
				Scale:    scale,
				Overflow: 0.24,
				Rotation: rot,
			})
		}
	}

	var pressedScale float32
	if o.OnClick != nil {
		pressedScale = 0.975
	}
	return md3e.Card(c, content, md3e.CardOptions{
		Variant:        md3e.CardFilled,
		ContainerColor: bg,
		ContentColor:   fg,
		Padding:        pad,
		Radius:         ScaledRadius(c, radius),
		Backdrop:       backdrop,
		OnClick:        o.OnClick,
		Disabled:       o.Disabled,
		Label:          o.Label,
		PressedScale:   pressedScale,
	})
}

// OrganicIconBadgeOptions 配置有机形状图标徽章（对齐 Android OrganicIconBadge）。
type OrganicIconBadgeOptions struct {
	Shape          OrganicKind
	Size           float32
	IconSize       float32
	ContainerColor ui.Color
	IconColor      ui.Color
	Label          string
}

// OrganicIconBadge 在有机几何底板上居中绘制 24x24 矢量图标（ghost-draw 安全）。
func OrganicIconBadge(c *ui.Context, icon md3e.IconDraw, opts ...OrganicIconBadgeOptions) ui.Element {
	var o OrganicIconBadgeOptions
	if len(opts) > 0 {
		o = opts[0]
	}
	th := md3e.CurrentTheme(c)
	size := o.Size
	if size <= 0 {
		size = 44
	}
	iconSize := o.IconSize
	if iconSize <= 0 {
		iconSize = size * 0.48
	}
	bg := o.ContainerColor
	if bg.A == 0 {
		bg = th.Colors.PrimaryContainer
	}
	fg := o.IconColor
	if fg.A == 0 {
		fg = th.Colors.OnPrimaryContainer
	}
	kind := o.Shape
	if kind == OrganicNone {
		kind = OrganicCookie9Sided
	}
	poly := OrganicPolygon(kind)

	el := ui.Box(c).Size(size, size).Shrink(0)
	if o.Label != "" {
		el.Label(o.Label)
	}
	el.Draw(func(p *ui.Painter, r ui.Rect) {
		if r.W <= 0 || r.H <= 0 {
			return
		}
		if poly != nil {
			shape.DrawShape(p, poly, r, bg)
		} else {
			p.Fill(r, bg, r.W*0.5)
		}
		if icon != nil {
			insetX := (r.W - iconSize) * 0.5
			insetY := (r.H - iconSize) * 0.5
			icon(p, ui.Rect{X: r.X + insetX, Y: r.Y + insetY, W: iconSize, H: iconSize}, fg)
		}
	})
	return el
}

// MetricPillOptions 配置紧凑指标胶囊（对齐 Android MetricPill）。
type MetricPillOptions struct {
	ContainerColor ui.Color
	ContentColor   ui.Color
	Icon           md3e.IconDraw
	Radius         float32
	TabularNums    bool
}

// MetricPill 渲染用于周次、时间段、倒计时、属性标签的紧凑圆角胶囊。
func MetricPill(c *ui.Context, text string, opts ...MetricPillOptions) ui.Element {
	var o MetricPillOptions
	if len(opts) > 0 {
		o = opts[0]
	}
	th := md3e.CurrentTheme(c)
	bg := o.ContainerColor
	if bg.A == 0 {
		bg = th.Colors.SecondaryContainer
	}
	fg := o.ContentColor
	if fg.A == 0 {
		fg = th.ContentColorFor(bg)
	}
	radius := o.Radius
	if radius <= 0 {
		radius = RadiusPill
	}
	return ui.Row(c).
		Background(bg).
		Radius(ScaledRadius(c, radius)).
		Padding(4, 10, 4, 10).
		Gap(5).
		AlignItems(ui.Center).
		Shrink(0).
		Children(func() {
			if o.Icon != nil {
				iconFn := o.Icon
				col := fg
				ui.Box(c).Size(13, 13).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
					iconFn(p, r, col)
				})
			}
			md3e.TextWith(c, text, md3e.TextOptions{
				Role:        tokens.LabelSmall,
				Emphasized:  true,
				Color:       fg,
				TabularNums: o.TabularNums,
				MaxLines:    1,
			})
		})
}

// WarningBanner 渲染与 Android ReLoginComponents.kt SessionExpiredBanner 对齐的液态玻璃顶部提示横幅。
// ReduceTransparency 下自动退化为不透明 WarningBannerColors。
func WarningBanner(c *ui.Context, title, message, actionLabel string, onAction func()) ui.Element {
	th := md3e.CurrentTheme(c)
	pal := WarningBannerColors(th.Dark)
	row := ui.Row(c).
		FillWidth().
		MinWidth(0).
		Radius(ScaledRadius(c, RadiusLarge)).
		Padding(12, 16, 12, 16).
		Gap(12).
		AlignItems(ui.Center)
	if c.Preferences().ReduceTransparency {
		row.Background(pal.Container).
			Border(1, pal.Border)
	} else {
		surfaceAlpha := float32(0.72)
		borderAlpha := float32(0.55)
		if th.Dark {
			surfaceAlpha = 0.58
			borderAlpha = 0.45
		}
		row.Material(liquidglass.Glass{
			Shape: liquidglass.Rounded(ScaledRadius(c, RadiusLarge)),
			Effects: liquidglass.Effects{
				Blur: 10,
				Lens: liquidglass.Lens{
					Height:              12,
					Amount:              24,
					Depth:               true,
					ChromaticAberration: true,
				},
				Color: liquidglass.VibrancyColorMatrix(),
			},
			Surface: pal.Container.Alpha(surfaceAlpha),
		}).Border(1, th.Colors.OutlineVariant.Alpha(borderAlpha))
	}
	return row.Children(func() {
		ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
			if title != "" {
				md3e.TextWith(c, title, md3e.TextOptions{
					Role:       tokens.LabelLarge,
					Emphasized: true,
					Color:      pal.Content,
				})
			}
			if message != "" {
				md3e.TextWith(c, message, md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: pal.Content.Alpha(0.92),
				})
			}
		})
		if actionLabel != "" && onAction != nil {
			if md3e.Button(c.Key("warning-banner-action"), actionLabel, md3e.ButtonOptions{
				Variant: md3e.ButtonTonal,
				Size:    tokens.SizeXS,
			}).Clicked() {
				onAction()
			}
		}
	})
}

// StatusTone 表示语义胶囊与反馈横幅的色彩通道。
type StatusTone uint8

const (
	StatusNeutral StatusTone = iota
	StatusPrimary
	StatusSuccess
	StatusWarning
	StatusDanger
	StatusInfo
)

// StatusPillOptions 配置语义状态胶囊。
type StatusPillOptions struct {
	Icon        md3e.IconDraw
	Dot         bool
	Radius      float32
	TabularNums bool
}

func resolveStatusColors(th *md3e.Theme, tone StatusTone) SemanticPalette {
	cs := th.Colors
	switch tone {
	case StatusPrimary:
		return SemanticPalette{Container: cs.PrimaryContainer, Content: cs.OnPrimaryContainer, Accent: cs.Primary}
	case StatusSuccess:
		return SuccessColorsFor(th)
	case StatusWarning:
		return WarningColorsFor(th)
	case StatusDanger:
		return DangerColorsFor(th)
	case StatusInfo:
		return SemanticPalette{Container: cs.TertiaryContainer, Content: cs.OnTertiaryContainer, Accent: cs.Tertiary}
	default:
		return SemanticPalette{Container: cs.SurfaceContainerHigh, Content: cs.OnSurfaceVariant, Accent: cs.Outline}
	}
}

// StatusPill 渲染带语义色与可选圆点/图标的状态胶囊。
func StatusPill(c *ui.Context, text string, tone StatusTone, opts ...StatusPillOptions) ui.Element {
	var o StatusPillOptions
	if len(opts) > 0 {
		o = opts[0]
	}
	th := md3e.CurrentTheme(c)
	pal := resolveStatusColors(th, tone)
	radius := o.Radius
	if radius <= 0 {
		radius = RadiusPill
	}
	return ui.Row(c).
		Background(pal.Container).
		Radius(ScaledRadius(c, radius)).
		Padding(4, 10, 4, 10).
		Gap(5).
		AlignItems(ui.Center).
		Shrink(0).
		Children(func() {
			if o.Dot {
				dotCol := pal.Accent
				ui.Box(c).Size(7, 7).Shrink(0).Radius(4).Background(dotCol)
			} else if o.Icon != nil {
				iconFn := o.Icon
				col := pal.Content
				ui.Box(c).Size(13, 13).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
					iconFn(p, r, col)
				})
			}
			md3e.LabelText(c, text, md3e.TextOptions{
				Role:        tokens.LabelSmall,
				Emphasized:  true,
				Color:       pal.Content,
				TabularNums: o.TabularNums,
				MaxLines:    1,
			})
		})
}

// SectionHeader 渲染编辑式分组标题行，左侧标题与可选副标题，右侧可挂载操作或徽章。
func SectionHeader(c *ui.Context, title, subtitle string, trailing ...func()) ui.Element {
	cs := md3e.CurrentTheme(c).Colors
	return ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
		ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
			md3e.TitleText(c, title, md3e.TextOptions{
				Role:       tokens.TitleMedium,
				Emphasized: true,
				Color:      cs.OnBackground,
			})
			if subtitle != "" {
				md3e.BodyText(c, subtitle, md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			}
		})
		if len(trailing) > 0 && trailing[0] != nil {
			ui.Row(c).AlignItems(ui.Center).Gap(8).Shrink(0).Children(trailing[0])
		}
	})
}

// EmptyStateCard 渲染居中 MD3E Expressive 空态/登录引导卡片（替代裸 BodyText + 灰按钮）。
func EmptyStateCard(c *ui.Context, key string, icon md3e.IconDraw, title, subtitle, actionLabel string, onAction func()) ui.Element {
	cs := md3e.CurrentTheme(c).Colors
	return TonalSurfaceCard(c.Key(key), func() {
		ui.Column(c).FillWidth().Padding(16, 12, 16, 12).Gap(12).AlignItems(ui.Center).Children(func() {
			if icon != nil {
				OrganicIconBadge(c, icon, OrganicIconBadgeOptions{
					Shape:          OrganicClover4Leaf,
					Size:           52,
					IconSize:       24,
					ContainerColor: cs.PrimaryContainer,
					IconColor:      cs.OnPrimaryContainer,
				})
			}
			ui.Column(c).Gap(4).AlignItems(ui.Center).Children(func() {
				if title != "" {
					md3e.TitleText(c, title, md3e.TextOptions{
						Role:       tokens.TitleMedium,
						Emphasized: true,
						Color:      cs.OnSurface,
					}).TextAlign(ui.Center)
				}
				if subtitle != "" {
					md3e.BodyText(c, subtitle, md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.OnSurfaceVariant,
					}).TextAlign(ui.Center)
				}
			})
			if actionLabel != "" && onAction != nil {
				if md3e.Button(c.Key(key+"-action"), actionLabel, md3e.ButtonOptions{
					Variant: md3e.ButtonFilled,
					Size:    tokens.SizeS,
				}).Clicked() {
					onAction()
				}
			}
		})
	}, TonalSurfaceCardOptions{
		Padding: 20,
		Radius:  RadiusCard,
	})
}

// FeedbackBanner 渲染语义状态横幅（信息/成功/警告/错误），用于页面内状态反馈。
func FeedbackBanner(c *ui.Context, key string, tone StatusTone, title, message string) ui.Element {
	th := md3e.CurrentTheme(c)
	pal := resolveStatusColors(th, tone)
	icon := symbols.Info.Draw
	switch tone {
	case StatusSuccess:
		icon = symbols.CheckCircle.Draw
	case StatusWarning:
		icon = symbols.Warning.Draw
	case StatusDanger:
		icon = symbols.ErrorOutline.Draw
	}
	return ui.Row(c.Key(key)).
		FillWidth().
		MinWidth(0).
		Background(pal.Container).
		Border(1, pal.Accent.Alpha(0.32)).
		Radius(ScaledRadius(c, RadiusLarge)).
		Padding(10, 14, 10, 14).
		Gap(10).
		AlignItems(ui.Center).
		Children(func() {
			col := pal.Accent
			ui.Box(c).Size(18, 18).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
				icon(p, r, col)
			})
			ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
				if title != "" {
					md3e.LabelText(c, title, md3e.TextOptions{
						Role:       tokens.LabelLarge,
						Emphasized: true,
						Color:      pal.Content,
					})
				}
				if message != "" {
					md3e.BodyText(c, message, md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: pal.Content.Alpha(0.92),
					})
				}
			})
		})
}
