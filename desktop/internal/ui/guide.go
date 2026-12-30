package ui

import (
	"fmt"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/tokens"
	"math"
	"runtime"
	"time"
)

// Use the control's actual transformed bounds, including the sidebar's current width.
// Recenter only on entry so the user can scroll the page freely afterwards.
func guideAnchor(c *ui.Context, s *app.State, id string, el ui.Element) {
	g := &s.Guide
	if !g.Active {
		return
	}
	step := app.GuideSteps[g.Index]
	want := step.ID
	if s.NavID != step.Nav {
		want = "nav-" + step.Nav
	}
	if id != want {
		return
	}
	g.Target = el.Bounds()
	if g.Reveal {
		opts := ui.ScrollIntoViewOptions{Block: ui.ScrollCenter}
		if !s.ReduceMotion && !c.Preferences().ReduceMotion {
			opts.Animation = &ui.Smooth
		}
		el.ScrollIntoView(opts)
		g.Reveal = false
		c.AnimationFrame()
	}
}

func buildGuidedShell(c *ui.Context, s *app.State, th *md3e.Theme) {
	g := &s.Guide
	reduced := s.ReduceMotion || c.Preferences().ReduceMotion
	if !g.Active {
		buildShell(c, s, th)
		if !g.Celebration.IsZero() {
			guideFinish(c, s, th, reduced)
		}
		return
	}
	if g.Started.IsZero() {
		g.Started = c.Now()
	}
	g.Target = ui.Rect{}
	ui.Column(c.Key("guide-layout")).Fill().Children(func() {
		ui.Box(c.Key("guide-stage")).Grow(1).MinHeight(0).FillWidth().Clip().Children(func() {
			buildShell(c, s, th)
			if !g.Active {
				return
			}
			elapsed := float32(c.Now().Sub(g.Started).Seconds())
			enter, pulse := float32(1), float32(0)
			if !reduced && elapsed < 2.4 {
				enter = 1 - float32(math.Pow(float64(max(0, 1-elapsed/0.35)), 3))
				pulse = float32(math.Pow(math.Sin(float64(elapsed)*math.Pi/1.2), 2))
				c.AnimationFrame()
			}
			target := g.Target
			ui.Box(c.Key("guide-shade")).Absolute().Top(0).Bottom(0).Left(0).Right(0).IgnoreInput(true).Draw(func(p *ui.Painter, r ui.Rect) {
				drawGuideSpot(p, r, target, th.Colors.PrimaryContainer, enter, pulse)
			})
		})
		if g.Active {
			guidePanel(c, s, th, reduced)
		}
	})
}

func drawGuideSpot(p *ui.Painter, r, t ui.Rect, glow ui.Color, enter, pulse float32) {
	// Extend the shade across the entire stage, including the top bar.
	top := r.Y
	bottom := r.Y + r.H
	right := r.X + r.W
	pad := 5 + 12*(1-enter)
	x0, x1 := max(r.X, t.X-pad), min(right, t.X+t.W+pad)
	y0, y1 := max(top, t.Y-pad), min(bottom, t.Y+t.H+pad)
	if t.W <= 0 || t.H <= 0 || x1 <= x0 || y1 <= y0 {
		return
	}
	shade := ui.RGBA(7, 11, 22, 0.46+0.16*enter)
	p.Fill(ui.Rect{X: r.X, Y: top, W: r.W, H: y0 - top}, shade, 0)
	p.Fill(ui.Rect{X: r.X, Y: y1, W: r.W, H: bottom - y1}, shade, 0)
	p.Fill(ui.Rect{X: r.X, Y: y0, W: x0 - r.X, H: y1 - y0}, shade, 0)
	p.Fill(ui.Rect{X: x1, Y: y0, W: right - x1, H: y1 - y0}, shade, 0)
	focus := ui.Rect{X: x0, Y: y0, W: x1 - x0, H: y1 - y0}
	p.Stroke(focus, glow.Alpha(0.32+0.2*pulse), 16, 7+7*pulse)
	p.Stroke(focus, ui.RGB(255, 255, 255), 16, 2.5)
}

func guidePanel(c *ui.Context, s *app.State, th *md3e.Theme, reduced bool) {
	g := &s.Guide
	step := app.GuideSteps[g.Index]
	cs := th.Colors
	w, _ := c.Size()
	waiting := s.NavID != step.Nav
	title, hint := app.LocalizedGuideStep(s.Locale(), step)
	if waiting {
		navTitle := s.NavTitle(step.Nav)
		title = s.T("desktop.guide.openTitle", "page", navTitle)
		hint = s.T("desktop.guide.openHint")
		if md3e.WindowSizeClassOf(c) == md3e.WindowCompact {
			hint = s.T("desktop.guide.openHintCompact")
		}
	} else if step.ID == "assistant" {
		shortcut := "Ctrl + J"
		if runtime.GOOS == "darwin" {
			shortcut = "⌘ J"
		}
		hint += s.T("desktop.guide.assistantShortcut", "shortcut", shortcut)
	} else if step.ID == "sync" {
		if !s.Snapshot.LoggedIn() {
			hint = s.T("desktop.guide.syncHintOffline")
		} else if md3e.WindowSizeClassOf(c) != md3e.WindowCompact {
			hint = s.T("desktop.guide.syncHintOnline")
		} else {
			hint = s.T("desktop.guide.syncHintCompact")
		}
	}
	panel := ui.Column(c.Key("guide-panel")).FillWidth().Shrink(0).Background(cs.SurfaceContainerLow).Padding(16, 24, 18, 24).Gap(12)
	progress := float32(g.Index+1) / float32(len(app.GuideSteps))
	if !reduced {
		progress = panel.AnimateTo("guide-progress", progress, ui.Animation{Duration: 300 * time.Millisecond, Ease: sidebarEase})
	}
	panel.Children(func() {
		ui.Box(c).FillWidth().Height(4).Radius(2).Background(cs.SurfaceContainerHighest).DrawOver(func(p *ui.Painter, r ui.Rect) {
			r.W *= progress
			p.Fill(r, cs.Primary, 2)
		})
		row := ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(18)
		if w < 860 {
			row = ui.Column(c).FillWidth().Gap(12)
		}
		row.Children(func() {
			block := ui.Row(c).Gap(14).AlignItems(ui.Center).MinWidth(0)
			if w >= 860 {
				block.Grow(1)
			} else {
				block.FillWidth()
			}
			block.Children(func() {
				ui.Box(c).Padding(9, 14, 9, 14).Radius(22).Background(cs.PrimaryContainer).Shrink(0).Children(func() {
					md3e.TextWith(c, fmt.Sprintf("%d / %d", g.Index+1, len(app.GuideSteps)), md3e.TextOptions{Role: tokens.LabelLarge, Emphasized: true, Color: cs.OnPrimaryContainer, TabularNums: true})
				})
				copyBlock := ui.Column(c).MinWidth(0).Grow(1).Gap(3)
				if !reduced {
					t := min(1, float32(c.Now().Sub(g.Started).Seconds())/0.24)
					copyBlock.Translate(0, 9*(1-t)*(1-t)).Opacity(0.5 + 0.5*t)
				}
				copyBlock.Children(func() {
					md3e.TextWith(c, title, md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true, Color: cs.OnSurface})
					md3e.TextWith(c, hint, md3e.TextOptions{Role: tokens.BodyMedium, Color: cs.OnSurfaceVariant})
				})
			})
			actions := ui.Row(c).AlignItems(ui.Center).Justify(ui.End).Gap(8).Wrap().Shrink(0)
			if w < 860 {
				actions.FillWidth()
			}
			actions.Children(func() {
				buildLanguageSelector(c, s, "guide-language-select", languageSelectorOptions{Compact: true, MinWidth: 184})
				btn := func(key, label string, options md3e.ButtonOptions) bool {
					options.Size = tokens.SizeS
					return md3e.Button(c.Key("guide-"+key), label, options).Clicked()
				}
				if btn("exit", s.T("desktop.guide.exit"), md3e.ButtonOptions{Variant: md3e.ButtonText}) {
					s.EndGuide()
					return
				}
				if g.Index > 0 && btn("prev", s.T("desktop.guide.prev"), md3e.ButtonOptions{Variant: md3e.ButtonOutlined}) {
					s.MoveGuide(-1)
					return
				}
				if waiting {
					if btn("skip", s.T("desktop.guide.skipLater"), md3e.ButtonOptions{Variant: md3e.ButtonText}) {
						s.MoveGuide(1)
						return
					}
					if btn("open", s.T("desktop.guide.openBtn", "page", s.NavTitle(step.Nav)), md3e.ButtonOptions{Variant: md3e.ButtonFilled}) {
						s.Navigate(step.Nav)
					}
					return
				}
				last := g.Index == len(app.GuideSteps)-1
				label := s.T("desktop.guide.next")
				if last {
					label = s.T("desktop.guide.finish")
				}
				if btn("next", label, md3e.ButtonOptions{Variant: md3e.ButtonFilled}) {
					s.MoveGuide(1)
					if last && !reduced {
						s.Guide.CelebrationAtlas = assets.DecodeGuideAtlas()
						s.Guide.Celebration = c.Now()
					}
				}
			})
		})
	})
}

// The atlas keeps the 53 poses and exposure times of the mobile celebration.
// Each animated finish owns its atlas. Reduced motion skips decoding.
func guideFinish(c *ui.Context, s *app.State, th *md3e.Theme, reduced bool) {
	atlas := s.Guide.CelebrationAtlas
	ms := c.Now().Sub(s.Guide.Celebration).Milliseconds()
	if reduced || ms >= 3800 {
		s.Guide.Celebration = time.Time{}
		s.Guide.CelebrationAtlas = nil
		return
	}
	c.AnimationFrame()
	times := [...]int64{40, 30, 30, 30, 55, 30, 30, 30, 40, 28, 28, 28, 28, 56, 28, 28, 28, 28, 28, 28, 160, 42, 42, 42, 42, 42, 42, 55, 42, 42, 60, 42, 42, 42, 42, 55, 42, 42, 42, 42, 60, 42, 42, 42, 42, 65, 42, 42, 240, 42, 110, 42, 620}
	frame := 0
	for rest := ms; frame < len(times)-1 && rest >= times[frame]; frame++ {
		rest -= times[frame]
	}
	cs := th.Colors
	alpha := min(1, float32(ms)/180, float32(3800-ms)/330)
	veil := ui.ButtonBase(c.Key("guide-finish")).Absolute().Top(0).Left(0).Right(0).Bottom(0).Label("关闭导览动画").Background(ui.RGBA(7, 11, 22, 0.7)).Opacity(alpha).Justify(ui.Center).AlignItems(ui.Center)
	veil.Children(func() {
		ui.Column(c).AlignItems(ui.Center).Gap(10).Padding(16, 32, 24, 32).Radius(32).Background(cs.SurfaceContainerLow).Children(func() {
			_, h := c.Size()
			side := min(240, max(76, h-230))
			ui.Box(c).Size(side, side).Draw(func(p *ui.Painter, r ui.Rect) {
				for i := 0; i < 14; i++ {
					a := float64(i) * 2 * math.Pi / 14
					q := float32((ms+int64(i*127))%1200) / 1200
					d := (0.34 + 0.22*q) * side
					x := r.X + side/2 + d*float32(math.Cos(a))
					y := r.Y + side/2 + d*float32(math.Sin(a))
					ink := cs.Primary.Alpha(1 - q)
					p.Fill(ui.Rect{X: x - 1, Y: y - 5, W: 2, H: 10}, ink, 1)
					p.Fill(ui.Rect{X: x - 4, Y: y - 1, W: 8, H: 2}, ink, 1)
				}
				if atlas != nil {
					p.ImageRegion(atlas, ui.Rect{X: float32(frame%8) * 256, Y: float32(frame/8) * 256, W: 256, H: 256}, r, ui.ImageOptions{})
				}
			})
			md3e.TextWith(c, "准备好啦！", md3e.TextOptions{Role: tokens.HeadlineSmall, Emphasized: true, Color: cs.Primary})
			md3e.BodyText(c, "和理工娘一起，开启校园新日常。", md3e.TextOptions{Role: tokens.BodyMedium, Color: cs.OnSurface})
		})
	})
	if veil.Clicked() || c.Shortcut(0, ui.KeyEscape) {
		s.Guide.Celebration = time.Time{}
		s.Guide.CelebrationAtlas = nil
	}
}
