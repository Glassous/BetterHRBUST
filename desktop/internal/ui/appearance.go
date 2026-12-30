package ui

import (
	"fmt"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"
)

func appearanceSwitch(c *ui.Context, s *app.State, key, label string, value *bool) {
	ui.Row(c).FillWidth().AlignItems(ui.Center).Justify(ui.SpaceBetween).Gap(14).Children(func() {
		md3e.TextWith(c, label, md3e.TextOptions{Role: tokens.BodyLarge})
		before := *value
		el := theme.LiquidGlassSwitch(c.Key(key), value).Label(label)
		if before != *value || el.Changed() {
			s.SaveAppearance()
		}
	})
}

func appearanceSlider(c *ui.Context, s *app.State, key, label string, value *float64, lo, hi float64) {
	format := func(v float64) string { return fmt.Sprintf("%.1f%%", v*100) }
	ui.Row(c).FillWidth().AlignItems(ui.Center).Justify(ui.SpaceBetween).Children(func() {
		md3e.TextWith(c, label+"   "+format(*value), md3e.TextOptions{Role: tokens.TitleMedium, TabularNums: true})
		if md3e.Button(c.Key(key+"-reset"), "默认 100%", md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeS}).Clicked() {
			*value = 1
			s.SaveAppearance()
		}
	})
	before := *value
	slider := md3e.Slider(c.Key(key), value, lo, hi, md3e.SliderOptions{Label: label, FormatLabel: format}).FillWidth()
	if before != *value || slider.Changed() {
		s.AppearanceDirty = true
	}
	if slider.Pressed() {
		s.AppearanceDragging = true
	}
}

func appearancePreview(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	a := s.Dashboard.Layout.Appearance
	style := a.Landscape
	if a.Seed() == "" {
		style = "mountain"
	}
	white := ui.Hex("#ffffff")
	radius := theme.ScaledRadius(c, theme.RadiusCard)
	ui.Column(c.Key("interface-preview")).FillWidth().MinHeight(320).Justify(ui.SpaceBetween).Gap(24).Padding(26).
		Radius(radius).Clip().Draw(func(p *ui.Painter, r ui.Rect) { p.Clip(r, radius, func() { drawLandscape(p, r, style, .08, .46) }) }).
		Children(func() {
			ui.Column(c).Gap(4).Children(func() {
				md3e.TextWith(c, "早上好", md3e.TextOptions{Role: tokens.HeadlineSmall, Emphasized: true, Color: white})
				md3e.TextWith(c, "第 8 周　星期三", md3e.TextOptions{Role: tokens.BodyMedium, Color: white})
			})
			bg := cs.Surface
			if !a.PowerSaving {
				bg = bg.Alpha(.88)
			}
			ui.Column(c).FillWidth().MaxWidth(480).Gap(8).Padding(18).Background(bg).Radius(th.Shapes.Large).Children(func() {
				ui.Row(c).Wrap().AlignItems(ui.Center).Gap(12).Children(func() {
					ui.Box(c).Background(cs.PrimaryContainer).Radius(theme.RadiusPill).Padding(4, 12, 4, 12).Children(func() {
						md3e.TextWith(c, "下一节课", md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.OnPrimaryContainer})
					})
					md3e.TextWith(c, "08:00 – 09:40", md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.OnSurface})
				})
				md3e.TextWith(c, "计算机组成原理", md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true, Color: cs.OnSurface})
				ui.Box(c).FillWidth().Background(cs.SurfaceContainerHigh).Radius(th.Shapes.Small).Padding(8, 12, 8, 12).Children(func() {
					md3e.TextWith(c, "西区 · 1 号教学楼 A302", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurface})
				})
			})
		})
}

func buildAppearanceView(c *ui.Context, s *app.State) {
	a := &s.Dashboard.Layout.Appearance
	s.AppearanceDragging = false
	pageContainer(c, &s.AppearanceScroll, func() {
		ui.Row(c).FillWidth().Wrap().AlignItems(ui.Center).Gap(12).Children(func() {
			if md3e.Button(c.Key("appearance-back"), "返回设置", md3e.ButtonOptions{Variant: md3e.ButtonText, LeadingIcon: symbols.ArrowBack.Draw}).Clicked() || c.Shortcut(0, ui.KeyEscape) && !s.ConfirmAppearanceReset {
				s.Navigate("settings")
			}
			md3e.TextWith(c, "界面设置", md3e.TextOptions{Role: tokens.HeadlineMedium, Emphasized: true})
		})
		appearancePreview(c, s)
		theme.TonalSurfaceCard(c.Key("appearance-controls"), func() {
			ui.Column(c).FillWidth().Gap(8).Children(func() {
				appearanceSlider(c, s, "font-scale", "字号", &a.Font, .75, 1.5)
				appearanceSlider(c, s, "radius-scale", "圆角", &a.Radius, 0, 2)
				appearanceSwitch(c, s, "energy-saving", "节能模式", &a.PowerSaving)
				appearanceSwitch(c, s, "settings-reduce-motion", "减少动态效果", &a.ReduceMotion)
				buildMascotTipsPreference(c, s)
			})
		})
		if md3e.Button(c.Key("appearance-reset"), "恢复默认外观", md3e.ButtonOptions{Variant: md3e.ButtonOutlined}).Clicked() {
			s.ConfirmAppearanceReset = true
		}
	})
	if s.AppearanceDirty && !s.AppearanceDragging {
		s.AppearanceDirty = false
		s.SaveAppearance()
	}
	theme.AlertDialog(c.Key("appearance-confirm"), &s.ConfirmAppearanceReset, md3e.AlertDialogOptions{
		Headline: "恢复默认外观？", SupportingText: "恢复原有界面配色、自动风景、默认字号、圆角、助手头像与名称，关闭节能模式。保留封面及裁切位置。", DismissOnScrim: true,
		Confirm: &md3e.DialogAction{Label: "恢复默认", OnClick: s.ResetAppearance}, Dismiss: &md3e.DialogAction{Label: "取消"},
	})
}
