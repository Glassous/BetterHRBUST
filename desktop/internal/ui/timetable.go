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
	"github.com/imicola/mygo-md3e/shape"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildTimetableView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	today := s.Clock.Today
	curWeek, hasWeek := academic.TeachingWeekOn(today)
	totalWeeks := academic.TeachingWeeks(today)
	if totalWeeks < 1 {
		totalWeeks = 20
	}
	if s.Timetable.Week < 1 {
		s.Timetable.Week = 1
	}
	if s.Timetable.Week > totalWeeks {
		s.Timetable.Week = totalWeeks
	}
	if s.Timetable.SelectedDay < 1 || s.Timetable.SelectedDay > 7 {
		s.Timetable.SelectedDay = today.Weekday()
	}

	adv := s.ScheduleAdvance()
	rawTable := s.Snapshot.Timetable(s.Timetable.BaseMode)
	hasTableData := len(rawTable.Cells) > 0 || len(rawTable.Unarranged) > 0 || len(s.Snapshot.CustomCourses()) > 0
	isHolidayEgg := hasTableData && (!hasWeek || adv.SemesterCoursesFinished) && !adv.HasUpcomingExams

	pageContainer(c, &s.TimetableScroll, func() {
		if isHolidayEgg && !s.Timetable.ShowSemesterTimetable {
			guideArea := theme.TonalSurfaceCard(c.Key("tt-holiday-egg-card"), func() {
				ui.Column(c).FillWidth().AlignItems(ui.Center).Gap(14).Children(func() {
					var bmp *ui.Bitmap
					if adv.HolidaySeason == "winter" {
						bmp = assets.HolidayWinterBitmap()
					} else {
						bmp = assets.HolidaySummerBitmap()
					}
					if bmp != nil {
						md3e.Image(c.Key("tt-holiday-egg-img"), bmp, md3e.ImageOptions{
							Width:  260,
							Height: 208,
							Fit:    ui.Contain,
						})
					}
					md3e.HeadlineText(c, s.T("desktop.tt.happyHoliday"), md3e.TextOptions{
						Role:       tokens.HeadlineSmall,
						Emphasized: true,
						Color:      cs.OnSurface,
					})
					seasonText := s.T("desktop.tt.enjoySummer")
					if adv.HolidaySeason == "winter" {
						seasonText = s.T("desktop.tt.enjoyWinter")
					}
					md3e.BodyText(c, seasonText, md3e.TextOptions{
						Role:  tokens.BodyMedium,
						Color: cs.OnSurfaceVariant,
					})
					if md3e.Button(c.Key("tt-show-semester-btn"), s.T("desktop.tt.viewSemester"), md3e.ButtonOptions{
						Variant:     md3e.ButtonTonal,
						Size:        tokens.SizeM,
						LeadingIcon: symbols.CalendarToday.Draw,
					}).Clicked() {
						s.Timetable.ShowSemesterTimetable = true
					}
				})
			}, theme.TonalSurfaceCardOptions{
				Padding:        32,
				Radius:         theme.RadiusHero,
				ContainerColor: cs.SurfaceContainer,
			})
			guideAnchor(c, s, "week", guideArea)
			return
		}
		cells, unarranged := s.EffectiveWeekCells(s.Timetable.Week, s.Timetable.BaseMode, s.Timetable.ActiveOnly)
		// 对齐上游 6f59b53：将所选教学周内的考试安排投影入课表网格与当日日程
		cells = append(cells, buildExamTimetableCells(s.Snapshot.Exams(), s.Timetable.Week, s.Timetable.BaseMode)...)

		// 顶部标题与周次/模式工具栏 + 课表操作区（收整为统一卡片层级）
		guideArea := theme.TonalSurfaceCard(c.Key("tt-toolbar-card"), func() {
			ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
					ui.Row(c).AlignItems(ui.Center).Gap(8).Wrap().Children(func() {
						md3e.HeadlineText(c, s.T("desktop.tt.title"), md3e.TextOptions{
							Role:       tokens.HeadlineSmall,
							Emphasized: true,
							Color:      cs.OnSurface,
						})

						if md3e.IconButton(c.Key("tt-prev-week"), s.T("desktop.tt.prevWeek"), symbols.ChevronLeft.Draw, md3e.IconButtonOptions{
							Variant:  md3e.IconButtonTonal,
							Size:     tokens.SizeXS,
							Disabled: s.Timetable.Week <= 1,
						}).Clicked() {
							s.Timetable.Week--
						}

						weekLabel := s.T("desktop.dash.weekNum", "n", fmt.Sprintf("%d", s.Timetable.Week))
						if hasWeek && s.Timetable.Week == curWeek {
							weekLabel += " · " + s.T("desktop.tt.thisWeek")
						}
						weekBtn := md3e.Button(c.Key("tt-week-picker-btn"), weekLabel, md3e.ButtonOptions{
							Variant:      md3e.ButtonTonal,
							Size:         tokens.SizeXS,
							TrailingIcon: symbols.ArrowDropDown.Draw,
							Label:        s.T("desktop.tt.selectWeek"),
						})
						if weekBtn.Clicked() {
							s.Timetable.WeekPopoverOpen = !s.Timetable.WeekPopoverOpen
						}

						theme.Popover(c.Key("tt-week-popover"), weekBtn, &s.Timetable.WeekPopoverOpen, func() {
							buildWeekPickerPopover(c, s, cs, curWeek, hasWeek, totalWeeks)
						}, md3e.PopoverOptions{
							Label:    s.T("desktop.tt.selectWeek"),
							MinWidth: 280,
						})

						if md3e.IconButton(c.Key("tt-next-week"), s.T("desktop.tt.nextWeek"), symbols.ChevronRight.Draw, md3e.IconButtonOptions{
							Variant:  md3e.IconButtonTonal,
							Size:     tokens.SizeXS,
							Disabled: s.Timetable.Week >= totalWeeks,
						}).Clicked() {
							s.Timetable.Week++
						}

						if adv.SemesterCoursesFinished && hasWeek {
							theme.MetricPill(c, s.T("desktop.tt.semesterDone"), theme.MetricPillOptions{
								ContainerColor: cs.TertiaryContainer,
								ContentColor:   cs.OnTertiaryContainer,
								Radius:         theme.RadiusBentoTag,
							})
						} else if !s.Timetable.AgendaMode && adv.WeekFinished && adv.HasNextWeek && s.Timetable.Week == adv.NextWeek {
							theme.MetricPill(c, s.T("desktop.tt.weekDone"), theme.MetricPillOptions{
								ContainerColor: cs.SecondaryContainer,
								ContentColor:   cs.OnSecondaryContainer,
								Radius:         theme.RadiusBentoTag,
							})
						} else if s.Timetable.AgendaMode && adv.TodayFinished && adv.HasNextDayWeek && s.Timetable.SelectedDay == adv.NextDay.Weekday() && s.Timetable.Week == adv.NextDayWeek {
							theme.MetricPill(c, s.T("desktop.tt.todayDone"), theme.MetricPillOptions{
								ContainerColor: cs.SecondaryContainer,
								ContentColor:   cs.OnSecondaryContainer,
								Radius:         theme.RadiusBentoTag,
							})
						}
					})

					ui.Row(c).AlignItems(ui.Center).Gap(8).Wrap().Children(func() {
						// 大节 / 小节切换
						secIdx := 0
						if s.Timetable.BaseMode {
							secIdx = 1
						}
						theme.GlassSegmentedTabs(c.Key("tt-section-mode"), []md3e.TabItem{
							{Key: "combine", Label: s.T("desktop.tt.block6")},
							{Key: "base", Label: s.T("desktop.tt.period12")},
						}, md3e.PillTabsOptions{
							Selected: &secIdx,
							Label:    s.T("desktop.tt.unitMode"),
							Changed: func(i int) {
								s.Timetable.BaseMode = i == 1
							},
						})

						// 周网格 / 当日日程切换
						viewIdx := 0
						if s.Timetable.AgendaMode {
							viewIdx = 1
						}
						theme.GlassSegmentedTabs(c.Key("tt-view-mode"), []md3e.TabItem{
							{Key: "grid", Label: s.T("desktop.tt.viewGrid"), Icon: symbols.ViewModule.Draw},
							{Key: "agenda", Label: s.T("desktop.tt.viewAgenda"), Icon: symbols.ViewList.Draw},
						}, md3e.PillTabsOptions{
							Selected: &viewIdx,
							Label:    s.T("desktop.tt.viewMode"),
							Changed: func(i int) {
								s.Timetable.AgendaMode = i == 1
							},
						})

						md3e.FilterChip(c.Key("tt-active-only"), &s.Timetable.ActiveOnly, s.T("desktop.tt.activeOnly"), md3e.FilterChipOptions{
							LeadingIcon: symbols.FilterList.Draw,
						})

						md3e.FilterChip(c.Key("tt-hide-weekend"), &s.Timetable.HideEmptyWeekend, s.T("desktop.tt.hideWeekend"), md3e.FilterChipOptions{
							LeadingIcon: symbols.VisibilityOff.Draw,
							OnChanged: func(selected bool) {
								s.SetHideEmptyWeekend(selected)
							},
						})
					})
				})

				ui.Box(c).FillWidth().Height(1).Background(cs.OutlineVariant.Alpha(0.45))
				buildTimetableActions(c, s)
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 16,
			Radius:  theme.RadiusCard,
		})
		guideAnchor(c, s, "week", guideArea)

		md3e.AnimatedContent(c.Key("tt-view-content"), s.Timetable.AgendaMode, func() {
			if s.Timetable.AgendaMode {
				buildTimetableAgenda(c, s, th, cells, curWeek, hasWeek)
			} else {
				buildTimetableWeekGrid(c, s, th, cells, curWeek, hasWeek)
			}
		}, md3e.TransitionOptions{Mode: md3e.TransitionFadeThrough})

		// 本周已停课课程快速恢复卡（对齐上游 TimetableView.vue d1542c6）
		var weekCancelled []model.CancelledCourseRecord
		for _, item := range s.Snapshot.CancelledCourses() {
			if item.Week == s.Timetable.Week {
				weekCancelled = append(weekCancelled, item)
			}
		}
		if len(weekCancelled) > 0 {
			theme.TonalSurfaceCard(c.Key("tt-cancelled-card"), func() {
				ui.Column(c).FillWidth().Gap(10).Children(func() {
					ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
						md3e.TitleText(c, s.T("desktop.tt.cancelledHdr", "week", fmt.Sprintf("%d", s.Timetable.Week), "n", fmt.Sprintf("%d", len(weekCancelled))), md3e.TextOptions{
							Role:       tokens.TitleSmall,
							Emphasized: true,
						})
						theme.StatusPill(c, s.T("desktop.tt.cancelledTag"), theme.StatusDanger, theme.StatusPillOptions{Radius: theme.RadiusBentoTag})
					})
					for i, item := range weekCancelled {
						itemCopy := item
						ui.Row(c.Key(fmt.Sprintf("tt-can-row-%d", i))).
							FillWidth().
							Background(cs.SurfaceContainerLow).
							Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
							Padding(10, 12, 10, 12).
							Gap(10).
							AlignItems(ui.Center).
							Children(func() {
								ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
									md3e.TitleText(c, itemCopy.SourceMatch.CourseName, md3e.TextOptions{
										Role:       tokens.LabelLarge,
										Emphasized: true,
									})
									md3e.LabelText(c, s.T("desktop.tt.cancelledMeta", "week", fmt.Sprintf("%d", itemCopy.Week), "day", app.WeekdayShort(s.Locale(), itemCopy.SourceMatch.OriginDay), "sec", fmt.Sprintf("%d", itemCopy.SourceMatch.OriginCombineSection)), md3e.TextOptions{
										Role:        tokens.LabelSmall,
										Color:       cs.OnSurfaceVariant,
										TabularNums: true,
									})
								})
								if md3e.Button(c.Key(fmt.Sprintf("tt-can-restore-%d", i)), s.T("desktop.tt.restoreShow"), md3e.ButtonOptions{
									Variant:     md3e.ButtonTonal,
									Size:        tokens.SizeXS,
									LeadingIcon: symbols.Replay.Draw,
								}).Clicked() {
									s.RemoveTimetableOverride(app.TimetableCancel, itemCopy.ID)
								}
							})
					}
				})
			}, theme.TonalSurfaceCardOptions{
				Padding: 16,
				Radius:  theme.RadiusBentoCard,
			})
		}

		// 未安排时间的课程（实习、课程设计等）
		if len(unarranged) > 0 {
			theme.TonalSurfaceCard(c.Key("tt-unarranged-card"), func() {
				ui.Column(c).FillWidth().Gap(10).Children(func() {
					md3e.TextWith(c, s.T("desktop.tt.unarrangedHdr", "n", fmt.Sprintf("%d", len(unarranged))), md3e.TextOptions{
						Role:       tokens.TitleSmall,
						Emphasized: true,
					})
					ui.Row(c).FillWidth().Wrap().Gap(8).Children(func() {
						for i, u := range unarranged {
							ui.Column(c.Key(fmt.Sprintf("tt-unarr-%d", i))).
								Background(cs.SurfaceContainerLow).
								Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
								Padding(10, 12, 10, 12).
								Gap(2).
								Children(func() {
									md3e.TextWith(c, u.CourseName, md3e.TextOptions{
										Role:       tokens.LabelLarge,
										Emphasized: true,
									})
									meta := strings.TrimSpace(u.Teacher)
									if u.Weeks != "" {
										if meta != "" {
											meta += " · "
										}
										meta += u.Weeks
									}
									if meta != "" {
										md3e.TextWith(c, meta, md3e.TextOptions{
											Role:  tokens.LabelSmall,
											Color: cs.OnSurfaceVariant,
										})
									}
								})
						}
					})
				})
			}, theme.TonalSurfaceCardOptions{
				Padding: 16,
				Radius:  theme.RadiusBentoCard,
			})
		}
	})
}

func buildWeekPickerPopover(c *ui.Context, s *app.State, cs tokens.ColorScheme, curWeek int, hasWeek bool, totalWeeks int) {
	ui.Column(c).FillWidth().Padding(12).Gap(10).Children(func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
			md3e.TextWith(c, s.T("desktop.tt.switchWeek"), md3e.TextOptions{
				Role:       tokens.TitleSmall,
				Emphasized: true,
			})
			if hasWeek && curWeek >= 1 && curWeek <= totalWeeks {
				if md3e.Button(c.Key("tt-jump-cur-week"), s.T("desktop.tt.jumpCurWeek", "week", fmt.Sprintf("%d", curWeek)), md3e.ButtonOptions{
					Variant: md3e.ButtonText,
					Size:    tokens.SizeXS,
				}).Clicked() {
					s.Timetable.Week = curWeek
					s.Timetable.WeekPopoverOpen = false
				}
			}
		})

		ui.Grid(c).FillWidth().ColumnTracks(ui.Fr(1), ui.Fr(1), ui.Fr(1), ui.Fr(1), ui.Fr(1)).Gap(6).Children(func() {
			for w := 1; w <= totalWeeks; w++ {
				w := w
				variant := md3e.ButtonOutlined
				if w == s.Timetable.Week {
					variant = md3e.ButtonFilled
				} else if hasWeek && w == curWeek {
					variant = md3e.ButtonTonal
				}
				if md3e.Button(c.Key(fmt.Sprintf("tt-pick-w-%d", w)), fmt.Sprintf("%d", w), md3e.ButtonOptions{
					Variant: variant,
					Size:    tokens.SizeXS,
					Label:   s.T("desktop.dash.weekNum", "n", fmt.Sprintf("%d", w)),
				}).Clicked() {
					s.Timetable.Week = w
					s.Timetable.WeekPopoverOpen = false
				}
			}
		})
	})
}

// slotPlacement 表示网格中的一个放置单元（支持跨行与同格冲突堆叠）。
type slotPlacement struct {
	startRow int // 1-based
	span     int
	cells    []model.TimetableCell
}

func buildTimetableWeekGrid(c *ui.Context, s *app.State, th *md3e.Theme, cells []model.TimetableCell, curWeek int, hasWeek bool) {
	cs := th.Colors
	totalRows := 6
	if s.Timetable.BaseMode {
		totalRows = 12
	}
	todayWeekday := s.Clock.Today.Weekday()
	isCurrentWeek := hasWeek && s.Timetable.Week == curWeek

	// 按 day -> row -> []TimetableCell 索引，并在小节模式下自动合并相邻同课双节为 RowSpan=2
	byDayRow := make(map[[2]int][]model.TimetableCell)
	for _, cell := range cells {
		if cell.Day < 1 || cell.Day > 7 {
			continue
		}
		sec := cell.SectionIndex
		if sec < 1 || sec > totalRows {
			continue
		}
		key := [2]int{cell.Day, sec}
		byDayRow[key] = append(byDayRow[key], cell)
	}

	// 计算每一天每一行的跨行与跳过标记
	visibleDays := app.VisibleWeekDays(cells, totalRows, s.Timetable.HideEmptyWeekend)
	placements := make(map[[2]int]slotPlacement)
	skipped := make(map[[2]int]bool)
	for day := 1; day <= visibleDays; day++ {
		for row := 1; row <= totalRows; row++ {
			if skipped[[2]int{day, row}] {
				continue
			}
			cur := byDayRow[[2]int{day, row}]
			if len(cur) == 0 {
				continue
			}
			span := 1
			// 小节模式下，若当前格与下一行只有同一门课且相邻，合并跨 2 行显示
			if s.Timetable.BaseMode && len(cur) == 1 && row < totalRows {
				next := byDayRow[[2]int{day, row + 1}]
				if len(next) == 1 && sameCourseBlock(cur[0], next[0]) {
					span = 2
					skipped[[2]int{day, row + 1}] = true
				}
			}
			placements[[2]int{day, row}] = slotPlacement{
				startRow: row,
				span:     span,
				cells:    cur,
			}
		}
	}

	scale := max(float32(1), th.EffectiveTextScale())
	ttTimeColW := 68 * scale
	ttDayColMinW := 84 * scale

	colTracks := make([]ui.Track, 0, 1+visibleDays)
	colTracks = append(colTracks, ui.Fixed(ttTimeColW))
	for range visibleDays {
		colTracks = append(colTracks, ui.Fr(1))
	}
	// 窄窗口下日列会被压到只剩单字宽，这里按最小日列宽兜底并在需要时横向滚动。
	gridMinW := ttTimeColW + float32(visibleDays)*(ttDayColMinW+6)

	theme.TonalSurfaceCard(c.Key("tt-grid-container"), func() {
		scroller := ui.ScrollHorizontal(c.Key("tt-grid-scroll")).FillWidth().TrackScroll(&s.TimetableGridScroll)
		gridW := max(scroller.Bounds().W, gridMinW)
		scroller.Children(func() {
			ui.Column(c).Width(gridW).MinWidth(0).Gap(8).Children(func() {
				// 5 列或 7 列 + 1 时间列表头（支持智能隐藏无课周末）
				ui.Grid(c.Key("tt-grid-header")).
					FillWidth().
					MinWidth(0).
					ColumnTracks(colTracks...).
					Gap(6).
					Children(func() {
						ui.Box(c).ColumnStart(1).AlignItems(ui.Center).Justify(ui.Center).Padding(6).Children(func() {
							md3e.TextWith(c, fmt.Sprintf("W%d", s.Timetable.Week), md3e.TextOptions{
								Role:        tokens.LabelLarge,
								Emphasized:  true,
								Color:       cs.Primary,
								TabularNums: true,
							})
						})
						for day := 1; day <= visibleDays; day++ {
							isToday := isCurrentWeek && day == todayWeekday
							dateText := ""
							if hasWeek {
								dateText = academic.TimetableDayDate(curWeek, s.Timetable.Week, day, s.Clock.Today)
							}
							colBg := cs.SurfaceContainerLow
							dayColor := cs.OnSurface
							dateColor := cs.OnSurfaceVariant
							if isToday {
								colBg = cs.PrimaryContainer
								dayColor = cs.OnPrimaryContainer
								dateColor = cs.Primary
							}
							ui.Column(c.Key(fmt.Sprintf("tt-hdr-%d", day))).
								ColumnStart(day+1).
								Background(colBg).
								Radius(theme.ScaledRadius(c, theme.RadiusMedium)).
								Padding(6, 4, 6, 4).
								AlignItems(ui.Center).
								Gap(1).
								Children(func() {
									md3e.TextWith(c, query.WeekdayNames[day], md3e.TextOptions{
										Role:       tokens.LabelMedium,
										Emphasized: true,
										Color:      dayColor,
									})
									if dateText != "" {
										md3e.TextWith(c, dateText, md3e.TextOptions{
											Role:        tokens.LabelSmall,
											Color:       dateColor,
											TabularNums: true,
										})
									}
								})
						}
					})

				// 网格主体（行数为 6 或 12）
				rowTracks := make([]ui.Track, totalRows)
				minRowH := float32(94)
				if s.Timetable.BaseMode {
					minRowH = 54
				}
				for i := range totalRows {
					rowTracks[i] = ui.FitContent().Min(minRowH * scale)
				}

				ui.Grid(c.Key("tt-grid-body")).
					FillWidth().
					MinWidth(0).
					ColumnTracks(colTracks...).
					RowTracks(rowTracks...).
					Gap(6).
					Children(func() {
						// 左侧时间列
						for row := 1; row <= totalRows; row++ {
							slot := app.SlotTimeText(row, s.Timetable.BaseMode)
							parts := strings.Split(slot, "-")
							startT, endT := "", ""
							if len(parts) == 2 {
								startT = strings.TrimSpace(parts[0])
								endT = strings.TrimSpace(parts[1])
							}
							ui.Column(c.Key(fmt.Sprintf("tt-slot-%d", row))).
								ColumnStart(1).
								RowStart(row).
								Background(cs.SurfaceContainerLow).
								Radius(theme.ScaledRadius(c, theme.RadiusMedium)).
								Padding(6, 4, 6, 4).
								Justify(ui.Center).
								AlignItems(ui.Center).
								Gap(2).
								Children(func() {
									md3e.TextWith(c, fmt.Sprintf("%d", row), md3e.TextOptions{
										Role:        tokens.LabelLarge,
										Emphasized:  true,
										Color:       cs.OnSurface,
										TabularNums: true,
									})
									if startT != "" {
										md3e.TextWith(c, startT, md3e.TextOptions{
											Role:        tokens.LabelSmall,
											Color:       cs.OnSurfaceVariant,
											TabularNums: true,
										})
									}
									if endT != "" {
										md3e.TextWith(c, endT, md3e.TextOptions{
											Role:        tokens.LabelSmall,
											Color:       cs.OnSurfaceVariant.Alpha(0.75),
											TabularNums: true,
										})
									}
								})
						}

						// 课程块与空格占位（5 列或 7 列）
						for day := 1; day <= visibleDays; day++ {
							for row := 1; row <= totalRows; row++ {
								coord := [2]int{day, row}
								if skipped[coord] {
									continue
								}
								pl, has := placements[coord]
								if !has {
									ui.Box(c.Key(fmt.Sprintf("tt-empty-%d-%d", day, row))).
										ColumnStart(day + 1).
										RowStart(row).
										Background(cs.SurfaceContainerLow.Alpha(0.45)).
										Radius(theme.ScaledRadius(c, theme.RadiusBentoTag))
									continue
								}
								ui.Column(c.Key(fmt.Sprintf("tt-cell-%d-%d", day, row))).
									ColumnStart(day + 1).
									RowStart(row).
									RowSpan(pl.span).
									MinWidth(0).
									Gap(3).
									Children(func() {
										for idx, cell := range pl.cells {
											buildCourseGridBlock(c, s, th, cell, fmt.Sprintf("tt-blk-%d-%d-%d", day, row, idx), len(pl.cells) > 1)
										}
									})
							}
						}
					})
			})
		})
	}, theme.TonalSurfaceCardOptions{
		Padding: 14,
		Radius:  theme.RadiusCard,
	})
}

func sameCourseBlock(a, b model.TimetableCell) bool {
	return a.CourseName == b.CourseName &&
		a.Location == b.Location &&
		a.Weeks == b.Weeks &&
		a.IsCancelled == b.IsCancelled &&
		a.IsMovedOut == b.IsMovedOut &&
		a.IsRescheduled == b.IsRescheduled
}

func buildCourseGridBlock(c *ui.Context, s *app.State, th *md3e.Theme, cell model.TimetableCell, key string, stacked bool) {
	isExam := cell.Category == "exam"
	active := isExam || cell.IsRescheduled || cell.IsCustom || academic.IsCourseActiveInWeek(cell.Weeks, s.Timetable.Week)
	muted := !active || cell.IsMovedOut || cell.IsCancelled
	ckey := academic.CourseKeyOfCell(cell)
	cc := s.Palette.CardColors(ckey, th.Dark, muted)
	if isExam {
		cs := th.Colors
		cc = theme.CourseCardColors{
			Container: cs.ErrorContainer,
			Content:   cs.OnErrorContainer,
			Border:    cs.Error.Alpha(0.45),
			Accent:    cs.Error,
		}
	}

	cellCopy := cell
	card := md3e.Card(c.Key(key), func() {
		ui.Column(c).FillWidth().MinWidth(0).Gap(2).Children(func() {
			// 状态角标（调课 / 停课 / 调出 / 自定义 / 非本周）
			statusTag, statusTone := courseStatusBadgeWithTone(cellCopy, active)
			if statusTag != "" {
				theme.StatusPill(c, statusTag, statusTone, theme.StatusPillOptions{
					Radius: 5,
				})
			}

			maxNameLines := 2
			if stacked {
				maxNameLines = 1
			}
			md3e.TextWith(c, cellCopy.CourseName, md3e.TextOptions{
				Role:       tokens.LabelMedium,
				Emphasized: true,
				Color:      cc.Content,
				MaxLines:   maxNameLines,
			})
			if cellCopy.Location != "" {
				md3e.TextWith(c, "@"+cellCopy.Location, md3e.TextOptions{
					Role:     tokens.LabelSmall,
					Color:    cc.Content.Alpha(0.84),
					MaxLines: 1,
				})
			}
			if !stacked && cellCopy.Teacher != "" {
				md3e.TextWith(c, cellCopy.Teacher, md3e.TextOptions{
					Role:     tokens.LabelSmall,
					Color:    cc.Content.Alpha(0.72),
					MaxLines: 1,
				})
			}
		})
	}, md3e.CardOptions{
		Variant:        md3e.CardFilled,
		ContainerColor: cc.Container,
		ContentColor:   cc.Content,
		Hairline:       true,
		HairlineColor:  cc.Border,
		Padding:        6,
		Radius:         theme.ScaledRadius(c, theme.RadiusBentoTag),
		PressedScale:   0.975,
		Label:          cellCopy.CourseName + " " + cellCopy.Location,
		OnClick: func() {
			picked := cellCopy
			s.Timetable.SelectedCell = &picked
			s.Timetable.DetailActiveWeek = active
			s.Timetable.DetailOpen = true
		},
	})
	card.Grow(1)
}

func courseStatusBadgeWithTone(cell model.TimetableCell, active bool) (string, theme.StatusTone) {
	switch {
	case cell.Category == "exam":
		return "考试", theme.StatusDanger
	case cell.IsCancelled:
		return "已停课", theme.StatusDanger
	case cell.IsMovedOut:
		return "已调出", theme.StatusNeutral
	case cell.IsRescheduled:
		return "临时调课", theme.StatusWarning
	case cell.IsCustom:
		if cell.Category == "lab" {
			return "实验课", theme.StatusInfo
		}
		return "自定义", theme.StatusPrimary
	case !active:
		return "非本周", theme.StatusNeutral
	default:
		return "", theme.StatusNeutral
	}
}

func buildTimetableAgenda(c *ui.Context, s *app.State, th *md3e.Theme, cells []model.TimetableCell, curWeek int, hasWeek bool) {
	cs := th.Colors
	ui.Column(c).FillWidth().Gap(12).Children(func() {
		// 周一~周日快捷选择条
		ui.Row(c).FillWidth().Gap(6).Wrap().Children(func() {
			for day := 1; day <= 7; day++ {
				day := day
				dateTag := ""
				if hasWeek {
					dateTag = " " + academic.TimetableDayDate(curWeek, s.Timetable.Week, day, s.Clock.Today)
				}
				variant := md3e.ButtonOutlined
				if s.Timetable.SelectedDay == day {
					variant = md3e.ButtonFilled
				}
				if md3e.Button(c.Key(fmt.Sprintf("tt-agenda-day-%d", day)), app.WeekdayShort(s.Locale(), day)+dateTag, md3e.ButtonOptions{
					Variant: variant,
					Size:    tokens.SizeXS,
				}).Clicked() {
					s.Timetable.SelectedDay = day
				}
			}
		})

		dayCells := make([]model.TimetableCell, 0, 8)
		for _, cell := range cells {
			if cell.Day == s.Timetable.SelectedDay {
				dayCells = append(dayCells, cell)
			}
		}
		sort.SliceStable(dayCells, func(i, j int) bool {
			return dayCells[i].SectionIndex < dayCells[j].SectionIndex
		})

		if len(dayCells) == 0 {
			theme.TonalSurfaceCard(c.Key("tt-agenda-empty"), func() {
				ui.Box(c).FillWidth().Padding(24).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
					md3e.TextWith(c, s.T("desktop.tt.emptyDay", "week", fmt.Sprintf("%d", s.Timetable.Week), "day", app.WeekdayShort(s.Locale(), s.Timetable.SelectedDay)), md3e.TextOptions{
						Role:  tokens.BodyLarge,
						Color: cs.OnSurfaceVariant,
					})
				})
			})
			return
		}

		for i, cell := range dayCells {
			cellCopy := cell
			isExam := cellCopy.Category == "exam"
			active := isExam || cellCopy.IsRescheduled || cellCopy.IsCustom || academic.IsCourseActiveInWeek(cellCopy.Weeks, s.Timetable.Week)
			muted := !active || cellCopy.IsMovedOut || cellCopy.IsCancelled
			cc := s.Palette.CardColors(academic.CourseKeyOfCell(cellCopy), th.Dark, muted)
			if isExam {
				cc = theme.CourseCardColors{
					Container: cs.ErrorContainer,
					Content:   cs.OnErrorContainer,
					Border:    cs.Error.Alpha(0.45),
					Accent:    cs.Error,
				}
			}
			slot := app.SlotTimeText(cellCopy.SectionIndex, s.Timetable.BaseMode)
			if cellCopy.CustomTime != "" {
				slot = cellCopy.CustomTime
			}

			theme.TonalSurfaceCard(c.Key(fmt.Sprintf("tt-agenda-item-%d", i)), func() {
				ui.Row(c).FillWidth().Gap(14).AlignItems(ui.Center).Children(func() {
					ui.Box(c).Size(6, 44).Radius(3).Background(cc.Accent).Shrink(0)
					ui.Column(c).Grow(1).MinWidth(0).Gap(4).Children(func() {
						ui.Row(c).Gap(8).AlignItems(ui.Center).Children(func() {
							md3e.TextWith(c, cellCopy.CourseName, md3e.TextOptions{
								Role:       tokens.TitleMedium,
								Emphasized: true,
								Color:      cc.Content,
							})
							if tag, tone := courseStatusBadgeWithTone(cellCopy, active); tag != "" {
								theme.StatusPill(c, tag, tone, theme.StatusPillOptions{
									Radius: theme.RadiusBentoTag,
								})
							}
						})
						meta := fmt.Sprintf("%s · %s · %s", cellCopy.Location, cellCopy.Teacher, cellCopy.Weeks)
						md3e.TextWith(c, strings.Trim(meta, " ·"), md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cc.Content.Alpha(0.84),
						})
					})
					if slot != "" {
						theme.MetricPill(c, s.T("desktop.tt.sectionSlot", "sec", fmt.Sprintf("%d", cellCopy.SectionIndex), "slot", slot), theme.MetricPillOptions{
							ContainerColor: cs.SurfaceContainer,
							ContentColor:   cs.OnSurface,
							TabularNums:    true,
						})
					}
				})
			}, theme.TonalSurfaceCardOptions{
				ContainerColor: cc.Container,
				ContentColor:   cc.Content,
				Padding:        14,
				Radius:         theme.RadiusLargeIncreased,
				Label:          cellCopy.CourseName,
				OnClick: func() {
					picked := cellCopy
					s.Timetable.SelectedCell = &picked
					s.Timetable.DetailActiveWeek = active
					s.Timetable.DetailOpen = true
				},
			})
		}
	})
}

func buildTimetableDetailDialog(c *ui.Context, s *app.State) {
	if s.Timetable.SelectedCell == nil {
		return
	}
	cell := *s.Timetable.SelectedCell
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	isExam := cell.Category == "exam"
	slot := app.SlotTimeText(cell.SectionIndex, s.Timetable.BaseMode)
	if cell.CustomTime != "" {
		slot = cell.CustomTime
	}

	muted := !isExam && (!s.Timetable.DetailActiveWeek || cell.IsMovedOut || cell.IsCancelled)
	cc := s.Palette.CardColors(academic.CourseKeyOfCell(cell), th.Dark, muted)
	if isExam {
		cc = theme.CourseCardColors{
			Container: cs.ErrorContainer,
			Content:   cs.OnErrorContainer,
			Border:    cs.Error.Alpha(0.45),
			Accent:    cs.Error,
		}
	}

	// 对齐上游 62f14ea：按 课程名+课序号 -> 课程号 -> 唯一课程名 回填课程学分与考核方式
	credit, hasCredit := lookupCourseCredit(s.Snapshot.CurrentCourses(), cell)
	examWay := lookupCourseExamWay(s.Snapshot.CurrentCourses(), cell)

	theme.AlertDialog(c.Key("tt-course-detail-dialog"), &s.Timetable.DetailOpen, md3e.AlertDialogOptions{
		Label:          nonEmptyText(cell.CourseName, s.T("desktop.tt.courseDetail")),
		DismissOnScrim: true,
		Width:          440,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(12).Children(func() {
				// 1. 顶部课程语义色 Hero 卡（对齐 Android CourseDetailBottomSheet）
				theme.BentoAccentCard(c.Key("tt-detail-hero"), func() {
					ui.Column(c).FillWidth().Gap(8).Children(func() {
						ui.Row(c).FillWidth().AlignItems(ui.Center).Wrap().Gap(6).Children(func() {
							if tag, tone := courseStatusBadgeWithTone(cell, s.Timetable.DetailActiveWeek); tag != "" {
								theme.StatusPill(c, tag, tone, theme.StatusPillOptions{Dot: true, Radius: theme.RadiusBentoTag})
							}
							if extra := timetableExtraBadge(cell); extra != "" {
								theme.MetricPill(c, extra, theme.MetricPillOptions{
									ContainerColor: cc.Content.Alpha(0.12),
									ContentColor:   cc.Content,
									Radius:         theme.RadiusBentoTag,
								})
							}
						})
						md3e.TitleText(c, cell.CourseName, md3e.TextOptions{
							Role:       tokens.TitleLarge,
							Emphasized: true,
							Color:      cc.Content,
						})
						ui.Row(c).FillWidth().Gap(14).AlignItems(ui.Center).Wrap().Children(func() {
							ui.Row(c).Gap(4).AlignItems(ui.Center).Children(func() {
								detailIcon(c, symbols.NearMe.Draw, cc.Content.Alpha(0.78))
								md3e.BodyText(c, nonEmptyText(cell.Location, s.T("desktop.tt.locationTBD")), md3e.TextOptions{
									Role:       tokens.BodyMedium,
									Emphasized: true,
									Color:      cc.Content.Alpha(0.90),
								})
							})
							ui.Row(c).Gap(4).AlignItems(ui.Center).Children(func() {
								detailIcon(c, symbols.Person.Draw, cc.Content.Alpha(0.78))
								md3e.BodyText(c, nonEmptyText(cell.Teacher, "—"), md3e.TextOptions{
									Role:  tokens.BodyMedium,
									Color: cc.Content.Alpha(0.85),
								})
							})
						})
					})
				}, theme.BentoAccentCardOptions{
					ContainerColor: cc.Container,
					ContentColor:   cc.Content,
					WatermarkColor: cc.Accent.Alpha(0.14),
					Shape:          theme.OrganicSoftBurst,
					Corner:         shape.CornerTopRight,
					ShapeScale:     0.72,
					Padding:        18,
					Radius:         theme.RadiusLargeIncreased,
				})

				// 2. 结构化信息面板（对齐 Android CardDetailRow，无内部分割线）
				ui.Column(c).
					FillWidth().
					Background(cs.SurfaceContainerLowest).
					Radius(theme.ScaledRadius(c, theme.RadiusLargeIncreased)).
					Padding(10, 16, 10, 16).
					Gap(2).
					Children(func() {
						detailIconRow(c, cs, symbols.CalendarToday.Draw, s.T("desktop.tt.rowWeeks"), nonEmptyText(cell.Weeks, s.T("desktop.tt.allTerm")))
						detailIconRow(c, cs, symbols.Schedule.Draw, s.T("desktop.tt.rowTime"), s.T("desktop.tt.timeFmt", "day", app.WeekdayShort(s.Locale(), cell.Day), "sec", fmt.Sprintf("%d", cell.SectionIndex), "slot", slot))
						if !cell.IsCustom && hasCredit {
							detailIconRow(c, cs, symbols.Badge.Draw, s.T("desktop.tt.rowCredits"), s.T("desktop.plan.creditFmt", "credit", app.FormatCredits(credit)))
						}
						if !cell.IsCustom && examWay != "" {
							detailIconRow(c, cs, symbols.Checklist.Draw, s.T("desktop.tt.rowExamWay"), examWay)
						}
						if origin := timetableOriginSummary(s, cell); origin != "" {
							detailIconRow(c, cs, symbols.SwapHoriz.Draw, s.T("desktop.tt.rowOrigin"), origin)
						}
						if cell.HoursType != "" {
							detailIconRow(c, cs, symbols.Description.Draw, s.T("desktop.tt.rowType"), cell.HoursType)
						}
						if cell.Note != "" {
							detailIconRow(c, cs, symbols.Notes.Draw, s.T("desktop.tt.rowNote"), cell.Note)
						}
					})

				if !isExam {
					buildCourseEditActions(c, s, cell)
				}
			})
		},
		Confirm: &md3e.DialogAction{
			Label: s.T("desktop.common.gotIt"),
		},
	})
}

func buildExamTimetableCells(exams []model.ExamRecord, targetWeek int, baseMode bool) []model.TimetableCell {
	if len(exams) == 0 || targetWeek <= 0 {
		return nil
	}
	var out []model.TimetableCell
	for idx, exam := range exams {
		parsed, ok := academic.ParseExamTime(exam.Time)
		if !ok {
			continue
		}
		examWeek, inTerm := academic.TeachingWeekOn(parsed.Date)
		if !inTerm || examWeek != targetWeek {
			continue
		}
		startTime, endTime := "08:00", "10:00"
		customTime := "时间待定"
		if parsed.HasStart && parsed.HasEnd {
			startTime = fmt.Sprintf("%02d:%02d", parsed.StartHour, parsed.StartMinute)
			endTime = fmt.Sprintf("%02d:%02d", parsed.EndHour, parsed.EndMinute)
			customTime = startTime + " - " + endTime
		}
		combSec, baseSec := academic.ResolveCustomTimeAnchor(startTime, endTime)
		secIdx := combSec
		secLabel := fmt.Sprintf("第 %d 大节", secIdx)
		if baseMode {
			secIdx = baseSec
			secLabel = fmt.Sprintf("第 %d 节", secIdx)
		}
		out = append(out, model.TimetableCell{
			ID:           fmt.Sprintf("exam_%s_%d", exam.CourseID, idx),
			CourseID:     exam.CourseID,
			Day:          parsed.Date.Weekday(),
			SectionIndex: secIdx,
			SectionLabel: secLabel,
			CourseName:   nonEmptyText(exam.CourseName, "考试"),
			Location:     nonEmptyText(exam.Location, "考场待定"),
			Teacher:      nonEmptyText(exam.Property, "考试"),
			Weeks:        fmt.Sprintf("第 %d 周", targetWeek),
			HoursType:    "考试",
			Category:     "exam",
			CustomTime:   customTime,
			Note:         exam.Time,
		})
	}
	return out
}

func lookupCourseCredit(courses []model.CurrentCourse, cell model.TimetableCell) (float64, bool) {
	if len(courses) == 0 {
		return 0, false
	}
	name := strings.TrimSpace(cell.CourseName)
	seq := strings.TrimSpace(cell.CourseSeq)
	id := strings.TrimSpace(cell.CourseID)

	byKey := map[float64]bool{}
	byID := map[float64]bool{}
	byName := map[float64]bool{}
	for _, c := range courses {
		if c.Credit <= 0 {
			continue
		}
		cn := strings.TrimSpace(c.CourseName)
		cs := strings.TrimSpace(c.CourseSeq)
		cid := strings.TrimSpace(c.CourseID)
		if cn == name && cs == seq {
			byKey[c.Credit] = true
		}
		if id != "" && cid == id {
			byID[c.Credit] = true
		}
		if cn == name {
			byName[c.Credit] = true
		}
	}
	if len(byKey) == 1 {
		for k := range byKey {
			return k, true
		}
	}
	if len(byID) == 1 {
		for k := range byID {
			return k, true
		}
	}
	if seq == "" && len(byName) == 1 {
		for k := range byName {
			return k, true
		}
	}
	return 0, false
}

func lookupCourseExamWay(courses []model.CurrentCourse, cell model.TimetableCell) string {
	if len(courses) == 0 {
		return ""
	}
	name := strings.TrimSpace(cell.CourseName)
	seq := strings.TrimSpace(cell.CourseSeq)
	id := strings.TrimSpace(cell.CourseID)

	byKey := map[string]bool{}
	byID := map[string]bool{}
	byName := map[string]bool{}
	for _, c := range courses {
		way := strings.TrimSpace(c.ExamWay)
		if way == "" {
			continue
		}
		cn := strings.TrimSpace(c.CourseName)
		cs := strings.TrimSpace(c.CourseSeq)
		cid := strings.TrimSpace(c.CourseID)
		if cn == name && cs == seq {
			byKey[way] = true
		}
		if id != "" && cid == id {
			byID[way] = true
		}
		if cn == name {
			byName[way] = true
		}
	}
	if len(byKey) == 1 {
		for k := range byKey {
			return k
		}
	}
	if len(byID) == 1 {
		for k := range byID {
			return k
		}
	}
	if seq == "" && len(byName) == 1 {
		for k := range byName {
			return k
		}
	}
	return ""
}

func detailRow(c *ui.Context, cs tokens.ColorScheme, label, value string) {
	ui.Row(c).FillWidth().Gap(12).AlignItems(ui.Start).Children(func() {
		ui.Box(c).Width(72).Shrink(0).Children(func() {
			md3e.TextWith(c, label, md3e.TextOptions{
				Role:  tokens.LabelMedium,
				Color: cs.OnSurfaceVariant,
			})
		})
		ui.Box(c).Grow(1).MinWidth(0).Children(func() {
			md3e.TextWith(c, value, md3e.TextOptions{
				Role:  tokens.BodyMedium,
				Color: cs.OnSurface,
			})
		})
	})
}

func detailIcon(c *ui.Context, icon md3e.IconDraw, color ui.Color) {
	ui.Box(c).Size(15, 15).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
		icon(p, r, color)
	})
}

// detailIconRow 渲染 Android 课程详情同款“图标 + 70 DIP 标签 + 值”行，不使用分割线。
func detailIconRow(c *ui.Context, cs tokens.ColorScheme, icon md3e.IconDraw, label, value string) {
	ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Start).Padding(7, 0, 7, 0).Children(func() {
		detailIcon(c, icon, cs.OnSurfaceVariant)
		ui.Box(c).Width(70).Shrink(0).Children(func() {
			md3e.TextWith(c, label, md3e.TextOptions{
				Role:  tokens.LabelMedium,
				Color: cs.OnSurfaceVariant,
			})
		})
		ui.Box(c).Grow(1).MinWidth(0).Children(func() {
			md3e.TextWith(c, nonEmptyText(value, "—"), md3e.TextOptions{
				Role:  tokens.BodyMedium,
				Color: cs.OnSurface,
			})
		})
	})
}

func timetableExtraBadge(cell model.TimetableCell) string {
	if cell.Category == "exam" {
		property := strings.TrimSpace(cell.Teacher)
		if property == "" || property == "考试" {
			return ""
		}
		return property
	}
	if cell.IsCustom || cell.IsRescheduled || cell.IsMovedOut || cell.IsCancelled {
		return ""
	}
	if cell.HoursType == "实验课" {
		return "实验课"
	}
	return ""
}

func timetableOriginSummary(s *app.State, cell model.TimetableCell) string {
	if !cell.IsRescheduled || cell.RescheduleID == "" {
		return ""
	}
	for _, record := range s.Snapshot.Reschedules() {
		if record.ID != cell.RescheduleID {
			continue
		}
		source := record.SourceMatch
		parts := make([]string, 0, 4)
		if source.OriginDay >= 1 && source.OriginDay <= len(query.WeekdayNames)-1 {
			parts = append(parts, app.WeekdayShort(s.Locale(), source.OriginDay))
		}
		if source.OriginCombineSection > 0 {
			parts = append(parts, s.T("desktop.tt.blockNum", "n", fmt.Sprintf("%d", source.OriginCombineSection)))
		}
		if source.OriginLocation != "" {
			parts = append(parts, "@"+source.OriginLocation)
		}
		if source.OriginTeacher != "" {
			parts = append(parts, source.OriginTeacher)
		}
		return strings.Join(parts, " · ")
	}
	return ""
}

func nonEmptyText(v, fallback string) string {
	if strings.TrimSpace(v) == "" {
		return fallback
	}
	return strings.TrimSpace(v)
}
