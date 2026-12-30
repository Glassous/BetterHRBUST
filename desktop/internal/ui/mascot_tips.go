package ui

import (
	"time"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"
)

// Render immediately beside the actual assistant trigger. This small overlay has
// no scrim or modal focus trap; the rest of the page can still be used normally.
func buildMascotSpeech(c *ui.Context, s *app.State, anchor ui.Element, above bool) {
	w, h := c.Size()
	// Keep the bubble out of unusually short windows. Do not consume its turn
	// when there is insufficient space for the real avatar and all controls.
	if w < 300 || h < 360 || !anchor.Valid() {
		return
	}
	tip := s.CurrentMascotTip(time.Now())
	if tip == app.NoMascotTip {
		return
	}
	text, action, label := "设置里可以换配色哦！", "去设置", "从理工娘提示打开配色设置"
	if tip == app.MascotTipExamRoom {
		text, action, label = "今明两天有场考试，日程里还没写考场。出发前记得再看一眼。", "看考试日程", "从理工娘提示打开考试日程"
	}
	if tip == app.MascotTipExamOverlap {
		text, action, label = s.MascotExamOverlapLabel(), "核对考试日程", "从理工娘提示核对考试时间"
	}
	if tip == app.MascotTipAI {
		if s.CanUseAI() {
			text, action, label = "有调课通知？交给我，确认后再改课表。", "打开 AI", "从理工娘提示打开 AI 助手"
		} else {
			text, action, label = "要调课？配好 AI，我帮你整理通知。", "配置 AI", "从理工娘提示打开 AI 设置"
		}
	}
	cs := md3e.CurrentTheme(c).Colors
	bg, fg := cs.SecondaryContainer, cs.OnSecondaryContainer
	width := float32(248)
	if !above {
		width = 280
	}
	width = min(width, w-20)
	ui.Overlay(c, func() {
		bubble := ui.Column(c.Key("mascot-speech-bubble")).Width(width).MaxWidth(w - 20).
			Role(ui.RoleGroup).Label("理工娘的小提示").AttachEdgeMargin(8)
		if above {
			bubble.AttachTo(anchor, ui.AnchorTopRight, ui.AnchorBottomRight)
		} else {
			bubble.AttachTo(anchor, ui.AnchorBottomRight, ui.AnchorTopRight)
		}
		// The tail points to the center of the real 40 DIP avatar button.
		tail := func(up bool) {
			ui.Row(c).FillWidth().Height(10).Shrink(0).Justify(ui.End).Padding(0, 11, 0, 0).IgnoreInput(true).Children(func() {
				ui.Box(c).Size(18, 10).Draw(func(p *ui.Painter, r ui.Rect) {
					var path ui.Path
					if up {
						path.MoveTo(r.X, r.Y+r.H)
						path.LineTo(r.X+r.W/2, r.Y)
						path.LineTo(r.X+r.W, r.Y+r.H)
					} else {
						path.MoveTo(r.X, r.Y)
						path.LineTo(r.X+r.W/2, r.Y+r.H)
						path.LineTo(r.X+r.W, r.Y)
					}
					path.Close()
					p.FillPath(&path, bg)
				})
			})
		}
		bubble.Children(func() {
			if !above {
				tail(true)
			}
			ui.Column(c.Key("mascot-speech-body")).FillWidth().MinWidth(0).Gap(5).Padding(9, 12, 10, 12).
				Background(bg).Radius(18).Children(func() {
				ui.Row(c).FillWidth().AlignItems(ui.Start).Gap(2).Children(func() {
					md3e.BodyText(c, text, md3e.TextOptions{Role: tokens.BodyMedium, Color: fg}).Grow(1).MinWidth(0)
					if md3e.IconButton(c.Key("tip-dismiss"), "关闭本条理工娘提示", symbols.Close.Draw, md3e.IconButtonOptions{Variant: md3e.IconButtonStandard, Size: tokens.SizeS}).Clicked() {
						s.DismissMascotTip()
					}
				})
				ui.Row(c).FillWidth().Wrap().Gap(4).Children(func() {
					if md3e.Button(c.Key("tip-action"), action, md3e.ButtonOptions{Variant: md3e.ButtonTonal, Size: tokens.SizeS, Label: label}).Clicked() {
						s.OpenMascotTip(tip)
					}
					if md3e.Button(c.Key("tip-disable"), "不再提示", md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeS, Label: "关闭所有理工娘提示"}).Clicked() {
						s.SetMascotTipsEnabled(false)
					}
				})
			})
			if above {
				tail(false)
			}
		})
		if bubble.OverlayShortcut(0, ui.KeyEscape) {
			s.DismissMascotTip()
		}
	})
}

func buildMascotTipsPreference(c *ui.Context, s *app.State) {
	const label = "理工娘偶尔提示"
	enabled := s.MascotTipsEnabled()
	before := enabled
	ui.Row(c).FillWidth().AlignItems(ui.Center).Justify(ui.SpaceBetween).Children(func() {
		md3e.TextWith(c, label, md3e.TextOptions{Role: tokens.BodyLarge})
		theme.LiquidGlassSwitch(c.Key("appearance-mascot-tips"), &enabled).Label(label)
	})
	if enabled != before {
		s.SetMascotTipsEnabled(enabled)
	}
}
