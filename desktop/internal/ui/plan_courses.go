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
	passedCodes, passedNames := passedPlanCourses(s)

	pageContainer(c, &s.PlanScroll, func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
			md3e.TextWith(c, "培养方案", md3e.TextOptions{
				Role:       tokens.HeadlineMedium,
				Emphasized: true,
				Color:      cs.OnBackground,
			})
			pf := theme.TextInput(c, "plan-search", &s.PlanCourses.PlanQuery, theme.TextInputOptions{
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

		// 以 CategoryProgress 为每个课组补充准确完成度与选课要求。
		earnedByGroup := make(map[string]float64, len(prog.Categories))
		categoryByGroup := make(map[string]academic.CategoryProgress, len(prog.Categories))
		for _, cat := range prog.Categories {
			earnedByGroup[cat.Name] = cat.Earned
			categoryByGroup[cat.Name] = cat
		}

		for i, grp := range data.Groups {
			earned := grp.EarnedCredits
			if v, ok := earnedByGroup[grp.Name]; ok && v > 0 {
				earned = v
			}
			required := grp.RequiredCredits
			if cat, ok := categoryByGroup[grp.Name]; ok && cat.Required > 0 {
				required = cat.Required
			}
			ratio := 0.0
			if required > 0 {
				ratio = earned / required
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
						md3e.TextWith(c, fmt.Sprintf("%s / %s 学分", app.FormatCredits(earned), app.FormatCredits(required)), md3e.TextOptions{
							Role:        tokens.LabelLarge,
							Emphasized:  true,
							Color:       cs.Primary,
							TabularNums: true,
						})
					})

					md3e.LinearProgress(c.Key(fmt.Sprintf("plan-grp-bar-%d", i)), ratio, md3e.ProgressOptions{
						Label: grp.Name + "学分进度",
					})

					reqText := fmt.Sprintf("要求修读 %s 学分", app.FormatCredits(required))
					if cat, ok := categoryByGroup[grp.Name]; ok {
						if cat.ElectiveCandidates != nil {
							if *cat.ElectiveCandidates > 0 {
								reqText += fmt.Sprintf(" · %d 选 4", *cat.ElectiveCandidates)
							} else {
								reqText += " · 需选 4 门"
							}
						} else if cat.RequiredCourses != nil && *cat.RequiredCourses > 0 {
							reqText += fmt.Sprintf(" · 需修 %d 门", *cat.RequiredCourses)
						}
					}
					ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(6).Children(func() {
						md3e.LabelText(c, reqText, md3e.TextOptions{
							Role:        tokens.LabelSmall,
							Color:       cs.OnSurfaceVariant,
							TabularNums: true,
						})
						md3e.LabelText(c, fmt.Sprintf("已获通过 %s 学分", app.FormatCredits(earned)), md3e.TextOptions{
							Role:        tokens.LabelSmall,
							Color:       cs.OnSurfaceVariant,
							TabularNums: true,
						})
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

						if s.PlanCourses.ExpandedGroups == nil {
							s.PlanCourses.ExpandedGroups = map[string]bool{}
						}
						expanded := s.PlanCourses.ExpandedGroups[grp.Name]
						expandLabel := fmt.Sprintf("查看课组内课程（%d 门）", len(grp.Courses))
						if expanded {
							expandLabel = "收起课组课程明细"
						}
						if md3e.Button(c.Key(fmt.Sprintf("plan-expand-%d", i)), expandLabel, md3e.ButtonOptions{
							Variant: md3e.ButtonText,
							Size:    tokens.SizeXS,
						}).Clicked() {
							s.PlanCourses.ExpandedGroups[grp.Name] = !expanded
						}

						if expanded {
							ui.Column(c).FillWidth().Gap(6).Children(func() {
								for j, course := range grp.Courses {
									passed := passedCodes[strings.TrimSpace(course.Code)] || passedNames[strings.TrimSpace(course.Name)]
									meta := course.Code
									if course.Property != "" {
										if meta != "" {
											meta += " · "
										}
										meta += course.Property
									}
									ui.Row(c.Key(fmt.Sprintf("plan-course-%d-%d", i, j))).
										FillWidth().
										Background(cs.SurfaceContainerLow).
										Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
										Padding(8, 10, 8, 10).
										Gap(8).
										AlignItems(ui.Center).
										Children(func() {
											ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
												md3e.TextWith(c, course.Name, md3e.TextOptions{
													Role:       tokens.LabelLarge,
													Emphasized: true,
													Color:      cs.OnSurface,
													MaxLines:   1,
												})
												if meta != "" {
													md3e.TextWith(c, meta, md3e.TextOptions{
														Role:  tokens.LabelSmall,
														Color: cs.OnSurfaceVariant,
													})
												}
											})
											md3e.TextWith(c, fmt.Sprintf("%s 学分", app.FormatCredits(course.Credit)), md3e.TextOptions{
												Role:        tokens.LabelSmall,
												Color:       cs.OnSurfaceVariant,
												TabularNums: true,
											})
											if passed {
												theme.StatusPill(c, "已通过", theme.StatusSuccess, theme.StatusPillOptions{Radius: theme.RadiusBentoTag})
											} else {
												theme.StatusPill(c, "未修/未过", theme.StatusNeutral, theme.StatusPillOptions{Radius: theme.RadiusBentoTag})
											}
										})
								}
							})
						}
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
	directory := buildCourseDirectory(s)
	if selected := s.PlanCourses.MaterialKey; selected != "" {
		for _, entry := range directory {
			if materialSelectionKey(entry) == selected {
				buildCourseMaterialsView(c, s, entry, directory)
				return
			}
		}
		s.PlanCourses.MaterialKey = ""
	}
	filtered := filterCourseDirectory(directory, s.PlanCourses.CourseFilter, s.PlanCourses.CourseQuery)

	var totalCredits float64
	for _, item := range filtered {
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
				sub := fmt.Sprintf("共 %d 门课程 · 合计 %s 学分", len(filtered), app.FormatCredits(totalCredits))
				if s.CourseSearch.Mode == 1 {
					sub = "按课程名称或课程号在线检索全校开课目录"
				}
				md3e.BodyText(c, sub, md3e.TextOptions{
					Role:        tokens.BodySmall,
					Color:       cs.OnSurfaceVariant,
					TabularNums: true,
				})
			})
			theme.GlassSegmentedTabs(c.Key("courses-mode"), []md3e.TabItem{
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
					theme.GlassSegmentedTabs(c.Key("courses-filter-tabs"), []md3e.TabItem{
						{Key: "all", Label: "全部已修/在修"},
						{Key: "current", Label: "本学期在修"},
						{Key: "required", Label: "必修课"},
						{Key: "elective", Label: "选修课"},
					}, md3e.PillTabsOptions{
						Selected:   &s.PlanCourses.CourseFilter,
						Label:      "课程范围筛选",
						Scrollable: true,
					})
					cf := theme.TextInput(c, "courses-search", &s.PlanCourses.CourseQuery, theme.TextInputOptions{
						Placeholder: "搜索课程名、教师或课程号…",
						LeadingIcon: symbols.Search.Draw,
					})
					cf.Grow(1).MinWidth(240)
				})

				if len(filtered) == 0 {
					theme.EmptyStateCard(c, "courses-empty", symbols.Bookmark.Draw, "未找到匹配的课程", "试试切换筛选范围或使用更短的关键词；完成教务同步后会展示本学期课程与历史成绩课程。", "", nil)
					return
				}

				md3e.BentoGrid(c.Key("courses-grid"), func() {
					for i, item := range filtered {
						ckey := academic.CourseKeyOf(item.Name, "", item.ID, "")
						cc := s.Palette.CardColors(ckey, th.Dark, false)
						theme.TonalSurfaceCard(c.Key(fmt.Sprintf("course-card-%d", i)), func() {
							ui.Row(c).FillWidth().Gap(12).AlignItems(ui.Center).Children(func() {
								ui.Box(c).Size(5, 42).Radius(3).Background(cc.Accent).Shrink(0)
								ui.Column(c).Grow(1).MinWidth(0).Gap(3).Children(func() {
									ui.Row(c).Gap(6).AlignItems(ui.Center).Wrap().Children(func() {
										md3e.TitleText(c, item.Name, md3e.TextOptions{
											Role:       tokens.TitleSmall,
											Emphasized: true,
											Color:      cs.OnSurface,
											MaxLines:   1,
										})
										if item.Current {
											theme.MetricPill(c, "本学期", theme.MetricPillOptions{
												ContainerColor: cs.PrimaryContainer,
												ContentColor:   cs.OnPrimaryContainer,
												Radius:         theme.RadiusBentoTag,
											})
										}
										if item.Property != "" {
											theme.MetricPill(c, item.Property, theme.MetricPillOptions{
												ContainerColor: cs.SurfaceContainerHigh,
												ContentColor:   cs.OnSurfaceVariant,
												Radius:         theme.RadiusBentoTag,
											})
										}
									})
									if item.Current {
										way := item.ExamWay
										if way == "" {
											way = "教务未提供"
										}
										md3e.LabelText(c, "考核方式："+way, md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.OnSurface})
										md3e.LabelText(c, item.Exam.Label(), md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.OnSurfaceVariant})
									}
									metaParts := []string{}
									if item.Teacher != "" {
										metaParts = append(metaParts, item.Teacher)
									}
									if item.ID != "" {
										metaParts = append(metaParts, item.ID)
									}
									if item.Group != "" {
										metaParts = append(metaParts, item.Group)
									}
									if item.Hours > 0 {
										metaParts = append(metaParts, fmt.Sprintf("%s 学时", app.FormatCredits(item.Hours)))
									}
									if len(metaParts) > 0 {
										md3e.LabelText(c, strings.Join(metaParts, " · "), md3e.TextOptions{
											Role:     tokens.LabelSmall,
											Color:    cs.OnSurfaceVariant,
											MaxLines: 1,
										})
									}
								})
								theme.MetricPill(c, fmt.Sprintf("%s 学分", app.FormatCredits(item.Credit)), theme.MetricPillOptions{
									ContainerColor: cc.Container,
									ContentColor:   cc.Content,
									Radius:         theme.RadiusBentoTag,
									TabularNums:    true,
								})
							})
							if md3e.Button(c.Key(fmt.Sprintf("open-material-%d", i)), "课程资料", md3e.ButtonOptions{
								Variant: md3e.ButtonText, Size: tokens.SizeS, Label: "查看" + item.Name + "的课程资料",
							}).Clicked() {
								s.CourseMaterialScroll = ui.ScrollState{}
								s.PlanCourses.MaterialKey = materialSelectionKey(item)
							}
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
					Label:           "课程名录",
				})
			})
		}, md3e.TransitionOptions{Mode: md3e.TransitionFadeThrough})
	})
}

type courseDirectoryItem struct {
	ExamWay  string
	Exam     academic.CourseExamBrief
	ID       string
	Name     string
	Property string
	Group    string
	Teacher  string
	Credit   float64
	Hours    float64
	Current  bool
}

// buildCourseDirectory 对齐 Web「我的课程名录」：本学期在修课程 + 历史成绩去重课程。
func buildCourseDirectory(s *app.State) []courseDirectoryItem {
	deduped := academic.Dedupe(s.Snapshot.Scores())
	now := s.HarbinNow()
	examBriefs := academic.CourseExams(s.Snapshot.CurrentCourses(), s.Snapshot.Scores(), s.Snapshot.Exams(), academic.Date{Year: now.Year(), Month: int(now.Month()), Day: now.Day()}, now.Hour()*60+now.Minute())
	items := make([]courseDirectoryItem, 0, len(s.Snapshot.CurrentCourses())+len(deduped))
	seen := map[string]bool{}
	scoreByID, scoreByName := map[string]string{}, map[string]string{}
	for _, record := range deduped {
		if record.CourseID != "" {
			scoreByID[record.CourseID] = record.Property
		}
		if record.CourseName != "" {
			scoreByName[record.CourseName] = record.Property
		}
	}
	for _, course := range s.Snapshot.CurrentCourses() {
		key := courseDirectoryKey(course.CourseID, course.CourseName)
		if key == "" || seen[key] {
			continue
		}
		seen[key] = true
		property := scoreByID[course.CourseID]
		if property == "" {
			property = scoreByName[course.CourseName]
		}
		if property == "" {
			property = "必修"
		}
		items = append(items, courseDirectoryItem{
			ID: course.CourseID, Name: course.CourseName, Property: property,
			ExamWay: course.ExamWay, Exam: examBriefs[course.CourseID],
			Teacher: course.Teacher, Credit: course.Credit, Hours: course.Hours, Current: true,
		})
	}
	for _, record := range deduped {
		key := courseDirectoryKey(record.CourseID, record.CourseName)
		if key == "" || seen[key] {
			continue
		}
		seen[key] = true
		items = append(items, courseDirectoryItem{
			ID: record.CourseID, Name: record.CourseName, Property: record.Property,
			Group: record.CourseGroup, Credit: record.Credit, Hours: record.Hours,
		})
	}
	return items
}

func passedPlanCourses(s *app.State) (map[string]bool, map[string]bool) {
	codes, names := map[string]bool{}, map[string]bool{}
	for _, record := range academic.Dedupe(s.Snapshot.Scores()) {
		if !record.Passed {
			continue
		}
		if code := strings.TrimSpace(record.CourseID); code != "" {
			codes[code] = true
		}
		if name := strings.TrimSpace(record.CourseName); name != "" {
			names[name] = true
		}
	}
	return codes, names
}

func courseDirectoryKey(id, name string) string {
	if strings.TrimSpace(id) != "" {
		return "id:" + strings.TrimSpace(id)
	}
	if strings.TrimSpace(name) != "" {
		return "name:" + strings.TrimSpace(name)
	}
	return ""
}

func filterCourseDirectory(items []courseDirectoryItem, filter int, keyword string) []courseDirectoryItem {
	queryText := strings.ToLower(strings.TrimSpace(keyword))
	out := make([]courseDirectoryItem, 0, len(items))
	for _, item := range items {
		switch filter {
		case 1:
			if !item.Current {
				continue
			}
		case 2:
			if !strings.Contains(item.Property, "必修") {
				continue
			}
		case 3:
			if !strings.Contains(item.Property, "选") {
				continue
			}
		}
		if queryText != "" &&
			!strings.Contains(strings.ToLower(item.Name), queryText) &&
			!strings.Contains(strings.ToLower(item.ID), queryText) &&
			!strings.Contains(strings.ToLower(item.Teacher), queryText) {
			continue
		}
		out = append(out, item)
	}
	return out
}
