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
		{id: "nekohub", label: "NekoHub", icon: symbols.Verified.Draw, bitmap: assets.NekoHubBitmap},
	}},
	{label: "个人", items: []sidebarNavItem{
		{id: "profile", label: "学籍档案", icon: symbols.AccountCircle.Draw},
		{id: "settings", label: "设置", icon: symbols.Settings.Draw},
	}},
}

const (
	sidebarCollapsedWidth float32 = 76
	sidebarExpandedWidth  float32 = 272
)

var sidebarEase = ui.CubicBezier(0.2, 0, 0, 1)

// 每个导航项在导航内容列中的 y (相对底部的距离)，t 为侧栏展开进度
func navItemTops(t float32) []float32 {
	tops := make([]float32, 0, 15)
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

func buildSidebar(c *ui.Context, s *app.State, th *md3e.Theme) {
	cs := th.Colors
	root := ui.Column(c.Key("main-nav-sidebar")).
		FillHeight().
		MinHeight(0).
		Shrink(0).
		Role(ui.RoleNavigation).
		Label("主导航").
		Clip()

	target := float32(0)
	if s.SidebarExpanded {
		target = 1
	}
	t := root.AnimateTo("expand", target, ui.Animation{Duration: 300 * time.Millisecond, Ease: sidebarEase})
	// 淡入淡出不属于位移，ReduceMotion 下仍保留（NonMotion）。
	fade := root.AnimateTo("fade", target, ui.Animation{Duration: 300 * time.Millisecond, Ease: sidebarEase, NonMotion: true})
	root.Width(sidebarCollapsedWidth + (sidebarExpandedWidth-sidebarCollapsedWidth)*t)

	bg := cs.SurfaceContainerLow
	if c.Vibrancy() {
		bg = ui.Transparent
	}
	root.Background(bg).Radius(0, 28, 28, 0)

	root.Children(func() {
		buildSidebarHeader(c, s, cs, fade)

		navPad := 14 - 2*t
		ui.Scroll(c.Key("sidebar-nav-scroll")).Grow(1).MinHeight(0).FillWidth().Children(func() {
			ui.Column(c).FillWidth().MinWidth(0).Padding(0, navPad, 16, navPad).Children(func() {
				// 胶囊与 hover 底都画在这一层：hover 的 z 低于胶囊，胶囊滑过时压住 hover，
				// 不会被途经项的 hover 色盖住。
				tops := navItemTops(t)
				activeFlat := navFlatIndex(s.NavID)
				hoverFlat := -1
				if activeFlat >= 0 {
					pos := root.AnimateTo("nav-pill-index", float32(activeFlat),
						ui.Animation{Duration: 350 * time.Millisecond, Ease: sidebarEase})
					i := int(math.Floor(float64(pos)))
					if i < 0 {
						i = 0
					}
					if i > len(tops)-1 {
						i = len(tops) - 1
					}
					y := tops[i]
					if i+1 < len(tops) {
						y += (tops[i+1] - tops[i]) * (pos - float32(i))
					}

					ui.Box(c.Key("sidebar-nav-pill")).
						Absolute().
						Top(y).
						Left(navPad).
						Right(navPad).
						Height(48).
						Radius(999).
						Background(cs.PrimaryContainer).
						ZIndex(-1)
				}
				for gi := range sidebarNavGroups {
					g := &sidebarNavGroups[gi]
					group := ui.Column(c.Key("sidebar-group-" + g.label)).FillWidth().MinWidth(0)
					if gi > 0 {
						group.Padding(10*t, 0, 0, 0)
					}
					group.Children(func() {
						ui.Column(c).
							FillWidth().
							Height(24*t).
							Justify(ui.Center).
							ClipX().
							Opacity(fade).
							Padding(0, 12, 0, 12).
							Children(func() {
								md3e.LabelText(c, g.label, md3e.TextOptions{
									Role:       tokens.LabelSmall,
									Emphasized: true,
									Color:      cs.OnSurfaceVariant,
									MaxLines:   1,
								})
							})
						ui.Column(c).FillWidth().MinWidth(0).Padding(2*t, 0, 0, 0).Children(func() {
							for ii := range g.items {
								if buildSidebarItem(c, s, cs, g.items[ii], t, fade) {
									hoverFlat = navFlatIndex(g.items[ii].id)
								}
							}
						})
					})
				}
				if hoverFlat >= 0 && hoverFlat != activeFlat {
					ui.Box(c.Key("sidebar-nav-hover")).
						Absolute().
						Top(tops[hoverFlat]).
						Left(navPad).
						Right(navPad).
						Height(48).
						Radius(999).
						Background(cs.SurfaceContainerHigh).
						ZIndex(-2)
				}
			})
		})

		buildSidebarFooter(c, s, cs, fade)
	})
}

func buildSidebarHeader(c *ui.Context, s *app.State, cs tokens.ColorScheme, fade float32) {
	header := ui.Row(c.Key("sidebar-header")).
		FillWidth().
		Height(72).
		Shrink(0).
		Padding(0, 16, 0, 16).
		AlignItems(ui.Center).
		ClipX()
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
		ui.Column(c).Grow(1).MinWidth(0).Gap(2).Padding(0, 0, 0, 10).Opacity(fade).ClipX().Children(func() {
			md3e.TitleText(c, "BetterHRBUST", md3e.TextOptions{
				Role:       tokens.TitleSmall,
				Emphasized: true,
				Color:      cs.OnSurface,
				MaxLines:   1,
			})
			status := "离线"
			if s.Snapshot.LoggedIn() && !s.Snapshot.SessionExpired() {
				status = "在线"
			}
			if week, ok := academic.TeachingWeekOn(s.Clock.Today); ok {
				status = fmt.Sprintf("第 %d 周 · %s", week, status)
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
func buildSidebarItem(c *ui.Context, s *app.State, cs tokens.ColorScheme, item sidebarNavItem, t, fade float32) bool {
	active := s.NavID == item.id
	row := ui.ButtonBase(c.Key("sidebar-nav-" + item.id)).
		FillWidth().
		Height(48).
		Shrink(0).
		Radius(999).
		AlignItems(ui.Center).
		Label(item.label).
		ClipX()

	guideAnchor(c, s, "nav-"+item.id, row)
	hovered := row.Hovered()
	if row.Pressed() {
		row.Scale(0.98, 0.98).TransformOrigin(0.5, 0.5)
	}

	iconHover := float32(1)
	if hovered {
		iconHover = 1.05
	}
	hoverScale := row.AnimateTo("icon-hover", iconHover, ui.Animation{Duration: 200 * time.Millisecond, Ease: sidebarEase})
	iconScale := (1.25 - 0.25*t) * hoverScale

	fg := cs.OnSurfaceVariant
	if active {
		fg = cs.OnPrimaryContainer
	} else if hovered {
		fg = cs.OnSurface
	}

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
		ui.Column(c).Grow(1).MinWidth(0).Padding(0, 12, 0, 4).Opacity(fade).ClipX().Children(func() {
			md3e.TextWith(c, item.label, md3e.TextOptions{
				Role:       tokens.BodyMedium,
				Emphasized: active,
				Color:      fg,
				MaxLines:   1,
			})
		})
	})

	if t < 0.5 {
		ui.TooltipBase(c, row, func(tip ui.Element) {
			tip.AttachTo(row, ui.AnchorEnd, ui.AnchorStart).MarginStart(10)
			tip.Padding(6, 12, 6, 12).Radius(theme.RadiusMedium).Background(cs.InverseSurface)
			tip.Children(func() {
				md3e.LabelText(c, item.label, md3e.TextOptions{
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
		displayName = "未登录"
	}
	subText := strings.TrimSpace(profile.StudentNumber)
	if subText == "" {
		subText = "点击登录教务"
	}
	loggedIn := s.Snapshot.LoggedIn()

	// 折叠时 AI 按钮宽度归零，间距也必须归零；否则 76px 侧栏里
	// 12px 内边距 + 40px 头像 + 12px 胶囊内边距 + 6px 间距会超出宽度，头像被裁切。
	ui.Row(c.Key("sidebar-footer")).FillWidth().Shrink(0).Padding(12).Gap(6 * fade).AlignItems(ui.Center).ClipX().Children(func() {
		pill := ui.ButtonBase(c.Key("sidebar-user-card")).
			Grow(1).
			MinWidth(0).
			Height(56).
			Radius(999).
			AlignItems(ui.Center).
			Padding(0, 6, 0, 6).
			Label("用户账号状态").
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
			ui.Column(c).Grow(1).MinWidth(0).Gap(1).Padding(0, 0, 0, 8).Opacity(fade).ClipX().Children(func() {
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
			if bmp := assets.AICopilotBitmap(); bmp != nil {
				md3e.Image(c.Key("sidebar-ai-avatar"), bmp, md3e.ImageOptions{
					Width:     imgSize,
					Height:    imgSize,
					Fit:       ui.Cover,
					Radius:    imgSize / 2,
					HasRadius: true,
					Label:     "AI 助手",
				})
			} else {
				ui.Box(c).Size(20, 20).Draw(func(p *ui.Painter, r ui.Rect) {
					symbols.AutoAwesome.Draw(p, r, cs.Primary)
				})
			}
		})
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
