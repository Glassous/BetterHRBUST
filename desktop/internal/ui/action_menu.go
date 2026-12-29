package ui

import (
	"math"
	"sync"
	"time"

	liquidglass "github.com/Glassous/mygo-liquid-glass"
	"github.com/egoist/mygo/ui"
	"github.com/egoist/mygo/ui/shader"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

// 1:1 复刻 Android 端 GlesCompose 的 LiquidGlassActionMenu：
// - ActionMenuMotion（450ms 打开 / 500ms 收起 FlClash 液滴弹簧、圆角延迟 70ms、下沉/上提脉冲、平滑融颈）
// - ActionMenuLens（GPU Kage 片元着色器实时计算 plate+drop 的平滑并集 SDF 与法线折射透镜）
// - ActionMenuShape（ReduceTransparency 下的 192 射线轮廓路径回退）

const (
	actionMenuOpenMillis  float32 = 450
	actionMenuCloseMillis float32 = 500
)

type menuVec2 struct{ X, Y float32 }

func (v menuVec2) add(o menuVec2) menuVec2 { return menuVec2{v.X + o.X, v.Y + o.Y} }
func (v menuVec2) sub(o menuVec2) menuVec2 { return menuVec2{v.X - o.X, v.Y - o.Y} }
func (v menuVec2) mul(s float32) menuVec2  { return menuVec2{v.X * s, v.Y * s} }
func (v menuVec2) dist() float32           { return float32(math.Hypot(float64(v.X), float64(v.Y))) }

type menuRect struct{ Left, Top, Right, Bottom float32 }

func menuRectCentered(c menuVec2, w, h float32) menuRect {
	return menuRect{c.X - w/2, c.Y - h/2, c.X + w/2, c.Y + h/2}
}

func (r menuRect) width() float32   { return r.Right - r.Left }
func (r menuRect) height() float32  { return r.Bottom - r.Top }
func (r menuRect) minDim() float32  { return min(r.width(), r.height()) }
func (r menuRect) maxDim() float32  { return max(r.width(), r.height()) }
func (r menuRect) center() menuVec2 { return menuVec2{(r.Left + r.Right) / 2, (r.Top + r.Bottom) / 2} }
func (r menuRect) inflate(d float32) menuRect {
	return menuRect{r.Left - d, r.Top - d, r.Right + d, r.Bottom + d}
}
func (r menuRect) deflate(d float32) menuRect {
	return menuRect{r.Left + d, r.Top + d, r.Right - d, r.Bottom - d}
}
func (r menuRect) translate(d menuVec2) menuRect {
	return menuRect{r.Left + d.X, r.Top + d.Y, r.Right + d.X, r.Bottom + d.Y}
}
func (r menuRect) intersect(o menuRect) menuRect {
	return menuRect{max(r.Left, o.Left), max(r.Top, o.Top), min(r.Right, o.Right), min(r.Bottom, o.Bottom)}
}

func (r menuRect) distance(pt menuVec2, rad float32) float32 {
	c := r.center()
	x := abs32(pt.X-c.X) - r.width()/2 + rad
	y := abs32(pt.Y-c.Y) - r.height()/2 + rad
	if x <= 0 || y <= 0 {
		return max(x, y) - rad
	}
	return float32(math.Hypot(float64(x), float64(y))) - rad
}

func lerpRect(a, b menuRect, t float32) menuRect {
	return menuRect{
		Left:   lerp32(a.Left, b.Left, t),
		Top:    lerp32(a.Top, b.Top, t),
		Right:  lerp32(a.Right, b.Right, t),
		Bottom: lerp32(a.Bottom, b.Bottom, t),
	}
}

func lerp32(a, b, t float32) float32 { return a + (b-a)*t }

func abs32(v float32) float32 {
	if v < 0 {
		return -v
	}
	return v
}

func smoothFadeOut(value, start, end float32) float32 {
	t := clampF32((value-start)/(end-start), 0, 1)
	return 1 - t*t*(3-2*t)
}

func springResponse(t, omega, damping float32) float32 {
	tf, wf, df := float64(t), float64(omega), float64(damping)
	decay := df * wf
	freq := wf * math.Sqrt(1-df*df)
	return float32(1 - math.Exp(-decay*tf)*(math.Cos(freq*tf)+(decay/freq)*math.Sin(freq*tf)))
}

func springPulse(t, peak, power float32) float32 {
	if t <= 0 {
		return 0
	}
	x := float64(t / peak)
	return float32(math.Pow(x*math.Exp(1-x), float64(power)))
}

type actionMenuFrame struct {
	plate   menuRect
	radius  float32
	drop    menuRect
	blend   float32
	tint    float32
	content float32
	glyphs  float32
	blur    float32
}

func (f actionMenuFrame) connected() actionMenuFrame {
	r := min(f.radius, f.plate.minDim()/2)
	core := f.plate.deflate(r)
	center := f.drop.center()
	nearest := menuVec2{
		X: clampF32(center.X, core.Left, max(core.Left, core.Right)),
		Y: clampF32(center.Y, core.Top, max(core.Top, core.Bottom)),
	}
	delta := nearest.sub(center)
	length := delta.dist()
	reach := r + f.drop.minDim()*0.45
	if length <= reach || length <= 1e-4 {
		return f
	}
	f.drop = f.drop.translate(delta.mul(1 - reach/length))
	return f
}

func (f actionMenuFrame) distance(pt menuVec2) float32 {
	a := f.plate.distance(pt, f.radius)
	b := f.drop.distance(pt, f.drop.minDim()/2)
	if f.blend <= 0 {
		return min(a, b)
	}
	h := f.blend - abs32(a-b)
	if h > 0 {
		return min(a, b) - h*h/(4*f.blend)
	}
	return min(a, b)
}

func (f actionMenuFrame) containsDrop() bool {
	return f.plate.distance(f.drop.center(), f.radius)+f.drop.width()/2+f.drop.height()/2+f.blend <= 0
}

type actionMenuMotion struct {
	capsuleW, capsuleH float32
	cardW, cardH       float32
	corner, gap        float32
	origin             menuRect
	destination        menuVec2
	extraW, extraH     float32
	seed               float32
	sunk               menuVec2
	closed             actionMenuFrame
	opened             actionMenuFrame
}

func newActionMenuMotion(capsuleW, capsuleH, cardW, cardH, corner, gap float32) actionMenuMotion {
	origin := menuRectCentered(menuVec2{}, capsuleW, capsuleH)
	dest := menuVec2{(capsuleW - cardW) / 2, gap + (cardH-capsuleH)/2}
	minCap := min(capsuleW, capsuleH)
	maxCap := max(capsuleW, capsuleH)
	extraW, extraH := capsuleW-minCap, capsuleH-minCap
	seed := minCap * 0.41
	inset := maxCap/8 + 36
	sunk := dest
	if min(cardW, cardH) > 2*inset {
		sunk = menuVec2{
			X: clampF32(dest.X*0.25, dest.X-cardW/2+inset, dest.X+cardW/2-inset),
			Y: clampF32(dest.Y*0.25, dest.Y-cardH/2+inset, dest.Y+cardH/2-inset),
		}
	}
	closed := actionMenuFrame{
		plate:   menuRectCentered(menuVec2{}, seed+extraW, seed+extraH),
		radius:  seed / 2,
		drop:    origin,
		blend:   0,
		tint:    0,
		content: 0,
		glyphs:  1,
		blur:    4,
	}
	opened := actionMenuFrame{
		plate:   menuRectCentered(dest, cardW, cardH),
		radius:  corner,
		drop:    menuRectCentered(sunk, capsuleW*0.25, capsuleH*0.25),
		blend:   0,
		tint:    1,
		content: 1,
		glyphs:  0,
		blur:    0,
	}
	return actionMenuMotion{
		capsuleW: capsuleW, capsuleH: capsuleH,
		cardW: cardW, cardH: cardH,
		corner: corner, gap: gap,
		origin: origin, destination: dest,
		extraW: extraW, extraH: extraH,
		seed: seed, sunk: sunk,
		closed: closed, opened: opened,
	}
}

func (m actionMenuMotion) open(ms float32, from actionMenuFrame) actionMenuFrame {
	if ms <= 0 {
		return from
	}
	if ms >= actionMenuOpenMillis {
		return m.opened
	}
	t := ms / 1000
	p := springResponse(t, 20, 0.754)
	a := clampF32(p, 0, 1)
	scale := lerp32(m.seed/m.cardW, 1, p)
	height := lerp32(m.cardW, m.cardH, p)
	y := m.destination.Y
	dip := (23*clampF32(y/30, -1, 1) + 0.124*y) * springPulse(t, 0.098, 3.3)
	radius := m.corner + m.cardW*0.48*(1-springResponse(max(0, t-0.07), 18, 0.75))
	plate := menuRectCentered(
		m.destination.mul(p).add(menuVec2{0, dip}),
		m.cardW*scale+m.extraW*(1-a),
		height*scale+m.extraH*(1-a),
	)
	drop := menuRectCentered(m.sunk.mul(p), m.capsuleW*(1-0.75*p), m.capsuleH*(1-0.75*p))
	mix := a
	if from == m.closed {
		mix = 1
	}
	blend := 28 * min(1, ms/50) * smoothFadeOut(a, 0.72, 1)
	return actionMenuFrame{
		plate:   lerpRect(from.plate, plate, mix),
		radius:  lerp32(from.radius, min(height/2, radius)*scale, mix),
		drop:    lerpRect(from.drop, drop, mix),
		blend:   lerp32(from.blend, blend, mix),
		tint:    lerp32(from.tint, 1, a),
		content: lerp32(from.content, 1, a),
		glyphs:  from.glyphs * smoothFadeOut(a, 0, 0.25),
		blur:    from.blur*(1-a) + 1.9*springPulse(t, 0.069, 2.1),
	}.connected()
}

func (m actionMenuMotion) close(ms float32, from actionMenuFrame) actionMenuFrame {
	if ms <= 0 {
		return from
	}
	if ms >= actionMenuCloseMillis || from == m.closed {
		return m.closed
	}
	t := ms / 1000
	ring := smoothFadeOut(ms, 400, 500)
	p := 1 + (springResponse(t, 12.83, 0.8)-1)*ring
	a := clampF32(p, 0, 1)
	plate := from.plate
	y := plate.center().Y
	dip := clampF32(0.21*y, -22, 22) * springPulse(t, 0.072, 2.4) * ring
	lift := clampF32(0.25*y, -19, 19) * springPulse(t, 0.176, 4.9) * ring
	scale := lerp32(1, m.seed/max(1, plate.maxDim()), p)
	sizeW := plate.width()*scale + m.extraW*a
	sizeH := lerp32(plate.height(), plate.width(), p)*scale + m.extraH*a
	fade := smoothFadeOut(ms, 0, 100)
	return actionMenuFrame{
		plate:   menuRectCentered(plate.center().mul(1-p).add(menuVec2{0, dip}), sizeW, sizeH),
		radius:  lerp32(from.radius, plate.width()/2, p) * scale,
		drop:    lerpRect(from.drop, m.origin, p).translate(menuVec2{0, -lift}),
		blend:   lerp32(from.blend, 28, min(1, ms/50)) * smoothFadeOut(ms, 300, 450),
		tint:    from.tint * (1 - a),
		content: from.content * fade,
		glyphs:  lerp32(from.glyphs, 1, 1-smoothFadeOut(a, 0.47, 1)),
		blur:    lerp32(4, from.blur, fade),
	}.connected()
}

// 192 射线轮廓缓存，用于 ReduceTransparency 回退与轮廓描边。
var actionMenuRays = func() [192]menuVec2 {
	var rays [192]menuVec2
	for i := range 192 {
		ang := 2 * math.Pi * float64(i) / 192
		rays[i] = menuVec2{float32(math.Cos(ang)), float32(math.Sin(ang))}
	}
	return rays
}()

func buildActionMenuContour(frame actionMenuFrame, bounds menuRect, originX, originY float32) ui.Path {
	var path ui.Path
	center := frame.plate.intersect(frame.drop).center()
	extent := bounds.width() + bounds.height()
	for i, ray := range actionMenuRays {
		lo, hi := float32(0), extent
		for range 14 {
			mid := (lo + hi) / 2
			if frame.distance(center.add(ray.mul(mid))) <= 0 {
				lo = mid
			} else {
				hi = mid
			}
		}
		pt := center.add(ray.mul(lo))
		px := originX + (pt.X - bounds.Left)
		py := originY + (pt.Y - bounds.Top)
		if i == 0 {
			path.MoveTo(px, py)
		} else {
			path.LineTo(px, py)
		}
	}
	path.Close()
	return path
}

// Kage GPU 着色器：1:1 复刻 ActionMenuLens.kt 的平滑并集 SDF、法线折射透镜、背景模糊采样与玻璃边缘高光。
const actionMenuLensShaderSrc = `package main

var Plate vec4
var Drop vec4
var Radii vec2
var BlendWidth float
var LensParams vec2
var ColorMatrix [20]float
var Surface vec4
var RimColor vec4

func edgeInfo(p vec2, box vec4, r float) vec3 {
	local := p - box.xy
	q := vec2(abs(local.x)-box.z, abs(local.y)-box.w)
	mx := max(q.x+r, 0.0)
	my := max(q.y+r, 0.0)
	sd := sqrt(mx*mx+my*my) + min(max(q.x, q.y)+r, 0.0) - r
	gradR := min(1.5*r, min(box.z, box.w))
	nx := max(q.x+gradR, 0.0)
	ny := max(q.y+gradR, 0.0)
	nLen := sqrt(nx*nx + ny*ny)
	if nLen < 0.001 {
		if q.x >= q.y {
			nx, ny, nLen = 1.0, 0.0, 1.0
		} else {
			nx, ny, nLen = 0.0, 1.0, 1.0
		}
	}
	sx := 1.0
	if local.x < 0.0 {
		sx = -1.0
	}
	sy := 1.0
	if local.y < 0.0 {
		sy = -1.0
	}
	return vec3(sd, sx*nx/nLen, sy*ny/nLen)
}

func applyColorMatrix(c vec4) vec4 {
	var s vec3
	if c.a > 0.0 {
		s = c.rgb / c.a
	}
	r := ColorMatrix[0]*s.x + ColorMatrix[1]*s.y + ColorMatrix[2]*s.z + ColorMatrix[3]*c.a + ColorMatrix[4]
	g := ColorMatrix[5]*s.x + ColorMatrix[6]*s.y + ColorMatrix[7]*s.z + ColorMatrix[8]*c.a + ColorMatrix[9]
	b := ColorMatrix[10]*s.x + ColorMatrix[11]*s.y + ColorMatrix[12]*s.z + ColorMatrix[13]*c.a + ColorMatrix[14]
	a := ColorMatrix[15]*s.x + ColorMatrix[16]*s.y + ColorMatrix[17]*s.z + ColorMatrix[18]*c.a + ColorMatrix[19]
	return vec4(clamp(r, 0.0, 1.0), clamp(g, 0.0, 1.0), clamp(b, 0.0, 1.0), clamp(a, 0.0, 1.0))
}

func over(c vec4, top vec4) vec4 {
	a := top.a + c.a*(1.0-top.a)
	if a <= 0.0 {
		return vec4(0.0, 0.0, 0.0, 0.0)
	}
	rgb := (top.rgb*top.a + c.rgb*c.a*(1.0-top.a)) / a
	return vec4(rgb.x, rgb.y, rgb.z, a)
}

func Fragment(dst vec4, pos vec2) vec4 {
	a := edgeInfo(pos, Plate, Radii.x)
	b := edgeInfo(pos, Drop, Radii.y)
	k := max(BlendWidth, 0.001)
	w := clamp(0.5+(a.x-b.x)/(2.0*k), 0.0, 1.0)
	sd := mix(a.x, b.x, w) - k*w*(1.0-w)

	cov := clamp(0.5-sd*pixelScale(), 0.0, 1.0)
	if cov <= 0.0 {
		return vec4(0.0, 0.0, 0.0, 0.0)
	}

	n := mix(a.yz, b.yz, w)
	nLen := max(length(n), 0.001)
	nUnit := n / nLen

	samplePos := pos
	if LensParams.x > 0.0 && LensParams.y > 0.0 && sd > -LensParams.x {
		t := clamp(1.0+sd/LensParams.x, 0.0, 1.0)
		shift := LensParams.y * (1.0 - sqrt(max(1.0-t*t, 0.0)))
		samplePos = pos - nUnit*shift
	}

	sampled := backdropSample(samplePos)
	c := applyColorMatrix(sampled)
	if Surface.a > 0.0 {
		c = over(c, Surface)
	}

	// 柔和斜向液态玻璃高光描边，沿融合液滴颈部连续过渡
	rimW := max(1.0, 1.0/pixelScale())
	rim := 1.0 - smoothstep(0.0, rimW*1.6, max(-sd, 0.0))
	lightDir := vec2(0.707, 0.707)
	intensity := 0.35 + 0.65*abs(dot(nUnit, lightDir))
	c.rgb += RimColor.rgb * RimColor.a * rim * intensity

	outA := clamp(c.a, 0.0, 1.0) * cov
	return vec4(c.rgb*outA, outA)
}
`

type actionMenuShaderProg struct {
	once                                                 sync.Once
	sh                                                   *shader.Shader
	plate, drop, radii, blend, lens, cm, surface, rimCol shader.Uniform
}

func (p *actionMenuShaderProg) get() *actionMenuShaderProg {
	p.once.Do(func() {
		p.sh = shader.MustCompile(actionMenuLensShaderSrc)
		p.plate = p.sh.Uniform("Plate")
		p.drop = p.sh.Uniform("Drop")
		p.radii = p.sh.Uniform("Radii")
		p.blend = p.sh.Uniform("BlendWidth")
		p.lens = p.sh.Uniform("LensParams")
		p.cm = p.sh.Uniform("ColorMatrix")
		p.surface = p.sh.Uniform("Surface")
		p.rimCol = p.sh.Uniform("RimColor")
	})
	return p
}

var actionMenuProg actionMenuShaderProg

type actionMenuGlassMaterial struct {
	frame      actionMenuFrame
	bounds     menuRect
	blur       float32
	refraction float32
	surface    ui.Color
	rimColor   ui.Color
	opaqueBg   ui.Color
	opaqueLine ui.Color
}

func (m actionMenuGlassMaterial) PaintMaterial(p *ui.Painter, box ui.Rect, _ [4]float32) {
	if box.W <= 0 || box.H <= 0 {
		return
	}
	if p.Preferences().ReduceTransparency {
		path := buildActionMenuContour(m.frame, m.bounds, box.X, box.Y)
		p.FillPath(&path, m.opaqueBg)
		p.StrokePath(&path, 1, m.opaqueLine)
		return
	}
	if !p.Accelerated() {
		path := buildActionMenuContour(m.frame, m.bounds, box.X, box.Y)
		p.FillPath(&path, m.surface)
		p.StrokePath(&path, 1, m.rimColor)
		return
	}
	prog := actionMenuProg.get()
	v := prog.sh.NewValues()
	pc := m.frame.plate.center()
	dc := m.frame.drop.center()
	v.Floats(prog.plate, pc.X-m.bounds.Left, pc.Y-m.bounds.Top, m.frame.plate.width()/2, m.frame.plate.height()/2)
	v.Floats(prog.drop, dc.X-m.bounds.Left, dc.Y-m.bounds.Top, m.frame.drop.width()/2, m.frame.drop.height()/2)
	v.Vec2(prog.radii, m.frame.radius, m.frame.drop.minDim()/2)
	v.Float(prog.blend, m.frame.blend)
	v.Vec2(prog.lens, 16, m.refraction)
	cm := liquidglass.VibrancyColorMatrix()
	v.Floats(prog.cm, cm[:]...)
	v.Color(prog.surface, m.surface)
	v.Color(prog.rimCol, m.rimColor)

	prog.sh.Draw(p, box, shader.Options{
		Values:       v,
		BackdropBlur: max(m.blur, 0),
	})
}

// actionMenuItem 描述液态玻璃呼出菜单中的一行（普通动作或带开关的行）。
type actionMenuItem struct {
	Key      string
	Label    string
	IsToggle bool
	Checked  *bool
	OnToggle func(bool)
	OnClick  func()
}

type actionMenuLocalKey struct{}

type actionMenuAnimState struct {
	initialized bool
	lastOpen    bool
	animating   bool
	opening     bool
	startedAt   time.Time
	from        actionMenuFrame
	current     actionMenuFrame
	lastCardH   float32
	retained    []actionMenuItem
}

// buildLiquidGlassActionMenu 在右上角渲染与 Android GlesCompose 1:1 对齐的液滴呼出菜单。
func buildLiquidGlassActionMenu(
	c *ui.Context,
	th *md3e.Theme,
	key string,
	open bool,
	topOffset, rightOffset float32,
	capsuleW, capsuleH float32,
	items []actionMenuItem,
	onDismiss func(),
	triggerContent func(glyphAlpha float32),
) {
	cs := th.Colors
	reduceMotion := th.ReduceMotion || c.Preferences().ReduceMotion
	reduceTrans := c.Preferences().ReduceTransparency

	const (
		rowHeight   float32 = 52
		menuWidth   float32 = 216
		menuInset   float32 = 22
		menuVertPad float32 = 6
		menuCorner  float32 = 28
		menuGap     float32 = 6
		switchGap   float32 = 18
	)

	host := ui.Box(c.Key(key + "-host")).Absolute().Top(0).Left(0).Right(0).Bottom(0).ZIndex(55).IgnoreInput(true)
	st := ui.Local(host, actionMenuLocalKey{}, func() actionMenuAnimState { return actionMenuAnimState{} })

	if open || len(st.retained) == 0 {
		st.retained = items
	}
	displayItems := st.retained
	if open {
		displayItems = items
	}
	targetMenuHeight := rowHeight*float32(len(displayItems)) + menuVertPad*2
	if targetMenuHeight < capsuleH {
		targetMenuHeight = capsuleH
	}

	motion := newActionMenuMotion(capsuleW, capsuleH, menuWidth, targetMenuHeight, menuCorner, menuGap)
	now := c.Now()

	if !st.initialized {
		st.initialized = true
		st.lastOpen = open
		st.lastCardH = targetMenuHeight
		if open {
			st.current = motion.opened
		} else {
			st.current = motion.closed
		}
	} else {
		if open != st.lastOpen {
			st.lastOpen = open
			if reduceMotion {
				st.animating = false
				if open {
					st.current = motion.opened
				} else {
					st.current = motion.closed
				}
			} else {
				st.from = st.current
				st.opening = open
				st.startedAt = now
				st.animating = true
			}
		} else if st.lastCardH != targetMenuHeight && !st.animating {
			st.lastCardH = targetMenuHeight
			if open {
				st.current = motion.opened
			} else {
				st.current = motion.closed
			}
		}

		if st.animating {
			elapsedMs := float32(now.Sub(st.startedAt).Seconds() * 1000)
			if st.opening {
				st.current = motion.open(elapsedMs, st.from)
				if elapsedMs >= actionMenuOpenMillis {
					st.current = motion.opened
					st.animating = false
				} else {
					c.AnimationFrame()
				}
			} else {
				st.current = motion.close(elapsedMs, st.from)
				if elapsedMs >= actionMenuCloseMillis {
					st.current = motion.closed
					st.animating = false
				} else {
					c.AnimationFrame()
				}
			}
		}
	}

	frame := st.current
	closed := !st.animating && !open && frame == motion.closed
	plateOnly := (!st.animating && open && frame == motion.opened) || frame.containsDrop()

	var bounds menuRect
	switch {
	case closed:
		bounds = frame.drop
	case plateOnly:
		bounds = frame.plate
	default:
		bounds = menuRect{
			Left:   min(frame.plate.Left, frame.drop.Left),
			Top:    min(frame.plate.Top, frame.drop.Top),
			Right:  max(frame.plate.Right, frame.drop.Right),
			Bottom: max(frame.plate.Bottom, frame.drop.Bottom),
		}.inflate(frame.blend / 4)
	}

	// 点击菜单外任意区域收起
	if open || !closed {
		scrim := ui.ButtonBase(c.Key(key + "-scrim")).
			Absolute().Left(0).Top(0).Right(0).Bottom(0).
			FocusRing(false).
			Background(ui.RGBA(0, 0, 0, 0)).
			ZIndex(56).
			Label("关闭更多选项")
		if scrim.Clicked() && onDismiss != nil {
			onDismiss()
		}
	}

	expandedTint := cs.SurfaceContainerLowest.Alpha(0.82)
	if th.Dark {
		expandedTint = cs.SurfaceContainerHigh.Alpha(0.76)
	}
	menuTint := theme.LerpColor(dashboardDockTint(th), expandedTint, clampF32(frame.tint, 0, 1))
	menuBlur := 4 + 18*clampF32(frame.tint, 0, 1)
	menuRefraction := 32 - 14*clampF32(frame.tint, 0, 1)
	rimCol := ui.RGB(255, 255, 255).Alpha(0.42)
	if th.Dark {
		rimCol = ui.RGB(255, 255, 255).Alpha(0.24)
	}

	// 容器定位与 Android 对齐：以收起态胶囊中心为参考原点
	boxRight := rightOffset + capsuleW/2 - bounds.Right
	boxTop := topOffset + capsuleH/2 + bounds.Top
	boxW := max(float32(1), bounds.width())
	boxH := max(float32(1), bounds.height())

	shell := ui.Box(c.Key(key+"-shell")).
		Absolute().
		Top(boxTop).
		Right(boxRight).
		Size(boxW, boxH).
		ZIndex(60)

	// The drop already describes the closed capsule. Keeping the same shader
	// active prepares the morph pipeline before the first press.
	if closed && reduceTrans {
		shell.Background(cs.SurfaceContainerHigh).Border(1, cs.OutlineVariant.Alpha(0.5))
	} else if !closed && plateOnly {
		r := clampF32(frame.radius, 0, min(boxW, boxH)/2)
		if reduceTrans {
			shell.Radius(r).Background(cs.SurfaceContainerHigh).Border(1, cs.OutlineVariant.Alpha(0.5)).Clip()
		} else {
			shell.Radius(r).Material(liquidglass.Glass{
				Shape: liquidglass.Rounded(r),
				Effects: liquidglass.Effects{
					Blur: menuBlur,
					Lens: liquidglass.Lens{
						Height: 16,
						Amount: menuRefraction,
					},
					Color: liquidglass.VibrancyColorMatrix(),
				},
				Surface: menuTint,
			}).Clip()
		}
	} else {
		shell.Material(actionMenuGlassMaterial{
			frame:      frame,
			bounds:     bounds,
			blur:       menuBlur,
			refraction: menuRefraction,
			surface:    menuTint,
			rimColor:   rimCol,
			opaqueBg:   cs.SurfaceContainerHigh,
			opaqueLine: cs.OutlineVariant.Alpha(0.5),
		})
	}

	// 收起态轻按缩放回弹（0.968）
	if closed {
		shell.Radius(capsuleH / 2).Clip()
	}
	if closed && shell.Pressed() {
		shell.Scale(0.968, 0.968).TransformOrigin(0.5, 0.5)
	}

	shell.Children(func() {
		// 1. 收起态图标层（跟随 drop 缩放并淡出）
		if frame.glyphs <= 0.01 {
			// Keep the original trigger geometry available to accessibility and
			// guide anchors without intercepting clicks on the expanded rows.
			ui.Box(c.Key(key+"-glyphs")).Absolute().
				Left(-bounds.Left-capsuleW/2).Top(-bounds.Top-capsuleH/2).
				Size(capsuleW, capsuleH).IgnoreInput(true).
				Children(func() { triggerContent(0) })
		} else {
			dc := frame.drop.center()
			gx := (dc.X - bounds.Left) - capsuleW/2
			gy := (dc.Y - bounds.Top) - capsuleH/2
			sx := clampF32(frame.drop.width()/capsuleW, 0.1, 2)
			sy := clampF32(frame.drop.height()/capsuleH, 0.1, 2)
			glyphWrap := ui.Box(c.Key(key+"-glyphs")).
				Absolute().
				Left(gx).
				Top(gy).
				Size(capsuleW, capsuleH).
				Opacity(clampF32(frame.glyphs, 0, 1)).
				Scale(sx, sy).
				TransformOrigin(0.5, 0.5).
				ZIndex(2)
			if !closed {
				glyphWrap.IgnoreInput(true)
			}
			glyphWrap.Children(func() {
				triggerContent(clampF32(frame.glyphs, 0, 1))
			})
		}

		// 2. 展开态菜单行层（跟随 plate 缩放、高斯模糊并淡入；所有行统一居左对齐）
		if frame.content > 0.01 && len(displayItems) > 0 {
			pc := frame.plate.center()
			cx := (pc.X - bounds.Left) - menuWidth/2
			cy := (pc.Y - bounds.Top) - targetMenuHeight/2
			sScale := clampF32(frame.plate.width()/menuWidth, 0.1, 2)
			interactive := open && frame.content >= 0.6

			col := ui.Column(c.Key(key+"-rows")).
				Absolute().
				Left(cx).
				Top(cy).
				Size(menuWidth, targetMenuHeight).
				Padding(menuVertPad, 0, menuVertPad, 0).
				Opacity(clampF32(frame.content, 0, 1)).
				Scale(sScale, sScale).
				TransformOrigin(0.5, 0.5).
				ZIndex(1)
			if frame.blur > 0.1 && !reduceMotion {
				col.Blur(frame.blur)
			}
			if !interactive {
				col.IgnoreInput(true)
			}
			col.Children(func() {
				for _, it := range displayItems {
					item := it
					row := ui.ButtonBase(c.Key(item.Key)).
						FillWidth().
						Height(rowHeight).
						Padding(0, menuInset, 0, menuInset).
						FocusRing(false).
						Disabled(!interactive).
						DimDisabled(false).
						Role(ui.RoleButton).
						Label(item.Label)
					if row.Hovered() && interactive {
						row.Background(cs.OnSurface.Alpha(0.06))
					}
					row.Children(func() {
						ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(switchGap).Children(func() {
							ui.Box(c).Grow(1).MinWidth(0).Children(func() {
								md3e.TextWith(c, item.Label, md3e.TextOptions{
									Role:     tokens.BodyLarge,
									Color:    cs.OnSurface,
									MaxLines: 1,
								})
							})
							if item.IsToggle && item.Checked != nil {
								prev := *item.Checked
								theme.LiquidGlassSwitch(c.Key(item.Key+"-switch"), item.Checked)
								if *item.Checked != prev && item.OnToggle != nil {
									item.OnToggle(*item.Checked)
								}
							}
						})
					})
					if row.Clicked() && interactive {
						if item.IsToggle && item.Checked != nil {
							*item.Checked = !*item.Checked
							if item.OnToggle != nil {
								item.OnToggle(*item.Checked)
							}
						} else if item.OnClick != nil {
							item.OnClick()
						}
					}
				}
			})
		}
	})
}
