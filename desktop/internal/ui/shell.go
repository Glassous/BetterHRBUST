package ui

import (
	"fmt"
	"runtime"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

// BuildView 是主窗口 ui.View 渲染入口。
func BuildView(s *app.State) func(c *ui.Context) {
	return func(c *ui.Context) {
		s.Services = c.Services()
		th := s.CurrentTheme()
		s.SyncWindowTheme(th)

		// 快捷键：Cmd/Ctrl + J 切换 AI 助手抽屉；Cmd/Ctrl + , 打开设置
		if s.NavID != "login" && c.Shortcut(ui.Cmd, ui.KeyJ) {
			s.AISheetOpen = !s.AISheetOpen
		}
		if s.NavID != "login" && c.Shortcut(ui.Cmd, ui.KeyComma) {
			s.Navigate("settings")
		}

		md3e.AnimatedThemeScope(c, th, func() {
			curTh := md3e.CurrentTheme(c)
			buildGuidedShell(c, s, curTh)
			buildGlobalOverlays(c, s)
		}).Fill()
	}
}

func buildShell(c *ui.Context, s *app.State, th *md3e.Theme) {
	if s.NavID == "login" {
		s.AISheetOpen = false
	}
	cs := th.Colors
	class := md3e.WindowSizeClassOf(c)

	var sidebarW float32
	md3e.AppShell(c.Key("betterhrbust-shell"), func() {
		md3e.SideSheet(c.Key("ai-side-sheet"), &s.AISheetOpen, func() {
			buildMainColumn(c, s, cs, sidebarW)
		}, func() {
			buildAIDrawer(c, s)
		}, md3e.SideSheetOptions{
			Label: "AI 学业助手", Width: &s.AISheetWidth,
			ContentMin: 580, MinWidth: 320, MaxWidth: 540,
			DisablePadding: true,
			DisableScroll:  true,
		}).Fill()

	}, md3e.AppShellOptions{
		Layout: md3e.SidebarToTop,
		TitleBar: func() {
			buildTitleBar(c, s, class)
		},
		Navigation: func() {
			if s.NavID != "login" {
				sidebarW = buildNavigation(c, s, th)
			}
		},
	})
}

func buildTitleBar(c *ui.Context, s *app.State, class md3e.WindowSizeClass) ui.Element {
	cs := md3e.CurrentTheme(c).Colors
	var win md3e.WindowController
	if s.Win != nil {
		win = s.Win
	}
	showControls := win != nil && (runtime.GOOS != "darwin" || c.TitleBar().Height <= 0)
	barH := float32(42)
	if h := c.TitleBar().Height; h > barH {
		barH = h
	}

	// macOS 使用系统红绿灯，继续交给 md3e 标题栏；Windows / Linux 自绘完整标题栏，
	// 这样最小化/最大化/关闭可以直接贴住右边缘，不受 md3e 内部 4px 尾距影响。
	if !showControls {
		opts := md3e.WindowTitleBarOptions{
			Title:              "",
			Height:             barH,
			Background:         cs.Surface,
			Divider:            false,
			Window:             win,
			ShowWindowControls: false,
			Pinned:             &s.Pinned,
			Trailing: func() ui.Element {
				return buildTitleBarTrailing(c, s, class)
			},
		}
		if class != md3e.WindowCompact && s.NavID != "login" {
			opts.Leading = func() ui.Element {
				return ui.Row(c).AlignItems(ui.Center).Gap(8).Children(func() {
					buildSidebarToggle(c, s)
					if s.NavID == "nekohub" {
						buildNekoHubTitleBarLeading(c, s)
					}
				})
			}
		} else if s.NavID == "nekohub" {
			opts.Leading = func() ui.Element {
				return buildNekoHubTitleBarLeading(c, s)
			}
		}
		return md3e.WindowTitleBar(c, opts)
	}
	return buildCustomTitleBar(c, s, cs, class, barH)
}

func buildNekoHubTitleBarLeading(c *ui.Context, s *app.State) ui.Element {
	cs := md3e.CurrentTheme(c).Colors
	return ui.Row(c.Key("title-nekohub-leading")).AlignItems(ui.Center).Gap(6).Children(func() {
		if s.NekoHub.View != nil {
			canGoBack := s.NekoHub.CanGoBack || s.NekoHub.View.Page().CanGoBack()
			if md3e.IconButton(c.Key("title-nekohub-back"), "返回上一页", symbols.ArrowBack.Draw, md3e.IconButtonOptions{
				Variant:  md3e.IconButtonStandard,
				Size:     tokens.SizeXS,
				Disabled: !canGoBack,
			}).Clicked() && canGoBack {
				s.NekoHub.View.Page().GoBack()
			}
		}
		ui.Row(c).
			Height(28).
			Padding(0, 10, 0, 10).
			Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
			Background(cs.SecondaryContainer.Alpha(0.75)).
			AlignItems(ui.Center).
			Gap(6).
			Children(func() {
				if bmp := assets.NekoHubBitmap(); bmp != nil {
					ui.Image(c.Key("title-nekohub-bmp"), bmp).Size(16, 16).Radius(4)
				} else {
					ui.Box(c).Size(15, 15).Draw(func(p *ui.Painter, r ui.Rect) {
						symbols.Verified.Draw(p, r, cs.OnSecondaryContainer)
					})
				}
				md3e.TextWith(c, "NekoHub", md3e.TextOptions{
					Role:       tokens.LabelLarge,
					Emphasized: true,
					Color:      cs.OnSecondaryContainer,
				})
			})
	})
}

// buildTitleBarTrailing 返回标题栏右侧的 NekoHub 刷新、同步、配色、主题与 AI 按钮。
func buildTitleBarTrailing(c *ui.Context, s *app.State, class md3e.WindowSizeClass) ui.Element {
	cs := md3e.CurrentTheme(c).Colors
	return ui.Row(c).AlignItems(ui.Center).Gap(6).Children(func() {
		if s.NavID == "nekohub" && s.NekoHub.UnsupportedReason == "" {
			if md3e.Button(c.Key("title-nekohub-reload"), "刷新", md3e.ButtonOptions{
				Variant:     md3e.ButtonText,
				Size:        tokens.SizeXS,
				LeadingIcon: symbols.Refresh.Draw,
				Label:       "刷新 NekoHub 页面",
			}).Clicked() {
				s.ReloadNekoHub()
			}
		}

		if s.NavID != "login" && s.Snapshot.LoggedIn() && class != md3e.WindowCompact {
			syncLabel := "同步"
			if s.Syncing {
				syncLabel = "同步中…"
			}
			syncBtn := md3e.Button(c.Key("title-sync-btn"), syncLabel, md3e.ButtonOptions{
				Variant:     md3e.ButtonText,
				Size:        tokens.SizeXS,
				LeadingIcon: symbols.Sync.Draw,
				Disabled:    s.Syncing,
				Label:       "同步教务数据",
			})
			if syncBtn.Clicked() {
				s.TriggerSync()
			}
			guideAnchor(c, s, "sync", syncBtn)
		}

		themeIcon := symbols.DarkMode.Draw
		themeLabel := "切换深色模式"
		if s.IsDark() {
			themeIcon = symbols.LightMode.Draw
			themeLabel = "切换浅色模式"
		}
		if md3e.IconButton(c.Key("title-theme-toggle"), themeLabel, themeIcon, md3e.IconButtonOptions{
			Variant: md3e.IconButtonStandard,
			Size:    tokens.SizeXS,
		}).Clicked() {
			if s.IsDark() {
				s.SetThemeMode(app.ThemeModeLight)
			} else {
				s.SetThemeMode(app.ThemeModeDark)
			}
		}

		// Compact windows have no sidebar, and the collapsed rail hides its AI
		// avatar. Keep one real avatar entry visible in the title bar there.
		if s.NavID != "login" && (class == md3e.WindowCompact || !s.SidebarExpanded) {
			aiBtn := ui.ButtonBase(c.Key("title-ai-toggle")).Size(40, 40).Shrink(0).Radius(999).
				AlignItems(ui.Center).Justify(ui.Center).Label("开关 AI 助手抽屉")
			if s.AISheetOpen {
				aiBtn.Background(cs.PrimaryContainer)
			} else if aiBtn.Hovered() {
				aiBtn.Background(cs.SurfaceContainer)
			}
			aiBtn.Children(func() {
				bmp, needsFrame := s.AssistantAvatarBitmap(c.Now())
				if needsFrame {
					c.AnimationFrame()
				}
				if bmp != nil {
					md3e.Image(c.Key("title-ai-avatar"), bmp, md3e.ImageOptions{Width: 32, Height: 32, Fit: ui.Contain, Label: "AI 助手"})
				} else {
					ui.Box(c).Size(20, 20).Draw(func(p *ui.Painter, r ui.Rect) { symbols.AutoAwesome.Draw(p, r, cs.Primary) })
				}
			})
			buildMascotSpeech(c, s, aiBtn, false)
			if aiBtn.Clicked() {
				s.AISheetOpen = !s.AISheetOpen
			}
		}
	})
}

// buildCustomTitleBar 在 Windows / Linux 上自绘标题栏，窗口按钮贴住右边缘。
func buildCustomTitleBar(c *ui.Context, s *app.State, cs tokens.ColorScheme, class md3e.WindowSizeClass, barH float32) ui.Element {
	root := ui.Row(c.Key("title-bar-shell")).
		FillWidth().
		Height(barH).
		Background(cs.Surface).
		AlignItems(ui.Center).
		FocusRing(false).
		DragWindow()
	root.Children(func() {
		if class != md3e.WindowCompact && s.NavID != "login" {
			ui.Row(c).Shrink(0).AlignItems(ui.Center).Gap(6).Padding(0, 8, 0, 8).Children(func() {
				buildSidebarToggle(c, s)
				if s.NavID == "nekohub" {
					buildNekoHubTitleBarLeading(c, s)
				}
			})
		} else if s.NavID == "nekohub" {
			ui.Box(c).Shrink(0).Padding(0, 8, 0, 8).Children(func() {
				buildNekoHubTitleBarLeading(c, s)
			})
		} else {
			ui.Box(c).Width(8).Shrink(0)
		}

		ui.Box(c).Grow(1).FillHeight().DragWindow()

		ui.Row(c).Shrink(0).AlignItems(ui.Center).Gap(4).Padding(0, 8, 0, 0).Children(func() {
			buildTitleBarTrailing(c, s, class)

			pinVariant := md3e.IconButtonStandard
			pinLabel := "置顶窗口"
			if s.Pinned {
				pinVariant = md3e.IconButtonTonal
				pinLabel = "取消置顶窗口"
			}
			if md3e.IconButton(c.Key("title-pin-toggle"), pinLabel, symbols.PushPin.Draw, md3e.IconButtonOptions{
				Variant: pinVariant,
				Size:    tokens.SizeXS,
			}).Clicked() {
				s.Pinned = !s.Pinned
				if s.Win != nil && !s.Win.IsDestroyed() {
					s.Win.SetAlwaysOnTop(s.Pinned)
				}
			}
		})

		buildWindowButtons(c, s, cs, barH)
	})
	return root
}

// buildWindowButtons 绘制贴住窗口右边缘的最小化/最大化/关闭按钮。
func buildWindowButtons(c *ui.Context, s *app.State, cs tokens.ColorScheme, barH float32) ui.Element {
	win := s.Win
	return ui.Row(c.Key("title-window-controls")).Shrink(0).FillHeight().AlignItems(ui.Center).Children(func() {
		control := func(key, label string, closeButton, maximizeButton bool, draw func(p *ui.Painter, r ui.Rect, ink ui.Color)) bool {
			btn := ui.ButtonBase(c.Key(key)).
				Size(46, barH).
				Shrink(0).
				FocusRing(false).
				Justify(ui.Center).
				AlignItems(ui.Center).
				Label(label)
			if maximizeButton {
				btn.MaximizeButton()
			}
			bg := ui.Transparent
			ink := cs.OnSurface
			if btn.Hovered() {
				if closeButton {
					bg = cs.Error
					ink = cs.OnError
				} else {
					bg = cs.SurfaceContainerHigh
				}
			}
			if bg.A > 0 {
				btn.Background(bg)
			}
			btn.Children(func() {
				ui.Box(c).Size(10, 10).Draw(func(p *ui.Painter, r ui.Rect) {
					draw(p, r, ink)
				})
			})
			return btn.Clicked()
		}

		if control("title-win-min", "最小化", false, false, func(p *ui.Painter, r ui.Rect, ink ui.Color) {
			cy := r.Y + r.H*0.5
			p.Line(r.X, cy, r.X+r.W, cy, 1, ink)
		}) && win != nil {
			win.Minimize()
		}

		maximized := win != nil && win.IsMaximized()
		if control("title-win-max", "最大化或还原", false, true, func(p *ui.Painter, r ui.Rect, ink ui.Color) {
			if maximized {
				p.Stroke(ui.Rect{X: r.X, Y: r.Y + 2, W: 7, H: 7}, ink, 0, 1)
				p.Stroke(ui.Rect{X: r.X + 2, Y: r.Y, W: 7, H: 7}, ink, 0, 1)
				return
			}
			p.Stroke(ui.Rect{X: r.X, Y: r.Y, W: r.W, H: r.H}, ink, 0, 1)
		}) && win != nil {
			win.ToggleMaximize()
		}

		// Painter.Line 只画水平/垂直线；叉号用 StrokePolyline 画斜线，
		// 并与最大化方框共用同一个 10×10 绘制区域，保证三个图标等大。
		if control("title-win-close", "关闭窗口", true, false, func(p *ui.Painter, r ui.Rect, ink ui.Color) {
			p.StrokePolyline([][2]float32{
				{r.X, r.Y},
				{r.X + r.W, r.Y + r.H},
			}, 1, ink)
			p.StrokePolyline([][2]float32{
				{r.X + r.W, r.Y},
				{r.X, r.Y + r.H},
			}, 1, ink)
		}) && win != nil {
			win.Close()
		}
	})
}

func buildNavigation(c *ui.Context, s *app.State, th *md3e.Theme) float32 {
	if md3e.WindowSizeClassOf(c) == md3e.WindowCompact {
		ids := []string{"dashboard", "timetable", "academic", "exams", "portal", "settings"}
		dests := []md3e.NavigationDestination{
			{Label: "概览", Icon: symbols.Dashboard.Draw},
			{Label: "课程表", Icon: symbols.CalendarToday.Draw},
			{Label: "学业", Icon: symbols.Analytics.Draw},
			{Label: "考试", Icon: symbols.Schedule.Draw},
			{Label: "门户", Icon: symbols.Public.Draw},
			{Label: "设置", Icon: symbols.Settings.Draw},
		}
		selected := -1
		for i, id := range ids {
			if s.NavID == id {
				selected = i
			}
		}
		md3e.NavigationBar(c, dests, md3e.NavigationBarOptions{
			Selected: &selected,
			Label:    "主导航",
			Changed: func(i int) {
				s.Navigate(ids[i])
			},
		})
		return 0
	}
	return buildSidebar(c, s, th)
}

func buildMainColumn(c *ui.Context, s *app.State, cs tokens.ColorScheme, sidebarW float32) {
	main := ui.Column(c).Fill().MinWidth(0).MinHeight(0).Background(cs.Surface)
	// Keep layout stable while the rail moves. Native WebViews cannot be
	// captured in a layer, and the docked sheet owns its own width.
	w, _ := c.Size()
	if sidebarW > sidebarCollapsedWidth && sidebarW < sidebarExpandedWidth && !s.AISheetOpen && s.NavID != "nekohub" && w >= 1000 {
		stable := w - sidebarCollapsedWidth
		main.Width(stable).Shrink(0).Cache().Scale((w-sidebarW)/stable, 1).TransformOrigin(0, 0)
	}
	main.Children(func() {
		// 会话过期 / 离线提示横幅（登录页本身不重复显示）
		if s.NavID != "login" && (s.Snapshot.SessionExpired() || (s.Query.Offline() && s.Snapshot.HasData())) {
			ui.Box(c).FillWidth().Padding(10, 18, 0, 18).Children(func() {
				title := "教务会话已过期（当前为离线缓存模式）"
				msg := fmt.Sprintf("上次同步：%s。您仍可离线查看课表与成绩，重新登录后可同步最新数据。", s.Query.LastSyncText())
				theme.WarningBanner(c, title, msg, "重新登录", func() {
					s.Navigate("login")
				})
			})
		}

		routeTrans := ui.TransitionFade
		md3e.RouterView(c.Key("main-router"), s.Router, func(r *ui.Route) {
			switch {
			case r.Match(app.RouteLogin):
				r.Title("登录教务系统")
				buildLoginView(c, s)
			case r.Match(app.RouteTimetable):
				r.Title("课程表")
				buildTimetableView(c, s)
			case r.Match(app.RouteAcademic):
				r.Title("学业中心")
				buildAcademicHubView(c, s)
			case r.Match(app.RouteExams):
				r.Title("考试日程")
				buildExamsView(c, s)
			case r.Match(app.RoutePlan):
				r.Title("培养方案")
				buildPlanView(c, s)
			case r.Match(app.RouteCourses):
				r.Title("我的课程")
				buildCoursesView(c, s)
			case r.Match(app.RoutePortal):
				r.Title("教务门户")
				buildPortalView(c, s)
			case r.Match(app.RouteNotices):
				r.Title("教学公告与校历")
				buildNoticesCalendarView(c, s)
			case r.Match(app.RouteProfile):
				r.Title("学籍档案")
				buildProfileView(c, s)
			case r.Match(app.RouteClassrooms):
				r.Title("空教室查询")
				buildClassroomsView(c, s)
			case r.Match(app.RouteEvaluation):
				r.Title("教学评教")
				buildEvaluationView(c, s)
			case r.Match(app.RouteElective):
				r.Title("选课中心")
				buildElectiveView(c, s)
			case r.Match(app.RouteProcess):
				r.Title("本科教学进程")
				buildProcessView(c, s)
			case r.Match(app.RouteResources):
				r.Title("资料查找")
				buildResourcesView(c, s)
			case r.Match(app.RouteCampusSites):
				r.Title("校园服务")
				buildCampusSitesView(c, s)
			case r.Match(app.RouteNekoHub):
				r.Title("NekoHub")
				buildNekoHubView(c, s)
			case r.Match(app.RouteAppearance):
				r.Title(s.T("desktop.appearance.title"))
				buildAppearanceView(c, s)
			case r.Match(app.RouteLanguage):
				r.Title(s.NavTitle("language"))
				buildLanguageSettingsView(c, s)
			case r.Match(app.RouteSettings):
				r.Title("设置")
				buildSettingsView(c, s)
			default:
				r.Title("概览")
				buildDashboardView(c, s)
			}
		}, md3e.RouterViewOptions{
			Transition: &routeTrans,
		}).Fill()

		// 顶栏底部羽化：内容滚动到标题栏下方时平滑渐隐，与 Android 端吸顶表头一致。
		ui.Box(c.Key("main-top-feather")).
			Absolute().Top(0).Left(0).Right(0).Height(14).
			IgnoreInput(true).
			LinearGradient(ui.LinearGradient{
				Angle: 180,
				Stops: []ui.GradientStop{
					{Color: cs.Surface, At: 0},
					{Color: cs.Surface.Alpha(0.72), At: 0.45},
					{Color: cs.Surface.Alpha(0), At: 1},
				},
			})
	})
}

func buildGlobalOverlays(c *ui.Context, s *app.State) {
	// 课程详情弹窗
	buildTimetableDetailDialog(c, s)
	// 门户文章与教学公告详情弹窗
	buildPortalDetailDialog(c, s)
	buildNoticeDetailDialog(c, s)
	// 全局版本更新提醒弹窗
	buildGlobalUpdateDialog(c, s)
	// 外部链接唤起的学生身份认证弹窗（不外显于侧边栏）
	buildOAuthDialogs(c, s)

	// Toast 队列
	for _, msg := range s.PendingToasts {
		msg.ShowClose = true
		md3e.PostSnackbar(c, msg)
	}
	s.PendingToasts = s.PendingToasts[:0]

	toastCorner := ui.AnchorBottomEnd
	md3e.ToastStack(c.Key("app-toast-stack"), md3e.ToastStackOptions{
		Corner:   &toastCorner,
		MaxWidth: 380,
	})
}

func pageContainer(c *ui.Context, scroll *ui.ScrollState, body func()) {
	ui.Scroll(c).Fill().TrackScroll(scroll).Children(func() {
		ui.Column(c).FillWidth().MinWidth(0).Padding(20, 24, 28, 24).Gap(16).Children(body)
	})
}

func buildGlobalUpdateDialog(c *ui.Context, s *app.State) {
	if !s.UpdateDialogOpen || !s.Update.Ready || !s.Update.Value.HasUpdate || s.Update.Value.Release == nil {
		return
	}
	release := s.Update.Value.Release
	cs := md3e.CurrentTheme(c).Colors

	theme.AlertDialog(c.Key("global-update-dialog"), &s.UpdateDialogOpen, md3e.AlertDialogOptions{
		Icon:           symbols.Download.Draw,
		Headline:       fmt.Sprintf("发现新版本 %s", release.Version),
		DismissOnScrim: true,
		Width:          520,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
					md3e.TextWith(c, nonEmptyText(release.Title, "BetterHRBUST 新版本已发布"), md3e.TextOptions{
						Role:       tokens.TitleSmall,
						Emphasized: true,
						Color:      cs.OnSurface,
					})
					theme.MetricPill(c, fmt.Sprintf("%s → %s", app.AppVersion, release.Version), theme.MetricPillOptions{
						ContainerColor: cs.PrimaryContainer,
						ContentColor:   cs.OnPrimaryContainer,
						Radius:         theme.RadiusBentoTag,
						TabularNums:    true,
					})
				})
				if release.Notes != "" {
					ui.Column(c).
						FillWidth().
						Background(cs.SurfaceContainerLow).
						Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
						Padding(14).
						Children(func() {
							md3e.TextWith(c, release.Notes, md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: cs.OnSurfaceVariant,
							})
						})
				}
				ui.Row(c).FillWidth().Justify(ui.Start).Children(func() {
					if md3e.Button(c.Key("global-update-ignore"), "忽略此版本", md3e.ButtonOptions{
						Variant: md3e.ButtonText,
						Size:    tokens.SizeXS,
					}).Clicked() {
						s.IgnoreUpdateVersion(release.Version)
					}
				})
			})
		},
		Dismiss: &md3e.DialogAction{
			Label: "稍后再说",
		},
		Confirm: &md3e.DialogAction{
			Label: "前往下载",
			OnClick: func() {
				// 特例：更新下载页改由系统默认浏览器打开，避免在应用内窗口下载安装包时受限。
				s.OpenInSystemBrowser(release.DownloadTarget())
			},
		},
	})
}
