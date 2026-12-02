package ui

import (
	"fmt"

	"github.com/Glassous/BetterHRBUST/core/feedback"
	"github.com/Glassous/BetterHRBUST/core/update"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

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

			loadStatus(c, "settings-update-status", "正在查询最新版本", &s.Update)

			if s.Update.Ready {
				if release := s.Update.Value.Release; s.Update.Value.HasUpdate && release != nil {
					ui.Column(c.Key("settings-release-card")).
						FillWidth().
						Background(colors.PrimaryContainer.Alpha(0.45)).
						Border(1, colors.Primary.Alpha(0.32)).
						Radius(theme.RadiusLarge).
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
								s.OpenExternal(nonEmptyText(release.ReleaseURL, update.ReleasesPage))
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
	buildFeedbackDialog(c, s)
}

func buildFeedbackDialog(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	colors := th.Colors
	f := &s.Feedback

	md3e.AlertDialog(c.Key("feedback-dialog"), &f.Open, md3e.AlertDialogOptions{
		Headline:       "意见反馈",
		DismissOnScrim: true,
		Width:          590,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(8).Children(func() {
				md3e.TextArea(c.Key("feedback-content"), &f.Draft.Content, md3e.TextFieldOptions{
					Label:       "反馈内容",
					Placeholder: "直接描述遇到的问题或建议，无需标题…",
					Height:      82,
					Variant:     md3e.TextFieldOutlined,
					Disabled:    f.Receipt.Busy,
				}).FillWidth()

				length := feedback.TextLength(f.Draft.Content)
				countColor := colors.OnSurfaceVariant
				if length > feedback.MaxContentLength {
					countColor = theme.DangerColors(th.Dark).Accent
				} else if length > 0 && length < feedback.MinContentLength {
					countColor = theme.WarningColors(th.Dark).Accent
				} else if length >= feedback.MinContentLength {
					countColor = theme.SuccessColors(th.Dark).Accent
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

				ui.Column(c).
					FillWidth().
					Background(colors.SurfaceContainerLow).
					Radius(theme.RadiusLarge).
					Padding(8, 12, 8, 12).
					Gap(6).
					Children(func() {
						md3e.Switch(c.Key("feedback-anonymous"), &f.Draft.Anonymous, md3e.SwitchOptions{
							Label:    "匿名反馈（默认开启）",
							Disabled: f.Receipt.Busy,
						})
						if !f.Draft.Anonymous {
							md3e.TextField(c.Key("feedback-signature"), &f.Draft.Signature, md3e.TextFieldOptions{
								Label:    "署名（选填）",
								Variant:  md3e.TextFieldOutlined,
								Disabled: f.Receipt.Busy,
							}).FillWidth()
							md3e.TextField(c.Key("feedback-contact"), &f.Draft.Contact, md3e.TextFieldOptions{
								Label:    "联系方式（选填，邮箱 / QQ / 微信）",
								Variant:  md3e.TextFieldOutlined,
								Disabled: f.Receipt.Busy,
							}).FillWidth()
						}
					})

				ui.Row(c).FillWidth().Justify(ui.End).Children(func() {
					if md3e.Button(c.Key("feedback-submit"), "提交反馈", md3e.ButtonOptions{
						Variant:     md3e.ButtonFilled,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.Send.Draw,
						Disabled:    f.Receipt.Busy || length < feedback.MinContentLength || length > feedback.MaxContentLength,
					}).Clicked() {
						s.SubmitFeedback()
					}
				})

				loadStatus(c, "feedback-progress", "正在提交反馈", &f.Receipt)

				if f.Receipt.Ready {
					theme.FeedbackBanner(
						c,
						"feedback-receipt-banner",
						theme.StatusSuccess,
						"反馈已提交 · 回执 "+f.Receipt.Value.ID,
						"提交时间："+feedback.FormatSubmittedAt(f.Receipt.Value.CreatedAt, s.Clock.Location),
					)
				}

				// 隐私承诺提示卡（对齐 FeedbackView.vue 置于表单下方）
				theme.FeedbackBanner(
					c,
					"feedback-privacy-card",
					theme.StatusSuccess,
					"隐私承诺",
					"仅保存反馈正文与主动填写的选填项，绝不附带学号、成绩、课表或 Cookie。",
				)
			})
		},
		Confirm: &md3e.DialogAction{Label: "关闭"},
	})
}
