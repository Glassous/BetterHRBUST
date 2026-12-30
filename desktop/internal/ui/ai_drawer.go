package ui

import (
	"fmt"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/egoist/mygo/ui"
	"github.com/egoist/mygo/ui/markdown"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/docview"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"

	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildAIDrawer(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	session := s.ActiveAISession()
	reduceMotion := th.ReduceMotion || c.Preferences().ReduceMotion
	hasConversation := len(session.Messages) > 0 || len(session.Proposals) > 0 || s.AI.Streaming

	root := ui.Box(c.Key("ai-sheet-surface")).Fill().MinWidth(0).MinHeight(0).Background(cs.Surface)
	md := ui.Local(root, aiMarkdownKey{}, func() aiMarkdownCache { return aiMarkdownCache{} })
	panelAmount := tickAIPanelAmount(c, root, s.AI.PanelOpen, reduceMotion)
	panelCollapse := clampF32(s.AI.PanelScroll.Y/aiPanelHeaderRange, 0, 1)
	backdropDepth := panelCollapse * panelAmount
	backdropBlur := panelAmount * (1 - panelCollapse)

	root.Children(func() {
		drawer := ui.Box(c.Key("ai-drawer-root")).
			Fill().
			MinWidth(0).
			MinHeight(0).
			Background(cs.SurfaceContainerLow).
			Radius(28, 0, 0, 28).
			Clip()
		drawer.Children(func() {
			// 背后聊天内容层（面板展开时应用与 Android chatPanelBackdrop 一致的景深缩放与模糊）
			chatLayer := ui.Box(c.Key("ai-chat-backdrop-layer")).Fill().MinWidth(0).MinHeight(0)
			if panelAmount > 0.005 {
				sc := 1 - 0.04*backdropDepth
				chatLayer.Scale(sc, sc).TransformOrigin(0.5, 0.5)
				if !reduceMotion && backdropBlur > 0.05 {
					chatLayer.Blur(12 * backdropBlur)
				}
				chatLayer.IgnoreInput(true)
			}
			chatLayer.Children(func() {
				ui.Scroll(c.Key("ai-drawer-scroll")).
					Fill().
					TrackScroll(&s.AI.Scroll).
					Children(func() {
						ui.Column(c).FillWidth().MinWidth(0).Padding(140, 16, 148, 16).Gap(12).Children(func() {
							// 1. 空态：1:1 Android 瀑布流快捷卡片
							if !hasConversation {
								buildAISuggestionsWaterfall(c, s, th)
							}

							// 2. 历史消息列表；调课提案紧跟生成它的助手回复
							messageIDs := make(map[string]bool, len(session.Messages))
							for i := range session.Messages {
								msg := &session.Messages[i]
								messageIDs[msg.ID] = true
								buildAIMessageItem(c, s, th, md, msg, i)
								for pi := range session.Proposals {
									if session.Proposals[pi].MessageID == msg.ID {
										buildAIProposalCard(c, s, &session.Proposals[pi])
									}
								}
							}

							// 3. 流式回复进行中区域（docview.MarkdownStream）
							if s.AI.Streaming {
								ui.Column(c.Key("ai-streaming-card")).
									FillWidth().
									MinWidth(0).
									Background(cs.SurfaceContainerLow).
									Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
									Padding(12).
									Gap(8).
									Children(func() {
										ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
											md3e.TextWith(c, s.T("ai.thinking"), md3e.TextOptions{
												Role:       tokens.LabelMedium,
												Emphasized: true,
												Color:      cs.Primary,
											})
											if md3e.Button(c.Key("ai-stop-stream-btn"), s.T("desktop.ai.stop"), md3e.ButtonOptions{
												Variant:     md3e.ButtonTonal,
												Size:        tokens.SizeXS,
												LeadingIcon: symbols.Stop.Draw,
											}).Clicked() {
												s.CancelAIStream()
											}
										})
										md3e.LinearWavyProgress(c.Key("ai-stream-progress"), -1, md3e.ProgressOptions{
											Label: s.T("desktop.ai.progressLabel"),
										})

										if len(s.AI.StreamTools) > 0 {
											buildAIToolChips(c, s, cs, th.Dark, "stream-tool", s.AI.StreamTools)
										}

										if strings.TrimSpace(s.AI.StreamReasoning) != "" {
											buildReasoningFold(c, s, cs, "stream-reason", s.AI.StreamReasoning, &s.AI.StreamShowReason)
										}

										if strings.TrimSpace(s.AI.StreamContent) != "" {
											docview.MarkdownStream(c.Key("ai-stream-markdown"), s.AI.StreamContent, docview.MarkdownOptions{
												FontSize: 13,
												OnLink:   s.OpenExternal,
											})
										}
									})
							}

							// 流式中的新提案与旧版无 MessageID 的提案放在末尾
							for i := range session.Proposals {
								card := &session.Proposals[i]
								if card.MessageID != "" && messageIDs[card.MessageID] {
									continue
								}
								buildAIProposalCard(c, s, card)
							}
						})
					})

				// 顶部居中头像 + 名称胶囊顶栏（1:1 Android AiAssistantTopBar）
				buildAIChatTopBar(c, s, th, hasConversation, panelAmount)

				// 底部悬浮液态玻璃输入卡
				buildAIComposer(c, s)
			})

			// 面板展开时的景深遮罩
			if panelAmount > 0.005 {
				veilAlpha := 0.34 * backdropBlur
				if reduceMotion {
					veilAlpha = 0.72 * backdropBlur
				}
				ui.Box(c.Key("ai-panel-backdrop-veil")).
					Absolute().Top(0).Left(0).Right(0).Bottom(0).
					ZIndex(18).
					IgnoreInput(true).
					Draw(func(p *ui.Painter, r ui.Rect) {
						if veilAlpha > 0.005 {
							p.Fill(r, cs.SurfaceContainerLow.Alpha(veilAlpha), 0)
						}
						if backdropDepth > 0.005 {
							p.Fill(r, ui.RGB(0, 0, 0).Alpha(0.18*backdropDepth), 0)
						}
					})
			}

			// 展开的历史记录 / 设置 / 头像与名称自定义覆盖层
			buildAIChatPanelOverlay(c, s, th, panelAmount)
		})
	})

	if root.Shortcut(0, ui.KeyEscape) {
		switch {
		case s.AI.AvatarEditorOpen && !s.AI.AvatarMattingBusy:
			s.AvatarDraft = nil
			s.AI.AvatarEditorOpen = false
		case s.AI.NameEditorOpen:
			s.AI.NameEditorOpen = false
		case s.AI.PendingDeleteSessionID != "":
			s.AI.PendingDeleteSessionID = ""
		case s.AI.PanelOpen:
			s.AI.PanelOpen = false
		default:
			s.AISheetOpen = false
		}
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
				Placeholder: s.T("desktop.ai.inputPh"),
				Disabled:    s.AI.Streaming || s.AI.VoiceTranscribing,
				OnSubmitted: func(val string) {
					s.SendAIMessage(val)
				},
			})
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
				md3e.TextWith(c, s.T("desktop.ai.shortcutHint"), md3e.TextOptions{
					Role:  tokens.LabelSmall,
					Color: cs.OnSurfaceVariant,
				})
				ui.Row(c).Gap(6).AlignItems(ui.Center).Children(func() {
					if s.CanUseVoiceInput() && !s.AI.Streaming {
						variant := md3e.IconButtonStandard
						label := s.T("desktop.ai.voiceInput")
						if s.AI.VoiceListening {
							variant = md3e.IconButtonTonal
							label = s.T("desktop.ai.stopRecord")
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
						if md3e.Button(c.Key("ai-composer-stop"), s.T("desktop.ai.stopGen"), md3e.ButtonOptions{
							Variant:     md3e.ButtonTonal,
							Size:        tokens.SizeXS,
							LeadingIcon: symbols.Stop.Draw,
						}).Clicked() {
							s.CancelAIStream()
						}
					} else {
						if md3e.Button(c.Key("ai-composer-send"), s.T("desktop.ai.send"), md3e.ButtonOptions{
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
					statusLabel := s.T("desktop.ai.voiceTitle")
					if s.AI.VoiceTranscribing {
						dotColor = cs.Primary
						if s.AI.VoicePendingSend {
							statusLabel = s.T("desktop.ai.voiceSending")
						} else {
							statusLabel = s.T("desktop.ai.voiceTranscribing")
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
				if md3e.Button(c.Key("ai-voice-cancel"), s.T("desktop.common.cancel"), md3e.ButtonOptions{
					Variant: md3e.ButtonText,
					Size:    tokens.SizeXS,
				}).Clicked() {
					s.CancelAIVoice()
				}
				if !s.AI.VoiceTranscribing {
					if md3e.Button(c.Key("ai-voice-insert"), s.T("desktop.ai.insert"), md3e.ButtonOptions{
						Variant: md3e.ButtonTonal,
						Size:    tokens.SizeXS,
					}).Clicked() {
						s.FinishAIVoice(false)
					}
					if md3e.Button(c.Key("ai-voice-send"), s.T("desktop.ai.send"), md3e.ButtonOptions{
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

func buildAIMessageItem(c *ui.Context, s *app.State, th *md3e.Theme, md *aiMarkdownCache, msg *app.ChatMessage, idx int) {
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
			Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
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
			Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
			Padding(12).
			Gap(8).
			Children(func() {
				if len(msg.Tools) > 0 {
					buildAIToolChips(c, s, cs, th.Dark, fmt.Sprintf("msg-%d-tool", idx), msg.Tools)
				}
				if strings.TrimSpace(msg.Reasoning) != "" {
					buildReasoningFold(c, s, cs, fmt.Sprintf("msg-%d-reason", idx), msg.Reasoning, &msg.ShowReasoning)
				}
				md.message(c.Key("ai-md-"+msg.ID), s, th, msg.Content)
			})
	}
}

func buildAIToolChips(c *ui.Context, s *app.State, cs tokens.ColorScheme, dark bool, prefix string, tools []app.ToolCallStatus) {
	ui.Column(c).FillWidth().Gap(4).Children(func() {
		for i, t := range tools {
			bg := cs.SecondaryContainer
			fg := cs.OnSecondaryContainer
			icon := symbols.HourglassEmpty.Draw
			text := s.T("desktop.ai.callingTool", "name", t.Name)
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

func buildReasoningFold(c *ui.Context, s *app.State, cs tokens.ColorScheme, keyPrefix, reasoning string, expanded *bool) {
	label := s.T("desktop.ai.expandReason")
	icon := symbols.ExpandMore.Draw
	if *expanded {
		label = s.T("desktop.ai.collapseReason")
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
			ui.Box(c).FillWidth().Background(cs.SurfaceContainerHigh).Radius(theme.ScaledRadius(c, theme.RadiusMedium)).Padding(8, 10, 8, 10).Children(func() {
				md3e.TextWith(c, reasoning, md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			})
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
		statusLabel = s.T("desktop.ai.propApplied")
		statusTone = theme.StatusSuccess
		statusIcon = symbols.CheckCircle.Draw
	case "cancelled":
		cardBg = cs.SurfaceContainerLow
		borderCol = cs.OutlineVariant.Alpha(0.55)
		statusLabel = s.T("desktop.ai.propDismissed")
		statusTone = theme.StatusNeutral
	default: // pending
		cardBg = cs.PrimaryContainer.Alpha(0.42)
		borderCol = cs.Primary.Alpha(0.45)
		statusLabel = s.T("desktop.ai.propPending")
		statusTone = theme.StatusPrimary
		statusDot = true
	}

	actionTag := s.T("desktop.ai.propDefault")
	switch p.Type {
	case "add_course":
		actionTag = s.T("desktop.ai.propAdd")
	case "move_course":
		actionTag = s.T("desktop.ai.propMove")
	case "cancel_course", "delete_or_restore_course":
		actionTag = s.T("desktop.ai.propCancel")
	}

	ui.Column(c.Key("ai-proposal-"+p.ID)).
		FillWidth().
		MinWidth(0).
		Background(cardBg).
		Border(1, borderCol).
		Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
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
				md3e.TitleText(c, nonEmptyText(p.Title, s.T("desktop.ai.propDefault")), md3e.TextOptions{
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
					Radius(theme.ScaledRadius(c, theme.RadiusMedium)).
					Padding(8, 10, 8, 10).
					Gap(4).
					Children(func() {
						limit := min(len(p.Entries), 4)
						for i := range limit {
							e := p.Entries[i]
							slot := academic.FormatDaySectionLabel(e.Day, e.SlotPeriod, e.SlotType)
							line := s.T("desktop.ai.propLine", "name", e.CourseName, "week", fmt.Sprintf("%d", e.Week), "slot", slot)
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
							md3e.LabelText(c, s.T("desktop.ai.propMore", "n", fmt.Sprintf("%d", len(p.Entries)-limit)), md3e.TextOptions{
								Role:  tokens.LabelSmall,
								Color: cs.OnSurfaceVariant,
							})
						}
					})
			}

			if card.Error != "" {
				theme.FeedbackBanner(c, "ai-prop-err-"+p.ID, theme.StatusDanger, s.T("desktop.ai.propApplyFail"), card.Error)
			}

			// 主次操作按钮区分
			if p.Status == "pending" {
				ui.Row(c).FillWidth().Justify(ui.End).AlignItems(ui.Center).Gap(8).Children(func() {
					if md3e.Button(c.Key("dismiss-proposal"), s.T("desktop.ai.propDismiss"), md3e.ButtonOptions{
						Variant: md3e.ButtonText,
						Size:    tokens.SizeXS,
					}).Clicked() {
						p.Status = "cancelled"
					}
					if md3e.Button(c.Key("apply-proposal"), s.T("desktop.ai.propConfirm"), md3e.ButtonOptions{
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

type aiMarkdownKey struct{}
type aiMarkdownCache struct {
	base  md3e.Theme
	theme *markdown.Theme
}

// Share the expensive MD3E syntax palette across ordinary replies. Keep
// docview's custom code cards and alert renderers for rich replies.
func (m *aiMarkdownCache) message(c *ui.Context, s *app.State, th *md3e.Theme, src string) {
	if strings.Contains(src, "```") || strings.Contains(src, "~~~") || strings.Contains(src, "[!") ||
		strings.HasPrefix(src, "    ") || strings.Contains(src, "\n    ") || strings.Contains(src, "\t") {
		docview.Markdown(c, src, docview.MarkdownOptions{FontSize: 13, OnLink: s.OpenExternal})
		return
	}
	root := ui.Column(c).AlignSelf(ui.Stretch)
	opts := ui.Local(root, aiMarkdownKey{}, func() markdown.Options { return markdown.Options{} })
	opts.Theme = m.themeFor(th)
	opts.OnLink = s.OpenExternal
	opts.Reveal = nil
	if th.ReduceMotion || c.Preferences().ReduceMotion {
		opts.Reveal = &markdown.Reveal{Unit: markdown.AtOnce, Fade: -1}
	}
	root.Children(func() { markdown.View(c, src, opts) })
}

func (m *aiMarkdownCache) themeFor(th *md3e.Theme) *markdown.Theme {
	b := &m.base
	if m.theme == nil || b.Colors != th.Colors || b.Dark != th.Dark ||
		b.Contrast != th.Contrast || b.Density != th.Density || b.Typography != th.Typography ||
		b.TextScale != th.TextScale || b.Font != th.Font || b.MonoFont != th.MonoFont ||
		b.Warning != th.Warning || b.Success != th.Success {
		m.base = *th
		m.theme = docview.MarkdownThemeFor(th, docview.MarkdownThemeOptions{FontSize: 13})
	}
	return m.theme
}
