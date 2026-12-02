package ui

import (
	"fmt"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/shape"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildPlanView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	data := s.Query.Plan(query.Options{Group: s.PlanCourses.PlanQuery})
	prog := data.Progress

	pageContainer(c, &s.PlanScroll, func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
			md3e.TextWith(c, "培养方案", md3e.TextOptions{
				Role:       tokens.HeadlineMedium,
				Emphasized: true,
				Color:      cs.OnBackground,
			})
			pf := md3e.TextField(c.Key("plan-search"), &s.PlanCourses.PlanQuery, md3e.TextFieldOptions{
				Variant:     md3e.TextFieldOutlined,
				Placeholder: "搜索课组或课程名称…",
				LeadingIcon: symbols.Search.Draw,
			})
			pf.Width(280)
		})

		// 总学分完成度卡
		theme.BentoAccentCard(c.Key("plan-progress-hero"), func() {
			ui.Column(c).FillWidth().Gap(10).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
					ui.Column(c).Gap(2).Children(func() {
						md3e.TextWith(c, "毕业学分总进度", md3e.TextOptions{
							Role:       tokens.TitleMedium,
							Emphasized: true,
							Color:      cs.OnPrimaryContainer,
						})
						md3e.TextWith(c, fmt.Sprintf("已获 %s 学分 / 方案要求 %s 学分", app.FormatCredits(prog.EarnedTotal), app.FormatCredits(prog.RequiredTotal)), md3e.TextOptions{
							Role:        tokens.BodyMedium,
							Color:       cs.OnPrimaryContainer.Alpha(0.84),
							TabularNums: true,
						})
					})
					theme.MetricPill(c, fmt.Sprintf("%d%%", prog.CompletionPercent), theme.MetricPillOptions{
						ContainerColor: cs.Primary,
						ContentColor:   cs.OnPrimary,
						TabularNums:    true,
					})
				})
				ratio := 0.0
				if prog.RequiredTotal > 0 {
					ratio = prog.EarnedTotal / prog.RequiredTotal
				}
				md3e.LinearWavyProgress(c.Key("plan-total-progress"), ratio, md3e.ProgressOptions{
					Label:     "培养方案总学分进度",
					Thickness: 6,
				})
			})
		}, theme.BentoAccentCardOptions{
			ContainerColor: cs.PrimaryContainer,
			ContentColor:   cs.OnPrimaryContainer,
			Shape:          theme.OrganicArch,
			Corner:         shape.CornerBottomRight,
			Radius:         theme.RadiusHero,
			Padding:        20,
		})

		// 课组进度列表
		if len(data.Groups) == 0 {
			theme.TonalSurfaceCard(c.Key("plan-empty"), func() {
				emptyHint(c, cs, "暂无培养方案数据，请登录并同步后查看")
			})
			return
		}

		// 以 CategoryProgress 为每个课组补充准确完成度
		earnedByGroup := make(map[string]float64, len(prog.Categories))
		for _, cat := range prog.Categories {
			earnedByGroup[cat.Name] = cat.Earned
		}

		for i, grp := range data.Groups {
			earned := grp.EarnedCredits
			if v, ok := earnedByGroup[grp.Name]; ok && v > 0 {
				earned = v
			}
			ratio := 0.0
			if grp.RequiredCredits > 0 {
				ratio = earned / grp.RequiredCredits
			}
			theme.TonalSurfaceCard(c.Key(fmt.Sprintf("plan-grp-%d", i)), func() {
				ui.Column(c).FillWidth().Gap(10).Children(func() {
					ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(8).Children(func() {
						ui.Row(c).Gap(8).AlignItems(ui.Center).Children(func() {
							md3e.TextWith(c, grp.Name, md3e.TextOptions{
								Role:       tokens.TitleSmall,
								Emphasized: true,
							})
							if grp.Property != "" {
								theme.MetricPill(c, grp.Property, theme.MetricPillOptions{
									ContainerColor: cs.SecondaryContainer,
									ContentColor:   cs.OnSecondaryContainer,
									Radius:         theme.RadiusBentoTag,
								})
							}
						})
						md3e.TextWith(c, fmt.Sprintf("%s / %s 学分", app.FormatCredits(earned), app.FormatCredits(grp.RequiredCredits)), md3e.TextOptions{
							Role:        tokens.LabelLarge,
							Emphasized:  true,
							Color:       cs.Primary,
							TabularNums: true,
						})
					})

					md3e.LinearProgress(c.Key(fmt.Sprintf("plan-grp-bar-%d", i)), ratio, md3e.ProgressOptions{
						Label: grp.Name + "学分进度",
					})

					if len(grp.Courses) > 0 {
						ui.Row(c).FillWidth().Wrap().Gap(6).Children(func() {
							limit := min(len(grp.Courses), 18)
							for j := range limit {
								course := grp.Courses[j]
								label := course.Name
								if course.Credit > 0 {
									label = fmt.Sprintf("%s (%s学分)", course.Name, app.FormatCredits(course.Credit))
								}
								theme.MetricPill(c, label, theme.MetricPillOptions{
									ContainerColor: cs.SurfaceContainerLow,
									ContentColor:   cs.OnSurface,
									Radius:         theme.RadiusBentoTag,
								})
							}
							if len(grp.Courses) > limit {
								theme.MetricPill(c, fmt.Sprintf("+%d 门课程", len(grp.Courses)-limit), theme.MetricPillOptions{
									ContainerColor: cs.SurfaceContainerHigh,
									ContentColor:   cs.OnSurfaceVariant,
									Radius:         theme.RadiusBentoTag,
								})
							}
						})
					}
				})
			}, theme.TonalSurfaceCardOptions{
				Padding: 16,
				Radius:  theme.RadiusBentoCard,
			})
		}
	})
}

func buildCoursesView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	data := s.Query.Courses(query.Options{Query: s.PlanCourses.CourseQuery})

	var totalCredits float64
	for _, item := range data.Courses {
		totalCredits += item.Credit
	}

	pageContainer(c, &s.CoursesScroll, func() {
		// 常驻页面大标题 + 统计副标题 + SegmentedTabs（切换 Tab 标题不消失）
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
			ui.Column(c).Gap(2).Children(func() {
				md3e.HeadlineText(c, "我的课程名录", md3e.TextOptions{
					Role:       tokens.HeadlineMedium,
					Emphasized: true,
					Color:      cs.OnBackground,
				})
				sub := fmt.Sprintf("本学期共 %d 门课程 · 合计 %s 学分", len(data.Courses), app.FormatCredits(totalCredits))
				if s.CourseSearch.Mode == 1 {
					sub = "按课程名称或课程号在线检索全校开课目录"
				}
				md3e.BodyText(c, sub, md3e.TextOptions{
					Role:        tokens.BodySmall,
					Color:       cs.OnSurfaceVariant,
					TabularNums: true,
				})
			})
			md3e.SegmentedTabs(c.Key("courses-mode"), []md3e.TabItem{
				{Key: "current", Label: "本学期课程", Icon: symbols.Bookmark.Draw},
				{Key: "all", Label: "全校开课查询", Icon: symbols.Search.Draw},
			}, md3e.PillTabsOptions{
				Selected: &s.CourseSearch.Mode,
				Label:    "课程范围",
			})
		})

		md3e.AnimatedContent(c.Key("courses-tab-content"), s.CourseSearch.Mode, func() {
			if s.CourseSearch.Mode == 1 {
				buildCourseLibrary(c, s)
				return
			}

			ui.Column(c).FillWidth().Gap(14).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
					cf := md3e.TextField(c.Key("courses-search"), &s.PlanCourses.CourseQuery, md3e.TextFieldOptions{
						Variant:     md3e.TextFieldOutlined,
						Placeholder: "搜索本学期课程名、教师或课程号…",
						LeadingIcon: symbols.Search.Draw,
					})
					cf.Grow(1).MinWidth(260)
				})

				if len(data.Courses) == 0 {
					theme.EmptyStateCard(c, "courses-empty", symbols.Bookmark.Draw, "暂无本学期课程名录", "完成教务同步后将展示本学期所选课程及学分信息。", "", nil)
					return
				}

				md3e.BentoGrid(c.Key("courses-grid"), func() {
					for i, item := range data.Courses {
						ckey := academic.CourseKeyOf(item.CourseName, item.CourseSeq, item.CourseID, "")
						cc := s.Palette.CardColors(ckey, th.Dark, false)
						theme.TonalSurfaceCard(c.Key(fmt.Sprintf("course-card-%d", i)), func() {
							ui.Row(c).FillWidth().Gap(12).AlignItems(ui.Center).Children(func() {
								ui.Box(c).Size(5, 42).Radius(3).Background(cc.Accent).Shrink(0)
								ui.Column(c).Grow(1).MinWidth(0).Gap(3).Children(func() {
									md3e.TitleText(c, item.CourseName, md3e.TextOptions{
										Role:       tokens.TitleSmall,
										Emphasized: true,
										Color:      cs.OnSurface,
										MaxLines:   1,
									})
									metaParts := []string{}
									if item.Teacher != "" {
										metaParts = append(metaParts, item.Teacher)
									}
									if item.CourseID != "" {
										idText := item.CourseID
										if item.CourseSeq != "" {
											idText += "-" + item.CourseSeq
										}
										metaParts = append(metaParts, idText)
									}
									if item.Hours > 0 {
										metaParts = append(metaParts, fmt.Sprintf("%s 学时", app.FormatCredits(item.Hours)))
									}
									md3e.LabelText(c, strings.Join(metaParts, " · "), md3e.TextOptions{
										Role:     tokens.LabelSmall,
										Color:    cs.OnSurfaceVariant,
										MaxLines: 1,
									})
								})
								theme.MetricPill(c, fmt.Sprintf("%s 学分", app.FormatCredits(item.Credit)), theme.MetricPillOptions{
									ContainerColor: cc.Container,
									ContentColor:   cc.Content,
									Radius:         theme.RadiusBentoTag,
									TabularNums:    true,
								})
							})
						}, theme.TonalSurfaceCardOptions{
							Padding: 14,
							Radius:  theme.RadiusLargeIncreased,
						})
					}
				}, md3e.BentoGridOptions{
					CompactColumns:  1,
					MediumColumns:   2,
					ExpandedColumns: 2,
					Gap:             12,
					Label:           "本学期课程名录",
				})
			})
		}, md3e.TransitionOptions{Mode: md3e.TransitionFadeThrough})
	})
}
