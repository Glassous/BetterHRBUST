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
		{config.ConnectionModeDirect, s.T("desktop.atrust.direct"), symbols.Lan.Draw},
		{config.ConnectionModeATrust, "aTrust", symbols.VpnKey.Draw},
		{config.ConnectionModeCustom, s.T("desktop.atrust.customBase"), symbols.Tune.Draw},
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
				md3e.TitleText(c, s.T("desktop.atrust.channelTitle"), md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true, Color: cs.OnSurface})
				if s.ATrust.Checking {
					theme.StatusPill(c, s.T("desktop.atrust.checking"), theme.StatusInfo, theme.StatusPillOptions{Dot: true})
				} else if s.ATrust.Connected && s.ATrust.HasWebProxy {
					theme.StatusPill(c, s.T("desktop.atrust.connected"), theme.StatusSuccess, theme.StatusPillOptions{Dot: true})
				} else {
					theme.StatusPill(c, s.T("desktop.atrust.disconnected"), theme.StatusWarning, theme.StatusPillOptions{Dot: true})
				}
			})
		} else if !s.ATrust.Checking && !s.ATrust.Connected {
			title := s.T("desktop.atrust.casTitle")
			if s.ATrust.NeedMFA {
				title = s.T("desktop.atrust.mfaTitle")
			}
			md3e.TitleText(c, title, md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
			if !s.ATrust.NeedMFA {
				md3e.BodyText(c, s.T("desktop.atrust.casDesc"), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			}
		}

		// 已连接态：展示在线检查与断开操作
		if s.ATrust.Checking {
			md3e.LinearWavyProgress(c.Key(keyPrefix+"-atrust-check-progress"), -1, md3e.ProgressOptions{Label: s.T("desktop.atrust.checkingBar")})
			return
		}
		if s.ATrust.Connected {
			ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
				if !s.ATrust.HasWebProxy {
					if md3e.Button(c.Key(keyPrefix+"-atrust-complete"), s.T("desktop.atrust.complete"), md3e.ButtonOptions{Variant: md3e.ButtonFilled, Size: tokens.SizeS, Disabled: s.ConnectionChangeLocked()}).Clicked() {
						s.SyncATrustFromBrowser()
					}
				}
				chkLabel := s.T("desktop.atrust.checkOnline")
				if s.ATrust.Checking {
					chkLabel = s.T("desktop.atrust.checkingEll")
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-check"), chkLabel, md3e.ButtonOptions{
					Variant:     md3e.ButtonOutlined,
					Size:        tokens.SizeXS,
					LeadingIcon: symbols.Refresh.Draw,
					Disabled:    s.ConnectionChangeLocked(),
				}).Clicked() {
					s.CheckATrustOnline()
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-disconnect"), s.T("desktop.atrust.disconnect"), md3e.ButtonOptions{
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
				Label:       s.T("desktop.atrust.userLabel"),
				Placeholder: s.T("desktop.atrust.userPlaceholder"),
				LeadingIcon: symbols.Person.Draw,
				Disabled:    s.ConnectionChangeLocked(),
			})
			eyeIcon := symbols.Visibility.Draw
			eyeLabel := s.T("desktop.atrust.showPass")
			if s.ATrust.ShowPassword {
				eyeIcon = symbols.VisibilityOff.Draw
				eyeLabel = s.T("desktop.atrust.hidePass")
			}
			theme.TextInput(c, keyPrefix+"-atrust-pass", &s.ATrust.Password, theme.TextInputOptions{
				Label: s.T("desktop.atrust.passLabel"),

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
						Label:       s.T("desktop.atrust.captchaLabel"),
						Placeholder: s.T("desktop.atrust.captchaPh"),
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
									Label:  s.T("desktop.atrust.captchaAlt"),
								})
							} else {
								md3e.TextWith(c, s.T("desktop.atrust.clickRefresh"), md3e.TextOptions{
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
				btnLabel := s.T("desktop.atrust.connect")
				if s.ATrust.Busy {
					btnLabel = s.T("desktop.atrust.connecting")
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-submit"), btnLabel, md3e.ButtonOptions{
					Variant:     md3e.ButtonFilled,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.VpnKey.Draw,
					Disabled:    s.ConnectionChangeLocked(),
				}).Clicked() {
					s.SubmitATrustPassword()
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-browser"), s.T("desktop.atrust.browserLogin"), md3e.ButtonOptions{
					Variant:     md3e.ButtonOutlined,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.OpenInNew.Draw,
					Disabled:    s.ConnectionChangeLocked(),
				}).Clicked() {
					s.OpenATrustBrowserLogin()
				}
				if (keyPrefix != "login" || s.ATrust.FallbackBrowser || s.ATrust.HasPortal) && md3e.Button(c.Key(keyPrefix+"-atrust-sync-browser"), s.T("desktop.atrust.syncBrowser"), md3e.ButtonOptions{
					Variant:  md3e.ButtonText,
					Size:     tokens.SizeXS,
					Disabled: s.ConnectionChangeLocked(),
				}).Clicked() {
					s.SyncATrustFromBrowser()
				}
			})
		} else {
			// 短信二次验证表单
			phoneHint := s.T("desktop.atrust.mfaHintDefault")
			if s.ATrust.MFA != nil && s.ATrust.MFA.MaskedPhone != "" {
				phoneHint = s.T("desktop.atrust.mfaHintPhone", "phone", s.ATrust.MFA.MaskedPhone)
			}
			md3e.TextWith(c, phoneHint, md3e.TextOptions{
				Role:  tokens.BodySmall,
				Color: cs.OnSurface,
			})
			ui.Row(c).FillWidth().Gap(8).AlignItems(ui.End).Children(func() {
				tf := theme.TextInput(c, keyPrefix+"-atrust-sms", &s.ATrust.SMSCode, theme.TextInputOptions{
					Label:       s.T("desktop.atrust.smsLabel"),
					Placeholder: s.T("desktop.atrust.smsPh"),
					Disabled:    s.ConnectionChangeLocked(),
					OnSubmitted: func(_ string) {
						s.SubmitATrustSMSCode()
					},
				})
				tf.Grow(1)
				sendLabel := s.T("desktop.atrust.sendSMS")
				if s.ATrust.SendingSMS {
					sendLabel = s.T("desktop.atrust.sendingSMS")
				} else if s.ATrust.SMSCooldown > 0 {
					sendLabel = s.T("desktop.atrust.resendIn", "s", fmt.Sprintf("%d", s.ATrust.SMSCooldown))
				} else if s.ATrust.SMSSent {
					sendLabel = s.T("desktop.atrust.resend")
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
				Label:    s.T("desktop.atrust.skipReauth"),
				Disabled: s.ConnectionChangeLocked(),
			})
			ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
				verifyLabel := s.T("desktop.atrust.verifyConnect")
				if s.ATrust.Busy {
					verifyLabel = s.T("desktop.atrust.exchanging")
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-verify-sms"), verifyLabel, md3e.ButtonOptions{
					Variant:     md3e.ButtonFilled,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.VpnKey.Draw,
					Disabled:    s.ConnectionChangeLocked(),
				}).Clicked() {
					s.SubmitATrustSMSCode()
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-mfa-browser"), s.T("desktop.atrust.browserLogin"), md3e.ButtonOptions{
					Variant:     md3e.ButtonOutlined,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.OpenInNew.Draw,
					Disabled:    s.ConnectionChangeLocked(),
				}).Clicked() {
					s.OpenATrustBrowserLogin()
				}
				if md3e.Button(c.Key(keyPrefix+"-atrust-mfa-back"), s.T("desktop.atrust.backEdit"), md3e.ButtonOptions{
					Variant:  md3e.ButtonText,
					Size:     tokens.SizeXS,
					Disabled: s.ConnectionChangeLocked(),
				}).Clicked() {
					s.CancelATrustMFA()
				}
			})
		}

		if s.ATrust.Busy && s.ATrust.StatusText != "" {
			md3e.LinearWavyProgress(c.Key(keyPrefix+"-atrust-progress"), -1, md3e.ProgressOptions{Label: s.T("desktop.atrust.connectingBar")})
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
