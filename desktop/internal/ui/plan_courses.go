package ui

import (
	"fmt"
	"strings"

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

func buildPlanView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	data := s.Query.Plan(query.Options{Group: s.PlanCourses.PlanQuery})
	prog := data.Progress
	passedCodes := passedPlanCourses(s)

	pageContainer(c, &s.PlanScroll, func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
			md3e.TextWith(c, s.T("desktop.plan.title"), md3e.TextOptions{
				Role:       tokens.HeadlineMedium,
				Emphasized: true,
				Color:      cs.OnBackground,
			})
			searchOptions := theme.TextInputOptions{
				Label:       s.T("desktop.plan.searchLabel"),
				Placeholder: s.T("desktop.plan.searchPh"),
				LeadingIcon: symbols.Search.Draw,
			}
			if s.PlanCourses.PlanQuery != "" {
				searchOptions.TrailingIcon = symbols.Close.Draw
				searchOptions.TrailingLabel = s.T("desktop.plan.clearSearch")
				searchOptions.OnTrailing = func() { s.PlanCourses.PlanQuery = "" }
			}
			pf := theme.TextInput(c, "plan-search", &s.PlanCourses.PlanQuery, searchOptions)
			pf.Width(280)
		})

		// 总学分完成度卡
		theme.BentoAccentCard(c.Key("plan-progress-hero"), func() {
			ui.Column(c).FillWidth().Gap(10).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
					ui.Column(c).Gap(2).Children(func() {
						md3e.TextWith(c, s.T("desktop.plan.heroTitle"), md3e.TextOptions{
							Role:       tokens.TitleMedium,
							Emphasized: true,
							Color:      cs.OnPrimaryContainer,
						})
						md3e.TextWith(c, s.T("desktop.plan.heroSub", "earned", app.FormatCredits(prog.EarnedTotal), "required", app.FormatCredits(prog.RequiredTotal)), md3e.TextOptions{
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
					Label:     s.T("desktop.plan.progressLabel"),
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

		if data.Filter != "" {
			if len(data.Groups) == 0 {
				theme.TonalSurfaceCard(c.Key("plan-no-matches"), func() { emptyHint(c, cs, s.T("desktop.plan.noMatches")) })
				return
			}
			for i, g := range data.Groups {
				theme.TonalSurfaceCard(c.Key(fmt.Sprintf("plan-match-%d", i)), func() {
					ui.Column(c).FillWidth().Gap(6).Children(func() {
						md3e.TextWith(c, g.Name, md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
						if len(g.Courses) == 0 {
							md3e.LabelText(c, s.T("desktop.plan.emptyGroup"), md3e.TextOptions{Color: cs.OnSurfaceVariant})
						}
						for _, course := range g.Courses {
							md3e.BodyText(c, strings.TrimSpace(course.Name+"  "+course.Code), md3e.TextOptions{Role: tokens.BodyMedium})
						}
					})
				})
			}
			return
		}

		// 课组进度列表
		groups := data.CourseGroups()
		if len(groups) == 0 {
			theme.TonalSurfaceCard(c.Key("plan-empty"), func() {
				emptyHint(c, cs, s.T("desktop.plan.empty"))
			})
			return
		}

		for i, grp := range groups {
			row, ok := data.GroupGaps[academic.PlanGroupKey(grp)]
			note := s.T("desktop.plan.noGrades")
			if ok {
				note = row.Label()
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
					})
					md3e.BodyText(c, note, md3e.TextOptions{Role: tokens.BodyMedium, Emphasized: true})
					requirement := s.T("desktop.plan.reqPrefix", "req", academic.PlanGroupRequirementLabel(grp))
					md3e.LabelText(c, requirement, md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.OnSurfaceVariant})
					if len(grp.Courses) > 0 {
						ui.Row(c).FillWidth().Wrap().Gap(6).Children(func() {
							limit := min(len(grp.Courses), 18)
							for j := range limit {
								course := grp.Courses[j]
								label := course.Name
								if course.Credit > 0 {
									label = s.T("desktop.plan.creditTag", "name", course.Name, "credit", app.FormatCredits(course.Credit))
								}
								theme.MetricPill(c, label, theme.MetricPillOptions{
									ContainerColor: cs.SurfaceContainerLow,
									ContentColor:   cs.OnSurface,
									Radius:         theme.RadiusBentoTag,
								})
							}
							if len(grp.Courses) > limit {
								theme.MetricPill(c, s.T("desktop.plan.moreCourses", "n", fmt.Sprintf("%d", len(grp.Courses)-limit)), theme.MetricPillOptions{
									ContainerColor: cs.SurfaceContainerHigh,
									ContentColor:   cs.OnSurfaceVariant,
									Radius:         theme.RadiusBentoTag,
								})
							}
						})

						if s.PlanCourses.ExpandedGroups == nil {
							s.PlanCourses.ExpandedGroups = map[string]bool{}
						}
						expanded := s.PlanCourses.ExpandedGroups[academic.PlanGroupKey(grp)]
						expandLabel := s.T("desktop.plan.expand", "n", fmt.Sprintf("%d", len(grp.Courses)))
						if expanded {
							expandLabel = s.T("desktop.plan.collapse")
						}
						if md3e.Button(c.Key(fmt.Sprintf("plan-expand-%d", i)), expandLabel, md3e.ButtonOptions{
							Variant: md3e.ButtonText,
							Size:    tokens.SizeXS,
						}).Clicked() {
							s.PlanCourses.ExpandedGroups[academic.PlanGroupKey(grp)] = !expanded
						}

						if expanded {
							ui.Column(c).FillWidth().Gap(6).Children(func() {
								for j, course := range grp.Courses {
									passed := passedCodes[strings.TrimSpace(course.Code)]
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
											md3e.TextWith(c, s.T("desktop.plan.creditFmt", "credit", app.FormatCredits(course.Credit)), md3e.TextOptions{
												Role:        tokens.LabelSmall,
												Color:       cs.OnSurfaceVariant,
												TabularNums: true,
											})
											if passed {
												theme.StatusPill(c, s.T("desktop.plan.passed"), theme.StatusSuccess, theme.StatusPillOptions{Radius: theme.RadiusBentoTag})
											} else {
												theme.StatusPill(c, s.T("desktop.plan.notPassed"), theme.StatusNeutral, theme.StatusPillOptions{Radius: theme.RadiusBentoTag})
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
				md3e.HeadlineText(c, s.T("desktop.courses.title"), md3e.TextOptions{
					Role:       tokens.HeadlineMedium,
					Emphasized: true,
					Color:      cs.OnBackground,
				})
				sub := s.T("desktop.courses.subCount", "n", fmt.Sprintf("%d", len(filtered)), "credits", app.FormatCredits(totalCredits))
				if s.CourseSearch.Mode == 1 {
					sub = s.T("desktop.courses.subLibrary")
				}
				md3e.BodyText(c, sub, md3e.TextOptions{
					Role:        tokens.BodySmall,
					Color:       cs.OnSurfaceVariant,
					TabularNums: true,
				})
			})
			theme.GlassSegmentedTabs(c.Key("courses-mode"), []md3e.TabItem{
				{Key: "current", Label: s.T("desktop.courses.tabCurrent"), Icon: symbols.Bookmark.Draw},
				{Key: "all", Label: s.T("desktop.courses.tabAll"), Icon: symbols.Search.Draw},
			}, md3e.PillTabsOptions{
				Selected: &s.CourseSearch.Mode,
				Label:    s.T("desktop.courses.scopeLabel"),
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
						{Key: "all", Label: s.T("desktop.courses.filterAll")},
						{Key: "current", Label: s.T("desktop.courses.filterCur")},
						{Key: "required", Label: s.T("desktop.courses.filterReq")},
						{Key: "elective", Label: s.T("desktop.courses.filterEle")},
					}, md3e.PillTabsOptions{
						Selected:   &s.PlanCourses.CourseFilter,
						Label:      s.T("desktop.courses.filterLabel"),
						Scrollable: true,
					})
					cf := theme.TextInput(c, "courses-search", &s.PlanCourses.CourseQuery, theme.TextInputOptions{
						Placeholder: s.T("desktop.courses.searchPh"),
						LeadingIcon: symbols.Search.Draw,
					})
					cf.Grow(1).MinWidth(240)
				})

				if len(filtered) == 0 {
					theme.EmptyStateCard(c, "courses-empty", symbols.Bookmark.Draw, s.T("desktop.courses.emptyTitle"), s.T("desktop.courses.emptyDesc"), "", nil)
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
											theme.MetricPill(c, s.T("desktop.courses.thisTerm"), theme.MetricPillOptions{
												ContainerColor: cs.PrimaryContainer,
												ContentColor:   cs.OnPrimaryContainer,
												Radius:         theme.RadiusBentoTag,
											})
										}
										if item.Property != "" {
											theme.MetricPill(c, app.CourseTypeLabel(s.Locale(), item.Property), theme.MetricPillOptions{
												ContainerColor: cs.SurfaceContainerHigh,
												ContentColor:   cs.OnSurfaceVariant,
												Radius:         theme.RadiusBentoTag,
											})
										}
									})
									if item.Current {
										way := item.ExamWay
										if way == "" {
											way = s.T("desktop.courses.noExamWay")
										}
										md3e.LabelText(c, s.T("desktop.courses.examWayFmt", "way", way), md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.OnSurface})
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
										metaParts = append(metaParts, s.T("desktop.courses.hoursFmt", "h", app.FormatCredits(item.Hours)))
									}
									if len(metaParts) > 0 {
										md3e.LabelText(c, strings.Join(metaParts, " · "), md3e.TextOptions{
											Role:     tokens.LabelSmall,
											Color:    cs.OnSurfaceVariant,
											MaxLines: 1,
										})
									}
								})
								theme.MetricPill(c, s.T("desktop.plan.creditFmt", "credit", app.FormatCredits(item.Credit)), theme.MetricPillOptions{
									ContainerColor: cc.Container,
									ContentColor:   cc.Content,
									Radius:         theme.RadiusBentoTag,
									TabularNums:    true,
								})
							})
							if md3e.Button(c.Key(fmt.Sprintf("open-material-%d", i)), s.T("desktop.courses.materials"), md3e.ButtonOptions{
								Variant: md3e.ButtonText, Size: tokens.SizeS, Label: s.T("desktop.courses.materialAlt", "name", item.Name),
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
					Label:           s.T("desktop.courses.gridLabel"),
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

func passedPlanCourses(s *app.State) map[string]bool {
	codes := map[string]bool{}
	for _, record := range s.Snapshot.Scores() {
		if !record.Passed || !academic.PublishedPlanScore(record) {
			continue
		}
		if code := strings.TrimSpace(record.CourseID); code != "" {
			codes[code] = true
		}
	}
	return codes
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
