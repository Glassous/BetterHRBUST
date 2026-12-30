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
	text, action, label := s.T("desktop.mascot.paletteText"), s.T("desktop.mascot.paletteAction"), s.T("desktop.mascot.paletteLabel")
	if tip == app.MascotTipExamRoom {
		text, action, label = s.T("desktop.mascot.roomText"), s.T("desktop.mascot.roomAction"), s.T("desktop.mascot.roomLabel")
	}
	if tip == app.MascotTipExamOverlap {
		text, action, label = s.MascotExamOverlapLabel(), s.T("desktop.mascot.overlapAction"), s.T("desktop.mascot.overlapLabel")
	}
	if tip == app.MascotTipAI {
		if s.CanUseAI() {
			text, action, label = s.T("desktop.mascot.aiReadyText"), s.T("desktop.mascot.aiReadyAction"), s.T("desktop.mascot.aiReadyLabel")
		} else {
			text, action, label = s.T("desktop.mascot.aiSetupText"), s.T("desktop.mascot.aiSetupAction"), s.T("desktop.mascot.aiSetupLabel")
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
			Role(ui.RoleGroup).Label(s.T("desktop.mascot.bubbleLabel")).AttachEdgeMargin(8)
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
					if md3e.IconButton(c.Key("tip-dismiss"), s.T("desktop.mascot.dismissLabel"), symbols.Close.Draw, md3e.IconButtonOptions{Variant: md3e.IconButtonStandard, Size: tokens.SizeS}).Clicked() {
						s.DismissMascotTip()
					}
				})
				ui.Row(c).FillWidth().Wrap().Gap(4).Children(func() {
					if md3e.Button(c.Key("tip-action"), action, md3e.ButtonOptions{Variant: md3e.ButtonTonal, Size: tokens.SizeS, Label: label}).Clicked() {
						s.OpenMascotTip(tip)
					}
					if md3e.Button(c.Key("tip-disable"), s.T("desktop.mascot.disable"), md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeS, Label: s.T("desktop.mascot.disableLabel")}).Clicked() {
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
	label := s.T("desktop.mascot.prefLabel")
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
