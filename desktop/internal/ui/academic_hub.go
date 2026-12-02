package ui

import (
	"fmt"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/charts"
	"github.com/imicola/mygo-md3e/shape"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildAcademicHubView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	pageContainer(c, &s.AcademicScroll, func() {
		// 顶部标题 + SegmentedTabs（成绩单 / 考试日程）
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
			md3e.TextWith(c, "学业中心", md3e.TextOptions{
				Role:       tokens.HeadlineMedium,
				Emphasized: true,
				Color:      cs.OnBackground,
			})
			md3e.SegmentedTabs(c.Key("academic-sub-tabs"), []md3e.TabItem{
				{Key: "scores", Label: "成绩单", Icon: symbols.BarChart.Draw},
				{Key: "exams", Label: "考试日程", Icon: symbols.Schedule.Draw},
				{Key: "skill", Label: "等级考试"},
			}, md3e.PillTabsOptions{
				Selected: &s.Academic.SubTab,
				Label:    "学业中心视图切换",
			})
		})

		md3e.AnimatedContent(c.Key("academic-tab-content"), s.Academic.SubTab, func() {
			switch s.Academic.SubTab {
			case 1:
				buildExamsTab(c, s, th)
			case 2:
				buildSkillTests(c, s)
			default:
				buildScoresTab(c, s, th)
			}
		}, md3e.TransitionOptions{
			Mode: md3e.TransitionFadeThrough,
		})
	})
}

func buildScoresTab(c *ui.Context, s *app.State, th *md3e.Theme) {
	cs := th.Colors
	opts := query.Options{
		Course: s.Academic.ScoreQuery,
		Failed: s.Academic.FailedOnly,
		Merged: s.Academic.MergedScores,
	}
	switch s.Academic.PropertyFilter {
	case 1:
		p := academic.PropertyRequired
		opts.Property = &p
	case 2:
		p := academic.PropertyLimited
		opts.Property = &p
	case 3:
		p := academic.PropertyElective
		opts.Property = &p
	}
	data := s.Query.Scores(opts)
	stats := data.Stats
	allScores := s.Snapshot.Scores()

	ui.Column(c).FillWidth().Gap(16).Children(func() {
		// 1. 四栏核心指标卡（对齐 ScoreView.vue）
		md3e.BentoGrid(c.Key("scores-4-metrics"), func() {
			// 必修 GPA 卡：PrimaryContainer + Cookie9Sided 底纹 + / 5.0 + LinearWavyProgress
			theme.BentoAccentCard(c.Key("sc-m-gpa"), func() {
				ui.Column(c).FillWidth().Gap(8).Children(func() {
					md3e.LabelText(c, "必修 GPA（五分制）", md3e.TextOptions{
						Role:       tokens.LabelMedium,
						Emphasized: true,
						Color:      cs.OnPrimaryContainer.Alpha(0.84),
					})
					ui.Row(c).Gap(5).AlignItems(ui.End).Children(func() {
						md3e.HeadlineText(c, fmt.Sprintf("%.2f", stats.GPA), md3e.TextOptions{
							Role:        tokens.HeadlineMedium,
							Emphasized:  true,
							Color:       cs.OnPrimaryContainer,
							TabularNums: true,
						})
						md3e.LabelText(c, "/ 5.0", md3e.TextOptions{
							Role:        tokens.LabelMedium,
							Color:       cs.OnPrimaryContainer.Alpha(0.70),
							TabularNums: true,
						})
					})
					md3e.LinearWavyProgress(c.Key("sc-m-gpa-progress"), clamp01(stats.GPA/5.0), md3e.ProgressOptions{
						Label:     "GPA 进度",
						Thickness: 4,
					})
					md3e.LabelText(c, fmt.Sprintf("60 分=1.0 · 共 %d 门必修课", stats.CourseCount), md3e.TextOptions{
						Role:        tokens.LabelSmall,
						Color:       cs.OnPrimaryContainer.Alpha(0.76),
						TabularNums: true,
						MaxLines:    1,
					})
				})
			}, theme.BentoAccentCardOptions{
				ContainerColor: cs.PrimaryContainer,
				ContentColor:   cs.OnPrimaryContainer,
				Shape:          theme.OrganicCookie9Sided,
				Corner:         shape.CornerBottomRight,
				ShapeScale:     0.72,
				Padding:        16,
				Radius:         theme.RadiusBentoCard,
			})

			scoreMetricCard(c, "sc-m-avg", "加权平均分", fmt.Sprintf("%.1f", stats.WeightedAvg), fmt.Sprintf("优秀率 %d%%", stats.ExcellentRate), cs.SecondaryContainer, cs.OnSecondaryContainer)
			scoreMetricCard(c, "sc-m-cred", "已获必修 / 已修必修", fmt.Sprintf("%s / %s", app.FormatCredits(stats.EarnedCredits), app.FormatCredits(stats.TotalCredits)), "未出分/非必修规则以培养方案页为准", cs.TertiaryContainer, cs.OnTertiaryContainer)
			failPal := theme.SuccessColors(th.Dark)
			if stats.FailedCount > 0 {
				failPal = theme.DangerColors(th.Dark)
			}
			scoreMetricCard(c, "sc-m-fail", "挂科门数", fmt.Sprintf("%d 门", stats.FailedCount), fmt.Sprintf("挂科学分 %s · 重修 %d", app.FormatCredits(stats.FailedCredits), stats.RetakeCount), failPal.Container, failPal.Content)
		}, md3e.BentoGridOptions{
			CompactColumns:  2,
			MediumColumns:   2,
			ExpandedColumns: 4,
			Gap:             12,
			Label:           "成绩核心指标",
		})

		// 2. 三栏算法卡：学位资格 / 推免自检 / 学业风险
		md3e.BentoGrid(c.Key("scores-3-algo"), func() {
			// 学位资格
			degPal := theme.WarningColors(th.Dark)
			degTag := "未达门槛"
			if stats.Degree.Qualified {
				degPal = theme.SuccessColors(th.Dark)
				degTag = "已达标"
			}
			algoCard(c, "sc-algo-degree", "学位证资格", degTag,
				fmt.Sprintf("学位绩点 %.2f（门槛 %.1f）", stats.Degree.GPA, stats.Degree.Threshold),
				fmt.Sprintf("纳入 %d 门学位课 · 已获 %s / %s 学分", stats.Degree.CourseCount, app.FormatCredits(stats.Degree.EarnedCredits), app.FormatCredits(stats.Degree.RequiredCredits)),
				degPal)

			// 推免资格自检
			recPal := theme.WarningColors(th.Dark)
			recTag := "需关注"
			if stats.Recommend.Qualified {
				recPal = theme.SuccessColors(th.Dark)
				recTag = "符合初筛"
			}
			algoCard(c, "sc-algo-recommend", "推免资格自检", recTag,
				fmt.Sprintf("补考/重修 %d 门（上限 %d 门）", stats.Recommend.RetakeCount, stats.Recommend.RetakeLimit),
				fmt.Sprintf("必修 GPA %.2f · 全部通过：%v", stats.Recommend.GPA, boolCN(stats.Recommend.AllPassed)),
				recPal)

			// 学业风险预警
			riskPal := theme.SuccessColors(th.Dark)
			if stats.Risk.Level == "downgrade" {
				riskPal = theme.WarningColors(th.Dark)
			} else if stats.Risk.Level == "expel" {
				riskPal = theme.DangerColors(th.Dark)
			}
			algoCard(c, "sc-algo-risk", "学业风险预警", stats.Risk.Label,
				fmt.Sprintf("累计挂科 %s 学分", app.FormatCredits(stats.Risk.FailedCredits)),
				stats.Risk.Description,
				riskPal)
		}, md3e.BentoGridOptions{
			CompactColumns:  1,
			MediumColumns:   3,
			ExpandedColumns: 3,
			Gap:             12,
			Label:           "学位推免与学业风险评估",
		})

		// 3. 图表区：GPA 走势图 + 分数分布柱状图
		trend := academic.SemesterGPATrend(allScores)
		distLabels, distCounts := academic.ScoreDistribution(allScores)
		if len(allScores) > 0 {
			md3e.BentoGrid(c.Key("scores-charts-grid"), func() {
				theme.TonalSurfaceCard(c.Key("scores-gpa-chart-card"), func() {
					ui.Column(c).FillWidth().Gap(10).Children(func() {
						md3e.TextWith(c, "各学期 GPA 走势", md3e.TextOptions{
							Role:       tokens.TitleSmall,
							Emphasized: true,
						})
						labels := make([]string, len(trend))
						vals := make([]float64, len(trend))
						for i, pt := range trend {
							labels[i] = pt.Label
							vals[i] = pt.GPA
						}
						charts.LineChart(c.Key("scores-gpa-line-chart"), []charts.LineSeries{
							{
								Name:       "学期 GPA",
								Values:     vals,
								Color:      cs.Primary,
								FillArea:   true,
								ShowPoints: true,
							},
						}, charts.LineChartOptions{
							Labels:     labels,
							EmptyText:  "暂无可绘制的学期绩点数据",
							Height:     200,
							YMin:       0,
							YMax:       5.0,
							HasYDomain: true,
							YTicks:     5,
							Label:      "各学期 GPA 走势图",
							ValueFormatter: func(v float64) string {
								return fmt.Sprintf("%.2f", v)
							},
						})
					})
				}, theme.TonalSurfaceCardOptions{
					Padding: 16,
					Radius:  theme.RadiusBentoCard,
				})

				theme.TonalSurfaceCard(c.Key("scores-dist-chart-card"), func() {
					ui.Column(c).FillWidth().Gap(10).Children(func() {
						md3e.TextWith(c, "分数段分布（去重后）", md3e.TextOptions{
							Role:       tokens.TitleSmall,
							Emphasized: true,
						})
						charts.BarChart(c.Key("scores-dist-bar-chart"), []charts.BarSeries{
							{
								Name:   "课程数",
								Values: distCounts,
								Color:  cs.Tertiary,
							},
						}, charts.BarChartOptions{
							Categories: distLabels,
							Height:     200,
							ShowValues: true,
							Label:      "分数段分布柱状图",
							ValueFormatter: func(v float64) string {
								return fmt.Sprintf("%.0f 门", v)
							},
						})
					})
				}, theme.TonalSurfaceCardOptions{
					Padding: 16,
					Radius:  theme.RadiusBentoCard,
				})
			}, md3e.BentoGridOptions{
				CompactColumns:  1,
				MediumColumns:   2,
				ExpandedColumns: 2,
				Gap:             12,
				Label:           "成绩图表分析",
			})
		}

		// 4. 筛选栏与课程成绩清单
		theme.TonalSurfaceCard(c.Key("scores-list-card"), func() {
			ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Wrap().Children(func() {
					sf := md3e.TextField(c.Key("scores-search-input"), &s.Academic.ScoreQuery, md3e.TextFieldOptions{
						Variant:     md3e.TextFieldOutlined,
						Placeholder: "搜索课程名称或课程号…",
						LeadingIcon: symbols.Search.Draw,
					})
					sf.Grow(1).MinWidth(220)

					md3e.SegmentedTabs(c.Key("scores-prop-filter"), []md3e.TabItem{
						{Key: "all", Label: "全部"},
						{Key: "req", Label: "必修"},
						{Key: "lim", Label: "限选"},
						{Key: "ele", Label: "任选"},
					}, md3e.PillTabsOptions{
						Selected: &s.Academic.PropertyFilter,
						Label:    "选课属性筛选",
					})

					md3e.FilterChip(c.Key("scores-failed-only"), &s.Academic.FailedOnly, "仅看挂科")
					md3e.FilterChip(c.Key("scores-merged-toggle"), &s.Academic.MergedScores, "合并重修")
				})

				if s.Academic.MergedScores {
					md3e.TextWith(c, fmt.Sprintf("共 %d 门课程（去重合并）", len(data.Courses)), md3e.TextOptions{
						Role:  tokens.LabelSmall,
						Color: cs.OnSurfaceVariant,
					})
					if len(data.Courses) == 0 {
						emptyHint(c, cs, "暂无符合条件的成绩记录")
					} else {
						for i, entry := range data.Courses {
							buildScoreRow(c, th, fmt.Sprintf("sc-m-row-%d", i), entry.Record, entry.IsRetake, entry.RecordCount)
						}
					}
				} else {
					md3e.TextWith(c, fmt.Sprintf("共 %d 条成绩记录（总计 %d 条）", len(data.Scores), data.Total), md3e.TextOptions{
						Role:  tokens.LabelSmall,
						Color: cs.OnSurfaceVariant,
					})
					if len(data.Scores) == 0 {
						emptyHint(c, cs, "暂无符合条件的成绩记录")
					} else {
						for i, rec := range data.Scores {
							buildScoreRow(c, th, fmt.Sprintf("sc-row-%d", i), rec, false, 1)
						}
					}
				}
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 18,
			Radius:  theme.RadiusCard,
		})
	})
}

func scoreMetricCard(c *ui.Context, key, title, value, sub string, bg, fg ui.Color) {
	theme.TonalSurfaceCard(c.Key(key), func() {
		ui.Column(c).FillWidth().Gap(4).Children(func() {
			md3e.TextWith(c, title, md3e.TextOptions{
				Role:  tokens.LabelMedium,
				Color: fg.Alpha(0.80),
			})
			md3e.TextWith(c, value, md3e.TextOptions{
				Role:        tokens.HeadlineSmall,
				Emphasized:  true,
				Color:       fg,
				TabularNums: true,
			})
			md3e.TextWith(c, sub, md3e.TextOptions{
				Role:        tokens.LabelSmall,
				Color:       fg.Alpha(0.75),
				TabularNums: true,
				MaxLines:    1,
			})
		})
	}, theme.TonalSurfaceCardOptions{
		ContainerColor: bg,
		ContentColor:   fg,
		Padding:        16,
		Radius:         theme.RadiusBentoCard,
	})
}

func algoCard(c *ui.Context, key, title, badge, headline, desc string, pal theme.SemanticPalette) {
	theme.TonalSurfaceCard(c.Key(key), func() {
		ui.Column(c).FillWidth().Gap(6).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
				md3e.TextWith(c, title, md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
					Color:      pal.Content,
				})
				theme.MetricPill(c, badge, theme.MetricPillOptions{
					ContainerColor: pal.Accent.Alpha(0.22),
					ContentColor:   pal.Content,
					Radius:         theme.RadiusBentoTag,
				})
			})
			md3e.TextWith(c, headline, md3e.TextOptions{
				Role:        tokens.TitleMedium,
				Emphasized:  true,
				Color:       pal.Content,
				TabularNums: true,
			})
			md3e.TextWith(c, desc, md3e.TextOptions{
				Role:  tokens.BodySmall,
				Color: pal.Content.Alpha(0.84),
			})
		})
	}, theme.TonalSurfaceCardOptions{
		ContainerColor: pal.Container,
		ContentColor:   pal.Content,
		Padding:        16,
		Radius:         theme.RadiusBentoCard,
	})
}

func buildScoreRow(c *ui.Context, th *md3e.Theme, key string, rec model.ScoreRecord, isRetake bool, count int) {
	cs := th.Colors
	gp := academic.GradePoint(rec.Score)
	scoreColor := cs.OnSurface
	scoreBg := cs.SurfaceContainerHigh
	if rec.Pending {
		w := theme.WarningColors(th.Dark)
		scoreBg = w.Container
		scoreColor = w.Content
	} else if !rec.Passed {
		d := theme.DangerColors(th.Dark)
		scoreBg = d.Container
		scoreColor = d.Content
	} else if gp >= 4.0 {
		ok := theme.SuccessColors(th.Dark)
		scoreBg = ok.Container
		scoreColor = ok.Content
	}

	ui.Row(c.Key(key)).
		FillWidth().
		MinWidth(0).
		Background(cs.SurfaceContainerLow).
		Radius(theme.RadiusLarge).
		Padding(10, 14, 10, 14).
		Gap(12).
		AlignItems(ui.Center).
		Children(func() {
			ui.Column(c).Grow(1).MinWidth(0).Gap(3).Children(func() {
				ui.Row(c).Gap(6).AlignItems(ui.Center).Wrap().Children(func() {
					md3e.TextWith(c, rec.CourseName, md3e.TextOptions{
						Role:       tokens.TitleSmall,
						Emphasized: true,
						Color:      cs.OnSurface,
					})
					if prop := academic.ResolveProperty(rec.Property).Label(); prop != "" {
						theme.MetricPill(c, prop, theme.MetricPillOptions{
							ContainerColor: cs.SecondaryContainer,
							ContentColor:   cs.OnSecondaryContainer,
							Radius:         theme.RadiusBentoTag,
						})
					}
					if isRetake || count > 1 {
						theme.MetricPill(c, fmt.Sprintf("重修×%d", count), theme.MetricPillOptions{
							ContainerColor: theme.WarningColors(th.Dark).Container,
							ContentColor:   theme.WarningColors(th.Dark).Content,
							Radius:         theme.RadiusBentoTag,
						})
					}
				})
				meta := fmt.Sprintf("%s %s · %s 学分", rec.Year, rec.Term, app.FormatCredits(rec.Credit))
				if rec.CourseID != "" {
					meta += " · " + rec.CourseID
				}
				if rec.ExamType != "" && rec.ExamType != "正常考试" {
					meta += " · " + rec.ExamType
				}
				md3e.TextWith(c, meta, md3e.TextOptions{
					Role:        tokens.LabelSmall,
					Color:       cs.OnSurfaceVariant,
					TabularNums: true,
				})
			})

			ui.Column(c).AlignItems(ui.End).Gap(2).Shrink(0).Children(func() {
				theme.MetricPill(c, nonEmptyText(rec.Score, "待定"), theme.MetricPillOptions{
					ContainerColor: scoreBg,
					ContentColor:   scoreColor,
					Radius:         theme.RadiusBentoTag,
					TabularNums:    true,
				})
				md3e.TextWith(c, fmt.Sprintf("绩点 %.1f", gp), md3e.TextOptions{
					Role:        tokens.LabelSmall,
					Color:       cs.OnSurfaceVariant,
					TabularNums: true,
				})
			})
		})
}

func buildExamsTab(c *ui.Context, s *app.State, th *md3e.Theme) {
	cs := th.Colors
	data := s.Query.Exams(query.Options{All: s.Academic.ExamsAll})
	kw := strings.ToLower(strings.TrimSpace(s.Academic.ExamQuery))
	filtered := make([]query.ExamWithStatus, 0, len(data.Exams))
	for _, ex := range data.Exams {
		if kw != "" && !strings.Contains(strings.ToLower(ex.Exam.CourseName), kw) &&
			!strings.Contains(strings.ToLower(ex.Exam.Location), kw) {
			continue
		}
		filtered = append(filtered, ex)
	}

	ui.Column(c).FillWidth().Gap(14).Children(func() {
		ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Wrap().Children(func() {
			scopeIdx := 0
			if s.Academic.ExamsAll {
				scopeIdx = 1
			}
			md3e.SegmentedTabs(c.Key("exams-scope-tabs"), []md3e.TabItem{
				{Key: "recent", Label: "近期考试"},
				{Key: "all", Label: "全部考试"},
			}, md3e.PillTabsOptions{
				Selected: &scopeIdx,
				Label:    "考试范围切换",
				Changed: func(i int) {
					s.Academic.ExamsAll = i == 1
				},
			})

			ef := md3e.TextField(c.Key("exams-search"), &s.Academic.ExamQuery, md3e.TextFieldOptions{
				Variant:     md3e.TextFieldOutlined,
				Placeholder: "搜索考试科目或地点…",
				LeadingIcon: symbols.Search.Draw,
			})
			ef.Grow(1).MinWidth(220)
			if md3e.Button(c.Key("exam-export"), "导出考试日历 (.ics)", md3e.ButtonOptions{
				Variant:     md3e.ButtonTonal,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Download.Draw,
				Disabled:    s.ExportingCalendar || len(filtered) == 0,
			}).Clicked() {
				s.ExportExamCalendar(filtered)
			}
		})

		if len(filtered) == 0 {
			theme.EmptyStateCard(c, "exams-empty-card", symbols.Schedule.Draw, "暂无考试安排记录", "同步教务数据或切换「全部考试」以查看历史考试记录。", "", nil)
			return
		}

		// 对齐上游 ExamView.vue（6f59b53）：2-3 列 MD3E 9 瓣曲奇倒计时 Bento 卡片
		md3e.BentoGrid(c.Key("exams-bento-grid"), func() {
			for i, item := range filtered {
				itemCopy := item
				days, hasDate := examDaysUntil(itemCopy.Exam.Time, s.Clock.Today)
				isFinished := itemCopy.Status == "已结束" || (hasDate && days < 0)
				isUrgent := !isFinished && ((hasDate && days <= 3) || itemCopy.Status == "今日考试")

				cardBg := cs.SurfaceContainer
				cardFg := cs.OnSurface
				cookieBg := cs.PrimaryContainer
				cookieFg := cs.OnPrimaryContainer
				iconCol := cs.Primary
				if isUrgent {
					cardBg = cs.ErrorContainer
					cardFg = cs.OnErrorContainer
					cookieBg = cs.Error.Alpha(0.18)
					cookieFg = cs.Error
					iconCol = cs.OnErrorContainer
				} else if isFinished {
					cardBg = cs.SurfaceContainerLow
					cardFg = cs.OnSurfaceVariant
					cookieBg = cs.SurfaceContainerHigh
					cookieFg = cs.OnSurfaceVariant
					iconCol = cs.OnSurfaceVariant
				}

				countBig := "待考"
				countSub := nonEmptyText(itemCopy.Exam.Property, "")
				if isFinished {
					countBig = "已考"
					countSub = "已结束"
				} else if hasDate {
					if days <= 0 {
						countBig = "今天"
						countSub = "开考"
					} else {
						countBig = fmt.Sprintf("%d", days)
						countSub = "天后"
					}
				} else if itemCopy.Status != "" {
					countBig = itemCopy.Status
				}

				theme.BentoAccentCard(c.Key(fmt.Sprintf("exam-card-%d", i)), func() {
					ui.Row(c).FillWidth().Gap(14).AlignItems(ui.Center).Children(func() {
						// 左侧/右侧 9 瓣曲奇大号倒计时徽章
						poly := theme.OrganicPolygon(theme.OrganicCookie9Sided)
						cBg, cFg := cookieBg, cookieFg
						ui.Box(c).Size(78, 78).Shrink(0).AlignItems(ui.Center).Justify(ui.Center).Draw(func(p *ui.Painter, r ui.Rect) {
							if poly != nil {
								shape.DrawShape(p, poly, r, cBg)
							} else {
								p.Fill(r, cBg, r.W*0.5)
							}
						}).Children(func() {
							ui.Column(c).AlignItems(ui.Center).Gap(1).Children(func() {
								md3e.TitleText(c, countBig, md3e.TextOptions{
									Role:        tokens.HeadlineSmall,
									Emphasized:  true,
									Color:       cFg,
									TabularNums: true,
									MaxLines:    1,
								})
								if countSub != "" {
									md3e.LabelText(c, countSub, md3e.TextOptions{
										Role:     tokens.LabelSmall,
										Color:    cFg.Alpha(0.85),
										MaxLines: 1,
									})
								}
							})
						})

						// 主信息区：科目名、时间、地点、属性/课程号 + 单场导出日历
						ui.Column(c).Grow(1).MinWidth(0).Gap(5).Children(func() {
							md3e.TitleText(c, itemCopy.Exam.CourseName, md3e.TextOptions{
								Role:       tokens.TitleSmall,
								Emphasized: true,
								Color:      cardFg,
								MaxLines:   2,
							})
							ui.Row(c).Gap(5).AlignItems(ui.Center).Children(func() {
								col := iconCol
								ui.Box(c).Size(14, 14).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
									symbols.Schedule.Draw(p, r, col)
								})
								md3e.BodyText(c, nonEmptyText(itemCopy.Exam.Time, "时间待定"), md3e.TextOptions{
									Role:        tokens.BodySmall,
									Color:       cardFg.Alpha(0.88),
									TabularNums: true,
									MaxLines:    1,
								})
							})
							ui.Row(c).Gap(5).AlignItems(ui.Center).Children(func() {
								col := iconCol
								ui.Box(c).Size(14, 14).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
									symbols.NearMe.Draw(p, r, col)
								})
								md3e.BodyText(c, nonEmptyText(itemCopy.Exam.Location, "考场待定"), md3e.TextOptions{
									Role:       tokens.BodySmall,
									Emphasized: true,
									Color:      cardFg.Alpha(0.92),
									MaxLines:   1,
								})
							})
							ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(6).Children(func() {
								meta := strings.Trim(strings.Join([]string{itemCopy.Exam.Property, itemCopy.Exam.CourseID}, " · "), " ·")
								if meta != "" {
									md3e.LabelText(c, meta, md3e.TextOptions{
										Role:        tokens.LabelSmall,
										Color:       cardFg.Alpha(0.72),
										TabularNums: true,
										MaxLines:    1,
									})
								}
								if !isFinished {
									if md3e.Button(c.Key(fmt.Sprintf("exam-ics-%d", i)), "加到日历", md3e.ButtonOptions{
										Variant:     md3e.ButtonTonal,
										Size:        tokens.SizeXS,
										LeadingIcon: symbols.Download.Draw,
										Disabled:    s.ExportingCalendar,
									}).Clicked() {
										s.ExportExamCalendar([]query.ExamWithStatus{itemCopy})
									}
								}
							})
						})
					})
				}, theme.BentoAccentCardOptions{
					ContainerColor: cardBg,
					ContentColor:   cardFg,
					Shape:          theme.OrganicClover4Leaf,
					Corner:         shape.CornerBottomRight,
					ShapeScale:     0.66,
					Padding:        16,
					Radius:         theme.RadiusBentoCard,
				})
			}
		}, md3e.BentoGridOptions{
			CompactColumns:  1,
			MediumColumns:   2,
			ExpandedColumns: 3,
			Gap:             14,
			Label:           "考试安排卡片网格",
		})
	})
}

func emptyHint(c *ui.Context, cs tokens.ColorScheme, text string) {
	ui.Box(c).FillWidth().Padding(24).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
		md3e.TextWith(c, text, md3e.TextOptions{
			Role:  tokens.BodyMedium,
			Color: cs.OnSurfaceVariant,
		})
	})
}

func boolCN(v bool) string {
	if v {
		return "是"
	}
	return "否"
}
