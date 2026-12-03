package ui

import (
	"fmt"
	"runtime"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

// BuildView 是主窗口 ui.View 渲染入口。
func BuildView(s *app.State) func(c *ui.Context) {
	return func(c *ui.Context) {
		s.Services = c.Services()
		th := s.CurrentTheme()
		s.SyncWindowTheme(th)

		// 快捷键：Cmd/Ctrl + J 切换 AI 助手抽屉；Cmd/Ctrl + , 打开设置
		if c.Shortcut(ui.Cmd, ui.KeyJ) {
			s.AISheetOpen = !s.AISheetOpen
		}
		if c.Shortcut(ui.Cmd, ui.KeyComma) {
			s.Navigate("settings")
		}

		md3e.AnimatedThemeScope(c, th, func() {
			curTh := md3e.CurrentTheme(c)
			buildShell(c, s, curTh)
			buildGlobalOverlays(c, s)
		}).Fill()
	}
}

func buildShell(c *ui.Context, s *app.State, th *md3e.Theme) {
	cs := th.Colors
	class := md3e.WindowSizeClassOf(c)

	md3e.AppShell(c.Key("betterhrbust-shell"), func() {
		md3e.SideSheet(c.Key("ai-side-sheet"), &s.AISheetOpen, func() {
			buildMainColumn(c, s, cs)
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
			buildNavigation(c, s, th)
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

	opts := md3e.WindowTitleBarOptions{
		Title:              "",
		Height:             42,
		Background:         cs.Surface,
		Divider:            false,
		Window:             win,
		ShowWindowControls: showControls,
		Pinned:             &s.Pinned,
		Trailing: func() ui.Element {
			return ui.Row(c).AlignItems(ui.Center).Gap(6).Children(func() {
				if s.Snapshot.LoggedIn() && class != md3e.WindowCompact {
					syncLabel := "同步"
					if s.Syncing {
						syncLabel = "同步中…"
					}
					if md3e.Button(c.Key("title-sync-btn"), syncLabel, md3e.ButtonOptions{
						Variant:     md3e.ButtonText,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.Sync.Draw,
						Disabled:    s.Syncing,
						Label:       "同步教务数据",
					}).Clicked() {
						s.TriggerSync()
					}
				}

				monetVariant := md3e.IconButtonStandard
				if s.ThemePopoverOpen || s.ColorSource != theme.ColorSourceBrand {
					monetVariant = md3e.IconButtonTonal
				}
				monetBtn := md3e.IconButton(c.Key("title-monet-toggle"), "莫奈取色与主题配色", symbols.Palette.Draw, md3e.IconButtonOptions{
					Variant: monetVariant,
					Size:    tokens.SizeXS,
				})
				if monetBtn.Clicked() {
					s.ThemePopoverOpen = !s.ThemePopoverOpen
				}
				md3e.Popover(c.Key("title-monet-popover"), monetBtn, &s.ThemePopoverOpen, func() {
					buildMonetPopoverContent(c, s)
				}, md3e.PopoverOptions{
					Label:    "莫奈动态取色",
					MinWidth: 300,
					Placement: &md3e.PopoverPlacement{
						At:   ui.AnchorBottomEnd,
						Self: ui.AnchorTopEnd,
					},
				})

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

				if class == md3e.WindowCompact {
					aiVariant := md3e.ButtonTonal
					if s.AISheetOpen {
						aiVariant = md3e.ButtonFilled
					}
					if md3e.Button(c.Key("title-ai-toggle"), "AI", md3e.ButtonOptions{
						Variant:     aiVariant,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.AutoAwesome.Draw,
						Label:       "开关 AI 助手抽屉",
					}).Clicked() {
						s.AISheetOpen = !s.AISheetOpen
					}
				}
			})
		},
	}
	if class != md3e.WindowCompact {
		opts.Leading = func() ui.Element {
			return buildSidebarToggle(c, s)
		}
	}
	return md3e.WindowTitleBar(c, opts)
}

func buildNavigation(c *ui.Context, s *app.State, th *md3e.Theme) {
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
		return
	}
	buildSidebar(c, s, th)
}

func buildMainColumn(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	ui.Column(c).Fill().MinWidth(0).MinHeight(0).Background(cs.Surface).Children(func() {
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
				r.Title("智能课程表")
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
			case r.Match(app.RouteProcess):
				r.Title("本科教学进程")
				buildProcessView(c, s)
			case r.Match(app.RouteResources):
				r.Title("资料查找")
				buildResourcesView(c, s)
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

	// Toast 队列
	for _, msg := range s.PendingToasts {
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
