package ui

import (
	"fmt"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/docview"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildAIHeader(c *ui.Context, s *app.State) {
	cs := md3e.CurrentTheme(c).Colors
	session := s.ActiveAISession()
	ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(8).Padding(16, 16, 12, 16).Children(func() {
		ui.Row(c).Grow(1).MinWidth(0).Gap(8).AlignItems(ui.Center).Children(func() {
			if bmp := assets.AICopilotBitmap(); bmp != nil {
				md3e.Avatar(c.Key("ai-drawer-avatar"), md3e.AvatarOptions{
					Image: bmp,
					Size:  32,
					Shape: theme.OrganicPolygon(theme.OrganicCookie9Sided),
					Label: "AI 助手头像",
				})
			} else {
				theme.OrganicIconBadge(c, symbols.AutoAwesome.Draw, theme.OrganicIconBadgeOptions{
					Shape: theme.OrganicCookie9Sided,
					Size:  32,
				})
			}
			ui.Column(c).Grow(1).MinWidth(0).Gap(1).Children(func() {
				md3e.TextWith(c, "AI 学业助手", md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
					MaxLines:   1,
				})
				md3e.TextWith(c, session.Title, md3e.TextOptions{
					Role:     tokens.LabelSmall,
					Color:    cs.OnSurfaceVariant,
					MaxLines: 1,
				})
			})
		})

		ui.Row(c).Gap(2).AlignItems(ui.Center).Shrink(0).Children(func() {
			histBtn := md3e.IconButton(c.Key("ai-session-list-btn"), "切换对话会话", symbols.History.Draw, md3e.IconButtonOptions{
				Variant: md3e.IconButtonStandard,
				Size:    tokens.SizeXS,
			})
			if histBtn.Clicked() {
				s.AI.SessionPickerOpen = !s.AI.SessionPickerOpen
			}
			theme.Popover(c.Key("ai-session-popover"), histBtn, &s.AI.SessionPickerOpen, func() {
				buildAISessionPicker(c, s, cs)
			}, md3e.PopoverOptions{
				Label:    "历史对话列表",
				MinWidth: 240,
			})

			if md3e.IconButton(c.Key("ai-new-session-btn"), "新建对话", symbols.Add.Draw, md3e.IconButtonOptions{
				Variant: md3e.IconButtonStandard,
				Size:    tokens.SizeXS,
			}).Clicked() {
				s.NewAISession()
			}
			if md3e.IconButton(c.Key("ai-clear-session-btn"), "清空当前对话", symbols.Delete.Draw, md3e.IconButtonOptions{
				Variant: md3e.IconButtonStandard,
				Size:    tokens.SizeXS,
			}).Clicked() {
				s.ClearCurrentAISession()
			}
			if md3e.IconButton(c.Key("ai-close-sheet-btn"), "关闭 AI 抽屉", symbols.Close.Draw, md3e.IconButtonOptions{
				Variant: md3e.IconButtonStandard,
				Size:    tokens.SizeXS,
			}).Clicked() {
				s.AISheetOpen = false
			}
		})
	})
}

func buildAIDrawer(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	session := s.ActiveAISession()
	root := ui.Box(c.Key("ai-sheet-surface")).Fill().MinWidth(0).MinHeight(0).Background(cs.Surface)
	root.Children(func() {
		ui.Column(c.Key("ai-drawer-root")).
			Fill().
			MinWidth(0).
			MinHeight(0).
			Background(cs.SurfaceContainerLow).
			Radius(28, 0, 0, 28).
			Clip().
			Children(func() {
				buildAIHeader(c, s)
				ui.Box(c.Key("ai-drawer-body")).Grow(1).MinHeight(0).FillWidth().Children(func() {
					ui.Scroll(c.Key("ai-drawer-scroll")).
						Fill().
						TrackScroll(&s.AI.Scroll).
						Children(func() {
							ui.Column(c).FillWidth().MinWidth(0).Padding(16, 16, 148, 16).Gap(12).Children(func() {
								// 2. 数据出网隐私同意与可用性提示
								if !s.CanUseAI() {
									pal := theme.WarningBannerColors(th.Dark)
									ui.Column(c.Key("ai-privacy-guard")).
										FillWidth().
										Background(pal.Container).
										Border(1, pal.Border).
										Radius(theme.RadiusLarge).
										Padding(12).
										Gap(8).
										Children(func() {
											md3e.TextWith(c, "数据出网与配置提示", md3e.TextOptions{
												Role:       tokens.LabelLarge,
												Emphasized: true,
												Color:      pal.Content,
											})
											md3e.TextWith(c, s.AIReadinessReason()+"。学业查询与课表提案可能发送脱敏信息至 "+s.Config.ProviderHost(), md3e.TextOptions{
												Role:  tokens.BodySmall,
												Color: pal.Content.Alpha(0.92),
											})
											ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(8).Children(func() {
												consent := s.Config.LLM.Consent
												if theme.LiquidGlassSwitch(c.Key("ai-drawer-consent-switch"), &consent, md3e.SwitchOptions{
													Label: "同意数据出网",
												}).Changed() {
													s.ToggleAIConsent(consent)
												}
												if md3e.Button(c.Key("ai-goto-settings"), "前往 AI 设置", md3e.ButtonOptions{
													Variant: md3e.ButtonTonal,
													Size:    tokens.SizeXS,
												}).Clicked() {
													s.Navigate("settings")
												}
											})
										})
								} else {
									ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
										theme.MetricPill(c, "学业查询与课表提案 · "+s.Config.LLM.Model, theme.MetricPillOptions{
											ContainerColor: cs.SecondaryContainer,
											ContentColor:   cs.OnSecondaryContainer,
											Icon:           symbols.Verified.Draw,
										})
									})
								}

								// 3. 空态快捷建议问题
								if len(session.Messages) == 0 && !s.AI.Streaming {
									ui.Column(c).FillWidth().Gap(8).Padding(8, 0, 8, 0).Children(func() {
										md3e.TextWith(c, "你可以直接问我：", md3e.TextOptions{
											Role:  tokens.LabelMedium,
											Color: cs.OnSurfaceVariant,
										})
										prompts := []string{
											"我今天还有哪些课？",
											"帮我汇总 GPA、学位绩点与学业风险",
											"近期有哪些考试和教学公告？",
										}
										for i, q := range prompts {
											qCopy := q
											if md3e.Button(c.Key(fmt.Sprintf("ai-quick-q-%d", i)), qCopy, md3e.ButtonOptions{
												Variant:     md3e.ButtonOutlined,
												Size:        tokens.SizeXS,
												LeadingIcon: symbols.Chat.Draw,
												Disabled:    !s.CanUseAI(),
											}).Clicked() {
												s.SendAIMessage(qCopy)
											}
										}
									})
								}

								// 4. 历史消息列表；调课提案紧跟生成它的助手回复
								messageIDs := make(map[string]bool, len(session.Messages))
								for i := range session.Messages {
									msg := &session.Messages[i]
									messageIDs[msg.ID] = true
									buildAIMessageItem(c, s, th, msg, i)
									for pi := range session.Proposals {
										if session.Proposals[pi].MessageID == msg.ID {
											buildAIProposalCard(c, s, &session.Proposals[pi])
										}
									}
								}

								// 5. 流式回复进行中区域（docview.MarkdownStream）
								if s.AI.Streaming {
									ui.Column(c.Key("ai-streaming-card")).
										FillWidth().
										MinWidth(0).
										Background(cs.SurfaceContainerLow).
										Radius(theme.RadiusLarge).
										Padding(12).
										Gap(8).
										Children(func() {
											ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
												md3e.TextWith(c, "AI 正在思考并回答…", md3e.TextOptions{
													Role:       tokens.LabelMedium,
													Emphasized: true,
													Color:      cs.Primary,
												})
												if md3e.Button(c.Key("ai-stop-stream-btn"), "停止", md3e.ButtonOptions{
													Variant:     md3e.ButtonTonal,
													Size:        tokens.SizeXS,
													LeadingIcon: symbols.Stop.Draw,
												}).Clicked() {
													s.CancelAIStream()
												}
											})
											md3e.LinearWavyProgress(c.Key("ai-stream-progress"), -1, md3e.ProgressOptions{
												Label: "AI 响应进度",
											})

											if len(s.AI.StreamTools) > 0 {
												buildAIToolChips(c, cs, th.Dark, "stream-tool", s.AI.StreamTools)
											}

											if strings.TrimSpace(s.AI.StreamReasoning) != "" {
												buildReasoningFold(c, cs, "stream-reason", s.AI.StreamReasoning, &s.AI.StreamShowReason)
											}

											if strings.TrimSpace(s.AI.StreamContent) != "" {
												docview.MarkdownStream(c.Key("ai-stream-markdown"), s.AI.StreamContent, docview.MarkdownOptions{
													FontSize: 13,
													OnLink:   s.OpenExternal,
												})
											}
										})
								}

								// 流式中的新提案与旧版无 MessageID 的提案放在末尾；
								// 已能挂载到消息的提案不会重复出现在这里。
								for i := range session.Proposals {
									card := &session.Proposals[i]
									if card.MessageID != "" && messageIDs[card.MessageID] {
										continue
									}
									buildAIProposalCard(c, s, card)
								}
							})
						})
					buildAIComposer(c, s)
				})
			})
	})
	if root.Shortcut(0, ui.KeyEscape) {
		s.AISheetOpen = false
	}
}

var aiMicSymbol = symbols.Custom("M12 14c1.66 0 3-1.34 3-3V5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3zm5.3-3c0 3-2.54 5.1-5.3 5.1S6.7 14 6.7 11H5c0 3.41 2.72 6.23 6 6.72V21h2v-3.28c3.28-.49 6-3.31 6-6.72h-1.7z")

func buildAIComposer(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	const composerRadius float32 = 24
	wrap := ui.Box(c.Key("ai-composer-float")).
		Absolute().
		Bottom(0).
		Left(0).
		Right(0).
		Padding(0, 12, 12, 12)
	wrap.Children(func() {
		card := ui.Column(c.Key("ai-composer-card")).
			FillWidth().
			Gap(8).
			Padding(12, 14, 10, 14).
			Radius(composerRadius)
		if c.Preferences().ReduceTransparency {
			card.Background(md3e.SurfaceColorForElevation(th, tokens.Level3)).
				Border(1, cs.OutlineVariant.Alpha(0.45))
		} else {
			card.Material(theme.FloatingComposerGlass(th, composerRadius)).
				Border(1, cs.OutlineVariant.Alpha(0.32))
		}
		card.Children(func() {
			if s.AI.VoiceListening || s.AI.VoiceTranscribing {
				buildAIVoiceRecorderCard(c, s)
			}
			theme.TextInput(c, "ai-composer-input", &s.AI.Input, theme.TextInputOptions{
				Placeholder: "输入问题，按 Enter 发送…",
				Disabled:    s.AI.Streaming || s.AI.VoiceTranscribing,
				OnSubmitted: func(val string) {
					s.SendAIMessage(val)
				},
			})
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
				md3e.TextWith(c, "Cmd/Ctrl+J 开关抽屉", md3e.TextOptions{
					Role:  tokens.LabelSmall,
					Color: cs.OnSurfaceVariant,
				})
				ui.Row(c).Gap(6).AlignItems(ui.Center).Children(func() {
					if s.CanUseVoiceInput() && !s.AI.Streaming {
						variant := md3e.IconButtonStandard
						label := "语音输入"
						if s.AI.VoiceListening {
							variant = md3e.IconButtonTonal
							label = "停止录音"
						}
						if md3e.IconButton(c.Key("ai-composer-mic"), label, aiMicSymbol.Draw, md3e.IconButtonOptions{
							Variant:  variant,
							Size:     tokens.SizeXS,
							Disabled: s.AI.VoiceTranscribing,
						}).Clicked() {
							s.ToggleAIVoice()
						}
					}
					if s.AI.Streaming {
						if md3e.Button(c.Key("ai-composer-stop"), "停止生成", md3e.ButtonOptions{
							Variant:     md3e.ButtonTonal,
							Size:        tokens.SizeXS,
							LeadingIcon: symbols.Stop.Draw,
						}).Clicked() {
							s.CancelAIStream()
						}
					} else {
						if md3e.Button(c.Key("ai-composer-send"), "发送", md3e.ButtonOptions{
							Variant:     md3e.ButtonFilled,
							Size:        tokens.SizeXS,
							LeadingIcon: symbols.Send.Draw,
							Disabled:    strings.TrimSpace(s.AI.Input) == "" || !s.CanUseAI() || s.AI.VoiceTranscribing,
						}).Clicked() {
							s.SendAIMessage(s.AI.Input)
						}
					}
				})
			})
		})
	})
}

func buildAIVoiceRecorderCard(c *ui.Context, s *app.State) {
	cs := md3e.CurrentTheme(c).Colors
	theme.TonalSurfaceCard(c.Key("ai-voice-recorder-card"), func() {
		ui.Column(c).FillWidth().Gap(10).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
				ui.Row(c).Gap(8).AlignItems(ui.Center).Children(func() {
					dotColor := cs.Error
					statusLabel := "DeepSeek 语音识别"
					if s.AI.VoiceTranscribing {
						dotColor = cs.Primary
						if s.AI.VoicePendingSend {
							statusLabel = "正在转写并发送…"
						} else {
							statusLabel = "正在转写语音…"
						}
					}
					ui.Box(c).Size(8, 8).Radius(4).Background(dotColor)
					md3e.TextWith(c, statusLabel, md3e.TextOptions{
						Role:       tokens.LabelMedium,
						Emphasized: true,
						Color:      cs.OnSurface,
					})
				})
				mins := s.AI.VoiceElapsedSec / 60
				secs := s.AI.VoiceElapsedSec % 60
				md3e.TextWith(c, fmt.Sprintf("%02d:%02d / 02:00", mins, secs), md3e.TextOptions{
					Role:        tokens.LabelSmall,
					Color:       cs.OnSurfaceVariant,
					TabularNums: true,
				})
			})

			// 12 根动态声波条
			ui.Row(c).FillWidth().Height(24).Justify(ui.Center).AlignItems(ui.Center).Gap(4).Children(func() {
				weights := [12]float32{0.35, 0.55, 0.80, 0.65, 1.0, 0.85, 0.95, 0.70, 0.90, 0.60, 0.50, 0.35}
				amp := s.AI.VoiceAmplitude
				if s.AI.VoiceTranscribing {
					amp = 0.25
				}
				for i, w := range weights {
					h := float32(4) + amp*w*18
					if h > 22 {
						h = 22
					}
					barColor := cs.Primary
					if i%2 == 1 {
						barColor = cs.Primary.Alpha(0.72)
					}
					ui.Box(c).Width(4).Height(h).Radius(2).Background(barColor)
				}
			})

			ui.Row(c).FillWidth().Justify(ui.End).AlignItems(ui.Center).Gap(8).Children(func() {
				if md3e.Button(c.Key("ai-voice-cancel"), "取消", md3e.ButtonOptions{
					Variant: md3e.ButtonText,
					Size:    tokens.SizeXS,
				}).Clicked() {
					s.CancelAIVoice()
				}
				if !s.AI.VoiceTranscribing {
					if md3e.Button(c.Key("ai-voice-insert"), "插入", md3e.ButtonOptions{
						Variant: md3e.ButtonTonal,
						Size:    tokens.SizeXS,
					}).Clicked() {
						s.FinishAIVoice(false)
					}
					if md3e.Button(c.Key("ai-voice-send"), "发送", md3e.ButtonOptions{
						Variant:     md3e.ButtonFilled,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.Send.Draw,
					}).Clicked() {
						s.FinishAIVoice(true)
					}
				}
			})
		})
	}, theme.TonalSurfaceCardOptions{
		ContainerColor: cs.SurfaceContainerHigh,
		Padding:        12,
		Radius:         theme.RadiusCard,
	})
}

func buildAIMessageItem(c *ui.Context, s *app.State, th *md3e.Theme, msg *app.ChatMessage, idx int) {
	cs := th.Colors
	switch msg.Role {
	case "user":
		ui.Row(c.Key("ai-msg-" + msg.ID)).FillWidth().Justify(ui.End).Children(func() {
			ui.Box(c).
				MaxWidth(320).
				Background(cs.PrimaryContainer).
				Radius(theme.RadiusLarge, theme.RadiusLarge, 4, theme.RadiusLarge).
				Padding(10, 12, 10, 12).
				Children(func() {
					md3e.TextWith(c, msg.Content, md3e.TextOptions{
						Role:  tokens.BodyMedium,
						Color: cs.OnPrimaryContainer,
					})
				})
		})
	case "error":
		ui.Box(c.Key("ai-msg-"+msg.ID)).
			FillWidth().
			Background(cs.ErrorContainer).
			Radius(theme.RadiusLarge).
			Padding(10, 12, 10, 12).
			Children(func() {
				md3e.TextWith(c, msg.Content, md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnErrorContainer,
				})
			})
	default:
		ui.Column(c.Key("ai-msg-" + msg.ID)).
			FillWidth().
			MinWidth(0).
			Background(cs.SurfaceContainerLow).
			Radius(theme.RadiusLarge).
			Padding(12).
			Gap(8).
			Children(func() {
				if len(msg.Tools) > 0 {
					buildAIToolChips(c, cs, th.Dark, fmt.Sprintf("msg-%d-tool", idx), msg.Tools)
				}
				if strings.TrimSpace(msg.Reasoning) != "" {
					buildReasoningFold(c, cs, fmt.Sprintf("msg-%d-reason", idx), msg.Reasoning, &msg.ShowReasoning)
				}
				docview.Markdown(c.Key("ai-md-"+msg.ID), msg.Content, docview.MarkdownOptions{
					FontSize: 13,
					OnLink:   s.OpenExternal,
				})
			})
	}
}

func buildAIToolChips(c *ui.Context, cs tokens.ColorScheme, dark bool, prefix string, tools []app.ToolCallStatus) {
	ui.Column(c).FillWidth().Gap(4).Children(func() {
		for i, t := range tools {
			bg := cs.SecondaryContainer
			fg := cs.OnSecondaryContainer
			icon := symbols.HourglassEmpty.Draw
			text := "调用 " + t.Name
			if t.Done {
				ok := theme.SuccessColorsFor(md3e.CurrentTheme(c))
				bg = ok.Container
				fg = ok.Content
				icon = symbols.CheckCircle.Draw
				text = t.Name
				if t.Summary != "" {
					text += " · " + t.Summary
				}
			}
			ui.Box(c.Key(fmt.Sprintf("%s-%d", prefix, i))).AlignSelf(ui.Start).Children(func() {
				theme.MetricPill(c, text, theme.MetricPillOptions{
					ContainerColor: bg,
					ContentColor:   fg,
					Icon:           icon,
					Radius:         theme.RadiusBentoTag,
				})
			})
		}
	})
}

func buildReasoningFold(c *ui.Context, cs tokens.ColorScheme, keyPrefix, reasoning string, expanded *bool) {
	label := "展开推理过程"
	icon := symbols.ExpandMore.Draw
	if *expanded {
		label = "收起推理过程"
		icon = symbols.ExpandLess.Draw
	}
	ui.Column(c).FillWidth().Gap(4).Children(func() {
		if md3e.Button(c.Key(keyPrefix+"-btn"), label, md3e.ButtonOptions{
			Variant:      md3e.ButtonText,
			Size:         tokens.SizeXS,
			TrailingIcon: icon,
		}).Clicked() {
			*expanded = !*expanded
		}
		if *expanded {
			ui.Box(c).FillWidth().Background(cs.SurfaceContainerHigh).Radius(theme.RadiusMedium).Padding(8, 10, 8, 10).Children(func() {
				md3e.TextWith(c, reasoning, md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			})
		}
	})
}

func buildAISessionPicker(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	ui.Column(c).FillWidth().Padding(8).Gap(4).Children(func() {
		md3e.TextWith(c, fmt.Sprintf("历史对话（%d）", len(s.AI.Sessions)), md3e.TextOptions{
			Role:       tokens.LabelMedium,
			Emphasized: true,
			Color:      cs.OnSurfaceVariant,
		})
		for _, rec := range s.AI.Sessions {
			recID := rec.ID
			active := recID == s.AI.ActiveSessionID
			variant := md3e.ButtonText
			if active {
				variant = md3e.ButtonTonal
			}
			btn := md3e.Button(c.Key("ai-pick-sess-"+recID), nonEmptyText(rec.Title, "新对话"), md3e.ButtonOptions{
				Variant: variant,
				Size:    tokens.SizeXS,
			})
			btn.FillWidth()
			if btn.Clicked() {
				s.SelectAISession(recID)
			}
		}
	})
}

func buildAIProposalCard(c *ui.Context, s *app.State, card *app.AIProposal) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	p := &card.Proposal

	var cardBg, borderCol ui.Color
	var statusLabel string
	var statusTone theme.StatusTone
	var statusIcon md3e.IconDraw
	statusDot := false

	switch p.Status {
	case "applied":
		okPal := theme.SuccessColorsFor(th)
		cardBg = okPal.Container.Alpha(0.55)
		borderCol = okPal.Accent.Alpha(0.45)
		statusLabel = "已应用到本地课表"
		statusTone = theme.StatusSuccess
		statusIcon = symbols.CheckCircle.Draw
	case "cancelled":
		cardBg = cs.SurfaceContainerLow
		borderCol = cs.OutlineVariant.Alpha(0.55)
		statusLabel = "已舍弃"
		statusTone = theme.StatusNeutral
	default: // pending
		cardBg = cs.PrimaryContainer.Alpha(0.42)
		borderCol = cs.Primary.Alpha(0.45)
		statusLabel = "待确认"
		statusTone = theme.StatusPrimary
		statusDot = true
	}

	actionTag := "课表变更提案"
	switch p.Type {
	case "add_course":
		actionTag = "新增课程"
	case "move_course":
		actionTag = "临时调课"
	case "cancel_course", "delete_or_restore_course":
		actionTag = "停课/恢复"
	}

	ui.Column(c.Key("ai-proposal-"+p.ID)).
		FillWidth().
		MinWidth(0).
		Background(cardBg).
		Border(1, borderCol).
		Radius(theme.RadiusLarge).
		Padding(14).
		Gap(10).
		Children(func() {
			// 顶栏：动作胶囊 + 状态徽章
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(6).Children(func() {
				theme.MetricPill(c, actionTag, theme.MetricPillOptions{
					ContainerColor: cs.SurfaceContainer,
					ContentColor:   cs.OnSurfaceVariant,
					Icon:           symbols.CalendarToday.Draw,
					Radius:         theme.RadiusBentoTag,
				})
				theme.StatusPill(c, statusLabel, statusTone, theme.StatusPillOptions{
					Dot:  statusDot,
					Icon: statusIcon,
				})
			})

			// 主体标题与摘要
			ui.Column(c).FillWidth().Gap(3).Children(func() {
				md3e.TitleText(c, nonEmptyText(p.Title, "课表变更提案"), md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
					Color:      cs.OnSurface,
				})
				if p.Summary != "" {
					md3e.BodyText(c, p.Summary, md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.OnSurfaceVariant,
					})
				}
			})

			// 明细条目预览（新增课程列表）
			if len(p.Entries) > 0 {
				ui.Column(c).
					FillWidth().
					Background(cs.SurfaceContainer.Alpha(0.75)).
					Radius(theme.RadiusMedium).
					Padding(8, 10, 8, 10).
					Gap(4).
					Children(func() {
						limit := min(len(p.Entries), 4)
						for i := range limit {
							e := p.Entries[i]
							slot := academic.FormatDaySectionLabel(e.Day, e.SlotPeriod, e.SlotType)
							line := fmt.Sprintf("• %s · 第 %d 周 %s", e.CourseName, e.Week, slot)
							if e.Location != "" {
								line += " · @" + e.Location
							}
							md3e.LabelText(c, line, md3e.TextOptions{
								Role:        tokens.LabelSmall,
								Color:       cs.OnSurface,
								TabularNums: true,
								MaxLines:    2,
							})
						}
						if len(p.Entries) > limit {
							md3e.LabelText(c, fmt.Sprintf("…另含 %d 条安排", len(p.Entries)-limit), md3e.TextOptions{
								Role:  tokens.LabelSmall,
								Color: cs.OnSurfaceVariant,
							})
						}
					})
			}

			if card.Error != "" {
				theme.FeedbackBanner(c, "ai-prop-err-"+p.ID, theme.StatusDanger, "应用失败", card.Error)
			}

			// 主次操作按钮区分
			if p.Status == "pending" {
				ui.Row(c).FillWidth().Justify(ui.End).AlignItems(ui.Center).Gap(8).Children(func() {
					if md3e.Button(c.Key("dismiss-proposal"), "舍弃提案", md3e.ButtonOptions{
						Variant: md3e.ButtonText,
						Size:    tokens.SizeXS,
					}).Clicked() {
						p.Status = "cancelled"
					}
					if md3e.Button(c.Key("apply-proposal"), "确认应用", md3e.ButtonOptions{
						Variant:     md3e.ButtonFilled,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.Check.Draw,
					}).Clicked() {
						s.ConfirmAIProposal(card)
					}
				})
			}
		})
}
