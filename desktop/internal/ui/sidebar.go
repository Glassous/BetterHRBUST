package ui

import (
	"fmt"
	"math"
	"runtime"
	"strings"
	"time"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

// 手写侧栏：动画参数与 web AppSidebar.vue 完全一致——
// 宽 76↔272px、300ms cubic-bezier(0.2,0,0,1)；图标折叠 scale-125↔展开 scale-100；
// 文字始终布局只淡入淡出；分组标题高 24↔0；nav 内边距 12↔14。

type sidebarNavItem struct {
	id     string
	label  string
	icon   md3e.IconDraw
	bitmap func() *ui.Bitmap
}

type sidebarNavGroup struct {
	label string
	items []sidebarNavItem
}

var sidebarNavGroups = []sidebarNavGroup{
	{label: "常用", items: []sidebarNavItem{
		{id: "dashboard", label: "概览", icon: symbols.Dashboard.Draw},
		{id: "timetable", label: "课程表", icon: symbols.CalendarToday.Draw},
		{id: "academic", label: "学业中心", icon: symbols.Analytics.Draw},
		{id: "exams", label: "考试日程", icon: symbols.Schedule.Draw},
	}},
	{label: "教务", items: []sidebarNavItem{
		{id: "elective", label: "选课中心", icon: symbols.Checklist.Draw},
		{id: "plan", label: "培养方案", icon: symbols.Checklist.Draw},
		{id: "courses", label: "我的课程", icon: symbols.Bookmark.Draw},
		{id: "portal", label: "教务门户", icon: symbols.Public.Draw},
		{id: "notices", label: "公告校历", icon: symbols.Notifications.Draw},
	}},
	{label: "教务工具", items: []sidebarNavItem{
		{id: "classrooms", label: "空教室查询", icon: symbols.Explore.Draw},
		{id: "evaluation", label: "教学评教", icon: symbols.Star.Draw},
		{id: "process", label: "教学进程", icon: symbols.Schedule.Draw},
		{id: "resources", label: "资料查找", icon: symbols.Search.Draw},
		{id: "campus_sites", label: "校园服务", icon: symbols.Public.Draw},
		{id: "source_site", label: "教务源站", icon: symbols.OpenInNew.Draw},
		{id: "nekohub", label: "NekoHub", icon: symbols.Verified.Draw, bitmap: assets.NekoHubBitmap},
	}},
	{label: "个人", items: []sidebarNavItem{
		{id: "profile", label: "学籍档案", icon: symbols.AccountCircle.Draw},
		{id: "settings", label: "设置", icon: symbols.Settings.Draw},
	}},
}

const (
	sidebarCollapsedWidth   float32 = 76
	sidebarExpandedWidth    float32 = 272
	sidebarHeaderHeight     float32 = 72
	sidebarFooterHeight     float32 = 80
	sidebarItemHeight       float32 = 48
	sidebarDragSlop         float32 = 5
	sidebarVertOverDrag     float32 = 0.15
	sidebarVertJellySpeed   float32 = 8
	sidebarVertJellyStretch float32 = 0.14
	sidebarLensMagnify      float32 = 0.12
	sidebarCollapseFlingSec float32 = 0.06
)

var sidebarEase = ui.CubicBezier(0.2, 0, 0, 1)

type sidebarDragAxis uint8

const (
	sidebarDragNone sidebarDragAxis = iota
	sidebarDragVert
	sidebarDragHoriz
)

type sidebarDragKey struct{}

type sidebarDragState struct {
	pressing         bool
	dragAxis         sidebarDragAxis
	pressX           float32
	pressY           float32
	lastX            float32
	lastY            float32
	lastAt           time.Time
	vx               float32
	vySlots          float32
	pressSlot        int
	startPos         float32
	dragPos          float32
	startExpand      float32
	dragExpand       float32
	curT             float32
	curActive        int
	numItems         int
	tops             [18]float32
	pendingNav       string
	hasPendingNav    bool
	pendingExpand    bool
	hasPendingExpand bool
}

func navItemCount() int {
	n := 0
	for _, g := range sidebarNavGroups {
		n += len(g.items)
	}
	return n
}

func navItemAt(idx int) (sidebarNavItem, bool) {
	i := 0
	for _, g := range sidebarNavGroups {
		for _, it := range g.items {
			if i == idx {
				return it, true
			}
			i++
		}
	}
	return sidebarNavItem{}, false
}

func floatIndexToNavY(tops []float32, pos float32) float32 {
	if len(tops) == 0 {
		return 0
	}
	if pos <= 0 {
		return tops[0] + pos*sidebarItemHeight
	}
	last := len(tops) - 1
	if int(pos) >= last {
		return tops[last] + (pos-float32(last))*sidebarItemHeight
	}
	lo := int(pos)
	frac := pos - float32(lo)
	return tops[lo]*(1-frac) + tops[lo+1]*frac
}

func navYToFloatIndex(tops []float32, y float32) float32 {
	if len(tops) == 0 {
		return 0
	}
	if y <= tops[0] {
		return (y - tops[0]) / sidebarItemHeight
	}
	last := len(tops) - 1
	if y >= tops[last] {
		return float32(last) + (y-tops[last])/sidebarItemHeight
	}
	for i := 0; i < last; i++ {
		if y >= tops[i] && y <= tops[i+1] {
			span := tops[i+1] - tops[i]
			if span <= 0 {
				return float32(i)
			}
			return float32(i) + (y-tops[i])/span
		}
	}
	return float32(last)
}

func hitTestSidebarItem(tops []float32, localY float32) int {
	for i, top := range tops {
		if localY >= top && localY < top+sidebarItemHeight {
			return i
		}
	}
	return -1
}

func clamp01F(v float32) float32 {
	if v < 0 {
		return 0
	}
	if v > 1 {
		return 1
	}
	return v
}

// 每个导航项在导航内容列中的 y (相对底部的距离)，t 为侧栏展开进度
func navItemTops(t float32) []float32 {
	tops := make([]float32, 0, 18)
	y := float32(0)
	for gi, g := range sidebarNavGroups {
		if gi > 0 {
			y += 10 * t
		}
		y += 24*t + 2*t // 组标题以及组内顶部间距
		for range g.items {
			tops = append(tops, y)
			y += 48
		}
	}
	return tops
}

// 标号序列
func navFlatIndex(id string) int {
	i := 0
	for _, g := range sidebarNavGroups {
		for _, it := range g.items {
			if it.id == id {
				return i
			}
			i++
		}
	}
	return -1
}

func sidebarGroupLabel(s *app.State, label string) string {
	switch label {
	case "常用":
		return s.T("desktop.sidebar.group.common")
	case "教务":
		return s.T("desktop.sidebar.group.edu")
	case "教务工具":
		return s.T("desktop.sidebar.group.tools")
	case "个人":
		return s.T("desktop.sidebar.group.me")
	default:
		return label
	}
}

func sidebarItemLabel(s *app.State, item sidebarNavItem) string {
	switch item.id {
	case "notices":
		return s.T("desktop.sidebar.noticesShort")
	case "process":
		return s.T("desktop.sidebar.processShort")
	default:
		return s.NavTitle(item.id)
	}
}

func buildSidebar(c *ui.Context, s *app.State, th *md3e.Theme) float32 {
	cs := th.Colors
	reduceMotion := th.ReduceMotion || c.Preferences().ReduceMotion

	root := ui.Box(c.Key("main-nav-sidebar")).
		FillHeight().
		MinHeight(0).
		Shrink(0).
		Role(ui.RoleNavigation).
		Label(s.T("desktop.sidebar.mainNav")).
		Clip()

	st := ui.Local(root, sidebarDragKey{}, func() sidebarDragState {
		return sidebarDragState{pressSlot: -1, numItems: navItemCount()}
	})
	if st.hasPendingExpand {
		st.hasPendingExpand = false
		if st.pendingExpand != s.SidebarExpanded {
			s.SetSidebarExpanded(st.pendingExpand)
		}
	}
	if st.hasPendingNav {
		st.hasPendingNav = false
		if st.pendingNav != "" {
			s.Navigate(st.pendingNav)
		}
	}

	target := float32(0)
	if s.SidebarExpanded {
		target = 1
	}
	var t, fade float32
	if st.dragAxis == sidebarDragHoriz {
		expandTarget := st.dragExpand
		if reduceMotion {
			t = root.Jump("expand", expandTarget)
		} else {
			t = root.AnimateTo("expand", expandTarget, theme.SpringAnim(12000, 1.0))
		}
		fadeTarget := clamp01F(expandTarget)
		fade = root.AnimateTo("fade", fadeTarget, ui.Animation{Duration: 80 * time.Millisecond, Ease: sidebarEase, NonMotion: true})
	} else {
		t = root.AnimateTo("expand", target, ui.Animation{Duration: 300 * time.Millisecond, Ease: sidebarEase})
		// 淡入淡出不属于位移，ReduceMotion 下仍保留（NonMotion）。
		fade = root.AnimateTo("fade", target, ui.Animation{Duration: 300 * time.Millisecond, Ease: sidebarEase, NonMotion: true})
	}
	tClamped := clamp01F(t)
	fade = clamp01F(fade)
	root.Width(sidebarCollapsedWidth + (sidebarExpandedWidth-sidebarCollapsedWidth)*t)

	bg := cs.SurfaceContainerLow
	if c.Vibrancy() {
		bg = ui.Transparent
	}
	root.Background(bg).Radius(0, 28, 28, 0)

	root.Children(func() {
		navPad := 14 - 2*tClamped
		activeFlat := navFlatIndex(s.NavID)
		tops := navItemTops(tClamped)
		for i := 0; i < len(tops) && i < len(st.tops); i++ {
			st.tops[i] = tops[i]
		}
		st.curT = tClamped
		st.curActive = activeFlat
		st.numItems = min(len(tops), len(st.tops))

		ui.Scroll(c.Key("sidebar-nav-scroll")).Fill().Children(func() {
			navList := ui.Column(c.Key("sidebar-nav-list")).
				FillWidth().
				MinWidth(0).
				Padding(sidebarHeaderHeight, navPad, sidebarFooterHeight, navPad)

			navList.HandleInput(func(ev ui.InputEvent) bool {
				now := time.Now()
				topsSlice := st.tops[:st.numItems]
				switch ev.Kind {
				case ui.InputPointerDown:
					if ev.Button != 0 {
						return false
					}
					localY := ev.Y - sidebarHeaderHeight
					slot := hitTestSidebarItem(topsSlice, localY)
					st.pressing = true
					st.dragAxis = sidebarDragNone
					st.pressX = ev.X
					st.pressY = ev.Y
					st.lastX = ev.X
					st.lastY = ev.Y
					st.lastAt = now
					st.vx = 0
					st.vySlots = 0
					st.pressSlot = slot
					if slot >= 0 {
						if slot == st.curActive {
							st.startPos = float32(st.curActive)
						} else {
							st.startPos = float32(slot)
						}
					} else {
						st.startPos = float32(st.curActive)
					}
					st.dragPos = st.startPos
					st.startExpand = st.curT
					st.dragExpand = st.curT
					return true
				case ui.InputPointerMove:
					if !st.pressing {
						return false
					}
					dxTotal := ev.X - st.pressX
					dyTotal := ev.Y - st.pressY
					absX := float32(math.Abs(float64(dxTotal)))
					absY := float32(math.Abs(float64(dyTotal)))
					if st.dragAxis == sidebarDragNone && (absX >= sidebarDragSlop || absY >= sidebarDragSlop) {
						if absX > absY*1.15 {
							st.dragAxis = sidebarDragHoriz
						} else if st.pressSlot >= 0 {
							st.dragAxis = sidebarDragVert
						} else {
							st.dragAxis = sidebarDragHoriz
						}
					}
					dt := float32(now.Sub(st.lastAt).Seconds())
					if dt >= 0.001 && dt < 0.2 {
						instVX := (ev.X - st.lastX) / dt
						st.vx = st.vx*0.45 + instVX*0.55
						instVY := ((ev.Y - st.lastY) / sidebarItemHeight) / dt
						st.vySlots = st.vySlots*0.45 + instVY*0.55
					}
					st.lastX = ev.X
					st.lastY = ev.Y
					st.lastAt = now
					switch st.dragAxis {
					case sidebarDragHoriz:
						travel := sidebarExpandedWidth - sidebarCollapsedWidth
						rawT := st.startExpand + dxTotal/travel
						st.dragExpand = theme.RubberBand(rawT, 0, 1, 0.06)
					case sidebarDragVert:
						startCenterY := sidebarItemHeight*0.5 + topsSlice[0]
						if int(st.startPos) >= 0 && int(st.startPos) < len(topsSlice) {
							startCenterY = topsSlice[int(st.startPos)] + sidebarItemHeight*0.5
						}
						rawSlot := navYToFloatIndex(topsSlice, startCenterY+dyTotal)
						st.dragPos = theme.RubberBand(rawSlot, 0, float32(len(topsSlice)-1), sidebarVertOverDrag)
					}
					return true
				case ui.InputPointerUp:
					if !st.pressing {
						return false
					}
					axis := st.dragAxis
					slot := st.pressSlot
					st.pressing = false
					st.dragAxis = sidebarDragNone
					st.pressSlot = -1
					if ev.Canceled {
						return false
					}
					switch axis {
					case sidebarDragHoriz:
						travel := sidebarExpandedWidth - sidebarCollapsedWidth
						projected := st.dragExpand + (st.vx*sidebarCollapseFlingSec)/travel
						st.pendingExpand = projected >= 0.5
						st.hasPendingExpand = true
					case sidebarDragVert:
						projected := st.dragPos + st.vySlots*0.08
						targetIdx := int(math.Round(float64(projected)))
						if targetIdx < 0 {
							targetIdx = 0
						} else if targetIdx >= st.numItems {
							targetIdx = st.numItems - 1
						}
						if it, ok := navItemAt(targetIdx); ok {
							st.pendingNav = it.id
							st.hasPendingNav = true
						}
					default:
						if slot >= 0 {
							if it, ok := navItemAt(slot); ok {
								st.pendingNav = it.id
								st.hasPendingNav = true
							}
						}
					}
					return true
				}
				return false
			})

			navList.Children(func() {
				hoverFlat := -1
				var pillPos, pillLift float32
				var pillY float32
				sidebarW := sidebarCollapsedWidth + (sidebarExpandedWidth-sidebarCollapsedWidth)*t
				if activeFlat >= 0 {
					posTarget := float32(activeFlat)
					if st.dragAxis == sidebarDragVert {
						posTarget = st.dragPos
					}
					if reduceMotion {
						pillPos = root.Jump("nav-pill-index", posTarget)
						pillLift = root.Jump("nav-pill-lift", 0)
					} else {
						posAnim := theme.SpringAnim(380, 0.66)
						if st.dragAxis == sidebarDragVert {
							posAnim = theme.SpringAnim(12000, 1.0)
						}
						pillPos = root.AnimateTo("nav-pill-index", posTarget, posAnim)
						velSlots := float32(math.Abs(float64(root.Velocity("nav-pill-index"))))
						wantLift := (st.pressing && st.dragAxis != sidebarDragHoriz) || velSlots > 0.15
						pillLift = root.AnimateTo("nav-pill-lift", boolFloatSidebar(wantLift), theme.SpringAnim(500, 0.85))
					}
					pillLift = clamp01F(pillLift)
					pillY = sidebarHeaderHeight + floatIndexToNavY(tops, pillPos)

					velSlots := float32(math.Abs(float64(root.Velocity("nav-pill-index"))))
					speedRatio := clamp01F(velSlots / sidebarVertJellySpeed)
					overPull := float32(0)
					if pillPos < 0 {
						overPull = -pillPos / sidebarVertOverDrag
					} else if maxI := float32(len(tops) - 1); pillPos > maxI {
						overPull = (pillPos - maxI) / sidebarVertOverDrag
					}
					overPull = clamp01F(overPull)

					pressGrow := float32(4) * pillLift
					jelly := speedRatio * sidebarVertJellyStretch
					overStretch := 0.06 * overPull
					pillH := (sidebarItemHeight + pressGrow) * (1 + jelly + overStretch)
					baseW := sidebarW - 2*navPad
					pillW := (baseW + pressGrow*0.7) * (1 - jelly*0.35 - overPull*0.02)
					sideInset := (sidebarW - pillW) * 0.5
					if sideInset < 4 {
						sideInset = 4
						pillW = sidebarW - 8
					}
					minTop := sidebarHeaderHeight + 2
					if tClamped > 0.1 && len(tops) > 0 && tops[0] > 6 {
						minTop = sidebarHeaderHeight + tops[0] - 6
					}
					maxBottom := sidebarHeaderHeight + tops[len(tops)-1] + sidebarItemHeight + 4
					pillTop := pillY + sidebarItemHeight*0.5 - pillH*0.5
					if pillTop < minTop {
						pillTop = minTop
					}
					if pillTop+pillH > maxBottom {
						pillTop = maxBottom - pillH
					}
					pillRadius := pillH * 0.5
					if pillW < pillH {
						pillRadius = pillW * 0.5
					}

					// 滑块与 Android 端保持一致：纯色胶囊（完全不折射、无边缘高光），颜色始终与 PrimaryContainer 统一。
					ui.Box(c.Key("sidebar-nav-pill")).
						Absolute().
						Top(pillTop).
						Left(sideInset).
						Right(sideInset).
						Height(pillH).
						Radius(pillRadius).
						Background(cs.PrimaryContainer).
						ZIndex(-1)
				}
				isDraggingOrPressing := st.pressing || st.dragAxis != sidebarDragNone
				for gi := range sidebarNavGroups {
					g := &sidebarNavGroups[gi]
					group := ui.Column(c.Key("sidebar-group-" + g.label)).FillWidth().MinWidth(0)
					if gi > 0 {
						group.Padding(10*tClamped, 0, 0, 0)
					}
					group.Children(func() {
						ui.Column(c).
							Width(sidebarExpandedWidth-24).
							Height(24*tClamped).
							Justify(ui.Center).
							ClipX().
							Opacity(fade).
							Padding(0, 12, 0, 12).
							Children(func() {
								md3e.LabelText(c, sidebarGroupLabel(s, g.label), md3e.TextOptions{
									Role:       tokens.LabelSmall,
									Emphasized: true,
									Color:      cs.OnSurfaceVariant,
									MaxLines:   1,
								})
							})
						ui.Column(c).FillWidth().MinWidth(0).Padding(2*tClamped, 0, 0, 0).Children(func() {
							for ii := range g.items {
								idx := navFlatIndex(g.items[ii].id)
								lensMag := float32(0)
								pillCover := float32(0)
								if idx >= 0 && idx < len(tops) {
									dist := float32(math.Abs(float64((sidebarHeaderHeight + tops[idx]) - pillY)))
									prox := clamp01F(1 - dist/sidebarItemHeight)
									if pillLift > 0.01 {
										lensMag = sidebarLensMagnify * pillLift * prox
									}
									if activeFlat >= 0 && (isDraggingOrPressing || pillLift > 0.01) {
										pillCover = prox
									} else if idx == activeFlat {
										pillCover = 1
									}
								}
								if buildSidebarItem(c, s, cs, g.items[ii], tClamped, fade, lensMag, pillCover) && !isDraggingOrPressing {
									hoverFlat = idx
								}
							}
						})
					})
				}
				if hoverFlat >= 0 && hoverFlat != activeFlat {
					ui.Box(c.Key("sidebar-nav-hover")).
						Absolute().
						Top(sidebarHeaderHeight + tops[hoverFlat]).
						Left(navPad).
						Right(navPad).
						Height(sidebarItemHeight).
						Radius(999).
						Background(cs.SurfaceContainerHigh).
						ZIndex(-2)
				}
			})
		})

		buildSidebarHeader(c, s, cs, fade)
		buildSidebarFooter(c, s, cs, fade)
	})
	return sidebarCollapsedWidth + (sidebarExpandedWidth-sidebarCollapsedWidth)*t
}

func boolFloatSidebar(b bool) float32 {
	if b {
		return 1
	}
	return 0
}

func buildSidebarHeader(c *ui.Context, s *app.State, cs tokens.ColorScheme, fade float32) {
	header := ui.Row(c.Key("sidebar-header")).
		Absolute().
		Top(0).
		Left(0).
		Right(0).
		FillWidth().
		Height(sidebarHeaderHeight).
		Padding(0, 16, 0, 16).
		AlignItems(ui.Center).
		ClipX().
		ZIndex(3)
	if !c.Vibrancy() {
		if c.Preferences().ReduceTransparency || s.Dashboard.Layout.Appearance.PowerSaving {
			header.Background(cs.SurfaceContainerLow).Radius(0, 28, 0, 0)
		} else {
			header.Material(theme.SidebarBarGlass(cs.SurfaceContainerLow, [4]float32{0, 28, 0, 0}, 0.78))
		}
	}
	if runtime.GOOS == "windows" {
		// 侧栏延伸到顶栏后，Windows 无原生标题栏，这里补窗口拖拽区。
		header.DragWindow()
	}
	header.Children(func() {
		ui.Box(c).Size(44, 44).Shrink(0).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
			if logo := assets.AppLogoBitmap(); logo != nil {
				md3e.Image(c.Key("sidebar-logo"), logo, md3e.ImageOptions{
					Width:     40,
					Height:    40,
					Fit:       ui.Cover,
					Radius:    20,
					HasRadius: true,
					Label:     "BetterHRBUST",
				})
			}
		})
		ui.Column(c).Width(sidebarExpandedWidth-32-40).Shrink(0).Gap(2).Padding(0, 0, 0, 10).Opacity(fade).Children(func() {
			md3e.TitleText(c, "BetterHRBUST", md3e.TextOptions{
				Role:       tokens.TitleSmall,
				Emphasized: true,
				Color:      cs.OnSurface,
				MaxLines:   1,
			})
			status := s.T("desktop.sidebar.offline")
			if s.Snapshot.LoggedIn() && !s.Snapshot.SessionExpired() {
				status = s.T("desktop.sidebar.online")
			}
			if week, ok := academic.TeachingWeekOn(s.Clock.Today); ok {
				status = fmt.Sprintf("%s · %s", app.WeekLabel(s.Locale(), week), status)
			}
			md3e.LabelText(c, status, md3e.TextOptions{
				Role:        tokens.LabelSmall,
				Color:       cs.OnSurfaceVariant,
				TabularNums: true,
				MaxLines:    1,
			})
		})
	})
}

// buildSidebarItem 返回该项是否需要 hover 底色；底色由 buildSidebar 的背景层统一绘制。
func buildSidebarItem(c *ui.Context, s *app.State, cs tokens.ColorScheme, item sidebarNavItem, t, fade, lensMag, pillCover float32) bool {
	active := s.NavID == item.id || (s.NavID == "appearance" || s.NavID == "language") && item.id == "settings"
	label := sidebarItemLabel(s, item)
	row := ui.ButtonBase(c.Key("sidebar-nav-" + item.id)).
		FillWidth().
		Height(sidebarItemHeight).
		Shrink(0).
		Radius(999).
		AlignItems(ui.Center).
		Label(label).
		ClipX()

	guideAnchor(c, s, "nav-"+item.id, row)
	hovered := row.Hovered()
	iconHover := float32(1)
	if hovered {
		iconHover = 1.05
	}
	hoverScale := row.AnimateTo("icon-hover", iconHover, ui.Animation{Duration: 200 * time.Millisecond, Ease: sidebarEase})
	// 缩放带 ClipX 的整行会让 MyGo 每帧在 CPU 上生成贯穿侧栏的裁剪蒙版。
	// 保持行和文字的裁剪区域不动，只给图标施加放大和按压反馈。
	iconScale := (1.25 - 0.25*t) * hoverScale * (1 + lensMag)
	if row.Pressed() {
		iconScale *= 0.98
	}

	fgBase := cs.OnSurfaceVariant
	if hovered {
		fgBase = cs.OnSurface
	}
	fg := fgBase.MixOklab(cs.OnPrimaryContainer, clamp01F(pillCover))
	emphasized := active || pillCover >= 0.5

	// 侧边栏滚动动画
	if active && s.NavRevealPending {
		row.ScrollIntoView(ui.ScrollIntoViewOptions{
			Animation: &ui.Animation{Duration: 300 * time.Millisecond, Ease: sidebarEase},
		})
		s.NavRevealPending = false
	}

	row.Children(func() {
		ui.Box(c).Size(48, 48).Shrink(0).Justify(ui.Center).AlignItems(ui.Center).
			Scale(iconScale, iconScale).TransformOrigin(0.5, 0.5).
			Children(func() {
				if item.bitmap != nil {
					if bmp := item.bitmap(); bmp != nil {
						ui.Image(c.Key("sidebar-bmp-"+item.id), bmp).Size(22, 22).Radius(5)
						return
					}
				}
				ui.Box(c).Size(20, 20).Draw(func(p *ui.Painter, r ui.Rect) {
					item.icon(p, r, fg)
				})
			})
		// 按展开态排一次文字，收起过程中由行裁剪，避免每个中间宽度重排所有标签。
		const labelWidth = sidebarExpandedWidth - 2*12 - 48
		ui.Column(c).Width(labelWidth).Shrink(0).Padding(0, 12, 0, 4).Opacity(fade).Children(func() {
			md3e.TextWith(c, label, md3e.TextOptions{
				Role:       tokens.BodyMedium,
				Emphasized: emphasized,
				Color:      fg,
				MaxLines:   1,
			})
		})
	})

	if t < 0.5 {
		ui.TooltipBase(c, row, func(tip ui.Element) {
			tip.AttachTo(row, ui.AnchorEnd, ui.AnchorStart).MarginStart(10)
			tip.Padding(6, 12, 6, 12).Radius(theme.ScaledRadius(c, theme.RadiusMedium)).Background(cs.InverseSurface)
			tip.Children(func() {
				md3e.LabelText(c, label, md3e.TextOptions{
					Role:  tokens.LabelMedium,
					Color: cs.InverseOnSurface,
				})
			})
		})
	}

	if row.Clicked() {
		s.Navigate(item.id)
	}
	return hovered && !active
}

func buildSidebarFooter(c *ui.Context, s *app.State, cs tokens.ColorScheme, fade float32) {
	profile := s.Query.Profile().Profile
	displayName := strings.TrimSpace(profile.RealName)
	if displayName == "" {
		displayName = strings.TrimSpace(s.Snapshot.Account())
	}
	if displayName == "" {
		displayName = s.T("desktop.sidebar.notLoggedIn")
	}
	subText := strings.TrimSpace(profile.StudentNumber)
	if subText == "" {
		subText = s.T("desktop.sidebar.clickToLogin")
	}
	loggedIn := s.Snapshot.LoggedIn()

	// 折叠时 AI 按钮宽度归零，间距也必须归零；否则 76px 侧栏里
	// 12px 内边距 + 40px 头像 + 12px 胶囊内边距 + 6px 间距会超出宽度，头像被裁切。
	footer := ui.Row(c.Key("sidebar-footer")).
		Absolute().
		Bottom(0).
		Left(0).
		Right(0).
		FillWidth().
		Padding(12).
		Gap(6 * fade).
		AlignItems(ui.Center).
		ClipX().
		ZIndex(3)
	if !c.Vibrancy() {
		if c.Preferences().ReduceTransparency || s.Dashboard.Layout.Appearance.PowerSaving {
			footer.Background(cs.SurfaceContainerLow).Radius(0, 0, 28, 0)
		} else {
			footer.Material(theme.SidebarBarGlass(cs.SurfaceContainerLow, [4]float32{0, 0, 28, 0}, 0.78))
		}
	}
	footer.Children(func() {
		pill := ui.ButtonBase(c.Key("sidebar-user-card")).
			Grow(1).
			MinWidth(0).
			Height(56).
			Radius(999).
			AlignItems(ui.Center).
			Padding(0, 6, 0, 6).
			Label(s.T("desktop.sidebar.accountStatus")).
			ClipX()
		if pill.Hovered() {
			pill.Background(cs.SurfaceContainer)
		}
		if pill.Pressed() {
			pill.Scale(0.98, 0.98).TransformOrigin(0.5, 0.5)
		}
		pill.Children(func() {
			avatarTone := md3e.ToneNeutral
			if loggedIn {
				avatarTone = md3e.TonePrimary
			}
			ui.Box(c).Size(40, 40).Shrink(0).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
				md3e.Avatar(c.Key("sidebar-user-avatar"), md3e.AvatarOptions{
					Text:  displayName,
					Size:  40,
					Shape: theme.OrganicPolygon(theme.OrganicCookie9Sided),
					Tone:  avatarTone,
				})
			})
			ui.Column(c).Width(sidebarExpandedWidth-24-46-12-40).Shrink(0).Gap(1).Padding(0, 0, 0, 8).Opacity(fade).Children(func() {
				md3e.TextWith(c, displayName, md3e.TextOptions{
					Role:       tokens.LabelLarge,
					Emphasized: true,
					MaxLines:   1,
				})
				md3e.TextWith(c, subText, md3e.TextOptions{
					Role:        tokens.LabelSmall,
					Color:       cs.OnSurfaceVariant,
					TabularNums: true,
					MaxLines:    1,
				})
			})
		})
		if pill.Clicked() {
			s.Navigate("login")
		}

		// AI 入口与用户胶囊同行；折叠时收起宽度并淡出（web 同款）。
		aiBtn := ui.ButtonBase(c.Key("sidebar-ai-trigger")).
			Size(40, 40).
			Shrink(0).
			MaxWidth(40 * fade).
			Opacity(fade).
			Radius(999).
			Justify(ui.Center).
			AlignItems(ui.Center).
			Label("打开 AI 学业助手").
			ClipX()
		if fade < 0.5 {
			aiBtn.IgnoreInput(true)
		}
		imgSize := float32(40)
		if s.AISheetOpen {
			aiBtn.Border(2, cs.Primary)
			imgSize = 32
		} else if aiBtn.Hovered() {
			aiBtn.Scale(1.05, 1.05).TransformOrigin(0.5, 0.5)
		}
		if aiBtn.Pressed() {
			aiBtn.Scale(0.95, 0.95).TransformOrigin(0.5, 0.5)
		}
		aiBtn.Children(func() {
			bmp, needsFrame := s.AssistantAvatarBitmap(c.Now())
			if needsFrame {
				c.AnimationFrame()
			}
			if bmp != nil {
				showBorder := s.AssistantShowBorder()
				fit := ui.Contain
				if showBorder {
					fit = ui.Cover
				}
				imgWrap := ui.Box(c.Key("sidebar-ai-avatar-wrap")).
					Size(imgSize, imgSize).
					Justify(ui.Center).
					AlignItems(ui.Center)
				if showBorder {
					imgWrap.Radius(imgSize/2).Border(1, cs.OutlineVariant).Clip()
				}
				imgWrap.Children(func() {
					md3e.Image(c.Key("sidebar-ai-avatar"), bmp, md3e.ImageOptions{
						Width:     imgSize,
						Height:    imgSize,
						Fit:       fit,
						Radius:    imgSize / 2,
						HasRadius: showBorder,
						Label:     "AI 助手",
					})
				})
			} else {
				ui.Box(c).Size(20, 20).Draw(func(p *ui.Painter, r ui.Rect) {
					symbols.AutoAwesome.Draw(p, r, cs.Primary)
				})
			}
		})
		if s.SidebarExpanded && fade >= 0.95 {
			buildMascotSpeech(c, s, aiBtn, true)
		}
		if aiBtn.Clicked() {
			wasOpen := s.AISheetOpen
			s.AISheetOpen = !wasOpen
			if !wasOpen {
				// 打开 AI 时自动折叠侧栏，把空间让给对话（web AppSidebar.vue 同款）。
				s.SetSidebarExpanded(false)
			}
		}
	})
}

// buildSidebarToggle 是顶栏左侧的 40×40 圆形侧栏开关。
func buildSidebarToggle(c *ui.Context, s *app.State) ui.Element {
	cs := md3e.CurrentTheme(c).Colors
	label, icon := "折叠导航栏", symbols.MenuOpen.Draw
	if !s.SidebarExpanded {
		label, icon = "展开导航栏", symbols.Menu.Draw
	}
	btn := ui.ButtonBase(c.Key("sidebar-toggle-btn")).
		Size(40, 40).
		Shrink(0).
		Radius(999).
		Justify(ui.Center).
		AlignItems(ui.Center).
		Label(label)
	if btn.Hovered() {
		btn.Background(cs.SurfaceContainerHigh)
	}
	if btn.Pressed() {
		btn.Scale(0.94, 0.94).TransformOrigin(0.5, 0.5)
	}
	btn.Children(func() {
		ui.Box(c).Size(20, 20).Draw(func(p *ui.Painter, r ui.Rect) {
			icon(p, r, cs.OnSurfaceVariant)
		})
	})
	if btn.Clicked() {
		s.SetSidebarExpanded(!s.SidebarExpanded)
	}
	return btn
}
