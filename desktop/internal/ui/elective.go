package ui

import (
	"fmt"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildElectiveView(c *ui.Context, s *app.State) {
	cs := md3e.CurrentTheme(c).Colors
	es := &s.Elective

	pageContainer(c, &s.ElectiveScroll, func() {
		theme.SectionHeader(c, s.T("desktop.elective.title"), s.T("desktop.elective.subtitle"))
		if campusLoginRequired(c, s, "elective-login") {
			return
		}

		// 顶栏状态与动作
		ui.Row(c).FillWidth().Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
			if md3e.Button(c.Key("elective-refresh"), s.T("desktop.elective.refresh"), md3e.ButtonOptions{
				Variant:     md3e.ButtonFilled,
				LeadingIcon: symbols.Refresh.Draw,
				Disabled:    es.Loading,
			}).Clicked() {
				s.FetchElectiveAll()
			}
			if es.Overview != nil && es.Overview.Meta.State == campus.ElectiveStateOpen {
				if md3e.Button(c.Key("elective-refresh-cap"), s.T("desktop.elective.refreshCap"), md3e.ButtonOptions{
					Variant:  md3e.ButtonTonal,
					Disabled: es.RefreshingCap,
				}).Clicked() {
					s.RefreshElectiveCapacity()
				}
			}
			if len(es.Staged) > 0 {
				if md3e.Button(c.Key("elective-open-submit"), s.T("desktop.elective.reviewSubmit", "n", fmt.Sprintf("%d", len(es.Staged))), md3e.ButtonOptions{
					Variant: md3e.ButtonFilled,
				}).Clicked() {
					es.CaptchaInput = ""
					es.SubmitOpen = true
					if es.Overview != nil && es.Overview.Meta.CaptchaRequired {
						s.RefreshElectiveCaptcha()
					}
				}
			}
		})

		if es.Loading {
			md3e.LinearWavyProgress(c.Key("elective-busy"), -1, md3e.ProgressOptions{Label: s.T("desktop.elective.loading")})
		}
		if es.Banner != "" {
			theme.FeedbackBanner(c, "elective-banner", theme.StatusSuccess, s.T("desktop.common.notice"), es.Banner)
		}
		if es.Error != "" {
			theme.FeedbackBanner(c, "elective-err", theme.StatusDanger, s.T("desktop.common.notice"), es.Error)
		}

		if es.Overview != nil {
			meta := es.Overview.Meta
			if meta.State == campus.ElectiveStateTimeout {
				msg := meta.Message
				if msg == "" {
					msg = s.T("desktop.elective.timeoutMsg")
				}
				theme.FeedbackBanner(c, "elective-timeout", theme.StatusDanger, s.T("desktop.elective.timeoutTitle"), msg+s.T("desktop.elective.timeoutHint"))
			} else if meta.State == campus.ElectiveStateClosed {
				msg := meta.Message
				if msg == "" {
					msg = s.T("desktop.elective.closedMsg")
				}
				theme.FeedbackBanner(c, "elective-closed", theme.StatusWarning, s.T("desktop.elective.closedTitle"), msg+s.T("desktop.elective.closedHint"))
			} else if meta.State == campus.ElectiveStateOpen {
				subtitle := s.T("desktop.elective.openTitle")
				if es.Overview.Messages.StartTime != "" {
					subtitle = s.T("desktop.elective.windowFmt", "start", es.Overview.Messages.StartTime, "end", es.Overview.Messages.EndTime, "memo", es.Overview.Messages.RuleMemo)
				}
				theme.FeedbackBanner(c, "elective-open", theme.StatusSuccess, s.T("desktop.elective.openTitle"), subtitle)
			}
		}

		// Tab 切换
		tabLabels := []string{s.T("desktop.elective.tabAvail"), s.T("desktop.elective.tabSelected"), s.T("desktop.elective.tabStats"), s.T("desktop.elective.tabCatalog")}
		ui.Row(c).Gap(8).Wrap().Children(func() {
			for idx, label := range tabLabels {
				variant := md3e.ButtonOutlined
				if es.Tab == idx {
					variant = md3e.ButtonFilled
				}
				if md3e.Button(c.Key(fmt.Sprintf("elective-tab-%d", idx)), label, md3e.ButtonOptions{
					Variant: variant,
					Size:    tokens.SizeS,
				}).Clicked() {
					es.Tab = idx
					if idx == 3 && len(es.Catalog.Items) == 0 && !es.CatalogLoading {
						s.SearchElectiveCatalog(1)
					}
				}
			}
		})

		switch es.Tab {
		case 0:
			buildElectiveAvailableTab(c, s, cs)
		case 1:
			buildElectiveSelectedTab(c, s, cs)
		case 2:
			buildElectiveStatsTab(c, s, cs)
		case 3:
			buildElectiveCatalogTab(c, s, cs)
		}
	})

	// 提交确认弹窗
	if es.SubmitOpen {
		theme.AlertDialog(c.Key("elective-submit-dialog"), &es.SubmitOpen, md3e.AlertDialogOptions{
			Headline:       s.T("desktop.elective.submitTitle"),
			DismissOnScrim: !es.Submitting,
			Width:          440,
			Content: func() ui.Element {
				return ui.Column(c).FillWidth().Gap(10).Children(func() {
					for _, st := range es.Staged {
						md3e.BodyText(c, s.T("desktop.elective.stagedLine", "name", st.CourseName, "credit", fmt.Sprintf("%.1f", st.Credit)), md3e.TextOptions{})
					}
					if es.Overview != nil && es.Overview.Meta.CaptchaRequired {
						ui.Row(c).Gap(8).AlignItems(ui.Center).Children(func() {
							if es.CaptchaBitmap != nil {
								md3e.Image(c.Key("elective-cap-img"), es.CaptchaBitmap, md3e.ImageOptions{
									Width: 120, Height: 36, Fit: ui.Contain,
								})
							}
							if md3e.Button(c.Key("elective-cap-refresh"), s.T("desktop.elective.changeCap"), md3e.ButtonOptions{
								Variant: md3e.ButtonText, Size: tokens.SizeXS,
							}).Clicked() {
								s.RefreshElectiveCaptcha()
							}
						})
						md3e.TextField(c.Key("elective-cap-input"), &es.CaptchaInput, md3e.TextFieldOptions{
							Label: s.T("desktop.elective.captchaLabel"), Variant: md3e.TextFieldOutlined,
						}).FillWidth()
					}
					ui.Row(c).FillWidth().Justify(ui.End).Gap(8).Children(func() {
						if md3e.Button(c.Key("elective-cap-cancel"), s.T("desktop.common.cancel"), md3e.ButtonOptions{
							Variant: md3e.ButtonText, Disabled: es.Submitting,
						}).Clicked() {
							es.SubmitOpen = false
						}
						if md3e.Button(c.Key("elective-cap-confirm"), s.T("desktop.elective.submitOnce"), md3e.ButtonOptions{
							Variant: md3e.ButtonFilled, Disabled: es.Submitting,
						}).Clicked() {
							s.SubmitElectiveStaged()
						}
					})
				})
			},
		})
	}

	// 退课确认弹窗
	if es.DropTarget != nil {
		open := true
		target := *es.DropTarget
		theme.AlertDialog(c.Key("elective-drop-dialog"), &open, md3e.AlertDialogOptions{
			Headline:       s.T("desktop.elective.dropTitle"),
			SupportingText: s.T("desktop.elective.dropBody", "name", target.CourseName),
			DismissOnScrim: true,
			Width:          400,
			Content: func() ui.Element {
				return ui.Row(c).FillWidth().Justify(ui.End).Gap(8).Children(func() {
					if md3e.Button(c.Key("elective-drop-no"), s.T("desktop.common.cancel"), md3e.ButtonOptions{
						Variant: md3e.ButtonText,
					}).Clicked() {
						es.DropTarget = nil
					}
					if md3e.Button(c.Key("elective-drop-yes"), s.T("desktop.elective.dropTitle"), md3e.ButtonOptions{
						Variant: md3e.ButtonFilled,
					}).Clicked() {
						s.DropElectiveCourse(target)
					}
				})
			},
		})
		if !open {
			es.DropTarget = nil
		}
	}
}

func buildElectiveAvailableTab(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	es := &s.Elective
	if es.Overview == nil || es.Overview.Meta.State != campus.ElectiveStateOpen {
		md3e.BodyText(c, s.T("desktop.elective.notOpenHint"), md3e.TextOptions{Color: cs.OnSurfaceVariant})
		return
	}
	md3e.TextField(c.Key("elective-search"), &es.Query, md3e.TextFieldOptions{
		Label: s.T("desktop.elective.searchLabel"), Variant: md3e.TextFieldOutlined,
	}).FillWidth()

	ui.Row(c).Gap(6).Wrap().AlignItems(ui.Center).Children(func() {
		for _, g := range []string{"", "A", "B", "C", "D", "E"} {
			lbl := s.T("desktop.elective.allGroups")
			if g != "" {
				lbl = s.T("desktop.elective.groupFmt", "g", g)
			}
			v := md3e.ButtonOutlined
			if es.GroupFilter == g {
				v = md3e.ButtonFilled
			}
			if md3e.Button(c.Key("elective-grp-"+g), lbl, md3e.ButtonOptions{Variant: v, Size: tokens.SizeXS}).Clicked() {
				es.GroupFilter = g
			}
		}
		openV := md3e.ButtonOutlined
		if es.OpenOnly {
			openV = md3e.ButtonTonal
		}
		if md3e.Button(c.Key("elective-open-only"), s.T("desktop.elective.openOnly"), md3e.ButtonOptions{Variant: openV, Size: tokens.SizeXS}).Clicked() {
			es.OpenOnly = !es.OpenOnly
		}
		confV := md3e.ButtonOutlined
		if es.HideConflict {
			confV = md3e.ButtonTonal
		}
		if md3e.Button(c.Key("elective-hide-conf"), s.T("desktop.elective.hideConflict"), md3e.ButtonOptions{Variant: confV, Size: tokens.SizeXS}).Clicked() {
			es.HideConflict = !es.HideConflict
		}
	})

	kw := strings.ToLower(strings.TrimSpace(es.Query))
	cands := s.ElectiveCandidates()
	shown := 0
	for _, course := range cands {
		if es.GroupFilter != "" && academic.ParseElectiveGroupLetter(course.ScheduleGroup) != es.GroupFilter {
			continue
		}
		capInfo, hasCap := es.Capacities[course.EPID]
		if es.OpenOnly && (!hasCap || capInfo.RemainCapability <= 0) {
			continue
		}
		conflicts := s.ElectiveConflictsFor(course)
		if es.HideConflict && len(conflicts) > 0 {
			continue
		}
		if kw != "" {
			hay := strings.ToLower(course.CourseName + " " + course.PCourseID + " " + course.TeacherNames + " " + strings.Join(course.Teachers, " "))
			if !strings.Contains(hay, kw) {
				continue
			}
		}
		shown++
		item := course
		isStaged := false
		for _, st := range es.Staged {
			if st.EPID == item.EPID {
				isStaged = true
				break
			}
		}
		ui.Row(c.Key("elective-row-" + item.EPID)).FillWidth().Padding(12).Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
			Background(cs.SurfaceContainerLow).AlignItems(ui.Center).Gap(12).Children(func() {
			ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
				title := item.CourseName
				if g := academic.ParseElectiveGroupLetter(item.ScheduleGroup); g != "" {
					title = fmt.Sprintf("[%s] %s", g, title)
				}
				md3e.TitleText(c, title, md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true, MaxLines: 1})
				teachers := strings.Join(item.Teachers, "、")
				if teachers == "" {
					teachers = item.TeacherNames
				}
				md3e.BodyText(c, s.T("desktop.elective.courseMeta", "id", item.PCourseID, "credit", fmt.Sprintf("%.1f", item.Credit), "teachers", teachers, "area", item.AreaName),
					md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant, MaxLines: 1})
				if len(conflicts) > 0 {
					md3e.LabelText(c, s.T("desktop.elective.conflictFmt", "n", fmt.Sprintf("%d", len(conflicts)), "other", conflicts[0].OtherName),
						md3e.TextOptions{Role: tokens.LabelSmall, Color: cs.Error})
				}
			})
			capText := s.T("desktop.elective.unscheduled")
			if hasCap {
				capText = s.T("desktop.elective.remainFmt", "rem", fmt.Sprintf("%d", capInfo.RemainCapability), "cap", fmt.Sprintf("%d", capInfo.CourseCapability))
			}
			md3e.LabelText(c, capText, md3e.TextOptions{Role: tokens.LabelMedium, TabularNums: true, Color: cs.OnSurfaceVariant})
			btnText := s.T("desktop.elective.stage")
			if isStaged {
				btnText = s.T("desktop.elective.staged")
			}
			if md3e.Button(c.Key("elective-stage-"+item.EPID), btnText, md3e.ButtonOptions{
				Variant:  md3e.ButtonTonal,
				Size:     tokens.SizeXS,
				Disabled: !es.Overview.Meta.CanAdd || item.AlreadyTaken,
			}).Clicked() {
				s.ToggleElectiveStage(item)
			}
		})
	}
	if shown == 0 {
		md3e.BodyText(c, s.T("desktop.elective.noAvail"), md3e.TextOptions{Color: cs.OnSurfaceVariant})
	}
}

func buildElectiveSelectedTab(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	if s.Elective.Overview == nil || len(s.Elective.Overview.Finished.Courses) == 0 {
		md3e.BodyText(c, s.T("desktop.elective.noSelected"), md3e.TextOptions{Color: cs.OnSurfaceVariant})
		return
	}
	for _, f := range s.Elective.Overview.Finished.Courses {
		item := f
		ui.Row(c.Key("elective-fin-" + item.EPID)).FillWidth().Padding(12).Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
			Background(cs.SurfaceContainerLow).AlignItems(ui.Center).Gap(12).Children(func() {
			ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
				md3e.TitleText(c, item.CourseName, md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
				md3e.BodyText(c, s.T("desktop.elective.selMeta", "id", item.PCourseID, "prop", app.CourseTypeLabel(s.Locale(), item.CourseProp), "credit", item.Credit),
					md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			})
			if item.CanDrop {
				if md3e.Button(c.Key("elective-drop-"+item.EPID), s.T("desktop.elective.dropBtn"), md3e.ButtonOptions{
					Variant: md3e.ButtonText, Size: tokens.SizeXS,
				}).Clicked() {
					copyItem := item
					s.Elective.DropTarget = &copyItem
				}
			} else {
				md3e.LabelText(c, item.DropLockReason, md3e.TextOptions{Role: tokens.LabelSmall, Color: cs.OnSurfaceVariant})
			}
		})
	}
}

func buildElectiveStatsTab(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	if s.Elective.Overview == nil || len(s.Elective.Overview.CourseStats) == 0 {
		md3e.BodyText(c, s.T("desktop.elective.noStats"), md3e.TextOptions{Color: cs.OnSurfaceVariant})
		return
	}
	for _, st := range s.Elective.Overview.CourseStats {
		ui.Column(c).FillWidth().Padding(12).Radius(theme.ScaledRadius(c, theme.RadiusLarge)).Background(cs.SurfaceContainerLow).Gap(2).Children(func() {
			md3e.TitleText(c, st.CourseGroupName, md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
			md3e.BodyText(c, s.T("desktop.elective.statsMeta",
				"pc", fmt.Sprintf("%.1f", st.PassedCredit), "pa", fmt.Sprintf("%d", st.PassedAmount),
				"rc", fmt.Sprintf("%.1f", st.ReqCredit), "ra", fmt.Sprintf("%d", st.ReqAmount)),
				md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
		})
	}
}

func buildElectiveCatalogTab(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	es := &s.Elective
	ui.Row(c).FillWidth().Gap(8).AlignItems(ui.Center).Children(func() {
		md3e.TextField(c.Key("elective-cat-query"), &es.CatalogQuery, md3e.TextFieldOptions{
			Label: s.T("desktop.elective.catLabel"), Variant: md3e.TextFieldOutlined,
		}).Grow(1)
		if md3e.Button(c.Key("elective-cat-search"), s.T("desktop.common.search"), md3e.ButtonOptions{
			Variant: md3e.ButtonFilled, Disabled: es.CatalogLoading,
		}).Clicked() {
			s.SearchElectiveCatalog(1)
		}
	})
	for idx, it := range es.Catalog.Items {
		ui.Row(c.Key(fmt.Sprintf("elective-cat-%d", idx))).FillWidth().Padding(10).Radius(theme.ScaledRadius(c, theme.RadiusMedium)).
			Background(cs.SurfaceContainerLow).AlignItems(ui.Center).Gap(12).Children(func() {
			ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
				md3e.TitleText(c, s.T("desktop.elective.catTitle", "name", it.CourseName, "code", it.CourseCode, "seq", it.Seq), md3e.TextOptions{Role: tokens.TitleSmall})
				md3e.BodyText(c, s.T("desktop.elective.catMeta", "dept", it.Department, "campus", it.Campus, "prop", app.CourseTypeLabel(s.Locale(), it.Property), "credit", it.Credit),
					md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			})
			md3e.LabelText(c, it.Amount+"/"+it.Capacity, md3e.TextOptions{Role: tokens.LabelMedium, TabularNums: true})
		})
	}
	if es.Catalog.TotalPages > 1 {
		ui.Row(c).FillWidth().Justify(ui.End).Gap(8).AlignItems(ui.Center).Children(func() {
			if md3e.Button(c.Key("elective-cat-prev"), s.T("desktop.common.prev"), md3e.ButtonOptions{
				Variant: md3e.ButtonOutlined, Size: tokens.SizeXS, Disabled: es.Catalog.Page <= 1,
			}).Clicked() {
				s.SearchElectiveCatalog(es.Catalog.Page - 1)
			}
			md3e.LabelText(c, s.T("desktop.elective.pageFmt", "page", fmt.Sprintf("%d", es.Catalog.Page), "totalPages", fmt.Sprintf("%d", es.Catalog.TotalPages), "total", fmt.Sprintf("%d", es.Catalog.Total)), md3e.TextOptions{TabularNums: true})
			if md3e.Button(c.Key("elective-cat-next"), s.T("desktop.common.next"), md3e.ButtonOptions{
				Variant: md3e.ButtonOutlined, Size: tokens.SizeXS, Disabled: es.Catalog.Page >= es.Catalog.TotalPages,
			}).Clicked() {
				s.SearchElectiveCatalog(es.Catalog.Page + 1)
			}
		})
	}
}
