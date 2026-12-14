package ui

import (
	"strings"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

// BuildWebViewWindowView 构建内置 WebView 浏览器窗口的原生 UI。
func BuildWebViewWindowView(s *app.State) func(c *ui.Context) {
	return func(c *ui.Context) {
		md3e.AnimatedThemeScope(c, s.CurrentTheme(), func() {
			cs := md3e.CurrentTheme(c).Colors
			browserView := s.Browser.View()
			browserURL := s.Browser.CurrentURL()
			ui.Column(c.Key("webview-window-root")).Fill().MinWidth(0).MinHeight(0).Background(cs.Surface).Children(func() {
				ui.Row(c.Key("webview-window-toolbar")).
					FillWidth().
					Shrink(0).
					Padding(8, 12, 8, 12).
					Gap(6).
					AlignItems(ui.Center).
					Background(cs.SurfaceContainerLow).
					Children(func() {
						if browserView != nil {
							if md3e.IconButton(c.Key("webview-back"), "后退", symbols.ArrowBack.Draw, md3e.IconButtonOptions{
								Variant: md3e.IconButtonStandard,
								Size:    tokens.SizeXS,
							}).Clicked() {
								browserView.Page().GoBack()
							}
							if md3e.IconButton(c.Key("webview-forward"), "前进", symbols.ArrowForward.Draw, md3e.IconButtonOptions{
								Variant: md3e.IconButtonStandard,
								Size:    tokens.SizeXS,
							}).Clicked() {
								browserView.Page().GoForward()
							}
							if md3e.IconButton(c.Key("webview-reload"), "刷新页面", symbols.Refresh.Draw, md3e.IconButtonOptions{
								Variant: md3e.IconButtonStandard,
								Size:    tokens.SizeXS,
							}).Clicked() {
								browserView.Page().Reload()
							}
						}

						ui.Row(c.Key("webview-url")).
							Grow(1).
							MinWidth(0).
							Height(32).
							AlignItems(ui.Center).
							Padding(0, 10, 0, 10).
							Background(cs.SurfaceContainerHigh).
							Radius(theme.RadiusLarge).
							Children(func() {
								md3e.TextWith(c, nonEmptyText(browserURL, "about:blank"), md3e.TextOptions{
									Role:     tokens.LabelMedium,
									Color:    cs.OnSurfaceVariant,
									MaxLines: 1,
								})
							})

						if md3e.IconButton(c.Key("webview-open-default"), "在默认浏览器打开", symbols.OpenInNew.Draw, md3e.IconButtonOptions{
							Variant: md3e.IconButtonTonal,
							Size:    tokens.SizeXS,
						}).Clicked() {
							s.OpenInSystemBrowser(browserURL)
						}
						if md3e.Button(c.Key("webview-close"), "关闭", md3e.ButtonOptions{
							Variant: md3e.ButtonText,
							Size:    tokens.SizeXS,
						}).Clicked() {
							s.Browser.Close()
						}
					})

				// 校内站点快捷切换栏：切换时直接路由到目标站点并保留全部持久登录态。
				ui.Row(c.Key("webview-site-switcher")).
					FillWidth().
					Shrink(0).
					Padding(4, 12, 6, 12).
					Gap(6).
					AlignItems(ui.Center).
					Wrap().
					Background(cs.SurfaceContainerLow).
					Children(func() {
						for _, site := range app.CampusWebSites {
							siteCopy := site
							active := strings.Contains(strings.ToLower(browserURL), strings.TrimPrefix(strings.TrimSuffix(siteCopy.URL, "/"), "https://"))
							variant := md3e.ButtonText
							if active {
								variant = md3e.ButtonTonal
							}
							if md3e.Button(c.Key("webview-switch-"+siteCopy.ID), siteCopy.Name, md3e.ButtonOptions{
								Variant: variant,
								Size:    tokens.SizeXS,
							}).Clicked() {
								s.OpenCampusSite(siteCopy)
							}
						}
						academicVariant := md3e.ButtonText
						if s.Browser.IsAcademicURL() {
							academicVariant = md3e.ButtonTonal
						}
						if md3e.Button(c.Key("webview-switch-academic"), "教务源站", md3e.ButtonOptions{
							Variant: academicVariant,
							Size:    tokens.SizeXS,
						}).Clicked() {
							s.OpenAcademicSourceSite()
						}
					})

				if browserView != nil {
					ui.WebView(c.Key("webview-window-content"), browserView).Grow(1)
				} else {
					ui.Box(c).Fill().Justify(ui.Center).AlignItems(ui.Center).Children(func() {
						md3e.TextWith(c, "页面已关闭", md3e.TextOptions{
							Role:  tokens.BodyMedium,
							Color: cs.OnSurfaceVariant,
						})
					})
				}
			})
		}).Fill()
	}
}
