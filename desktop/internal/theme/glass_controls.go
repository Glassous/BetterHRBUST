package theme

import (
	"math"
	"time"
	"unicode/utf8"

	liquidglass "github.com/Glassous/mygo-liquid-glass"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/motion"
	"github.com/imicola/mygo-md3e/tokens"
)

const (
	glassSwitchTrackW       float32 = 54
	glassSwitchTrackH       float32 = 30
	glassSwitchRowH         float32 = 48
	glassSwitchPad          float32 = 2
	glassSwitchThumbH       float32 = 26
	glassSwitchThumbWRest   float32 = 27
	glassSwitchThumbWPress  float32 = 34
	glassSwitchThumbBlur    float32 = 4
	glassSwitchLensHeight   float32 = 7
	glassSwitchLensAmount   float32 = 14
	glassSwitchDragSlop     float32 = 4
	glassSwitchFlingSec     float32 = 0.08
	glassSegTrackH          float32 = 42
	glassSegPad             float32 = 4
	glassSegBlur            float32 = 6
	glassSegLensHeight      float32 = 12
	glassSegLensAmount      float32 = 28
	glassSegOverDrag        float32 = 0.35
	glassSegJellySpeed      float32 = 8
	glassSegJellyStretch    float32 = 0.25
	glassSegDragSlop        float32 = 4
	glassSegFlingProjection float32 = 0.10
)

// SpringAnim 根据刚度与阻尼比构建 mygo 物理弹簧动画（内部自动换算粘滞阻尼 c = 2*zeta*sqrt(k)）。
func SpringAnim(stiffness, dampingRatio float32) ui.Animation {
	damping := 2 * dampingRatio * float32(math.Sqrt(float64(stiffness)))
	return ui.Animation{
		Spring: ui.SpringOptions{
			Mass:      1,
			Stiffness: float64(stiffness),
			Damping:   float64(damping),
		},
	}
}

// RubberBand 对超出 [minV, maxV] 的拖拽分量施加渐近橡皮筋阻尼，最大偏移收敛至 limit。
func RubberBand(v, minV, maxV, limit float32) float32 {
	if limit <= 0 {
		if v < minV {
			return minV
		}
		if v > maxV {
			return maxV
		}
		return v
	}
	if v < minV {
		over := minV - v
		return minV - (over*limit)/(over+limit)
	}
	if v > maxV {
		over := v - maxV
		return maxV + (over*limit)/(over+limit)
	}
	return v
}

// SidebarBarGlass 构建用于侧栏浮层顶栏/底栏的轻量液态玻璃材质；
// 使用 IdentityColorMatrix 并复用 SurfaceContainerLow，未滚动时色彩完全无差，滚动时对下方导航项产生柔和模糊与折射。
func SidebarBarGlass(surface ui.Color, radius [4]float32, alpha float32) liquidglass.Glass {
	return liquidglass.Glass{
		Shape: liquidglass.Corners(radius[0], radius[1], radius[2], radius[3]),
		Effects: liquidglass.Effects{
			Blur: 18,
			Lens: liquidglass.Lens{
				Height: 12,
				Amount: 18,
				Depth:  true,
			},
			Color: liquidglass.IdentityColorMatrix(),
		},
		Surface:   surface.Alpha(alpha),
		Highlight: &liquidglass.Highlight{Style: liquidglass.NoHighlight},
	}
}

// Neutral surfaces are opted into only by the new interface palettes.
// Do not identify the saved brand/Monet/system/cover themes by their colors.
func usesPaletteGlass(th *md3e.Theme) bool {
	return th.SurfaceStyle == tokens.SurfaceNeutral
}

func boolFloat(b bool) float32 {
	if b {
		return 1
	}
	return 0
}

type (
	glassSwitchStateKey struct{}
	glassSegStateKey    struct{}
	glassSegOwnedSelKey struct{}
	glassSegItemKey     struct{ key any }
)

type glassSwitchDragState struct {
	pressed    bool
	dragged    bool
	pressX     float32
	lastX      float32
	lastAt     time.Time
	vx         float32
	startFrac  float32
	dragFrac   float32
	disabled   bool
	curOn      bool
	hasPending bool
	pendingVal bool
}

// LiquidGlassSwitch 构建与 Android 端 LiquidGlassSwitch 对齐的液态玻璃开关。
// 支持点击、水平拖动拨动、按压形变拉长（27->34dp）与动态折射（blur=4, height=7, amount=14）。
// ReduceTransparency 下自动退化为高对比度不透明胶囊滑块。
func LiquidGlassSwitch(c *ui.Context, on *bool, opts ...md3e.SwitchOptions) ui.Element {
	if len(opts) > 1 {
		panic("theme: LiquidGlassSwitch takes at most one SwitchOptions")
	}
	if on == nil {
		panic("theme: LiquidGlassSwitch requires a non-nil *bool")
	}
	var o md3e.SwitchOptions
	if len(opts) == 1 {
		o = opts[0]
	}

	th := md3e.CurrentTheme(c)
	cs := th.Colors

	el := ui.SwitchBase(c, on).
		DimDisabled(false).
		FocusRing(false).
		Height(glassSwitchRowH).
		Gap(12).
		AlignItems(ui.Center)
	disabled := o.Disabled || el.IsDisabled()
	el.Disabled(o.Disabled)
	if o.Label != "" {
		el.Label(o.Label)
	}

	st := ui.Local(el, glassSwitchStateKey{}, func() glassSwitchDragState { return glassSwitchDragState{} })
	if st.hasPending {
		st.hasPending = false
		if !disabled && st.pendingVal != *on {
			*on = st.pendingVal
			el.Checked(*on)
			el.SetChanged()
		}
	}
	st.disabled = disabled
	st.curOn = *on

	travel := glassSwitchTrackW - 2*glassSwitchPad - glassSwitchThumbWRest
	if disabled {
		st.pressed = false
		st.dragged = false
	}

	el.HandleInput(func(ev ui.InputEvent) bool {
		if st.disabled {
			return false
		}
		now := time.Now()
		switch ev.Kind {
		case ui.InputPointerDown:
			if ev.Button != 0 {
				return false
			}
			st.pressed = true
			st.dragged = false
			st.pressX = ev.X
			st.lastX = ev.X
			st.lastAt = now
			st.vx = 0
			st.startFrac = boolFloat(st.curOn)
			st.dragFrac = st.startFrac
			return true
		case ui.InputPointerMove:
			if !st.pressed {
				return false
			}
			dxTotal := ev.X - st.pressX
			if !st.dragged && float32(math.Abs(float64(dxTotal))) >= glassSwitchDragSlop {
				st.dragged = true
			}
			dt := float32(now.Sub(st.lastAt).Seconds())
			if dt >= 0.001 && dt < 0.2 {
				instV := (ev.X - st.lastX) / dt
				st.vx = st.vx*0.5 + instV*0.5
			}
			st.lastX = ev.X
			st.lastAt = now
			if st.dragged {
				st.dragFrac = clamp01(st.startFrac + dxTotal/travel)
			}
			return true
		case ui.InputPointerUp:
			if !st.pressed {
				return false
			}
			wasDragged := st.dragged
			st.pressed = false
			st.dragged = false
			if ev.Canceled {
				return false
			}
			next := !st.curOn
			if wasDragged {
				projected := st.dragFrac + (st.vx*glassSwitchFlingSec)/travel
				next = projected >= 0.5
			}
			st.pendingVal = next
			st.hasPending = true
			return true
		}
		return false
	})

	ink := cs.OnSurface
	if disabled {
		ink = cs.OnSurface.Alpha(float32(tokens.DisabledContentOpacity))
	}
	el.TextColor(ink)

	paletteGlass := usesPaletteGlass(th)
	onTrack := cs.Primary
	if th.Dark && !paletteGlass {
		onTrack = ui.Hex("#6366F1")
	}
	offTrack := cs.SurfaceContainerHighest
	if disabled {
		onTrack = cs.OnSurface.Alpha(float32(tokens.DisabledContainerOpacity))
		offTrack = onTrack
	}

	reduceMotion := th.ReduceMotion || c.Preferences().ReduceMotion
	reduceTrans := c.Preferences().ReduceTransparency

	posTarget := boolFloat(*on)
	if st.dragged {
		posTarget = st.dragFrac
	}
	pressTarget := boolFloat(!disabled && (st.pressed || el.Pressed()))

	var pos, pressP, colorP float32
	if reduceMotion {
		pos = el.Jump("sw-pos", posTarget)
		pressP = el.Jump("sw-press", pressTarget)
		colorP = el.Jump("sw-col", posTarget)
	} else {
		posAnim := SpringAnim(460, 0.72)
		if st.dragged {
			posAnim = SpringAnim(12000, 1.0)
		}
		pos = el.AnimateTo("sw-pos", posTarget, posAnim)
		pressP = el.AnimateTo("sw-press", pressTarget, SpringAnim(550, 0.78))
		colorP = el.AnimateTo("sw-col", posTarget, th.Animation(motion.FastEffects))
	}

	pressClamped := clamp01(pressP)
	posClamped := clampRange(pos, -0.05, 1.05)
	trackColor := offTrack.MixOklab(onTrack, clamp01(colorP))

	thumbW := glassSwitchThumbWRest + (glassSwitchThumbWPress-glassSwitchThumbWRest)*pressClamped
	thumbLeft := glassSwitchPad + (glassSwitchTrackW-2*glassSwitchPad-thumbW)*posClamped
	if maxLeft := glassSwitchTrackW - glassSwitchPad - thumbW; thumbLeft < 1.5 {
		thumbLeft = 1.5
	} else if thumbLeft > maxLeft+0.5 {
		thumbLeft = maxLeft + 0.5
	}

	el.Children(func() {
		track := ui.Box(c.Key("glass-switch-track")).
			Size(glassSwitchTrackW, glassSwitchTrackH).
			Shrink(0).
			Radius(glassSwitchTrackH / 2).
			Background(trackColor)

		if !disabled && el.Hovered() && !st.pressed {
			track.Background(trackColor.MixOklab(cs.OnSurface, 0.05))
		}
		track.DrawOver(func(p *ui.Painter, r ui.Rect) {
			if !disabled && el.FocusVisible() {
				rad := glassSwitchTrackH / 2
				p.FocusRing(r, [4]float32{rad, rad, rad, rad})
			}
		})

		track.Children(func() {
			thumb := ui.Box(c.Key("glass-switch-thumb")).
				Absolute().
				Left(thumbLeft).
				Top(glassSwitchPad).
				Size(thumbW, glassSwitchThumbH).
				Radius(glassSwitchThumbH / 2)

			if reduceTrans {
				thumbColor := ui.RGB(255, 255, 255)
				if paletteGlass {
					thumbColor = cs.Outline.MixOklab(cs.OnPrimary, clamp01(colorP))
				}
				if disabled {
					thumbColor = cs.OnSurface.Alpha(float32(tokens.DisabledContentOpacity))
				}
				thumb.Background(thumbColor).
					Shadow(0, 1, 4, 0, ui.RGBA(0, 0, 0, 0.14))
			} else {
				tintAlpha := float32(0.94) - 0.56*pressClamped
				thumbTint := ui.RGB(255, 255, 255).Alpha(tintAlpha)
				if paletteGlass {
					thumbTint = cs.Outline.MixOklab(cs.OnPrimary, clamp01(colorP))
				}
				if disabled {
					thumbTint = cs.OnSurface.Alpha(float32(tokens.DisabledContentOpacity))
				}
				thumb.Material(liquidglass.Glass{
					Shape: liquidglass.Rounded(glassSwitchThumbH / 2),
					Effects: liquidglass.Effects{
						Blur: glassSwitchThumbBlur,
						Lens: liquidglass.Lens{
							Height: glassSwitchLensHeight,
							Amount: glassSwitchLensAmount,
							Depth:  true,
						},
						Color: liquidglass.VibrancyColorMatrix(),
					},
					Surface: thumbTint,
					Shadow: &liquidglass.Shadow{
						Radius:  4,
						OffsetY: 1,
						Color:   ui.RGBA(0, 0, 0, 0.14),
					},
				})
			}

			// 可选微弱勾选/关闭图标
			iconAlpha := clamp01(colorP)
			if o.OnIcon != nil && iconAlpha > 0.05 {
				onIconInk := onTrack
				if disabled {
					onIconInk = cs.Surface
				}
				thumb.Children(func() {
					ui.Box(c).Fill().Padding(6).Draw(func(p *ui.Painter, r ui.Rect) {
						o.OnIcon(p, r, onIconInk.Alpha(iconAlpha*0.85))
					})
				})
			} else if o.OffIcon != nil && iconAlpha < 0.95 {
				offIconInk := cs.OnSurfaceVariant
				if disabled {
					offIconInk = cs.Surface
				}
				thumb.Children(func() {
					ui.Box(c).Fill().Padding(6).Draw(func(p *ui.Painter, r ui.Rect) {
						o.OffIcon(p, r, offIconInk.Alpha((1-iconAlpha)*0.75))
					})
				})
			}
		})

		if o.Label != "" {
			ui.Text(c, o.Label).NoWrap().TextColor(ink).FontSize(14).FontWeight(500)
		}
	})
	return el
}

type glassSegDragState struct {
	pressed    bool
	dragged    bool
	disabled   bool
	pressX     float32
	lastX      float32
	lastAt     time.Time
	vx         float32
	startPos   float32
	dragPos    float32
	pressSlot  int
	curActive  int
	numTabs    int
	pendingIdx int
	hasPending bool
	slotW      float32
}

// GlassSegmentedTabs 构建与 Android 端 GlassSegmentedControl 对齐的液态玻璃分段控件。
// 支持点击、跨段拖动滑动、果冻速率拉伸（JellySpeed=8, JellyStretch=0.25）、边缘弹性（OverDrag=0.35）
// 与色散折射透镜（blur=6, height=12, amount=28, chromaticAberration=true）。
func GlassSegmentedTabs(c *ui.Context, items []md3e.TabItem, opts ...md3e.PillTabsOptions) ui.Element {
	if len(opts) > 1 {
		panic("theme: GlassSegmentedTabs takes at most one PillTabsOptions")
	}
	var o md3e.PillTabsOptions
	if len(opts) == 1 {
		o = opts[0]
	}

	n := len(items)
	track := ui.Row(c).
		Height(glassSegTrackH).
		Padding(glassSegPad).
		Radius(glassSegTrackH / 2).
		AlignItems(ui.Center).
		Role(ui.RoleTabList).
		Focusable()
	if o.Label != "" {
		track.Label(o.Label)
	} else {
		track.Label("Tabs")
	}
	if o.FullWidth {
		track.FillWidth()
	} else {
		track.Shrink(0)
	}
	if o.Disabled {
		track.Disabled(true).DimDisabled(false)
	}
	if n == 0 {
		return track
	}

	selPtr := o.Selected
	if selPtr == nil {
		selPtr = ui.Local(track, glassSegOwnedSelKey{}, func() int { return 0 })
	}
	active := *selPtr
	if active < 0 {
		active = 0
	} else if active >= n {
		active = n - 1
	}

	th := md3e.CurrentTheme(c)
	cs := th.Colors
	reduceMotion := th.ReduceMotion || c.Preferences().ReduceMotion
	reduceTrans := c.Preferences().ReduceTransparency

	st := ui.Local(track, glassSegStateKey{}, func() glassSegDragState {
		return glassSegDragState{slotW: 92}
	})
	if st.hasPending {
		st.hasPending = false
		if st.pendingIdx >= 0 && st.pendingIdx < n && st.pendingIdx != active {
			*selPtr = st.pendingIdx
			active = st.pendingIdx
			track.SetChanged()
			c.AnimationFrame()
			if o.Changed != nil {
				o.Changed(active)
			}
		}
	}

	// 计算均等分段的保守最小宽度，避免文字截断且保持所有分段尺寸完全对称。
	maxLabelPx := float32(64)
	for _, it := range items {
		w := estimateSegItemWidth(it)
		if w > maxLabelPx {
			maxLabelPx = w
		}
	}

	bounds := track.Bounds()
	slotW := st.slotW
	if bounds.W > 2*glassSegPad {
		slotW = (bounds.W - 2*glassSegPad) / float32(n)
	} else if slotW <= 0 || slotW < maxLabelPx {
		slotW = maxLabelPx
	}
	st.slotW = slotW
	st.curActive = active
	st.numTabs = n
	st.disabled = o.Disabled

	if o.Disabled {
		st.pressed = false
		st.dragged = false
	}

	queueSelect := func(next int) {
		if st.numTabs <= 0 {
			return
		}
		if next < 0 {
			next = 0
		} else if next >= st.numTabs {
			next = st.numTabs - 1
		}
		if next != st.curActive {
			st.pendingIdx = next
			st.hasPending = true
		}
	}

	track.HandleInput(func(ev ui.InputEvent) bool {
		if st.disabled || st.numTabs <= 0 {
			return false
		}
		curSlotW := st.slotW
		if curSlotW <= 1 {
			curSlotW = 1
		}
		now := time.Now()
		switch ev.Kind {
		case ui.InputPointerDown:
			if ev.Button != 0 {
				return false
			}
			localX := ev.X - glassSegPad
			slotIdx := int(localX / curSlotW)
			if slotIdx < 0 {
				slotIdx = 0
			} else if slotIdx >= st.numTabs {
				slotIdx = st.numTabs - 1
			}
			st.pressed = true
			st.dragged = false
			st.pressX = ev.X
			st.lastX = ev.X
			st.lastAt = now
			st.vx = 0
			st.pressSlot = slotIdx
			if slotIdx == st.curActive {
				st.startPos = float32(st.curActive)
			} else {
				st.startPos = float32(slotIdx)
			}
			st.dragPos = st.startPos
			return true
		case ui.InputPointerMove:
			if !st.pressed {
				return false
			}
			dxTotal := ev.X - st.pressX
			if !st.dragged && float32(math.Abs(float64(dxTotal))) >= glassSegDragSlop {
				st.dragged = true
			}
			dt := float32(now.Sub(st.lastAt).Seconds())
			if dt >= 0.001 && dt < 0.2 {
				instV := ((ev.X - st.lastX) / curSlotW) / dt
				st.vx = st.vx*0.45 + instV*0.55
			}
			st.lastX = ev.X
			st.lastAt = now
			if st.dragged {
				raw := st.startPos + dxTotal/curSlotW
				st.dragPos = RubberBand(raw, 0, float32(st.numTabs-1), glassSegOverDrag)
			}
			return true
		case ui.InputPointerUp:
			if !st.pressed {
				return false
			}
			wasDragged := st.dragged
			st.pressed = false
			st.dragged = false
			if ev.Canceled {
				return false
			}
			if wasDragged {
				projected := st.dragPos + st.vx*glassSegFlingProjection
				idx := int(math.Round(float64(projected)))
				queueSelect(idx)
			} else {
				localX := ev.X - glassSegPad
				slotIdx := int(localX / curSlotW)
				queueSelect(slotIdx)
			}
			return true
		case ui.InputKeyDown:
			switch ev.Key {
			case ui.KeyLeft:
				if st.curActive > 0 {
					queueSelect(st.curActive - 1)
				}
				return true
			case ui.KeyRight:
				if st.curActive+1 < st.numTabs {
					queueSelect(st.curActive + 1)
				}
				return true
			case ui.KeyHome:
				queueSelect(0)
				return true
			case ui.KeyEnd:
				queueSelect(st.numTabs - 1)
				return true
			}
		}
		return false
	})

	posTarget := float32(active)
	if st.dragged {
		posTarget = st.dragPos
	}
	var pos, lift float32
	if reduceMotion {
		pos = track.Jump("seg-pos", posTarget)
		lift = track.Jump("seg-lift", 0)
	} else {
		anim := SpringAnim(380, 0.66)
		if st.dragged {
			anim = SpringAnim(12000, 1.0)
		}
		pos = track.AnimateTo("seg-pos", posTarget, anim)
		vel := float32(math.Abs(float64(track.Velocity("seg-pos"))))
		lifting := !o.Disabled && (st.pressed || vel > 0.12)
		lift = track.AnimateTo("seg-lift", boolFloat(lifting), SpringAnim(1000, 0.70))
	}

	velSlots := float32(math.Abs(float64(track.Velocity("seg-pos"))))
	speedRatio := clamp01(velSlots / glassSegJellySpeed)
	liftClamped := clamp01(lift)

	overPull := float32(0)
	if pos < 0 {
		overPull = -pos / glassSegOverDrag
	} else if maxIdx := float32(n - 1); pos > maxIdx {
		overPull = (pos - maxIdx) / glassSegOverDrag
	}
	overPull = clamp01(overPull)

	scaleX := 1 + glassSegJellyStretch*speedRatio + 0.04*liftClamped + 0.14*overPull
	scaleY := (1 / (1 + 0.12*speedRatio)) * (1 + 0.05*liftClamped) * (1 - 0.06*overPull)

	// 轨道外观
	trackTint := ui.RGB(255, 255, 255).Alpha(0.52)
	if th.Dark {
		trackTint = ui.Hex("#222836").Alpha(0.48)
	}
	paletteGlass := usesPaletteGlass(th)
	if paletteGlass {
		trackTint = cs.SurfaceContainerHigh.Alpha(.72)
	}
	if reduceTrans {
		track.Background(cs.SurfaceContainerHigh).
			Border(1, cs.OutlineVariant.Alpha(0.45))
	} else {
		track.Material(liquidglass.Glass{
			Shape: liquidglass.Rounded(glassSegTrackH / 2),
			Effects: liquidglass.Effects{
				Blur: glassSegBlur,
				Lens: liquidglass.Lens{
					Height:              glassSegLensHeight,
					Amount:              glassSegLensAmount,
					Depth:               true,
					ChromaticAberration: true,
				},
				Color: liquidglass.VibrancyColorMatrix(),
			},
			Surface: trackTint,
		}).Border(1, cs.OutlineVariant.Alpha(0.32))
	}

	track.DrawOver(func(p *ui.Painter, r ui.Rect) {
		if !o.Disabled && track.FocusVisible() {
			rad := glassSegTrackH / 2
			p.FocusRing(r, [4]float32{rad, rad, rad, rad})
		}
	})

	pillH := glassSegTrackH - 2*glassSegPad
	lensLeft := glassSegPad + pos*slotW
	lensTint := cs.PrimaryContainer.Alpha(0.38)
	if th.Dark {
		lensTint = cs.PrimaryContainer.Alpha(0.34)
	}

	track.Children(func() {
		// 液态玻璃折射滑块透镜：ZIndex(0) 居于轨道之上、清晰文字之下
		lens := ui.Box(c.Key("glass-seg-lens")).
			Absolute().
			Left(lensLeft).
			Top(glassSegPad).
			Size(slotW, pillH).
			Radius(pillH/2).
			TransformOrigin(0.5, 0.5).
			Scale(scaleX, scaleY).
			ZIndex(0)

		if reduceTrans || paletteGlass {
			lensBg := cs.PrimaryContainer
			if paletteGlass {
				lensBg = cs.SecondaryContainer
			}
			if o.Disabled {
				lensBg = cs.OnSurface.Alpha(float32(tokens.DisabledContainerOpacity))
			}
			lens.Background(lensBg)
		} else {
			alphaBoost := float32(1) - 0.18*liftClamped
			lens.Material(liquidglass.Glass{
				Shape: liquidglass.Rounded(pillH / 2),
				Effects: liquidglass.Effects{
					Blur: glassSegBlur,
					Lens: liquidglass.Lens{
						Height:              glassSegLensHeight,
						Amount:              glassSegLensAmount,
						Depth:               true,
						ChromaticAberration: true,
					},
					Color: liquidglass.VibrancyColorMatrix(),
				},
				Surface: lensTint.Alpha(float32(lensTint.A) / 255 * alphaBoost),
			})
		}

		// 各均等分段标签层（不注册独立按键/点击拦截，全部指针与拖拽统一交给轨道容器）
		for i, it := range items {
			selected := i == active
			color := cs.OnSurfaceVariant
			if selected {
				color = cs.Primary
				if th.Dark {
					color = cs.OnPrimaryContainer
				}
				if paletteGlass {
					color = cs.OnSecondaryContainer
				}
			}
			if o.Disabled {
				color = cs.OnSurface.Alpha(float32(tokens.DisabledContentOpacity))
			}

			tabKey := it.Key
			if tabKey == nil {
				tabKey = i
			}
			seg := ui.Row(c.Key(glassSegItemKey{key: tabKey})).
				Height(pillH).
				MinWidth(maxLabelPx).
				Grow(1).
				Basis(0).
				Padding(0, 12, 0, 12).
				Gap(6).
				Justify(ui.Center).
				AlignItems(ui.Center).
				ZIndex(1).
				Role(ui.RoleTab).
				Label(it.Label)
			if selected {
				seg.AccessSelected(true)
			}
			seg.Children(func() {
				if it.Icon != nil {
					iconDraw := it.Icon
					iconColor := color
					ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
						iconDraw(p, r, iconColor)
					})
				}
				weight := 500
				if selected {
					weight = 600
				}
				ui.Text(c, it.Label).NoWrap().FontSize(13).FontWeight(weight).TextColor(color)
			})
		}
	})
	return track
}

func estimateSegItemWidth(it md3e.TabItem) float32 {
	w := float32(24)
	if it.Icon != nil {
		w += 22
	}
	for _, r := range it.Label {
		if r < 128 {
			w += 8
		} else {
			w += 13.5
		}
	}
	if utf8.RuneCountInString(it.Label) <= 2 && it.Icon == nil {
		w += 10
	}
	if w < 56 {
		w = 56
	}
	return w
}
