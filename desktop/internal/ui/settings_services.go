package ui

import (
	"fmt"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/feedback"
	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildSettingsCLI(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	colors := th.Colors
	if !s.CLI.Loaded {
		s.RefreshCLIStatus()
	}
	info := s.CLI
	theme.TonalSurfaceCard(c.Key("settings-cli-card"), func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
			ui.Row(c).Gap(12).AlignItems(ui.Center).Children(func() {
				theme.OrganicIconBadge(c, symbols.Terminal.Draw, theme.OrganicIconBadgeOptions{
					Shape:          theme.OrganicArch,
					Size:           42,
					ContainerColor: colors.SecondaryContainer,
					IconColor:      colors.OnSecondaryContainer,
				})
				ui.Column(c).Gap(3).Children(func() {
					ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
						md3e.TitleText(c, "命令行模式（CLI）", md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
						if info.Installed {
							theme.StatusPill(c, "已就绪", theme.StatusSuccess, theme.StatusPillOptions{Dot: true})
						} else {
							theme.StatusPill(c, "未检测到 CLI", theme.StatusWarning, theme.StatusPillOptions{Dot: true})
						}
					})
					md3e.BodyText(c, "在终端只读查询本地教务缓存 · 支持导出 SKILL 给 AI 工具使用", md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: colors.OnSurfaceVariant,
					})
				})
			})
			ui.Row(c).Gap(8).Wrap().AlignItems(ui.Center).Children(func() {
				if md3e.Button(c.Key("settings-cli-download-skill-outer"), "下载 SKILL", md3e.ButtonOptions{
					Variant:     md3e.ButtonOutlined,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.Download.Draw,
				}).Clicked() {
					s.DownloadCLISkill()
				}
				if md3e.Button(c.Key("settings-open-cli-dialog"), "打开命令行设置", md3e.ButtonOptions{
					Variant:     md3e.ButtonTonal,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.Terminal.Draw,
				}).Clicked() {
					s.RefreshCLIStatus()
					s.Settings.CLIDialogOpen = true
				}
			})
		})
	}, theme.TonalSurfaceCardOptions{Padding: 20, Radius: theme.RadiusCard})
}

func buildSettingsCLIDialog(c *ui.Context, s *app.State) {
	if !s.Settings.CLIDialogOpen {
		return
	}
	th := md3e.CurrentTheme(c)
	colors := th.Colors
	if !s.CLI.Loaded {
		s.RefreshCLIStatus()
	}
	info := s.CLI

	theme.AlertDialog(c.Key("settings-cli-dialog"), &s.Settings.CLIDialogOpen, md3e.AlertDialogOptions{
		Headline:       "命令行模式（CLI）与 SKILL",
		SupportingText: "在终端查询本地教务缓存 · 只读、不联网、不需要验证码",
		DismissOnScrim: true,
		Width:          900,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
					ui.Row(c).Gap(8).Wrap().AlignItems(ui.Center).Children(func() {
						if md3e.Button(c.Key("settings-cli-download-skill"), "一键下载 SKILL", md3e.ButtonOptions{
							Variant:     md3e.ButtonFilled,
							Size:        tokens.SizeXS,
							LeadingIcon: symbols.Download.Draw,
						}).Clicked() {
							s.DownloadCLISkill()
						}
						if md3e.Button(c.Key("settings-cli-refresh"), "刷新状态", md3e.ButtonOptions{
							Variant:     md3e.ButtonOutlined,
							Size:        tokens.SizeXS,
							LeadingIcon: symbols.Refresh.Draw,
						}).Clicked() {
							s.RefreshCLIStatus()
						}
					})
					if info.SkillSavedPath != "" {
						md3e.LabelText(c, "已保存至："+info.SkillSavedPath, md3e.TextOptions{
							Role:  tokens.LabelSmall,
							Color: theme.SuccessColorsFor(th).Accent,
						})
					}
				})

				cliStatus := "未找到 BetterHRBUSTCLI"
				cliTone := theme.StatusDanger
				if info.Installed {
					cliStatus = info.Path
					cliTone = theme.StatusSuccess
				}
				dataStatus := "本地暂无缓存"
				dataTone := theme.StatusWarning
				if info.HasData {
					dataStatus = fmt.Sprintf("成绩 %d 条 · 考试 %d 条 · 课表 %d 格", info.Scores, info.Exams, info.TimetableCell)
					dataTone = theme.StatusSuccess
				}
				loginStatus := "未登录"
				loginTone := theme.StatusWarning
				if info.LoggedIn {
					loginStatus = "已登录"
					if info.Account != "" {
						loginStatus += " · " + info.Account
					}
					loginTone = theme.StatusSuccess
				} else if info.HasData {
					loginStatus = "离线缓存（仍可查询）"
				}
				statusCards := []struct {
					Label, Value string
					Tone         theme.StatusTone
				}{
					{"命令行程序", cliStatus, cliTone},
					{"数据源", dataStatus, dataTone},
					{"登录状态", loginStatus, loginTone},
				}
				md3e.BentoGrid(c.Key("settings-cli-status"), func() {
					for i, card := range statusCards {
						cardCopy := card
						ui.Column(c.Key(fmt.Sprintf("settings-cli-status-%d", i))).
							FillWidth().
							Background(colors.SurfaceContainerLow).
							Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
							Padding(10).
							Gap(5).
							Children(func() {
								theme.StatusPill(c, cardCopy.Label, cardCopy.Tone, theme.StatusPillOptions{Dot: true})
								md3e.LabelText(c, cardCopy.Value, md3e.TextOptions{
									Role:     tokens.LabelSmall,
									Color:    colors.OnSurfaceVariant,
									MaxLines: 2,
								})
							})
					}
				}, md3e.BentoGridOptions{
					CompactColumns: 1, MediumColumns: 3, ExpandedColumns: 3, Gap: 10, Label: "命令行状态",
				})

				if info.LastSyncError != "" {
					theme.FeedbackBanner(c, "settings-cli-sync-error", theme.StatusWarning, "上次同步存在失败项",
						info.LastSyncError+"（在终端执行 BetterHRBUSTCLI check 可查看完整明细）")
				}

				md3e.LabelText(c, "命令速查（任意命令追加 --json 可获得机器可读输出）", md3e.TextOptions{
					Role:       tokens.LabelLarge,
					Emphasized: true,
					Color:      colors.OnSurface,
				})
				commands := []struct{ Command, Description string }{
					{"BetterHRBUSTCLI status", "登录状态、本地数据条数、上次同步时间"},
					{"BetterHRBUSTCLI summary [--date 日期]", "概览：身份、当日课程、近期考试、学业指标"},
					{"BetterHRBUSTCLI timetable", "课程表（--week / --today / --date / --course）"},
					{"BetterHRBUSTCLI scores", "成绩与 GPA（--course / --property / --failed / --merged）"},
					{"BetterHRBUSTCLI exams [--days N]", "考试日程（默认近期，--all 全部）"},
					{"BetterHRBUSTCLI plan [--group 关键字]", "培养方案各课组学分完成度"},
					{"BetterHRBUSTCLI notices [--query 关键字]", "教学公告（--week / --limit）"},
					{"BetterHRBUSTCLI profile", "学籍档案（证件号、手机号默认打码）"},
					{"BetterHRBUSTCLI courses [--query 关键字]", "本学期课程名录"},
					{"BetterHRBUSTCLI check [--strict]", "错误检查：数据完整性、会话与同步失败项"},
					{"BetterHRBUSTCLI doctor", "数据文件、路径与缓存键诊断"},
					{"BetterHRBUSTCLI skill --save .", "把 SKILL 写入当前目录，供 AI 工具使用"},
				}
				for i, item := range commands {
					itemCopy := item
					ui.Row(c.Key(fmt.Sprintf("settings-cli-cmd-%d", i))).
						FillWidth().
						Background(colors.SurfaceContainerLow).
						Radius(theme.ScaledRadius(c, theme.RadiusMedium)).
						Padding(7, 10, 7, 10).
						Gap(8).
						AlignItems(ui.Center).
						Children(func() {
							md3e.LabelText(c, itemCopy.Command, md3e.TextOptions{
								Role:     tokens.LabelMedium,
								Color:    colors.OnSurface,
								MaxLines: 1,
							})
							md3e.LabelText(c, itemCopy.Description, md3e.TextOptions{
								Role:     tokens.LabelSmall,
								Color:    colors.OnSurfaceVariant,
								MaxLines: 1,
							})
						})
				}

				example := "BetterHRBUSTCLI status"
				if info.Path != "" {
					example = fmt.Sprintf("\"%s\" status", info.Path)
				}
				ui.Row(c).FillWidth().Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
					md3e.LabelText(c, example, md3e.TextOptions{
						Role:     tokens.LabelSmall,
						Color:    colors.OnSurfaceVariant,
						MaxLines: 1,
					})
					if md3e.Button(c.Key("settings-cli-copy"), "复制命令", md3e.ButtonOptions{
						Variant:     md3e.ButtonOutlined,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.ContentCopy.Draw,
					}).Clicked() {
						mygo.Clipboard.WriteText(example)
						s.Toast("命令已复制")
					}
				})

				md3e.LabelText(c, "安装时已把安装目录写入用户 PATH；已打开的终端需重开才能识别命令。点击上方「一键下载 SKILL」可直接将完整 SKILL 保存到系统下载目录。", md3e.TextOptions{
					Role:  tokens.LabelSmall,
					Color: colors.OnSurfaceVariant,
				})
			})
		},
		Confirm: &md3e.DialogAction{
			Label: "完成",
		},
	})
}

// buildSettingsUninstall 在设置页底部提供图形卸载入口（仅安装版显示）。
func buildSettingsUninstall(c *ui.Context, s *app.State) {
	if !s.UninstallAvailable() {
		return
	}
	th := md3e.CurrentTheme(c)
	colors := th.Colors
	theme.TonalSurfaceCard(c.Key("settings-uninstall-card"), func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
			ui.Row(c).Gap(12).AlignItems(ui.Center).Children(func() {
				theme.OrganicIconBadge(c, symbols.Delete.Draw, theme.OrganicIconBadgeOptions{
					Shape:          theme.OrganicCookie9Sided,
					Size:           42,
					ContainerColor: colors.ErrorContainer,
					IconColor:      colors.OnErrorContainer,
				})
				ui.Column(c).Gap(2).Children(func() {
					md3e.TitleText(c, "卸载 BetterHRBUST", md3e.TextOptions{
						Role:       tokens.TitleMedium,
						Emphasized: true,
					})
					md3e.BodyText(c, "移除桌面应用、命令行工具、快捷方式与 PATH 配置，可在卸载时选择是否清空本地数据。", md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: colors.OnSurfaceVariant,
					})
				})
			})
			if md3e.Button(c.Key("settings-uninstall"), "卸载", md3e.ButtonOptions{
				Variant:     md3e.ButtonOutlined,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Delete.Draw,
			}).Clicked() {
				if err := s.LaunchUninstaller(); err != nil {
					s.Toast("无法启动卸载程序：" + err.Error())
				}
			}
		})
	}, theme.TonalSurfaceCardOptions{Padding: 20, Radius: theme.RadiusCard})
}

func buildSettingsServices(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	colors := th.Colors

	theme.TonalSurfaceCard(c.Key("settings-support"), func() {
		ui.Column(c).FillWidth().Gap(14).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
				ui.Row(c).Gap(12).AlignItems(ui.Center).Children(func() {
					theme.OrganicIconBadge(c, symbols.Forum.Draw, theme.OrganicIconBadgeOptions{
						Shape:          theme.OrganicCookie9Sided,
						Size:           42,
						ContainerColor: colors.PrimaryContainer,
						IconColor:      colors.OnPrimaryContainer,
					})
					ui.Column(c).Gap(2).Children(func() {
						md3e.TitleText(c, "反馈与更新", md3e.TextOptions{
							Role:       tokens.TitleMedium,
							Emphasized: true,
						})
						md3e.BodyText(c, "匿名/署名提交改进建议，或检查客户端新版本", md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: colors.OnSurfaceVariant,
						})
					})
				})

				theme.MetricPill(c, "当前版本 "+app.AppVersion, theme.MetricPillOptions{
					ContainerColor: colors.SecondaryContainer,
					ContentColor:   colors.OnSecondaryContainer,
					Radius:         theme.RadiusBentoTag,
					TabularNums:    true,
				})
			})

			ui.Row(c).FillWidth().Wrap().AlignItems(ui.Center).Gap(10).Children(func() {
				if md3e.Button(c.Key("settings-feedback"), "意见反馈", md3e.ButtonOptions{
					Variant:     md3e.ButtonFilled,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.Chat.Draw,
				}).Clicked() {
					s.Feedback.Open = true
				}
				if md3e.Button(c.Key("settings-check-updates"), "检查更新", md3e.ButtonOptions{
					Variant:     md3e.ButtonTonal,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.Refresh.Draw,
					Disabled:    s.Update.Busy,
				}).Clicked() {
					s.CheckUpdate()
				}
			})

			if s.UpdateCheckedAt > 0 {
				md3e.LabelText(c, "上次检查："+time.UnixMilli(s.UpdateCheckedAt).Format("2006-01-02 15:04"), md3e.TextOptions{
					Role:        tokens.LabelSmall,
					Color:       colors.OnSurfaceVariant,
					TabularNums: true,
				})
			}

			loadStatus(c, "settings-update-status", "正在查询最新版本", &s.Update)

			if s.Update.Ready {
				if release := s.Update.Value.Release; s.Update.Value.HasUpdate && release != nil {
					ui.Column(c.Key("settings-release-card")).
						FillWidth().
						Background(colors.PrimaryContainer.Alpha(0.45)).
						Border(1, colors.Primary.Alpha(0.32)).
						Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
						Padding(14).
						Gap(8).
						Children(func() {
							ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
								md3e.TitleText(c, fmt.Sprintf("发现新版本 %s · %s", release.Version, release.Title), md3e.TextOptions{
									Role:       tokens.TitleSmall,
									Emphasized: true,
									Color:      colors.OnSurface,
								})
								theme.StatusPill(c, "可更新", theme.StatusPrimary, theme.StatusPillOptions{Dot: true})
							})
							if release.Notes != "" {
								md3e.BodyText(c, release.Notes, md3e.TextOptions{
									Role:  tokens.BodySmall,
									Color: colors.OnSurfaceVariant,
								})
							}
							if md3e.Button(c.Key("settings-open-release"), "浏览器打开下载页", md3e.ButtonOptions{
								Variant:      md3e.ButtonFilled,
								Size:         tokens.SizeXS,
								TrailingIcon: symbols.OpenInNew.Draw,
							}).Clicked() {
								s.OpenExternal(release.DownloadTarget())
							}
						})
				} else {
					theme.FeedbackBanner(c, "settings-up-to-date", theme.StatusSuccess, "已是最新版本", "当前客户端版本 "+app.AppVersion+" 无需更新。")
				}
			}
		})
	}, theme.TonalSurfaceCardOptions{
		Padding: 20,
		Radius:  theme.RadiusCard,
	})
	guideArea := theme.TonalSurfaceCard(c.Key("settings-data-card"), func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
			ui.Column(c).Grow(1).MinWidth(220).Gap(2).Children(func() {
				md3e.TitleText(c, "账号与数据", md3e.TextOptions{
					Role:       tokens.TitleMedium,
					Emphasized: true,
				})
				md3e.BodyText(c, "清理学业与门户离线缓存；登录状态、课表手动改动与设置不受影响", md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: colors.OnSurfaceVariant,
				})
			})
			if md3e.Button(c.Key("settings-clear-cache"), "清理离线缓存", md3e.ButtonOptions{
				Variant:     md3e.ButtonOutlined,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Delete.Draw,
			}).Clicked() {
				s.ClearCacheConfirmOpen = true
			}
		})
	}, theme.TonalSurfaceCardOptions{Padding: 20, Radius: theme.RadiusCard})
	guideAnchor(c, s, "data", guideArea)
}

func buildClearCacheDialog(c *ui.Context, s *app.State) {
	theme.AlertDialog(c.Key("clear-cache-dialog"), &s.ClearCacheConfirmOpen, md3e.AlertDialogOptions{
		Headline:       "确认清理缓存？",
		DismissOnScrim: true,
		Width:          420,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				theme.FeedbackBanner(c, "clear-cache-warn", theme.StatusDanger, "清理后需联网重新获取数据",
					"将删除成绩、课表、考试、培养方案、公告与门户等离线缓存；登录状态、记住的密码、课表手动改动与全部设置都会保留。")
				ui.Row(c).FillWidth().Justify(ui.End).Gap(8).Children(func() {
					if md3e.Button(c.Key("clear-cache-cancel"), "取消", md3e.ButtonOptions{
						Variant: md3e.ButtonText,
						Size:    tokens.SizeS,
					}).Clicked() {
						s.ClearCacheConfirmOpen = false
					}
					if md3e.Button(c.Key("clear-cache-confirm"), "确认清理", md3e.ButtonOptions{
						Variant:     md3e.ButtonFilled,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.Delete.Draw,
					}).Clicked() {
						s.ClearCacheConfirmOpen = false
						s.ClearOfflineCache()
					}
				})
			})
		},
		Confirm: &md3e.DialogAction{Label: "关闭"},
	})
}

func buildFeedbackDialog(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	colors := th.Colors
	f := &s.Feedback

	theme.AlertDialog(c.Key("feedback-dialog"), &f.Open, md3e.AlertDialogOptions{
		Headline:       "意见反馈",
		DismissOnScrim: true,
		Width:          590,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				if !s.Snapshot.LoggedIn() {
					theme.FeedbackBanner(c, "feedback-login-required", theme.StatusWarning, "请先登录教务在线",
						"为了确认反馈来自校内使用者，提交前需要先登录教务在线；登录信息只保存在本机，不会随反馈上传。")
					if md3e.Button(c.Key("feedback-goto-login"), "前往登录", md3e.ButtonOptions{
						Variant:     md3e.ButtonFilled,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.VpnKey.Draw,
					}).Clicked() {
						f.Open = false
						s.Navigate("login")
					}
					return
				}

				if f.Receipt.Ready {
					theme.FeedbackBanner(c, "feedback-receipt-banner", theme.StatusSuccess,
						"反馈已收到，感谢你的反馈 · 回执 "+f.Receipt.Value.ID,
						"提交时间："+feedback.FormatSubmittedAt(f.Receipt.Value.CreatedAt, s.Clock.Location)+
							"。服务器只保存反馈正文、选填联系方式与提交时间，不附带学号、成绩、课表或 Cookie。")
					ui.Row(c).FillWidth().Gap(8).Children(func() {
						if md3e.Button(c.Key("feedback-again"), "再写一条", md3e.ButtonOptions{
							Variant: md3e.ButtonFilled,
							Size:    tokens.SizeS,
						}).Clicked() {
							s.ResetFeedback()
						}
						if md3e.Button(c.Key("feedback-close"), "关闭", md3e.ButtonOptions{
							Variant: md3e.ButtonText,
							Size:    tokens.SizeS,
						}).Clicked() {
							f.Open = false
						}
					})
					return
				}

				theme.TextArea(c, "feedback-content", &f.Draft.Content, theme.TextInputOptions{
					Label:       "反馈内容",
					Placeholder: "例如：成绩页在筛选「限选」后，切换学期会保留上一次的筛选条件，希望可以自动重置。",
					Height:      82,
					Disabled:    f.Receipt.Busy,
				}).FillWidth()

				length := feedback.TextLength(f.Draft.Content)
				countColor := colors.OnSurfaceVariant
				if length > feedback.MaxContentLength {
					countColor = theme.DangerColorsFor(th).Accent
				} else if length > 0 && length < feedback.MinContentLength {
					countColor = theme.WarningColorsFor(th).Accent
				} else if length >= feedback.MinContentLength {
					countColor = theme.SuccessColorsFor(th).Accent
				}
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
					md3e.LabelText(c, fmt.Sprintf("%d / %d 字符（至少 %d 字符）", length, feedback.MaxContentLength, feedback.MinContentLength), md3e.TextOptions{
						Role:        tokens.LabelSmall,
						Emphasized:  length > feedback.MaxContentLength || (length > 0 && length < feedback.MinContentLength),
						Color:       countColor,
						TabularNums: true,
					})
					if length > feedback.MaxContentLength {
						theme.StatusPill(c, "超出字数上限", theme.StatusDanger, theme.StatusPillOptions{Radius: theme.RadiusBentoTag})
					}
				})

				realName := !f.Draft.Anonymous
				ui.Column(c).
					FillWidth().
					Background(colors.SurfaceContainerLow).
					Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
					Padding(10, 12, 10, 12).
					Gap(8).
					Children(func() {
						sw := theme.LiquidGlassSwitch(c.Key("feedback-real-name"), &realName, md3e.SwitchOptions{
							Label:    "实名发布（默认关闭）",
							Disabled: f.Receipt.Busy,
						})
						if sw.Changed() {
							f.Draft.Anonymous = !realName
							if realName {
								name := strings.TrimSpace(s.Snapshot.Profile().RealName)
								if name != "" {
									f.Draft.Signature = name
								}
							} else {
								f.Draft.Signature = ""
							}
						}
						if realName {
							theme.TextInput(c, "feedback-signature", &f.Draft.Signature, theme.TextInputOptions{
								Label:          "姓名",
								Placeholder:    "请输入姓名",
								Disabled:       f.Receipt.Busy,
								SupportingText: "姓名默认取自学籍缓存，可手动修改；仅随本条反馈提交",
							}).FillWidth()
						}
					})

				theme.TextInput(c, "feedback-contact", &f.Draft.Contact, theme.TextInputOptions{
					Label:       "联系方式（选填）",
					Placeholder: "邮箱、手机号或 QQ / 微信，便于我们回复你",
					LeadingIcon: symbols.Mail.Draw,
					Disabled:    f.Receipt.Busy,
				}).FillWidth()

				ui.Row(c).FillWidth().Justify(ui.End).Children(func() {
					signatureReady := f.Draft.Anonymous || strings.TrimSpace(f.Draft.Signature) != ""
					if md3e.Button(c.Key("feedback-submit"), "提交反馈", md3e.ButtonOptions{
						Variant:     md3e.ButtonFilled,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.Send.Draw,
						Disabled:    f.Receipt.Busy || length < feedback.MinContentLength || length > feedback.MaxContentLength || !signatureReady,
					}).Clicked() {
						s.SubmitFeedback()
					}
				})

				loadStatus(c, "feedback-progress", "正在提交反馈", &f.Receipt)

				theme.FeedbackBanner(
					c,
					"feedback-privacy-card",
					theme.StatusSuccess,
					"隐私承诺",
					"仅保存反馈正文、主动填写的选填项与提交时间；服务器不保存学号、教务内部 ID、成绩、课表、Cookie，也不记录来源 IP 与设备信息。",
				)
			})
		},
		Confirm: &md3e.DialogAction{Label: "关闭"},
	})
}
