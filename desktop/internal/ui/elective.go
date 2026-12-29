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
		theme.SectionHeader(c, "选课中心", "支持开窗实时选课预检、冲突检测与闭窗态（「现在不能选课！」）友好降级")
		if campusLoginRequired(c, s, "elective-login") {
			return
		}

		// 顶栏状态与动作
		ui.Row(c).FillWidth().Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
			if md3e.Button(c.Key("elective-refresh"), "刷新状态", md3e.ButtonOptions{
				Variant:     md3e.ButtonFilled,
				LeadingIcon: symbols.Refresh.Draw,
				Disabled:    es.Loading,
			}).Clicked() {
				s.FetchElectiveAll()
			}
			if es.Overview != nil && es.Overview.Meta.State == campus.ElectiveStateOpen {
				if md3e.Button(c.Key("elective-refresh-cap"), "刷新余量", md3e.ButtonOptions{
					Variant:  md3e.ButtonTonal,
					Disabled: es.RefreshingCap,
				}).Clicked() {
					s.RefreshElectiveCapacity()
				}
			}
			if len(es.Staged) > 0 {
				if md3e.Button(c.Key("elective-open-submit"), fmt.Sprintf("核对并提交 (%d)", len(es.Staged)), md3e.ButtonOptions{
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
			md3e.LinearWavyProgress(c.Key("elective-busy"), -1, md3e.ProgressOptions{Label: "正在加载选课数据…"})
		}
		if es.Banner != "" {
			theme.FeedbackBanner(c, "elective-banner", theme.StatusSuccess, "提示", es.Banner)
		}
		if es.Error != "" {
			theme.FeedbackBanner(c, "elective-err", theme.StatusDanger, "提示", es.Error)
		}

		if es.Overview != nil {
			meta := es.Overview.Meta
			if meta.State == campus.ElectiveStateTimeout {
				msg := meta.Message
				if msg == "" {
					msg = "选课超时或者达到最大在线人数！"
				}
				theme.FeedbackBanner(c, "elective-timeout", theme.StatusDanger, "选课通道暂不可用（超时或并发上限）", msg+"（可点击「刷新状态」重新走模块入口初始化）")
			} else if meta.State == campus.ElectiveStateClosed {
				msg := meta.Message
				if msg == "" {
					msg = "现在不能选课！"
				}
				theme.FeedbackBanner(c, "elective-closed", theme.StatusWarning, "当前选课未开放", msg+"（可切换至「全校开课」浏览目录）")
			} else if meta.State == campus.ElectiveStateOpen {
				subtitle := "选课开放中"
				if es.Overview.Messages.StartTime != "" {
					subtitle = fmt.Sprintf("时间窗：%s ~ %s · %s", es.Overview.Messages.StartTime, es.Overview.Messages.EndTime, es.Overview.Messages.RuleMemo)
				}
				theme.FeedbackBanner(c, "elective-open", theme.StatusSuccess, "选课开放中", subtitle)
			}
		}

		// Tab 切换
		tabLabels := []string{"待选课程", "已选课程", "课组与规则", "全校开课"}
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
			Headline:       "确认提交选课",
			DismissOnScrim: !es.Submitting,
			Width:          440,
			Content: func() ui.Element {
				return ui.Column(c).FillWidth().Gap(10).Children(func() {
					for _, st := range es.Staged {
						md3e.BodyText(c, fmt.Sprintf("· %s（%.1f 学分）", st.CourseName, st.Credit), md3e.TextOptions{})
					}
					if es.Overview != nil && es.Overview.Meta.CaptchaRequired {
						ui.Row(c).Gap(8).AlignItems(ui.Center).Children(func() {
							if es.CaptchaBitmap != nil {
								md3e.Image(c.Key("elective-cap-img"), es.CaptchaBitmap, md3e.ImageOptions{
									Width: 120, Height: 36, Fit: ui.Contain,
								})
							}
							if md3e.Button(c.Key("elective-cap-refresh"), "换一张", md3e.ButtonOptions{
								Variant: md3e.ButtonText, Size: tokens.SizeXS,
							}).Clicked() {
								s.RefreshElectiveCaptcha()
							}
						})
						md3e.TextField(c.Key("elective-cap-input"), &es.CaptchaInput, md3e.TextFieldOptions{
							Label: "验证码", Variant: md3e.TextFieldOutlined,
						}).FillWidth()
					}
					ui.Row(c).FillWidth().Justify(ui.End).Gap(8).Children(func() {
						if md3e.Button(c.Key("elective-cap-cancel"), "取消", md3e.ButtonOptions{
							Variant: md3e.ButtonText, Disabled: es.Submitting,
						}).Clicked() {
							es.SubmitOpen = false
						}
						if md3e.Button(c.Key("elective-cap-confirm"), "单次提交", md3e.ButtonOptions{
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
			Headline:       "确认退课",
			SupportingText: fmt.Sprintf("确定退选「%s」吗？该操作将修改教务选课记录。", target.CourseName),
			DismissOnScrim: true,
			Width:          400,
			Content: func() ui.Element {
				return ui.Row(c).FillWidth().Justify(ui.End).Gap(8).Children(func() {
					if md3e.Button(c.Key("elective-drop-no"), "取消", md3e.ButtonOptions{
						Variant: md3e.ButtonText,
					}).Clicked() {
						es.DropTarget = nil
					}
					if md3e.Button(c.Key("elective-drop-yes"), "确认退课", md3e.ButtonOptions{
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
		md3e.BodyText(c, "当前选课窗口未开放，请切换「全校开课」查看开课目录。", md3e.TextOptions{Color: cs.OnSurfaceVariant})
		return
	}
	md3e.TextField(c.Key("elective-search"), &es.Query, md3e.TextFieldOptions{
		Label: "搜索课程名/课程号/教师", Variant: md3e.TextFieldOutlined,
	}).FillWidth()

	ui.Row(c).Gap(6).Wrap().AlignItems(ui.Center).Children(func() {
		for _, g := range []string{"", "A", "B", "C", "D", "E"} {
			lbl := "全部课组"
			if g != "" {
				lbl = g + "类"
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
		if md3e.Button(c.Key("elective-open-only"), "仅余量", md3e.ButtonOptions{Variant: openV, Size: tokens.SizeXS}).Clicked() {
			es.OpenOnly = !es.OpenOnly
		}
		confV := md3e.ButtonOutlined
		if es.HideConflict {
			confV = md3e.ButtonTonal
		}
		if md3e.Button(c.Key("elective-hide-conf"), "隐藏冲突", md3e.ButtonOptions{Variant: confV, Size: tokens.SizeXS}).Clicked() {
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
				md3e.BodyText(c, fmt.Sprintf("%s · %.1f学分 · %s · %s", item.PCourseID, item.Credit, teachers, item.AreaName),
					md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant, MaxLines: 1})
				if len(conflicts) > 0 {
					md3e.LabelText(c, fmt.Sprintf("⚠ 冲突 %d 处：%s", len(conflicts), conflicts[0].OtherName),
						md3e.TextOptions{Role: tokens.LabelSmall, Color: cs.Error})
				}
			})
			capText := "未排课"
			if hasCap {
				capText = fmt.Sprintf("余 %d/%d", capInfo.RemainCapability, capInfo.CourseCapability)
			}
			md3e.LabelText(c, capText, md3e.TextOptions{Role: tokens.LabelMedium, TabularNums: true, Color: cs.OnSurfaceVariant})
			btnText := "暂存"
			if isStaged {
				btnText = "已暂存"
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
		md3e.BodyText(c, "没有符合筛选条件的可选课程。", md3e.TextOptions{Color: cs.OnSurfaceVariant})
	}
}

func buildElectiveSelectedTab(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	if s.Elective.Overview == nil || len(s.Elective.Overview.Finished.Courses) == 0 {
		md3e.BodyText(c, "当前暂无已选课程记录。", md3e.TextOptions{Color: cs.OnSurfaceVariant})
		return
	}
	for _, f := range s.Elective.Overview.Finished.Courses {
		item := f
		ui.Row(c.Key("elective-fin-" + item.EPID)).FillWidth().Padding(12).Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
			Background(cs.SurfaceContainerLow).AlignItems(ui.Center).Gap(12).Children(func() {
			ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
				md3e.TitleText(c, item.CourseName, md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
				md3e.BodyText(c, fmt.Sprintf("%s · %s · %s学分", item.PCourseID, item.CourseProp, item.Credit),
					md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			})
			if item.CanDrop {
				if md3e.Button(c.Key("elective-drop-"+item.EPID), "退课", md3e.ButtonOptions{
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
		md3e.BodyText(c, "暂无课组修读统计数据。", md3e.TextOptions{Color: cs.OnSurfaceVariant})
		return
	}
	for _, st := range s.Elective.Overview.CourseStats {
		ui.Column(c).FillWidth().Padding(12).Radius(theme.ScaledRadius(c, theme.RadiusLarge)).Background(cs.SurfaceContainerLow).Gap(2).Children(func() {
			md3e.TitleText(c, st.CourseGroupName, md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
			md3e.BodyText(c, fmt.Sprintf("已过 %.1f 学分 / %d 门 · 要求 %.1f 学分 / %d 门", st.PassedCredit, st.PassedAmount, st.ReqCredit, st.ReqAmount),
				md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
		})
	}
}

func buildElectiveCatalogTab(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	es := &s.Elective
	ui.Row(c).FillWidth().Gap(8).AlignItems(ui.Center).Children(func() {
		md3e.TextField(c.Key("elective-cat-query"), &es.CatalogQuery, md3e.TextFieldOptions{
			Label: "课程号或课程名", Variant: md3e.TextFieldOutlined,
		}).Grow(1)
		if md3e.Button(c.Key("elective-cat-search"), "查询", md3e.ButtonOptions{
			Variant: md3e.ButtonFilled, Disabled: es.CatalogLoading,
		}).Clicked() {
			s.SearchElectiveCatalog(1)
		}
	})
	for idx, it := range es.Catalog.Items {
		ui.Row(c.Key(fmt.Sprintf("elective-cat-%d", idx))).FillWidth().Padding(10).Radius(theme.ScaledRadius(c, theme.RadiusMedium)).
			Background(cs.SurfaceContainerLow).AlignItems(ui.Center).Gap(12).Children(func() {
			ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
				md3e.TitleText(c, fmt.Sprintf("%s（%s·序%s）", it.CourseName, it.CourseCode, it.Seq), md3e.TextOptions{Role: tokens.TitleSmall})
				md3e.BodyText(c, fmt.Sprintf("%s · %s · %s · %s学分", it.Department, it.Campus, it.Property, it.Credit),
					md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			})
			md3e.LabelText(c, it.Amount+"/"+it.Capacity, md3e.TextOptions{Role: tokens.LabelMedium, TabularNums: true})
		})
	}
	if es.Catalog.TotalPages > 1 {
		ui.Row(c).FillWidth().Justify(ui.End).Gap(8).AlignItems(ui.Center).Children(func() {
			if md3e.Button(c.Key("elective-cat-prev"), "上一页", md3e.ButtonOptions{
				Variant: md3e.ButtonOutlined, Size: tokens.SizeXS, Disabled: es.Catalog.Page <= 1,
			}).Clicked() {
				s.SearchElectiveCatalog(es.Catalog.Page - 1)
			}
			md3e.LabelText(c, fmt.Sprintf("%d / %d（共 %d 条）", es.Catalog.Page, es.Catalog.TotalPages, es.Catalog.Total), md3e.TextOptions{TabularNums: true})
			if md3e.Button(c.Key("elective-cat-next"), "下一页", md3e.ButtonOptions{
				Variant: md3e.ButtonOutlined, Size: tokens.SizeXS, Disabled: es.Catalog.Page >= es.Catalog.TotalPages,
			}).Clicked() {
				s.SearchElectiveCatalog(es.Catalog.Page + 1)
			}
		})
	}
}
