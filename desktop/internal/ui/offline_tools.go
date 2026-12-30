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

func buildProcessView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	colors := th.Colors
	p := &s.Process

	pageContainer(c, &s.ProcessScroll, func() {
		// 顶部标题行
		theme.SectionHeader(c, "本科教学进程", "教务处制 · 按学期、校区与教学阶段可视化总览（离线可用）", func() {
			if p.Data.Source != "" {
				if md3e.Button(c.Key("process-open-source"), "查看教务处原表", md3e.ButtonOptions{
					Variant:      md3e.ButtonText,
					Size:         tokens.SizeXS,
					TrailingIcon: symbols.OpenInNew.Draw,
				}).Clicked() {
					s.OpenExternal(p.Data.Source)
				}
			}
		})

		if p.Error != "" {
			theme.FeedbackBanner(c, "process-load-err", theme.StatusDanger, "进程数据加载失败", p.Error)
		}
		if len(p.Data.Semesters) == 0 {
			theme.EmptyStateCard(c, "process-empty", symbols.Schedule.Draw, "暂无本科教学进程数据", "本地离线快照未包含学期记录。", "", nil)
			return
		}

		// 查找当前日期所在学期索引
		currentSemIdx := -1
		for i, entry := range p.Data.Semesters {
			if _, ok := academic.ProcessWeekIndexOn(entry.Weeks, s.Clock.Today); ok {
				currentSemIdx = i
				break
			}
		}

		if p.Semester < 0 || p.Semester >= len(p.Data.Semesters) {
			p.Semester = 0
		}
		selectedSemester := p.Semester
		semester := p.Data.Semesters[selectedSemester]
		if p.Campus < 0 || p.Campus >= len(semester.Campuses) {
			p.Campus = 0
		}

		semesters := make([]string, len(p.Data.Semesters))
		for i, entry := range p.Data.Semesters {
			semesters[i] = entry.Label
		}
		totalClasses := 0
		for _, camp := range semester.Campuses {
			totalClasses += len(camp.Classes)
		}

		// 1. 顶部控制卡：学期上/下一期 + 下拉 + 回到本学期 + 校区 FilterChip
		theme.TonalSurfaceCard(c.Key("process-controls-card"), func() {
			ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Gap(8).Wrap().AlignItems(ui.Center).Children(func() {
					if md3e.IconButton(c.Key("process-sem-older"), "更早的学期", symbols.ChevronLeft.Draw, md3e.IconButtonOptions{
						Variant:  md3e.IconButtonTonal,
						Size:     tokens.SizeXS,
						Disabled: p.Semester >= len(p.Data.Semesters)-1,
					}).Clicked() {
						p.Semester++
						s.MatchProcessClass()
					}
					selectIndex(c, "process-semester", "学期", &p.Semester, semesters, false, func(int) { s.MatchProcessClass() }).MinWidth(200)
					if md3e.IconButton(c.Key("process-sem-newer"), "更新的学期", symbols.ChevronRight.Draw, md3e.IconButtonOptions{
						Variant:  md3e.IconButtonTonal,
						Size:     tokens.SizeXS,
						Disabled: p.Semester <= 0,
					}).Clicked() {
						p.Semester--
						s.MatchProcessClass()
					}
					if currentSemIdx >= 0 && p.Semester != currentSemIdx {
						if md3e.Button(c.Key("process-back-current"), "回到本学期", md3e.ButtonOptions{
							Variant: md3e.ButtonOutlined,
							Size:    tokens.SizeXS,
						}).Clicked() {
							p.Semester = currentSemIdx
							s.MatchProcessClass()
						}
					}
					if md3e.Button(c.Key("process-rematch"), "按学籍匹配班级", md3e.ButtonOptions{
						Variant:     md3e.ButtonTonal,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.AutoAwesome.Draw,
					}).Clicked() {
						s.MatchProcessClass()
					}
				})

				// 校区 FilterChip 横排
				if len(semester.Campuses) > 0 {
					ui.Row(c).FillWidth().Gap(8).Wrap().AlignItems(ui.Center).Children(func() {
						md3e.LabelText(c, "校区：", md3e.TextOptions{Color: colors.OnSurfaceVariant})
						for i, camp := range semester.Campuses {
							i := i
							sel := p.Campus == i
							md3e.FilterChip(c.Key(fmt.Sprintf("process-campus-chip-%d", i)), &sel, fmt.Sprintf("%s (%d)", camp.Name, len(camp.Classes)), md3e.FilterChipOptions{
								OnChanged: func(on bool) {
									if on {
										p.Campus = i
										p.Filter = ""
										s.PreviewProcessClass("")
									}
								},
							})
						}
					})
				}

				ui.Box(c).FillWidth().Height(1).Background(colors.OutlineVariant.Alpha(0.45))
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
					md3e.LabelText(c, fmt.Sprintf("共 %d 周 · %d 个校区 · %d 个班级", len(semester.Weeks), len(semester.Campuses), totalClasses), md3e.TextOptions{
						Role:        tokens.LabelSmall,
						Color:       colors.OnSurfaceVariant,
						TabularNums: true,
					})
					if p.Data.UpdatedAt != "" || p.Data.SourceUpdatedAt != "" {
						md3e.LabelText(c, fmt.Sprintf("原站更新 %s · 整理 %s", nonEmptyText(p.Data.SourceUpdatedAt, "未标注"), nonEmptyText(p.Data.UpdatedAt, "未标注")), md3e.TextOptions{
							Role:        tokens.LabelSmall,
							Color:       colors.OnSurfaceVariant,
							TabularNums: true,
						})
					}
				})
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 18,
			Radius:  theme.RadiusCard,
		})

		if p.Semester != selectedSemester || len(semester.Campuses) == 0 {
			return
		}

		campusEntry := semester.Campuses[p.Campus]
		classes := campusEntry.Classes
		var selected *academic.ProcessClass
		var filteredClasses []academic.ProcessClass
		kw := strings.ToLower(strings.TrimSpace(p.Filter))
		for i := range classes {
			if kw == "" || strings.Contains(strings.ToLower(classes[i].Name), kw) {
				filteredClasses = append(filteredClasses, classes[i])
			}
			if classes[i].Name == p.ClassName {
				selected = &classes[i]
			}
		}

		termProgress := academic.ProcessTermOn(semester.Weeks, s.Clock.Today)
		week := termProgress.Week

		// 2. 学籍推测横幅
		if selected != nil && p.GuessedClass != "" && selected.Name == p.GuessedClass && !p.GuessConfirmed {
			ui.Row(c.Key("process-guess-banner")).
				FillWidth().
				Justify(ui.SpaceBetween).
				AlignItems(ui.Center).
				Wrap().
				Gap(10).
				Background(colors.PrimaryContainer).
				Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
				Padding(10, 16, 10, 16).
				Children(func() {
					md3e.BodyText(c, fmt.Sprintf("根据学籍推测你是 %s（%s）", p.GuessedClass, nonEmptyText(p.GuessedCampus, campusEntry.Name)), md3e.TextOptions{
						Role:       tokens.BodySmall,
						Emphasized: true,
						Color:      colors.OnPrimaryContainer,
					})
					ui.Row(c).Gap(8).AlignItems(ui.Center).Children(func() {
						if md3e.Button(c.Key("process-confirm-guess"), "是我的班级", md3e.ButtonOptions{
							Variant: md3e.ButtonFilled,
							Size:    tokens.SizeXS,
						}).Clicked() {
							s.SetProcessClass(p.GuessedClass)
							s.Toast("已确认班级：" + p.GuessedClass)
						}
						if md3e.Button(c.Key("process-switch-guess"), "换一个", md3e.ButtonOptions{
							Variant: md3e.ButtonText,
							Size:    tokens.SizeXS,
						}).Clicked() {
							p.ShowAllClasses = true
						}
					})
				})
		}

		if selected != nil && !p.GuessConfirmed && p.GuessedClass == "" && s.Snapshot.ProcessClassChoiceKey() != "" {
			if md3e.Button(c.Key("process-pin-preview"), "设为我的班级", md3e.ButtonOptions{
				Variant: md3e.ButtonTonal, Size: tokens.SizeXS,
			}).Clicked() {
				s.SetProcessClass(selected.Name)
				s.Toast("已确认班级：" + selected.Name)
			}
		}

		// 3. 「我的班级」Hero 阶段大卡
		if selected != nil && selected.PatternIndex >= 0 && selected.PatternIndex < len(p.Data.Patterns) {
			cells := academic.DecodeProcessPattern(p.Data.Patterns[selected.PatternIndex])
			segments := academic.BuildProcessSegments(cells)
			insight := academic.AnalyzeProcessStageInsights(segments, week, len(semester.Weeks))
			buildProcessHeroCard(c, s, th, semester, campusEntry.Name, *selected, cells, segments, insight, termProgress)
		} else {
			theme.EmptyStateCard(
				c,
				"process-no-class",
				symbols.Schedule.Draw,
				"选择你的行政班级以查看 20 周教学进程",
				"可在下方按关键词搜索或直接点击班级，即可查看当前所处阶段、实习/考试周次与放假倒计时。",
				"展开班级选择器",
				func() { p.ShowAllClasses = true },
			)
		}

		// 4. 同进程班级 / 全部班级分组卡片（可搜索/可折叠）
		buildProcessClassesCard(c, s, th, semester, campusEntry.Name, classes, filteredClasses, selected)

		// 4.5 全表对照：与教务处原表逐格对应的周网格
		buildProcessRawTableCard(c, s, th, semester, p.Data.Patterns, filteredClasses, selected.Name, week)

		// 5. 彩色阶段图例卡片
		buildProcessLegendCard(c, s, th)
	})
}

func buildProcessRawTableCard(
	c *ui.Context,
	s *app.State,
	th *md3e.Theme,
	semester academic.ProcessSemester,
	patterns []string,
	classes []academic.ProcessClass,
	mine string,
	week int,
) {
	colors := th.Colors
	p := &s.Process
	theme.TonalSurfaceCard(c.Key("process-raw-card"), func() {
		ui.Column(c).FillWidth().Gap(12).Children(func() {
			ui.Column(c).Gap(2).Children(func() {
				md3e.TitleText(c, "全表对照", md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true, Color: colors.OnSurface})
				md3e.BodyText(c, "与教务处原表逐格对应；「/」表示这一周跨两个阶段，斜杠前后各占半周", md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: colors.OnSurfaceVariant,
				})
			})
			buildProcessRawGrid(c, s, th, semester, patterns, classes, mine, week, &p.RawScroll)
		})
	}, theme.TonalSurfaceCardOptions{Padding: 18, Radius: theme.RadiusCard})
}

func buildProcessRawGrid(c *ui.Context, s *app.State, th *md3e.Theme, semester academic.ProcessSemester, patterns []string, classes []academic.ProcessClass, mine string, week int, scrollState *ui.ScrollState) {
	colors := th.Colors
	weeks := semester.Weeks
	if len(weeks) == 0 {
		for i := 1; i <= 26; i++ {
			weeks = append(weeks, academic.ProcessWeek{W: i})
		}
	}
	const (
		nameWidth    = float32(150)
		minCellWidth = float32(34)
		cellHeight   = float32(32)
	)
	cellWidth := minCellWidth
	if s != nil && s.Win != nil {
		winW, _ := s.Win.ContentSize()
		if winW > 0 {
			sidebarW := float32(72)
			if s.SidebarExpanded {
				sidebarW = 240
			}
			aiW := float32(0)
			if s.AISheetOpen {
				aiW = s.AISheetWidth
			}
			availW := float32(winW) - sidebarW - aiW - 84
			if len(weeks) > 0 && availW > nameWidth+float32(len(weeks))*minCellWidth {
				cellWidth = (availW - nameWidth) / float32(len(weeks))
			}
		}
	}
	ui.ScrollHorizontal(c.Key("process-raw-scroll")).FillWidth().TrackScroll(scrollState).Children(func() {
		ui.Column(c).Shrink(0).Children(func() {
			// 表头：周次
			ui.Row(c).Shrink(0).Children(func() {
				ui.Box(c).Width(nameWidth).Height(cellHeight).Padding(0, 8, 0, 8).Justify(ui.Center).Children(func() {
					md3e.LabelText(c, "班级 / 周次", md3e.TextOptions{Role: tokens.LabelSmall, Emphasized: true, Color: colors.OnSurfaceVariant})
				})
				for _, item := range weeks {
					isCur := week > 0 && item.W == week
					bg := colors.SurfaceContainerLow
					if isCur {
						bg = colors.PrimaryContainer
					}
					ui.Box(c).Width(cellWidth).Height(cellHeight).Background(bg).Border(1, colors.OutlineVariant.Alpha(0.35)).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
						md3e.LabelText(c, fmt.Sprintf("%d", item.W), md3e.TextOptions{
							Role:        tokens.LabelSmall,
							Emphasized:  isCur,
							Color:       colors.OnSurfaceVariant,
							TabularNums: true,
						})
					})
				}
			})
			for _, class := range classes {
				classCopy := class
				cells := []string(nil)
				if classCopy.PatternIndex >= 0 && classCopy.PatternIndex < len(patterns) {
					cells = academic.DecodeProcessPattern(patterns[classCopy.PatternIndex])
				}
				ui.Row(c).Shrink(0).Children(func() {
					ui.Box(c).Width(nameWidth).Height(cellHeight).Padding(0, 8, 0, 8).Justify(ui.Center).Background(colors.Surface).Children(func() {
						nameColor := colors.OnSurface
						if classCopy.Name == mine {
							nameColor = colors.Primary
						}
						ui.Row(c).FillWidth().AlignItems(ui.Center).Children(func() {
							md3e.LabelText(c, classCopy.Name, md3e.TextOptions{
								Role:       tokens.LabelSmall,
								Emphasized: classCopy.Name == mine,
								Color:      nameColor,
								MaxLines:   1,
							})
						})
					})
					for wi, item := range weeks {
						raw := ""
						if wi < len(cells) {
							raw = cells[wi]
						}
						parts := academic.ProcessCellParts(raw)
						bg := colors.Surface
						border := colors.OutlineVariant.Alpha(0.35)
						if len(parts) > 0 {
							sc := theme.ProcessStageColors(parts[0].Group, parts[0].Key, th.Dark)
							bg = sc.Container
						}
						if week > 0 && item.W == week {
							border = colors.Primary
						}
						ui.Box(c).Width(cellWidth).Height(cellHeight).Background(bg).Border(1, border).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
							if raw == "" {
								return
							}
							md3e.LabelText(c, raw, md3e.TextOptions{
								Role:     tokens.LabelSmall,
								Color:    colors.OnSurface,
								MaxLines: 1,
							})
						})
					}
				})
			}
		})
	})
}

func buildProcessHeroCard(
	c *ui.Context,
	s *app.State,
	th *md3e.Theme,
	semester academic.ProcessSemester,
	campusName string,
	selected academic.ProcessClass,
	cells []string,
	segments []academic.ProcessSegment,
	insight academic.ProcessStageInsights,
	progress academic.ProcessTermProgress,
) {
	colors := th.Colors
	weekCount := max(len(semester.Weeks), len(cells))
	week, inSemester := progress.Week, progress.Phase == "active"

	// 计算当前阶段标题与详情
	stageTitle := "本学期教学进程总览"
	stageDetail := "点击下方色块或阶段清单可对照每周安排"
	if inSemester && insight.Current != nil {
		stageTitle = insight.Current.Label
		stageDetail = fmt.Sprintf("当前处于「%s」阶段（%s），共 %.1f 周", insight.Current.Label, academic.FormatProcessWeekRange(*insight.Current), insight.Current.WeekCount)
		if insight.Current.Note != "" {
			stageDetail += " · " + insight.Current.Note
		}
	} else if !inSemester {
		stageTitle = progress.Label()
		stageDetail = fmt.Sprintf("所选学期为 %s（共 %d 教学周），下方展示完整教学阶段流。", semester.Label, weekCount)
	}

	// 计算 3 张指标小卡值
	curWeekVal := "未在学期内"
	curWeekHint := semester.Label
	if inSemester {
		curWeekVal = fmt.Sprintf("第 %d / %d 周", week, weekCount)
		for _, w := range semester.Weeks {
			if w.W == week {
				curWeekHint = w.Mon + " ~ " + w.Sun
				break
			}
		}
	}

	nextVal := "无后续阶段"
	nextHint := "已进入学期末段"
	if insight.Next != nil {
		nextVal = insight.Next.Label
		nextHint = academic.FormatProcessWeekRange(*insight.Next)
	}

	vacVal := "待定"
	vacHint := "暂未标注假期周"
	if insight.Vacation != nil {
		vacHint = academic.FormatProcessWeekRange(*insight.Vacation)
		if inSemester {
			for _, w := range semester.Weeks {
				if w.W == insight.Vacation.StartWeek {
					if day, ok := academic.ParseISODate(w.Mon); ok {
						days := max(0, day.DayNumber()-s.Clock.Today.DayNumber())
						if days == 0 {
							vacVal = "放假中"
						} else {
							vacVal = fmt.Sprintf("约 %d 天", days)
						}
					}
					break
				}
			}
		} else {
			vacVal = fmt.Sprintf("第 %d 周起", insight.Vacation.StartWeek)
		}
	}

	theme.TonalSurfaceCard(c.Key("process-timeline"), func() {
		ui.Column(c).FillWidth().Gap(16).Children(func() {
			// 顶栏：班级名 + 校区 + 周学时 + 换班按钮
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
				ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
					md3e.TitleText(c, selected.Name, md3e.TextOptions{
						Role:       tokens.TitleMedium,
						Emphasized: true,
						Color:      colors.OnSurface,
					})
					theme.MetricPill(c, campusName, theme.MetricPillOptions{
						ContainerColor: colors.SecondaryContainer,
						ContentColor:   colors.OnSecondaryContainer,
						Radius:         theme.RadiusBentoTag,
					})
					if selected.Hours > 0 {
						theme.MetricPill(c, fmt.Sprintf("周学时 %d", selected.Hours), theme.MetricPillOptions{
							ContainerColor: colors.SurfaceContainerHigh,
							ContentColor:   colors.OnSurfaceVariant,
							Radius:         theme.RadiusBentoTag,
							TabularNums:    true,
						})
					}
				})
				if md3e.Button(c.Key("process-hero-switch"), "切换班级", md3e.ButtonOptions{
					Variant: md3e.ButtonOutlined,
					Size:    tokens.SizeXS,
				}).Clicked() {
					s.Process.ShowAllClasses = true
				}
			})

			// 主体阶段标题 + 3 格指标小卡
			ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Column(c).FillWidth().Gap(4).Children(func() {
					ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
						if inSemester {
							theme.StatusPill(c, fmt.Sprintf("当前教学进程第 %d 周", week), theme.StatusPrimary, theme.StatusPillOptions{
								Icon:        symbols.Schedule.Draw,
								TabularNums: true,
							})
						}
						md3e.LabelText(c, semester.Label, md3e.TextOptions{Color: colors.OnSurfaceVariant})
					})
					md3e.HeadlineText(c, stageTitle, md3e.TextOptions{
						Role:       tokens.HeadlineSmall,
						Emphasized: true,
						Color:      colors.OnSurface,
					})
					md3e.BodyText(c, stageDetail, md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: colors.OnSurfaceVariant,
					})
				})

				if inSemester {
					ui.Grid(c.Key("process-hero-metrics")).FillWidth().ColumnTracks(ui.Fr(1), ui.Fr(1), ui.Fr(1)).Gap(10).Children(func() {
						processMetricTile(c, colors, "当前周次", curWeekVal, curWeekHint)
						processMetricTile(c, colors, "下一阶段", nextVal, nextHint)
						processMetricTile(c, colors, "距放假倒计时", vacVal, vacHint)
					})
				}
			})

			// 彩色 20 周阶段流时间轴（使用 academic.ProcessStageHue 映射）
			ui.Column(c).FillWidth().Gap(8).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
					md3e.LabelText(c, "整学期阶段流时间轴", md3e.TextOptions{
						Role:       tokens.LabelLarge,
						Emphasized: true,
						Color:      colors.OnSurface,
					})
					md3e.LabelText(c, fmt.Sprintf("%d 个阶段 · 共 %d 周", len(segments), len(cells)), md3e.TextOptions{
						Role:        tokens.LabelSmall,
						Color:       colors.OnSurfaceVariant,
						TabularNums: true,
					})
				})

				ui.Row(c).FillWidth().Wrap().Gap(6).Children(func() {
					for i, raw := range cells {
						weekNum := i + 1
						parts := academic.ProcessCellParts(raw)
						content := nonEmptyText(raw, "—")
						stageGroup, stageKey := "", ""
						if len(parts) > 0 {
							stageGroup = parts[0].Group
							stageKey = parts[0].Key
							labels := make([]string, 0, len(parts))
							for _, part := range parts {
								labels = append(labels, part.Short)
							}
							content = strings.Join(labels, " / ")
						}
						sc := theme.ProcessStageColors(stageGroup, stageKey, th.Dark)
						isCur := inSemester && weekNum == week
						borderCol := sc.Border
						var borderW float32 = 1
						if isCur {
							borderCol = colors.Primary
							borderW = 2
						}

						ui.Column(c.Key(fmt.Sprintf("proc-wk-%d", weekNum))).
							Width(86).
							Gap(3).
							Padding(8, 8, 8, 8).
							Radius(theme.ScaledRadius(c, theme.RadiusMedium)).
							Background(sc.Container).
							Border(borderW, borderCol).
							Children(func() {
								ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
									md3e.LabelText(c, fmt.Sprintf("第 %d 周", weekNum), md3e.TextOptions{
										Role:        tokens.LabelSmall,
										Emphasized:  isCur,
										Color:       sc.Content.Alpha(0.84),
										TabularNums: true,
									})
									if isCur {
										ui.Box(c).Size(7, 7).Radius(4).Background(colors.Primary).Shrink(0)
									} else {
										ui.Box(c).Size(6, 6).Radius(3).Background(sc.Accent).Shrink(0)
									}
								})
								md3e.LabelText(c, content, md3e.TextOptions{
									Role:       tokens.LabelMedium,
									Emphasized: true,
									Color:      sc.Content,
									MaxLines:   1,
								})
							})
					}
				})
			})

			// 连续阶段明细胶囊条
			if len(segments) > 0 {
				ui.Box(c).FillWidth().Height(1).Background(colors.OutlineVariant.Alpha(0.45))
				ui.Row(c).FillWidth().Wrap().Gap(8).Children(func() {
					for i, seg := range segments {
						sc := theme.ProcessStageColors(seg.Group, seg.Key, th.Dark)
						ui.Row(c.Key(fmt.Sprintf("proc-seg-%d", i))).
							Background(sc.Container).
							Border(1, sc.Border).
							Radius(theme.ScaledRadius(c, theme.RadiusBentoTag)).
							Padding(5, 10, 5, 10).
							Gap(6).
							AlignItems(ui.Center).
							Children(func() {
								ui.Box(c).Size(8, 8).Radius(4).Background(sc.Accent).Shrink(0)
								md3e.LabelText(c, seg.Label, md3e.TextOptions{
									Role:       tokens.LabelSmall,
									Emphasized: true,
									Color:      sc.Content,
								})
								md3e.LabelText(c, academic.FormatProcessWeekRange(seg), md3e.TextOptions{
									Role:        tokens.LabelSmall,
									Color:       sc.Content.Alpha(0.78),
									TabularNums: true,
								})
							})
					}
				})
			}
		})
	}, theme.TonalSurfaceCardOptions{
		Padding: 22,
		Radius:  theme.RadiusHero,
	})
}

func processMetricTile(c *ui.Context, cs tokens.ColorScheme, label, value, hint string) {
	ui.Column(c).
		Background(cs.SurfaceContainerLow).
		Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
		Padding(12).
		Gap(3).
		Children(func() {
			md3e.LabelText(c, label, md3e.TextOptions{
				Role:  tokens.LabelSmall,
				Color: cs.OnSurfaceVariant,
			})
			md3e.TitleText(c, value, md3e.TextOptions{
				Role:        tokens.TitleSmall,
				Emphasized:  true,
				Color:       cs.OnSurface,
				TabularNums: true,
				MaxLines:    1,
			})
			md3e.LabelText(c, hint, md3e.TextOptions{
				Role:        tokens.LabelSmall,
				Color:       cs.OnSurfaceVariant,
				TabularNums: true,
				MaxLines:    1,
			})
		})
}

func buildProcessClassesCard(
	c *ui.Context,
	s *app.State,
	th *md3e.Theme,
	semester academic.ProcessSemester,
	campusName string,
	allClasses []academic.ProcessClass,
	filteredClasses []academic.ProcessClass,
	selected *academic.ProcessClass,
) {
	colors := th.Colors
	p := &s.Process

	theme.TonalSurfaceCard(c.Key("process-classes-card"), func() {
		ui.Column(c).FillWidth().Gap(12).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
				ui.Column(c).Gap(2).Children(func() {
					md3e.TitleText(c, "同进程班级与全部班级分组", md3e.TextOptions{
						Role:       tokens.TitleSmall,
						Emphasized: true,
					})
					md3e.LabelText(c, fmt.Sprintf("%s 共 %d 个班 · 点击任意班级可立即切换查看进程", campusName, len(allClasses)), md3e.TextOptions{
						Role:        tokens.LabelSmall,
						Color:       colors.OnSurfaceVariant,
						TabularNums: true,
					})
				})
				ui.Row(c).Gap(12).AlignItems(ui.Center).Wrap().Children(func() {
					theme.LiquidGlassSwitch(c.Key("process-same"), &p.ShowSame, md3e.SwitchOptions{Label: "显示同进程班级"})
					theme.LiquidGlassSwitch(c.Key("process-all-toggle"), &p.ShowAllClasses, md3e.SwitchOptions{Label: "展开全部班级"})
				})
			})

			// 搜索 + 下拉快速选班
			ui.Row(c).FillWidth().Gap(10).Wrap().AlignItems(ui.Center).Children(func() {
				theme.TextInput(c, "process-filter", &p.Filter, theme.TextInputOptions{
					Placeholder: "搜索班级名称，如 计科、软件、23…",
					LeadingIcon: symbols.Search.Draw,
				}).Width(260)

				choices := make([]md3e.SelectChoice[string], 0, len(filteredClasses))
				for _, cls := range filteredClasses {
					choices = append(choices, md3e.SelectChoice[string]{Value: cls.Name, Label: cls.Name})
				}
				md3e.Select(c.Key("process-class"), &p.ClassName, choices, md3e.SelectOptions[string]{
					Label:    "选择班级",
					Disabled: len(choices) == 0,
					Variant:  md3e.TextFieldOutlined,
					OnChanged: func(v string) {
						s.PreviewProcessClass(v)
					},
				}).Width(240)
			})

			// 同进程班级胶囊矩阵
			if p.ShowSame && selected != nil {
				for _, group := range academic.GroupClassesByPattern(allClasses, p.Data.Patterns, p.ClassName) {
					if group.PatternIndex != selected.PatternIndex {
						continue
					}
					ui.Column(c.Key("process-same-group")).
						FillWidth().
						Background(colors.SurfaceContainerLow).
						Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
						Padding(12).
						Gap(8).
						Children(func() {
							md3e.LabelText(c, fmt.Sprintf("与「%s」同进度的班级（%d 个）", selected.Name, len(group.Classes)), md3e.TextOptions{
								Role:       tokens.LabelMedium,
								Emphasized: true,
								Color:      colors.OnSurface,
							})
							ui.Row(c).FillWidth().Wrap().Gap(6).Children(func() {
								for i, cls := range group.Classes {
									clsName := cls.Name
									isMe := clsName == p.ClassName
									variant := md3e.ButtonOutlined
									if isMe {
										variant = md3e.ButtonFilled
									}
									if md3e.Button(c.Key(fmt.Sprintf("proc-same-cls-%d", i)), clsName, md3e.ButtonOptions{
										Variant: variant,
										Size:    tokens.SizeXS,
									}).Clicked() {
										s.PreviewProcessClass(clsName)
									}
								}
							})
						})
					break
				}
			}

			// 全部班级按进程分组列表（可折叠展开）
			if p.ShowAllClasses {
				groups := academic.GroupClassesByPattern(filteredClasses, p.Data.Patterns, p.ClassName)
				if len(groups) == 0 {
					emptyHint(c, colors, "没有匹配的班级，请尝试更短的关键词")
				} else {
					for gi, group := range groups {
						ui.Column(c.Key(fmt.Sprintf("proc-grp-%d", gi))).
							FillWidth().
							Background(colors.SurfaceContainerLow).
							Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
							Padding(12).
							Gap(8).
							Children(func() {
								ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
									md3e.LabelText(c, fmt.Sprintf("进程分组 #%d", gi+1), md3e.TextOptions{
										Role:       tokens.LabelLarge,
										Emphasized: true,
										Color:      colors.OnSurface,
									})
									theme.MetricPill(c, fmt.Sprintf("%d 个班", len(group.Classes)), theme.MetricPillOptions{
										ContainerColor: colors.SurfaceContainerHigh,
										ContentColor:   colors.OnSurfaceVariant,
										Radius:         theme.RadiusBentoTag,
										TabularNums:    true,
									})
								})
								// 组内班级标签胶囊（最多展示 24 个避免超长）
								ui.Row(c).FillWidth().Wrap().Gap(6).Children(func() {
									limit := min(len(group.Classes), 24)
									for ci := range limit {
										clsName := group.Classes[ci].Name
										isMe := clsName == p.ClassName
										variant := md3e.ButtonText
										if isMe {
											variant = md3e.ButtonTonal
										}
										if md3e.Button(c.Key(fmt.Sprintf("proc-all-%d-%d", gi, ci)), clsName, md3e.ButtonOptions{
											Variant: variant,
											Size:    tokens.SizeXS,
										}).Clicked() {
											s.PreviewProcessClass(clsName)
										}
									}
									if len(group.Classes) > limit {
										theme.MetricPill(c, fmt.Sprintf("+%d 个班", len(group.Classes)-limit), theme.MetricPillOptions{
											ContainerColor: colors.SurfaceContainerHigh,
											ContentColor:   colors.OnSurfaceVariant,
										})
									}
								})
							})
					}
				}
			}
		})
	}, theme.TonalSurfaceCardOptions{
		Padding: 18,
		Radius:  theme.RadiusCard,
	})
}

func buildProcessLegendCard(c *ui.Context, s *app.State, th *md3e.Theme) {
	colors := th.Colors

	theme.TonalSurfaceCard(c.Key("process-legend-card"), func() {
		ui.Column(c).FillWidth().Gap(12).Children(func() {
			ui.Column(c).Gap(2).Children(func() {
				md3e.TitleText(c, "彩色阶段图例与符号说明", md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
				})
				md3e.LabelText(c, "颜色按教学阶段语义分类，「/」表示单周内跨两个阶段", md3e.TextOptions{
					Role:  tokens.LabelSmall,
					Color: colors.OnSurfaceVariant,
				})
			})

			for gi, group := range academic.ProcessLegendGroups() {
				ui.Column(c.Key(fmt.Sprintf("proc-leg-%d", gi))).FillWidth().Gap(6).Children(func() {
					md3e.LabelText(c, group.Label, md3e.TextOptions{
						Role:       tokens.LabelMedium,
						Emphasized: true,
						Color:      colors.OnSurfaceVariant,
					})
					ui.Row(c).FillWidth().Wrap().Gap(6).Children(func() {
						for si, sym := range group.Symbols {
							sc := theme.ProcessStageColors(group.Group, sym.Key, th.Dark)
							ui.Row(c.Key(fmt.Sprintf("proc-sym-%d-%d", gi, si))).
								Background(sc.Container).
								Border(1, sc.Border).
								Radius(theme.ScaledRadius(c, theme.RadiusBentoTag)).
								Padding(4, 9, 4, 9).
								Gap(5).
								AlignItems(ui.Center).
								Children(func() {
									ui.Box(c).Size(7, 7).Radius(4).Background(sc.Accent).Shrink(0)
									md3e.LabelText(c, sym.Glyph+" "+sym.Label, md3e.TextOptions{
										Role:  tokens.LabelSmall,
										Color: sc.Content,
									})
								})
						}
					})
				})
			}
		})
	}, theme.TonalSurfaceCardOptions{
		Padding: 18,
		Radius:  theme.RadiusCard,
	})
}

func buildResourcesView(c *ui.Context, s *app.State) {
	colors := md3e.CurrentTheme(c).Colors
	r := &s.Resources

	pageContainer(c, &s.ResourcesScroll, func() {
		theme.SectionHeader(c, "资料查找", "教务处公开资料离线索引，原文与附件直接跳转学校官网打开", func() {
			if md3e.Button(c.Key("resources-open-official"), "教务处资料下载原站", md3e.ButtonOptions{
				Variant:      md3e.ButtonText,
				Size:         tokens.SizeXS,
				TrailingIcon: symbols.OpenInNew.Draw,
			}).Clicked() {
				s.OpenExternal("http://jwzx.hrbust.edu.cn/homepage/info.do?columnId=344")
			}
		})

		if r.Error != "" {
			theme.FeedbackBanner(c, "resources-load-err", theme.StatusDanger, "资料索引读取失败", r.Error)
			return
		}

		labels := []string{"全部"}
		for _, group := range r.Catalog.Categories {
			labels = append(labels, group.Name)
		}
		if r.Category < 0 || r.Category >= len(labels) {
			r.Category = 0
		}
		category := ""
		if r.Category > 0 {
			category = labels[r.Category]
		}
		items := academic.FilterResources(r.Catalog, category, r.Keyword)

		// 顶部搜索与横向 FilterChip 分类切换卡
		theme.TonalSurfaceCard(c.Key("resources-search-card"), func() {
			ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Gap(10).Wrap().AlignItems(ui.Center).Children(func() {
					theme.TextInput(c, "resources-keyword", &r.Keyword, theme.TextInputOptions{
						Placeholder: "搜文章标题或附件名",
						LeadingIcon: symbols.Search.Draw,
						OnChanged:   func(string) { r.Page = 0 },
					}).Grow(1).MinWidth(260)

					countText := fmt.Sprintf("共 %d 条结果", len(items))
					if r.Catalog.UpdatedAt != "" {
						upd := r.Catalog.UpdatedAt
						if len(upd) > 10 {
							upd = upd[:10]
						}
						countText += " · 索引更新 " + upd
					}
					theme.MetricPill(c, countText, theme.MetricPillOptions{
						ContainerColor: colors.SurfaceContainerHigh,
						ContentColor:   colors.OnSurfaceVariant,
						TabularNums:    true,
					})
				})

				// 横向 FilterChip 分类切换
				ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
					for i, catLabel := range labels {
						i := i
						sel := r.Category == i
						md3e.FilterChip(c.Key(fmt.Sprintf("resources-cat-chip-%d", i)), &sel, catLabel, md3e.FilterChipOptions{
							OnChanged: func(on bool) {
								if on {
									r.Category = i
									r.Page = 0
								}
							},
						})
					}
				})
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 18,
			Radius:  theme.RadiusCard,
		})

		if len(items) == 0 {
			if r.Category != 0 {
				theme.EmptyStateCard(c, "resources-empty", symbols.FolderOpen.Draw, "当前分类没有匹配资料", "也可以在其他分类查找这个文件。", "搜索全部分类", func() { r.Category, r.Page = 0, 0 })
			} else {
				theme.EmptyStateCard(c, "resources-empty", symbols.FolderOpen.Draw, "没找到这份资料", "试试文章标题、附件名，或只输文件名的一部分。", "清除搜索词", func() { r.Keyword, r.Page = "", 0 })
			}
			return
		}

		const pageSize = 12
		pages := (len(items) + pageSize - 1) / pageSize
		r.Page = min(r.Page, pages-1)
		start := r.Page * pageSize
		end := min(start+pageSize, len(items))

		// 资料结果卡片列表（含日期/分类胶囊 + 查看原文 + 附件下载按钮）
		ui.Column(c).FillWidth().Gap(10).Children(func() {
			for i, item := range items[start:end] {
				itemCopy := item
				theme.TonalSurfaceCard(c.Key(fmt.Sprintf("resource-%d", start+i)), func() {
					ui.Column(c).FillWidth().Gap(10).Children(func() {
						ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
							ui.Row(c).Gap(6).AlignItems(ui.Center).Wrap().Children(func() {
								if itemCopy.Category != "" {
									theme.StatusPill(c, itemCopy.Category, theme.StatusPrimary, theme.StatusPillOptions{
										Radius: theme.RadiusBentoTag,
									})
								}
								if itemCopy.Date != "" {
									theme.MetricPill(c, itemCopy.Date, theme.MetricPillOptions{
										ContainerColor: colors.SurfaceContainerHigh,
										ContentColor:   colors.OnSurfaceVariant,
										Radius:         theme.RadiusBentoTag,
										TabularNums:    true,
									})
								}
							})
							if len(itemCopy.Attachments) > 0 {
								theme.MetricPill(c, fmt.Sprintf("%d 个附件", len(itemCopy.Attachments)), theme.MetricPillOptions{
									ContainerColor: colors.SecondaryContainer,
									ContentColor:   colors.OnSecondaryContainer,
									Icon:           symbols.AttachFile.Draw,
									Radius:         theme.RadiusBentoTag,
									TabularNums:    true,
								})
							}
						})

						md3e.TitleText(c, itemCopy.Title, md3e.TextOptions{
							Role:       tokens.TitleSmall,
							Emphasized: true,
							Color:      colors.OnSurface,
						})

						ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
							if itemCopy.URL != "" {
								if md3e.Button(c.Key(fmt.Sprintf("res-open-%d", start+i)), "查看原文", md3e.ButtonOptions{
									Variant:      md3e.ButtonTonal,
									Size:         tokens.SizeXS,
									TrailingIcon: symbols.OpenInNew.Draw,
								}).Clicked() {
									s.OpenExternal(itemCopy.URL)
								}
							}
							for ai, file := range itemCopy.Attachments {
								fileCopy := file
								attTitle := nonEmptyText(fileCopy.Title, "下载附件")
								if md3e.Button(c.Key(fmt.Sprintf("res-att-%d-%d", start+i, ai)), attTitle, md3e.ButtonOptions{
									Variant:     md3e.ButtonOutlined,
									Size:        tokens.SizeXS,
									LeadingIcon: symbols.Download.Draw,
								}).Clicked() {
									s.OpenExternal(fileCopy.URL)
								}
							}
						})
					})
				}, theme.TonalSurfaceCardOptions{
					Padding: 16,
					Radius:  theme.RadiusLargeIncreased,
					Label:   itemCopy.Title,
					OnClick: func() {
						r.Selected, r.DetailOpen = itemCopy, true
					},
				})
			}
		})

		// 分页与原站按钮
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
			ui.Row(c).AlignItems(ui.Center).Gap(8).Children(func() {
				if md3e.Button(c.Key("resource-prev"), "上一页", md3e.ButtonOptions{
					Variant:  md3e.ButtonOutlined,
					Size:     tokens.SizeXS,
					Disabled: r.Page == 0,
				}).Clicked() {
					r.Page--
				}
				md3e.LabelText(c, fmt.Sprintf("第 %d / %d 页（共 %d 项）", r.Page+1, pages, len(items)), md3e.TextOptions{
					Role:        tokens.LabelMedium,
					Color:       colors.OnSurfaceVariant,
					TabularNums: true,
				})
				if md3e.Button(c.Key("resource-next"), "下一页", md3e.ButtonOptions{
					Variant:  md3e.ButtonOutlined,
					Size:     tokens.SizeXS,
					Disabled: r.Page+1 >= pages,
				}).Clicked() {
					r.Page++
				}
			})

			if md3e.Button(c.Key("resources-bottom-official"), "打开教务处资料下载原站", md3e.ButtonOptions{
				Variant:      md3e.ButtonText,
				Size:         tokens.SizeXS,
				TrailingIcon: symbols.OpenInNew.Draw,
			}).Clicked() {
				s.OpenExternal("http://jwzx.hrbust.edu.cn/homepage/info.do?columnId=344")
			}
		})

		// 资料详情弹窗（保留「浏览器打开正文」与附件直达）
		theme.AlertDialog(c.Key("resource-detail"), &r.DetailOpen, md3e.AlertDialogOptions{
			Headline:       r.Selected.Title,
			SupportingText: strings.TrimSpace(r.Selected.Category + " · " + r.Selected.Date),
			DismissOnScrim: true,
			Width:          600,
			Content: func() ui.Element {
				return ui.Column(c).FillWidth().Gap(10).Children(func() {
					if md3e.Button(c.Key("resource-article"), "浏览器打开正文", md3e.ButtonOptions{
						Variant:      md3e.ButtonFilled,
						Size:         tokens.SizeS,
						TrailingIcon: symbols.OpenInNew.Draw,
						Disabled:     r.Selected.URL == "",
					}).Clicked() {
						s.OpenExternal(r.Selected.URL)
					}
					if len(r.Selected.Attachments) > 0 {
						md3e.LabelText(c, "附件列表", md3e.TextOptions{
							Role:       tokens.LabelMedium,
							Emphasized: true,
							Color:      colors.OnSurfaceVariant,
						})
						for i, file := range r.Selected.Attachments {
							fileCopy := file
							if md3e.Button(c.Key(fmt.Sprintf("resource-attachment-%d", i)), nonEmptyText(fileCopy.Title, "下载附件"), md3e.ButtonOptions{
								Variant:     md3e.ButtonTonal,
								Size:        tokens.SizeXS,
								LeadingIcon: symbols.Download.Draw,
							}).Clicked() {
								s.OpenExternal(fileCopy.URL)
							}
						}
					}
				})
			},
			Confirm: &md3e.DialogAction{Label: "关闭"},
		})
	})
}
