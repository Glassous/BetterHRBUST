package ui

import (
	"fmt"
	"strconv"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func pageTitle(c *ui.Context, title string) {
	md3e.HeadlineText(c, title, md3e.TextOptions{
		Role:       tokens.HeadlineMedium,
		Emphasized: true,
		Color:      md3e.CurrentTheme(c).Colors.OnBackground,
	})
}

func selectIndex(c *ui.Context, key, label string, value *int, labels []string, disabled bool, changed func(int)) ui.Element {
	choices := make([]md3e.SelectChoice[int], len(labels))
	for i, title := range labels {
		choices[i] = md3e.SelectChoice[int]{Value: i, Label: title}
	}
	return md3e.Select(c.Key(key), value, choices, md3e.SelectOptions[int]{
		Label: label, Variant: md3e.TextFieldOutlined, Disabled: disabled || len(labels) == 0, OnChanged: changed,
	}).MinWidth(130)
}

func selectNumber(c *ui.Context, key, label string, value *int, first, last int, disabled bool) ui.Element {
	options := make([]md3e.SelectChoice[int], 0, max(0, last-first+1))
	for n := first; n <= last; n++ {
		options = append(options, md3e.SelectChoice[int]{Value: n, Label: strconv.Itoa(n)})
	}
	return md3e.Select(c.Key(key), value, options, md3e.SelectOptions[int]{
		Label: label, Variant: md3e.TextFieldOutlined, Disabled: disabled,
	}).MinWidth(105)
}

func loadStatus[T any](c *ui.Context, key, loading string, state *app.LoadState[T]) {
	cs := md3e.CurrentTheme(c).Colors
	if state.Busy {
		ui.Column(c.Key(key + "-busy")).FillWidth().Gap(6).Children(func() {
			md3e.LinearWavyProgress(c.Key(key), -1, md3e.ProgressOptions{Label: loading})
			md3e.LabelText(c, loading, md3e.TextOptions{Color: cs.OnSurfaceVariant})
		})
	}
	if state.Error != "" {
		theme.FeedbackBanner(c, key+"-err", theme.StatusDanger, "请求未完成", state.Error)
	}
	if state.Stale && !state.Busy {
		theme.FeedbackBanner(c, key+"-stale", theme.StatusWarning, "离线缓存", "当前展示的是上次成功加载的数据，点击刷新即可更新。")
	}
}

func campusLoginRequired(c *ui.Context, s *app.State, key string) bool {
	if s.Snapshot.LoggedIn() && !s.Snapshot.SessionExpired() {
		return false
	}
	if !s.QuickLoginPrompted {
		s.OpenQuickLogin()
	}
	theme.EmptyStateCard(
		c,
		key+"-card",
		symbols.Lock.Draw,
		"未登录教务系统",
		"此功能需要有效的哈尔滨理工大学教务在线登录会话，登录后即可实时查询或提交。",
		"立即登录",
		func() { s.OpenQuickLogin() },
	)
	buildQuickLoginDialog(c, s)
	return true
}

// buildRoomOccupancyMap 将教室的占用记录展开为 day-section -> Occupancy，便于区分课程/考试/其它类型。
func buildRoomOccupancyMap(occupancy []academic.ClassroomOccupancy) map[string]academic.ClassroomOccupancy {
	out := make(map[string]academic.ClassroomOccupancy, len(occupancy)*2)
	for _, item := range occupancy {
		if item.Day < 1 || item.Start < 1 {
			continue
		}
		span := item.Span
		if span < 1 {
			span = 1
		}
		for offset := 0; offset < span; offset++ {
			out[academic.OccupancyKey(item.Day, item.Start+offset)] = item
		}
	}
	return out
}

func occupancyLegendSwatch(c *ui.Context, label, occType string, dark bool) {
	pal := theme.ClassroomOccupancyColors(occType, dark)
	cs := md3e.CurrentTheme(c).Colors
	ui.Row(c).Gap(5).AlignItems(ui.Center).Shrink(0).Children(func() {
		ui.Box(c).Size(10, 10).Radius(3).Background(pal.Container).Border(1, pal.Accent.Alpha(0.65)).Shrink(0)
		md3e.LabelText(c, label, md3e.TextOptions{
			Role:  tokens.LabelSmall,
			Color: cs.OnSurfaceVariant,
		})
	})
}

func buildClassroomsView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	colors := th.Colors
	cs := &s.Classroom

	pageContainer(c, &s.ClassroomScroll, func() {
		theme.SectionHeader(c, "空教室查询", "按校区、教学楼、教学周与连堂节数实时查看教室时间占用矩阵")
		if !s.Snapshot.LoggedIn() || s.Snapshot.SessionExpired() {
			if !cs.QuickLoginPrompted {
				s.OpenClassroomQuickLogin()
			}
			theme.EmptyStateCard(c, "classrooms-login", symbols.Lock.Draw, "未登录教务系统", "查询教学区、教学楼与实时空教室占用需要先登录教务在线。", "立即登录", func() {
				s.OpenClassroomQuickLogin()
			})
			buildClassroomQuickLoginDialog(c, s)
			return
		}

		// 准备选项
		var areas, buildingNames, weeks []string
		var buildings []campus.NamedOption
		currentBuildingID := ""
		currentBuildingName := ""
		currentWeekNum := 0
		if cs.Options.Ready {
			options := cs.Options.Value
			buildings = cs.Buildings.Value.Buildings
			areas = make([]string, len(options.Areas))
			for i, area := range options.Areas {
				areas[i] = area.Name
			}
			buildingNames = make([]string, len(buildings))
			for i, b := range buildings {
				buildingNames[i] = b.Name
			}
			weeks = make([]string, len(options.Weeks))
			for i, w := range options.Weeks {
				weeks[i] = fmt.Sprintf("第 %d 周", w.ID)
			}
			if cs.Building >= 0 && cs.Building < len(buildings) {
				currentBuildingID = buildings[cs.Building].ID
				currentBuildingName = buildings[cs.Building].Name
			}
			if cs.Week >= 0 && cs.Week < len(options.Weeks) {
				currentWeekNum = options.Weeks[cs.Week].ID
			}
		}
		isDefaultBuilding := currentBuildingID != "" && currentBuildingID == cs.Preferred

		// 计算当前筛选汇总（如已加载整周数据）
		week := cs.Schedule.Value
		known := make(map[int]bool, len(week.Days))
		for _, day := range week.Days {
			known[day.Day] = true
		}

		var summaries []academic.ClassroomRoomSummary
		allDayFreeCount := 0
		freeRoomCount := 0
		if cs.Schedule.Ready {
			opts := academic.ClassroomScheduleOptions{MinSpan: cs.MinSpan}
			if cs.Day != 0 {
				for _, result := range week.Days {
					if result.Day == cs.Day {
						summaries = academic.SummarizeDayClassrooms(result.Rooms, cs.Day, opts)
						break
					}
				}
			} else {
				summaries = academic.SummarizeClassrooms(week.Rooms, opts)
				if len(week.FailedDays) != 0 {
					for i := range summaries {
						room := &summaries[i]
						room.FreeSlotLabels = room.FreeSlotLabels[:0]
						room.FreeSpan = 0
						for _, slot := range room.FreeSlots {
							if known[slot.Day] {
								room.FreeSpan += slot.Span
								room.FreeSlotLabels = append(room.FreeSlotLabels, academic.FormatFreeSlot(slot))
							}
						}
					}
				}
			}
			summaries = academic.SortClassroomsByFreeTime(summaries)
			for _, room := range summaries {
				if room.FreeSpan > 0 {
					freeRoomCount++
				}
				if room.OccupiedCount == 0 && (cs.Day == 0 || known[cs.Day]) {
					allDayFreeCount++
				}
			}
		}

		// 1. 顶部统一筛选 TonalSurfaceCard
		guideArea := theme.TonalSurfaceCard(c.Key("classroom-filter-card"), func() {
			ui.Column(c).FillWidth().Gap(14).Children(func() {
				if cs.Options.Ready {
					ui.Row(c).FillWidth().Gap(10).Wrap().AlignItems(ui.Center).Children(func() {
						selectIndex(c, "classroom-area", "教学区", &cs.Area, areas, cs.Options.Busy, s.FetchClassroomBuildings)

						ui.Row(c).Gap(6).AlignItems(ui.Center).Children(func() {
							selectIndex(c, "classroom-building", "教学楼", &cs.Building, buildingNames, !cs.Buildings.Ready, func(int) { s.FetchClassroomWeek() })
							starIcon := symbols.StarBorder.Draw
							starVariant := md3e.IconButtonTonal
							if isDefaultBuilding {
								starIcon = symbols.Star.Draw
								starVariant = md3e.IconButtonFilled
							}
							if md3e.IconButton(c.Key("classroom-default"), "设为默认教学楼", starIcon, md3e.IconButtonOptions{
								Variant:  starVariant,
								Size:     tokens.SizeS,
								Disabled: !cs.Buildings.Ready || len(buildings) == 0,
							}).Clicked() {
								s.SaveClassroomBuilding()
							}
						})

						selectIndex(c, "classroom-week", "教学周", &cs.Week, weeks, !cs.Buildings.Ready, func(int) { s.FetchClassroomWeek() })
						selectIndex(c, "classroom-day", "日期范围", &cs.Day, []string{"整周", "周一", "周二", "周三", "周四", "周五", "周六", "周日"}, !cs.Schedule.Ready, nil)
						selectNumber(c, "classroom-span", "最少连堂节数", &cs.MinSpan, 1, 12, !cs.Schedule.Ready)
					})
				}

				// 操作按钮组：查询 / 今天 / 加载校区和教学楼
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
					ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
						if md3e.Button(c.Key("classroom-query-btn"), "查询", md3e.ButtonOptions{
							Variant:     md3e.ButtonFilled,
							Size:        tokens.SizeS,
							LeadingIcon: symbols.Search.Draw,
							Disabled:    cs.Options.Busy || cs.Buildings.Busy || cs.Schedule.Busy,
						}).Clicked() {
							if !cs.Options.Ready {
								s.FetchClassroomOptions()
							} else {
								s.FetchClassroomWeek()
							}
						}
						if md3e.Button(c.Key("classroom-today-btn"), "今天", md3e.ButtonOptions{
							Variant:     md3e.ButtonOutlined,
							Size:        tokens.SizeS,
							LeadingIcon: symbols.Schedule.Draw,
							Disabled:    !cs.Options.Ready || cs.Schedule.Busy,
						}).Clicked() {
							if curW, ok := academic.TeachingWeekOn(s.Clock.Today); ok {
								for i, opt := range cs.Options.Value.Weeks {
									if opt.ID == curW {
										cs.Week = i
										break
									}
								}
							}
							cs.Day = s.Clock.Today.Weekday()
							s.FetchClassroomWeek()
						}
						if md3e.Button(c.Key("classrooms-load"), "加载校区和教学楼", md3e.ButtonOptions{
							Variant:     md3e.ButtonTonal,
							Size:        tokens.SizeS,
							LeadingIcon: symbols.Refresh.Draw,
							Disabled:    cs.Options.Busy,
						}).Clicked() {
							s.FetchClassroomOptions()
						}
					})

					if cs.Options.Ready {
						if md3e.Button(c.Key("classroom-refresh"), "整周加载", md3e.ButtonOptions{
							Variant:     md3e.ButtonOutlined,
							Size:        tokens.SizeS,
							LeadingIcon: symbols.CalendarToday.Draw,
							Disabled:    cs.Schedule.Busy || !cs.Buildings.Ready || len(buildings) == 0,
						}).Clicked() {
							cs.Day = 0
							s.FetchClassroomWeek()
						}
					}
				})

				// 底部状态条：楼栋 / 周次 / 星期徽章 + 汇总计数
				ui.Box(c).FillWidth().Height(1).Background(colors.OutlineVariant.Alpha(0.5))
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
					ui.Row(c).Gap(6).AlignItems(ui.Center).Wrap().Children(func() {
						if currentBuildingName != "" {
							theme.MetricPill(c, currentBuildingName, theme.MetricPillOptions{
								ContainerColor: colors.PrimaryContainer,
								ContentColor:   colors.OnPrimaryContainer,
								Radius:         theme.RadiusBentoTag,
							})
							if isDefaultBuilding {
								theme.StatusPill(c, "默认楼", theme.StatusWarning, theme.StatusPillOptions{
									Icon:   symbols.Star.Draw,
									Radius: theme.RadiusBentoTag,
								})
							}
						}
						if currentWeekNum > 0 {
							theme.MetricPill(c, fmt.Sprintf("第 %d 周", currentWeekNum), theme.MetricPillOptions{
								ContainerColor: colors.SecondaryContainer,
								ContentColor:   colors.OnSecondaryContainer,
								Radius:         theme.RadiusBentoTag,
								TabularNums:    true,
							})
						}
						dayText := "整周"
						if cs.Day >= 1 && cs.Day <= 7 {
							dayText = query.WeekdayNames[cs.Day]
						}
						theme.MetricPill(c, dayText, theme.MetricPillOptions{
							ContainerColor: colors.SurfaceContainerHigh,
							ContentColor:   colors.OnSurfaceVariant,
							Radius:         theme.RadiusBentoTag,
						})
					})

					if cs.Schedule.Ready {
						md3e.LabelText(c, fmt.Sprintf("共 %d 间 · 整日无课 %d · 可自习 %d", len(summaries), allDayFreeCount, freeRoomCount), md3e.TextOptions{
							Role:        tokens.LabelMedium,
							Emphasized:  true,
							Color:       colors.OnSurfaceVariant,
							TabularNums: true,
						})
					} else {
						md3e.LabelText(c, "数据来自教务「教室时间占用」实时排课", md3e.TextOptions{
							Role:  tokens.LabelSmall,
							Color: colors.OnSurfaceVariant,
						})
					}
				})
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 20,
			Radius:  theme.RadiusCard,
		})
		guideAnchor(c, s, "room", guideArea)

		loadStatus(c, "classroom-options-progress", "正在加载校区选项", &cs.Options)
		loadStatus(c, "classroom-buildings-progress", "正在加载教学楼列表", &cs.Buildings)
		loadStatus(c, "classroom-week-progress", "正在查询整周教室占用", &cs.Schedule)

		if !cs.Schedule.Ready {
			if !cs.Options.Busy && !cs.Buildings.Busy && !cs.Schedule.Busy {
				theme.EmptyStateCard(
					c,
					"classroom-init-empty",
					symbols.Explore.Draw,
					"选择教学区与教学楼查询空闲教室",
					"点击「查询」或「加载校区和教学楼」即可拉取当前教学楼的 12 小节实时排课占用矩阵。",
					"立即查询",
					func() {
						if !cs.Options.Ready {
							s.FetchClassroomOptions()
						} else {
							s.FetchClassroomWeek()
						}
					},
				)
			}
			return
		}

		if len(week.FailedDays) > 0 {
			var failed []string
			for _, day := range week.FailedDays {
				failed = append(failed, query.WeekdayNames[day])
			}
			theme.FeedbackBanner(c, "classroom-failed-days", theme.StatusWarning, "部分日期未返回数据", "未查到 "+strings.Join(failed, "、")+" 的占用数据，对应格子标记为未查。")
		}

		if cs.Day != 0 && !known[cs.Day] {
			theme.EmptyStateCard(c, "classroom-day-missing", symbols.Warning.Draw, "所选日期暂无占用数据", "教务系统未返回该日排课信息，请尝试切换其他日期或重新查询。", "", nil)
			return
		}

		// 2. 主区域：「教室 × 12 小节」可视化占用矩阵卡片
		// 确定矩阵视图参考日（单日选当天；整周默认优先选今天或首个已知日，点击整行弹出完整 7×12 矩阵）
		previewDay := cs.Day
		if previewDay == 0 {
			if known[s.Clock.Today.Weekday()] {
				previewDay = s.Clock.Today.Weekday()
			} else {
				for d := 1; d <= 7; d++ {
					if known[d] {
						previewDay = d
						break
					}
				}
			}
		}

		// 构建完整教室索引（供点击行打开 7×12 周弹窗）
		fullByID := make(map[string]academic.ClassroomRoom, len(week.Rooms))
		for _, full := range week.Rooms {
			fullByID[full.ID] = full
		}

		kw := strings.ToLower(strings.TrimSpace(cs.RoomQuery))
		filtered := make([]academic.ClassroomRoomSummary, 0, len(summaries))
		for _, room := range summaries {
			if cs.FreeOnly && room.FreeSpan == 0 {
				continue
			}
			if kw != "" && !strings.Contains(strings.ToLower(room.Name), kw) && !strings.Contains(strings.ToLower(room.RoomType), kw) {
				continue
			}
			filtered = append(filtered, room)
		}

		theme.TonalSurfaceCard(c.Key("classroom-matrix-card"), func() {
			ui.Column(c).FillWidth().Gap(12).Children(func() {
				// 矩阵头部：标题 + 图例 + 搜索 + 仅看有空教室
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
					ui.Column(c).Gap(4).Children(func() {
						matrixTitle := "教室占用矩阵"
						if cs.Day == 0 && previewDay > 0 {
							matrixTitle = fmt.Sprintf("教室占用矩阵（%s预览 · 点击行看整周 7×12）", query.WeekdayNames[previewDay])
						} else if cs.Day > 0 {
							matrixTitle = fmt.Sprintf("教室占用矩阵（%s · 1–12 节）", query.WeekdayNames[cs.Day])
						}
						md3e.TitleText(c, matrixTitle, md3e.TextOptions{
							Role:       tokens.TitleMedium,
							Emphasized: true,
						})
						ui.Row(c).Gap(10).AlignItems(ui.Center).Wrap().Children(func() {
							occupancyLegendSwatch(c, "课程", "course", th.Dark)
							occupancyLegendSwatch(c, "考试", "exam", th.Dark)
							occupancyLegendSwatch(c, "其它", "other", th.Dark)
							occupancyLegendSwatch(c, "空闲", "", th.Dark)
							occupancyLegendSwatch(c, "未查", "unknown", th.Dark)
						})
					})

					ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
						theme.TextInput(c, "classroom-room-search", &cs.RoomQuery, theme.TextInputOptions{
							Placeholder: "搜索教室名称或类型…",
							LeadingIcon: symbols.Search.Draw,
						}).Width(210)
						md3e.FilterChip(c.Key("classroom-free-only"), &cs.FreeOnly, "仅看有空教室")
					})
				})

				if len(filtered) == 0 {
					emptyHint(c, colors, "没有符合当前筛选条件的教室")
					return
				}

				// 12 小节表头（第 1-4 节 | 午休留白 | 第 5-8 节 | 晚间留白 | 第 9-12 节）
				ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(8).Padding(4, 10, 4, 10).Children(func() {
					ui.Box(c).Width(156).Shrink(0).Children(func() {
						md3e.LabelText(c, "教室 / 座位", md3e.TextOptions{
							Role:       tokens.LabelSmall,
							Emphasized: true,
							Color:      colors.OnSurfaceVariant,
						})
					})
					ui.Row(c).Grow(1).MinWidth(0).Gap(4).AlignItems(ui.Center).Children(func() {
						for sec := 1; sec <= 12; sec++ {
							if sec == 5 || sec == 9 {
								ui.Box(c).Width(8).Shrink(0)
							}
							ui.Box(c).Grow(1).MinWidth(0).AlignItems(ui.Center).Justify(ui.Center).Children(func() {
								md3e.LabelText(c, strconv.Itoa(sec), md3e.TextOptions{
									Role:        tokens.LabelSmall,
									Emphasized:  true,
									Color:       colors.OnSurfaceVariant,
									TabularNums: true,
								})
							})
						}
					})
					ui.Box(c).Width(74).Shrink(0).AlignItems(ui.End).Children(func() {
						md3e.LabelText(c, "连堂空闲", md3e.TextOptions{
							Role:       tokens.LabelSmall,
							Emphasized: true,
							Color:      colors.OnSurfaceVariant,
						})
					})
				})

				// 虚拟化列表：长列表仅构建可视区域内的教室行，避免卡顿
				listHeight := float32(len(filtered)) * 80
				if listHeight < 80 {
					listHeight = 80
				}
				if listHeight > 560 {
					listHeight = 560
				}
				md3e.VirtualList(c.Key("classroom-virtual-list"), len(filtered), func(r ui.ListRow) {
					roomCopy := filtered[r.Index]
					fullRoom := roomCopy.ClassroomRoom
					if found, ok := fullByID[roomCopy.ID]; ok {
						fullRoom = found
					}
					occMap := buildRoomOccupancyMap(fullRoom.Occupancy)

					ui.Column(c).FillWidth().Padding(8, 12, 8, 12).Gap(4).Children(func() {
						ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(8).Children(func() {
							ui.Column(c).Width(156).Shrink(0).MinWidth(0).Gap(2).Children(func() {
								md3e.TitleText(c, roomCopy.Name, md3e.TextOptions{
									Role:       tokens.TitleSmall,
									Emphasized: true,
									Color:      colors.OnSurface,
									MaxLines:   1,
								})
								meta := fmt.Sprintf("%d 座", roomCopy.Seats)
								if roomCopy.RoomType != "" {
									meta = roomCopy.RoomType + " · " + meta
								}
								md3e.LabelText(c, meta, md3e.TextOptions{
									Role:        tokens.LabelSmall,
									Color:       colors.OnSurfaceVariant,
									TabularNums: true,
									MaxLines:    1,
								})
							})

							// 12 个彩色圆角小格子
							ui.Row(c).Grow(1).MinWidth(0).Gap(4).AlignItems(ui.Center).Children(func() {
								for sec := 1; sec <= 12; sec++ {
									if sec == 5 || sec == 9 {
										ui.Box(c).Width(8).Shrink(0)
									}
									cellType := ""
									if previewDay <= 0 || !known[previewDay] {
										cellType = "unknown"
									} else if occ, busy := occMap[academic.OccupancyKey(previewDay, sec)]; busy {
										cellType = nonEmptyText(occ.Type, "occupied")
									}
									pal := theme.ClassroomOccupancyColors(cellType, th.Dark)
									ui.Box(c).
										Grow(1).
										MinWidth(0).
										Height(24).
										Radius(6).
										Background(pal.Container).
										Border(1, pal.Accent.Alpha(0.35)).
										AlignItems(ui.Center).
										Justify(ui.Center).
										Children(func() {
											if cellType != "" && cellType != "unknown" {
												ui.Box(c).Size(6, 6).Radius(3).Background(pal.Accent)
											}
										})
								}
							})

							// 右侧空闲小节徽章
							ui.Box(c).Width(74).Shrink(0).AlignItems(ui.End).Children(func() {
								tone := theme.StatusNeutral
								label := "无连堂"
								if roomCopy.FreeSpan > 0 {
									tone = theme.StatusSuccess
									label = fmt.Sprintf("%d 节空", roomCopy.FreeSpan)
								}
								theme.StatusPill(c, label, tone, theme.StatusPillOptions{
									Radius:      theme.RadiusBentoTag,
									TabularNums: true,
								})
							})
						})

						if len(roomCopy.FreeSlotLabels) > 0 {
							md3e.LabelText(c, "可自习时段："+strings.Join(roomCopy.FreeSlotLabels, " · "), md3e.TextOptions{
								Role:        tokens.LabelSmall,
								Color:       colors.OnSurfaceVariant,
								TabularNums: true,
								MaxLines:    1,
							})
						}
					})
				}, md3e.VirtualListOptions{
					State:     &cs.ListState,
					Segmented: true,
					RowHeight: 74,
					Gap:       6,
					Label:     "空教室列表",
					ItemKey: func(idx int) any {
						return filtered[idx].ID
					},
					OnClick: func(idx int) {
						roomCopy := filtered[idx]
						fullRoom := roomCopy.ClassroomRoom
						if found, ok := fullByID[roomCopy.ID]; ok {
							fullRoom = found
						}
						cs.DetailOpen = true
						cs.Selected = fullRoom
						cs.DetailTab = 0
						cs.DetailSingle = false
					},
				}).FillWidth().Height(listHeight)
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 18,
			Radius:  theme.RadiusCard,
		})

		buildClassroomGrid(c, cs, known)
		buildClassroomQuickLoginDialog(c, s)
	})
}

func buildClassroomQuickLoginDialog(c *ui.Context, s *app.State) {
	buildQuickLoginDialog(c, s)
}

func buildQuickLoginDialog(c *ui.Context, s *app.State) {
	if s.Classroom.QuickLoginOpen && !s.QuickLoginOpen {
		s.QuickLoginOpen = true
	}
	if !s.QuickLoginOpen {
		return
	}
	th := md3e.CurrentTheme(c)
	colors := th.Colors

	theme.AlertDialog(c.Key("classroom-quick-login-dialog"), &s.QuickLoginOpen, md3e.AlertDialogOptions{
		Headline:       "登录教务在线",
		SupportingText: "当前未登录或会话已过期，请登录后继续查询或提交。",
		DismissOnScrim: true,
		Width:          440,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(12).Children(func() {
				if s.Login.Error != "" {
					theme.FeedbackBanner(c, "classroom-login-err", theme.StatusDanger, "登录失败", s.Login.Error)
				}
				if s.Login.Submitting && s.Login.StatusText != "" {
					theme.FeedbackBanner(c, "classroom-login-status", theme.StatusInfo, "正在登录", s.Login.StatusText)
				}
				theme.TextInput(c, "classroom-login-user", &s.Login.Username, theme.TextInputOptions{
					Label:       "学号",
					Placeholder: "请输入教务在线学号",
					LeadingIcon: symbols.Person.Draw,
					Disabled:    s.Login.Submitting,
				})
				theme.TextInput(c, "classroom-login-pass", &s.Login.Password, theme.TextInputOptions{
					Label:       "密码",
					Placeholder: "请输入教务在线密码",
					LeadingIcon: symbols.Lock.Draw,
					Password:    true,
					Disabled:    s.Login.Submitting,
				})
				ui.Row(c).FillWidth().Gap(10).AlignItems(ui.End).Children(func() {
					theme.TextInput(c, "classroom-login-captcha", &s.Login.Captcha, theme.TextInputOptions{
						Label:       "验证码",
						Placeholder: "右侧图片字符",
						LeadingIcon: symbols.VerifiedUser.Draw,
						Disabled:    s.Login.Submitting,
						OnSubmitted: func(string) {
							s.SubmitLogin()
						},
					}).Grow(1)

					capBox := ui.Box(c.Key("classroom-login-cap-box")).
						Size(112, 44).
						Shrink(0).
						Radius(12).
						Background(colors.SurfaceContainerHigh).
						Border(1, colors.OutlineVariant).
						Justify(ui.Center).
						AlignItems(ui.Center).
						Label("点击刷新验证码")
					capBox.Children(func() {
						if s.Login.CaptchaLoading {
							md3e.LabelText(c, "加载中…", md3e.TextOptions{Role: tokens.LabelSmall, Color: colors.OnSurfaceVariant})
						} else if s.Login.CaptchaBitmap != nil {
							ui.Image(c.Key("classroom-login-cap-img"), s.Login.CaptchaBitmap).Size(104, 38)
						} else {
							md3e.LabelText(c, "点击获取", md3e.TextOptions{Role: tokens.LabelSmall, Color: colors.OnSurfaceVariant})
						}
					})
					if capBox.Clicked() && !s.Login.Submitting {
						s.RefreshCaptcha()
					}
				})
				if s.CanUseAI() {
					ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
						aiLabel := "AI 自动识码"
						if s.Login.SolvingCaptcha {
							aiLabel = "AI 识码中…"
						}
						if md3e.Button(c.Key("classroom-login-ai-cap"), aiLabel, md3e.ButtonOptions{
							Variant:     md3e.ButtonTonal,
							Size:        tokens.SizeXS,
							LeadingIcon: symbols.AutoAwesome.Draw,
							Disabled:    s.Login.SolvingCaptcha || len(s.Login.CaptchaBytes) == 0 || s.Login.Submitting,
						}).Clicked() {
							s.SolveLoginCaptcha()
						}
						if s.Config.LLM.AutoFillCaptcha {
							md3e.LabelText(c, "已开启刷新后自动识码", md3e.TextOptions{
								Role:  tokens.LabelSmall,
								Color: colors.OnSurfaceVariant,
							})
						}
					})
				}
			})
		},
		Dismiss: &md3e.DialogAction{
			Label: "取消",
		},
		Confirm: &md3e.DialogAction{
			Label: "登录",
			OnClick: func() {
				s.SubmitLogin()
			},
		},
	})
	s.Classroom.QuickLoginOpen = s.QuickLoginOpen
}

// Keep the detail's single-period preview local. Project each observed day's
// own room through the same summary as the main list; a missing day is not free.
func classroomSlotDayLines(state *app.ClassroomState, minimum int) (int, int, []string) {
	var lines []string
	total, confirmed := 0, 0
	for day := 1; day <= academic.ClassroomDayCount; day++ {
		if state.Day != 0 && state.Day != day {
			continue
		}
		for _, result := range state.Schedule.Value.Days {
			if result.Day != day {
				continue
			}
			for _, room := range result.Rooms {
				if state.Selected.ID != "" {
					if room.ID != state.Selected.ID {
						continue
					}
				} else if room.Name != state.Selected.Name {
					continue
				}
				confirmed++
				summary := academic.SummarizeDayClassrooms([]academic.ClassroomRoom{room}, day, academic.ClassroomScheduleOptions{MinSpan: minimum})[0]
				periods := make([]string, 0, len(summary.FreeSlots))
				for _, slot := range summary.FreeSlots {
					if slot.Start == slot.End {
						periods = append(periods, fmt.Sprintf("%d 节", slot.Start))
					} else {
						periods = append(periods, fmt.Sprintf("%d–%d 节", slot.Start, slot.End))
					}
				}
				if len(periods) > 0 {
					total += len(periods)
					lines = append(lines, query.WeekdayNames[day]+" "+strings.Join(periods, " · "))
				}
				break
			}
			break
		}
	}
	return total, confirmed, lines
}

func buildClassroomGrid(c *ui.Context, state *app.ClassroomState, known map[int]bool) {
	th := md3e.CurrentTheme(c)
	colors := th.Colors
	occMap := buildRoomOccupancyMap(state.Selected.Occupancy)

	subtitle := fmt.Sprintf("%d 个座位", state.Selected.Seats)
	if state.Selected.RoomType != "" {
		subtitle = state.Selected.RoomType + " · " + subtitle
	}

	theme.AlertDialog(c.Key("room-grid"), &state.DetailOpen, md3e.AlertDialogOptions{
		Headline:       state.Selected.Name + " · 整周占用",
		SupportingText: subtitle,
		DismissOnScrim: true,
		Width:          660,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				theme.GlassSegmentedTabs(c.Key("room-detail-tabs"), []md3e.TabItem{
					{Key: "matrix", Label: "占用矩阵"},
					{Key: "slots", Label: "空闲时段"},
				}, md3e.PillTabsOptions{Selected: &state.DetailTab, Label: "教室详情视图"})
				if state.DetailTab == 1 {
					minimum := state.MinSpan
					if state.DetailSingle || minimum < 1 {
						minimum = 1
					}
					total, confirmed, days := classroomSlotDayLines(state, minimum)
					if confirmed == 0 {
						md3e.LabelText(c, "这间教室在所选日期还没有可确认的占用记录", md3e.TextOptions{Role: tokens.BodyMedium, Color: colors.OnSurfaceVariant})
						return
					}
					if state.Day == 0 && confirmed < academic.ClassroomDayCount {
						md3e.LabelText(c, fmt.Sprintf("仅统计有记录的 %d 天，其他日期未查", confirmed), md3e.TextOptions{Role: tokens.BodySmall, Color: colors.OnSurfaceVariant})
					}
					md3e.LabelText(c, fmt.Sprintf("连续至少 %d 节 · %d 段", minimum, total), md3e.TextOptions{
						Role: tokens.TitleSmall, Color: colors.OnSurface,
					})
					if total == 0 {
						md3e.LabelText(c, "所查时段没有符合条件的空档", md3e.TextOptions{Role: tokens.BodyMedium, Color: colors.OnSurfaceVariant})
						if minimum > 1 {
							if md3e.Button(c.Key("room-detail-single"), "查看单节空档", md3e.ButtonOptions{
								Variant: md3e.ButtonTonal,
							}).Clicked() {
								state.DetailSingle = true
							}
						}
					} else {
						for _, day := range days {
							md3e.LabelText(c, day, md3e.TextOptions{Role: tokens.BodyMedium, Color: colors.OnSurface})
						}
					}
					return
				}

				// 图例
				ui.Row(c).FillWidth().Gap(12).AlignItems(ui.Center).Wrap().Children(func() {
					occupancyLegendSwatch(c, "课程", "course", th.Dark)
					occupancyLegendSwatch(c, "考试", "exam", th.Dark)
					occupancyLegendSwatch(c, "其它", "other", th.Dark)
					occupancyLegendSwatch(c, "空闲", "", th.Dark)
					occupancyLegendSwatch(c, "未查", "unknown", th.Dark)
				})

				// 表头：1..12 小节
				ui.Row(c).FillWidth().Gap(4).AlignItems(ui.Center).Children(func() {
					ui.Box(c).Width(42).Shrink(0)
					for sec := 1; sec <= 12; sec++ {
						if sec == 5 || sec == 9 {
							ui.Box(c).Width(8).Shrink(0)
						}
						ui.Box(c).Grow(1).MinWidth(0).AlignItems(ui.Center).Justify(ui.Center).Children(func() {
							md3e.LabelText(c, strconv.Itoa(sec), md3e.TextOptions{
								Role:        tokens.LabelSmall,
								Emphasized:  true,
								Color:       colors.OnSurfaceVariant,
								TabularNums: true,
							})
						})
					}
				})

				// 7 天 × 12 小节彩色圆角矩阵
				for day := 1; day <= 7; day++ {
					ui.Row(c.Key(fmt.Sprintf("room-grid-day-%d", day))).FillWidth().Gap(4).AlignItems(ui.Center).Children(func() {
						ui.Box(c).Width(42).Shrink(0).Children(func() {
							md3e.LabelText(c, query.WeekdayNames[day], md3e.TextOptions{
								Role:       tokens.LabelSmall,
								Emphasized: true,
								Color:      colors.OnSurface,
							})
						})
						for sec := 1; sec <= 12; sec++ {
							if sec == 5 || sec == 9 {
								ui.Box(c).Width(8).Shrink(0)
							}
							cellType := ""
							if !known[day] {
								cellType = "unknown"
							} else if occ, busy := occMap[academic.OccupancyKey(day, sec)]; busy {
								cellType = nonEmptyText(occ.Type, "occupied")
							}
							pal := theme.ClassroomOccupancyColors(cellType, th.Dark)
							ui.Box(c).
								Grow(1).
								MinWidth(0).
								Height(24).
								Radius(6).
								Background(pal.Container).
								Border(1, pal.Accent.Alpha(0.38)).
								AlignItems(ui.Center).
								Justify(ui.Center).
								Children(func() {
									if cellType != "" && cellType != "unknown" {
										ui.Box(c).Size(6, 6).Radius(3).Background(pal.Accent)
									}
								})
						}
					})
				}
			})
		},
		Confirm: &md3e.DialogAction{Label: "关闭"},
	})
}

func buildEvaluationView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	colors := th.Colors
	e := &s.Evaluation

	pageContainer(c, &s.EvaluationScroll, func() {
		theme.SectionHeader(c, "教学评教", "按你设置的选项和评语处理所选课程，逐门核对学校返回的完成状态")
		if campusLoginRequired(c, s, "evaluations-login") {
			return
		}

		// 统计待评/已评数量
		var pendingTasks, completedTasks []campus.EvaluationTask
		canQuickEvaluate := false
		if e.Tasks.Ready {
			for _, task := range e.Tasks.Value {
				if task.Pending {
					pendingTasks = append(pendingTasks, task)
					canQuickEvaluate = canQuickEvaluate || task.URL != ""
				} else if task.Completed {
					completedTasks = append(completedTasks, task)
				}
			}
		}
		selectedTasks := s.SelectedEvaluations()

		// 1. 顶部引导操作卡 + 状态反馈横幅
		guideArea := theme.TonalSurfaceCard(c.Key("eval-control-card"), func() {
			ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
					ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
						if md3e.Button(c.Key("eval-refresh"), "刷新评教任务", md3e.ButtonOptions{
							Variant:     md3e.ButtonTonal,
							Size:        tokens.SizeS,
							LeadingIcon: symbols.Refresh.Draw,
							Disabled:    e.Tasks.Busy || e.Form.Busy || e.Submission.Busy,
						}).Clicked() {
							s.FetchEvaluations()
						}
						if len(pendingTasks) > 0 && !e.ShowCompleted {
							if md3e.Button(c.Key("eval-quick"), "一键评教", md3e.ButtonOptions{
								Variant:  md3e.ButtonFilled,
								Size:     tokens.SizeS,
								Disabled: !canQuickEvaluate || e.Tasks.Busy || e.Form.Busy || e.Submission.Busy,
							}).Clicked() {
								s.PrepareQuickEvaluations()
							}
							allSelected := len(selectedTasks) == len(pendingTasks)
							selLabel := "全选待评"
							if allSelected {
								selLabel = "取消全选"
							}
							if md3e.Button(c.Key("eval-select-all"), selLabel, md3e.ButtonOptions{
								Variant:  md3e.ButtonOutlined,
								Size:     tokens.SizeS,
								Disabled: e.Form.Busy || e.Submission.Busy,
							}).Clicked() {
								if e.Selected == nil {
									e.Selected = make(map[string]bool)
								}
								for _, t := range pendingTasks {
									e.Selected[t.Key] = !allSelected
								}
							}
						}
						if e.Submission.Busy && !e.StopRequested.Load() {
							if md3e.Button(c.Key("eval-stop"), "处理完当前课程后停止", md3e.ButtonOptions{
								Variant:  md3e.ButtonText,
								Size:     tokens.SizeS,
								Disabled: e.StopRequested.Load(),
							}).Clicked() {
								s.StopEvaluations()
							}
						}
					})

					if e.Tasks.Ready {
						ui.Row(c).Gap(6).AlignItems(ui.Center).Children(func() {
							theme.StatusPill(c, fmt.Sprintf("待评 %d", len(pendingTasks)), theme.StatusWarning, theme.StatusPillOptions{TabularNums: true})
							theme.StatusPill(c, fmt.Sprintf("已评 %d", len(completedTasks)), theme.StatusSuccess, theme.StatusPillOptions{TabularNums: true})
						})
					}
				})

				loadStatus(c, "eval-tasks-state", "正在加载评教任务列表", &e.Tasks)
				loadStatus(c, "eval-form-state", "正在提取评教问卷", &e.Form)
				loadStatus(c, "eval-submitting", "正在逐门提交评教问卷", &e.Submission)

				if e.Progress != "" {
					tone := theme.StatusPrimary
					if strings.HasPrefix(e.Progress, "已完成") {
						tone = theme.StatusSuccess
					}
					theme.FeedbackBanner(c, "eval-progress-banner", tone, "提交状态", e.Progress)
				}
				if e.Message != "" {
					theme.FeedbackBanner(c, "eval-msg-banner", theme.StatusDanger, "提交前校验未通过", e.Message)
				}
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 18,
			Radius:  theme.RadiusCard,
		})
		guideAnchor(c, s, "evaluation", guideArea)

		// 2. SegmentedTabs 切换「待评课程 / 已评课程」（带计数）
		tabIdx := 0
		if e.ShowCompleted {
			tabIdx = 1
		}
		theme.GlassSegmentedTabs(c.Key("eval-mode-tabs"), []md3e.TabItem{
			{Key: "pending", Label: fmt.Sprintf("待评课程 (%d)", len(pendingTasks)), Icon: symbols.Pending.Draw},
			{Key: "completed", Label: fmt.Sprintf("已评课程 (%d)", len(completedTasks)), Icon: symbols.TaskAlt.Draw},
		}, md3e.PillTabsOptions{
			Selected: &tabIdx,
			Label:    "评教列表视图切换",
			Changed: func(i int) {
				e.ShowCompleted = i == 1
			},
		})

		// 3. 课程列表（待评 / 已评）
		if !e.Tasks.Ready && !e.Tasks.Busy {
			theme.EmptyStateCard(
				c,
				"eval-init-empty",
				symbols.Star.Draw,
				"尚未加载评教列表",
				"点击「刷新评教任务」从教务在线获取当前学期的教学评价课程。",
				"刷新评教任务",
				s.FetchEvaluations,
			)
		} else if e.Tasks.Ready {
			md3e.AnimatedContent(c.Key("eval-tab-content"), tabIdx, func() {
				if !e.ShowCompleted {
					if len(pendingTasks) == 0 {
						theme.EmptyStateCard(c, "eval-pending-empty", symbols.TaskAlt.Draw, "暂无待评课程", "当前没有需要提交的评教任务，或不在评教开放窗口期。", "", nil)
					} else {
						theme.TonalSurfaceCard(c.Key("eval-pending-list-card"), func() {
							ui.Column(c).FillWidth().Gap(10).Children(func() {
								ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
									md3e.TitleText(c, "待评课程队列", md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
									md3e.LabelText(c, fmt.Sprintf("已勾选 %d / %d 门", len(selectedTasks), len(pendingTasks)), md3e.TextOptions{
										Role:        tokens.LabelSmall,
										Color:       colors.OnSurfaceVariant,
										TabularNums: true,
									})
								})
								for _, task := range pendingTasks {
									taskCopy := task
									selected := e.Selected[taskCopy.Key]
									rowBg := colors.SurfaceContainerLow
									if selected {
										rowBg = colors.PrimaryContainer.Alpha(0.35)
									}
									ui.Row(c.Key("eval-"+taskCopy.Key)).
										FillWidth().
										MinWidth(0).
										Background(rowBg).
										Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
										Padding(10, 14, 10, 14).
										Gap(10).
										AlignItems(ui.Center).
										Children(func() {
											if md3e.Checkbox(c.Key("eval-check-"+taskCopy.Key), &selected, md3e.CheckboxOptions{
												Label:    "",
												Disabled: taskCopy.URL == "" || e.Form.Busy || e.Submission.Busy,
											}).Changed() {
												if e.Selected == nil {
													e.Selected = make(map[string]bool)
												}
												e.Selected[taskCopy.Key] = selected
											}
											ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
												md3e.TitleText(c, taskCopy.Course, md3e.TextOptions{
													Role:       tokens.TitleSmall,
													Emphasized: true,
													Color:      colors.OnSurface,
													MaxLines:   1,
												})
												md3e.LabelText(c, "任课教师："+nonEmptyText(taskCopy.Teacher, "未注明"), md3e.TextOptions{
													Role:     tokens.LabelSmall,
													Color:    colors.OnSurfaceVariant,
													MaxLines: 1,
												})
											})
											theme.StatusPill(c, nonEmptyText(taskCopy.Status, "未评价"), theme.StatusWarning, theme.StatusPillOptions{Radius: theme.RadiusBentoTag})
											if md3e.Button(c.Key("eval-form-"+taskCopy.Key), "加载问卷", md3e.ButtonOptions{
												Variant:  md3e.ButtonTonal,
												Size:     tokens.SizeXS,
												Disabled: taskCopy.URL == "" || e.Form.Busy || e.Submission.Busy,
											}).Clicked() {
												s.FetchEvaluationForm(taskCopy)
											}
										})
								}
							})
						}, theme.TonalSurfaceCardOptions{Padding: 16, Radius: theme.RadiusCard})
					}
				} else {
					if len(completedTasks) == 0 {
						theme.EmptyStateCard(c, "eval-completed-empty", symbols.Checklist.Draw, "暂无已评课程", "完成提交后的评教课程将归档展示在这里。", "", nil)
					} else {
						theme.TonalSurfaceCard(c.Key("eval-completed-list-card"), func() {
							ui.Column(c).FillWidth().Gap(10).Children(func() {
								md3e.TitleText(c, fmt.Sprintf("已完成评教（%d 门）", len(completedTasks)), md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
								for _, task := range completedTasks {
									taskCopy := task
									ui.Row(c.Key("eval-"+taskCopy.Key)).
										FillWidth().
										MinWidth(0).
										Background(colors.SurfaceContainerLow).
										Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
										Padding(10, 14, 10, 14).
										Gap(10).
										AlignItems(ui.Center).
										Children(func() {
											ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
												md3e.TitleText(c, taskCopy.Course, md3e.TextOptions{
													Role:       tokens.TitleSmall,
													Emphasized: true,
													Color:      colors.OnSurface,
													MaxLines:   1,
												})
												md3e.LabelText(c, "任课教师："+nonEmptyText(taskCopy.Teacher, "未注明"), md3e.TextOptions{
													Role:     tokens.LabelSmall,
													Color:    colors.OnSurfaceVariant,
													MaxLines: 1,
												})
											})
											theme.StatusPill(c, nonEmptyText(taskCopy.Status, "已评价"), theme.StatusSuccess, theme.StatusPillOptions{Radius: theme.RadiusBentoTag})
											if md3e.Button(c.Key("eval-result-"+taskCopy.Key), "查看评教结果", md3e.ButtonOptions{
												Variant:  md3e.ButtonOutlined,
												Size:     tokens.SizeXS,
												Disabled: taskCopy.ResultURL == "" || e.Result.Busy,
											}).Clicked() {
												s.OpenEvaluationResult(taskCopy)
											}
										})
								}
							})
						}, theme.TonalSurfaceCardOptions{Padding: 16, Radius: theme.RadiusCard})
					}
				}
			}, md3e.TransitionOptions{Mode: md3e.TransitionFadeThrough})
		}

		// 4. 问卷模板配置卡（仅在待评视图且问卷已加载时显示）
		if e.Form.Ready && !e.ShowCompleted {
			buildEvaluationForm(c, s)
		}

		// 5. 提交前核对确认弹窗（清晰列出题目与所选档位文字）
		buildEvaluationConfirmDialog(c, s)

		// 6. 已评结果弹窗
		theme.AlertDialog(c.Key("eval-result-dialog"), &e.ResultOpen, md3e.AlertDialogOptions{
			Headline:       "评教结果",
			DismissOnScrim: true,
			Width:          680,
			Content: func() ui.Element {
				return ui.Column(c).FillWidth().Gap(10).Children(func() {
					loadStatus(c, "eval-results-load", "正在加载评教结果", &e.Result)
					if e.Result.Ready {
						resultTable(c, "eval-result-table", e.Result.Value.Headers, e.Result.Value.Rows)
					}
				})
			},
			Confirm: &md3e.DialogAction{Label: "关闭"},
		})
		buildQuickLoginDialog(c, s)
	})
}

func buildEvaluationForm(c *ui.Context, s *app.State) {
	colors := md3e.CurrentTheme(c).Colors
	e := &s.Evaluation
	form := e.Form.Value

	commonRanks := 0
	for i, group := range form.Groups {
		if i == 0 {
			commonRanks = len(group.Options)
		} else {
			commonRanks = min(commonRanks, len(group.Options))
		}
	}

	theme.TonalSurfaceCard(c.Key("eval-template-card"), func() {
		ui.Column(c).FillWidth().Gap(14).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
				ui.Column(c).Gap(2).Children(func() {
					md3e.TitleText(c, "问卷模板", md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
					md3e.BodyText(c, "以下配置将用于本次勾选的所有待评课程；若遇到问卷结构不一致的课程会自动中止。", md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: colors.OnSurfaceVariant,
					})
				})
				theme.StatusPill(c, fmt.Sprintf("已选 %d 个待评任务", len(s.SelectedEvaluations())), theme.StatusPrimary, theme.StatusPillOptions{TabularNums: true})
			})

			// 批量快捷配置区（统一评分档位显示问卷真实文字标签！）
			if commonRanks > 0 || len(form.Comments) > 0 {
				ui.Column(c).
					FillWidth().
					Background(colors.SurfaceContainerLow).
					Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
					Padding(14).
					Gap(10).
					Children(func() {
						md3e.LabelText(c, "批量快捷填充", md3e.TextOptions{
							Role:       tokens.LabelLarge,
							Emphasized: true,
							Color:      colors.OnSurface,
						})
						ui.Row(c).FillWidth().Gap(10).Wrap().AlignItems(ui.Center).Children(func() {
							if commonRanks > 0 {
								ratingChoices := make([]md3e.SelectChoice[int], 0, commonRanks)
								for rank := 1; rank <= commonRanks; rank++ {
									label := fmt.Sprintf("第 %d 档", rank)
									if len(form.Groups) > 0 && rank-1 < len(form.Groups[0].Options) {
										if optLabel := strings.TrimSpace(form.Groups[0].Options[rank-1].Label); optLabel != "" {
											label = optLabel
										}
									}
									ratingChoices = append(ratingChoices, md3e.SelectChoice[int]{
										Value: rank,
										Label: label,
									})
								}
								md3e.Select(c.Key("eval-rating"), &e.Rating, ratingChoices, md3e.SelectOptions[int]{
									Label:    "统一评分档位",
									Variant:  md3e.TextFieldOutlined,
									Disabled: e.Submission.Busy,
								}).MinWidth(170)

								if md3e.Button(c.Key("eval-rating-apply"), "应用档位", md3e.ButtonOptions{
									Variant:  md3e.ButtonTonal,
									Size:     tokens.SizeS,
									Disabled: e.Rating < 1 || e.Submission.Busy,
								}).Clicked() {
									for i := range form.Groups {
										if e.Rating-1 < len(form.Groups[i].Options) {
											e.Settings.Ratings[i] = e.Rating - 1
										}
									}
								}
							}
							if len(form.Comments) > 0 {
								theme.TextInput(c, "eval-comment-all", &e.Comment, theme.TextInputOptions{
									Label:       "统一评语",
									Placeholder: "输入简体中文评语（不支持 Emoji）",
									Disabled:    e.Submission.Busy,
								}).Width(240)
								if md3e.Button(c.Key("eval-comment-apply"), "应用评语", md3e.ButtonOptions{
									Variant:  md3e.ButtonTonal,
									Size:     tokens.SizeS,
									Disabled: e.Submission.Busy,
								}).Clicked() {
									for i := range e.Settings.Comments {
										e.Settings.Comments[i] = e.Comment
									}
								}
							}
						})
					})
			}

			// 逐题评分列表
			if len(form.Groups) > 0 {
				ui.Column(c).FillWidth().Gap(10).Children(func() {
					for i, group := range form.Groups {
						labels := make([]string, len(group.Options))
						for j, option := range group.Options {
							labels[j] = option.Label
						}
						ui.Column(c.Key(fmt.Sprintf("eval-q-row-%d", i))).
							FillWidth().
							Background(colors.SurfaceContainerLow).
							Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
							Padding(12, 14, 12, 14).
							Gap(8).
							Children(func() {
								ui.Row(c).FillWidth().Gap(8).AlignItems(ui.Center).Children(func() {
									theme.MetricPill(c, fmt.Sprintf("Q%d", i+1), theme.MetricPillOptions{
										ContainerColor: colors.PrimaryContainer,
										ContentColor:   colors.OnPrimaryContainer,
										Radius:         theme.RadiusBentoTag,
										TabularNums:    true,
									})
									md3e.TitleText(c, nonEmptyText(group.Question, fmt.Sprintf("评价项目 %d", i+1)), md3e.TextOptions{
										Role:       tokens.TitleSmall,
										Emphasized: true,
										Color:      colors.OnSurface,
									})
								})
								selectIndex(c, fmt.Sprintf("eval-question-%d", i), "选择评分档位", &e.Settings.Ratings[i], labels, e.Submission.Busy, nil).FillWidth()
							})
					}
				})
			}

			// 评语输入区
			for i, comment := range form.Comments {
				theme.TextArea(c, fmt.Sprintf("eval-comment-%d", i), &e.Settings.Comments[i], theme.TextInputOptions{
					Label:          nonEmptyText(comment.Question, fmt.Sprintf("文字评价 %d", i+1)),
					SupportingText: "教务接口使用 GBK 编码，请勿输入 Emoji 或生僻特殊符号",
					Height:         88,
					Disabled:       e.Submission.Busy,
				}).FillWidth()
			}

			// 底部主操作栏
			ui.Row(c).FillWidth().Justify(ui.End).AlignItems(ui.Center).Gap(10).Children(func() {
				if md3e.Button(c.Key("eval-review"), "核对并提交评教", md3e.ButtonOptions{
					Variant:     md3e.ButtonFilled,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.Send.Draw,
					Disabled:    e.Submission.Busy || len(s.SelectedEvaluations()) == 0,
				}).Clicked() {
					s.ConfirmEvaluations()
				}
			})
		})
	}, theme.TonalSurfaceCardOptions{
		Padding: 20,
		Radius:  theme.RadiusCard,
	})
}

func buildEvaluationConfirmDialog(c *ui.Context, s *app.State) {
	colors := md3e.CurrentTheme(c).Colors
	e := &s.Evaluation
	form := e.Form.Value
	selected := s.SelectedEvaluations()

	theme.AlertDialog(c.Key("eval-confirm"), &e.ConfirmOpen, md3e.AlertDialogOptions{
		Headline:       "确认提交评教",
		SupportingText: fmt.Sprintf("将使用以下问卷配置逐门提交 %d 项评教。提交后由教务直接落库，无法在此撤回。", len(selected)),
		Width:          560,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				if len(form.Groups) > 0 {
					ui.Column(c).FillWidth().Background(colors.SurfaceContainerLow).Radius(theme.ScaledRadius(c, theme.RadiusLarge)).Padding(12).Gap(6).Children(func() {
						for i, group := range form.Groups {
							chosenLabel := "未选择"
							if i < len(e.Settings.Ratings) {
								idx := e.Settings.Ratings[i]
								if idx >= 0 && idx < len(group.Options) {
									chosenLabel = group.Options[idx].Label
								}
							}
							ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(8).Children(func() {
								md3e.BodyText(c, nonEmptyText(group.Question, fmt.Sprintf("评价项 %d", i+1)), md3e.TextOptions{
									Role:     tokens.BodySmall,
									Color:    colors.OnSurfaceVariant,
									MaxLines: 1,
								}).Grow(1)
								theme.StatusPill(c, chosenLabel, theme.StatusPrimary, theme.StatusPillOptions{Radius: theme.RadiusBentoTag})
							})
						}
					})
				}
				for i, comment := range form.Comments {
					text := ""
					if i < len(e.Settings.Comments) {
						text = strings.TrimSpace(e.Settings.Comments[i])
					}
					if text != "" {
						ui.Column(c).FillWidth().Background(colors.SurfaceContainerLow).Radius(theme.ScaledRadius(c, theme.RadiusLarge)).Padding(10, 12, 10, 12).Gap(3).Children(func() {
							md3e.LabelText(c, nonEmptyText(comment.Question, "文字评价"), md3e.TextOptions{Color: colors.OnSurfaceVariant})
							md3e.BodyText(c, text, md3e.TextOptions{Role: tokens.BodySmall, Color: colors.OnSurface})
						})
					}
				}
			})
		},
		Dismiss: &md3e.DialogAction{Label: "返回核对"},
		Confirm: &md3e.DialogAction{
			Label:   "确认提交",
			OnClick: s.SubmitEvaluations,
		},
	})
}

func resultTable(c *ui.Context, key string, headers []string, rows [][]string) {
	if len(rows) == 0 {
		emptyHint(c, md3e.CurrentTheme(c).Colors, "暂无记录")
		return
	}
	columns := make([]md3e.DataTableColumn, len(headers))
	for i, header := range headers {
		columns[i] = md3e.DataTableColumn{Title: header}
	}
	if len(columns) != 0 {
		md3e.DataTable(c.Key(key), columns, len(rows), func(row, col int) {
			if col < len(rows[row]) {
				md3e.DataTableCellText(c, rows[row][col])
			}
		}, md3e.DataTableOptions{Label: key, RowHeight: 40}).FillWidth().Height(float32(min(len(rows)+1, 9) * 40))
	}
}
