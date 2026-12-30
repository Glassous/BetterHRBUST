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
			if md3e.Button(c.Key("tt-new-course"), s.T("desktop.ttEdit.newCourse"), md3e.ButtonOptions{
				Variant:     md3e.ButtonFilled,
				Size:        tokens.SizeXS,
				LeadingIcon: symbols.Add.Draw,
			}).Clicked() {
				s.OpenTimetableEdit(app.TimetableAdd, model.TimetableCell{})
			}
			if md3e.Button(c.Key("tt-notice-import"), s.T("desktop.ttEdit.aiImport"), md3e.ButtonOptions{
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
				theme.StatusPill(c, s.T("desktop.ttEdit.overrideCount", "n", fmt.Sprintf("%d", overrideCount)), theme.StatusWarning, theme.StatusPillOptions{
					Radius:      theme.RadiusBentoTag,
					TabularNums: true,
				})
			}
			if md3e.Button(c.Key("tt-overrides"), s.T("desktop.ttEdit.manageOv"), md3e.ButtonOptions{
				Variant:     md3e.ButtonOutlined,
				Size:        tokens.SizeXS,
				LeadingIcon: symbols.Tune.Draw,
			}).Clicked() {
				s.OpenTimetableOverrides()
			}
			if md3e.Button(c.Key("tt-export"), s.T("desktop.ttEdit.exportICS"), md3e.ButtonOptions{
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
	title := s.T("desktop.ttEdit.newCourse")
	switch d.Action {
	case app.TimetableMove:
		title = s.T("desktop.ttEdit.moveTitle", "name", d.Source.CourseName)
	case app.TimetableCancel:
		title = s.T("desktop.ttEdit.cancelTitle", "name", d.Source.CourseName)
	}
	open, submitted := d.Open, false
	saveLabel := s.T("desktop.ttEdit.saveChanges")
	if d.Action == app.TimetableCancel {
		saveLabel = s.T("desktop.ttEdit.confirmCancel")
	}
	theme.AlertDialog(c.Key("tt-edit-dialog"), &open, md3e.AlertDialogOptions{
		Headline: title, Width: 590,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				if d.Action == app.TimetableAdd {
					theme.TextInput(c, "tt-edit-name", &d.Name, theme.TextInputOptions{
						Label: s.T("desktop.ttEdit.courseName"),
					}).FillWidth()
					selectIndex(c, "tt-edit-category", s.T("desktop.ttEdit.courseType"), &d.Category, []string{s.T("desktop.ttEdit.typeCustom"), s.T("desktop.ttEdit.typeLab")}, false, nil)
				}
				ui.Row(c).FillWidth().Gap(8).Wrap().Children(func() {
					selectNumber(c, "tt-edit-start", s.T("desktop.ttEdit.startWeek"), &d.FirstWeek, 1, 26, false)
					selectNumber(c, "tt-edit-end", s.T("desktop.ttEdit.endWeek"), &d.LastWeek, 1, 26, false)
					if d.Action == app.TimetableMove {
						selectNumber(c, "tt-edit-target-week", s.T("desktop.ttEdit.targetWeek"), &d.TargetWeek, 1, 26, false)
					}
				})
				if d.Action != app.TimetableCancel {
					ui.Row(c).FillWidth().Gap(8).Wrap().Children(func() {
						days := make([]string, 7)
						for i := range 7 {
							days[i] = app.WeekdayShort(s.Locale(), i+1)
						}
						day := d.Day - 1
						selectIndex(c, "tt-edit-day", s.T("desktop.ttEdit.weekday"), &day, days, false, func(i int) { d.Day = i + 1 })
						selectIndex(c, "tt-edit-unit", s.T("desktop.ttEdit.unitLabel"), &d.Unit, []string{s.T("desktop.ttEdit.unitBlock"), s.T("desktop.ttEdit.unitPeriod")}, false, func(i int) {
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
						selectNumber(c, "tt-edit-period", s.T("desktop.ttEdit.startPeriod"), &d.Period, 1, periods, false)
						if d.Action == app.TimetableAdd && d.Unit == 1 {
							selectNumber(c, "tt-edit-span", s.T("desktop.ttEdit.spanPeriods"), &d.Span, 1, min(4, 13-d.Period), false)
						}
					})
					ui.Row(c).FillWidth().Gap(8).Wrap().Children(func() {
						theme.TextInput(c, "tt-edit-room", &d.Room, theme.TextInputOptions{
							Label: s.T("desktop.ttEdit.classroom"),
						}).Grow(1)
						theme.TextInput(c, "tt-edit-teacher", &d.Teacher, theme.TextInputOptions{
							Label: s.T("desktop.ttEdit.teacher"),
						}).Grow(1)
					})
				}
				theme.TextInput(c, "tt-edit-note", &d.Note, theme.TextInputOptions{
					Label: s.T("desktop.ttEdit.noteOpt"),
				}).FillWidth()
				if d.Error != "" {
					theme.FeedbackBanner(c, "tt-edit-err", theme.StatusDanger, s.T("desktop.ttEdit.validErr"), d.Error)
				}
			})
		},
		Dismiss: &md3e.DialogAction{Label: s.T("desktop.common.cancel")},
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
		Headline:       s.T("desktop.ttEdit.ovTitle"),
		DismissOnScrim: true,
		Width:          640,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				if d.Error != "" {
					theme.FeedbackBanner(c, "tt-ov-err", theme.StatusDanger, s.T("desktop.ttEdit.ovReadErr"), d.Error)
					return
				}
				items := d.Items
				legacy := d.Legacy
				legacyCount := len(legacy.CustomCourses) + len(legacy.Reschedules) + len(legacy.CancelledCourses)
				if len(items.CustomCourses)+len(items.Reschedules)+len(items.CancelledCourses) == 0 && legacyCount == 0 {
					emptyHint(c, colors, s.T("desktop.ttEdit.ovEmpty"))
					return
				}
				for _, entry := range items.CustomCourses {
					overrideRow(c, s, app.TimetableAdd, entry.ID, s.T("desktop.tt.tagCustom"), theme.StatusPrimary, s.T("desktop.ttEdit.ovDelCustom"),
						s.T("desktop.ttEdit.ovAddLine", "name", entry.CourseName, "week", fmt.Sprintf("%d", entry.Week), "slot", academic.FormatDaySectionLabel(entry.Day, entry.SlotPeriod, entry.SlotType)))
				}
				for _, entry := range items.Reschedules {
					period := entry.TargetCombineSection
					if entry.TargetSectionMode == "base" {
						period = entry.TargetBaseSection
					}
					overrideRow(c, s, app.TimetableMove, entry.ID, s.T("desktop.tt.tagMoved"), theme.StatusWarning, s.T("desktop.ttEdit.ovUndoMove"),
						s.T("desktop.ttEdit.ovMoveLine", "name", entry.SourceMatch.CourseName, "from", fmt.Sprintf("%d", entry.Week), "to", fmt.Sprintf("%d", entry.TargetWeek),
							"slot", academic.FormatDaySectionLabel(entry.TargetDay, period, entry.TargetSectionMode)))
				}
				for _, entry := range items.CancelledCourses {
					overrideRow(c, s, app.TimetableCancel, entry.ID, s.T("desktop.tt.tagCancelled"), theme.StatusDanger, s.T("desktop.ttEdit.ovRestore"),
						s.T("desktop.ttEdit.ovCancelLine", "name", entry.SourceMatch.CourseName, "week", fmt.Sprintf("%d", entry.Week)))
				}
				if legacyCount > 0 {
					md3e.BodyText(c, s.T("desktop.ttEdit.legacyHdr", "n", fmt.Sprintf("%d", legacyCount)), md3e.TextOptions{Role: tokens.TitleSmall, Color: colors.OnSurface})
					emptyHint(c, colors, s.T("desktop.ttEdit.legacyHint"))
					if legacy.Scope == "" {
						emptyHint(c, colors, s.T("desktop.ttEdit.legacySyncHint"))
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
		Confirm: &md3e.DialogAction{Label: s.T("desktop.common.close")},
	})
}

func legacyOverrideRow(c *ui.Context, s *app.State, key, id, name string, week int) {
	colors := md3e.CurrentTheme(c).Colors
	ui.Row(c.Key("legacy-" + key + "-" + id)).FillWidth().Gap(8).AlignItems(ui.Center).Children(func() {
		md3e.BodyText(c, s.T("desktop.ttEdit.legacyLine", "name", name, "week", fmt.Sprintf("%d", week)), md3e.TextOptions{Role: tokens.BodySmall, Color: colors.OnSurface}).Grow(1)
		if md3e.Button(c.Key("adopt"), s.T("desktop.ttEdit.adoptBtn"), md3e.ButtonOptions{Variant: md3e.ButtonOutlined, Size: tokens.SizeXS, Disabled: s.Overrides.Legacy.Scope == ""}).Clicked() {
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
		Headline:       s.T("desktop.ttEdit.aiImport"),
		DismissOnScrim: true,
		Width:          620,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				if !s.CanUseAI() {
					theme.FeedbackBanner(c, "notice-ai-unready", theme.StatusWarning, s.T("desktop.ttEdit.aiUnready"), s.AIReadinessReason())
				} else {
					theme.StatusPill(c, s.T("desktop.ttEdit.aiSendTo", "host", s.Config.ProviderHost()), theme.StatusPrimary, theme.StatusPillOptions{
						Icon: symbols.AutoAwesome.Draw,
					})
				}
				theme.TextArea(c, "notice-import-text", &d.Text, theme.TextInputOptions{
					Label:    s.T("desktop.ttEdit.pasteNotice"),
					Height:   90,
					Disabled: d.Result.Busy,
				}).FillWidth()
				theme.TextInput(c, "notice-import-date", &d.Date, theme.TextInputOptions{
					Label:    s.T("desktop.ttEdit.pubDateLabel"),
					Disabled: d.Result.Busy,
				}).FillWidth()
				ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
					if md3e.Button(c.Key("notice-import-image"), s.T("desktop.ttEdit.pickScreenshot"), md3e.ButtonOptions{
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
						if md3e.Button(c.Key("notice-import-clear-image"), s.T("desktop.ttEdit.clearImage"), md3e.ButtonOptions{
							Variant:  md3e.ButtonText,
							Size:     tokens.SizeXS,
							Disabled: d.Picking || d.Result.Busy,
						}).Clicked() {
							d.ImageName, d.ImageDataURL = "", ""
						}
					}
					if md3e.Button(c.Key("notice-import-parse"), s.T("desktop.ttEdit.parseBtn"), md3e.ButtonOptions{
						Variant:     md3e.ButtonFilled,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.AutoAwesome.Draw,
						Disabled:    !s.CanUseAI() || d.Picking || d.Result.Busy,
					}).Clicked() {
						s.ParseNotice()
					}
				})
				if d.Error != "" {
					theme.FeedbackBanner(c, "notice-import-err", theme.StatusDanger, s.T("desktop.ttEdit.parseErr"), d.Error)
				}
				loadStatus(c, s, "notice-import-progress", s.T("desktop.ttEdit.parsing"), &d.Result)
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
								md3e.TitleText(c, s.T("desktop.ttEdit.previewTitle", "name", d.Result.Value.CourseName), md3e.TextOptions{
									Role:       tokens.TitleSmall,
									Emphasized: true,
									Color:      colors.OnSurface,
								})
								if d.Applied {
									theme.StatusPill(c, s.T("desktop.ttEdit.applied"), theme.StatusSuccess, theme.StatusPillOptions{Icon: symbols.CheckCircle.Draw})
								} else {
									theme.StatusPill(c, s.T("desktop.ttEdit.pending"), theme.StatusPrimary, theme.StatusPillOptions{Dot: true})
								}
							})
							md3e.BodyText(c, d.Result.Value.Summary, md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: colors.OnSurfaceVariant,
							})
							if !d.Applied {
								if md3e.Button(c.Key("notice-import-apply"), s.T("desktop.ttEdit.applyBtn"), md3e.ButtonOptions{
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
		Confirm: &md3e.DialogAction{Label: s.T("desktop.common.close")},
	})
}

func buildCourseEditActions(c *ui.Context, s *app.State, cell model.TimetableCell) {
	ui.Row(c).FillWidth().Gap(10).Padding(4, 0, 0, 0).Children(func() {
		switch {
		case cell.IsCustom:
			if md3e.Button(c.Key("tt-course-overrides"), s.T("desktop.ttEdit.manageThis"), md3e.ButtonOptions{
				Variant:     md3e.ButtonTonal,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Tune.Draw,
			}).Grow(1).Clicked() {
				s.Timetable.DetailOpen = false
				s.OpenTimetableOverrides()
			}
		case cell.IsCancelled:
			if md3e.Button(c.Key("tt-course-restore"), s.T("desktop.ttEdit.restore"), md3e.ButtonOptions{
				Variant:     md3e.ButtonFilled,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Replay.Draw,
			}).Grow(1).Clicked() {
				s.RemoveTimetableOverride(app.TimetableCancel, cell.CancelledID)
			}
		case cell.IsMovedOut || cell.IsRescheduled:
			if md3e.Button(c.Key("tt-course-undo"), s.T("desktop.ttEdit.undoOrigin"), md3e.ButtonOptions{
				Variant:     md3e.ButtonTonal,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Undo.Draw,
			}).Grow(1).Clicked() {
				s.RemoveTimetableOverride(app.TimetableMove, cell.RescheduleID)
			}
		default:
			if md3e.Button(c.Key("tt-course-move"), s.T("desktop.ttEdit.moveThisWeek"), md3e.ButtonOptions{
				Variant:     md3e.ButtonTonal,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.SwapHoriz.Draw,
			}).Grow(1).Clicked() {
				s.OpenTimetableEdit(app.TimetableMove, cell)
			}
			if md3e.Button(c.Key("tt-course-cancel"), s.T("desktop.ttEdit.cancelThisWeek"), md3e.ButtonOptions{
				Variant:     md3e.ButtonOutlined,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Cancel.Draw,
			}).Grow(1).Clicked() {
				s.OpenTimetableEdit(app.TimetableCancel, cell)
			}
		}
	})
}
