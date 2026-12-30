package ui

import (
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"
	"math"
)

func drawLandscape(p *ui.Painter, r ui.Rect, style string, night, day float32) {
	w, h := r.W, r.H
	if w <= 0 || h <= 0 {
		return
	}
	seed := (app.Appearance{Landscape: style}).Seed()
	if seed == "" {
		seed = "#5274a6"
	}
	shade := night
	if style == "stars" {
		shade = .58 + .42*night
	} else if style == "aurora" {
		shade = .25 + .75*night
	}
	sky := theme.LerpColor(ui.Hex(seed), ui.Hex("#0d1435"), shade)
	horizon := theme.LerpColor(theme.LerpColor(ui.Hex("#ffad83"), ui.Hex("#bfe5fa"), day), ui.Hex("#45366d"), shade)
	far := theme.LerpColor(sky, horizon, .4)
	ridge := theme.LerpColor(sky, ui.Hex("#0f2032"), .42)
	near := theme.LerpColor(ridge, ui.Hex("#091628"), .45)
	light := theme.LerpColor(ui.Hex("#ffefc4"), ui.Hex("#e0edff"), night)
	rect := func(x, y, dx, dy float32) ui.Rect { return ui.Rect{X: r.X + w*x, Y: r.Y + h*y, W: w * dx, H: h * dy} }
	poly := func(col ui.Color, v ...float32) {
		var path ui.Path
		path.MoveTo(r.X+v[0]*w, r.Y+v[1]*h)
		for i := 2; i < len(v); i += 2 {
			path.LineTo(r.X+v[i]*w, r.Y+v[i+1]*h)
		}
		path.Close()
		p.FillPath(&path, col)
	}
	disc := func(x, y, rad float32, col ui.Color) {
		rr := h * rad
		p.Fill(ui.Rect{X: r.X + w*x - rr, Y: r.Y + h*y - rr, W: rr * 2, H: rr * 2}, col, rr)
	}
	p.Clip(r, 0, func() {
		p.FillGradient(r, ui.LinearGradient{Angle: 180, Stops: []ui.GradientStop{{At: 0, Color: sky}, {At: .68, Color: horizon}, {At: 1, Color: ridge}}}, 0)
		if style == "stars" || night > .35 {
			for i := range 140 {
				disc(float32(i*73%157)/157, float32(i*i*37%109)/150, .002+float32(i%4)*.0013, scenicWhite.Alpha(.4+float32(i%5)*.1))
			}
		}
		for i := 8; i > 0; i-- {
			disc(.73, .43-day*.11, .086+float32(i)*.027, light.Alpha(.05))
		}
		disc(.73, .43-day*.11, .086, light)
		switch style {
		case "aurora":
			// Keep the left text area quiet and draw four low-cost static ribbons
			// using the existing normalized-coordinate scenic renderer.
			for j, color := range []ui.Color{ui.Hex("#79edb4"), ui.Hex("#3eb6dc"), ui.Hex("#c8adfa")} {
				phase := float64(j) * .54
				ys := func(x float32) float32 {
					return .15 + float32(j)*.042 + .076*float32(math.Sin(float64(x)*8-2+phase)) - .09*x
				}
				for _, layer := range []struct{ offset, width, alpha float32 }{{0, .105, .045}, {.016, .069, .09}, {.03, .034, .18}} {
					var points []float32
					for i := 0; i <= 32; i++ {
						u := float32(i) / 32
						x := .28 + .72*u
						points = append(points, x, ys(x)+layer.offset)
					}
					for i := 32; i >= 0; i-- {
						u := float32(i) / 32
						x := .28 + .72*u
						taper := float32(math.Sin(float64(u) * math.Pi))
						points = append(points, x, ys(x)+layer.offset+layer.width*taper)
					}
					poly(color.Alpha(layer.alpha*(.22+.78*night)), points...)
				}
			}
			poly(far, 0, .66, .14, .60, .30, .64, .49, .54, .62, .61, .78, .48, 1, .63, 1, 1, 0, 1)
			poly(light.Alpha(.68), .72, .555, .78, .48, .85, .554, .79, .53, .77, .55)
			poly(ridge, 0, .68, .26, .73, .53, .62, .83, .72, 1, .64, 1, 1, 0, 1)
			poly(near, 0, .84, .31, .79, .60, .86, 1, .76, 1, 1, 0, 1)
		case "meadow":
			// Three low-frequency rolling hills with subtly contrasting field rows.
			poly(theme.LerpColor(far, ui.Hex("#d8b26b"), .48*(1-night)), 0, .54, .17, .51, .36, .56, .57, .49, .79, .54, 1, .47, 1, 1, 0, 1)
			poly(theme.LerpColor(ridge, ui.Hex("#987039"), .48*(1-night)), 0, .67, .19, .60, .39, .67, .58, .59, .81, .65, 1, .60, 1, 1, 0, 1)
			poly(theme.LerpColor(near, ui.Hex("#755e32"), .4*(1-night)), 0, .80, .21, .72, .5, .79, .76, .71, 1, .77, 1, 1, 0, 1)
			for i := 0; i < 13; i++ {
				start := .46 + float32(i)*.045
				end := start + .04
				poly(light.Alpha(.07+.05*(1-night)), start, .81, end, .82, end+.095, 1, start+.055, 1)
			}
		case "coast":
			p.FillGradient(rect(0, .58, 1, .42), ui.LinearGradient{Angle: 180, Stops: []ui.GradientStop{{Color: far}, {At: 1, Color: ridge}}}, 0)
			for i := range 23 {
				x := .73 + .07*float32(math.Sin(float64(i)*7))
				p.Fill(rect(x-.04, .59+.015*float32(i), .08, .005), light.Alpha(.55), 0)
			}
			poly(light, .53, .69, .58, .44, .58, .69)
			poly(far, .59, .69, .59, .51, .63, .69)
			poly(near, .51, .71, .64, .71, .61, .745, .54, .745)
			poly(ridge, 0, .46, .16, .53, .4, .78, 0, .82)
			poly(near, 0, .68, .34, .84, .7, 1, 0, 1)
		case "city":
			for layer, col := range []ui.Color{far, ridge} {
				for i := range 22 {
					x := float32(i) / 21
					y := .73 + float32(layer)*.11 - float32((i*13+layer*11)%19)*.019
					p.Fill(rect(x, y, .043, 1-y), col, 0)
					if layer == 1 {
						for j := range 5 {
							if (i+j)%3 != 0 {
								p.Fill(rect(x+.009, y+.04+float32(j)*.036, .02, .011), light.Alpha(.32+.64*night), 0)
							}
						}
					}
				}
			}
			poly(near, .816, .95, .846, .5, .856, .17, .87, .5, .9, .95)
			disc(.857, .48, .046, near)
			p.Fill(rect(0, .94, 1, .06), near, 0)
		default:
			poly(far, 0, .6, .22, .42, .37, .55, .56, .32, .76, .63, .92, .4, 1, .48, 1, 1, 0, 1)
			if style == "mountain" {
				poly(light.Alpha(.85), .45, .454, .56, .32, .65, .46, .57, .41, .55, .45, .53, .4)
				poly(light.Alpha(.76), .85, .5, .92, .4, 1, .48, .93, .45, .92, .47, .9, .45)
			}
			poly(ridge, 0, .42, .28, .68, .46, .55, .64, .74, .89, .52, 1, .63, 1, 1, 0, 1)
			poly(near, 0, .66, .32, .83, .65, .77, 1, .58, 1, 1, 0, 1)
			if style == "forest" {
				for i := range 38 {
					x := float32(i) / 37
					y := .35 + .25*float32(math.Sin(float64(x)*math.Pi)) + float32(i*7%11)*.022
					for k := range 3 {
						dx := .03 + float32(k)*.009
						poly(near, x, y, x-dx, y+.24, x+dx, y+.24)
						y += .11
					}
				}
			}
			if style == "stars" {
				for i := range 3 {
					x, y := r.X+w*(.44+float32(i)*.21), r.Y+h*(.36-float32(i)*.06)
					p.Line(x, y, x+w*.1, y-h*.11, .005*h, light.Alpha(.7))
				}
			}
		}
		dark := ui.Hex("#101c33")
		p.FillGradient(r, ui.LinearGradient{Angle: 90, Stops: []ui.GradientStop{{Color: dark.Alpha(.68)}, {At: .78, Color: dark.Alpha(0)}}}, 0)
		p.FillGradient(r, ui.LinearGradient{Angle: 180, Stops: []ui.GradientStop{{At: .8, Color: dark.Alpha(0)}, {At: 1, Color: dark}}}, 0)
	})
}

func landscapeDialog(c *ui.Context, s *app.State) {
	d := &s.Dashboard
	if !d.LandscapeOpen {
		return
	}
	cs := md3e.CurrentTheme(c).Colors
	a := &d.Layout.Appearance
	theme.AlertDialog(c.Key("landscapes"), &d.LandscapeOpen, md3e.AlertDialogOptions{
		Headline: s.T("desktop.landscape.title"), Width: 660, DismissOnScrim: true, Confirm: &md3e.DialogAction{Label: s.T("desktop.common.done")},
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Wrap().Gap(10).Children(func() {
					for _, item := range app.Landscapes {
						selected := a.Landscape == item.ID || a.Landscape == "" && item.ID == "auto"
						title := item.Label
						color := cs.SurfaceContainerHigh
						if selected {
							title = "✓ " + title
							color = cs.PrimaryContainer
						}
						tile := ui.ButtonBase(c.Key("scene-" + item.ID)).Width(134).Background(color).Radius(theme.ScaledRadius(c, 16)).Clip().Role(ui.RoleButton).Label(item.Label)
						tile.Children(func() {
							ui.Column(c).FillWidth().Children(func() {
								if item.ID != "custom" {
									geometry := localScenicGeometry(tile)
									ui.Box(c).FillWidth().Height(68).Draw(func(p *ui.Painter, r ui.Rect) {
										if item.ID == "auto" {
											spec := s.DashboardSceneSpec()
											geometry.draw(p, r, spec, theme.ComputeSceneColors(spec), spec.FestivalID != "", 0)
										} else {
											drawLandscape(p, r, item.ID, .12, 1)
										}
									})
								} else if d.CoverBitmap != nil {
									md3e.Image(c, d.CoverBitmap, md3e.ImageOptions{Width: 134, Height: 68, Fit: ui.Cover, Label: s.T("desktop.landscape.savedCover")})
								} else {
									ui.Box(c).FillWidth().Height(68).Background(cs.SecondaryContainer).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
										ui.Box(c).Size(24, 24).Draw(func(p *ui.Painter, r ui.Rect) {
											symbols.Add.Draw(p, r, cs.OnSecondaryContainer)
										})
									})
								}
								ui.Box(c).Padding(8).Children(func() { md3e.TextWith(c, title, md3e.TextOptions{Role: tokens.LabelLarge, Color: cs.OnSurface}) })
							})
						})
						if tile.Clicked() {
							if item.ID == "custom" && d.Layout.CoverFile == "" {
								d.LandscapeOpen = false
							}
							s.ChooseLandscape(item.ID)
						}
					}
				})
				if a.Landscape == "custom" && d.Layout.CoverFile != "" {
					ui.Row(c).FillWidth().AlignItems(ui.Center).Justify(ui.SpaceBetween).Gap(14).Children(func() {
						md3e.TextWith(c, s.T("desktop.landscape.monet"), md3e.TextOptions{Role: tokens.BodyLarge})
						prev := d.Layout.CoverMonet
						el := theme.LiquidGlassSwitch(c.Key("scene-custom-monet"), &d.Layout.CoverMonet).Label(s.T("desktop.landscape.monet"))
						if prev != d.Layout.CoverMonet || el.Changed() {
							s.SetDashboardCoverMonet(d.Layout.CoverMonet)
						}
					})
				} else if a.Seed() != "" {
					appearanceSwitch(c, s, "scene-monet", s.T("desktop.landscape.monet"), &a.LandscapeMonet)
					md3e.BodyText(c, s.T("desktop.landscape.holidayTip"))
				}
			})
		},
	})
}
