package ui

import (
	"fmt"
	"math"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/shape"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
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

func dashboardCardAction(interactive bool, fn func()) func() {
	if !interactive {
		return nil
	}
	return fn
}

func buildDashboardView(c *ui.Context, s *app.State) {
	s.EnsureDashboardCoverLoaded()
	if c.Shortcut(0, ui.KeyEscape) {
		if s.Dashboard.LandscapeOpen {
			s.Dashboard.LandscapeOpen = false
		} else if s.Dashboard.CoverEditorOpen {
			s.CommitDashboardCoverEditor()
		} else if s.Dashboard.MenuOpen {
			s.CloseDashboardMenu()
		} else if s.Dashboard.Customizing && !s.Dashboard.ExitConfirmOpen {
			s.RequestExitDashboardCustomize()
		}
	}
	if s.TickDashboardGestures(c.Now()) {
		c.AnimationFrame()
	}
	if s.Dashboard.LibraryDragKey != "" || s.Dashboard.DragCard != "" {
		viewportBottom := s.Dashboard.ViewportBottom
		if viewportBottom <= 0 {
			_, h := c.Size()
			viewportBottom = h
		}
		if speed := app.DashboardAutoScrollSpeed(s.Dashboard.PointerY, viewportBottom, 0); speed != 0 {
			s.DashboardScroll.Y += speed
			c.AnimationFrame()
		}
	}

	th := md3e.CurrentTheme(c)
	cs := th.Colors
	summary, planData, noticesData := s.DashboardData()

	root := ui.Box(c.Key("dash-root")).Fill()
	root.Children(func() {
		pageContainer(c, &s.DashboardScroll, func() {
			// 1. 顶部独立圆角风景岛/自定义封面（哈尔滨天文昼夜动态光影 + 节日场景 + 底部无缝衔接今日/明日课程焦点）
			buildDashboardScenicIsland(c, s, th, summary)
			if s.Dashboard.Customizing && !s.Dashboard.CoverEditorOpen {
				buildDashboardResizeHandle(c, s, cs, false)
			}

			// 2. 核心 Bento 卡片（按自定义顺序排列、可移除/恢复）
			visibleCards := s.VisibleDashboardCardKeys()
			md3e.BentoGrid(c.Key("dash-main-bento"), func() {
				for _, cardID := range visibleCards {
					buildDashboardCustomizableCard(c, s, th, cardID, summary, planData, noticesData)
				}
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
					s.OpenAcademicSourceSite()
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
							if !s.Dashboard.Customizing && !s.Dashboard.CoverEditorOpen {
								s.Navigate(item.route)
							}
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

		if bounds := root.LayoutBounds(); bounds.H > 0 {
			s.Dashboard.ViewportBottom = bounds.Y + bounds.H
			s.Dashboard.ViewportHeight = bounds.H
		}

		switch {
		case s.Dashboard.CoverEditorOpen:
			buildDashboardCoverEditorOverlay(c, s, th)
		case s.Dashboard.Customizing:
			buildDashboardEditActions(c, s, th)
			if len(s.RemovedDashboardItems()) > 0 {
				buildDashboardLibrarySheet(c, s, th, summary, planData, noticesData)
			}
			buildDashboardExitConfirmDialog(c, s)
		default:
			buildDashboardNormalActions(c, s, th)
		}
		landscapeDialog(c, s)
		if s.Dashboard.LibraryDragKey != "" {
			buildDashboardLibraryDragGhost(c, s, th)
		}
	})
}

func buildDashboardGPACard(c *ui.Context, s *app.State, cs tokens.ColorScheme, summary query.SummaryData, interactive bool) {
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
					theme.MetricPill(c, "均分 "+academic.FormatMeasured(stats.WeightedAvg, stats.GPAAvailable, 1), theme.MetricPillOptions{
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
				md3e.DisplayText(c, academic.FormatMeasured(stats.GPA, stats.GPAAvailable, 2), md3e.TextOptions{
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

			if stats.GPAAvailable {
				md3e.LinearWavyProgress(c.Key("dash-gpa-progress"), clamp01(stats.GPA/5.0), md3e.ProgressOptions{
					Label:     "GPA 进度",
					Thickness: 5,
				})
			} else {
				md3e.LabelText(c, "暂无已出分必修课", md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.OnPrimaryContainer})
			}

			md3e.LabelText(c, fmt.Sprintf("已出分 %s 学分 · %d/%d 门必修", app.FormatCredits(stats.GradedCredits), stats.GradedCourseCount, stats.CourseCount), md3e.TextOptions{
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
			if !interactive {
				return
			}
			s.Academic.SubTab = 0
			s.Navigate("academic")
		},
	})
}

func buildDashboardSemesterCard(c *ui.Context, s *app.State, cs tokens.ColorScheme, summary query.SummaryData, curWeek, totalWeeks int, interactive bool) {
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
		OnClick: dashboardCardAction(interactive, func() {
			s.Navigate("timetable")
		}),
	})
}

func buildDashboardExamCard(c *ui.Context, s *app.State, th *md3e.Theme, summary query.SummaryData, interactive bool) {
	cs := th.Colors
	upcoming := upcomingExamItems(summary.UpcomingExams, s.Clock)
	if len(upcoming) == 0 {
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
			OnClick: dashboardCardAction(interactive, func() {
				s.Navigate("exams")
			}),
		})
		return
	}

	first := upcoming[0]
	days, ok := examDaysUntil(first.Exam.Time, s.Clock.Today)
	if !ok && first.Status == "今日考试" {
		days, ok = 0, true
	}
	urgent := ok && days >= 0 && days <= 3
	bg, fg := cs.TertiaryContainer, cs.OnTertiaryContainer
	pillBg, pillFg := cs.OnTertiaryContainer.Alpha(0.12), cs.OnTertiaryContainer
	pillText := fmt.Sprintf("共 %d 场", len(upcoming))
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
		OnClick: dashboardCardAction(interactive, func() {
			s.Navigate("exams")
		}),
	})
}

func buildDashboardPlanCreditsCard(c *ui.Context, s *app.State, cs tokens.ColorScheme, planData query.PlanData, interactive bool) {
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
		OnClick: dashboardCardAction(interactive, func() {
			s.Navigate("plan")
		}),
	})
}

func buildDashboardAuditCard(c *ui.Context, s *app.State, th *md3e.Theme, summary query.SummaryData, interactive bool) {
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
		if stats.Degree.GPAAvailable {
			if stats.Degree.Qualified {
				degCol = okPal.Accent
			} else {
				degCol = dangerPal.Accent
			}
		}
		if stats.Recommend.Policy != nil {
			if stats.Recommend.Status == "met" {
				retakeCol = okPal.Accent
			} else if stats.Recommend.Status == "unmet" {
				retakeCol = dangerPal.Accent
			}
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
				auditSubTile(c, cs, "学位绩点", academic.FormatMeasured(stats.Degree.GPA, stats.Degree.GPAAvailable, 2), degCol)
				auditSubTile(c, cs, "补考/重修", stats.Recommend.RetakeText(), retakeCol)
				auditSubTile(c, cs, "挂科学分", app.FormatCredits(stats.Risk.FailedCredits), failCol)
			})
		})
	}, theme.TonalSurfaceCardOptions{
		Padding: 20,
		Radius:  theme.RadiusBentoCard,
		Label:   "学业口径核对，点击进入成绩分析",
		OnClick: dashboardCardAction(interactive, func() {
			s.Academic.SubTab = 0
			s.Navigate("academic")
		}),
	})
}

func auditSubTile(c *ui.Context, cs tokens.ColorScheme, label, value string, valueColor ui.Color) {
	ui.Column(c).
		Background(cs.SurfaceContainerLow).
		Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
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

func buildDashboardNoticesCard(c *ui.Context, s *app.State, cs tokens.ColorScheme, data query.NoticesData, interactive bool) {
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
				if interactive {
					if md3e.Button(c.Key("dash-notices-all"), moreLabel, md3e.ButtonOptions{
						Variant: md3e.ButtonText,
						Size:    tokens.SizeXS,
					}).Clicked() {
						s.Navigate("notices")
					}
				} else {
					md3e.LabelText(c, moreLabel, md3e.TextOptions{
						Role:  tokens.LabelSmall,
						Color: cs.OnSurfaceVariant,
					})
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
						OnClick: dashboardCardAction(interactive, func() {
							picked := nCopy
							s.Portal.SelectedNotice = &picked
							s.Portal.NoticeOpen = true
						}),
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
