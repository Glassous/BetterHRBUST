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
						md3e.TitleText(c, s.T("desktop.svc.cliTitle"), md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
						if info.Installed {
							theme.StatusPill(c, s.T("desktop.svc.cliReady"), theme.StatusSuccess, theme.StatusPillOptions{Dot: true})
						} else {
							theme.StatusPill(c, s.T("desktop.svc.cliMissing"), theme.StatusWarning, theme.StatusPillOptions{Dot: true})
						}
					})
					md3e.BodyText(c, s.T("desktop.svc.cliSubtitle"), md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: colors.OnSurfaceVariant,
					})
				})
			})
			ui.Row(c).Gap(8).Wrap().AlignItems(ui.Center).Children(func() {
				if md3e.Button(c.Key("settings-cli-download-skill-outer"), s.T("desktop.svc.downloadSkill"), md3e.ButtonOptions{
					Variant:     md3e.ButtonOutlined,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.Download.Draw,
				}).Clicked() {
					s.DownloadCLISkill()
				}
				if md3e.Button(c.Key("settings-open-cli-dialog"), s.T("desktop.svc.openCLIDialog"), md3e.ButtonOptions{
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
		Headline:       s.T("desktop.svc.cliDialogTitle"),
		SupportingText: s.T("desktop.svc.cliDialogSub"),
		DismissOnScrim: true,
		Width:          900,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
					ui.Row(c).Gap(8).Wrap().AlignItems(ui.Center).Children(func() {
						if md3e.Button(c.Key("settings-cli-download-skill"), s.T("desktop.svc.downloadSkillOne"), md3e.ButtonOptions{
							Variant:     md3e.ButtonFilled,
							Size:        tokens.SizeXS,
							LeadingIcon: symbols.Download.Draw,
						}).Clicked() {
							s.DownloadCLISkill()
						}
						if md3e.Button(c.Key("settings-cli-refresh"), s.T("desktop.svc.refreshStatus"), md3e.ButtonOptions{
							Variant:     md3e.ButtonOutlined,
							Size:        tokens.SizeXS,
							LeadingIcon: symbols.Refresh.Draw,
						}).Clicked() {
							s.RefreshCLIStatus()
						}
					})
					if info.SkillSavedPath != "" {
						md3e.LabelText(c, s.T("desktop.svc.savedTo", "path", info.SkillSavedPath), md3e.TextOptions{
							Role:  tokens.LabelSmall,
							Color: theme.SuccessColorsFor(th).Accent,
						})
					}
				})

				cliStatus := s.T("desktop.svc.cliNotFound")
				cliTone := theme.StatusDanger
				if info.Installed {
					cliStatus = info.Path
					cliTone = theme.StatusSuccess
				}
				dataStatus := s.T("desktop.svc.noLocalCache")
				dataTone := theme.StatusWarning
				if info.HasData {
					dataStatus = s.T("desktop.svc.cacheSummary", "scores", fmt.Sprintf("%d", info.Scores), "exams", fmt.Sprintf("%d", info.Exams), "cells", fmt.Sprintf("%d", info.TimetableCell))
					dataTone = theme.StatusSuccess
				}
				loginStatus := s.T("desktop.svc.notLoggedIn")
				loginTone := theme.StatusWarning
				if info.LoggedIn {
					loginStatus = s.T("desktop.svc.loggedIn")
					if info.Account != "" {
						loginStatus += " · " + info.Account
					}
					loginTone = theme.StatusSuccess
				} else if info.HasData {
					loginStatus = s.T("desktop.svc.offlineUsable")
				}
				statusCards := []struct {
					Label, Value string
					Tone         theme.StatusTone
				}{
					{s.T("desktop.svc.statProg"), cliStatus, cliTone},
					{s.T("desktop.svc.statSrc"), dataStatus, dataTone},
					{s.T("desktop.svc.statLogin"), loginStatus, loginTone},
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
					CompactColumns: 1, MediumColumns: 3, ExpandedColumns: 3, Gap: 10, Label: s.T("desktop.svc.cliStatusLabel"),
				})

				if info.LastSyncError != "" {
					theme.FeedbackBanner(c, "settings-cli-sync-error", theme.StatusWarning, s.T("desktop.svc.lastSyncErrTitle"),
						info.LastSyncError+s.T("desktop.svc.lastSyncErrHint"))
				}

				md3e.LabelText(c, s.T("desktop.svc.cmdCheatHdr"), md3e.TextOptions{
					Role:       tokens.LabelLarge,
					Emphasized: true,
					Color:      colors.OnSurface,
				})
				commands := []struct{ Command, Description string }{
					{"BetterHRBUSTCLI status", s.T("desktop.svc.cmd.status")},
					{"BetterHRBUSTCLI summary [--date YYYY-MM-DD]", s.T("desktop.svc.cmd.summary")},
					{"BetterHRBUSTCLI timetable", s.T("desktop.svc.cmd.timetable")},
					{"BetterHRBUSTCLI scores", s.T("desktop.svc.cmd.scores")},
					{"BetterHRBUSTCLI exams [--days N]", s.T("desktop.svc.cmd.exams")},
					{"BetterHRBUSTCLI plan [--group KEY]", s.T("desktop.svc.cmd.plan")},
					{"BetterHRBUSTCLI notices [--query KEY]", s.T("desktop.svc.cmd.notices")},
					{"BetterHRBUSTCLI profile", s.T("desktop.svc.cmd.profile")},
					{"BetterHRBUSTCLI courses [--query KEY]", s.T("desktop.svc.cmd.courses")},
					{"BetterHRBUSTCLI check [--strict]", s.T("desktop.svc.cmd.check")},
					{"BetterHRBUSTCLI doctor", s.T("desktop.svc.cmd.doctor")},
					{"BetterHRBUSTCLI skill --save .", s.T("desktop.svc.cmd.skill")},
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
					if md3e.Button(c.Key("settings-cli-copy"), s.T("desktop.svc.copyCmd"), md3e.ButtonOptions{
						Variant:     md3e.ButtonOutlined,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.ContentCopy.Draw,
					}).Clicked() {
						mygo.Clipboard.WriteText(example)
						s.Toast(s.T("desktop.svc.cmdCopied"))
					}
				})

				md3e.LabelText(c, s.T("desktop.svc.cliPathNote"), md3e.TextOptions{
					Role:  tokens.LabelSmall,
					Color: colors.OnSurfaceVariant,
				})
			})
		},
		Confirm: &md3e.DialogAction{
			Label: s.T("desktop.common.done"),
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
					md3e.TitleText(c, s.T("desktop.svc.uninstallTitle"), md3e.TextOptions{
						Role:       tokens.TitleMedium,
						Emphasized: true,
					})
					md3e.BodyText(c, s.T("desktop.svc.uninstallSub"), md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: colors.OnSurfaceVariant,
					})
				})
			})
			if md3e.Button(c.Key("settings-uninstall"), s.T("desktop.svc.uninstallBtn"), md3e.ButtonOptions{
				Variant:     md3e.ButtonOutlined,
				Size:        tokens.SizeS,
				LeadingIcon: symbols.Delete.Draw,
			}).Clicked() {
				if err := s.LaunchUninstaller(); err != nil {
					s.Toast(s.T("desktop.svc.uninstallFail", "err", err.Error()))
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
						md3e.TitleText(c, s.T("desktop.svc.feedbackTitle"), md3e.TextOptions{
							Role:       tokens.TitleMedium,
							Emphasized: true,
						})
						md3e.BodyText(c, s.T("desktop.svc.feedbackSub"), md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: colors.OnSurfaceVariant,
						})
					})
				})

				theme.MetricPill(c, s.T("desktop.svc.curVersion", "v", app.AppVersion), theme.MetricPillOptions{
					ContainerColor: colors.SecondaryContainer,
					ContentColor:   colors.OnSecondaryContainer,
					Radius:         theme.RadiusBentoTag,
					TabularNums:    true,
				})
			})

			ui.Row(c).FillWidth().Wrap().AlignItems(ui.Center).Gap(10).Children(func() {
				if md3e.Button(c.Key("settings-feedback"), s.T("desktop.svc.feedbackBtn"), md3e.ButtonOptions{
					Variant:     md3e.ButtonFilled,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.Chat.Draw,
				}).Clicked() {
					s.Feedback.Open = true
				}
				if md3e.Button(c.Key("settings-check-updates"), s.T("desktop.svc.checkUpdate"), md3e.ButtonOptions{
					Variant:     md3e.ButtonTonal,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.Refresh.Draw,
					Disabled:    s.Update.Busy,
				}).Clicked() {
					s.CheckUpdate()
				}
			})

			if s.UpdateCheckedAt > 0 {
				md3e.LabelText(c, s.T("desktop.svc.lastChecked", "time", time.UnixMilli(s.UpdateCheckedAt).Format("2006-01-02 15:04")), md3e.TextOptions{
					Role:        tokens.LabelSmall,
					Color:       colors.OnSurfaceVariant,
					TabularNums: true,
				})
			}

			loadStatus(c, s, "settings-update-status", s.T("desktop.svc.checkingUpdate"), &s.Update)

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
								md3e.TitleText(c, s.T("desktop.svc.newVersionFmt", "v", release.Version, "title", release.Title), md3e.TextOptions{
									Role:       tokens.TitleSmall,
									Emphasized: true,
									Color:      colors.OnSurface,
								})
								theme.StatusPill(c, s.T("desktop.svc.updateAvail"), theme.StatusPrimary, theme.StatusPillOptions{Dot: true})
							})
							if release.Notes != "" {
								md3e.BodyText(c, release.Notes, md3e.TextOptions{
									Role:  tokens.BodySmall,
									Color: colors.OnSurfaceVariant,
								})
							}
							if md3e.Button(c.Key("settings-open-release"), s.T("desktop.svc.openRelease"), md3e.ButtonOptions{
								Variant:      md3e.ButtonFilled,
								Size:         tokens.SizeXS,
								TrailingIcon: symbols.OpenInNew.Draw,
							}).Clicked() {
								s.OpenExternal(release.DownloadTarget())
							}
						})
				} else {
					theme.FeedbackBanner(c, "settings-up-to-date", theme.StatusSuccess, s.T("desktop.svc.upToDate"), s.T("desktop.svc.upToDateBody", "v", app.AppVersion))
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
				md3e.TitleText(c, s.T("desktop.svc.dataTitle"), md3e.TextOptions{
					Role:       tokens.TitleMedium,
					Emphasized: true,
				})
				md3e.BodyText(c, s.T("desktop.svc.dataSub"), md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: colors.OnSurfaceVariant,
				})
			})
			if md3e.Button(c.Key("settings-clear-cache"), s.T("desktop.svc.clearCache"), md3e.ButtonOptions{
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
		Headline:       s.T("desktop.svc.clearConfirmTitle"),
		DismissOnScrim: true,
		Width:          420,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				theme.FeedbackBanner(c, "clear-cache-warn", theme.StatusDanger, s.T("desktop.svc.clearWarnTitle"),
					s.T("desktop.svc.clearWarnBody"))
				ui.Row(c).FillWidth().Justify(ui.End).Gap(8).Children(func() {
					if md3e.Button(c.Key("clear-cache-cancel"), s.T("desktop.common.cancel"), md3e.ButtonOptions{
						Variant: md3e.ButtonText,
						Size:    tokens.SizeS,
					}).Clicked() {
						s.ClearCacheConfirmOpen = false
					}
					if md3e.Button(c.Key("clear-cache-confirm"), s.T("desktop.svc.clearConfirmBtn"), md3e.ButtonOptions{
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
		Confirm: &md3e.DialogAction{Label: s.T("desktop.common.close")},
	})
}

func buildFeedbackDialog(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	colors := th.Colors
	f := &s.Feedback

	theme.AlertDialog(c.Key("feedback-dialog"), &f.Open, md3e.AlertDialogOptions{
		Headline:       s.T("desktop.svc.feedbackBtn"),
		DismissOnScrim: true,
		Width:          590,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				if !s.Snapshot.LoggedIn() {
					theme.FeedbackBanner(c, "feedback-login-required", theme.StatusWarning, s.T("desktop.svc.fbLoginTitle"),
						s.T("desktop.svc.fbLoginBody"))
					if md3e.Button(c.Key("feedback-goto-login"), s.T("desktop.common.goLogin"), md3e.ButtonOptions{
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
						s.T("desktop.svc.fbReceiptTitle", "id", f.Receipt.Value.ID),
						s.T("desktop.svc.fbSubmittedAt", "time", feedback.FormatSubmittedAt(f.Receipt.Value.CreatedAt, s.Clock.Location))+
							" · "+f.AccompanyingFields)
					ui.Row(c).FillWidth().Gap(8).Children(func() {
						if md3e.Button(c.Key("feedback-again"), s.T("desktop.svc.fbWriteAnother"), md3e.ButtonOptions{
							Variant: md3e.ButtonFilled,
							Size:    tokens.SizeS,
						}).Clicked() {
							s.ResetFeedback()
						}
						if md3e.Button(c.Key("feedback-close"), s.T("desktop.common.close"), md3e.ButtonOptions{
							Variant: md3e.ButtonText,
							Size:    tokens.SizeS,
						}).Clicked() {
							f.Open = false
						}
					})
					return
				}

				theme.TextArea(c, "feedback-content", &f.Draft.Content, theme.TextInputOptions{
					Label:       s.T("desktop.svc.fbContentLabel"),
					Placeholder: s.T("desktop.svc.fbContentPh"),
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
					md3e.LabelText(c, s.T("desktop.svc.fbCharCount", "len", fmt.Sprintf("%d", length), "max", fmt.Sprintf("%d", feedback.MaxContentLength), "min", fmt.Sprintf("%d", feedback.MinContentLength)), md3e.TextOptions{
						Role:        tokens.LabelSmall,
						Emphasized:  length > feedback.MaxContentLength || (length > 0 && length < feedback.MinContentLength),
						Color:       countColor,
						TabularNums: true,
					})
					if length > feedback.MaxContentLength {
						theme.StatusPill(c, s.T("desktop.svc.fbTooLong"), theme.StatusDanger, theme.StatusPillOptions{Radius: theme.RadiusBentoTag})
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
							Label:    s.T("desktop.svc.fbNamedSwitch"),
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
								Label:          s.T("desktop.svc.fbNameLabel"),
								Placeholder:    s.T("desktop.svc.fbNamePh"),
								Disabled:       f.Receipt.Busy,
								SupportingText: s.T("desktop.svc.fbNameHint"),
							}).FillWidth()
						}
					})

				theme.TextInput(c, "feedback-contact", &f.Draft.Contact, theme.TextInputOptions{
					Label:       s.T("desktop.svc.fbContactLabel"),
					Placeholder: s.T("desktop.svc.fbContactPh"),
					LeadingIcon: symbols.Mail.Draw,
					Disabled:    f.Receipt.Busy,
				}).FillWidth()

				ui.Row(c).FillWidth().Justify(ui.End).Children(func() {
					signatureReady := f.Draft.Anonymous || strings.TrimSpace(f.Draft.Signature) != ""
					if md3e.Button(c.Key("feedback-submit"), s.T("desktop.svc.fbSubmitBtn"), md3e.ButtonOptions{
						Variant:     md3e.ButtonFilled,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.Send.Draw,
						Disabled:    f.Receipt.Busy || length < feedback.MinContentLength || length > feedback.MaxContentLength || !signatureReady,
					}).Clicked() {
						s.SubmitFeedback()
					}
				})

				loadStatus(c, s, "feedback-progress", s.T("desktop.svc.fbSubmitting"), &f.Receipt)

				theme.FeedbackBanner(
					c,
					"feedback-privacy-card",
					theme.StatusSuccess,
					s.T("desktop.svc.fbPrivacyTitle"),
					s.T("desktop.svc.fbPrivacyBody"),
				)
			})
		},
		Confirm: &md3e.DialogAction{Label: s.T("desktop.common.close")},
	})
}
