package ui

import (
	"fmt"
	"math"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func dashboardCardTitle(id string) string {
	switch id {
	case app.DashboardCardGPA:
		return "总 GPA（五分制）"
	case app.DashboardCardSemester:
		return "学期进度"
	case app.DashboardCardExam:
		return "近期考试倒计时"
	case app.DashboardCardPlan:
		return "培养方案学分"
	case app.DashboardCardAudit:
		return "学业口径核对"
	case app.DashboardCardNotices:
		return "最新教务通知"
	default:
		return id
	}
}

func dashboardLibraryTitle(key string) string {
	switch key {
	case app.DashboardHeaderGreeting:
		return "顶部概览文字"
	case app.DashboardHeaderCourses:
		return "课程表预告"
	default:
		return dashboardCardTitle(key)
	}
}

func renderDashboardCard(c *ui.Context, s *app.State, th *md3e.Theme, id string, summary query.SummaryData, planData query.PlanData, noticesData query.NoticesData, interactive bool) {
	cs := th.Colors
	switch id {
	case app.DashboardCardGPA:
		buildDashboardGPACard(c, s, cs, summary, interactive)
	case app.DashboardCardSemester:
		totalWeeks := 20
		if summary.Semester.TeachingWeeks != nil && *summary.Semester.TeachingWeeks > 0 {
			totalWeeks = *summary.Semester.TeachingWeeks
		}
		curWeek := 0
		if summary.Semester.TeachingWeek != nil {
			curWeek = *summary.Semester.TeachingWeek
		}
		buildDashboardSemesterCard(c, s, cs, summary, curWeek, totalWeeks, interactive)
	case app.DashboardCardExam:
		buildDashboardExamCard(c, s, th, summary, interactive)
	case app.DashboardCardPlan:
		buildDashboardPlanCreditsCard(c, s, cs, planData, interactive)
	case app.DashboardCardAudit:
		buildDashboardAuditCard(c, s, th, summary, interactive)
	case app.DashboardCardNotices:
		buildDashboardNoticesCard(c, s, cs, noticesData, interactive)
	}
}

func buildDashboardCustomizableCard(c *ui.Context, s *app.State, th *md3e.Theme, cardID string, summary query.SummaryData, planData query.PlanData, noticesData query.NoticesData) {
	d := &s.Dashboard
	cs := th.Colors
	customizing := d.Customizing && !d.CoverEditorOpen
	title := dashboardCardTitle(cardID)

	var dragHandle ui.Handle
	wrapper := ui.Box(c.Key("dash-card-wrap-" + cardID)).FillWidth().MinWidth(0)
	if d.DragCard == cardID {
		lift := d.DragOffsetY
		rot := clampF32(lift/70, -1.6, 1.6)
		wrapper = wrapper.Translate(0, lift).Scale(1.025, 1.025).Rotate(rot).ZIndex(20)
	} else if d.RemovingCard == cardID {
		elapsed := c.Now().Sub(d.RemovingAt)
		if elapsed < 0 {
			elapsed = 0
		}
		progress := clamp01(float64(elapsed) / float64(180*time.Millisecond))
		pf := float32(progress)
		wrapper = wrapper.Opacity(1-pf).Scale(1-0.06*pf, 1-0.06*pf)
	}
	if customizing {
		wrapper = wrapper.DrawOver(func(p *ui.Painter, r ui.Rect) {
			if r.W <= 0 || r.H <= 0 {
				return
			}
			p.Stroke(ui.Rect{X: r.X - 3, Y: r.Y - 3, W: r.W + 6, H: r.H + 6}, cs.Primary.Alpha(0.45), 26, 1.2)
		})
		if d.DragCard != cardID && !th.ReduceMotion && !c.Preferences().ReduceMotion {
			wrapper = wrapper.Transition(ui.ElementTransition{
				Position: true,
				Size:     true,
				Duration: 180 * time.Millisecond,
				Ease:     ui.CubicBezier(0.2, 0, 0, 1),
			})
		}
		wrapper = wrapper.Bind(&dragHandle)
	}

	wrapper.Children(func() {
		content := ui.Box(c.Key("dash-card-content-" + cardID)).FillWidth().MinWidth(0)
		content.Children(func() {
			renderDashboardCard(c, s, th, cardID, summary, planData, noticesData, !customizing)
		})
		if customizing {
			remove := md3e.IconButton(c.Key("dash-remove-"+cardID), "移除卡片："+title, symbols.Close.Draw, md3e.IconButtonOptions{
				Variant: md3e.IconButtonFilled,
				Size:    tokens.SizeXS,
			}).Absolute().Top(8).Right(8).ZIndex(30)
			if remove.Clicked() {
				s.StartRemoveDashboardCard(cardID, c.Now())
				c.AnimationFrame()
			}
		}
	})

	if customizing {
		wrapper.HandleInput(func(ev ui.InputEvent) bool {
			b := dragHandle.Bounds(c)
			wx, wy := b.X+ev.X, b.Y+ev.Y
			switch ev.Kind {
			case ui.InputPointerDown:
				if ev.Button != 0 {
					return false
				}
				if b.W > 0 && ev.X > b.W-46 && ev.Y < 50 {
					return false
				}
				s.BeginDashboardCardDrag(cardID, wx, wy)
				return true
			case ui.InputPointerMove:
				if s.Dashboard.DragCard != cardID {
					return false
				}
				s.UpdateDashboardCardDrag(wx, wy)
				return true
			case ui.InputPointerUp:
				if s.Dashboard.DragCard != cardID {
					return false
				}
				if !ev.Canceled {
					s.UpdateDashboardCardDrag(wx, wy)
				}
				s.EndDashboardCardDrag()
				return true
			}
			return false
		})
	}

	if customizing {
		if b := wrapper.LayoutBounds(); b.W > 0 && b.H > 0 {
			if d.CardBounds == nil {
				d.CardBounds = make(map[string]ui.Rect)
			}
			d.CardBounds[cardID] = b
		}
	}
}

func buildDashboardNormalActions(c *ui.Context, s *app.State, th *md3e.Theme) {
	d := &s.Dashboard
	coverLabel := "设置封面"
	if strings.TrimSpace(d.Layout.CoverFile) != "" {
		coverLabel = "调整封面"
	}
	ui.Row(c.Key("dash-normal-actions")).
		Absolute().
		Top(18).
		Right(20).
		Gap(8).
		AlignItems(ui.Center).
		ZIndex(40).
		Children(func() {
			if md3e.Button(c.Key("dash-cover-action"), coverLabel, md3e.ButtonOptions{
				Variant:     md3e.ButtonTonal,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Photo.Draw,
			}).Clicked() {
				if strings.TrimSpace(d.Layout.CoverFile) == "" {
					s.PickDashboardCover()
				} else {
					s.OpenDashboardCoverEditor()
				}
			}
			if md3e.Button(c.Key("dash-enter-customize"), "自定义主页", md3e.ButtonOptions{
				Variant:     md3e.ButtonFilled,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Edit.Draw,
			}).Clicked() {
				s.EnterDashboardCustomize()
			}
		})
}

func buildDashboardEditActions(c *ui.Context, s *app.State, th *md3e.Theme) {
	cs := th.Colors
	ui.Column(c.Key("dash-edit-actions")).
		Absolute().
		Top(16).
		Right(20).
		Padding(8).
		Radius(22).
		Background(cs.SurfaceContainerHigh.Alpha(0.92)).
		Border(1, cs.OutlineVariant.Alpha(0.5)).
		Gap(8).
		AlignItems(ui.End).
		ZIndex(50).
		Children(func() {
			if md3e.Button(c.Key("dash-save-customize"), "保存", md3e.ButtonOptions{
				Variant:     md3e.ButtonFilled,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Check.Draw,
			}).Clicked() {
				s.SaveDashboardCustomize()
			}
			if md3e.Button(c.Key("dash-reset-customize"), "重置预设", md3e.ButtonOptions{
				Variant:     md3e.ButtonTonal,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Undo.Draw,
			}).Clicked() {
				s.ResetDashboardDraft()
			}
			if md3e.Button(c.Key("dash-cancel-customize"), "取消", md3e.ButtonOptions{
				Variant:     md3e.ButtonOutlined,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Close.Draw,
			}).Clicked() {
				s.RequestExitDashboardCustomize()
			}
		})
}

func buildDashboardExitConfirmDialog(c *ui.Context, s *app.State) {
	if !s.Dashboard.Customizing || s.Dashboard.CoverEditorOpen {
		return
	}
	theme.AlertDialog(c.Key("dash-exit-confirm-dialog"), &s.Dashboard.ExitConfirmOpen, md3e.AlertDialogOptions{
		Headline:       "退出自定义主页？",
		SupportingText: "当前布局调整尚未保存，是否保存后再退出？",
		DismissOnScrim: true,
		Width:          420,
		Dismiss: &md3e.DialogAction{
			Label: "不保存退出",
			OnClick: func() {
				s.CancelDashboardCustomize()
			},
		},
		Confirm: &md3e.DialogAction{
			Label: "保存并退出",
			OnClick: func() {
				s.SaveDashboardCustomize()
			},
		},
	})
}

// ============================================================================
// 顶部高度调节把手（仅自定义态显示一个，需长按后拖动）
// ============================================================================

func buildDashboardResizeHandle(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	d := &s.Dashboard
	active := d.HeaderResizing
	bg := cs.SurfaceContainerHigh.Alpha(0.9)
	border := cs.OutlineVariant.Alpha(0.55)
	ink := cs.OnSurfaceVariant
	if active {
		bg = cs.PrimaryContainer
		border = cs.Primary.Alpha(0.65)
		ink = cs.OnPrimaryContainer
	}
	handle := ui.Row(c.Key("dash-header-resize-handle")).
		FillWidth().
		Height(40).
		Justify(ui.Center).
		AlignItems(ui.Center).
		Label("拖动调整顶部图片高度").
		Role(ui.RoleButton)
	handle.Children(func() {
		pill := ui.Row(c.Key("dash-resize-pill")).
			Height(28).
			Padding(0, 16, 0, 14).
			Gap(8).
			AlignItems(ui.Center).
			Radius(14).
			Background(bg).
			Border(1, border)
		pill.Children(func() {
			ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
				symbols.DragHandle.Draw(p, r, ink)
			})
			md3e.LabelText(c, "长按拖动调整顶部高度", md3e.TextOptions{
				Role:  tokens.LabelSmall,
				Color: ink,
			})
		})
	})
	var handleRef ui.Handle
	handle = handle.Bind(&handleRef)
	handle.HandleInput(func(ev ui.InputEvent) bool {
		b := handleRef.Bounds(c)
		wy := b.Y + ev.Y
		switch ev.Kind {
		case ui.InputPointerDown:
			if ev.Button != 0 {
				return false
			}
			d.HeaderPressOn = true
			d.HeaderPressAt = time.Time{}
			d.HeaderResizing = false
			d.HeaderPressMove = false
			d.HeaderLastY = wy
			return true
		case ui.InputPointerMove:
			if !d.HeaderPressOn {
				return false
			}
			dy := wy - d.HeaderLastY
			if !d.HeaderResizing {
				if math.Abs(float64(dy)) > 8 {
					d.HeaderPressMove = true
					d.HeaderPressOn = false
					d.HeaderPressAt = time.Time{}
				}
				return true
			}
			d.HeaderLastY = wy
			if d.Customizing {
				d.DraftHeaderExtra = app.DashboardHeaderExtraClamp(d.DraftHeaderExtra + dy)
			}
			return true
		case ui.InputPointerUp:
			d.HeaderPressOn = false
			d.HeaderResizing = false
			d.HeaderPressAt = time.Time{}
			return true
		}
		return false
	})
}

// ============================================================================
// 底部组件库 Bottom Sheet
// ============================================================================

func buildDashboardHeaderPreview(c *ui.Context, s *app.State, th *md3e.Theme, key string, summary query.SummaryData) {
	cs := th.Colors
	bg := cs.PrimaryContainer
	fg := cs.OnPrimaryContainer
	desc := "今日问候、日期与学期周次"
	if key == app.DashboardHeaderCourses {
		bg = cs.SecondaryContainer
		fg = cs.OnSecondaryContainer
		desc = "今日 / 明日课程焦点与快捷入口"
	}
	ui.Column(c.Key("dash-lib-preview-" + key)).
		FillWidth().
		MinHeight(96).
		Radius(24).
		Background(bg).
		Padding(16).
		Gap(6).
		Children(func() {
			md3e.TitleText(c, dashboardLibraryTitle(key), md3e.TextOptions{
				Role:       tokens.TitleMedium,
				Emphasized: true,
				Color:      fg,
			})
			md3e.BodyText(c, desc, md3e.TextOptions{
				Role:  tokens.BodySmall,
				Color: fg.Alpha(0.82),
			})
			md3e.LabelText(c, "点击追加恢复 · 长按拖入目标位置", md3e.TextOptions{
				Role:  tokens.LabelSmall,
				Color: fg.Alpha(0.7),
			})
		})
	_ = summary
}

func buildDashboardLibraryItem(c *ui.Context, s *app.State, th *md3e.Theme, key string, summary query.SummaryData, planData query.PlanData, noticesData query.NoticesData) {
	d := &s.Dashboard
	title := dashboardLibraryTitle(key)
	item := ui.Box(c.Key("dash-library-item-" + key)).
		FillWidth().
		MinWidth(0).
		Radius(24).
		Clip().
		Label("组件 " + title)
	item.Children(func() {
		content := ui.Box(c.Key("dash-library-content-" + key)).FillWidth().MinWidth(0)
		content.Children(func() {
			if app.IsDashboardHeaderKey(key) {
				buildDashboardHeaderPreview(c, s, th, key, summary)
			} else {
				renderDashboardCard(c, s, th, key, summary, planData, noticesData, false)
			}
		})
	})
	var itemRef ui.Handle
	item = item.Bind(&itemRef)
	item.HandleInput(func(ev ui.InputEvent) bool {
		b := itemRef.Bounds(c)
		wx, wy := b.X+ev.X, b.Y+ev.Y
		switch ev.Kind {
		case ui.InputPointerDown:
			if ev.Button != 0 {
				return false
			}
			s.BeginLibraryPress(key, wx, wy)
			return true
		case ui.InputPointerMove:
			if d.LibraryDragKey == key {
				s.UpdateLibraryPressPointer(wx, wy)
				return true
			}
			if d.LibraryPressKey == key {
				dx, dy := wx-d.LibraryStartX, wy-d.LibraryStartY
				if dx*dx+dy*dy > 64 {
					d.LibraryPressMove = true
					s.CancelLibraryPress(key)
				} else {
					s.UpdateLibraryPressPointer(wx, wy)
				}
				return true
			}
			return false
		case ui.InputPointerUp:
			if d.LibraryDragKey == key || d.LibraryPressKey == key {
				if ev.Canceled {
					if d.LibraryDragKey == key {
						d.LibraryDragKey = ""
						d.LibraryDragOver = false
						d.LibraryDragTarget = ""
					}
					s.CancelLibraryPress(key)
					return true
				}
				s.UpdateLibraryPressPointer(wx, wy)
				s.EndLibraryPress(key)
				return true
			}
			return false
		}
		return false
	})
}

func buildDashboardLibrarySheet(c *ui.Context, s *app.State, th *md3e.Theme, summary query.SummaryData, planData query.PlanData, noticesData query.NoticesData) {
	d := &s.Dashboard
	cs := th.Colors
	items := s.RemovedDashboardItems()
	if len(items) == 0 {
		return
	}
	const (
		peekH     = float32(68)
		expandedH = float32(360)
	)
	reduce := th.ReduceMotion || c.Preferences().ReduceMotion
	expanded := d.LibraryExpanded && d.LibraryDragKey == ""
	target := float32(0)
	if expanded {
		target = 1
	}
	outer := ui.Row(c.Key("dash-library-outer")).
		Absolute().
		Left(0).
		Right(0).
		Bottom(0).
		Padding(0, 16, 8, 16).
		Justify(ui.Center).
		AlignItems(ui.End).
		ZIndex(45)

	outer.Children(func() {
		panel := ui.Column(c.Key("dash-library-panel")).
			Width(720).
			MaxWidthPercent(94).
			Radius(26).
			ClipY()
		var t float32
		if reduce {
			t = panel.Jump("dash-lib-open", target)
		} else {
			t = panel.AnimateTo("dash-lib-open", target, ui.Animation{
				Duration: 200 * time.Millisecond,
				Ease:     ui.CubicBezier(0.2, 0, 0, 1),
			})
		}
		t = clamp01F(t)
		panel.Height(peekH + (expandedH-peekH)*t)
		if c.Preferences().ReduceTransparency {
			panel.Background(cs.SurfaceContainerHigh).Border(1, cs.OutlineVariant.Alpha(0.5))
		} else {
			panel.Material(theme.FloatingComposerGlass(th, 26)).Border(1, cs.OutlineVariant.Alpha(0.45))
		}
		panel.Children(func() {
			header := ui.ButtonBase(c.Key("dash-library-header")).
				FillWidth().
				Shrink(0).
				FocusRing(false).
				Padding(7, 16, 12, 16).
				Radius(26).
				AlignItems(ui.Center).
				Gap(8).
				Label("组件库")
			header.Children(func() {
				ui.Box(c).Width(40).Height(4).Radius(2).Background(cs.OnSurfaceVariant.Alpha(0.45))
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(8).Children(func() {
					ui.Row(c).Gap(8).AlignItems(ui.Center).Children(func() {
						md3e.TitleText(c, "组件库", md3e.TextOptions{
							Role:       tokens.TitleMedium,
							Emphasized: true,
							Color:      cs.OnSurface,
						})
						if expanded {
							theme.MetricPill(c, fmt.Sprintf("%d", len(items)), theme.MetricPillOptions{
								ContainerColor: cs.PrimaryContainer,
								ContentColor:   cs.OnPrimaryContainer,
								TabularNums:    true,
							})
						}
					})
					if expanded {
						md3e.LabelText(c, "点击追加 · 长按拖入", md3e.TextOptions{
							Role:  tokens.LabelSmall,
							Color: cs.OnSurfaceVariant,
						})
					}
				})
			})
			if header.Clicked() && d.LibraryDragKey == "" {
				d.LibraryExpanded = !d.LibraryExpanded
			}

			// 收起时只保留把手和标题；长按拖拽期间仍保持内容挂载以持续接收指针事件。
			if d.LibraryExpanded || d.LibraryDragKey != "" {
				ui.Scroll(c.Key("dash-library-scroll")).
					FillWidth().
					Height(expandedH - peekH).
					Children(func() {
						ui.Column(c.Key("dash-library-inner")).FillWidth().Padding(0, 16, 14, 16).Gap(10).Children(func() {
							bento := ui.Grid(c.Key("dash-library-grid")).FillWidth().Gap(10)
							if md3e.WindowSizeClassOf(c) == md3e.WindowCompact {
								bento.ColumnTracks(ui.Fr(1))
							} else {
								bento.ColumnTracks(ui.Fr(1), ui.Fr(1))
							}
							bento.Children(func() {
								for _, key := range items {
									buildDashboardLibraryItem(c, s, th, key, summary, planData, noticesData)
								}
							})
						})
					})
			}
		})
	})
	_ = outer
}

func buildDashboardLibraryDragGhost(c *ui.Context, s *app.State, th *md3e.Theme) {
	d := &s.Dashboard
	if d.LibraryDragKey == "" {
		return
	}
	cs := th.Colors
	title := dashboardLibraryTitle(d.LibraryDragKey)
	left := clampF32(d.PointerX-110, 8, 99999)
	top := clampF32(d.PointerY-24, 8, 99999)
	chip := ui.Row(c.Key("dash-library-drag-ghost")).
		Absolute().
		Left(left).
		Top(top).
		Padding(8, 14, 8, 14).
		Radius(16).
		Background(cs.PrimaryContainer.Alpha(0.94)).
		Border(1, cs.Primary.Alpha(0.55)).
		ZIndex(80).
		Gap(6).
		AlignItems(ui.Center)
	chip.Children(func() {
		md3e.LabelText(c, "拖入概览页："+title, md3e.TextOptions{
			Role:       tokens.LabelMedium,
			Emphasized: true,
			Color:      cs.OnPrimaryContainer,
		})
	})
}

// ============================================================================
// 封面绘制与调整界面
// ============================================================================

func drawDashboardCoverHero(p *ui.Painter, r ui.Rect, bmp *ui.Bitmap, s *app.State, ink theme.SceneColors) {
	if bmp == nil || r.W <= 0 || r.H <= 0 {
		return
	}
	zoom, offsetX, offsetY := s.CoverRenderParams()
	iw, ih := ui.ImageSize(bmp)
	p.Clip(r, 0, func() {
		if iw > 0 && ih > 0 {
			scale := max(r.W/iw, r.H/ih) * max(zoom, 1)
			dw, dh := iw*scale, ih*scale
			spareX := max(float32(0), (dw-r.W)*0.5)
			spareY := max(float32(0), (dh-r.H)*0.5)
			x := r.X + (r.W-dw)*0.5 + clampF32(offsetX, -1, 1)*spareX
			y := r.Y + (r.H-dh)*0.5 + clampF32(offsetY, -1, 1)*spareY
			p.Image(bmp, ui.Rect{X: x, Y: y, W: dw, H: dh}, ui.FillBox)
		}
		// 左侧与底部柔和遮罩，保证问候文字与课程焦点在任意封面上都可读。
		p.FillGradient(r, ui.LinearGradient{
			Angle: 90,
			Stops: []ui.GradientStop{
				{Color: ink.Base.Alpha(0.72), At: 0},
				{Color: ink.Base.Alpha(0.42), At: 0.34},
				{Color: ink.Base.Alpha(0), At: 0.64},
			},
		}, 0)
		p.FillGradient(r, ui.LinearGradient{
			Angle: 180,
			Stops: []ui.GradientStop{
				{Color: ink.Base.Alpha(0), At: 0.58},
				{Color: ink.Base.Alpha(0.58), At: 0.88},
				{Color: ink.Base, At: 1},
			},
		}, 0)
	})
}

func buildDashboardCoverEditor(c *ui.Context, s *app.State, th *md3e.Theme) {
	d := &s.Dashboard
	cs := th.Colors
	panel := ui.Column(c.Key("dash-cover-editor")).
		Absolute().
		Bottom(16).
		Right(16).
		Width(380).
		MaxWidthPercent(92).
		Padding(16).
		Radius(26).
		Gap(8).
		ZIndex(60)
	if c.Preferences().ReduceTransparency {
		panel.Background(md3e.SurfaceColorForElevation(th, tokens.Level3)).Border(1, cs.OutlineVariant.Alpha(0.5))
	} else {
		panel.Material(theme.FloatingComposerGlass(th, 26)).Border(1, cs.OutlineVariant.Alpha(0.4))
	}
	panel.Children(func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(8).Children(func() {
			md3e.TitleText(c, "调整封面", md3e.TextOptions{
				Role:       tokens.TitleMedium,
				Emphasized: true,
				Color:      cs.OnSurface,
			})
			md3e.LabelText(c, "取消 / 返回自动保存", md3e.TextOptions{
				Role:  tokens.LabelSmall,
				Color: cs.OnSurfaceVariant,
			})
		})
		md3e.LabelText(c, "裁切与缩放", md3e.TextOptions{
			Role:       tokens.LabelMedium,
			Emphasized: true,
			Color:      cs.OnSurfaceVariant,
		})
		md3e.Slider(c.Key("dash-cover-zoom"), &d.CoverDraftZoom, 1, 3, md3e.SliderOptions{
			Label: "封面缩放",
			Step:  0.05,
		})
		md3e.Slider(c.Key("dash-cover-offset-x"), &d.CoverDraftOffsetX, -1, 1, md3e.SliderOptions{
			Label: "封面水平位置",
			Step:  0.05,
		})
		md3e.Slider(c.Key("dash-cover-offset-y"), &d.CoverDraftOffsetY, -1, 1, md3e.SliderOptions{
			Label: "封面垂直位置",
			Step:  0.05,
		})
		md3e.LabelText(c, fmt.Sprintf("顶部高度预览：%.0f DIP", d.CoverDraftExtra), md3e.TextOptions{
			Role:        tokens.LabelMedium,
			Color:       cs.OnSurfaceVariant,
			TabularNums: true,
		})
		md3e.Slider(c.Key("dash-cover-extra"), &d.CoverDraftExtra, 0, float64(app.DashboardHeaderMaxExtra), md3e.SliderOptions{
			Label: "顶部高度预览",
			Step:  2,
		})

		// 「恢复默认封面」与「莫奈取色」开关同一行。
		ui.Row(c.Key("dash-cover-monet-restore-row")).
			FillWidth().
			Justify(ui.SpaceBetween).
			AlignItems(ui.Center).
			Gap(8).
			Children(func() {
				ui.Row(c).Shrink(0).Gap(4).AlignItems(ui.Center).Children(func() {
					prev := d.CoverDraftMonet
					if md3e.Button(c.Key("dash-cover-monet-label"), "莫奈取色", md3e.ButtonOptions{
						Variant: md3e.ButtonText,
						Size:    tokens.SizeXS,
					}).Clicked() {
						d.CoverDraftMonet = !d.CoverDraftMonet
					}
					theme.LiquidGlassSwitch(c.Key("dash-cover-monet"), &d.CoverDraftMonet, md3e.SwitchOptions{
						Label: "封面莫奈取色",
					})
					if d.CoverDraftMonet != prev {
						s.ApplyDashboardCoverMonet(d.CoverDraftMonet)
					}
				})
				if md3e.Button(c.Key("dash-cover-restore-default"), "恢复默认封面", md3e.ButtonOptions{
					Variant:     md3e.ButtonOutlined,
					Size:        tokens.SizeXS,
					LeadingIcon: symbols.Refresh.Draw,
				}).Clicked() {
					s.RestoreDefaultDashboardCover()
				}
			})

		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(8).Children(func() {
			if md3e.Button(c.Key("dash-cover-reselect"), "重新选择封面", md3e.ButtonOptions{
				Variant:     md3e.ButtonText,
				Size:        tokens.SizeXS,
				LeadingIcon: symbols.Photo.Draw,
			}).Clicked() {
				s.PickDashboardCover()
			}
			ui.Row(c).Gap(8).AlignItems(ui.Center).Children(func() {
				if md3e.Button(c.Key("dash-cover-cancel"), "取消", md3e.ButtonOptions{
					Variant: md3e.ButtonText,
					Size:    tokens.SizeS,
				}).Clicked() {
					s.CommitDashboardCoverEditor()
				}
				if md3e.Button(c.Key("dash-cover-done"), "完成", md3e.ButtonOptions{
					Variant:     md3e.ButtonFilled,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.Check.Draw,
				}).Clicked() {
					s.CommitDashboardCoverEditor()
				}
			})
		})
	})
}
