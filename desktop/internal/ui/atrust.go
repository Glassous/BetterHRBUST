package ui

import (
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

// renderConnectionModeButtons 渲染「校园网直连 / 校外 aTrust / 自定义地址」三态切换按钮组。
func renderConnectionModeButtons(c *ui.Context, s *app.State, keyPrefix string) {
	mode := s.ConnectionMode()
	if mode != config.ConnectionModeCustom {
		if (keyPrefix == "login" && mode == config.ConnectionModeDirect && s.Login.ShowAdvanced) ||
			(keyPrefix == "settings" && s.Settings.ShowCustomBase) {
			mode = config.ConnectionModeCustom
		}
	}
	modes := []struct {
		ID    string
		Label string
		Icon  md3e.IconDraw
	}{
		{config.ConnectionModeDirect, "校园网直连", symbols.Lan.Draw},
		{config.ConnectionModeATrust, "校外 aTrust", symbols.VpnKey.Draw},
		{config.ConnectionModeCustom, "自定义地址", symbols.Tune.Draw},
	}
	for _, item := range modes {
		itemCopy := item
		variant := md3e.ButtonOutlined
		if mode == itemCopy.ID {
			variant = md3e.ButtonTonal
		}
		if md3e.Button(c.Key(keyPrefix+"-mode-"+itemCopy.ID), itemCopy.Label, md3e.ButtonOptions{
			Variant:     variant,
			Size:        tokens.SizeXS,
			LeadingIcon: itemCopy.Icon,
		}).Clicked() {
			s.SetConnectionMode(itemCopy.ID)
		}
	}
}

// buildConnectionModeRow 渲染「校园网直连 / 校外 aTrust / 自定义地址」三态切换条。
func buildConnectionModeRow(c *ui.Context, s *app.State, keyPrefix string) {
	ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
		renderConnectionModeButtons(c, s, keyPrefix)
	})
}

// buildATrustPanel 渲染校外 aTrust 2.0 无客户端（WebProxy）认证与状态面板。
func buildATrustPanel(c *ui.Context, s *app.State, keyPrefix string) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	ui.Column(c.Key(keyPrefix + "-atrust-panel")).
		FillWidth().
		Gap(10).
		Background(cs.SurfaceContainerLow).
		Radius(theme.RadiusLarge).
		Padding(14).
		Children(func() {
			// 顶栏：标题 + 状态徽章
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
				ui.Column(c).Gap(2).Children(func() {
					md3e.TextWith(c, "校外校园 VPN（aTrust 免客户端通道）", md3e.TextOptions{
						Role:       tokens.TitleSmall,
						Emphasized: true,
						Color:      cs.OnSurface,
					})
					md3e.TextWith(c, "通过内置浏览器完成认证，登录后自动进入教务在线并同步通票（退出教务不断开 VPN）", md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.OnSurfaceVariant,
					})
				})
				if s.ATrust.Connected {
					label := "已连接"
					if s.ATrust.Username != "" {
						label = "已连接 · " + s.ATrust.Username
					}
					theme.StatusPill(c, label, theme.StatusSuccess, theme.StatusPillOptions{Dot: true})
				} else {
					theme.StatusPill(c, "未连接", theme.StatusWarning, theme.StatusPillOptions{Dot: true})
				}
			})

			// 已连接态：展示在线检查与断开操作
			if s.ATrust.Connected {
				ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
					chkLabel := "检查在线状态"
					if s.ATrust.Checking {
						chkLabel = "检测中…"
					}
					if md3e.Button(c.Key(keyPrefix+"-atrust-check"), chkLabel, md3e.ButtonOptions{
						Variant:     md3e.ButtonOutlined,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.Refresh.Draw,
						Disabled:    s.ATrust.Checking || s.ATrust.Busy,
					}).Clicked() {
						s.CheckATrustOnline()
					}
					if md3e.Button(c.Key(keyPrefix+"-atrust-disconnect"), "断开 aTrust", md3e.ButtonOptions{
						Variant:     md3e.ButtonOutlined,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.PowerSettingsNew.Draw,
						Disabled:    s.ATrust.Busy,
					}).Clicked() {
						s.DisconnectATrust()
					}
				})
				if s.ATrust.Error != "" {
					md3e.TextWith(c, s.ATrust.Error, md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.Error,
					})
				}
				return
			}

			// 未连接态：统一使用内置浏览器完成认证并自动进入教务在线同步通票
			ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
				if md3e.Button(c.Key(keyPrefix+"-atrust-browser"), "连接 aTrust（内置浏览器）", md3e.ButtonOptions{
					Variant:     md3e.ButtonFilled,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.OpenInNew.Draw,
					Disabled:    s.ATrust.Busy,
				}).Clicked() {
					s.OpenATrustBrowserLogin()
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-sync-browser"), "同步浏览器登录态", md3e.ButtonOptions{
					Variant:  md3e.ButtonOutlined,
					Size:     tokens.SizeS,
					Disabled: s.ATrust.Busy,
				}).Clicked() {
					s.SyncATrustFromBrowser()
				}
			})

			if s.ATrust.Busy && s.ATrust.StatusText != "" {
				md3e.TextWith(c, s.ATrust.StatusText, md3e.TextOptions{
					Role:  tokens.LabelSmall,
					Color: cs.Primary,
				})
			}
			if s.ATrust.Error != "" {
				ui.Box(c).FillWidth().Background(cs.ErrorContainer).Radius(theme.RadiusMedium).Padding(8, 10, 8, 10).Children(func() {
					md3e.TextWith(c, s.ATrust.Error, md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.OnErrorContainer,
					})
				})
			}
		})
}
