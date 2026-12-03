package theme

import (
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/tokens"
)

// AlertDialog 构建无内部分割线、高度自适应且限制最大高度的 MD3E 弹窗。
// 短内容按实际高度紧凑包裹，长内容在最大高度内平滑滚动，替代带固定三段式和分割线的 md3e.AlertDialog。
func AlertDialog(c *ui.Context, open *bool, opts ...md3e.AlertDialogOptions) ui.Element {
	if len(opts) > 1 {
		panic("theme: AlertDialog takes at most one AlertDialogOptions")
	}
	var o md3e.AlertDialogOptions
	if len(opts) == 1 {
		o = opts[0]
	}
	anchor := ui.Box(c).Size(0, 0)
	if open == nil || !*open {
		return anchor
	}

	th := md3e.CurrentTheme(c)
	cs := th.Colors
	w := o.Width
	if w <= 0 {
		w = 360
	}
	label := o.Label
	if label == "" {
		label = o.Headline
	}
	panelRadius := th.Shapes.Radius(tokens.ShapeExtraLarge)

	closeDialog := func() {
		if !*open {
			return
		}
		*open = false
		if o.Dismiss != nil && o.Dismiss.OnClick != nil {
			o.Dismiss.OnClick()
		}
	}

	ui.Overlay(c, func() {
		back := ui.Row(c.Key("dialog-overlay")).Absolute().Left(0).Top(0).Right(0).Bottom(0).
			Justify(ui.Center).AlignItems(ui.Center).
			Background(ui.RGB(0, 0, 0).Alpha(0.32)).
			Modal()

		back.Children(func() {
			panel := ui.Column(c.Key("dialog-panel")).
				Width(w).
				MaxWidthPercent(92).
				MaxHeightPercent(86).
				Padding(24).
				Gap(14).
				Radius(panelRadius).
				Background(md3e.SurfaceColorForElevation(th, tokens.Level3)).
				TextColor(cs.OnSurface).
				Role(ui.RoleAlertDialog).
				Label(label)
			md3e.ApplyElevationShadows(th, panel, tokens.Level3)
			// 阻止点击面板内部穿透到遮罩层
			panel.Clicked()

			panel.Children(func() {
				if o.Icon != nil {
					ui.Row(c).FillWidth().Justify(ui.Center).Children(func() {
						ui.Box(c).Size(24, 24).DrawOver(func(p *ui.Painter, bounds ui.Rect) {
							o.Icon(p, bounds, cs.Primary)
						})
					})
				}
				if o.Headline != "" {
					title := md3e.TextWith(c, o.Headline, md3e.TextOptions{
						Role:  tokens.HeadlineSmall,
						Color: cs.OnSurface,
					})
					if o.Icon != nil {
						title.FillWidth().TextAlign(ui.Center)
					}
				}
				if o.SupportingText != "" || o.Content != nil {
					maxScrollH := float32(540)
					if w >= 700 {
						maxScrollH = 680
					}
					ui.Scroll(c.Key("dialog-scroll")).FillWidth().MaxHeight(maxScrollH).Scrollbars(true).Children(func() {
						ui.Column(c).FillWidth().Gap(12).Children(func() {
							if o.SupportingText != "" {
								md3e.TextWith(c, o.SupportingText, md3e.TextOptions{
									Role:  tokens.BodyMedium,
									Color: cs.OnSurfaceVariant,
								})
							}
							if o.Content != nil {
								if content := o.Content(); content.Valid() {
									content.FillWidth()
								}
							}
						})
					})
				}
				if o.Dismiss != nil || o.Confirm != nil {
					ui.Row(c).FillWidth().Justify(ui.End).Gap(8).Margin(4, 0, 0, 0).Children(func() {
						if o.Dismiss != nil && o.Dismiss.Label != "" {
							if md3e.Button(c.Key("dialog-dismiss"), o.Dismiss.Label, md3e.ButtonOptions{
								Variant: md3e.ButtonText,
							}).Clicked() {
								closeDialog()
							}
						}
						if o.Confirm != nil && o.Confirm.Label != "" {
							if md3e.Button(c.Key("dialog-confirm"), o.Confirm.Label, md3e.ButtonOptions{
								Variant: md3e.ButtonFilled,
							}).Clicked() {
								if o.Confirm.OnClick != nil {
									o.Confirm.OnClick()
								}
								*open = false
							}
						}
					})
				}
			})
		})

		if back.Clicked() && o.DismissOnScrim {
			closeDialog()
		}
		if back.OverlayShortcut(0, ui.KeyEscape) {
			closeDialog()
		}
	})
	return anchor
}
