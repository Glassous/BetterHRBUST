package ui

import (
	"fmt"
	"math"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/shape"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func clamp01(v float64) float64 {
	if math.IsNaN(v) || v < 0 {
		return 0
	}
	if v > 1 {
		return 1
	}
	return v
}

func examDaysUntil(rawTime string, today academic.Date) (int, bool) {
	parsed, ok := academic.ParseExamTime(rawTime)
	if !ok {
		return 0, false
	}
	return int(parsed.Date.DayNumber() - today.DayNumber()), true
}

func buildDashboardView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	summary := s.Query.Summary(query.Options{})
	planData := s.Query.Plan(query.Options{})
	noticesData := s.Query.Notices(query.Options{})

	totalWeeks := 20
	if summary.Semester.TeachingWeeks != nil && *summary.Semester.TeachingWeeks > 0 {
		totalWeeks = *summary.Semester.TeachingWeeks
	}
	curWeek := 0
	if summary.Semester.TeachingWeek != nil {
		curWeek = *summary.Semester.TeachingWeek
	}

	pageContainer(c, &s.DashboardScroll, func() {
		// 1. 顶部编辑式问候栏（命中节日彩蛋时替换左侧日期与「概览」为图片+祝福；右：上次同步 + 刷新/登录）
		festivalMeta, hasFestival := query.FestivalThemeByID(query.ActiveFestivalOn(s.Clock.Today))
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.End).Wrap().Gap(12).Children(func() {
			if hasFestival {
				ui.Row(c).Grow(1).MinWidth(0).Gap(14).AlignItems(ui.Center).Children(func() {
					if bmp := assets.FestivalBitmap(festivalMeta.ID); bmp != nil {
						md3e.Image(c.Key("dash-festival-egg-img-"+festivalMeta.ID), bmp, md3e.ImageOptions{
							Width:  84,
							Height: 77,
							Fit:    ui.Contain,
						})
					}
					ui.Column(c).Grow(1).MinWidth(0).Gap(4).Children(func() {
						md3e.HeadlineText(c, festivalMeta.Title, md3e.TextOptions{
							Role:       tokens.HeadlineSmall,
							Emphasized: true,
							Color:      cs.OnBackground,
						})
						md3e.BodyText(c, festivalMeta.Subtitle, md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cs.OnSurfaceVariant,
						})
					})
				})
			} else {
				ui.Column(c).Grow(1).MinWidth(0).Gap(4).Children(func() {
					name := strings.TrimSpace(summary.Profile.RealName)
					greet := app.GreetingText(s.Clock.MinuteOfDay)
					if name != "" {
						greet += "，" + name
					}
					dateLine := fmt.Sprintf("%s · %s (%s)", greet, summary.Date, query.WeekdayNames[s.Clock.Today.Weekday()])
					md3e.LabelText(c, dateLine, md3e.TextOptions{
						Role:        tokens.LabelLarge,
						Emphasized:  true,
						Color:       cs.Primary,
						TabularNums: true,
					})
					ui.Row(c).Gap(10).AlignItems(ui.Center).Wrap().Children(func() {
						md3e.HeadlineText(c, "概览", md3e.TextOptions{
							Role:       tokens.HeadlineMedium,
							Emphasized: true,
							Color:      cs.OnBackground,
						})
						if summary.Semester.Label != nil {
							weekText := *summary.Semester.Label
							if summary.Semester.TeachingWeek != nil {
								weekText = fmt.Sprintf("%s · 第 %d 周", *summary.Semester.Label, *summary.Semester.TeachingWeek)
							} else if summary.Semester.Holiday {
								weekText = *summary.Semester.Label + " · 假期"
							}
							theme.MetricPill(c, weekText, theme.MetricPillOptions{
								ContainerColor: cs.PrimaryContainer,
								ContentColor:   cs.OnPrimaryContainer,
								Icon:           symbols.CalendarToday.Draw,
								TabularNums:    true,
							})
						}
					})
				})
			}

			ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Shrink(0).Children(func() {
				if s.Snapshot.LoggedIn() {
					dotColor := theme.SuccessColorsFor(th).Accent
					syncCaption := "上次同步 " + s.Query.LastSyncText()
					if s.Syncing {
						dotColor = cs.Primary
						syncCaption = "正在同步教务数据…"
					} else if s.Snapshot.SessionExpired() || s.Query.Offline() {
						dotColor = theme.WarningColorsFor(th).Accent
					}
					md3e.Card(c.Key("dash-sync-status"), func() {
						ui.Row(c).Padding(0, 6, 0, 4).Gap(8).AlignItems(ui.Center).Children(func() {
							ui.Box(c).Size(7, 7).Radius(4).Background(dotColor).Shrink(0)
							md3e.LabelText(c, syncCaption, md3e.TextOptions{
								Role:        tokens.LabelMedium,
								Color:       cs.OnSurfaceVariant,
								TabularNums: true,
								MaxLines:    1,
							})
							refreshCol := cs.OnSurfaceVariant.Alpha(0.82)
							ui.Box(c).Size(14, 14).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.Refresh.Draw(p, r, refreshCol)
							})
						})
					}, md3e.CardOptions{
						Variant:        md3e.CardFilled,
						ContainerColor: cs.SurfaceContainerHigh,
						Hairline:       !th.Dark,
						HairlineColor:  cs.OutlineVariant.Alpha(0.55),
						Padding:        7,
						Radius:         theme.RadiusPill,
						PressedScale:   0.975,
						Disabled:       s.Syncing,
						Label:          "刷新同步教务数据",
						OnClick: func() {
							s.TriggerSync()
						},
					})
				} else {
					if s.Snapshot.HasData() {
						md3e.LabelText(c, "离线缓存 · "+s.Query.LastSyncText(), md3e.TextOptions{
							Role:        tokens.LabelSmall,
							Color:       cs.OnSurfaceVariant,
							TabularNums: true,
						})
					}
					if md3e.Button(c.Key("dash-login-btn"), "登录教务", md3e.ButtonOptions{
						Variant:     md3e.ButtonFilled,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.VpnKey.Draw,
					}).Clicked() {
						s.Navigate("login")
					}
				}
			})
		})

		// 2. 今日课程焦点 Hero 卡（有课采用下一节课黄金角主题色；无课/假期提供双快捷入口）
		buildDashboardTodayHero(c, s, th, summary)

		// 3. 核心 Bento 瀑布流（6 张业务卡，桌面 3 列 / 中屏 2 列 / 窄屏 1 列）
		md3e.BentoGrid(c.Key("dash-main-bento"), func() {
			// 卡片 A：总 GPA（五分制）
			buildDashboardGPACard(c, s, cs, summary)

			// 卡片 B：学期进度
			buildDashboardSemesterCard(c, s, cs, summary, curWeek, totalWeeks)

			// 卡片 C：近期考试倒计时
			buildDashboardExamCard(c, s, th, summary)

			// 卡片 D：培养方案学分（严禁在 RequiredTotal<=0 时回退为 100%）
			buildDashboardPlanCreditsCard(c, s, cs, planData)

			// 卡片 E：学业口径核对
			buildDashboardAuditCard(c, s, th, summary)

			// 卡片 F：最新教务通知
			buildDashboardNoticesCard(c, s, cs, noticesData)
		}, md3e.BentoGridOptions{
			CompactColumns:  1,
			MediumColumns:   2,
			ExpandedColumns: 3,
			Gap:             14,
			Label:           "学业核心指标网格",
		})

		// 4. 快捷入口矩阵（对齐 Web compactTools + 高频教务工具）
		theme.SectionHeader(c, "常用学业与校园工具", "高频教务入口与离线查询工具", func() {
			if md3e.Button(c.Key("dash-open-jwzx"), "打开教务官网", md3e.ButtonOptions{
				Variant:      md3e.ButtonText,
				Size:         tokens.SizeXS,
				TrailingIcon: symbols.OpenInNew.Draw,
			}).Clicked() {
				s.OpenExternal(s.Config.EffectiveAcademicBase())
			}
		})

		type quickTile struct {
			id       string
			title    string
			subtitle string
			icon     md3e.IconDraw
			organic  theme.OrganicKind
			route    string
			tone     int // 0=primary, 1=secondary, 2=tertiary
		}
		tiles := []quickTile{
			{id: "classrooms", title: "空教室查询", subtitle: "实时查找空闲自习室", icon: symbols.Explore.Draw, organic: theme.OrganicArch, route: "classrooms", tone: 0},
			{id: "process", title: "教学进程", subtitle: "周次、实习、考试与放假", icon: symbols.Schedule.Draw, organic: theme.OrganicCookie9Sided, route: "process", tone: 2},
			{id: "evaluation", title: "教学评教", subtitle: "问卷配置与批量核对", icon: symbols.Star.Draw, organic: theme.OrganicSoftBurst, route: "evaluation", tone: 1},
			{id: "resources", title: "资料查找", subtitle: "教务公开文档与附件", icon: symbols.FolderOpen.Draw, organic: theme.OrganicClover4Leaf, route: "resources", tone: 0},
			{id: "plan", title: "培养方案", subtitle: "毕业学分与课组进度", icon: symbols.Checklist.Draw, organic: theme.OrganicArch, route: "plan", tone: 1},
			{id: "courses", title: "我的课程", subtitle: "本学期名录与全校课库", icon: symbols.Bookmark.Draw, organic: theme.OrganicCookie9Sided, route: "courses", tone: 2},
			{id: "portal", title: "教务门户", subtitle: "通知新闻与原站入口", icon: symbols.Public.Draw, organic: theme.OrganicSoftBurst, route: "portal", tone: 0},
			{id: "course-lib", title: "全校开课查询", subtitle: "按课程名或课程号检索", icon: symbols.Search.Draw, organic: theme.OrganicClover4Leaf, route: "course-lib", tone: 1},
		}

		md3e.BentoGrid(c.Key("dash-quick-matrix"), func() {
			for _, item := range tiles {
				item := item
				badgeBg, badgeFg := cs.PrimaryContainer, cs.OnPrimaryContainer
				switch item.tone {
				case 1:
					badgeBg, badgeFg = cs.SecondaryContainer, cs.OnSecondaryContainer
				case 2:
					badgeBg, badgeFg = cs.TertiaryContainer, cs.OnTertiaryContainer
				}
				theme.TonalSurfaceCard(c.Key("dash-tile-"+item.id), func() {
					ui.Row(c).FillWidth().Gap(12).AlignItems(ui.Center).Children(func() {
						theme.OrganicIconBadge(c, item.icon, theme.OrganicIconBadgeOptions{
							Shape:          item.organic,
							Size:           42,
							ContainerColor: badgeBg,
							IconColor:      badgeFg,
						})
						ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
							md3e.TitleText(c, item.title, md3e.TextOptions{
								Role:       tokens.TitleSmall,
								Emphasized: true,
								Color:      cs.OnSurface,
								MaxLines:   1,
							})
							md3e.LabelText(c, item.subtitle, md3e.TextOptions{
								Role:     tokens.LabelSmall,
								Color:    cs.OnSurfaceVariant,
								MaxLines: 1,
							})
						})
						ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
							symbols.ChevronRight.Draw(p, r, cs.OnSurfaceVariant.Alpha(0.75))
						})
					})
				}, theme.TonalSurfaceCardOptions{
					Padding:        14,
					Radius:         theme.RadiusLargeIncreased,
					ContainerColor: cs.SurfaceContainer,
					Label:          item.title,
					OnClick: func() {
						s.Navigate(item.route)
					},
				})
			}
		}, md3e.BentoGridOptions{
			CompactColumns:  2,
			MediumColumns:   2,
			ExpandedColumns: 4,
			Gap:             12,
			Label:           "快捷入口矩阵",
		})

		// GPA 计算口径说明弹窗
		buildDashboardGPAHelpDialog(c, s)
	})
}

func buildDashboardTodayHero(c *ui.Context, s *app.State, th *md3e.Theme, summary query.SummaryData) {
	cs := th.Colors
	displayCourses := summary.TodayCourses
	isTomorrowMode := false
	var adv query.ScheduleAdvanceStatus
	if len(displayCourses) == 0 {
		adv = s.Query.ScheduleAdvance(s.Clock.Today, s.Clock.MinuteOfDay)
		if !summary.Semester.Holiday && !adv.SemesterCoursesFinished && adv.HasNextDayWeek && len(adv.NextDayCourses) > 0 {
			displayCourses = adv.NextDayCourses
			isTomorrowMode = true
		}
	}

	if len(displayCourses) == 0 {
		rawTable := s.Snapshot.Timetable(false)
		hasTableData := len(rawTable.Cells) > 0 || len(rawTable.Unarranged) > 0 || len(s.Snapshot.CustomCourses()) > 0
		isHolidayEgg := hasTableData && (summary.Semester.Holiday || adv.SemesterCoursesFinished) && !adv.HasUpcomingExams
		theme.TonalSurfaceCard(c.Key("dash-today-hero"), func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(16).Children(func() {
				ui.Row(c).Grow(1).MinWidth(240).Gap(16).AlignItems(ui.Center).Children(func() {
					if isHolidayEgg {
						bmp := assets.HolidaySummerBitmap()
						if adv.HolidaySeason == "winter" {
							bmp = assets.HolidayWinterBitmap()
						}
						if bmp != nil {
							md3e.Image(c.Key("dash-holiday-egg-img"), bmp, md3e.ImageOptions{
								Width:  110,
								Height: 88,
								Fit:    ui.Contain,
							})
						} else {
							theme.OrganicIconBadge(c, symbols.CalendarToday.Draw, theme.OrganicIconBadgeOptions{
								Shape:          theme.OrganicClover4Leaf,
								Size:           50,
								ContainerColor: cs.PrimaryContainer,
								IconColor:      cs.OnPrimaryContainer,
							})
						}
					} else {
						theme.OrganicIconBadge(c, symbols.CalendarToday.Draw, theme.OrganicIconBadgeOptions{
							Shape:          theme.OrganicClover4Leaf,
							Size:           50,
							ContainerColor: cs.PrimaryContainer,
							IconColor:      cs.OnPrimaryContainer,
						})
					}
					ui.Column(c).Grow(1).MinWidth(0).Gap(4).Children(func() {
						ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
							title := "今日课程已全部结束"
							if isHolidayEgg || summary.Semester.Holiday || adv.SemesterCoursesFinished {
								title = "假期快乐"
							}
							md3e.TitleText(c, title, md3e.TextOptions{
								Role:       tokens.TitleMedium,
								Emphasized: true,
								Color:      cs.OnSurface,
							})
							if !isHolidayEgg {
								theme.MetricPill(c, "今日课程焦点", theme.MetricPillOptions{
									ContainerColor: cs.SurfaceContainerHigh,
									ContentColor:   cs.OnSurfaceVariant,
									Radius:         theme.RadiusBentoTag,
								})
							}
						})
						sub := "放松一下，或提前浏览本周课表与空教室自习"
						if isHolidayEgg {
							if adv.HolidaySeason == "winter" {
								sub = "去享受寒假吧"
							} else {
								sub = "去享受暑假吧"
							}
						} else if summary.Semester.Holiday {
							sub = "当前不在教学周内，可前往课表或成绩页核对下学期安排"
						} else if adv.SemesterCoursesFinished {
							sub = "本学期课程已全部结束，祝你假期快乐！"
						}
						md3e.BodyText(c, sub, md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cs.OnSurfaceVariant,
						})
					})
				})

				ui.Row(c).Gap(8).AlignItems(ui.Center).Shrink(0).Children(func() {
					if md3e.Button(c.Key("dash-empty-classroom"), "自习教室", md3e.ButtonOptions{
						Variant:     md3e.ButtonOutlined,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.Explore.Draw,
					}).Clicked() {
						s.Navigate("classrooms")
					}
					if md3e.Button(c.Key("dash-empty-timetable"), "完整课表", md3e.ButtonOptions{
						Variant:     md3e.ButtonTonal,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.CalendarToday.Draw,
					}).Clicked() {
						s.Navigate("timetable")
					}
				})
			})
		}, theme.TonalSurfaceCardOptions{
			Padding:        22,
			Radius:         theme.RadiusHero,
			ContainerColor: cs.SurfaceContainer,
			Label:          "今日课程焦点，点击进入课程表",
		})
		return
	}

	first := displayCourses[0]
	ckey := academic.CourseKeyOfCell(first)
	cc := s.Palette.CardColors(ckey, th.Dark, false)
	slotText := academic.CombineSlotTime(first.SectionIndex)
	if first.CustomTime != "" {
		slotText = first.CustomTime
	}
	if slotText == "" {
		slotText = first.SectionLabel
	}

	theme.BentoAccentCard(c.Key("dash-today-hero"), func() {
		ui.Column(c).FillWidth().Gap(14).Children(func() {
			// 顶栏：状态点 + 下一节 + 时间段胶囊 + 类型标签 | 今日课程焦点 + N 节待上
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
				ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
					ui.Box(c).Size(9, 9).Radius(5).Background(cc.Accent).Shrink(0)
					leadLabel := "下一节"
					if isTomorrowMode {
						leadLabel = "明日第一节"
					}
					md3e.LabelText(c, leadLabel, md3e.TextOptions{
						Role:       tokens.LabelLarge,
						Emphasized: true,
						Color:      cc.Content,
					})
					if slotText != "" {
						theme.MetricPill(c, slotText, theme.MetricPillOptions{
							ContainerColor: cc.Content.Alpha(0.11),
							ContentColor:   cc.Content,
							Icon:           symbols.Schedule.Draw,
							TabularNums:    true,
						})
					}
					if first.Category == "lab" {
						theme.MetricPill(c, "实验", theme.MetricPillOptions{
							ContainerColor: cs.TertiaryContainer,
							ContentColor:   cs.OnTertiaryContainer,
						})
					} else if first.IsCustom {
						theme.MetricPill(c, "自定", theme.MetricPillOptions{
							ContainerColor: cs.TertiaryContainer,
							ContentColor:   cs.OnTertiaryContainer,
						})
					}
					if first.IsRescheduled {
						theme.MetricPill(c, "调课", theme.MetricPillOptions{
							ContainerColor: cs.SecondaryContainer,
							ContentColor:   cs.OnSecondaryContainer,
						})
					}
				})

				ui.Row(c).Gap(6).AlignItems(ui.Center).Shrink(0).Children(func() {
					focusLabel := "今日课程焦点"
					countText := fmt.Sprintf("%d 节待上", len(displayCourses))
					if isTomorrowMode {
						focusLabel = "明日课程预告"
						countText = fmt.Sprintf("明日 %d 节", len(displayCourses))
					}
					md3e.LabelText(c, focusLabel, md3e.TextOptions{
						Role:  tokens.LabelSmall,
						Color: cc.Content.Alpha(0.70),
					})
					theme.MetricPill(c, countText, theme.MetricPillOptions{
						ContainerColor: cc.Content.Alpha(0.14),
						ContentColor:   cc.Content,
						TabularNums:    true,
					})
				})
			})

			// 主体：大号课程名 + 地点 / 教师 / 周次
			ui.Column(c).FillWidth().Gap(6).Children(func() {
				md3e.HeadlineText(c, first.CourseName, md3e.TextOptions{
					Role:       tokens.HeadlineSmall,
					Emphasized: true,
					Color:      cc.Content,
					MaxLines:   2,
				})
				ui.Row(c).FillWidth().Gap(14).AlignItems(ui.Center).Wrap().Children(func() {
					if first.Location != "" {
						ui.Row(c).Gap(5).AlignItems(ui.Center).Children(func() {
							col := cc.Content.Alpha(0.86)
							ui.Box(c).Size(15, 15).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.NearMe.Draw(p, r, col)
							})
							md3e.BodyText(c, first.Location, md3e.TextOptions{
								Role:       tokens.BodyMedium,
								Emphasized: true,
								Color:      col,
							})
						})
					}
					if first.Teacher != "" {
						ui.Row(c).Gap(5).AlignItems(ui.Center).Children(func() {
							col := cc.Content.Alpha(0.82)
							ui.Box(c).Size(15, 15).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.Person.Draw(p, r, col)
							})
							md3e.BodyText(c, first.Teacher, md3e.TextOptions{
								Role:  tokens.BodyMedium,
								Color: col,
							})
						})
					}
					if first.Weeks != "" {
						md3e.LabelText(c, first.Weeks, md3e.TextOptions{
							Role:        tokens.LabelMedium,
							Color:       cc.Content.Alpha(0.74),
							TabularNums: true,
						})
					}
				})
			})

			// 下方分割线：后续 2 节紧凑预告
			if len(displayCourses) > 1 {
				ui.Box(c).FillWidth().Height(1).Background(cc.Content.Alpha(0.16))
				ui.Column(c).FillWidth().Gap(6).Children(func() {
					limit := min(len(displayCourses), 3)
					for i := 1; i < limit; i++ {
						later := displayCourses[i]
						laterSlot := academic.CombineSlotTime(later.SectionIndex)
						if later.CustomTime != "" {
							laterSlot = later.CustomTime
						}
						if laterSlot == "" {
							laterSlot = later.SectionLabel
						}
						ui.Row(c.Key(fmt.Sprintf("dash-course-%d", i))).
							FillWidth().
							Justify(ui.SpaceBetween).
							AlignItems(ui.Center).
							Gap(10).
							Children(func() {
								ui.Row(c).Grow(1).MinWidth(0).Gap(10).AlignItems(ui.Center).Children(func() {
									md3e.LabelText(c, laterSlot, md3e.TextOptions{
										Role:        tokens.LabelMedium,
										Emphasized:  true,
										Color:       cc.Content.Alpha(0.76),
										TabularNums: true,
									})
									md3e.BodyText(c, later.CourseName, md3e.TextOptions{
										Role:       tokens.BodyMedium,
										Emphasized: true,
										Color:      cc.Content,
										MaxLines:   1,
									})
								})
								if later.Location != "" {
									md3e.LabelText(c, later.Location, md3e.TextOptions{
										Role:     tokens.LabelSmall,
										Color:    cc.Content.Alpha(0.76),
										MaxLines: 1,
									})
								}
							})
					}
					if len(displayCourses) > 3 {
						md3e.LabelText(c, fmt.Sprintf("还有 %d 节课程 · 点击查看完整课表", len(displayCourses)-3), md3e.TextOptions{
							Role:  tokens.LabelSmall,
							Color: cc.Content.Alpha(0.72),
						})
					}
				})
			}
		})
	}, theme.BentoAccentCardOptions{
		ContainerColor: cc.Container,
		ContentColor:   cc.Content,
		WatermarkColor: cc.Accent.Alpha(0.14),
		Shape:          theme.OrganicSoftBurst,
		Corner:         shape.CornerTopRight,
		ShapeScale:     0.92,
		Radius:         theme.RadiusHero,
		Padding:        22,
		Label:          "今日课程焦点，点击进入课程表",
		OnClick: func() {
			s.Navigate("timetable")
		},
	})
}

func buildDashboardGPACard(c *ui.Context, s *app.State, cs tokens.ColorScheme, summary query.SummaryData) {
	stats := summary.Stats
	theme.BentoAccentCard(c.Key("dash-gpa-card"), func() {
		ui.Column(c).FillWidth().Gap(12).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(6).Children(func() {
				md3e.TitleText(c, "总 GPA（五分制）", md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
					Color:      cs.OnPrimaryContainer,
				})
				ui.Row(c).Gap(4).AlignItems(ui.Center).Shrink(0).Children(func() {
					theme.MetricPill(c, fmt.Sprintf("均分 %.1f", stats.WeightedAvg), theme.MetricPillOptions{
						ContainerColor: cs.OnPrimaryContainer.Alpha(0.11),
						ContentColor:   cs.OnPrimaryContainer,
						Radius:         theme.RadiusBentoTag,
						TabularNums:    true,
					})
					if md3e.IconButton(c.Key("dash-gpa-help-btn"), "GPA 计算口径说明", symbols.HelpOutline.Draw, md3e.IconButtonOptions{
						Variant: md3e.IconButtonStandard,
						Size:    tokens.SizeXS,
					}).Clicked() {
						s.DashboardGpaHelpOpen = true
					}
				})
			})

			ui.Row(c).Gap(6).AlignItems(ui.End).Children(func() {
				md3e.DisplayText(c, fmt.Sprintf("%.2f", stats.GPA), md3e.TextOptions{
					Role:        tokens.DisplaySmall,
					Emphasized:  true,
					Color:       cs.OnPrimaryContainer,
					TabularNums: true,
				})
				md3e.LabelText(c, "/ 5.0", md3e.TextOptions{
					Role:        tokens.LabelLarge,
					Color:       cs.OnPrimaryContainer.Alpha(0.68),
					TabularNums: true,
				})
			})

			md3e.LinearWavyProgress(c.Key("dash-gpa-progress"), clamp01(stats.GPA/5.0), md3e.ProgressOptions{
				Label:     "GPA 进度",
				Thickness: 5,
			})

			md3e.LabelText(c, fmt.Sprintf("必修已修 %s 学分 · 共 %d 门 · 优秀率 %d%%", app.FormatCredits(stats.TotalCredits), stats.CourseCount, stats.ExcellentRate), md3e.TextOptions{
				Role:        tokens.LabelSmall,
				Color:       cs.OnPrimaryContainer.Alpha(0.78),
				TabularNums: true,
				MaxLines:    2,
			})
		})
	}, theme.BentoAccentCardOptions{
		ContainerColor: cs.PrimaryContainer,
		ContentColor:   cs.OnPrimaryContainer,
		Shape:          theme.OrganicCookie9Sided,
		Corner:         shape.CornerBottomRight,
		ShapeScale:     0.82,
		Radius:         theme.RadiusBentoCard,
		Label:          "总 GPA（五分制），点击查看成绩单",
		OnClick: func() {
			s.Academic.SubTab = 0
			s.Navigate("academic")
		},
	})
}

func buildDashboardSemesterCard(c *ui.Context, s *app.State, cs tokens.ColorScheme, summary query.SummaryData, curWeek, totalWeeks int) {
	progress := 0.0
	headline := "假期中"
	subText := fmt.Sprintf("本学期共 %d 教学周", totalWeeks)
	if !summary.Semester.Holiday && curWeek > 0 {
		progress = clamp01(float64(curWeek) / float64(totalWeeks))
		headline = fmt.Sprintf("第 %d 周", curWeek)
		subText = fmt.Sprintf("共 %d 教学周 · %.0f%%", totalWeeks, math.Round(progress*100))
	}

	theme.BentoAccentCard(c.Key("dash-semester-card"), func() {
		ui.Column(c).FillWidth().Gap(12).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(6).Children(func() {
				ui.Row(c).Gap(6).AlignItems(ui.Center).Children(func() {
					col := cs.OnSecondaryContainer
					ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
						symbols.Schedule.Draw(p, r, col)
					})
					md3e.TitleText(c, "学期进度", md3e.TextOptions{
						Role:       tokens.TitleSmall,
						Emphasized: true,
						Color:      cs.OnSecondaryContainer,
					})
				})
				if summary.Semester.Label != nil {
					md3e.LabelText(c, *summary.Semester.Label, md3e.TextOptions{
						Role:     tokens.LabelSmall,
						Color:    cs.OnSecondaryContainer.Alpha(0.75),
						MaxLines: 1,
					})
				}
			})

			ui.Column(c).FillWidth().Gap(2).Children(func() {
				md3e.HeadlineText(c, headline, md3e.TextOptions{
					Role:        tokens.HeadlineSmall,
					Emphasized:  true,
					Color:       cs.OnSecondaryContainer,
					TabularNums: true,
				})
				md3e.LabelText(c, subText, md3e.TextOptions{
					Role:        tokens.LabelSmall,
					Color:       cs.OnSecondaryContainer.Alpha(0.76),
					TabularNums: true,
				})
			})

			md3e.LinearWavyProgress(c.Key("dash-semester-progress"), progress, md3e.ProgressOptions{
				Label:     "学期周次进度",
				Thickness: 5,
			})

			ui.Box(c).FillWidth().Height(1).Background(cs.OnSecondaryContainer.Alpha(0.14))
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
				md3e.LabelText(c, "今日剩余课程", md3e.TextOptions{
					Role:  tokens.LabelMedium,
					Color: cs.OnSecondaryContainer.Alpha(0.82),
				})
				md3e.TitleText(c, fmt.Sprintf("%d 门待上", len(summary.TodayCourses)), md3e.TextOptions{
					Role:        tokens.TitleSmall,
					Emphasized:  true,
					Color:       cs.OnSecondaryContainer,
					TabularNums: true,
				})
			})
		})
	}, theme.BentoAccentCardOptions{
		ContainerColor: cs.SecondaryContainer,
		ContentColor:   cs.OnSecondaryContainer,
		Shape:          theme.OrganicSoftBurst,
		Corner:         shape.CornerTopRight,
		ShapeScale:     0.78,
		Radius:         theme.RadiusBentoCard,
		Label:          "学期进度，点击查看课程表",
		OnClick: func() {
			s.Navigate("timetable")
		},
	})
}

func buildDashboardExamCard(c *ui.Context, s *app.State, th *md3e.Theme, summary query.SummaryData) {
	cs := th.Colors
	if len(summary.UpcomingExams) == 0 {
		theme.TonalSurfaceCard(c.Key("dash-exams-card"), func() {
			ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
					theme.OrganicIconBadge(c, symbols.Schedule.Draw, theme.OrganicIconBadgeOptions{
						Shape:          theme.OrganicClover4Leaf,
						Size:           42,
						ContainerColor: cs.TertiaryContainer,
						IconColor:      cs.OnTertiaryContainer,
					})
					ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
						symbols.ChevronRight.Draw(p, r, cs.OnSurfaceVariant)
					})
				})
				ui.Column(c).FillWidth().Gap(4).Children(func() {
					md3e.TitleText(c, "近期考试倒计时", md3e.TextOptions{
						Role:       tokens.TitleSmall,
						Emphasized: true,
						Color:      cs.OnSurface,
					})
					md3e.BodyText(c, "近期暂无待考科目，点击查看完整考试安排", md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.OnSurfaceVariant,
					})
				})
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 20,
			Radius:  theme.RadiusBentoCard,
			Label:   "查看考试日程",
			OnClick: func() {
				s.Navigate("exams")
			},
		})
		return
	}

	first := summary.UpcomingExams[0]
	days, ok := examDaysUntil(first.Exam.Time, s.Clock.Today)
	if !ok && first.Status == "今日考试" {
		days, ok = 0, true
	}
	urgent := ok && days >= 0 && days <= 3
	bg, fg := cs.TertiaryContainer, cs.OnTertiaryContainer
	pillBg, pillFg := cs.OnTertiaryContainer.Alpha(0.12), cs.OnTertiaryContainer
	pillText := fmt.Sprintf("共 %d 场", len(summary.UpcomingExams))
	if urgent {
		bg, fg = cs.ErrorContainer, cs.OnErrorContainer
		pillBg, pillFg = cs.Error, cs.OnError
		pillText = "临近"
	}

	theme.BentoAccentCard(c.Key("dash-exams-card"), func() {
		ui.Column(c).FillWidth().Gap(10).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
				md3e.TitleText(c, "近期考试倒计时", md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
					Color:      fg,
				})
				theme.MetricPill(c, pillText, theme.MetricPillOptions{
					ContainerColor: pillBg,
					ContentColor:   pillFg,
					TabularNums:    true,
				})
			})

			ui.Row(c).Gap(6).AlignItems(ui.End).Children(func() {
				bigText := first.Status
				unitText := ""
				if ok {
					if days <= 0 {
						bigText = "今天"
					} else {
						bigText = fmt.Sprintf("%d", days)
						unitText = "天后"
					}
				}
				md3e.DisplayText(c, bigText, md3e.TextOptions{
					Role:        tokens.DisplaySmall,
					Emphasized:  true,
					Color:       fg,
					TabularNums: true,
				})
				if unitText != "" {
					md3e.LabelText(c, unitText, md3e.TextOptions{
						Role:  tokens.LabelLarge,
						Color: fg.Alpha(0.78),
					})
				}
			})

			ui.Column(c).FillWidth().Gap(2).Children(func() {
				md3e.TitleText(c, first.Exam.CourseName, md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
					Color:      fg,
					MaxLines:   2,
				})
				meta := nonEmptyText(first.Exam.Location, nonEmptyText(first.Exam.Time, "考场待定"))
				if first.Exam.Location != "" && first.Exam.Time != "" {
					meta = first.Exam.Time + " · " + first.Exam.Location
				}
				md3e.LabelText(c, meta, md3e.TextOptions{
					Role:        tokens.LabelSmall,
					Color:       fg.Alpha(0.78),
					TabularNums: true,
					MaxLines:    2,
				})
			})
		})
	}, theme.BentoAccentCardOptions{
		ContainerColor: bg,
		ContentColor:   fg,
		Shape:          theme.OrganicClover4Leaf,
		Corner:         shape.CornerBottomRight,
		ShapeScale:     0.80,
		Radius:         theme.RadiusBentoCard,
		Label:          "查看考试日程",
		OnClick: func() {
			s.Navigate("exams")
		},
	})
}

func buildDashboardPlanCreditsCard(c *ui.Context, s *app.State, cs tokens.ColorScheme, planData query.PlanData) {
	prog := planData.Progress
	hasPlanTotal := prog.RequiredTotal > 0
	ratio := 0.0
	if hasPlanTotal {
		ratio = clamp01(prog.EarnedTotal / prog.RequiredTotal)
	}

	theme.TonalSurfaceCard(c.Key("dash-plan-credits-card"), func() {
		ui.Column(c).FillWidth().Gap(12).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
				theme.OrganicIconBadge(c, symbols.Checklist.Draw, theme.OrganicIconBadgeOptions{
					Shape:          theme.OrganicArch,
					Size:           40,
					ContainerColor: cs.PrimaryContainer,
					IconColor:      cs.OnPrimaryContainer,
				})
				ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
					symbols.ChevronRight.Draw(p, r, cs.OnSurfaceVariant)
				})
			})

			ui.Column(c).FillWidth().Gap(3).Children(func() {
				md3e.LabelText(c, "培养方案学分", md3e.TextOptions{
					Role:       tokens.LabelLarge,
					Emphasized: true,
					Color:      cs.OnSurfaceVariant,
				})
				ui.Row(c).Gap(6).AlignItems(ui.End).Children(func() {
					md3e.HeadlineText(c, app.FormatCredits(prog.EarnedTotal), md3e.TextOptions{
						Role:        tokens.HeadlineMedium,
						Emphasized:  true,
						Color:       cs.OnSurface,
						TabularNums: true,
					})
					reqLabel := "/ 待同步"
					if hasPlanTotal {
						reqLabel = "/ " + app.FormatCredits(prog.RequiredTotal)
					}
					md3e.LabelText(c, reqLabel, md3e.TextOptions{
						Role:        tokens.LabelLarge,
						Color:       cs.OnSurfaceVariant,
						TabularNums: true,
					})
				})
			})

			md3e.LinearWavyProgress(c.Key("dash-plan-credit-progress"), ratio, md3e.ProgressOptions{
				Label:     "培养方案学分进度",
				Thickness: 5,
			})

			if hasPlanTotal {
				md3e.LabelText(c, fmt.Sprintf("已完成 %d%% · 毕业培养方案总学分", prog.CompletionPercent), md3e.TextOptions{
					Role:        tokens.LabelSmall,
					Color:       cs.OnSurfaceVariant,
					TabularNums: true,
				})
			} else {
				md3e.LabelText(c, "同步培养方案后计算毕业学分进度", md3e.TextOptions{
					Role:  tokens.LabelSmall,
					Color: cs.OnSurfaceVariant,
				})
			}
		})
	}, theme.TonalSurfaceCardOptions{
		Padding: 20,
		Radius:  theme.RadiusBentoCard,
		Label:   "培养方案学分，点击查看培养方案",
		OnClick: func() {
			s.Navigate("plan")
		},
	})
}

func buildDashboardAuditCard(c *ui.Context, s *app.State, th *md3e.Theme, summary query.SummaryData) {
	cs := th.Colors
	stats := summary.Stats
	okPal := theme.SuccessColorsFor(th)
	dangerPal := theme.DangerColorsFor(th)

	riskTone := theme.StatusNeutral
	riskLabel := "待同步成绩"
	if stats.CourseCount > 0 {
		riskLabel = stats.Risk.Label
		switch stats.Risk.Level {
		case "none":
			riskTone = theme.StatusSuccess
		case "downgrade":
			riskTone = theme.StatusWarning
		default:
			riskTone = theme.StatusDanger
		}
	}

	degCol := cs.OnSurfaceVariant
	retakeCol := cs.OnSurfaceVariant
	failCol := cs.OnSurfaceVariant
	if stats.CourseCount > 0 {
		if stats.Degree.Qualified {
			degCol = okPal.Accent
		} else {
			degCol = dangerPal.Accent
		}
		if stats.Recommend.Qualified {
			retakeCol = okPal.Accent
		} else {
			retakeCol = dangerPal.Accent
		}
		if stats.Risk.Level == "none" {
			failCol = cs.OnSurface
		} else {
			failCol = dangerPal.Accent
		}
	}

	theme.TonalSurfaceCard(c.Key("dash-audit-card"), func() {
		ui.Column(c).FillWidth().Gap(12).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(8).Children(func() {
				ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
					md3e.TitleText(c, "学业口径核对", md3e.TextOptions{
						Role:       tokens.TitleSmall,
						Emphasized: true,
						Color:      cs.OnSurface,
					})
					md3e.LabelText(c, "与成绩分析共用同一去重规则", md3e.TextOptions{
						Role:  tokens.LabelSmall,
						Color: cs.OnSurfaceVariant,
					})
				})
				theme.StatusPill(c, riskLabel, riskTone, theme.StatusPillOptions{Dot: true})
			})

			ui.Grid(c.Key("dash-audit-grid")).FillWidth().ColumnTracks(ui.Fr(1), ui.Fr(1), ui.Fr(1)).Gap(8).Children(func() {
				auditSubTile(c, cs, "学位绩点", fmt.Sprintf("%.2f", stats.Degree.GPA), degCol)
				auditSubTile(c, cs, "补考/重修", fmt.Sprintf("%d", stats.RetakeCount), retakeCol)
				auditSubTile(c, cs, "挂科学分", app.FormatCredits(stats.Risk.FailedCredits), failCol)
			})
		})
	}, theme.TonalSurfaceCardOptions{
		Padding: 20,
		Radius:  theme.RadiusBentoCard,
		Label:   "学业口径核对，点击进入成绩分析",
		OnClick: func() {
			s.Academic.SubTab = 0
			s.Navigate("academic")
		},
	})
}

func auditSubTile(c *ui.Context, cs tokens.ColorScheme, label, value string, valueColor ui.Color) {
	ui.Column(c).
		Background(cs.SurfaceContainerLow).
		Radius(theme.RadiusLarge).
		Padding(10, 10, 10, 10).
		Gap(4).
		Children(func() {
			md3e.LabelText(c, label, md3e.TextOptions{
				Role:     tokens.LabelSmall,
				Color:    cs.OnSurfaceVariant,
				MaxLines: 1,
			})
			md3e.TitleText(c, value, md3e.TextOptions{
				Role:        tokens.TitleMedium,
				Emphasized:  true,
				Color:       valueColor,
				TabularNums: true,
				MaxLines:    1,
			})
		})
}

func buildDashboardNoticesCard(c *ui.Context, s *app.State, cs tokens.ColorScheme, data query.NoticesData) {
	theme.TonalSurfaceCard(c.Key("dash-notices-card"), func() {
		ui.Column(c).FillWidth().Gap(10).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(8).Children(func() {
				theme.StatusPill(c, "教务通知", theme.StatusPrimary, theme.StatusPillOptions{
					Icon: symbols.Notifications.Draw,
				})
				moreLabel := "全部 →"
				if len(data.Notices) > 0 {
					moreLabel = fmt.Sprintf("全部 (%d) →", len(data.Notices))
				}
				if md3e.Button(c.Key("dash-notices-all"), moreLabel, md3e.ButtonOptions{
					Variant: md3e.ButtonText,
					Size:    tokens.SizeXS,
				}).Clicked() {
					s.Navigate("notices")
				}
			})

			if len(data.Notices) == 0 {
				md3e.BodyText(c, "本周暂无发布的教学运行新公告", md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			} else {
				limit := min(len(data.Notices), 3)
				for i := range limit {
					nCopy := data.Notices[i]
					md3e.Card(c.Key(fmt.Sprintf("dash-notice-item-%d", i)), func() {
						ui.Column(c).FillWidth().Gap(2).Children(func() {
							md3e.BodyText(c, nonEmptyText(nCopy.Title, "教学公告"), md3e.TextOptions{
								Role:       tokens.BodySmall,
								Emphasized: true,
								Color:      cs.OnSurface,
								MaxLines:   2,
							})
							if nCopy.Date != "" {
								md3e.LabelText(c, nCopy.Date, md3e.TextOptions{
									Role:        tokens.LabelSmall,
									Color:       cs.OnSurfaceVariant,
									TabularNums: true,
								})
							}
						})
					}, md3e.CardOptions{
						Variant:        md3e.CardFilled,
						ContainerColor: cs.SurfaceContainerLow,
						Padding:        8,
						Radius:         theme.RadiusMedium,
						PressedScale:   0.98,
						Label:          nCopy.Title,
						OnClick: func() {
							picked := nCopy
							s.Portal.SelectedNotice = &picked
							s.Portal.NoticeOpen = true
						},
					}).FillWidth()
				}
			}
		})
	}, theme.TonalSurfaceCardOptions{
		Padding: 20,
		Radius:  theme.RadiusBentoCard,
	})
}

func buildDashboardGPAHelpDialog(c *ui.Context, s *app.State) {
	cs := md3e.CurrentTheme(c).Colors
	theme.AlertDialog(c.Key("dash-gpa-help-dialog"), &s.DashboardGpaHelpOpen, md3e.AlertDialogOptions{
		Headline:       "哈理工 GPA 与学分计算口径",
		DismissOnScrim: true,
		Width:          480,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(8).Children(func() {
				md3e.BodyText(c, "• 五分制绩点：60 分 = 1.0，每增加 1 分 +0.1（100 分 = 5.0）；不及格计 0。", md3e.TextOptions{Color: cs.OnSurface})
				md3e.BodyText(c, "• 总 GPA 口径：仅纳入必修课（同课程重修/补考去重后取最高有效成绩），按学分加权平均。", md3e.TextOptions{Color: cs.OnSurface})
				md3e.BodyText(c, "• 培养方案学分：来源于教务培养方案总学分要求，未同步培养方案时不以已出分必修学分冒充 100%。", md3e.TextOptions{Color: cs.OnSurface})
				md3e.LabelText(c, "以上结果供日常核对参考，正式评定请以学校教务处当期文件为准。", md3e.TextOptions{Color: cs.OnSurfaceVariant})
			})
		},
		Confirm: &md3e.DialogAction{Label: "知道了"},
	})
}
