package ui

import (
	"fmt"
	"path/filepath"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/shape"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildProfileView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	// 默认通过 Query.Profile() 读取脱敏档案；用户主动切换后才展示原始值。
	data := s.Query.Profile()
	p := data.Profile
	if s.ProfileReveal {
		p = s.Snapshot.Profile()
	}

	pageContainer(c, &s.ProfileScroll, func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
			md3e.TextWith(c, s.T("desktop.profile.title"), md3e.TextOptions{
				Role:       tokens.HeadlineMedium,
				Emphasized: true,
				Color:      cs.OnBackground,
			})
			label := s.T("desktop.profile.showFull")
			if s.ProfileReveal {
				label = s.T("desktop.profile.maskPrivate")
			}
			if md3e.Button(c.Key("profile-reveal-toggle"), label, md3e.ButtonOptions{
				Variant:     md3e.ButtonTonal,
				Size:        tokens.SizeXS,
				LeadingIcon: symbols.Visibility.Draw,
			}).Clicked() {
				s.ProfileReveal = !s.ProfileReveal
			}
		})

		// 顶部身份卡
		theme.BentoAccentCard(c.Key("profile-hero"), func() {
			ui.Row(c).FillWidth().Gap(16).AlignItems(ui.Center).Children(func() {
				if s.ProfileBitmap != nil {
					md3e.Image(c.Key("profile-photo"), s.ProfileBitmap, md3e.ImageOptions{
						Width:     60,
						Height:    60,
						Fit:       ui.Cover,
						Radius:    18,
						HasRadius: true,
						Label:     "学生照片",
					})
				} else {
					md3e.Avatar(c.Key("profile-avatar"), md3e.AvatarOptions{
						Text:  nonEmptyText(p.RealName, "学生"),
						Size:  60,
						Shape: theme.OrganicPolygon(theme.OrganicCookie9Sided),
						Tone:  md3e.TonePrimary,
					})
				}
				ui.Column(c).Grow(1).MinWidth(0).Gap(4).Children(func() {
					ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
						md3e.TextWith(c, nonEmptyText(p.RealName, "未同步姓名"), md3e.TextOptions{
							Role:       tokens.HeadlineSmall,
							Emphasized: true,
							Color:      cs.OnPrimaryContainer,
						})
						if status := p.VerifiedStatus(); status != "" {
							theme.MetricPill(c, status, theme.MetricPillOptions{
								ContainerColor: cs.Primary,
								ContentColor:   cs.OnPrimary,
							})
						}
					})
					md3e.TextWith(c, fmt.Sprintf("学号：%s · %s", nonEmptyText(p.StudentNumber, "未登录"), nonEmptyText(p.StudentType, "本科生")), md3e.TextOptions{
						Role:        tokens.BodyMedium,
						Color:       cs.OnPrimaryContainer.Alpha(0.85),
						TabularNums: true,
					})
					org := strings.Trim(strings.Join([]string{p.College, p.Major, p.ClassName}, " · "), " ·")
					if org != "" {
						md3e.TextWith(c, org, md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cs.OnPrimaryContainer.Alpha(0.76),
						})
					}
				})
			})
		}, theme.BentoAccentCardOptions{
			ContainerColor: cs.PrimaryContainer,
			ContentColor:   cs.OnPrimaryContainer,
			Shape:          theme.OrganicCookie9Sided,
			Corner:         shape.CornerTopRight,
			Radius:         theme.RadiusHero,
			Padding:        22,
		})

		// 基本信息与隐私脱敏信息双栏
		md3e.BentoGrid(c.Key("profile-info-grid"), func() {
			theme.TonalSurfaceCard(c.Key("profile-academic-info"), func() {
				ui.Column(c).FillWidth().Gap(10).Children(func() {
					md3e.TextWith(c, "院系与培养信息", md3e.TextOptions{
						Role:       tokens.TitleSmall,
						Emphasized: true,
					})
					detailRow(c, cs, "学院", nonEmptyText(p.College, "—"))
					detailRow(c, cs, "专业", nonEmptyText(p.Major, "—"))
					detailRow(c, cs, "专业方向", nonEmptyText(p.Direction, "—"))
					detailRow(c, cs, "年级", nonEmptyText(p.Grade, "—"))
					detailRow(c, cs, "行政班级", nonEmptyText(p.ClassName, "—"))
					detailRow(c, cs, "学生类别", nonEmptyText(p.StudentType, "—"))
					detailRow(c, cs, "学籍状态", nonEmptyText(p.VerifiedStatus(), "未记录"))
				})
			}, theme.TonalSurfaceCardOptions{Padding: 18, Radius: theme.RadiusBentoCard})

			theme.TonalSurfaceCard(c.Key("profile-private-info"), func() {
				ui.Column(c).FillWidth().Gap(10).Children(func() {
					ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
						title := "证件与联系信息（打码保护）"
						tag := "只读脱敏"
						if s.ProfileReveal {
							title = "证件与联系信息（完整）"
							tag = "已显示完整信息"
						}
						md3e.TextWith(c, title, md3e.TextOptions{
							Role:       tokens.TitleSmall,
							Emphasized: true,
						})
						theme.MetricPill(c, tag, theme.MetricPillOptions{
							ContainerColor: cs.SurfaceContainerHigh,
							ContentColor:   cs.OnSurfaceVariant,
							Radius:         theme.RadiusBentoTag,
						})
					})
					detailRow(c, cs, "证件号码", nonEmptyText(p.IDCard, "—"))
					detailRow(c, cs, "手机号码", nonEmptyText(p.Phone, "—"))
					detailRow(c, cs, "电子邮箱", nonEmptyText(p.Email, "—"))
					detailRow(c, cs, "通讯地址", nonEmptyText(p.Address, "—"))
					detailRow(c, cs, "邮政编码", nonEmptyText(p.PostalCode, "—"))
				})
			}, theme.TonalSurfaceCardOptions{Padding: 18, Radius: theme.RadiusBentoCard})
		}, md3e.BentoGridOptions{
			CompactColumns:  1,
			MediumColumns:   2,
			ExpandedColumns: 2,
			Gap:             14,
		})

		if len(p.Changes) > 0 {
			theme.TonalSurfaceCard(c.Key("profile-changes"), func() {
				ui.Column(c).FillWidth().Gap(10).Children(func() {
					md3e.TextWith(c, "学籍异动记录", md3e.TextOptions{
						Role:       tokens.TitleSmall,
						Emphasized: true,
					})
					for i, ch := range p.Changes {
						ui.Row(c.Key(fmt.Sprintf("prof-chg-%d", i))).
							FillWidth().
							Background(cs.SurfaceContainerLow).
							Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
							Padding(10, 12, 10, 12).
							Gap(10).
							Children(func() {
								theme.MetricPill(c, nonEmptyText(ch.Kind, "异动"), theme.MetricPillOptions{
									ContainerColor: cs.PrimaryContainer,
									ContentColor:   cs.OnPrimaryContainer,
									Radius:         theme.RadiusBentoTag,
								})
								ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
									md3e.TextWith(c, nonEmptyText(ch.Date, "未知日期")+" · "+nonEmptyText(ch.Reason, ""), md3e.TextOptions{
										Role: tokens.BodySmall,
									})
									if ch.Remark != "" {
										md3e.TextWith(c, ch.Remark, md3e.TextOptions{
											Role:  tokens.LabelSmall,
											Color: cs.OnSurfaceVariant,
										})
									}
								})
							})
					}
				})
			}, theme.TonalSurfaceCardOptions{Padding: 18, Radius: theme.RadiusBentoCard})
		}
	})
}

func buildSettingsView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	pageContainer(c, &s.SettingsScroll, func() {
		md3e.TextWith(c, s.T("desktop.settings.title"), md3e.TextOptions{Role: tokens.HeadlineMedium, Emphasized: true, Color: cs.OnBackground})

		// 保留原卡片和入口；展开内容区域双列，紧凑区域单列。
		md3e.BentoGrid(c.Key("settings-start-grid"), func() {
			// 功能导览独立卡片：入口放在设置首屏。
			theme.TonalSurfaceCard(c.Key("settings-guide-card"), func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
					ui.Row(c).Gap(12).AlignItems(ui.Center).Children(func() {
						theme.OrganicIconBadge(c, symbols.Explore.Draw, theme.OrganicIconBadgeOptions{
							Shape:          theme.OrganicClover4Leaf,
							Size:           42,
							ContainerColor: cs.SecondaryContainer,
							IconColor:      cs.OnSecondaryContainer,
						})
						ui.Column(c).Gap(3).Children(func() {
							md3e.TextWith(c, s.T("desktop.settings.guideTitle"), md3e.TextOptions{
								Role:       tokens.TitleMedium,
								Emphasized: true,
							})
							md3e.BodyText(c, s.T("desktop.settings.guideDesc1"), md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: cs.OnSurfaceVariant,
							})
							md3e.BodyText(c, s.T("desktop.settings.guideDesc2"), md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: cs.OnSurfaceVariant,
							})
						})
					})
					if md3e.Button(c.Key("settings-guide"), s.T("desktop.settings.startGuide"), md3e.ButtonOptions{
						Variant:     md3e.ButtonTonal,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.Explore.Draw,
						Disabled:    s.Guide.Active,
					}).Clicked() {
						s.StartGuide(true)
					}
				})
			}, theme.TonalSurfaceCardOptions{Padding: 20, Radius: theme.RadiusCard})

			// AI 助手独立入口，与教务连接配置分开。
			guideArea := theme.TonalSurfaceCard(c.Key("settings-ai-card"), func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
					ui.Row(c).Gap(12).AlignItems(ui.Center).Children(func() {
						theme.OrganicIconBadge(c, symbols.AutoAwesome.Draw, theme.OrganicIconBadgeOptions{
							Shape:          theme.OrganicSoftBurst,
							Size:           42,
							ContainerColor: cs.PrimaryContainer,
							IconColor:      cs.OnPrimaryContainer,
						})
						ui.Column(c).Gap(3).Children(func() {
							ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
								md3e.TextWith(c, s.T("desktop.settings.aiTitle"), md3e.TextOptions{
									Role:       tokens.TitleMedium,
									Emphasized: true,
								})
								tone := theme.StatusWarning
								text := s.T("desktop.settings.aiNotReady")
								if s.CanUseAI() {
									tone, text = theme.StatusSuccess, s.T("desktop.settings.aiReady")
								}
								theme.StatusPill(c, text, tone, theme.StatusPillOptions{Dot: true})
							})
							modelSummary := nonEmptyText(s.Settings.AIModel, s.T("desktop.settings.aiModelUnset"))
							md3e.BodyText(c, s.T("desktop.settings.aiModelSummary", "model", modelSummary), md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: cs.OnSurfaceVariant,
							})
							md3e.BodyText(c, s.T("desktop.settings.aiDesc"), md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: cs.OnSurfaceVariant,
							})
						})
					})
					if md3e.Button(c.Key("settings-open-ai-dialog"), s.T("desktop.settings.configAI"), md3e.ButtonOptions{
						Variant:     md3e.ButtonTonal,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.Tune.Draw,
					}).Clicked() {
						s.Settings.ShowAPIKey = false
						s.Settings.AIDialogOpen = true
					}
				})
			}, theme.TonalSurfaceCardOptions{Padding: 20, Radius: theme.RadiusCard})
			guideAnchor(c, s, "assistant", guideArea)
		}, md3e.BentoGridOptions{
			CompactColumns:  1,
			MediumColumns:   1,
			ExpandedColumns: 2,
			Gap:             16,
			Label:           "功能导览与 AI 学业助手",
		})

		// 1. 外观与主题（页面直接显示三主题切换与颜色风格摘要，具体风格设置进超大弹窗）
		theme.TonalSurfaceCard(c.Key("settings-appearance-card"), func() {
			ui.Column(c).FillWidth().Gap(14).Children(func() {
				md3e.TextWith(c, s.T("desktop.settings.appearanceTitle"), md3e.TextOptions{
					Role:       tokens.TitleMedium,
					Emphasized: true,
				})
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
					md3e.TextWith(c, s.T("desktop.settings.themeMode"), md3e.TextOptions{Role: tokens.BodyMedium})
					modeIdx := int(s.ThemeMode)
					theme.GlassSegmentedTabs(c.Key("settings-theme-mode"), []md3e.TabItem{
						{Key: "auto", Label: s.T("desktop.settings.themeAuto"), Icon: symbols.Contrast.Draw},
						{Key: "light", Label: s.T("desktop.settings.themeLight"), Icon: symbols.LightMode.Draw},
						{Key: "dark", Label: s.T("desktop.settings.themeDark"), Icon: symbols.DarkMode.Draw},
					}, md3e.PillTabsOptions{
						Selected: &modeIdx,
						Label:    s.T("desktop.settings.themeMode"),
						Changed: func(i int) {
							s.SetThemeMode(app.ThemeMode(i))
						},
					})
				})

				buildInterfacePalettes(c, s)
				if s.Dashboard.Layout.Appearance.InterfacePalette == "" {
					ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
						ui.Column(c).Gap(2).Children(func() {
							md3e.TextWith(c, "颜色风格与莫奈取色", md3e.TextOptions{Role: tokens.BodyMedium})
							md3e.TextWith(c, fmt.Sprintf("当前：%s · %s", themeColorSourceLabel(s.ColorSource), themeVariantLabel(s.ColorVariant)), md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: cs.OnSurfaceVariant,
							})
						})
						if md3e.Button(c.Key("settings-open-monet-dialog"), "具体风格设置", md3e.ButtonOptions{
							Variant:     md3e.ButtonTonal,
							Size:        tokens.SizeS,
							LeadingIcon: symbols.Palette.Draw,
						}).Clicked() {
							s.Settings.MonetDialogOpen = true
						}
					})
				}
				ui.Column(c).FillWidth().Gap(8).Children(func() {
					settingsNavCardRow(c, cs, "settings-appearance", symbols.Palette.Draw, s.T("desktop.settings.interfaceSettings"), "", func() {
						s.Navigate("appearance")
					})
					settingsNavCardRow(c, cs, "settings-language", symbols.Public.Draw, s.T("desktop.settings.language"), languageOptionLabel(s.Locale(), s.LanguagePreference()), func() {
						s.Navigate("language")
					})
				})

			})
		}, theme.TonalSurfaceCardOptions{Padding: 20, Radius: theme.RadiusCard})

		// 2. 教务连接与共享目录
		theme.TonalSurfaceCard(c.Key("settings-campus-card"), func() {
			ui.Column(c).FillWidth().Gap(12).Children(func() {
				md3e.TextWith(c, s.T("desktop.settings.campusTitle"), md3e.TextOptions{
					Role:       tokens.TitleMedium,
					Emphasized: true,
				})
				buildConnectionModeRow(c, s, "settings")
				if s.Config.UsingATrust() && !s.Settings.ShowCustomBase {
					buildATrustPanel(c, s, "settings")
				}
				customActive := s.Settings.ShowCustomBase || s.ConnectionMode() == config.ConnectionModeCustom
				if customActive {
					md3e.TextWith(c, "请在下方填写自定义教务地址（如内网镜像或反向代理），点击「应用自定义地址」或按回车保存。", md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.Primary,
					})
				}
				theme.TextInput(c, "settings-academic-base", &s.Settings.AcademicBaseURL, theme.TextInputOptions{
					Label:          s.T("desktop.settings.baseLabel"),
					Placeholder:    campus.OfficialBaseURL,
					LeadingIcon:    symbols.Lan.Draw,
					SupportingText: s.T("desktop.settings.baseSupport"),
					OnChanged: func(string) {
						_ = s.SaveSettingsQuiet()
					},
					OnSubmitted: func(string) {
						_ = s.SaveSettings()
					},
				})
				ui.Row(c).Gap(8).Wrap().Children(func() {
					if customActive {
						if md3e.Button(c.Key("settings-base-apply"), s.T("desktop.settings.applyCustomBase"), md3e.ButtonOptions{
							Variant: md3e.ButtonTonal,
							Size:    tokens.SizeXS,
						}).Clicked() {
							_ = s.SaveSettings()
						}
					}
					if md3e.Button(c.Key("settings-base-reset"), s.T("desktop.settings.resetBase"), md3e.ButtonOptions{
						Variant: md3e.ButtonOutlined,
						Size:    tokens.SizeXS,
					}).Clicked() {
						s.Settings.ShowCustomBase = false
						if err := s.ApplyAcademicBase(campus.OfficialBaseURL, true); err != nil {
							s.Settings.SaveMessage = "恢复官方地址失败：" + err.Error()
						} else {
							s.Settings.SaveMessage = "已恢复官方教务地址"
							s.Toast("已恢复官方教务地址")
						}
					}
					if s.Snapshot.LoggedIn() {
						if md3e.Button(c.Key("settings-logout"), s.T("desktop.settings.logout"), md3e.ButtonOptions{
							Variant:     md3e.ButtonTonal,
							Size:        tokens.SizeXS,
							LeadingIcon: symbols.PowerSettingsNew.Draw,
						}).Clicked() {
							s.Logout()
						}
					} else {
						if md3e.Button(c.Key("settings-goto-login"), s.T("desktop.settings.gotoLogin"), md3e.ButtonOptions{
							Variant:     md3e.ButtonTonal,
							Size:        tokens.SizeXS,
							LeadingIcon: symbols.VpnKey.Draw,
						}).Clicked() {
							s.Navigate("login")
						}
					}
				})
				md3e.TextWith(c, s.T("desktop.settings.dataDir", "source", string(s.DirSource), "dir", s.DataDir), md3e.TextOptions{
					Role:  tokens.LabelSmall,
					Color: cs.OnSurfaceVariant,
				})
			})
		}, theme.TonalSurfaceCardOptions{Padding: 20, Radius: theme.RadiusCard})

		buildSettingsCLI(c, s)
		buildSettingsServices(c, s)
		buildSettingsAbout(c, s)
		buildSettingsUninstall(c, s)
	})
	// 弹窗统一放在 pageContainer 外层，避免 0x0 锚点参与 Gap(16) 产生多余间距
	buildSettingsMonetDialog(c, s)
	buildSettingsAIDialog(c, s)
	buildSettingsCLIDialog(c, s)
	buildSettingsAboutDialog(c, s)
	buildClearCacheDialog(c, s)
	buildFeedbackDialog(c, s)
}

func themeColorSourceLabel(src theme.ColorSource) string {
	switch src {
	case theme.ColorSourceSystem:
		return "跟随系统强调色"
	case theme.ColorSourceMonet:
		return "莫奈预设 / 自定义取色"
	default:
		return "BetterHRBUST 品牌默认"
	}
}

func themeVariantLabel(v tokens.Variant) string {
	switch v {
	case tokens.Expressive:
		return "表现力"
	case tokens.Vibrant:
		return "鲜明"
	case tokens.Neutral:
		return "中性"
	default:
		return "色调点"
	}
}

func buildSettingsMonetDialog(c *ui.Context, s *app.State) {
	if !s.Settings.MonetDialogOpen {
		return
	}
	theme.AlertDialog(c.Key("settings-monet-dialog"), &s.Settings.MonetDialogOpen, md3e.AlertDialogOptions{
		Headline:       "具体风格设置与莫奈取色",
		DismissOnScrim: true,
		Width:          860,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(12).Children(func() {
				buildSettingsMonetSection(c, s)
			})
		},
		Confirm: &md3e.DialogAction{
			Label: "完成",
		},
	})
}

func buildSettingsAIDialog(c *ui.Context, s *app.State) {
	if !s.Settings.AIDialogOpen {
		return
	}
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	theme.AlertDialog(c.Key("settings-ai-dialog"), &s.Settings.AIDialogOpen, md3e.AlertDialogOptions{
		Headline:       "AI 学业助手配置（OpenAI 兼容接口）",
		DismissOnScrim: true,
		Width:          860,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
					ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
						md3e.TextWith(c, "启用状态", md3e.TextOptions{
							Role:       tokens.TitleSmall,
							Emphasized: true,
						})
						tone := theme.StatusWarning
						text := "未就绪"
						if s.CanUseAI() {
							tone, text = theme.StatusSuccess, "已就绪"
						}
						theme.StatusPill(c, text, tone, theme.StatusPillOptions{Dot: true})
					})
					prevEnabled := s.Settings.AIEnabled
					theme.LiquidGlassSwitch(c.Key("settings-ai-enabled"), &s.Settings.AIEnabled, md3e.SwitchOptions{
						Label: "启用 AI 助手",
					})
					if s.Settings.AIEnabled != prevEnabled {
						_ = s.SaveSettingsQuiet()
					}
				})

				// 数据出网与隐私同意开关
				pal := theme.WarningBannerColors(th.Dark)
				ui.Row(c).FillWidth().Background(pal.Container).Border(1, pal.Border).Radius(theme.ScaledRadius(c, theme.RadiusLarge)).Padding(12, 14, 12, 14).Gap(12).AlignItems(ui.Center).Children(func() {
					ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
						md3e.TextWith(c, "数据出网与隐私同意", md3e.TextOptions{
							Role:       tokens.LabelLarge,
							Emphasized: true,
							Color:      pal.Content,
						})
						md3e.TextWith(c, "开启后对话提问与只读工具查询结果（学籍证件已强制打码）会发送到您配置的模型服务商。", md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: pal.Content.Alpha(0.90),
						})
					})
					prevConsent := s.Settings.AIConsent
					theme.LiquidGlassSwitch(c.Key("settings-ai-consent"), &s.Settings.AIConsent, md3e.SwitchOptions{
						Label: "同意数据出网",
					})
					if s.Settings.AIConsent != prevConsent {
						_ = s.SaveSettingsQuiet()
					}
				})

				md3e.LabelText(c, "模型与连接", md3e.TextOptions{
					Role: tokens.TitleSmall, Emphasized: true, Color: cs.OnSurfaceVariant,
				})
				theme.TextInput(c, "settings-ai-base", &s.Settings.AIBaseURL, theme.TextInputOptions{
					Label:       "接口地址（Base URL，含 /v1）",
					Placeholder: "https://api.deepseek.com/v1",
					LeadingIcon: symbols.Link.Draw,
					OnChanged: func(string) {
						_ = s.SaveSettingsQuiet()
					},
				})
				theme.TextInput(c, "settings-ai-model", &s.Settings.AIModel, theme.TextInputOptions{
					Label:       "模型名称（Model）",
					Placeholder: "deepseek-flash",
					LeadingIcon: symbols.AutoAwesome.Draw,
					OnChanged: func(string) {
						_ = s.SaveSettingsQuiet()
					},
				})

				keyIcon := symbols.Visibility.Draw
				keyLabel := "显示密钥"
				if s.Settings.ShowAPIKey {
					keyIcon = symbols.VisibilityOff.Draw
					keyLabel = "隐藏密钥"
				}
				theme.TextInput(c, "settings-ai-key", &s.Settings.AIAPIKey, theme.TextInputOptions{
					Label:          "API Key（本机保存）",
					SupportingText: "共享配置 ai-config.json 使用 0600 权限。",
					Placeholder:    "sk-...",
					LeadingIcon:    symbols.VpnKey.Draw,
					TrailingIcon:   keyIcon,
					TrailingLabel:  keyLabel,
					Password:       !s.Settings.ShowAPIKey,
					OnTrailing: func() {
						s.Settings.ShowAPIKey = !s.Settings.ShowAPIKey
					},
					OnChanged: func(string) {
						_ = s.SaveSettingsQuiet()
					},
				})

				ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Wrap().Children(func() {
					testLabel := "测试 AI 连接"
					if s.Settings.TestingAI {
						testLabel = "测试中…"
					}
					if md3e.Button(c.Key("settings-test-ai-btn"), testLabel, md3e.ButtonOptions{
						Variant:     md3e.ButtonTonal,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.Bolt.Draw,
						Disabled:    s.Settings.TestingAI,
					}).Clicked() {
						s.TestAIConnection()
					}
					if md3e.Button(c.Key("settings-ai-clear-key"), "清除 API Key", md3e.ButtonOptions{
						Variant: md3e.ButtonText,
						Size:    tokens.SizeS,
					}).Clicked() {
						s.ClearAIKey()
					}
				})
				if s.Settings.AITestMessage != "" {
					msgCol := cs.Error
					if s.Settings.AITestOK {
						msgCol = theme.SuccessColorsFor(th).Accent
					}
					md3e.TextWith(c, s.Settings.AITestMessage, md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: msgCol,
					})
				}
				md3e.BodyText(c, "AI 就绪且使用 DeepSeek 官方接口时，可在对话区使用语音输入。", md3e.TextOptions{
					Role: tokens.BodySmall, Color: cs.OnSurfaceVariant,
				})

				md3e.LabelText(c, "对话参数", md3e.TextOptions{
					Role: tokens.TitleSmall, Emphasized: true, Color: cs.OnSurfaceVariant,
				})
				temperatureOptions := []float64{0.1, 0.3, 0.7, 1.0}
				temperatureIdx := 1
				for i, value := range temperatureOptions {
					if value == s.Settings.AITemperature {
						temperatureIdx = i
					}
				}
				ui.Column(c).FillWidth().Gap(4).Children(func() {
					md3e.LabelText(c, "温度", md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.OnSurfaceVariant})
					theme.GlassSegmentedTabs(c.Key("settings-ai-temperature"), []md3e.TabItem{
						{Key: "0.1", Label: "0.1"}, {Key: "0.3", Label: "0.3"},
						{Key: "0.7", Label: "0.7"}, {Key: "1.0", Label: "1.0"},
					}, md3e.PillTabsOptions{
						Selected: &temperatureIdx,
						Label:    "AI 温度",
						Changed: func(i int) {
							if i >= 0 && i < len(temperatureOptions) {
								s.Settings.AITemperature = temperatureOptions[i]
								_ = s.SaveSettingsQuiet()
							}
						},
					})
				})

				roundOptions := []int{4, 8, 12, 16}
				roundIdx := 1
				for i, value := range roundOptions {
					if value == s.Settings.AIMaxToolRounds {
						roundIdx = i
					}
				}
				ui.Column(c).FillWidth().Gap(4).Children(func() {
					md3e.LabelText(c, "工具轮次上限", md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.OnSurfaceVariant})
					theme.GlassSegmentedTabs(c.Key("settings-ai-rounds"), []md3e.TabItem{
						{Key: "4", Label: "4"}, {Key: "8", Label: "8"},
						{Key: "12", Label: "12"}, {Key: "16", Label: "16"},
					}, md3e.PillTabsOptions{
						Selected: &roundIdx,
						Label:    "AI 工具轮次",
						Changed: func(i int) {
							if i >= 0 && i < len(roundOptions) {
								s.Settings.AIMaxToolRounds = roundOptions[i]
								_ = s.SaveSettingsQuiet()
							}
						},
					})
				})

				timeoutOptions := []int{60, 120, 300}
				timeoutIdx := 1
				for i, value := range timeoutOptions {
					if value == s.Settings.AITimeoutSecond {
						timeoutIdx = i
					}
				}
				ui.Column(c).FillWidth().Gap(4).Children(func() {
					md3e.LabelText(c, "请求超时", md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.OnSurfaceVariant})
					theme.GlassSegmentedTabs(c.Key("settings-ai-timeout"), []md3e.TabItem{
						{Key: "60", Label: "60s"}, {Key: "120", Label: "120s"}, {Key: "300", Label: "300s"},
					}, md3e.PillTabsOptions{
						Selected: &timeoutIdx,
						Label:    "AI 请求超时",
						Changed: func(i int) {
							if i >= 0 && i < len(timeoutOptions) {
								s.Settings.AITimeoutSecond = timeoutOptions[i]
								_ = s.SaveSettingsQuiet()
							}
						},
					})
				})

				md3e.LabelText(c, "学籍与登录辅助", md3e.TextOptions{
					Role: tokens.TitleSmall, Emphasized: true, Color: cs.OnSurfaceVariant,
				})
				prevSendProfile := s.Settings.AISendProfile
				theme.LiquidGlassSwitch(c.Key("settings-ai-send-profile"), &s.Settings.AISendProfile, md3e.SwitchOptions{
					Label: "发送学籍（证件号与手机号仍强制打码）",
				})
				if s.Settings.AISendProfile != prevSendProfile {
					_ = s.SaveSettingsQuiet()
				}
				prevAutoCaptcha := s.Settings.AutoFillCaptcha
				md3e.Checkbox(c.Key("settings-ai-captcha"), &s.Settings.AutoFillCaptcha, md3e.CheckboxOptions{
					Label: "登录页加载验证码后自动调用视觉模型识码",
				})
				if s.Settings.AutoFillCaptcha != prevAutoCaptcha {
					_ = s.SaveSettingsQuiet()
				}
				prevSilent := s.Settings.AISilentLogin
				md3e.Checkbox(c.Key("settings-ai-silent-login"), &s.Settings.AISilentLogin, md3e.CheckboxOptions{
					Label: "静默登录：启动时若登录失效，自动用已记住的账号密码与 AI 识码重新登录",
				})
				if s.Settings.AISilentLogin != prevSilent {
					_ = s.SaveSettingsQuiet()
				}

				ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Wrap().Children(func() {
					if md3e.Button(c.Key("settings-ai-reset"), "恢复默认", md3e.ButtonOptions{
						Variant: md3e.ButtonText,
						Size:    tokens.SizeS,
					}).Clicked() {
						s.ResetAISettings()
					}
					if s.Settings.SaveMessage != "" {
						md3e.TextWith(c, s.Settings.SaveMessage, md3e.TextOptions{
							Role:  tokens.LabelMedium,
							Color: cs.Primary,
						})
					}
				})

				md3e.LabelText(c, "配置："+filepath.Join(s.DataDir, "ai-config.json"), md3e.TextOptions{
					Role:  tokens.LabelSmall,
					Color: cs.OnSurfaceVariant,
				})

			})
		},
		Confirm: &md3e.DialogAction{
			Label: "完成",
		},
	})
}
