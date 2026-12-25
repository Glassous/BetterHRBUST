package ui

import (
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/shape"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildLoginView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	pageContainer(c, &s.LoginScroll, func() {
		ui.Row(c).FillWidth().Justify(ui.Center).Children(func() {
			ui.Column(c).MaxWidth(520).FillWidth().Gap(16).Children(func() {
				// 品牌 Hero 卡片
				theme.BentoAccentCard(c.Key("login-brand-hero"), func() {
					ui.Row(c).FillWidth().Gap(14).AlignItems(ui.Center).Children(func() {
						if bmp := assets.AppLogoBitmap(); bmp != nil {
							md3e.Image(c.Key("login-brand-logo"), bmp, md3e.ImageOptions{
								Width:  54,
								Height: 54,
								Fit:    ui.Contain,
								Radius: theme.RadiusLarge,
								Label:  "BetterHRBUST 图标",
							})
						} else {
							theme.OrganicIconBadge(c, symbols.WorkspacePremium.Draw, theme.OrganicIconBadgeOptions{
								Shape:          theme.OrganicSoftBurst,
								Size:           54,
								ContainerColor: cs.Primary,
								IconColor:      cs.OnPrimary,
							})
						}
						ui.Column(c).Grow(1).MinWidth(0).Gap(4).Children(func() {
							md3e.TextWith(c, "BetterHRBUST 原生桌面端", md3e.TextOptions{
								Role:       tokens.HeadlineSmall,
								Emphasized: true,
								Color:      cs.OnPrimaryContainer,
							})
							md3e.TextWith(c, "登录哈尔滨理工大学教务在线，离线加密存储并自动全量同步课表、成绩与考试。", md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: cs.OnPrimaryContainer.Alpha(0.84),
							})
						})
					})
				}, theme.BentoAccentCardOptions{
					ContainerColor: cs.PrimaryContainer,
					ContentColor:   cs.OnPrimaryContainer,
					Shape:          theme.OrganicSoftBurst,
					Corner:         shape.CornerTopRight,
					Padding:        20,
					Radius:         theme.RadiusCard,
				})

				// 登录表单卡片
				theme.TonalSurfaceCard(c.Key("login-form-card"), func() {
					ui.Column(c).FillWidth().Gap(14).Children(func() {
						theme.TextInput(c, "login-username", &s.Login.Username, theme.TextInputOptions{
							Label:       "学号",
							Placeholder: "请输入 10 位学号",
							LeadingIcon: symbols.Person.Draw,
							Disabled:    s.Login.Submitting,
						})

						eyeIcon := symbols.Visibility.Draw
						eyeLabel := "显示密码"
						if s.Login.ShowPassword {
							eyeIcon = symbols.VisibilityOff.Draw
							eyeLabel = "隐藏密码"
						}
						theme.TextInput(c, "login-password", &s.Login.Password, theme.TextInputOptions{
							Label:         "教务密码",
							Placeholder:   "请输入教务系统密码",
							LeadingIcon:   symbols.Lock.Draw,
							TrailingIcon:  eyeIcon,
							TrailingLabel: eyeLabel,
							Password:      !s.Login.ShowPassword,
							Disabled:      s.Login.Submitting,
							OnTrailing: func() {
								s.Login.ShowPassword = !s.Login.ShowPassword
							},
						})

						// 验证码输入 + 图片预览 + AI 自动识码
						ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Children(func() {
							tf := theme.TextInput(c, "login-captcha", &s.Login.Captcha, theme.TextInputOptions{
								Label:       "验证码",
								Placeholder: "4 位数字",
								Disabled:    s.Login.Submitting,
								OnSubmitted: func(_ string) {
									s.SubmitLogin()
								},
							})
							tf.Grow(1)

							// 验证码图片点击刷新
							md3e.Card(c.Key("login-captcha-box"), func() {
								ui.Box(c).Size(108, 44).Justify(ui.Center).AlignItems(ui.Center).Children(func() {
									switch {
									case s.Login.CaptchaLoading:
										md3e.TextWith(c, "加载中…", md3e.TextOptions{
											Role:  tokens.LabelSmall,
											Color: cs.OnSurfaceVariant,
										})
									case s.Login.CaptchaBitmap != nil:
										md3e.Image(c.Key("login-captcha-img"), s.Login.CaptchaBitmap, md3e.ImageOptions{
											Width:  104,
											Height: 40,
											Fit:    ui.Contain,
											NoFade: true,
											Label:  "验证码图片，点击刷新",
										})
									default:
										md3e.TextWith(c, "点击获取", md3e.TextOptions{
											Role:  tokens.LabelSmall,
											Color: cs.Primary,
										})
									}
								})
							}, md3e.CardOptions{
								Variant:        md3e.CardOutlined,
								ContainerColor: cs.SurfaceContainerLow,
								Padding:        2,
								Radius:         theme.RadiusMedium,
								Label:          "刷新验证码图片",
								OnClick: func() {
									s.RefreshCaptcha()
								},
							})
						})

						if s.Login.CaptchaError != "" {
							md3e.TextWith(c, s.Login.CaptchaError, md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: cs.Error,
							})
						}

						// 记住密码 + AI 识码 + 高级地址开关
						ui.Row(c).FillWidth().Gap(8).AlignItems(ui.Center).Children(func() {
							md3e.Checkbox(c.Key("login-remember"), &s.Login.Remember, md3e.CheckboxOptions{
								Label:    "记住账号与密码（共享本地缓存）",
								Disabled: s.Login.Submitting,
							})
							ui.Box(c).Grow(1)
							aiSolveLabel := "AI 自动识码"
							if s.Login.SolvingCaptcha {
								aiSolveLabel = "识码中…"
							}
							if md3e.Button(c.Key("login-ai-captcha"), aiSolveLabel, md3e.ButtonOptions{
								Variant:     md3e.ButtonTonal,
								Size:        tokens.SizeXS,
								LeadingIcon: symbols.AutoAwesome.Draw,
								Disabled:    s.Login.Submitting || s.Login.SolvingCaptcha || len(s.Login.CaptchaBytes) == 0,
							}).Clicked() {
								s.SolveLoginCaptcha()
							}
						})

						// 接入方式（校园网直连 / 校外 aTrust）+ 高级教务地址折叠开关（同行排布，保持登录卡紧凑）
						ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
							mode := s.ConnectionMode()
							directVariant := md3e.ButtonOutlined
							if mode == "direct" {
								directVariant = md3e.ButtonTonal
							}
							if md3e.Button(c.Key("login-mode-direct"), "校园网直连", md3e.ButtonOptions{
								Variant:     directVariant,
								Size:        tokens.SizeXS,
								LeadingIcon: symbols.Lan.Draw,
							}).Clicked() {
								s.SetConnectionMode("direct")
							}
							atrustVariant := md3e.ButtonOutlined
							if mode == "atrust" {
								atrustVariant = md3e.ButtonTonal
							}
							if md3e.Button(c.Key("login-mode-atrust"), "校外 aTrust", md3e.ButtonOptions{
								Variant:     atrustVariant,
								Size:        tokens.SizeXS,
								LeadingIcon: symbols.VpnKey.Draw,
							}).Clicked() {
								s.SetConnectionMode("atrust")
							}
							ui.Box(c).Grow(1)
							advIcon := symbols.ExpandMore.Draw
							if s.Login.ShowAdvanced {
								advIcon = symbols.ExpandLess.Draw
							}
							if md3e.Button(c.Key("login-advanced-toggle"), "教务地址与备用入口", md3e.ButtonOptions{
								Variant:      md3e.ButtonText,
								Size:         tokens.SizeXS,
								TrailingIcon: advIcon,
							}).Clicked() {
								s.Login.ShowAdvanced = !s.Login.ShowAdvanced
							}
						})

						if s.Config.UsingATrust() {
							buildATrustPanel(c, s, "login")
						}

						if s.Login.ShowAdvanced {
							ui.Column(c).FillWidth().Gap(8).Background(cs.SurfaceContainerLow).Radius(theme.RadiusLarge).Padding(12).Children(func() {
								theme.TextInput(c, "login-base-url", &s.Login.CustomBaseURL, theme.TextInputOptions{
									Label:          "教务在线地址（支持内网 / 反向代理）",
									Placeholder:    campus.OfficialBaseURL,
									SupportingText: "示例：http://jwzx.hrbust.edu.cn/academic/ 或自建代理地址",
								})
								ui.Row(c).Gap(8).Children(func() {
									if md3e.Button(c.Key("login-preset-official"), "恢复官方默认", md3e.ButtonOptions{
										Variant: md3e.ButtonOutlined,
										Size:    tokens.SizeXS,
									}).Clicked() {
										s.Login.CustomBaseURL = campus.OfficialBaseURL
										if err := s.ApplyAcademicBase(campus.OfficialBaseURL, true); err != nil {
											s.Login.CaptchaError = err.Error()
										} else {
											s.RefreshCaptcha()
										}
									}
									if md3e.Button(c.Key("login-apply-base"), "应用并刷新验证码", md3e.ButtonOptions{
										Variant: md3e.ButtonTonal,
										Size:    tokens.SizeXS,
									}).Clicked() {
										s.RefreshCaptcha()
									}
								})
							})
						}

						if s.Login.Error != "" {
							ui.Box(c).FillWidth().Background(cs.ErrorContainer).Radius(theme.RadiusMedium).Padding(10, 12, 10, 12).Children(func() {
								md3e.TextWith(c, s.Login.Error, md3e.TextOptions{
									Role:  tokens.BodySmall,
									Color: cs.OnErrorContainer,
								})
							})
						}

						if s.Login.Submitting {
							ui.Column(c).FillWidth().Gap(6).Children(func() {
								md3e.LinearWavyProgress(c.Key("login-progress"), -1, md3e.ProgressOptions{
									Label: "登录同步进度",
								})
								if s.Login.StatusText != "" {
									md3e.TextWith(c, s.Login.StatusText, md3e.TextOptions{
										Role:  tokens.LabelMedium,
										Color: cs.Primary,
									})
								}
							})
						}

						// 主操作按钮
						ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Children(func() {
							submitText := "登录并同步教务数据"
							if s.Login.SyncingAfter {
								submitText = "正在全量同步…"
							} else if s.Login.Submitting {
								submitText = "登录验证中…"
							}
							submitBtn := md3e.Button(c.Key("login-submit-btn"), submitText, md3e.ButtonOptions{
								Variant:     md3e.ButtonFilled,
								Size:        tokens.SizeM,
								LeadingIcon: symbols.VpnKey.Draw,
								Disabled:    s.Login.Submitting,
							})
							submitBtn.Grow(1)
							if submitBtn.Clicked() {
								s.SubmitLogin()
							}

							if s.Snapshot.HasData() {
								if md3e.Button(c.Key("login-offline-btn"), "离线浏览缓存", md3e.ButtonOptions{
									Variant: md3e.ButtonOutlined,
									Size:    tokens.SizeM,
								}).Clicked() {
									s.Navigate("dashboard")
								}
							}
						})

						ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
							md3e.TextWith(c, "共享数据目录："+s.DataDir, md3e.TextOptions{
								Role:     tokens.LabelSmall,
								Color:    cs.OnSurfaceVariant,
								MaxLines: 1,
								Truncate: md3e.TruncateMiddle,
							})
							if md3e.Button(c.Key("login-open-official"), "浏览器访问教务网", md3e.ButtonOptions{
								Variant:      md3e.ButtonText,
								Size:         tokens.SizeXS,
								TrailingIcon: symbols.OpenInNew.Draw,
							}).Clicked() {
								s.OpenExternal(s.Config.EffectiveAcademicBase())
							}
						})
					})
				}, theme.TonalSurfaceCardOptions{
					Padding: 22,
					Radius:  theme.RadiusCard,
				})
			})
		})
	})
}
