package ui

import (
	"fmt"
	"sort"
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
		// 顶部标题 + SegmentedTabs（成绩单 / 等级考试）
		guideArea := ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
			md3e.TextWith(c, s.T("desktop.acad.title"), md3e.TextOptions{
				Role:       tokens.HeadlineMedium,
				Emphasized: true,
				Color:      cs.OnBackground,
			})
			theme.GlassSegmentedTabs(c.Key("academic-sub-tabs"), []md3e.TabItem{
				{Key: "scores", Label: s.T("desktop.acad.tabScores"), Icon: symbols.BarChart.Draw},
				{Key: "skill", Label: s.T("desktop.acad.tabSkill")},
			}, md3e.PillTabsOptions{
				Selected: &s.Academic.SubTab,
				Label:    s.T("desktop.acad.switchLabel"),
				Changed: func(i int) {
					if i == 1 && !s.SkillTests.Ready && !s.SkillTests.Busy && s.Snapshot.LoggedIn() {
						s.FetchSkillTests()
					}
				},
			})
		})
		guideAnchor(c, s, "grades", guideArea)

		md3e.AnimatedContent(c.Key("academic-tab-content"), s.Academic.SubTab, func() {
			switch s.Academic.SubTab {
			case 1:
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
	data := s.ScoreData()
	stats := data.Stats
	allScores := s.Snapshot.Scores()
	excellentLabel := s.T("desktop.acad.excDash")
	if stats.GPAAvailable {
		excellentLabel = s.T("desktop.acad.excFmt", "pct", fmt.Sprintf("%d", stats.ExcellentRate))
	}
	scores := filterScoreRecords(data.Scores, s.Academic.ScoreSemester, s.Academic.PassFilter)
	courses := filterScoreCourses(data.Courses, s.Academic.ScoreSemester, s.Academic.PassFilter)
	semesters := scoreSemesterOptions(allScores)

	ui.Column(c).FillWidth().Gap(16).Children(func() {
		// 1. 四栏核心指标卡（对齐 ScoreView.vue）
		md3e.BentoGrid(c.Key("scores-4-metrics"), func() {
			// 必修 GPA 卡：PrimaryContainer + Cookie9Sided 底纹 + / 5.0 + LinearWavyProgress
			theme.BentoAccentCard(c.Key("sc-m-gpa"), func() {
				ui.Column(c).FillWidth().Gap(8).Children(func() {
					md3e.LabelText(c, s.T("desktop.acad.reqGPA"), md3e.TextOptions{
						Role:       tokens.LabelMedium,
						Emphasized: true,
						Color:      cs.OnPrimaryContainer,
					})
					ui.Row(c).Gap(5).AlignItems(ui.End).Children(func() {
						md3e.HeadlineText(c, academic.FormatMeasured(stats.GPA, stats.GPAAvailable, 2), md3e.TextOptions{
							Role:        tokens.HeadlineMedium,
							Emphasized:  true,
							Color:       cs.OnPrimaryContainer,
							TabularNums: true,
						})
						md3e.LabelText(c, "/ 5.0", md3e.TextOptions{
							Role:        tokens.LabelMedium,
							Color:       cs.OnPrimaryContainer,
							TabularNums: true,
						})
					})
					if stats.GPAAvailable {
						md3e.LinearWavyProgress(c.Key("sc-m-gpa-progress"), clamp01(stats.GPA/5.0), md3e.ProgressOptions{
							Label:     s.T("desktop.dash.gpaProgress"),
							Thickness: 4,
						})
					}
					md3e.LabelText(c, s.T("desktop.acad.gradedCount", "graded", fmt.Sprintf("%d", stats.GradedCourseCount), "total", fmt.Sprintf("%d", stats.CourseCount)), md3e.TextOptions{
						Role:        tokens.LabelSmall,
						Color:       cs.OnPrimaryContainer,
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

			scoreMetricCard(c, "sc-m-avg", s.T("desktop.acad.weightedAvg"), academic.FormatMeasured(stats.WeightedAvg, stats.GPAAvailable, 1), excellentLabel, cs.OnSurface)
			scoreMetricCard(c, "sc-m-cred", s.T("desktop.acad.earnedTotal"), fmt.Sprintf("%s / %s", app.FormatCredits(stats.EarnedCredits), app.FormatCredits(stats.TotalCredits)), s.T("desktop.acad.earnedNote"), cs.OnSurface)
			failPal := theme.SuccessColorsFor(th)
			if stats.FailedCount > 0 {
				failPal = theme.DangerColorsFor(th)
			}
			scoreMetricCard(c, "sc-m-fail", s.T("desktop.acad.failCount"), s.T("desktop.acad.coursesCount", "n", fmt.Sprintf("%d", stats.FailedCount)), s.T("desktop.acad.failSub", "credits", app.FormatCredits(stats.FailedCredits), "retake", fmt.Sprintf("%d", stats.RetakeCount)), failPal.Accent)
		}, md3e.BentoGridOptions{
			CompactColumns:  2,
			MediumColumns:   2,
			ExpandedColumns: 4,
			Gap:             12,
			Label:           s.T("desktop.acad.metricsLabel"),
		})

		buildGradeForecastPanel(c, s, th)

		// 2. 三栏算法卡：学位资格 / 推免自检 / 学业风险
		md3e.BentoGrid(c.Key("scores-3-algo"), func() {
			// 学位资格
			degPal := theme.WarningColorsFor(th)
			degTag := s.T("desktop.acad.degBelow")
			if !stats.Degree.GPAAvailable {
				degTag = s.T("desktop.acad.degPending")
			} else if stats.Degree.Qualified {
				degPal = theme.SuccessColorsFor(th)
				degTag = s.T("desktop.acad.degPass")
			}
			algoCard(c, "sc-algo-degree", s.T("desktop.acad.degTitle"), degTag,
				s.T("desktop.acad.degVal", "gpa", academic.FormatMeasured(stats.Degree.GPA, stats.Degree.GPAAvailable, 2), "threshold", fmt.Sprintf("%.1f", stats.Degree.Threshold)),
				s.T("desktop.acad.degSub", "count", fmt.Sprintf("%d", stats.Degree.CourseCount), "earned", app.FormatCredits(stats.Degree.EarnedCredits), "req", app.FormatCredits(stats.Degree.RequiredCredits)),
				degPal)

			recommendConditionCard(c, s, stats.Recommend)

			// 学业风险预警
			riskPal := theme.SuccessColorsFor(th)
			if stats.Risk.Level == "downgrade" {
				riskPal = theme.WarningColorsFor(th)
			} else if stats.Risk.Level == "expel" {
				riskPal = theme.DangerColorsFor(th)
			}
			algoCard(c, "sc-algo-risk", s.T("desktop.acad.riskTitle"), stats.Risk.Label,
				s.T("desktop.acad.riskVal", "credits", app.FormatCredits(stats.Risk.FailedCredits)),
				stats.Risk.Description,
				riskPal)
		}, md3e.BentoGridOptions{
			CompactColumns:  1,
			MediumColumns:   3,
			ExpandedColumns: 3,
			Gap:             12,
			Label:           s.T("desktop.acad.algoLabel"),
		})

		// 3. 图表区：GPA 走势图 + 分数分布柱状图
		trend, distLabels, distCounts := s.ScoreCharts()
		// 区分没有可统计的分数与某一分数段为零。
		total := 0
		for _, count := range distCounts {
			total += int(count)
		}
		if total == 0 {
			distLabels, distCounts = nil, nil
		}
		if len(allScores) > 0 {
			md3e.BentoGrid(c.Key("scores-charts-grid"), func() {
				theme.TonalSurfaceCard(c.Key("scores-gpa-chart-card"), func() {
					ui.Column(c).FillWidth().Gap(10).Children(func() {
						md3e.TextWith(c, s.T("desktop.acad.gpaTrend"), md3e.TextOptions{
							Role:       tokens.TitleSmall,
							Emphasized: true,
						})
						if len(trend) == 0 {
							md3e.TextWith(c, s.T("desktop.acad.noTrendData"), md3e.TextOptions{Role: tokens.BodyMedium, Color: cs.OnSurfaceVariant})
							return
						}
						labels := make([]string, len(trend))
						vals := make([]float64, len(trend))
						for i, pt := range trend {
							labels[i] = pt.Label
							vals[i] = pt.GPA
						}
						charts.LineChart(c.Key("scores-gpa-line-chart"), []charts.LineSeries{
							{
								Name:       s.T("desktop.acad.termGPA"),
								Values:     vals,
								FillArea:   true,
								ShowPoints: true,
							},
						}, charts.LineChartOptions{
							Labels:     labels,
							MaxXLabels: 6,
							Curve:      charts.CurveLinear,
							EmptyText:  s.T("desktop.acad.noTrendData"),
							Height:     200,
							YMin:       0,
							YMax:       5.0,
							HasYDomain: true,
							YTicks:     5,
							Label:      s.T("desktop.acad.gpaChartLabel"),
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
						md3e.TextWith(c, s.T("desktop.acad.distTitle"), md3e.TextOptions{
							Role:       tokens.TitleSmall,
							Emphasized: true,
						})
						md3e.TextWith(c, s.T("desktop.acad.distSub"), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
						if total == 0 {
							md3e.TextWith(c, s.T("desktop.acad.noDistData"), md3e.TextOptions{Role: tokens.BodyMedium, Color: cs.OnSurfaceVariant})
							return
						}
						// 单序列优先延续品牌辅助色，对比不足时采用图表色板。
						barColor := cs.Tertiary
						minRatio := 3.0
						if th.Contrast >= tokens.ContrastHigh {
							minRatio = 4.5
						} else if th.Contrast >= tokens.ContrastMedium {
							minRatio = 3.5
						}
						if tokens.ContrastRatio(barColor, cs.SurfaceContainer) < minRatio {
							barColor = charts.SeriesColor(th, 1)
						}
						charts.BarChart(c.Key("scores-dist-bar-chart"), []charts.BarSeries{
							{
								Name:   s.T("desktop.acad.courseCount"),
								Values: distCounts,
								Color:  barColor,
							},
						}, charts.BarChartOptions{
							Categories: distLabels,
							EmptyText:  s.T("desktop.acad.noDistData"),
							Height:     200,
							ShowValues: true,
							Label:      s.T("desktop.acad.distChartLabel"),
							ValueFormatter: func(v float64) string {
								return fmt.Sprintf("%.0f", v)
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
				Label:           s.T("desktop.acad.chartsLabel"),
			})
		}

		// 4. 筛选栏与课程成绩清单
		theme.TonalSurfaceCard(c.Key("scores-list-card"), func() {
			ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Gap(10).AlignItems(ui.End).Wrap().Children(func() {
					sf := theme.TextInput(c, "scores-search-input", &s.Academic.ScoreQuery, theme.TextInputOptions{
						Placeholder: s.T("desktop.acad.searchPh"),
						LeadingIcon: symbols.Search.Draw,
					})
					sf.Grow(1).MinWidth(220)

					semesterChoices := make([]md3e.SelectChoice[string], 0, len(semesters)+1)
					semesterChoices = append(semesterChoices, md3e.SelectChoice[string]{Value: "", Label: s.T("desktop.academic.allSemesters")})
					for _, semester := range semesters {
						semesterChoices = append(semesterChoices, md3e.SelectChoice[string]{Value: semester, Label: semester})
					}
					md3e.Select(c.Key("scores-semester"), &s.Academic.ScoreSemester, semesterChoices, md3e.SelectOptions[string]{
						Label:   s.T("desktop.acad.semester"),
						Variant: md3e.TextFieldOutlined,
					}).MinWidth(170)
				})

				ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Wrap().Children(func() {
					theme.GlassSegmentedTabs(c.Key("scores-prop-filter"), []md3e.TabItem{
						{Key: "all", Label: s.T("desktop.acad.propAll")},
						{Key: "req", Label: s.T("desktop.acad.propReq")},
						{Key: "lim", Label: s.T("desktop.acad.propLim")},
						{Key: "ele", Label: s.T("desktop.acad.propEle")},
						{Key: "other", Label: s.T("desktop.acad.propOther")},
					}, md3e.PillTabsOptions{
						Selected:   &s.Academic.PropertyFilter,
						Label:      s.T("desktop.acad.propFilterLabel"),
						Scrollable: true,
					})

					theme.GlassSegmentedTabs(c.Key("scores-pass-filter"), []md3e.TabItem{
						{Key: "all", Label: s.T("desktop.acad.statusAll")},
						{Key: "passed", Label: s.T("desktop.acad.statusPassed")},
						{Key: "failed", Label: s.T("desktop.acad.statusFailed")},
						{Key: "pending", Label: s.T("desktop.acad.statusPending")},
					}, md3e.PillTabsOptions{
						Selected:   &s.Academic.PassFilter,
						Label:      s.T("desktop.acad.statusLabel"),
						Scrollable: true,
					})

					md3e.FilterChip(c.Key("scores-merged-toggle"), &s.Academic.MergedScores, s.T("desktop.acad.mergeRetake"))
				})

				if s.Academic.MergedScores {
					md3e.TextWith(c, s.T("desktop.acad.mergedSummary", "n", fmt.Sprintf("%d", len(courses))), md3e.TextOptions{
						Role:  tokens.LabelSmall,
						Color: cs.OnSurfaceVariant,
					})
					if len(courses) == 0 {
						emptyHint(c, cs, s.T("desktop.acad.noScores"))
					} else {
						for i, entry := range courses {
							buildScoreRow(c, s, th, fmt.Sprintf("sc-m-row-%d", i), entry.Record, entry.IsRetake, entry.RecordCount)
						}
					}
				} else {
					md3e.TextWith(c, s.T("desktop.acad.rawSummary", "n", fmt.Sprintf("%d", len(scores)), "total", fmt.Sprintf("%d", data.Total)), md3e.TextOptions{
						Role:  tokens.LabelSmall,
						Color: cs.OnSurfaceVariant,
					})
					if len(scores) == 0 {
						emptyHint(c, cs, s.T("desktop.acad.noScores"))
					} else {
						for i, rec := range scores {
							buildScoreRow(c, s, th, fmt.Sprintf("sc-row-%d", i), rec, false, 1)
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

func scoreSemesterOf(record model.ScoreRecord) string {
	return strings.TrimSpace(strings.TrimSpace(record.Year) + " " + strings.TrimSpace(record.Term))
}

func scoreSemesterOptions(scores []model.ScoreRecord) []string {
	seen := map[string]bool{}
	options := make([]string, 0, 12)
	for _, record := range scores {
		semester := scoreSemesterOf(record)
		if semester == "" || seen[semester] {
			continue
		}
		seen[semester] = true
		options = append(options, semester)
	}
	sort.SliceStable(options, func(i, j int) bool {
		leftYear, leftTerm, _ := strings.Cut(options[i], " ")
		rightYear, rightTerm, _ := strings.Cut(options[j], " ")
		return academic.SemesterSortKey(leftYear, leftTerm) > academic.SemesterSortKey(rightYear, rightTerm)
	})
	return options
}

func scoreMatchesFilters(record model.ScoreRecord, semester string, pass int) bool {
	if semester != "" && scoreSemesterOf(record) != semester {
		return false
	}
	switch pass {
	case 1:
		return record.Passed && !record.Pending
	case 2:
		return !record.Passed && !record.Pending
	case 3:
		return record.Pending
	default:
		return true
	}
}

func filterScoreRecords(records []model.ScoreRecord, semester string, pass int) []model.ScoreRecord {
	if semester == "" && pass == 0 {
		return records
	}
	out := make([]model.ScoreRecord, 0, len(records))
	for _, record := range records {
		if scoreMatchesFilters(record, semester, pass) {
			out = append(out, record)
		}
	}
	return out
}

func filterScoreCourses(courses []query.CourseEntry, semester string, pass int) []query.CourseEntry {
	if semester == "" && pass == 0 {
		return courses
	}
	out := make([]query.CourseEntry, 0, len(courses))
	for _, entry := range courses {
		if scoreMatchesFilters(entry.Record, semester, pass) {
			out = append(out, entry)
		}
	}
	return out
}

func scoreMetricCard(c *ui.Context, key, title, value, sub string, valueColor ui.Color) {
	cs := md3e.CurrentTheme(c).Colors
	theme.TonalSurfaceCard(c.Key(key), func() {
		ui.Column(c).FillWidth().Gap(4).Children(func() {
			md3e.TextWith(c, title, md3e.TextOptions{
				Role:  tokens.LabelMedium,
				Color: cs.OnSurfaceVariant,
			})
			md3e.TextWith(c, value, md3e.TextOptions{
				Role:        tokens.HeadlineSmall,
				Emphasized:  true,
				Color:       valueColor,
				TabularNums: true,
			})
			md3e.TextWith(c, sub, md3e.TextOptions{
				Role:        tokens.LabelSmall,
				Color:       cs.OnSurfaceVariant,
				TabularNums: true,
				MaxLines:    2,
			})
		})
	}, theme.TonalSurfaceCardOptions{
		Padding: 16,
		Radius:  theme.RadiusBentoCard,
	})
}

func algoCard(c *ui.Context, key, title, badge, headline, desc string, pal theme.SemanticPalette) {
	cs := md3e.CurrentTheme(c).Colors
	theme.TonalSurfaceCard(c.Key(key), func() {
		ui.Column(c).FillWidth().Gap(6).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(4).Children(func() {
				md3e.TextWith(c, title, md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
					Color:      cs.OnSurfaceVariant,
				})
				theme.MetricPill(c, badge, theme.MetricPillOptions{
					ContainerColor: pal.Container,
					ContentColor:   pal.Content,
					Radius:         theme.RadiusBentoTag,
				})
			})
			md3e.TextWith(c, headline, md3e.TextOptions{
				Role:        tokens.TitleMedium,
				Emphasized:  true,
				Color:       cs.OnSurface,
				TabularNums: true,
			})
			md3e.TextWith(c, desc, md3e.TextOptions{
				Role:  tokens.BodySmall,
				Color: cs.OnSurfaceVariant,
			})
		})
	}, theme.TonalSurfaceCardOptions{
		Padding: 16,
		Radius:  theme.RadiusBentoCard,
	})
}

func buildScoreRow(c *ui.Context, s *app.State, th *md3e.Theme, key string, rec model.ScoreRecord, isRetake bool, count int) {
	cs := th.Colors
	gp := academic.GradePoint(rec.Score)
	scoreColor := cs.OnSurface
	scoreBg := cs.SurfaceContainerHigh
	if rec.Pending {
		w := theme.WarningColorsFor(th)
		scoreBg = w.Container
		scoreColor = w.Content
	} else if !rec.Passed {
		d := theme.DangerColorsFor(th)
		scoreBg = d.Container
		scoreColor = d.Content
	} else if gp >= 4.0 {
		ok := theme.SuccessColorsFor(th)
		scoreBg = ok.Container
		scoreColor = ok.Content
	}

	ui.Row(c.Key(key)).
		FillWidth().
		MinWidth(0).
		Background(cs.SurfaceContainerLow).
		Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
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
						theme.MetricPill(c, app.CourseTypeLabel(s.Locale(), prop), theme.MetricPillOptions{
							ContainerColor: cs.SecondaryContainer,
							ContentColor:   cs.OnSecondaryContainer,
							Radius:         theme.RadiusBentoTag,
						})
					}
					if isRetake || count > 1 {
						warnPal := theme.WarningColorsFor(th)
						theme.MetricPill(c, s.T("desktop.acad.retakeTimes", "n", fmt.Sprintf("%d", count)), theme.MetricPillOptions{
							ContainerColor: warnPal.Container,
							ContentColor:   warnPal.Content,
							Radius:         theme.RadiusBentoTag,
						})
					}
				})
				meta := s.T("desktop.acad.recMeta", "year", rec.Year, "term", rec.Term, "credit", app.FormatCredits(rec.Credit))
				if rec.CourseID != "" {
					meta += " · " + rec.CourseID
				}
				if rec.CourseGroup != "" {
					meta += " · " + rec.CourseGroup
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
				theme.MetricPill(c, academic.FormatRecordScore(rec), theme.MetricPillOptions{
					ContainerColor: scoreBg,
					ContentColor:   scoreColor,
					Radius:         theme.RadiusBentoTag,
					TabularNums:    true,
				})
				md3e.TextWith(c, s.T("desktop.acad.gpPrefix", "gp", academic.FormatRecordGradePoint(rec, 1)), md3e.TextOptions{
					Role:        tokens.LabelSmall,
					Color:       cs.OnSurfaceVariant,
					TabularNums: true,
				})
			})
		})
}

func buildExamsTab(c *ui.Context, s *app.State, th *md3e.Theme) {
	cs := th.Colors
	data := s.ExamData()
	kw := strings.ToLower(strings.TrimSpace(s.Academic.ExamQuery))
	filtered := make([]query.ExamWithStatus, 0, len(data.Exams))
	for _, ex := range data.Exams {
		if kw != "" && !strings.Contains(strings.ToLower(ex.Exam.CourseName), kw) &&
			!strings.Contains(strings.ToLower(ex.Exam.Location), kw) {
			continue
		}
		finished := examIsFinished(ex.Exam.Time, ex.Status, s.Clock)
		if s.Academic.ExamStatus == 1 && finished {
			continue
		}
		if s.Academic.ExamStatus == 2 && !finished {
			continue
		}
		filtered = append(filtered, ex)
	}

	ui.Column(c).FillWidth().Gap(14).Children(func() {
		guideArea := ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Wrap().Children(func() {
			scopeIdx := 0
			if s.Academic.ExamsAll {
				scopeIdx = 1
			}
			theme.GlassSegmentedTabs(c.Key("exams-scope-tabs"), []md3e.TabItem{
				{Key: "recent", Label: s.T("desktop.acad.examRecent")},
				{Key: "all", Label: s.T("desktop.acad.examAll")},
			}, md3e.PillTabsOptions{
				Selected: &scopeIdx,
				Label:    s.T("desktop.acad.examScopeLabel"),
				Changed: func(i int) {
					s.Academic.ExamsAll = i == 1
				},
			})

			theme.GlassSegmentedTabs(c.Key("exams-status-tabs"), []md3e.TabItem{
				{Key: "all", Label: s.T("desktop.acad.propAll")},
				{Key: "upcoming", Label: s.T("desktop.acad.examUpcoming")},
				{Key: "finished", Label: s.T("desktop.acad.examFinished")},
			}, md3e.PillTabsOptions{
				Selected: &s.Academic.ExamStatus,
				Label:    s.T("desktop.acad.examStatusLabel"),
			})

			ef := theme.TextInput(c, "exams-search", &s.Academic.ExamQuery, theme.TextInputOptions{
				Placeholder: s.T("desktop.acad.examSearchPh"),
				LeadingIcon: symbols.Search.Draw,
			})
			ef.Grow(1).MinWidth(220)
			if md3e.Button(c.Key("exam-export"), s.T("desktop.acad.examExportICS"), md3e.ButtonOptions{
				Variant:     md3e.ButtonTonal,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Download.Draw,
				Disabled:    s.ExportingCalendar || len(filtered) == 0,
			}).Clicked() {
				s.ExportExamCalendar(filtered)
			}
		})
		guideAnchor(c, s, "calendar", guideArea)

		if len(filtered) == 0 {
			theme.EmptyStateCard(c, "exams-empty-card", symbols.Schedule.Draw, s.T("desktop.acad.examEmptyTitle"), s.T("desktop.acad.examEmptyDesc"), "", nil)
			return
		}

		// 保留 MD3E 曲奇倒计时；收窄可读性不足的三栏布局，允许长文字换行。
		md3e.BentoGrid(c.Key("exams-bento-grid"), func() {
			for i, item := range filtered {
				itemCopy := item
				days, hasDate := examDaysUntil(itemCopy.Exam.Time, s.Clock.Today)
				isFinished := examIsFinished(itemCopy.Exam.Time, itemCopy.Status, s.Clock)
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

				countBig, countSub := s.T("desktop.acad.tbd"), ""
				if isFinished {
					countBig = s.T("desktop.acad.taken")
					countSub = s.T("desktop.acad.examFinished")
				} else if hasDate {
					if days <= 0 {
						countBig = s.T("desktop.dash.today")
						countSub = s.T("desktop.acad.starts")
					} else {
						countBig = fmt.Sprintf("%d", days)
						countSub = s.T("desktop.dash.daysLater")
					}
				}

				theme.BentoAccentCard(c.Key(fmt.Sprintf("exam-card-%d", i)), func() {
					// 窄内容区或放大字号时，让时间和地点占满卡片宽度，避免徽章挤压正文。
					stacked := md3e.ContentSizeClassOf(c) == md3e.WindowCompact || th.EffectiveTextScale() > 1.2
					buttonSize := tokens.SizeS
					if stacked {
						buttonSize = tokens.SizeM
					}
					renderCountdown := func() {
						// 保留现有 9 瓣曲奇倒计时徽章。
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
					}
					renderTitle := func() {
						md3e.TitleText(c, itemCopy.Exam.CourseName, md3e.TextOptions{
							Role:       tokens.TitleMedium,
							Emphasized: true,
							Color:      cardFg,
						})
					}
					renderDetails := func() {
						// 图标与第一行文字居中，对多行正文不再整体垂直居中。
						iconTop := max(float32(0), (md3e.TypeStyleOf(c, tokens.BodyMedium).LineHeight-14)/2)
						ui.Row(c).FillWidth().Gap(5).AlignItems(ui.Start).Children(func() {
							col := iconCol
							ui.Box(c).Size(14, 14).Shrink(0).Margin(iconTop, 0, 0, 0).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.Schedule.Draw(p, r, col)
							})
							md3e.BodyText(c, nonEmptyText(itemCopy.Exam.Time, s.T("desktop.tt.timeTBD")), md3e.TextOptions{
								Role:        tokens.BodyMedium,
								Color:       cardFg.Alpha(0.88),
								TabularNums: true,
							}).Grow(1).MinWidth(0)
						})
						ui.Row(c).FillWidth().Gap(5).AlignItems(ui.Start).Children(func() {
							col := iconCol
							ui.Box(c).Size(14, 14).Shrink(0).Margin(iconTop, 0, 0, 0).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.NearMe.Draw(p, r, col)
							})
							md3e.BodyText(c, nonEmptyText(itemCopy.Exam.Location, s.T("desktop.dash.roomTBD")), md3e.TextOptions{
								Role:       tokens.BodyMedium,
								Emphasized: true,
								Color:      cardFg.Alpha(0.92),
							}).Grow(1).MinWidth(0)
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
								if md3e.Button(c.Key(fmt.Sprintf("exam-ics-%d", i)), s.T("desktop.acad.addToCalendar"), md3e.ButtonOptions{
									Variant:     md3e.ButtonTonal,
									Size:        buttonSize,
									LeadingIcon: symbols.Download.Draw,
									Disabled:    s.ExportingCalendar,
									Label:       s.T("desktop.acad.addToCalAlt", "name", itemCopy.Exam.CourseName),
								}).Clicked() {
									s.ExportExamCalendar([]query.ExamWithStatus{itemCopy})
								}
							}
						})
					}
					if stacked {
						ui.Column(c).FillWidth().Gap(8).Children(func() {
							ui.Row(c).FillWidth().Gap(12).AlignItems(ui.Center).Children(func() {
								renderCountdown()
								ui.Column(c).Grow(1).MinWidth(0).Children(renderTitle)
							})
							renderDetails()
						})
					} else {
						ui.Row(c).FillWidth().Gap(14).AlignItems(ui.Center).Children(func() {
							renderCountdown()
							ui.Column(c).Grow(1).MinWidth(0).Gap(5).Children(func() {
								renderTitle()
								renderDetails()
							})
						})
					}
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
			MediumColumns:   1,
			ExpandedColumns: 2,
			Gap:             14,
			Label:           s.T("desktop.acad.examGridLabel"),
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

// Display the published rule only for a matching profile; the source stays clickable.
func recommendConditionCard(c *ui.Context, s *app.State, r academic.RecommendStats) {
	cs := md3e.CurrentTheme(c).Colors
	tone := theme.StatusNeutral
	if r.Status == "met" {
		tone = theme.StatusSuccess
	} else if r.Status == "unmet" {
		tone = theme.StatusDanger
	}
	theme.TonalSurfaceCard(c.Key("sc-algo-recommend"), func() {
		ui.Column(c).FillWidth().Gap(7).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(4).Children(func() {
				md3e.TextWith(c, s.T("desktop.acad.recTitle"), md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true, Color: cs.OnSurfaceVariant})
				theme.StatusPill(c, r.StatusLabel(), tone, theme.StatusPillOptions{})
			})
			md3e.TextWith(c, r.ScopeLabel(), md3e.TextOptions{Role: tokens.LabelSmall, Color: cs.OnSurfaceVariant})
			headline := r.RetakeText()
			if r.Policy == nil && headline != "—" {
				headline = s.T("desktop.acad.recRecorded", "val", headline)
			}
			md3e.TextWith(c, headline, md3e.TextOptions{Role: tokens.HeadlineSmall, Emphasized: true, TabularNums: true, Color: cs.OnSurface})
			md3e.TextWith(c, r.RetakeLabel(), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			label := s.T("desktop.acad.recReqGrade")
			if r.Policy != nil {
				label = s.T("desktop.acad.recNonEleGrade")
			}
			md3e.TextWith(c, label+" · "+r.PassText(), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurface})
			if pending := r.PendingText(); pending != "" {
				md3e.TextWith(c, pending, md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			}
			if r.Policy != nil {
				md3e.TextWith(c, s.T("desktop.acad.recNote"), md3e.TextOptions{Role: tokens.LabelSmall, Color: cs.OnSurfaceVariant})
				if md3e.Button(c.Key("recommend-source"), s.T("desktop.acad.recPolicy", "date", r.Policy.Date), md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeXS, TrailingIcon: symbols.OpenInNew.Draw}).Clicked() {
					s.OpenExternal(r.Policy.Reference)
				}
			} else {
				md3e.TextWith(c, s.T("desktop.acad.recPending"), md3e.TextOptions{Role: tokens.LabelSmall, Color: cs.OnSurfaceVariant})
			}
		})
	}, theme.TonalSurfaceCardOptions{Padding: 16, Radius: theme.RadiusBentoCard})
}
