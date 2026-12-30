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
						md3e.TitleText(c, s.T("desktop.courseLib.title"), md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
						md3e.BodyText(c, s.T("desktop.courseLib.subtitle"), md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: colors.OnSurfaceVariant,
						})
					})
					if md3e.Button(c.Key("course-library-open-official"), s.T("desktop.courseLib.openOfficial"), md3e.ButtonOptions{
						Variant:      md3e.ButtonText,
						Size:         tokens.SizeXS,
						TrailingIcon: symbols.OpenInNew.Draw,
					}).Clicked() {
						s.OpenExternal(officialURL)
					}
				})

				ui.Row(c).FillWidth().Wrap().Gap(10).AlignItems(ui.Center).Children(func() {
					selectIndex(c, "course-library-type", s.T("desktop.courseLib.searchBy"), &q.KeywordType, []string{s.T("desktop.courseLib.byName"), s.T("desktop.courseLib.byCode")}, q.Results.Busy, nil).MinWidth(130)
					theme.TextInput(c, "course-library-keyword", &q.Keyword, theme.TextInputOptions{
						Placeholder: s.T("desktop.courseLib.placeholder"),
						LeadingIcon: symbols.Search.Draw,
						Disabled:    q.Results.Busy,
						OnSubmitted: func(string) { s.SearchCourses() },
					}).Grow(1).MinWidth(240)
					if md3e.Button(c.Key("course-library-search"), s.T("desktop.courseLib.searchBtn"), md3e.ButtonOptions{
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

		loadStatus(c, s, "course-library-progress", s.T("desktop.courseLib.searching"), &q.Results)

		if !q.Results.Ready {
			if !q.Results.Busy {
				theme.EmptyStateCard(c, "course-lib-init", symbols.Search.Draw, s.T("desktop.courseLib.initTitle"), s.T("desktop.courseLib.initDesc"), "", nil)
			}
			return
		}

		if q.Results.Value.Notice != "" {
			theme.FeedbackBanner(c, "course-lib-notice", theme.StatusInfo, s.T("desktop.courseLib.noticeTitle"), q.Results.Value.Notice)
		}

		items := q.Results.Value.Items
		if len(items) == 0 {
			theme.EmptyStateCard(c, "course-lib-empty", symbols.Search.Draw, s.T("desktop.courseLib.emptyTitle"), s.T("desktop.courseLib.emptyDesc"), "", nil)
			return
		}

		theme.TonalSurfaceCard(c.Key("course-library-results-card"), func() {
			ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
					md3e.TitleText(c, s.T("desktop.courseLib.results"), md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
					theme.StatusPill(c, s.T("desktop.courseLib.count", "n", fmt.Sprintf("%d", len(items))), theme.StatusPrimary, theme.StatusPillOptions{TabularNums: true})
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
										theme.MetricPill(c, s.T("desktop.courseLib.credits", "n", itemCopy.Credit), theme.MetricPillOptions{
											ContainerColor: cc.Container,
											ContentColor:   cc.Content,
											Radius:         theme.RadiusBentoTag,
											TabularNums:    true,
										})
									}
									if itemCopy.Hours != "" {
										md3e.LabelText(c, s.T("desktop.courseLib.hours", "n", itemCopy.Hours), md3e.TextOptions{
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
					Label:           s.T("desktop.courseLib.gridLabel"),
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
				SupportingText: s.T("desktop.courseLib.codeLabel", "code", nonEmptyText(sel.Code, "—")),
				DismissOnScrim: true,
				Width:          460,
				Content: func() ui.Element {
					return ui.Column(c).FillWidth().Gap(8).Children(func() {
						detailRow(c, colors, s.T("desktop.courseLib.colCode"), nonEmptyText(sel.Code, "—"))
						detailRow(c, colors, s.T("desktop.courseLib.colCredits"), nonEmptyText(sel.Credit, "—"))
						detailRow(c, colors, s.T("desktop.courseLib.colHours"), nonEmptyText(sel.Hours, "—"))
						detailRow(c, colors, s.T("desktop.courseLib.colDept"), nonEmptyText(sel.Department, "—"))
						detailRow(c, colors, s.T("desktop.courseLib.colTeacher"), nonEmptyText(sel.Teacher, s.T("desktop.courseLib.teacherHint")))
						detailRow(c, colors, s.T("desktop.courseLib.colExam"), nonEmptyText(sel.Exam, "—"))
					})
				},
				Dismiss: &md3e.DialogAction{
					Label: s.T("desktop.courseLib.viewOfficial"),
					OnClick: func() {
						s.OpenExternal(officialURL)
					},
				},
				Confirm: &md3e.DialogAction{Label: s.T("desktop.common.close")},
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
					md3e.TitleText(c, s.T("desktop.skill.title"), md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
					md3e.BodyText(c, s.T("desktop.skill.subtitle"), md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: colors.OnSurfaceVariant,
					})
				})
				ui.Row(c).Gap(8).AlignItems(ui.Center).Shrink(0).Children(func() {
					if md3e.Button(c.Key("skill-test-refresh"), s.T("desktop.skill.refreshBtn"), md3e.ButtonOptions{
						Variant:     md3e.ButtonTonal,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.Refresh.Draw,
						Disabled:    result.Busy,
					}).Clicked() {
						s.FetchSkillTests()
					}
					if md3e.Button(c.Key("skill-test-official"), s.T("desktop.skill.official"), md3e.ButtonOptions{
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

		loadStatus(c, s, "skill-test-progress", s.T("desktop.skill.loading"), result)

		if !result.Ready {
			if !result.Busy {
				theme.EmptyStateCard(
					c,
					"skill-test-init",
					symbols.WorkspacePremium.Draw,
					s.T("desktop.skill.initTitle"),
					s.T("desktop.skill.initDesc"),
					s.T("desktop.skill.queryNow"),
					s.FetchSkillTests,
				)
			}
			return
		}

		headers := result.Value.Headers
		rows := result.Value.Rows
		if len(rows) == 0 {
			theme.EmptyStateCard(c, "skill-test-empty", symbols.WorkspacePremium.Draw, s.T("desktop.skill.emptyTitle"), s.T("desktop.skill.emptyDesc"), "", nil)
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
				examName := s.T("desktop.skill.defaultName")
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
								hLabel := s.T("desktop.skill.itemFmt", "n", fmt.Sprintf("%d", ci+1))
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
			Label:           s.T("desktop.skill.gridLabel"),
		})
		buildQuickLoginDialog(c, s)
	})
}
