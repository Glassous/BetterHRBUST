package ui

import (
	"fmt"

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
		if (keyPrefix == "login" && s.Login.PendingCustomBase) ||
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
		{config.ConnectionModeATrust, "aTrust", symbols.VpnKey.Draw},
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
			Disabled:    s.ConnectionChangeLocked(),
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

	panel := ui.Column(c.Key(keyPrefix + "-atrust-panel")).FillWidth().Gap(10)
	if keyPrefix != "login" {
		panel.Background(cs.SurfaceContainerLow).Radius(theme.ScaledRadius(c, theme.RadiusLarge)).Padding(14)
	}
	panel.Children(func() {
		if keyPrefix != "login" {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
				md3e.TitleText(c, "aTrust 校园通道", md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true, Color: cs.OnSurface})
				if s.ATrust.Checking {
					theme.StatusPill(c, "检测中", theme.StatusInfo, theme.StatusPillOptions{Dot: true})
				} else if s.ATrust.Connected && s.ATrust.HasWebProxy {
					theme.StatusPill(c, "已连接", theme.StatusSuccess, theme.StatusPillOptions{Dot: true})
				} else {
					theme.StatusPill(c, "待连接", theme.StatusWarning, theme.StatusPillOptions{Dot: true})
				}
			})
		} else if !s.ATrust.Checking && !s.ATrust.Connected {
			title := "统一身份认证"
			if s.ATrust.NeedMFA {
				title = "短信验证"
			}
			md3e.TitleText(c, title, md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
			if !s.ATrust.NeedMFA {
				md3e.BodyText(c, "使用智慧理工账号，连接后再登录教务。", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			}
		}

		// 已连接态：展示在线检查与断开操作
		if s.ATrust.Checking {
			md3e.LinearWavyProgress(c.Key(keyPrefix+"-atrust-check-progress"), -1, md3e.ProgressOptions{Label: "正在检查校园通道"})
			return
		}
		if s.ATrust.Connected {
			ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
				if !s.ATrust.HasWebProxy {
					if md3e.Button(c.Key(keyPrefix+"-atrust-complete"), "完成校园通道", md3e.ButtonOptions{Variant: md3e.ButtonFilled, Size: tokens.SizeS, Disabled: s.ConnectionChangeLocked()}).Clicked() {
						s.SyncATrustFromBrowser()
					}
				}
				chkLabel := "检查在线状态"
				if s.ATrust.Checking {
					chkLabel = "检测中…"
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-check"), chkLabel, md3e.ButtonOptions{
					Variant:     md3e.ButtonOutlined,
					Size:        tokens.SizeXS,
					LeadingIcon: symbols.Refresh.Draw,
					Disabled:    s.ConnectionChangeLocked(),
				}).Clicked() {
					s.CheckATrustOnline()
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-disconnect"), "断开 aTrust", md3e.ButtonOptions{
					Variant:     md3e.ButtonOutlined,
					Size:        tokens.SizeXS,
					LeadingIcon: symbols.PowerSettingsNew.Draw,
					Disabled:    s.ConnectionChangeLocked(),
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

		// 未连接态：原生 CAS 账号密码 + 可选图片验证码 + 短信二次验证表单（内置浏览器作为兜底）
		if !s.ATrust.NeedMFA {
			theme.TextInput(c, keyPrefix+"-atrust-user", &s.ATrust.Username, theme.TextInputOptions{
				Label:       "学号 / 工号",
				Placeholder: "智慧理工账号",
				LeadingIcon: symbols.Person.Draw,
				Disabled:    s.ConnectionChangeLocked(),
			})
			eyeIcon := symbols.Visibility.Draw
			eyeLabel := "显示密码"
			if s.ATrust.ShowPassword {
				eyeIcon = symbols.VisibilityOff.Draw
				eyeLabel = "隐藏密码"
			}
			theme.TextInput(c, keyPrefix+"-atrust-pass", &s.ATrust.Password, theme.TextInputOptions{
				Label: "智慧理工密码",

				LeadingIcon:   symbols.Lock.Draw,
				TrailingIcon:  eyeIcon,
				TrailingLabel: eyeLabel,
				Password:      !s.ATrust.ShowPassword,
				Disabled:      s.ConnectionChangeLocked(),
				OnTrailing: func() {
					if !s.ConnectionChangeLocked() {
						s.ATrust.ShowPassword = !s.ATrust.ShowPassword
					}
				},
				OnSubmitted: func(_ string) {
					s.SubmitATrustPassword()
				},
			})

			if s.ATrust.NeedCaptcha {
				ui.Row(c).FillWidth().Gap(8).AlignItems(ui.End).Children(func() {
					tf := theme.TextInput(c, keyPrefix+"-atrust-captcha", &s.ATrust.Captcha, theme.TextInputOptions{
						Label:       "统一身份认证验证码",
						Placeholder: "请输入右侧验证码",
						Disabled:    s.ConnectionChangeLocked(),
						OnSubmitted: func(_ string) {
							s.SubmitATrustPassword()
						},
					})
					tf.Grow(1)
					md3e.Card(c.Key(keyPrefix+"-atrust-captcha-card"), func() {
						ui.Box(c).Size(108, 44).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
							if s.ATrust.CaptchaBitmap != nil {
								md3e.Image(c.Key(keyPrefix+"-atrust-captcha-img"), s.ATrust.CaptchaBitmap, md3e.ImageOptions{
									Width:  104,
									Height: 40,
									Fit:    ui.Contain,
									NoFade: true,
									Label:  "统一身份认证验证码，点击刷新",
								})
							} else {
								md3e.TextWith(c, "点击刷新", md3e.TextOptions{
									Role:  tokens.LabelSmall,
									Color: cs.Primary,
								})
							}
						})
					}, md3e.CardOptions{
						Variant:        md3e.CardOutlined,
						ContainerColor: cs.SurfaceContainerLowest,
						Padding:        2,
						Radius:         theme.RadiusMedium,
						OnClick: func() {
							s.RefreshATrustCaptcha()
						},
					})
				})
			}

			ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
				btnLabel := "连接 aTrust"
				if s.ATrust.Busy {
					btnLabel = "正在认证…"
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-submit"), btnLabel, md3e.ButtonOptions{
					Variant:     md3e.ButtonFilled,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.VpnKey.Draw,
					Disabled:    s.ConnectionChangeLocked(),
				}).Clicked() {
					s.SubmitATrustPassword()
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-browser"), "浏览器登录", md3e.ButtonOptions{
					Variant:     md3e.ButtonOutlined,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.OpenInNew.Draw,
					Disabled:    s.ConnectionChangeLocked(),
				}).Clicked() {
					s.OpenATrustBrowserLogin()
				}
				if (keyPrefix != "login" || s.ATrust.FallbackBrowser || s.ATrust.HasPortal) && md3e.Button(c.Key(keyPrefix+"-atrust-sync-browser"), "同步浏览器登录态", md3e.ButtonOptions{
					Variant:  md3e.ButtonText,
					Size:     tokens.SizeXS,
					Disabled: s.ConnectionChangeLocked(),
				}).Clicked() {
					s.SyncATrustFromBrowser()
				}
			})
		} else {
			// 短信二次验证表单
			phoneHint := "当前账号触发统一身份认证短信二次验证"
			if s.ATrust.MFA != nil && s.ATrust.MFA.MaskedPhone != "" {
				phoneHint = "请向绑定手机 " + s.ATrust.MFA.MaskedPhone + " 获取动态短信验证码"
			}
			md3e.TextWith(c, phoneHint, md3e.TextOptions{
				Role:  tokens.BodySmall,
				Color: cs.OnSurface,
			})
			ui.Row(c).FillWidth().Gap(8).AlignItems(ui.End).Children(func() {
				tf := theme.TextInput(c, keyPrefix+"-atrust-sms", &s.ATrust.SMSCode, theme.TextInputOptions{
					Label:       "短信验证码",
					Placeholder: "请输入 6 位短信验证码",
					Disabled:    s.ConnectionChangeLocked(),
					OnSubmitted: func(_ string) {
						s.SubmitATrustSMSCode()
					},
				})
				tf.Grow(1)
				sendLabel := "发送短信验证码"
				if s.ATrust.SendingSMS {
					sendLabel = "发送中…"
				} else if s.ATrust.SMSCooldown > 0 {
					sendLabel = fmt.Sprintf("重新发送 (%ds)", s.ATrust.SMSCooldown)
				} else if s.ATrust.SMSSent {
					sendLabel = "重新发送"
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-send-sms"), sendLabel, md3e.ButtonOptions{
					Variant:  md3e.ButtonTonal,
					Size:     tokens.SizeS,
					Disabled: s.ATrust.SendingSMS || s.ATrust.Busy || s.ATrust.SMSCooldown > 0,
				}).Clicked() {
					s.SendATrustSMSCode()
				}
			})
			if s.ATrust.SMSMessage != "" {
				md3e.TextWith(c, s.ATrust.SMSMessage, md3e.TextOptions{
					Role:  tokens.LabelSmall,
					Color: theme.SuccessColorsFor(th).Accent,
				})
			}
			md3e.Checkbox(c.Key(keyPrefix+"-atrust-skip-reauth"), &s.ATrust.SkipTmpReAuth, md3e.CheckboxOptions{
				Label:    "短期内免重复二次验证",
				Disabled: s.ConnectionChangeLocked(),
			})
			ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
				verifyLabel := "验证并连接"
				if s.ATrust.Busy {
					verifyLabel = "正在换取通票…"
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-verify-sms"), verifyLabel, md3e.ButtonOptions{
					Variant:     md3e.ButtonFilled,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.VpnKey.Draw,
					Disabled:    s.ConnectionChangeLocked(),
				}).Clicked() {
					s.SubmitATrustSMSCode()
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-mfa-browser"), "浏览器登录", md3e.ButtonOptions{
					Variant:     md3e.ButtonOutlined,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.OpenInNew.Draw,
					Disabled:    s.ConnectionChangeLocked(),
				}).Clicked() {
					s.OpenATrustBrowserLogin()
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-mfa-back"), "返回修改账号密码", md3e.ButtonOptions{
					Variant:  md3e.ButtonText,
					Size:     tokens.SizeXS,
					Disabled: s.ConnectionChangeLocked(),
				}).Clicked() {
					s.CancelATrustMFA()
				}
			})
		}

		if s.ATrust.Busy && s.ATrust.StatusText != "" {
			md3e.LinearWavyProgress(c.Key(keyPrefix+"-atrust-progress"), -1, md3e.ProgressOptions{Label: "正在连接校园通道"})
			md3e.TextWith(c, s.ATrust.StatusText, md3e.TextOptions{
				Role:  tokens.LabelSmall,
				Color: cs.Primary,
			})
		}
		if s.ATrust.Error != "" {
			ui.Box(c).FillWidth().Background(cs.ErrorContainer).Radius(theme.ScaledRadius(c, theme.RadiusMedium)).Padding(8, 10, 8, 10).Children(func() {
				md3e.TextWith(c, s.ATrust.Error, md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnErrorContainer,
				})
			})
		}
	})
}
