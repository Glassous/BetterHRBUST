package ui

import (
	"fmt"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildTimetableActions(c *ui.Context, s *app.State) {
	overrideCount := len(s.Snapshot.CustomCourses()) + len(s.Snapshot.Reschedules()) + len(s.Snapshot.CancelledCourses())

	ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
		// 左侧：主次操作（新增自定义课 / AI 导入调课通知）
		ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
			if md3e.Button(c.Key("tt-new-course"), "新增自定义课程", md3e.ButtonOptions{
				Variant:     md3e.ButtonFilled,
				Size:        tokens.SizeXS,
				LeadingIcon: symbols.Add.Draw,
			}).Clicked() {
				s.OpenTimetableEdit(app.TimetableAdd, model.TimetableCell{})
			}
			if md3e.Button(c.Key("tt-notice-import"), "AI 导入调课通知", md3e.ButtonOptions{
				Variant:     md3e.ButtonTonal,
				Size:        tokens.SizeXS,
				LeadingIcon: symbols.AutoAwesome.Draw,
			}).Clicked() {
				s.NoticeImport.Open = true
			}
		})

		// 右侧：辅助管理与导出（课表覆写 / 导出 ICS）
		ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
			if overrideCount > 0 {
				theme.StatusPill(c, fmt.Sprintf("%d 项覆写", overrideCount), theme.StatusWarning, theme.StatusPillOptions{
					Radius:      theme.RadiusBentoTag,
					TabularNums: true,
				})
			}
			if md3e.Button(c.Key("tt-overrides"), "管理课表覆写", md3e.ButtonOptions{
				Variant:     md3e.ButtonOutlined,
				Size:        tokens.SizeXS,
				LeadingIcon: symbols.Tune.Draw,
			}).Clicked() {
				s.OpenTimetableOverrides()
			}
			if md3e.Button(c.Key("tt-export"), "导出所选周日历 (.ics)", md3e.ButtonOptions{
				Variant:     md3e.ButtonText,
				Size:        tokens.SizeXS,
				LeadingIcon: symbols.Download.Draw,
				Disabled:    s.ExportingCalendar,
			}).Clicked() {
				s.ExportWeekCalendar()
			}
		})
	})

	buildTimetableEditDialog(c, s)
	buildTimetableOverridesDialog(c, s)
	buildNoticeDialog(c, s)
}

func buildTimetableEditDialog(c *ui.Context, s *app.State) {
	d := &s.TimetableEdit
	title := "新增自定义课程"
	switch d.Action {
	case app.TimetableMove:
		title = "调课 · " + d.Source.CourseName
	case app.TimetableCancel:
		title = "停课 · " + d.Source.CourseName
	}
	open, submitted := d.Open, false
	saveLabel := "保存课表变更"
	if d.Action == app.TimetableCancel {
		saveLabel = "确认停课"
	}
	theme.AlertDialog(c.Key("tt-edit-dialog"), &open, md3e.AlertDialogOptions{
		Headline: title, Width: 590,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				if d.Action == app.TimetableAdd {
					theme.TextInput(c, "tt-edit-name", &d.Name, theme.TextInputOptions{
						Label: "课程名称",
					}).FillWidth()
					selectIndex(c, "tt-edit-category", "课程类型", &d.Category, []string{"自定义课程", "实验课"}, false, nil)
				}
				ui.Row(c).FillWidth().Gap(8).Wrap().Children(func() {
					selectNumber(c, "tt-edit-start", "起始周", &d.FirstWeek, 1, 26, false)
					selectNumber(c, "tt-edit-end", "结束周", &d.LastWeek, 1, 26, false)
					if d.Action == app.TimetableMove {
						selectNumber(c, "tt-edit-target-week", "调至起始周", &d.TargetWeek, 1, 26, false)
					}
				})
				if d.Action != app.TimetableCancel {
					ui.Row(c).FillWidth().Gap(8).Wrap().Children(func() {
						days := []string{"周一", "周二", "周三", "周四", "周五", "周六", "周日"}
						day := d.Day - 1
						selectIndex(c, "tt-edit-day", "星期", &day, days, false, func(i int) { d.Day = i + 1 })
						selectIndex(c, "tt-edit-unit", "节次单位", &d.Unit, []string{"大节", "小节"}, false, func(i int) {
							if i == 1 {
								d.Period = (d.Period-1)*2 + 1
							} else {
								d.Period = (d.Period + 1) / 2
							}
						})
						periods := 6
						if d.Unit == 1 {
							periods = 12
						}
						selectNumber(c, "tt-edit-period", "起始节次", &d.Period, 1, periods, false)
						if d.Action == app.TimetableAdd && d.Unit == 1 {
							selectNumber(c, "tt-edit-span", "连续小节", &d.Span, 1, min(4, 13-d.Period), false)
						}
					})
					ui.Row(c).FillWidth().Gap(8).Wrap().Children(func() {
						theme.TextInput(c, "tt-edit-room", &d.Room, theme.TextInputOptions{
							Label: "教室",
						}).Grow(1)
						theme.TextInput(c, "tt-edit-teacher", &d.Teacher, theme.TextInputOptions{
							Label: "教师",
						}).Grow(1)
					})
				}
				theme.TextInput(c, "tt-edit-note", &d.Note, theme.TextInputOptions{
					Label: "备注（选填）",
				}).FillWidth()
				if d.Error != "" {
					theme.FeedbackBanner(c, "tt-edit-err", theme.StatusDanger, "表单校验失败", d.Error)
				}
			})
		},
		Dismiss: &md3e.DialogAction{Label: "取消"},
		Confirm: &md3e.DialogAction{Label: saveLabel, OnClick: func() {
			submitted = true
			s.SaveTimetableEdit()
		}},
	})
	if !submitted {
		d.Open = open
	}
}

func buildTimetableOverridesDialog(c *ui.Context, s *app.State) {
	colors := md3e.CurrentTheme(c).Colors
	d := &s.Overrides
	theme.AlertDialog(c.Key("tt-overrides-dialog"), &d.Open, md3e.AlertDialogOptions{
		Headline:       "课表覆写记录",
		DismissOnScrim: true,
		Width:          640,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				if d.Error != "" {
					theme.FeedbackBanner(c, "tt-ov-err", theme.StatusDanger, "读取覆写失败", d.Error)
					return
				}
				items := d.Items
				legacy := d.Legacy
				legacyCount := len(legacy.CustomCourses) + len(legacy.Reschedules) + len(legacy.CancelledCourses)
				if len(items.CustomCourses)+len(items.Reschedules)+len(items.CancelledCourses) == 0 && legacyCount == 0 {
					emptyHint(c, colors, "暂无手动或 AI 导入的课表变更")
					return
				}
				for _, entry := range items.CustomCourses {
					overrideRow(c, s, app.TimetableAdd, entry.ID, "自定义", theme.StatusPrimary, "删除自定义课程",
						fmt.Sprintf("%s · 第 %d 周 · %s", entry.CourseName, entry.Week, academic.FormatDaySectionLabel(entry.Day, entry.SlotPeriod, entry.SlotType)))
				}
				for _, entry := range items.Reschedules {
					period := entry.TargetCombineSection
					if entry.TargetSectionMode == "base" {
						period = entry.TargetBaseSection
					}
					overrideRow(c, s, app.TimetableMove, entry.ID, "临时调课", theme.StatusWarning, "撤销调课",
						fmt.Sprintf("%s · 第 %d 周 → 第 %d 周 · %s", entry.SourceMatch.CourseName, entry.Week, entry.TargetWeek,
							academic.FormatDaySectionLabel(entry.TargetDay, period, entry.TargetSectionMode)))
				}
				for _, entry := range items.CancelledCourses {
					overrideRow(c, s, app.TimetableCancel, entry.ID, "已停课", theme.StatusDanger, "恢复上课",
						fmt.Sprintf("%s · 第 %d 周 · 停课", entry.SourceMatch.CourseName, entry.Week))
				}
				if legacyCount > 0 {
					md3e.BodyText(c, fmt.Sprintf("旧版本的本地课程 · %d 项", legacyCount), md3e.TextOptions{Role: tokens.TitleSmall, Color: colors.OnSurface})
					emptyHint(c, colors, "旧记录没有学期信息，请核对后逐条恢复到本学期。")
					if legacy.Scope == "" {
						emptyHint(c, colors, "请先刷新教务数据，确认当前学期。")
					}
					for _, r := range legacy.CustomCourses {
						legacyOverrideRow(c, s, model.KeyTimetableCustom, r.ID, r.CourseName, r.Week)
					}
					for _, r := range legacy.Reschedules {
						legacyOverrideRow(c, s, model.KeyTimetableReschedules, r.ID, r.SourceMatch.CourseName, r.Week)
					}
					for _, r := range legacy.CancelledCourses {
						legacyOverrideRow(c, s, model.KeyTimetableCancelled, r.ID, r.SourceMatch.CourseName, r.Week)
					}
				}

			})
		},
		Confirm: &md3e.DialogAction{Label: "关闭"},
	})
}

func legacyOverrideRow(c *ui.Context, s *app.State, key, id, name string, week int) {
	colors := md3e.CurrentTheme(c).Colors
	ui.Row(c.Key("legacy-" + key + "-" + id)).FillWidth().Gap(8).AlignItems(ui.Center).Children(func() {
		md3e.BodyText(c, fmt.Sprintf("%s · 第%d周", name, week), md3e.TextOptions{Role: tokens.BodySmall, Color: colors.OnSurface}).Grow(1)
		if md3e.Button(c.Key("adopt"), "恢复到本学期", md3e.ButtonOptions{Variant: md3e.ButtonOutlined, Size: tokens.SizeXS, Disabled: s.Overrides.Legacy.Scope == ""}).Clicked() {
			s.AdoptLegacyTimetableOverride(key, id)
		}
	})
}

func overrideRow(c *ui.Context, s *app.State, kind, id, tag string, tone theme.StatusTone, button, description string) {
	colors := md3e.CurrentTheme(c).Colors
	ui.Row(c.Key("override-"+kind+"-"+id)).
		FillWidth().
		Background(colors.SurfaceContainerLow).
		Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
		Padding(10, 12, 10, 12).
		Gap(10).
		AlignItems(ui.Center).
		Children(func() {
			theme.StatusPill(c, tag, tone, theme.StatusPillOptions{Radius: theme.RadiusBentoTag})
			md3e.BodyText(c, description, md3e.TextOptions{
				Role:        tokens.BodySmall,
				Color:       colors.OnSurface,
				TabularNums: true,
			}).Grow(1)
			if md3e.Button(c.Key("remove"), button, md3e.ButtonOptions{
				Variant: md3e.ButtonOutlined,
				Size:    tokens.SizeXS,
			}).Clicked() {
				s.RemoveTimetableOverride(kind, id)
			}
		})
}

func buildNoticeDialog(c *ui.Context, s *app.State) {
	colors := md3e.CurrentTheme(c).Colors
	d := &s.NoticeImport
	theme.AlertDialog(c.Key("tt-notice-dialog"), &d.Open, md3e.AlertDialogOptions{
		Headline:       "AI 导入调课通知",
		DismissOnScrim: true,
		Width:          620,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				if !s.CanUseAI() {
					theme.FeedbackBanner(c, "notice-ai-unready", theme.StatusWarning, "AI 暂未就绪", s.AIReadinessReason())
				} else {
					theme.StatusPill(c, "解析将发送至 "+s.Config.ProviderHost(), theme.StatusPrimary, theme.StatusPillOptions{
						Icon: symbols.AutoAwesome.Draw,
					})
				}
				theme.TextArea(c, "notice-import-text", &d.Text, theme.TextInputOptions{
					Label:    "粘贴通知正文",
					Height:   90,
					Disabled: d.Result.Busy,
				}).FillWidth()
				theme.TextInput(c, "notice-import-date", &d.Date, theme.TextInputOptions{
					Label:    "发布日期 YYYY-MM-DD（默认今天）",
					Disabled: d.Result.Busy,
				}).FillWidth()
				ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
					if md3e.Button(c.Key("notice-import-image"), "选择通知截图", md3e.ButtonOptions{
						Variant:     md3e.ButtonOutlined,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.Photo.Draw,
						Disabled:    d.Picking || d.Result.Busy,
					}).Clicked() {
						s.PickNoticeImage()
					}
					if d.ImageName != "" {
						theme.MetricPill(c, d.ImageName, theme.MetricPillOptions{
							ContainerColor: colors.SecondaryContainer,
							ContentColor:   colors.OnSecondaryContainer,
							Icon:           symbols.AttachFile.Draw,
							Radius:         theme.RadiusBentoTag,
						})
						if md3e.Button(c.Key("notice-import-clear-image"), "移除截图", md3e.ButtonOptions{
							Variant:  md3e.ButtonText,
							Size:     tokens.SizeXS,
							Disabled: d.Picking || d.Result.Busy,
						}).Clicked() {
							d.ImageName, d.ImageDataURL = "", ""
						}
					}
					if md3e.Button(c.Key("notice-import-parse"), "AI 解析通知", md3e.ButtonOptions{
						Variant:     md3e.ButtonFilled,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.AutoAwesome.Draw,
						Disabled:    !s.CanUseAI() || d.Picking || d.Result.Busy,
					}).Clicked() {
						s.ParseNotice()
					}
				})
				if d.Error != "" {
					theme.FeedbackBanner(c, "notice-import-err", theme.StatusDanger, "解析失败", d.Error)
				}
				loadStatus(c, "notice-import-progress", "正在调用 AI 解析调课通知", &d.Result)
				if d.Result.Ready {
					ui.Column(c.Key("notice-import-preview")).
						FillWidth().
						Background(colors.PrimaryContainer.Alpha(0.45)).
						Border(1, colors.Primary.Alpha(0.35)).
						Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
						Padding(12).
						Gap(8).
						Children(func() {
							ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
								md3e.TitleText(c, "变更预览 · "+d.Result.Value.CourseName, md3e.TextOptions{
									Role:       tokens.TitleSmall,
									Emphasized: true,
									Color:      colors.OnSurface,
								})
								if d.Applied {
									theme.StatusPill(c, "已应用", theme.StatusSuccess, theme.StatusPillOptions{Icon: symbols.CheckCircle.Draw})
								} else {
									theme.StatusPill(c, "待确认", theme.StatusPrimary, theme.StatusPillOptions{Dot: true})
								}
							})
							md3e.BodyText(c, d.Result.Value.Summary, md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: colors.OnSurfaceVariant,
							})
							if !d.Applied {
								if md3e.Button(c.Key("notice-import-apply"), "确认应用到课表", md3e.ButtonOptions{
									Variant:     md3e.ButtonFilled,
									Size:        tokens.SizeS,
									LeadingIcon: symbols.Check.Draw,
								}).Clicked() {
									s.ApplyNotice()
								}
							}
						})
				}
			})
		},
		Confirm: &md3e.DialogAction{Label: "关闭"},
	})
}

func buildCourseEditActions(c *ui.Context, s *app.State, cell model.TimetableCell) {
	ui.Row(c).FillWidth().Gap(10).Padding(4, 0, 0, 0).Children(func() {
		switch {
		case cell.IsCustom:
			if md3e.Button(c.Key("tt-course-overrides"), "管理此自定义课程", md3e.ButtonOptions{
				Variant:     md3e.ButtonTonal,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Tune.Draw,
			}).Grow(1).Clicked() {
				s.Timetable.DetailOpen = false
				s.OpenTimetableOverrides()
			}
		case cell.IsCancelled:
			if md3e.Button(c.Key("tt-course-restore"), "恢复", md3e.ButtonOptions{
				Variant:     md3e.ButtonFilled,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Replay.Draw,
			}).Grow(1).Clicked() {
				s.RemoveTimetableOverride(app.TimetableCancel, cell.CancelledID)
			}
		case cell.IsMovedOut || cell.IsRescheduled:
			if md3e.Button(c.Key("tt-course-undo"), "还原原排课", md3e.ButtonOptions{
				Variant:     md3e.ButtonTonal,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Undo.Draw,
			}).Grow(1).Clicked() {
				s.RemoveTimetableOverride(app.TimetableMove, cell.RescheduleID)
			}
		default:
			if md3e.Button(c.Key("tt-course-move"), "本周调课", md3e.ButtonOptions{
				Variant:     md3e.ButtonTonal,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.SwapHoriz.Draw,
			}).Grow(1).Clicked() {
				s.OpenTimetableEdit(app.TimetableMove, cell)
			}
			if md3e.Button(c.Key("tt-course-cancel"), "本周停课", md3e.ButtonOptions{
				Variant:     md3e.ButtonOutlined,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Cancel.Draw,
			}).Grow(1).Clicked() {
				s.OpenTimetableEdit(app.TimetableCancel, cell)
			}
		}
	})
}
