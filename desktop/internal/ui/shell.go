package ui

import (
	"fmt"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"runtime"
	"strings"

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
			Header: func() { buildAIHeader(c, s) },
			Footer: func() { buildAIComposer(c, s) },
		}).Fill()

	}, md3e.AppShellOptions{
		Layout: md3e.TopBarAcross,
		TitleBar: func() {
			buildTitleBar(c, s, class)
		},
		Navigation: func() {
			buildNavigation(c, s, th)
		},
	})
}

func buildTitleBar(c *ui.Context, s *app.State, class md3e.WindowSizeClass) ui.Element {
	var win md3e.WindowController
	if s.Win != nil {
		win = s.Win
	}
	showControls := win != nil && (runtime.GOOS != "darwin" || c.TitleBar().Height <= 0)
	title := "BetterHRBUST"
	if pageTitle := app.NavTitle(s.NavID); pageTitle != "" {
		title = "BetterHRBUST · " + pageTitle
	}

	return md3e.WindowTitleBar(c, md3e.WindowTitleBarOptions{
		Title:              title,
		Height:             42,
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
	})
}

func buildNavigation(c *ui.Context, s *app.State, th *md3e.Theme) {
	cs := th.Colors
	groups := []md3e.NavGroup{
		{
			ID:    "core",
			Label: "常用",
			Items: []md3e.NavItem{
				{ID: "dashboard", Label: "概览", Icon: symbols.Dashboard.Draw},
				{ID: "timetable", Label: "课程表", Icon: symbols.CalendarToday.Draw},
				{ID: "academic", Label: "学业中心", Icon: symbols.Analytics.Draw},
			},
		},
		{
			ID:    "campus",
			Label: "教务",
			Items: []md3e.NavItem{
				{ID: "plan", Label: "培养方案", Icon: symbols.Checklist.Draw},
				{ID: "courses", Label: "我的课程", Icon: symbols.Bookmark.Draw},
				{ID: "portal", Label: "教务门户", Icon: symbols.Public.Draw},
				{ID: "notices", Label: "公告校历", Icon: symbols.Notifications.Draw},
			},
		},
		{
			ID: "tools", Label: "教务工具",
			Items: []md3e.NavItem{
				{ID: "classrooms", Label: "空教室查询", Icon: symbols.Explore.Draw},
				{ID: "evaluation", Label: "教学评教", Icon: symbols.Star.Draw},
				{ID: "process", Label: "教学进程", Icon: symbols.Schedule.Draw},
				{ID: "resources", Label: "资料查找", Icon: symbols.Search.Draw},
			},
		},
		{
			ID:    "account",
			Label: "个人",
			Items: []md3e.NavItem{
				{ID: "profile", Label: "学籍档案", Icon: symbols.AccountCircle.Draw},
				{ID: "settings", Label: "设置", Icon: symbols.Settings.Draw},
			},
		},
	}

	md3e.NavigationSidebar(c.Key("main-nav-sidebar"), &s.NavID, groups, md3e.SidebarOptions{
		Label:         "主导航",
		Expanded:      &s.SidebarExpanded,
		IconOnlyWidth: 60,
		OnSelected: func(id string) {
			s.Navigate(id)
		},
		Header: func() {
			if s.SidebarExpanded {
				ui.Row(c).FillWidth().Padding(10, 10, 6, 10).Gap(10).AlignItems(ui.Center).Children(func() {
					if logo := assets.AppLogoBitmap(); logo != nil {
						md3e.Image(c.Key("sidebar-logo"), logo, md3e.ImageOptions{
							Width:       34,
							Height:      34,
							Fit:         ui.Cover,
							Radius:      10,
							HasRadius:   true,
							BorderWidth: 1,
							BorderColor: cs.OutlineVariant.Alpha(0.55),
							Label:       "BetterHRBUST",
						})
					}
					ui.Column(c).MinWidth(0).Grow(1).Gap(2).Children(func() {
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
			} else {
				ui.Box(c).FillWidth().Padding(8, 0, 4, 0).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
					if logo := assets.AppLogoBitmap(); logo != nil {
						md3e.Image(c.Key("sidebar-logo"), logo, md3e.ImageOptions{
							Width:       34,
							Height:      34,
							Fit:         ui.Cover,
							Radius:      10,
							HasRadius:   true,
							BorderWidth: 1,
							BorderColor: cs.OutlineVariant.Alpha(0.55),
							Label:       "BetterHRBUST",
						})
					}
				})
			}
		},
		Footer: func() {
			buildSidebarFooter(c, s, cs)
		},
	})
}

func buildSidebarFooter(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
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

	align := ui.Center
	if s.SidebarExpanded {
		align = ui.Stretch
	}
	ui.Column(c).FillWidth().Gap(8).AlignItems(align).Children(func() {
		if s.SidebarExpanded {
			// 用户头像卡片（与侧栏整宽对齐）
			md3e.Card(c.Key("sidebar-user-card"), func() {
				ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Children(func() {
					md3e.Avatar(c.Key("sidebar-user-avatar"), md3e.AvatarOptions{
						Text:  displayName,
						Size:  34,
						Shape: theme.OrganicPolygon(theme.OrganicCookie9Sided),
						Tone:  md3e.TonePrimary,
					})
					ui.Column(c).Grow(1).MinWidth(0).Gap(1).Children(func() {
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
					ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
						symbols.ChevronRight.Draw(p, r, cs.OnSurfaceVariant)
					})
				})
			}, md3e.CardOptions{
				Variant:        md3e.CardFilled,
				ContainerColor: cs.SurfaceContainerHigh,
				Padding:        10,
				Radius:         theme.RadiusLarge,
				PressedScale:   0.975,
				Label:          "用户账号状态",
				OnClick: func() {
					s.Navigate("login")
				},
			}).FillWidth()

			// 底部快捷行：AI 助手 + 折叠切换
			ui.Row(c).FillWidth().Gap(6).AlignItems(ui.Center).Children(func() {
				aiBtn := md3e.Card(c.Key("sidebar-ai-trigger"), func() {
					ui.Row(c).FillWidth().Gap(8).AlignItems(ui.Center).Children(func() {
						if bmp := assets.AICopilotBitmap(); bmp != nil {
							md3e.Avatar(c.Key("sidebar-ai-avatar"), md3e.AvatarOptions{
								Image: bmp,
								Size:  22,
								Label: "AI 助手",
							})
						}
						md3e.TextWith(c, "AI 学业助手", md3e.TextOptions{
							Role:       tokens.LabelMedium,
							Emphasized: true,
							Color:      cs.OnPrimaryContainer,
							MaxLines:   1,
						})
					})
				}, md3e.CardOptions{
					Variant:        md3e.CardFilled,
					ContainerColor: cs.PrimaryContainer,
					ContentColor:   cs.OnPrimaryContainer,
					Padding:        8,
					Radius:         theme.RadiusMedium,
					PressedScale:   0.975,
					Label:          "打开 AI 学业助手",
					OnClick: func() {
						s.AISheetOpen = !s.AISheetOpen
					},
				})
				aiBtn.Grow(1)

				if md3e.IconButton(c.Key("sidebar-collapse-btn"), "折叠导航栏", symbols.MenuOpen.Draw, md3e.IconButtonOptions{
					Variant: md3e.IconButtonStandard,
					Size:    tokens.SizeXS,
				}).Clicked() {
					s.SidebarExpanded = false
				}
			})
		} else {
			if md3e.IconButton(c.Key("sidebar-ai-mini"), "开关 AI 学业助手", symbols.AutoAwesome.Draw, md3e.IconButtonOptions{
				Variant: md3e.IconButtonTonal,
				Size:    tokens.SizeXS,
			}).Clicked() {
				s.AISheetOpen = !s.AISheetOpen
			}
			if md3e.IconButton(c.Key("sidebar-user-mini"), displayName, symbols.AccountCircle.Draw, md3e.IconButtonOptions{
				Variant: md3e.IconButtonStandard,
				Size:    tokens.SizeXS,
			}).Clicked() {
				s.Navigate("login")
			}
			if md3e.IconButton(c.Key("sidebar-expand-btn"), "展开导航栏", symbols.Menu.Draw, md3e.IconButtonOptions{
				Variant: md3e.IconButtonStandard,
				Size:    tokens.SizeXS,
			}).Clicked() {
				s.SidebarExpanded = true
			}
		}
	})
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
