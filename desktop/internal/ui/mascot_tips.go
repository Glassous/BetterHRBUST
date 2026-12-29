package ui

import (
	"time"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"
)

// An ordinary inline card: never overlays the timetable, requests focus,
// animates on a timer, or waits for a network response.
func buildMascotTip(c *ui.Context, s *app.State, route string) {
	if s.NavID != route {
		return
	} // An outgoing page in a transition must not consume the next page’s hint.
	tip := s.CurrentMascotTip(time.Now())
	if tip == app.NoMascotTip {
		return
	}
	text, action, label := "你知道吗？设置里可以换配色哦！", "去设置", "从理工娘提示打开配色设置"
	if tip == app.MascotTipAI {
		if s.CanUseAI() {
			text, action, label = "有调课需求？把通知交给我，你确认后我再改课表。", "打开 AI", "从理工娘提示打开 AI 助手"
		} else {
			text, action, label = "有调课需求？先配置 AI，我就能帮你整理通知。", "配置 AI", "从理工娘提示打开 AI 设置"
		}
	}
	cs := md3e.CurrentTheme(c).Colors
	ui.Row(c.Key("mascot-inline-tip")).FillWidth().MaxWidth(524).MinWidth(0).Gap(10).Padding(12, 16, 12, 16).Radius(theme.RadiusCard, theme.RadiusCard, theme.RadiusCard, 6).Background(cs.SurfaceContainer).Children(func() {
		if bmp := assets.AICopilotBitmap(); bmp != nil {
			md3e.Image(c.Key("tip-mascot"), bmp, md3e.ImageOptions{Width: 36, Height: 36, Fit: ui.Contain})
		}
		ui.Column(c).Grow(1).MinWidth(0).Gap(4).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
				md3e.TextWith(c, "理工娘的小提示", md3e.TextOptions{Role: tokens.LabelLarge, Color: cs.Primary})
				if md3e.IconButton(c.Key("tip-dismiss"), "关闭本条理工娘提示", symbols.Close.Draw, md3e.IconButtonOptions{Variant: md3e.IconButtonStandard, Size: tokens.SizeS}).Clicked() {
					s.DismissMascotTip()
				}
			})
			md3e.BodyText(c, text, md3e.TextOptions{Role: tokens.BodyMedium, Color: cs.OnSurface})
			ui.Row(c).FillWidth().Wrap().Gap(6).Children(func() {
				if md3e.Button(c.Key("tip-action"), action, md3e.ButtonOptions{Variant: md3e.ButtonTonal, Size: tokens.SizeS, Label: label}).Clicked() {
					s.OpenMascotTip(tip)
				}

				if md3e.Button(c.Key("tip-disable"), "不再提示", md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeS, Label: "关闭所有理工娘提示"}).Clicked() {
					s.SetMascotTipsEnabled(false)
				}
			})
		})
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
