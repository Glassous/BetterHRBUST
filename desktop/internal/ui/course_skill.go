package ui

import (
	"fmt"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildCourseLibrary(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	colors := th.Colors

	if campusLoginRequired(c, s, "course-library-login") {
		return
	}
	q := &s.CourseSearch
	officialURL := strings.TrimRight(s.Config.EffectiveAcademicBase(), "/") + "/academic/manager/querycourse/index.jsdo"

	ui.Column(c).FillWidth().Gap(14).Children(func() {
		// 搜索配置卡
		theme.TonalSurfaceCard(c.Key("course-library-search-card"), func() {
			ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
					ui.Column(c).Gap(2).Children(func() {
						md3e.TitleText(c, "全校课程库检索", md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
						md3e.BodyText(c, "查询全校开设的课程号、课程名、学分、学时、开课单位与考核方式", md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: colors.OnSurfaceVariant,
						})
					})
					if md3e.Button(c.Key("course-library-open-official"), "打开教务课程查询", md3e.ButtonOptions{
						Variant:      md3e.ButtonText,
						Size:         tokens.SizeXS,
						TrailingIcon: symbols.OpenInNew.Draw,
					}).Clicked() {
						s.OpenExternal(officialURL)
					}
				})

				ui.Row(c).FillWidth().Wrap().Gap(10).AlignItems(ui.Center).Children(func() {
					selectIndex(c, "course-library-type", "检索方式", &q.KeywordType, []string{"课程名称", "课程号"}, q.Results.Busy, nil).MinWidth(130)
					theme.TextInput(c, "course-library-keyword", &q.Keyword, theme.TextInputOptions{
						Placeholder: "输入课程名或课程号，例如：高等数学 / A01…",
						LeadingIcon: symbols.Search.Draw,
						Disabled:    q.Results.Busy,
						OnSubmitted: func(string) { s.SearchCourses() },
					}).Grow(1).MinWidth(240)
					if md3e.Button(c.Key("course-library-search"), "检索全校开课", md3e.ButtonOptions{
						Variant:     md3e.ButtonFilled,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.Search.Draw,
						Disabled:    q.Results.Busy,
					}).Clicked() {
						s.SearchCourses()
					}
				})
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 18,
			Radius:  theme.RadiusCard,
		})

		loadStatus(c, "course-library-progress", "正在检索全校课程库", &q.Results)

		if !q.Results.Ready {
			if !q.Results.Busy {
				theme.EmptyStateCard(c, "course-lib-init", symbols.Search.Draw, "输入关键词开始检索", "支持按课程名称模糊查找或按课程号精准检索；任课教师与选课名额以教务原站为准。", "", nil)
			}
			return
		}

		if q.Results.Value.Notice != "" {
			theme.FeedbackBanner(c, "course-lib-notice", theme.StatusInfo, "教务提示", q.Results.Value.Notice)
		}

		items := q.Results.Value.Items
		if len(items) == 0 {
			theme.EmptyStateCard(c, "course-lib-empty", symbols.Search.Draw, "未找到匹配的课程", "请尝试更短的关键词或切换为按课程号检索。", "", nil)
			return
		}

		theme.TonalSurfaceCard(c.Key("course-library-results-card"), func() {
			ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
					md3e.TitleText(c, "检索结果", md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
					theme.StatusPill(c, fmt.Sprintf("共 %d 门课程", len(items)), theme.StatusPrimary, theme.StatusPillOptions{TabularNums: true})
				})

				md3e.BentoGrid(c.Key("course-lib-grid"), func() {
					for i, item := range items {
						itemCopy := item
						ckey := academic.CourseKeyOf(itemCopy.Name, "", itemCopy.Code, "")
						cc := s.Palette.CardColors(ckey, th.Dark, false)
						md3e.Card(c.Key(fmt.Sprintf("course-lib-item-%d", i)), func() {
							ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Children(func() {
								ui.Box(c).Size(4, 42).Radius(2).Background(cc.Accent).Shrink(0)
								ui.Column(c).Grow(1).MinWidth(0).Gap(3).Children(func() {
									ui.Row(c).Gap(6).AlignItems(ui.Center).Wrap().Children(func() {
										md3e.TitleText(c, itemCopy.Name, md3e.TextOptions{
											Role:       tokens.TitleSmall,
											Emphasized: true,
											Color:      colors.OnSurface,
											MaxLines:   1,
										})
										if itemCopy.Code != "" {
											theme.MetricPill(c, itemCopy.Code, theme.MetricPillOptions{
												ContainerColor: colors.SurfaceContainerHigh,
												ContentColor:   colors.OnSurfaceVariant,
												Radius:         theme.RadiusBentoTag,
												TabularNums:    true,
											})
										}
									})
									meta := []string{}
									if itemCopy.Department != "" {
										meta = append(meta, itemCopy.Department)
									}
									if itemCopy.Teacher != "" {
										meta = append(meta, itemCopy.Teacher)
									}
									if itemCopy.Exam != "" {
										meta = append(meta, itemCopy.Exam)
									}
									if len(meta) > 0 {
										md3e.LabelText(c, strings.Join(meta, " · "), md3e.TextOptions{
											Role:     tokens.LabelSmall,
											Color:    colors.OnSurfaceVariant,
											MaxLines: 1,
										})
									}
								})
								ui.Column(c).AlignItems(ui.End).Gap(2).Shrink(0).Children(func() {
									if itemCopy.Credit != "" {
										theme.MetricPill(c, itemCopy.Credit+" 学分", theme.MetricPillOptions{
											ContainerColor: cc.Container,
											ContentColor:   cc.Content,
											Radius:         theme.RadiusBentoTag,
											TabularNums:    true,
										})
									}
									if itemCopy.Hours != "" {
										md3e.LabelText(c, itemCopy.Hours+" 学时", md3e.TextOptions{
											Role:        tokens.LabelSmall,
											Color:       colors.OnSurfaceVariant,
											TabularNums: true,
										})
									}
								})
							})
						}, md3e.CardOptions{
							Variant:        md3e.CardFilled,
							ContainerColor: colors.SurfaceContainerLow,
							Padding:        12,
							Radius:         theme.RadiusLarge,
							PressedScale:   0.985,
							Label:          itemCopy.Name + " " + itemCopy.Code,
							OnClick: func() {
								picked := itemCopy
								q.Selected = &picked
								q.DetailOpen = true
							},
						}).FillWidth()
					}
				}, md3e.BentoGridOptions{
					CompactColumns:  1,
					MediumColumns:   2,
					ExpandedColumns: 2,
					Gap:             10,
					Label:           "全校开课检索结果",
				})
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 18,
			Radius:  theme.RadiusCard,
		})

		// 课程详情弹窗
		if q.Selected != nil {
			sel := *q.Selected
			theme.AlertDialog(c.Key("course-lib-detail-dialog"), &q.DetailOpen, md3e.AlertDialogOptions{
				Headline:       sel.Name,
				SupportingText: "课程号：" + nonEmptyText(sel.Code, "—"),
				DismissOnScrim: true,
				Width:          460,
				Content: func() ui.Element {
					return ui.Column(c).FillWidth().Gap(8).Children(func() {
						detailRow(c, colors, "课程号", nonEmptyText(sel.Code, "—"))
						detailRow(c, colors, "学分", nonEmptyText(sel.Credit, "—"))
						detailRow(c, colors, "学时", nonEmptyText(sel.Hours, "—"))
						detailRow(c, colors, "开课单位", nonEmptyText(sel.Department, "—"))
						detailRow(c, colors, "任课教师", nonEmptyText(sel.Teacher, "以教务原站为准"))
						detailRow(c, colors, "考核方式", nonEmptyText(sel.Exam, "—"))
					})
				},
				Dismiss: &md3e.DialogAction{
					Label: "教务原站查看",
					OnClick: func() {
						s.OpenExternal(officialURL)
					},
				},
				Confirm: &md3e.DialogAction{Label: "关闭"},
			})
		}
		buildQuickLoginDialog(c, s)
	})
}

func buildSkillTests(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	colors := th.Colors

	if campusLoginRequired(c, s, "skill-test-login") {
		return
	}
	result := &s.SkillTests
	officialURL := strings.TrimRight(s.Config.EffectiveAcademicBase(), "/") + "/academic/student/queryscore/skilltestscore.jsdo"

	ui.Column(c).FillWidth().Gap(14).Children(func() {
		// 顶部说明卡 + 刷新 / 原站外链
		theme.TonalSurfaceCard(c.Key("skill-test-header-card"), func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
				ui.Column(c).Grow(1).MinWidth(220).Gap(3).Children(func() {
					md3e.TitleText(c, "等级考试成绩", md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
					md3e.BodyText(c, "四六级（CET-4/6）、计算机等级等考试的校内成绩记录；未参加或未出分时为空属正常。", md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: colors.OnSurfaceVariant,
					})
				})
				ui.Row(c).Gap(8).AlignItems(ui.Center).Shrink(0).Children(func() {
					if md3e.Button(c.Key("skill-test-refresh"), "刷新等级考试成绩", md3e.ButtonOptions{
						Variant:     md3e.ButtonTonal,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.Refresh.Draw,
						Disabled:    result.Busy,
					}).Clicked() {
						s.FetchSkillTests()
					}
					if md3e.Button(c.Key("skill-test-official"), "教务原站", md3e.ButtonOptions{
						Variant:      md3e.ButtonText,
						Size:         tokens.SizeS,
						TrailingIcon: symbols.OpenInNew.Draw,
					}).Clicked() {
						s.OpenExternal(officialURL)
					}
				})
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 18,
			Radius:  theme.RadiusCard,
		})

		loadStatus(c, "skill-test-progress", "正在查询等级考试成绩", result)

		if !result.Ready {
			if !result.Busy {
				theme.EmptyStateCard(
					c,
					"skill-test-init",
					symbols.WorkspacePremium.Draw,
					"点击刷新获取等级考试成绩",
					"将从教务在线拉取你已出分的四六级、计算机等校内等级考试成绩记录。",
					"立即查询",
					s.FetchSkillTests,
				)
			}
			return
		}

		headers := result.Value.Headers
		rows := result.Value.Rows
		if len(rows) == 0 {
			theme.EmptyStateCard(c, "skill-test-empty", symbols.WorkspacePremium.Draw, "暂无等级考试成绩记录", "如近期刚参加考试，教务同步成绩后点击上方「刷新等级考试成绩」即可查看。", "", nil)
			return
		}

		// 动态识别考试名称 / 总分 / 时间列，优先用高亮卡片展示
		colName, colScore, colTime := 0, -1, -1
		for idx, h := range headers {
			switch {
			case strings.Contains(h, "考试名称") || strings.Contains(h, "名称") || strings.Contains(h, "科目"):
				colName = idx
			case strings.Contains(h, "总分") || strings.Contains(h, "成绩") || strings.Contains(h, "分数"):
				if colScore < 0 || strings.Contains(h, "总") {
					colScore = idx
				}
			case strings.Contains(h, "时间") || strings.Contains(h, "日期") || strings.Contains(h, "学期"):
				if colTime < 0 {
					colTime = idx
				}
			}
		}

		md3e.BentoGrid(c.Key("skill-test-cards-grid"), func() {
			for ri, row := range rows {
				examName := "等级考试"
				if colName >= 0 && colName < len(row) && strings.TrimSpace(row[colName]) != "" {
					examName = strings.TrimSpace(row[colName])
				}
				scoreText := ""
				if colScore >= 0 && colScore < len(row) {
					scoreText = strings.TrimSpace(row[colScore])
				}
				timeText := ""
				if colTime >= 0 && colTime < len(row) {
					timeText = strings.TrimSpace(row[colTime])
				}

				theme.TonalSurfaceCard(c.Key(fmt.Sprintf("skill-card-%d", ri)), func() {
					ui.Column(c).FillWidth().Gap(10).Children(func() {
						ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(10).Children(func() {
							ui.Row(c).Grow(1).MinWidth(0).Gap(10).AlignItems(ui.Center).Children(func() {
								theme.OrganicIconBadge(c, symbols.WorkspacePremium.Draw, theme.OrganicIconBadgeOptions{
									Shape:          theme.OrganicCookie9Sided,
									Size:           40,
									ContainerColor: colors.PrimaryContainer,
									IconColor:      colors.OnPrimaryContainer,
								})
								ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
									md3e.TitleText(c, examName, md3e.TextOptions{
										Role:       tokens.TitleSmall,
										Emphasized: true,
										Color:      colors.OnSurface,
										MaxLines:   2,
									})
									if timeText != "" {
										md3e.LabelText(c, timeText, md3e.TextOptions{
											Role:        tokens.LabelSmall,
											Color:       colors.OnSurfaceVariant,
											TabularNums: true,
										})
									}
								})
							})
							if scoreText != "" {
								theme.MetricPill(c, scoreText, theme.MetricPillOptions{
									ContainerColor: colors.Primary,
									ContentColor:   colors.OnPrimary,
									Radius:         theme.RadiusBentoTag,
									TabularNums:    true,
								})
							}
						})

						// 其余准考证/分项详情以紧凑标签格呈现
						ui.Row(c).FillWidth().Wrap().Gap(8).Children(func() {
							for ci, val := range row {
								if ci == colName || ci == colScore || ci == colTime {
									continue
								}
								val = strings.TrimSpace(val)
								if val == "" {
									continue
								}
								hLabel := fmt.Sprintf("项 %d", ci+1)
								if ci < len(headers) && headers[ci] != "" {
									hLabel = headers[ci]
								}
								ui.Column(c).
									Background(colors.SurfaceContainerLow).
									Radius(theme.ScaledRadius(c, theme.RadiusMedium)).
									Padding(6, 10, 6, 10).
									Gap(1).
									Children(func() {
										md3e.LabelText(c, hLabel, md3e.TextOptions{
											Role:  tokens.LabelSmall,
											Color: colors.OnSurfaceVariant,
										})
										md3e.LabelText(c, val, md3e.TextOptions{
											Role:        tokens.LabelMedium,
											Emphasized:  true,
											Color:       colors.OnSurface,
											TabularNums: true,
										})
									})
							}
						})
					})
				}, theme.TonalSurfaceCardOptions{
					Padding: 16,
					Radius:  theme.RadiusBentoCard,
				})
			}
		}, md3e.BentoGridOptions{
			CompactColumns:  1,
			MediumColumns:   2,
			ExpandedColumns: 2,
			Gap:             12,
			Label:           "等级考试成绩卡片",
		})
		buildQuickLoginDialog(c, s)
	})
}
