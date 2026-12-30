package ui

import (
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"
)

func buildLoginView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	s.EnsureLoginCaptcha()
	pageContainer(c, &s.LoginScroll, func() {
		ui.Row(c).FillWidth().Justify(ui.Center).Children(func() {
			ui.Column(c).MaxWidth(580).FillWidth().MinWidth(0).Gap(16).Children(func() {
				ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(12).Wrap().Children(func() {
					if bmp := assets.AppLogoBitmap(); bmp != nil {
						md3e.Image(c.Key("login-brand-logo"), bmp, md3e.ImageOptions{Width: 48, Height: 48, Fit: ui.Contain, Label: "BetterHRBUST"})
					}
					ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
						md3e.HeadlineText(c, s.T("desktop.login.title"), md3e.TextOptions{Role: tokens.HeadlineSmall, Emphasized: true, Color: cs.OnSurface})
						md3e.BodyText(c, "BetterHRBUST", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
					})
					buildLanguageSelector(c, s, "login-language-select", languageSelectorOptions{Compact: true, MinWidth: 196})
				})

				buildLoginConnection(c, s)

				if s.LoginTransportReady() {
					theme.TonalSurfaceCard(c.Key("login-academic-step"), func() {
						ui.Column(c).FillWidth().Gap(12).Children(func() {
							if s.Login.SyncingAfter || s.Login.SyncRetry {
								md3e.TitleText(c, s.T("desktop.login.syncTitle"), md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
								buildLoginSyncStatus(c, s, "login")
							} else if s.Login.Submitting {
								md3e.TitleText(c, s.T("desktop.login.verifyTitle"), md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
								buildLoginSyncStatus(c, s, "login")
							} else {
								md3e.TitleText(c, s.T("desktop.login.accountTitle"), md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
								buildLoginAcademicFields(c, s, "login")
								buildLoginPrimaryAction(c, s, "login")
							}
						})
					}, theme.TonalSurfaceCardOptions{Padding: 16, Radius: theme.RadiusCard})
				}

				if !s.Login.Submitting && !s.Login.SyncRetry {
					ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
						if s.Snapshot.HasData() {
							if md3e.Button(c.Key("login-offline-btn"), s.T("desktop.login.offlineBrowse"), md3e.ButtonOptions{Variant: md3e.ButtonOutlined, Size: tokens.SizeS}).Clicked() {
								s.Navigate("dashboard")
							}
						}
						if md3e.Button(c.Key("login-open-official"), s.T("desktop.login.openOfficial"), md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeXS, TrailingIcon: symbols.OpenInNew.Draw}).Clicked() {
							s.OpenExternal(s.Config.EffectiveAcademicBase())
						}
					})
				}
			})
		})
	})
}

// A connection is a means of reaching the academic site, not a second login
// form or a question about the user's physical location. Show the actual
// selected transport in a compact strip and expose choices on request.
func buildLoginConnection(c *ui.Context, s *app.State) {
	cs := md3e.CurrentTheme(c).Colors
	mode := s.ConnectionMode()
	label := s.T("desktop.login.direct")
	icon := symbols.Lan.Draw
	if s.Config.UsingATrust() {
		label, icon = "aTrust", symbols.VpnKey.Draw
	} else if mode == config.ConnectionModeCustom || s.Login.PendingCustomBase {
		label, icon = s.T("desktop.login.customBase"), symbols.Tune.Draw
	}
	activeATrust := s.Config.UsingATrust() && !s.Login.PendingCustomBase
	needsGateway := activeATrust && !s.LoginTransportReady()
	theme.TonalSurfaceCard(c.Key("login-connection-step"), func() {
		ui.Column(c).FillWidth().Gap(8).Children(func() {
			ui.Row(c).FillWidth().Wrap().AlignItems(ui.Center).Gap(8).Children(func() {
				ui.Box(c).Size(22, 22).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) { icon(p, r, cs.Primary) })
				ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
					md3e.TitleText(c, label, md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
					if activeATrust && s.ATrust.Checking {
						md3e.LabelText(c, s.T("desktop.login.checkingConn"), md3e.TextOptions{Role: tokens.LabelSmall, Color: cs.OnSurfaceVariant})
					} else if activeATrust && s.LoginTransportReady() {
						md3e.LabelText(c, s.T("desktop.login.connected"), md3e.TextOptions{Role: tokens.LabelSmall, Color: theme.SuccessColorsFor(md3e.CurrentTheme(c)).Accent})
					} else if activeATrust && s.ATrust.HasPortal {
						md3e.LabelText(c, s.T("desktop.login.awaitingConn"), md3e.TextOptions{Role: tokens.LabelSmall, Color: cs.OnSurfaceVariant})
					} else if !activeATrust && s.Login.CaptchaLoading {
						md3e.LabelText(c, s.T("desktop.login.checkingPortal"), md3e.TextOptions{Role: tokens.LabelSmall, Color: cs.OnSurfaceVariant})
					} else if !activeATrust && s.LoginCaptchaReady() {
						md3e.LabelText(c, s.T("desktop.login.portalReachable"), md3e.TextOptions{Role: tokens.LabelSmall, Color: theme.SuccessColorsFor(md3e.CurrentTheme(c)).Accent})
					}
				})
				action := s.T("desktop.login.connOptions")
				if s.Login.ShowConnectionDetails {
					action = s.T("desktop.login.collapseOptions")
				}
				if md3e.Button(c.Key("login-connection-details"), action, md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeXS, Disabled: s.ConnectionChangeLocked()}).Clicked() {
					s.Login.ShowConnectionDetails = !s.Login.ShowConnectionDetails
				}
			})
			if s.Login.ShowConnectionDetails {
				buildConnectionModeRow(c, s, "login")
				if activeATrust && s.LoginTransportReady() {
					buildLoginConnectedActions(c, s)
				}
			}
			if s.Login.PendingCustomBase || (s.Login.ShowAdvanced && mode == config.ConnectionModeCustom) {
				buildLoginAddress(c, s)
			} else if needsGateway {
				buildATrustPanel(c, s, "login")
			} else if !activeATrust && s.Login.CaptchaError != "" && !s.Login.Submitting {
				ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
					md3e.BodyText(c, "教务暂不可访问？", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
					if md3e.Button(c.Key("login-use-atrust"), "使用 aTrust 连接", md3e.ButtonOptions{Variant: md3e.ButtonTonal, Size: tokens.SizeS}).Clicked() {
						s.SetConnectionMode(config.ConnectionModeATrust)
					}
				})
			}
		})
	}, theme.TonalSurfaceCardOptions{Padding: 12, Radius: theme.RadiusCard})
}

func buildLoginConnectedActions(c *ui.Context, s *app.State) {
	ui.Row(c).FillWidth().Wrap().Gap(8).Children(func() {
		if md3e.Button(c.Key("login-atrust-check"), "检查连接", md3e.ButtonOptions{Variant: md3e.ButtonOutlined, Size: tokens.SizeXS, Disabled: s.ConnectionChangeLocked()}).Clicked() {
			s.CheckATrustOnline()
		}
		if md3e.Button(c.Key("login-atrust-disconnect"), "断开 aTrust", md3e.ButtonOptions{Variant: md3e.ButtonOutlined, Size: tokens.SizeXS, Disabled: s.ConnectionChangeLocked()}).Clicked() {
			s.DisconnectATrust()
		}
	})
	if s.ATrust.Error != "" {
		md3e.BodyText(c, s.ATrust.Error, md3e.TextOptions{Role: tokens.BodySmall, Color: md3e.CurrentTheme(c).Colors.Error})
	}
}

func buildLoginAddress(c *ui.Context, s *app.State) {
	theme.TextInput(c, "login-base-url", &s.Login.CustomBaseURL, theme.TextInputOptions{Label: "自定义教务地址", Placeholder: campus.OfficialBaseURL, Disabled: s.ConnectionChangeLocked()})
	if s.Login.CaptchaError != "" {
		md3e.BodyText(c, s.Login.CaptchaError, md3e.TextOptions{Role: tokens.BodySmall, Color: md3e.CurrentTheme(c).Colors.Error})
	}
	ui.Row(c).FillWidth().Wrap().Gap(8).Children(func() {
		if md3e.Button(c.Key("login-apply-base"), "应用地址", md3e.ButtonOptions{Variant: md3e.ButtonFilled, Size: tokens.SizeS, Disabled: s.ConnectionChangeLocked()}).Clicked() {
			s.ApplyLoginCustomAddress()
		}
		if md3e.Button(c.Key("login-preset-official"), "恢复官方地址", md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeS, Disabled: s.ConnectionChangeLocked()}).Clicked() {
			s.SetConnectionMode(config.ConnectionModeDirect)
		}
	})
}

func buildLoginAcademicFields(c *ui.Context, s *app.State, prefix string) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	theme.TextInput(c, prefix+"-username", &s.Login.Username, theme.TextInputOptions{Label: "学号", Placeholder: "教务学号", LeadingIcon: symbols.Person.Draw, Disabled: s.Login.Submitting})
	eyeIcon, eyeLabel := symbols.Visibility.Draw, "显示密码"
	if s.Login.ShowPassword {
		eyeIcon, eyeLabel = symbols.VisibilityOff.Draw, "隐藏密码"
	}
	theme.TextInput(c, prefix+"-password", &s.Login.Password, theme.TextInputOptions{
		Label: "教务密码", LeadingIcon: symbols.Lock.Draw, TrailingIcon: eyeIcon, TrailingLabel: eyeLabel,
		Password: !s.Login.ShowPassword, Disabled: s.Login.Submitting,
		OnTrailing: func() {
			if !s.Login.Submitting {
				s.Login.ShowPassword = !s.Login.ShowPassword
			}
		},
	})
	ui.Row(c).FillWidth().Gap(8).AlignItems(ui.End).Children(func() {
		theme.TextInput(c, prefix+"-captcha", &s.Login.Captcha, theme.TextInputOptions{Label: "教务验证码", Placeholder: "右侧图片字符", Disabled: !s.LoginCaptchaReady() || s.Login.Submitting, OnSubmitted: func(string) { s.SubmitLogin() }}).Grow(1).MinWidth(0)
		md3e.Card(c.Key(prefix+"-captcha-box"), func() {
			ui.Box(c).Size(104, 44).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
				if s.Login.CaptchaLoading {
					md3e.LabelText(c, "获取中…", md3e.TextOptions{Role: tokens.LabelSmall, Color: cs.OnSurfaceVariant})
				} else if s.Login.CaptchaBitmap != nil {
					md3e.Image(c.Key(prefix+"-captcha-img"), s.Login.CaptchaBitmap, md3e.ImageOptions{Width: 100, Height: 40, Fit: ui.Contain, NoFade: true, Label: "教务验证码图片"})
				} else {
					md3e.LabelText(c, "获取验证码", md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.Primary})
				}
			})
		}, md3e.CardOptions{Variant: md3e.CardOutlined, ContainerColor: cs.SurfaceContainerLow, Padding: 2, Radius: theme.RadiusMedium, Label: "刷新验证码图片",
			OnClick: func() {
				if !s.Login.Submitting && !s.Login.CaptchaLoading {
					s.RefreshCaptcha()
				}
			}})
	})
	if s.Login.CaptchaLoading {
		if md3e.Button(c.Key(prefix+"-captcha-cancel"), "取消获取", md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeXS}).Clicked() {
			s.CancelLoginCaptcha()
		}
	}
	if s.Login.CaptchaError != "" {
		md3e.BodyText(c, s.Login.CaptchaError, md3e.TextOptions{Role: tokens.BodySmall, Color: cs.Error})
	}
	ui.Row(c).FillWidth().Wrap().Gap(6).AlignItems(ui.Center).Children(func() {
		md3e.Checkbox(c.Key(prefix+"-remember"), &s.Login.Remember, md3e.CheckboxOptions{Label: "记住密码（本机）", Disabled: s.Login.Submitting})
		if s.CanUseAI() {
			label := "AI 识码"
			if s.Login.SolvingCaptcha {
				label = "识码中…"
			}
			if md3e.Button(c.Key(prefix+"-ai-captcha"), label, md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeXS, LeadingIcon: symbols.AutoAwesome.Draw, Disabled: !s.LoginCaptchaReady() || s.Login.SolvingCaptcha || s.Login.Submitting}).Clicked() {
				s.SolveLoginCaptcha()
			}
		}
	})
	if s.Login.Error != "" {
		md3e.BodyText(c, s.Login.Error, md3e.TextOptions{Role: tokens.BodySmall, Color: cs.Error})
	}
}

func buildLoginPrimaryAction(c *ui.Context, s *app.State, prefix string) {
	if s.Login.Submitting {
		buildLoginSyncStatus(c, s, prefix)
		return
	}
	btn := md3e.Button(c.Key(prefix+"-submit-btn"), "登录并同步", md3e.ButtonOptions{Variant: md3e.ButtonFilled, Size: tokens.SizeM, Disabled: !s.LoginCanSubmit()})
	btn.FillWidth()
	if btn.Clicked() {
		s.SubmitLogin()
	}
}

func buildLoginSyncStatus(c *ui.Context, s *app.State, prefix string) {
	cs := md3e.CurrentTheme(c).Colors
	if s.Login.Submitting {
		progress := float64(-1)
		if s.Login.SyncingAfter && s.Login.SyncProgressTotal > 0 && s.Login.SyncProgressDone < s.Login.SyncProgressTotal {
			progress = float64(s.Login.SyncProgressDone) / float64(s.Login.SyncProgressTotal)
		}
		md3e.LinearWavyProgress(c.Key(prefix+"-progress"), progress, md3e.ProgressOptions{Label: "当前登录或同步进度"})
		md3e.BodyText(c, s.Login.StatusText, md3e.TextOptions{Role: tokens.BodyMedium, Color: cs.OnSurface})
		if md3e.Button(c.Key(prefix+"-cancel-operation"), "取消", md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeS}).Clicked() {
			s.CancelLoginOperation()
		}
		return
	}
	if s.Login.SyncRetry {
		md3e.BodyText(c, "教务已登录，同步未完成。", md3e.TextOptions{Role: tokens.BodyMedium, Color: cs.OnSurface})
		if s.Login.SyncIssue != "" {
			md3e.BodyText(c, s.Login.SyncIssue, md3e.TextOptions{Role: tokens.BodySmall, Color: cs.Error})
		}
		ui.Row(c).FillWidth().Wrap().Gap(8).Children(func() {
			if md3e.Button(c.Key(prefix+"-retry-sync"), "重试同步", md3e.ButtonOptions{Variant: md3e.ButtonFilled, Size: tokens.SizeS, Disabled: s.ConnectionChangeLocked() || !s.LoginTransportReady()}).Clicked() {
				s.RetryLoginSync()
			}
			if s.Snapshot.HasData() && s.Snapshot.Account() == s.Login.AuthenticatedAccount {
				if md3e.Button(c.Key(prefix+"-continue-cache"), "使用已同步数据", md3e.ButtonOptions{Variant: md3e.ButtonOutlined, Size: tokens.SizeS}).Clicked() {
					s.ContinueLoginWithCache()
				}
			}
			if md3e.Button(c.Key(prefix+"-restart-login"), "重新登录", md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeS}).Clicked() {
				s.RestartLoginAfterSync()
			}
		})
	}
}
