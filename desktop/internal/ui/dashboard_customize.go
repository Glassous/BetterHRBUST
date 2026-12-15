package ui

import (
	"fmt"
	"math"
	"time"

	"github.com/Glassous/BetterHRBUST/core/query"
	liquidglass "github.com/Glassous/mygo-liquid-glass"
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

// dashboardDockEffects 返回与 Android dockGlass 对齐的液态玻璃效果参数。
func dashboardDockEffects() liquidglass.Effects {
	return liquidglass.Effects{
		Blur: 6,
		Lens: liquidglass.Lens{
			Height:              12,
			Amount:              28,
			Depth:               true,
			ChromaticAberration: true,
		},
		Color: liquidglass.VibrancyColorMatrix(),
	}
}

// dashboardDockTint 对齐 Android dockGlassTint：深色 SurfaceContainerHigh.Alpha(0.48)，浅色 SurfaceBright.Alpha(0.52)。
func dashboardDockTint(th *md3e.Theme) ui.Color {
	if th.Dark {
		return th.Colors.SurfaceContainerHigh.Alpha(0.48)
	}
	return th.Colors.SurfaceBright.Alpha(0.52)
}

// dashboardDockGlass 构建与 Android dockGlass 参数一致的液态玻璃材质。
func dashboardDockGlass(th *md3e.Theme, shape liquidglass.Shape) liquidglass.Glass {
	return liquidglass.Glass{
		Shape:   shape,
		Effects: dashboardDockEffects(),
		Surface: dashboardDockTint(th),
	}
}

// buildScenicCourseGlass 在有自定义封面时为课程预告区域叠加液态玻璃（对齐 Android CourseGlass）。
func buildScenicCourseGlass(c *ui.Context, s *app.State, th *md3e.Theme) {
	d := &s.Dashboard
	frameW, frameH := d.HeaderWidth, d.HeaderHeight
	if frameW <= 0 || frameH <= 0 {
		w, _ := c.Size()
		frameW = float32(w)
		frameH = 420
	}
	base := s.CoverCourseBaseColor(frameW, frameH)
	if base.A == 0 {
		base = theme.ComputeSceneColors(s.DashboardSceneSpec()).Base
	}
	tint := app.CourseGlassTint(base)
	reduceTrans := c.Preferences().ReduceTransparency
	effects := dashboardDockEffects()
	mainShape := liquidglass.Corners(0, 0, 36, 36)
	main := ui.Box(c.Key("dash-course-glass-background")).
		Absolute().Left(0).Right(0).Top(0).Bottom(0).ZIndex(0)
	if reduceTrans {
		main.Background(tint)
	} else {
		main.Material(liquidglass.Glass{
			Shape:   mainShape,
			Effects: effects,
			Surface: tint,
		})
	}
	black := ui.RGB(0, 0, 0)
	feather := ui.Box(c.Key("dash-course-glass-feather")).
		Absolute().Left(0).Right(0).Top(-56).Height(56).ZIndex(0).
		MaskLinearGradient(ui.LinearGradient{
			Angle: 180,
			Stops: []ui.GradientStop{
				{Color: ui.Transparent, At: 0},
				{Color: black.Alpha(0.16), At: 0.25},
				{Color: black.Alpha(0.84), At: 0.75},
				{Color: black, At: 1},
			},
		})
	if reduceTrans {
		feather.Background(tint)
	} else {
		feather.Material(liquidglass.Glass{
			Effects: effects,
			Surface: tint,
		})
	}
}

// buildDashboardNormalActions 在正常态概览右上角渲染液态玻璃三点按钮与卡片菜单；
// 已登录时右上角只有三点按钮，未登录额外保留一个轻量登录入口。
func buildDashboardNormalActions(c *ui.Context, s *app.State, th *md3e.Theme) {
	d := &s.Dashboard
	cs := th.Colors
	if !s.Snapshot.LoggedIn() {
		loginBtn := md3e.Button(c.Key("dash-login-btn"), "登录教务", md3e.ButtonOptions{
			Variant:     md3e.ButtonFilled,
			Size:        tokens.SizeS,
			LeadingIcon: symbols.VpnKey.Draw,
		})
		loginBtn.Absolute().Top(18).Right(76).ZIndex(60)
		if loginBtn.Clicked() {
			s.Navigate("login")
		}
	}

	reduceMotion := th.ReduceMotion || c.Preferences().ReduceMotion
	reduceTrans := c.Preferences().ReduceTransparency
	hasCover := dashboardHasCover(s)
	const (
		collapsedSize float32 = 48
		rowHeight     float32 = 52
		menuWidth     float32 = 216
		menuInset     float32 = 22
		switchGap     float32 = 18
	)
	rows := 2
	coverStart := float32(0.32)
	customizeStart := float32(0.32)
	if hasCover {
		rows = 3
		coverStart = 0.18
		customizeStart = 0.42
	}
	menuHeight := rowHeight*float32(rows) + 12

	shell := ui.Column(c.Key("dash-menu-shell")).
		Absolute().
		Top(18).
		Right(20).
		ZIndex(60)
	var p float32
	if reduceMotion {
		target := float32(0)
		if d.MenuOpen {
			target = 1
		}
		p = shell.Jump("dash-menu-open", target)
	} else if d.MenuOpen {
		p = shell.AnimateTo("dash-menu-open", 1, theme.SpringAnim(280, 0.78))
	} else {
		p = shell.AnimateTo("dash-menu-open", 0, theme.SpringAnim(480, 0.78))
	}
	p = clampF32(p, 0, 1)
	shapeRadius := 24 + 4*p
	shell.Width(collapsedSize + (menuWidth-collapsedSize)*p).
		Height(collapsedSize + (menuHeight-collapsedSize)*p).
		Radius(shapeRadius).
		Clip()
	if reduceTrans {
		shell.Background(cs.SurfaceContainerHigh).Border(1, cs.OutlineVariant.Alpha(0.5))
	} else {
		shell.Material(dashboardDockGlass(th, liquidglass.Rounded(shapeRadius)))
	}

	if d.MenuOpen || p > 0.02 {
		scrim := ui.ButtonBase(c.Key("dash-menu-scrim")).
			Absolute().Left(0).Top(0).Right(0).Bottom(0).
			FocusRing(false).
			Background(ui.RGBA(0, 0, 0, 0)).
			ZIndex(55).
			Label("关闭更多选项")
		if scrim.Clicked() {
			s.CloseDashboardMenu()
		}
	}

	rowOpacity := func(start float32) float32 {
		t := clampF32((p-start)/0.5, 0, 1)
		return t * t * (3 - 2*t)
	}
	shell.Children(func() {
		if p > 0.02 {
			ui.Column(c.Key("dash-menu-rows")).
				FillWidth().
				Padding(6, 0, 6, 0).
				ZIndex(1).
				Children(func() {
					addRow := func(key, text string, start float32) ui.Element {
						op := rowOpacity(start)
						row := ui.ButtonBase(c.Key(key)).
							FillWidth().
							Height(rowHeight).
							Padding(0, menuInset, 0, menuInset).
							FocusRing(false).
							Disabled(op <= 0.6).
							DimDisabled(false).
							Role(ui.RoleButton).
							Label(text).
							Opacity(op).
							Translate(0, -8*(1-op))
						if op <= 0.6 {
							row.Disabled(true).DimDisabled(false)
						}
						return row
					}
					coverLabel := "设置封面"
					if hasCover {
						coverLabel = "调整封面"
					}
					coverRow := addRow("dash-menu-cover", coverLabel, coverStart)
					coverRow.Children(func() {
						ui.Row(c).FillWidth().AlignItems(ui.Center).Children(func() {
							ui.Box(c).Grow(1).MinWidth(0).Children(func() {
								md3e.TextWith(c, coverLabel, md3e.TextOptions{Role: tokens.BodyLarge, Color: cs.OnSurface})
							})
						})
					})
					if coverRow.Clicked() {
						s.CloseDashboardMenu()
						if hasCover {
							s.OpenDashboardCoverEditor()
						} else {
							s.PickDashboardCover()
						}
					}

					if hasCover {
						prev := d.Layout.CoverMonet
						monetRow := addRow("dash-menu-monet", "莫奈取色", 0.30)
						monetRow.Children(func() {
							ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(switchGap).Children(func() {
								ui.Box(c).Grow(1).MinWidth(0).Children(func() {
									md3e.TextWith(c, "莫奈取色", md3e.TextOptions{Role: tokens.BodyLarge, Color: cs.OnSurface})
								})
								theme.LiquidGlassSwitch(c.Key("dash-menu-monet-switch"), &d.Layout.CoverMonet)
							})
						})
						if monetRow.Clicked() {
							d.Layout.CoverMonet = !d.Layout.CoverMonet
						}
						if d.Layout.CoverMonet != prev {
							s.SetDashboardCoverMonet(d.Layout.CoverMonet)
						}
					}

					customizeRow := addRow("dash-menu-customize", "自定义主页", customizeStart)
					customizeRow.Children(func() {
						ui.Row(c).FillWidth().AlignItems(ui.Center).Children(func() {
							ui.Box(c).Grow(1).MinWidth(0).Children(func() {
								md3e.TextWith(c, "自定义主页", md3e.TextOptions{Role: tokens.BodyLarge, Color: cs.OnSurface})
							})
						})
					})
					if customizeRow.Clicked() {
						s.EnterDashboardCustomize()
					}
				})
		}

		button := ui.ButtonBase(c.Key("dash-more-button")).
			Absolute().Top(0).Right(0).Size(collapsedSize, collapsedSize).
			FocusRing(false).
			Label("更多选项").
			ZIndex(2)
		if button.Clicked() {
			s.ToggleDashboardMenu()
		}
		iconAlpha := 1 - clampF32(p/0.32, 0, 1)
		button.Children(func() {
			ui.Box(c).Size(22, 22).Draw(func(p *ui.Painter, r ui.Rect) {
				symbols.MoreVert.Draw(p, r, cs.OnSurface.Alpha(iconAlpha))
			})
		})
		if !s.Snapshot.LoggedIn() || md3e.WindowSizeClassOf(c) == md3e.WindowCompact {
			guideAnchor(c, s, "sync", button)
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
// 顶部高度调节把手（自定义态长按后拖动；封面编辑态按下即可直接拖动）
// ============================================================================

func buildDashboardResizeHandle(c *ui.Context, s *app.State, cs tokens.ColorScheme, directDrag bool) ui.Element {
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
			text := "长按拖动调整顶部高度"
			if directDrag {
				text = "拖动调整顶部高度"
			}
			md3e.LabelText(c, text, md3e.TextOptions{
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
			if directDrag {
				d.HeaderPressOn = false
				d.HeaderPressMove = true
				d.HeaderResizing = true
				d.HeaderLastY = wy
				return true
			}
			d.HeaderPressOn = true
			d.HeaderPressAt = time.Time{}
			d.HeaderResizing = false
			d.HeaderPressMove = false
			d.HeaderLastY = wy
			return true
		case ui.InputPointerMove:
			if directDrag {
				if !d.HeaderResizing {
					return false
				}
				dy := wy - d.HeaderLastY
				d.HeaderLastY = wy
				if d.CoverEditorOpen {
					next := float32(d.CoverDraftExtra) + dy
					baseHeader := d.HeaderHeight - s.EffectiveDashboardHeaderExtra()
					maxExtra := app.DashboardCoverExtraMax(d.ViewportHeight, baseHeader)
					if next < 0 {
						next = 0
					} else if next > maxExtra {
						next = maxExtra
					}
					d.CoverDraftExtra = float64(next)
				} else if d.Customizing {
					d.DraftHeaderExtra = app.DashboardHeaderExtraClamp(d.DraftHeaderExtra + dy)
				}
				return true
			}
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
			d.HeaderPressMove = false
			return true
		}
		return false
	})
	return handle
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
	if r.W <= 0 || r.H <= 0 {
		return
	}
	zoom, offsetX, offsetY := s.CoverRenderParams()
	p.Clip(r, 0, func() {
		if bmp != nil {
			iw, ih := ui.ImageSize(bmp)
			if iw > 0 && ih > 0 {
				scale := max(r.W/iw, r.H/ih) * max(zoom, 1)
				dw, dh := iw*scale, ih*scale
				spareX := max(float32(0), (dw-r.W)*0.5)
				spareY := max(float32(0), (dh-r.H)*0.5)
				x := r.X + (r.W-dw)*0.5 + clampF32(offsetX, -1, 1)*spareX
				y := r.Y + (r.H-dh)*0.5 + clampF32(offsetY, -1, 1)*spareY
				p.Image(bmp, ui.Rect{X: x, Y: y, W: dw, H: dh}, ui.FillBox)
			}
		}
		drawDashboardCoverGradients(p, r, ink)
	})
}

// drawDashboardCoverGradients 绘制封面上的可读性暗角与底部渐变（静态图与动态媒体共用）。
func drawDashboardCoverGradients(p *ui.Painter, r ui.Rect, ink theme.SceneColors) {
	if r.W <= 0 || r.H <= 0 {
		return
	}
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
			{Color: ink.Base.Alpha(0.18), At: 0.76},
			{Color: ink.Base.Alpha(0.32), At: 0.92},
			{Color: ink.Base.Alpha(0.58), At: 1},
		},
	}, 0)
}

// buildDashboardCoverVideoLayer 在概览头部铺满动图 / 视频封面（位于文本与课程预告玻璃下方）。
func buildDashboardCoverVideoLayer(c *ui.Context, s *app.State, th *md3e.Theme, ink theme.SceneColors) {
	d := &s.Dashboard
	player := d.CoverPlayer
	if player == nil {
		return
	}
	layer := ui.Box(c.Key("dash-cover-media-layer")).
		Absolute().Left(0).Right(0).Top(0).Bottom(0).
		ZIndex(0).Clip().IgnoreInput(true)
	layer.Children(func() {
		fw, fh := d.HeaderWidth, d.HeaderHeight
		if fw <= 0 || fh <= 0 {
			fw = 1000
			fh = 420
		}
		iw, ih := float32(16), float32(9)
		if w, h := player.Size(); w > 0 && h > 0 {
			iw, ih = float32(w), float32(h)
		} else if d.CoverBitmap != nil {
			if w, h := ui.ImageSize(d.CoverBitmap); w > 0 && h > 0 {
				iw, ih = float32(w), float32(h)
			}
		}
		zoom, offsetX, offsetY := s.CoverRenderParams()
		z := max(zoom, 1)
		scale := max(fw/iw, fh/ih) * z
		dw, dh := iw*scale, ih*scale
		spareX := max(float32(0), (dw-fw)*0.5)
		spareY := max(float32(0), (dh-fh)*0.5)
		dx := clampF32(offsetX, -1, 1) * spareX
		dy := clampF32(offsetY, -1, 1) * spareY
		inner := ui.Box(c.Key("dash-cover-media-inner")).
			Fill().
			Translate(dx, dy).
			Scale(z, z).
			TransformOrigin(0.5, 0.5).
			IgnoreInput(true)
		inner.Children(func() {
			ui.Video(c.Key("dash-cover-video"), player).
				Fill().
				Fit(ui.Cover).
				IgnoreInput(true)
		})
	})
	layer.DrawOver(func(p *ui.Painter, r ui.Rect) {
		drawDashboardCoverGradients(p, r, ink)
	})
}

func buildCoverEditorAction(c *ui.Context, th *md3e.Theme, key, label string, height float32, primary bool) ui.Element {
	cs := th.Colors
	btn := ui.ButtonBase(c.Key(key)).
		Height(height).
		Radius(height / 2).
		FocusRing(false).
		Label(label)
	if c.Preferences().ReduceTransparency {
		bg := cs.SurfaceContainerHigh
		if primary {
			bg = cs.Primary
		}
		btn.Background(bg).Border(1, cs.OutlineVariant.Alpha(0.48))
	} else {
		tint := cs.SurfaceContainerHigh.Alpha(0.84)
		if primary {
			tint = cs.Primary.Alpha(0.94)
		}
		btn.Material(liquidglass.Glass{
			Shape:   liquidglass.CapsuleShape(),
			Effects: dashboardDockEffects(),
			Surface: tint,
		}).Border(1, cs.OutlineVariant.Alpha(0.48))
	}
	return btn
}

// buildDashboardCoverEditorOverlay 渲染与 Android CoverEditorOverlay 对齐的直接预览编辑覆盖层：
// 顶部把手固定在封面预览正下方，底部两行液态玻璃胶囊控件固定于视口、不随页面滚动。
func buildDashboardCoverEditorOverlay(c *ui.Context, s *app.State, th *md3e.Theme) {
	d := &s.Dashboard
	cs := th.Colors
	_, winH := c.Size()
	baseActionSize := float32(72)
	if winH < 480 {
		baseActionSize = 56
	}
	const (
		handleHeight float32 = 40
		handleGap    float32 = 14
		rowItemGap   float32 = 12
	)
	rowGap := float32(16)
	playbackHeight := float32(0)
	dynamicCover := app.DashboardCoverIsDynamic(d.Layout.CoverKind)
	// 动态封面额外显示「播放方式」行时压缩其他行高度，使总高度与静态封面两行保持一致。
	actionSize := baseActionSize
	if dynamicCover {
		playbackHeight = 38
		rowGap = 10
		if winH < 480 {
			playbackHeight = 34
			rowGap = 8
		}
		actionSize = (baseActionSize*2 + 16 - playbackHeight - rowGap*2) / 2
	}
	controlsHeight := baseActionSize*2 + 16
	overlayHeight := handleHeight + handleGap + controlsHeight
	viewH := d.ViewportHeight
	if viewH <= 0 {
		viewH = winH
	}
	headerH := d.HeaderHeight
	if headerH <= 0 {
		headerH = 320 + s.EffectiveDashboardHeaderExtra()
	}
	top := 20 + headerH
	if viewH > 0 {
		maxTop := viewH - overlayHeight - 12
		if maxTop < 0 {
			maxTop = 0
		}
		if top > maxTop {
			top = maxTop
		}
	}

	overlay := ui.Column(c.Key("dash-cover-editor-overlay")).
		Absolute().
		Left(0).
		Right(0).
		Top(top).
		AlignItems(ui.Center).
		Gap(handleGap).
		ZIndex(55)
	overlay.Children(func() {
		buildDashboardResizeHandle(c, s, cs, true)
		controls := ui.Column(c.Key("dash-cover-editor-controls")).
			Width(464).
			MaxWidthPercent(92).
			Gap(rowGap).
			AlignItems(ui.Center)
		controls.Children(func() {
			ui.Row(c.Key("dash-cover-editor-row-primary")).
				FillWidth().
				Gap(rowItemGap).
				AlignItems(ui.Center).
				Children(func() {
					cancel := buildCoverEditorAction(c, th, "dash-cover-cancel", "取消", actionSize, false).
						Grow(1).Basis(0)
					cancel.Children(func() {
						md3e.TextWith(c, "取消", md3e.TextOptions{Role: tokens.TitleMedium, Color: cs.OnSurface})
					})
					if cancel.Clicked() {
						s.CancelDashboardCoverEditor()
					}

					reselect := buildCoverEditorAction(c, th, "dash-cover-reselect", "重选", actionSize, false).
						Grow(1).Basis(0)
					reselect.Children(func() {
						md3e.TextWith(c, "重选", md3e.TextOptions{Role: tokens.TitleMedium, Color: cs.OnSurface})
					})
					if reselect.Clicked() {
						s.PickDashboardCover()
					}

					confirm := buildCoverEditorAction(c, th, "dash-cover-confirm", "确定", actionSize, true).
						Width(actionSize)
					iconSize := actionSize * 0.5
					confirm.Children(func() {
						ui.Box(c).Size(iconSize, iconSize).Draw(func(p *ui.Painter, r ui.Rect) {
							symbols.Check.Draw(p, r, cs.OnPrimary)
						})
					})
					if confirm.Clicked() {
						s.CommitDashboardCoverEditor()
					}
				})

			if dynamicCover {
				playback := ui.Row(c.Key("dash-cover-playback-row")).
					FillWidth().
					Height(playbackHeight).
					FocusRing(false).
					Padding(0, 16, 0, 6).
					Gap(8).
					AlignItems(ui.Center).
					Radius(playbackHeight / 2)
				if c.Preferences().ReduceTransparency {
					playback.Background(cs.SurfaceContainerHigh).Border(1, cs.OutlineVariant.Alpha(0.48))
				} else {
					playback.Material(liquidglass.Glass{
						Shape:   liquidglass.CapsuleShape(),
						Effects: dashboardDockEffects(),
						Surface: cs.SurfaceContainerHigh.Alpha(0.84),
					}).Border(1, cs.OutlineVariant.Alpha(0.48))
				}
				playback.Children(func() {
					md3e.LabelText(c, "播放方式", md3e.TextOptions{
						Role:  tokens.LabelMedium,
						Color: cs.OnSurfaceVariant,
					})
					ui.Box(c).Grow(1)
					for _, item := range []struct {
						key, label, value string
					}{
						{"dash-cover-playback-once", "播完停止", app.DashboardCoverPlaybackOnce},
						{"dash-cover-playback-loop", "循环播放", app.DashboardCoverPlaybackLoop},
					} {
						selected := app.NormalizeDashboardCoverPlayback(d.CoverDraftPlayback) == item.value
						opt := ui.ButtonBase(c.Key(item.key)).
							Height(playbackHeight-10).
							Padding(0, 12, 0, 10).
							Radius((playbackHeight - 10) / 2).
							FocusRing(false).
							Label(item.label)
						if selected {
							opt.Background(cs.Primary)
						}
						color := cs.OnSurface
						if selected {
							color = cs.OnPrimary
						}
						opt.Children(func() {
							md3e.LabelText(c, item.label, md3e.TextOptions{
								Role:       tokens.LabelMedium,
								Emphasized: selected,
								Color:      color,
							})
						})
						if opt.Clicked() {
							d.CoverDraftPlayback = item.value
							s.EnsureDashboardCoverPlayer()
						}
					}
				})
			}

			ui.Row(c.Key("dash-cover-editor-row-secondary")).
				FillWidth().
				Gap(rowItemGap).
				AlignItems(ui.Center).
				Children(func() {
					prevMonet := d.CoverDraftMonet
					monet := buildCoverEditorAction(c, th, "dash-cover-monet-row", "莫奈取色", actionSize, false).
						Grow(1.25).Basis(0).Padding(0, 18, 0, 14)
					monet.Children(func() {
						ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(10).Children(func() {
							ui.Box(c).Grow(1).MinWidth(0).Children(func() {
								md3e.TextWith(c, "莫奈取色", md3e.TextOptions{Role: tokens.TitleMedium, Color: cs.OnSurface})
							})
							theme.LiquidGlassSwitch(c.Key("dash-cover-monet"), &d.CoverDraftMonet)
						})
					})
					if monet.Clicked() {
						d.CoverDraftMonet = !d.CoverDraftMonet
					}
					if d.CoverDraftMonet != prevMonet {
						s.ApplyDashboardCoverMonet(d.CoverDraftMonet)
					}

					restore := buildCoverEditorAction(c, th, "dash-cover-restore-default", "恢复默认", actionSize, false).
						Grow(0.95).Basis(0)
					restore.Children(func() {
						md3e.TextWith(c, "恢复默认", md3e.TextOptions{Role: tokens.TitleMedium, Color: cs.OnSurface})
					})
					if restore.Clicked() {
						s.RestoreDefaultDashboardCover()
					}
				})
		})
	})
}
