package theme

import (
	"time"

	liquidglass "github.com/Glassous/mygo-liquid-glass"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/motion"
	"github.com/imicola/mygo-md3e/tokens"
)

const (
	dialogScrimAlpha   float32 = 0.34
	dialogGlassBlur    float32 = 26
	dialogLensHeight   float32 = 16
	dialogLensAmount   float32 = 22
	dialogLightAlpha   float32 = 0.76
	dialogDarkAlpha    float32 = 0.72
	dialogMinScale     float32 = 0.94
	dialogMaxScaleT    float32 = 1.05
	dialogExitMs               = 160 * time.Millisecond
	composerGlassBlur  float32 = 26
	composerLensHeight float32 = 18
	composerLensAmount float32 = 22
	composerLightAlpha float32 = 0.74
	composerDarkAlpha  float32 = 0.70
	popoverEnterDur            = 180 * time.Millisecond
	popoverExitDur             = 130 * time.Millisecond
)

type dialogPresencePhase uint8

const (
	dialogHidden dialogPresencePhase = iota
	dialogEntering
	dialogOpen
	dialogExiting
)

type (
	dialogPresenceKey struct{}
	dialogSpatialKey  struct{}
	dialogEffectsKey  struct{}
	dialogOverlayKey  struct{ pres *dialogPresence }
)

type dialogPresence struct {
	phase      dialogPresencePhase
	lastShow   float32
	lastEffect float32
}

type dialogFrame struct {
	show    float32
	effects float32
	visible bool
	exiting bool
}

var (
	dialogEnterEase = ui.CubicBezier(0.20, 0, 0, 1)
	dialogExitEase  = ui.CubicBezier(0.4, 0, 1, 1)
)

type popoverHostKey struct {
	host *popoverState
}

type popoverState struct {
	wasOpen bool
}

// FloatingComposerGlass 构建与 Android AiAssistantScreen 对齐的悬浮输入区液态玻璃材质。
func FloatingComposerGlass(th *md3e.Theme, radius float32) liquidglass.Glass {
	surfaceAlpha := composerLightAlpha
	if th.Dark {
		surfaceAlpha = composerDarkAlpha
	}
	surfaceColor := md3e.SurfaceColorForElevation(th, tokens.Level3).Alpha(surfaceAlpha)
	return liquidglass.Glass{
		Shape: liquidglass.Rounded(radius),
		Effects: liquidglass.Effects{
			Blur: composerGlassBlur,
			Lens: liquidglass.Lens{
				Height: composerLensHeight,
				Amount: composerLensAmount,
				Depth:  true,
			},
			Color: liquidglass.VibrancyColorMatrix(),
		},
		Surface: surfaceColor,
	}
}

func (p *dialogPresence) step(
	anchor ui.Element,
	open, reduce bool,
	spatialAnim, effectsAnim ui.Animation,
) dialogFrame {
	if !open && p.phase == dialogHidden {
		return dialogFrame{}
	}

	if open {
		switch p.phase {
		case dialogHidden, dialogExiting:
			reopening := p.phase == dialogExiting
			if reduce {
				p.phase = dialogOpen
				show := anchor.Jump(dialogSpatialKey{}, 1)
				eff := anchor.Jump(dialogEffectsKey{}, 1)
				p.lastShow, p.lastEffect = show, eff
				return dialogFrame{show: show, effects: eff, visible: true}
			}
			p.phase = dialogEntering
			if !reopening {
				anchor.Jump(dialogSpatialKey{}, 0)
				anchor.Jump(dialogEffectsKey{}, 0)
			}
			show := anchor.AnimateTo(dialogSpatialKey{}, 1, spatialAnim)
			eff := anchor.AnimateTo(dialogEffectsKey{}, 1, effectsAnim)
			p.lastShow, p.lastEffect = show, eff
			return dialogFrame{show: show, effects: eff, visible: true}

		default:
			if reduce {
				p.phase = dialogOpen
				show := anchor.Jump(dialogSpatialKey{}, 1)
				eff := anchor.Jump(dialogEffectsKey{}, 1)
				p.lastShow, p.lastEffect = show, eff
				return dialogFrame{show: show, effects: eff, visible: true}
			}
			show := anchor.AnimateTo(dialogSpatialKey{}, 1, spatialAnim)
			eff := anchor.AnimateTo(dialogEffectsKey{}, 1, effectsAnim)
			if anchor.Settled(dialogSpatialKey{}) && anchor.Settled(dialogEffectsKey{}) {
				p.phase = dialogOpen
			}
			p.lastShow, p.lastEffect = show, eff
			return dialogFrame{show: show, effects: eff, visible: true}
		}
	}

	wasExiting := p.phase == dialogExiting
	if reduce || (!wasExiting && p.lastShow <= 0.001 && p.lastEffect <= 0.001) {
		p.phase = dialogHidden
		p.lastShow, p.lastEffect = 0, 0
		anchor.Jump(dialogSpatialKey{}, 0)
		anchor.Jump(dialogEffectsKey{}, 0)
		return dialogFrame{}
	}

	p.phase = dialogExiting
	exitAnim := ui.Animation{Duration: dialogExitMs, Ease: dialogExitEase}
	show := anchor.AnimateTo(dialogSpatialKey{}, 0, exitAnim)
	eff := anchor.AnimateTo(dialogEffectsKey{}, 0, exitAnim)
	if anchor.Settled(dialogSpatialKey{}) && anchor.Settled(dialogEffectsKey{}) {
		p.phase = dialogHidden
		p.lastShow, p.lastEffect = 0, 0
		return dialogFrame{}
	}
	p.lastShow, p.lastEffect = show, eff
	return dialogFrame{show: show, effects: eff, visible: true, exiting: true}
}

func clamp01(v float32) float32 {
	if v < 0 {
		return 0
	}
	if v > 1 {
		return 1
	}
	return v
}

func clampRange(v, lo, hi float32) float32 {
	if v < lo {
		return lo
	}
	if v > hi {
		return hi
	}
	return v
}

// dialogGlassMaterial 构建与 Android 端 GlassDialogSurface 参数对齐的弹窗液态玻璃材质。
// 通过 scrimLift 抵消 WindowBackdrop 中已包含的模态遮罩压暗，使折射与色彩渗透对齐 Android LocalRootBackdrop。
func dialogGlassMaterial(th *md3e.Theme, radius float32, appliedScrim ui.Color) liquidglass.Glass {
	surfaceAlpha := dialogLightAlpha
	if th.Dark {
		surfaceAlpha = dialogDarkAlpha
	}
	surfaceColor := md3e.SurfaceColorForElevation(th, tokens.Level3).Alpha(surfaceAlpha)
	colorFilter := scrimLiftColorMatrix(appliedScrim).Then(liquidglass.VibrancyColorMatrix())

	return liquidglass.Glass{
		Shape: liquidglass.Rounded(radius),
		Effects: liquidglass.Effects{
			Blur: dialogGlassBlur,
			Lens: liquidglass.Lens{
				Height: dialogLensHeight,
				Amount: dialogLensAmount,
				Depth:  true,
			},
			Color: colorFilter,
		},
		Surface: surfaceColor,
	}
}

// scrimLiftColorMatrix 返回逆向抵消模态遮罩（over(bg, scrim)）的 4x5 线性颜色矩阵。
func scrimLiftColorMatrix(appliedScrim ui.Color) liquidglass.ColorMatrix {
	a := float32(appliedScrim.A) / 255
	if a <= 0 || a >= 0.99 {
		return liquidglass.IdentityColorMatrix()
	}
	inv := 1 / (1 - a)
	off := -a * inv
	sr := float32(appliedScrim.R) / 255
	sg := float32(appliedScrim.G) / 255
	sb := float32(appliedScrim.B) / 255
	return liquidglass.ColorMatrix{
		inv, 0, 0, 0, sr * off,
		0, inv, 0, 0, sg * off,
		0, 0, inv, 0, sb * off,
		0, 0, 0, 1, 0,
	}
}

// AlertDialog 构建无内部分割线、高度自适应且限制最大高度的 MD3E 弹窗。
// 短内容按实际高度紧凑包裹，长内容在最大高度内平滑滚动，替代带固定三段式和分割线的 md3e.AlertDialog。
// 展开使用 DefaultSpatial / DefaultEffects，关闭使用 160ms EmphasizedAccelerate 折叠过渡。
func AlertDialog(c *ui.Context, open *bool, opts ...md3e.AlertDialogOptions) ui.Element {
	if len(opts) > 1 {
		panic("theme: AlertDialog takes at most one AlertDialogOptions")
	}
	var o md3e.AlertDialogOptions
	if len(opts) == 1 {
		o = opts[0]
	}
	anchor := ui.Box(c).Size(0, 0)
	if open == nil {
		return anchor
	}

	th := md3e.CurrentTheme(c)
	pres := ui.Local(anchor, dialogPresenceKey{}, func() dialogPresence { return dialogPresence{} })
	reduce := th.ReduceMotion || c.Preferences().ReduceMotion
	pf := pres.step(
		anchor,
		*open,
		reduce,
		th.Animation(motion.DefaultSpatial),
		th.Animation(motion.DefaultEffects),
	)
	if !pf.visible {
		return anchor
	}

	exiting := pf.exiting
	cs := th.Colors
	w := o.Width
	if w <= 0 {
		w = 360
	}
	label := o.Label
	if label == "" {
		label = o.Headline
	}
	panelRadius := th.Shapes.Radius(tokens.ShapeExtraLarge)

	closeDialog := func() {
		if !*open {
			return
		}
		*open = false
		if o.Dismiss != nil && o.Dismiss.OnClick != nil {
			o.Dismiss.OnClick()
		}
	}

	scrim := cs.Scrim
	if scrim.A == 0 {
		scrim = ui.RGB(0, 0, 0)
	}
	alpha := clamp01(pf.effects)
	scaleT := clampRange(pf.show, 0, dialogMaxScaleT)
	panelScale := dialogMinScale + (1-dialogMinScale)*scaleT
	appliedScrim := scrim.Alpha(dialogScrimAlpha * alpha)

	ui.Overlay(c, func() {
		back := ui.Row(c.Key(dialogOverlayKey{pres: pres})).Absolute().Left(0).Top(0).Right(0).Bottom(0).
			Justify(ui.Center).AlignItems(ui.Center).
			Background(appliedScrim)
		if !exiting {
			back.Modal()
		}
		back.IgnoreInput(exiting).AccessHidden(exiting)

		back.Children(func() {
			surfaceColor := md3e.SurfaceColorForElevation(th, tokens.Level3)
			panel := ui.Column(c.Key("dialog-panel")).
				Width(w).
				MaxWidthPercent(92).
				MaxHeightPercent(86).
				Padding(24).
				Gap(14).
				Radius(panelRadius).
				TextColor(cs.OnSurface).
				Role(ui.RoleAlertDialog).
				Label(label).
				TransformOrigin(0.5, 0.5).
				Scale(panelScale, panelScale).
				Opacity(alpha)
			if c.Preferences().ReduceTransparency {
				panel.Background(surfaceColor)
				md3e.ApplyElevationShadows(th, panel, tokens.Level3)
			} else {
				panel.Material(dialogGlassMaterial(th, panelRadius, appliedScrim))
			}
			// 阻止点击面板内部穿透到遮罩层
			panel.Clicked()

			panel.Children(func() {
				if o.Icon != nil {
					ui.Row(c).FillWidth().Justify(ui.Center).Children(func() {
						ui.Box(c).Size(24, 24).DrawOver(func(p *ui.Painter, bounds ui.Rect) {
							o.Icon(p, bounds, cs.Primary)
						})
					})
				}
				if o.Headline != "" {
					title := md3e.TextWith(c, o.Headline, md3e.TextOptions{
						Role:  tokens.HeadlineSmall,
						Color: cs.OnSurface,
					})
					if o.Icon != nil {
						title.FillWidth().TextAlign(ui.Center)
					}
				}
				if o.SupportingText != "" || o.Content != nil {
					maxScrollH := float32(540)
					if w >= 700 {
						maxScrollH = 680
					}
					ui.Scroll(c.Key("dialog-scroll")).FillWidth().MaxHeight(maxScrollH).Scrollbars(true).Children(func() {
						ui.Column(c).FillWidth().Gap(12).Children(func() {
							if o.SupportingText != "" {
								md3e.TextWith(c, o.SupportingText, md3e.TextOptions{
									Role:  tokens.BodyMedium,
									Color: cs.OnSurfaceVariant,
								})
							}
							if o.Content != nil {
								if content := o.Content(); content.Valid() {
									content.FillWidth()
								}
							}
						})
					})
				}
				if o.Dismiss != nil || o.Confirm != nil {
					ui.Row(c).FillWidth().Justify(ui.End).Gap(8).Margin(4, 0, 0, 0).Children(func() {
						if o.Dismiss != nil && o.Dismiss.Label != "" {
							btn := md3e.Button(c.Key("dialog-dismiss"), o.Dismiss.Label, md3e.ButtonOptions{
								Variant: md3e.ButtonText,
							})
							if !exiting && btn.Clicked() {
								closeDialog()
							}
						}
						if o.Confirm != nil && o.Confirm.Label != "" {
							btn := md3e.Button(c.Key("dialog-confirm"), o.Confirm.Label, md3e.ButtonOptions{
								Variant: md3e.ButtonFilled,
							})
							if !exiting && btn.Clicked() {
								if o.Confirm.OnClick != nil {
									o.Confirm.OnClick()
								}
								*open = false
							}
						}
					})
				}
			})
		})

		if !exiting {
			if back.Clicked() && o.DismissOnScrim {
				closeDialog()
			}
			if back.OverlayShortcut(0, ui.KeyEscape) {
				closeDialog()
			}
		}
	})
	return anchor
}

// Popover 构建带液态玻璃卡片材质与 L2 轻量进退场动画的锚点浮层。
// ReduceTransparency 下自动退化为不透明 Level3 表面与 Level2 阴影。
func Popover(c *ui.Context, trigger ui.Element, open *bool, body func(), opts ...md3e.PopoverOptions) ui.Element {
	if len(opts) > 1 {
		panic("theme: Popover takes at most one PopoverOptions")
	}
	var o md3e.PopoverOptions
	if len(opts) == 1 {
		o = opts[0]
	}

	host := ui.Box(c).Size(0, 0)
	if open == nil {
		return host
	}
	st := ui.Local(host, dialogPresenceKey{}, func() popoverState { return popoverState{} })

	if !trigger.Valid() || trigger.IsDisabled() {
		if *open {
			*open = false
		}
		st.wasOpen = false
		return host
	}
	if !*open {
		st.wasOpen = false
		trigger.Expanded(false)
		return host
	}
	st.wasOpen = true
	trigger.Expanded(true)

	th := md3e.CurrentTheme(c)
	cs := th.Colors
	reduce := th.ReduceMotion || c.Preferences().ReduceMotion
	reduceTrans := c.Preferences().ReduceTransparency
	winW, _ := c.Size()
	const edgeMargin float32 = 8
	maxAvailW := winW - 2*edgeMargin
	panelRadius := th.Shapes.Radius(tokens.ShapeLarge)

	trans := themePopoverTransition(o.Placement, c.Direction() == ui.RightToLeft, reduce)
	ui.PopoverBase(c.Key(popoverHostKey{host: st}), trigger, open, func(panel ui.Element) {
		panel.Column().
			Padding(12).
			Gap(8).
			Radius(panelRadius).
			TextColor(cs.OnSurface).
			AttachedOrigin().
			AttachEdgeMargin(edgeMargin).
			Transition(trans)

		if reduceTrans {
			panel.Background(md3e.SurfaceColorForElevation(th, tokens.Level3))
			md3e.ApplyElevationShadows(th, panel, tokens.Level2)
		} else {
			panel.Material(dialogGlassMaterial(th, panelRadius, ui.Color{})).
				Border(1, cs.OutlineVariant.Alpha(0.32))
		}

		if o.Placement != nil {
			panel.AttachTo(trigger, o.Placement.At, o.Placement.Self)
		}
		if o.Placement == nil || themePopoverVerticalGap(o.Placement) {
			panel.Margin(4, 0, 4, 0)
		} else {
			panel.Margin(0, 4, 0, 4)
		}
		if maxAvailW > 0 {
			panel.MaxWidth(maxAvailW)
		}
		if o.MinWidth > 0 {
			minW := o.MinWidth
			if maxAvailW > 0 && minW > maxAvailW {
				minW = maxAvailW
			}
			if minW > 0 {
				panel.MinWidth(minW)
			}
		}
		if o.Label != "" {
			panel.Label(o.Label)
		}
		if body != nil {
			body()
		}
	})
	return host
}

func themePopoverVerticalGap(pl *md3e.PopoverPlacement) bool {
	if pl == nil {
		return true
	}
	isTop := func(a ui.Anchor) bool {
		return a == ui.AnchorTopLeft || a == ui.AnchorTop || a == ui.AnchorTopRight || a == ui.AnchorTopStart || a == ui.AnchorTopEnd
	}
	isBottom := func(a ui.Anchor) bool {
		return a == ui.AnchorBottomLeft || a == ui.AnchorBottom || a == ui.AnchorBottomRight || a == ui.AnchorBottomStart || a == ui.AnchorBottomEnd
	}
	return (isBottom(pl.At) && isTop(pl.Self)) || (isTop(pl.At) && isBottom(pl.Self))
}

func themePopoverTransition(pl *md3e.PopoverPlacement, rtl, reduce bool) ui.ElementTransition {
	if reduce {
		return ui.ElementTransition{}
	}
	enterY, exitY := float32(-6), float32(-3)
	enterX, exitX := float32(0), float32(0)
	if pl != nil {
		isTop := func(a ui.Anchor) bool {
			return a == ui.AnchorTopLeft || a == ui.AnchorTop || a == ui.AnchorTopRight || a == ui.AnchorTopStart || a == ui.AnchorTopEnd
		}
		isBottom := func(a ui.Anchor) bool {
			return a == ui.AnchorBottomLeft || a == ui.AnchorBottom || a == ui.AnchorBottomRight || a == ui.AnchorBottomStart || a == ui.AnchorBottomEnd
		}
		isStart := func(a ui.Anchor) bool {
			return a == ui.AnchorTopStart || a == ui.AnchorStart || a == ui.AnchorBottomStart
		}
		isEnd := func(a ui.Anchor) bool {
			return a == ui.AnchorTopEnd || a == ui.AnchorEnd || a == ui.AnchorBottomEnd
		}
		isLeft := func(a ui.Anchor) bool {
			return a == ui.AnchorTopLeft || a == ui.AnchorLeft || a == ui.AnchorBottomLeft
		}
		isRight := func(a ui.Anchor) bool {
			return a == ui.AnchorTopRight || a == ui.AnchorRight || a == ui.AnchorBottomRight
		}
		switch {
		case isTop(pl.At) && isBottom(pl.Self):
			enterY, exitY = 6, 3
		case (isEnd(pl.At) && isStart(pl.Self)) || (isRight(pl.At) && isLeft(pl.Self)):
			enterY, exitY = 0, 0
			enterX, exitX = -6, -3
			if rtl && isEnd(pl.At) {
				enterX, exitX = 6, 3
			}
		case (isStart(pl.At) && isEnd(pl.Self)) || (isLeft(pl.At) && isRight(pl.Self)):
			enterY, exitY = 0, 0
			enterX, exitX = 6, 3
			if rtl && isStart(pl.At) {
				enterX, exitX = -6, -3
			}
		}
	}
	return ui.ElementTransition{
		Duration:     popoverEnterDur,
		Ease:         dialogEnterEase,
		ExitDuration: popoverExitDur,
		ExitEase:     dialogExitEase,
		Enter:        &ui.Motion{Opacity: 0, Scale: 0.95, X: enterX, Y: enterY, Flip: true},
		Exit:         &ui.Motion{Opacity: 0, Scale: 0.97, X: exitX, Y: exitY, Flip: true},
	}
}
