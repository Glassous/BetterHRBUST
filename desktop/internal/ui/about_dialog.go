package ui

import (
	"fmt"

	"github.com/Glassous/BetterHRBUST/core/about"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildSettingsAbout(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	colors := th.Colors

	theme.TonalSurfaceCard(c.Key("settings-about-card"), func() {
		ui.Column(c.Key("settings-about-col")).FillWidth().Gap(12).Children(func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
				ui.Row(c).Gap(12).AlignItems(ui.Center).Children(func() {
					theme.OrganicIconBadge(c, symbols.VerifiedUser.Draw, theme.OrganicIconBadgeOptions{
						Shape:          theme.OrganicCookie9Sided,
						Size:           42,
						ContainerColor: colors.TertiaryContainer,
						IconColor:      colors.OnTertiaryContainer,
					})
					ui.Column(c).Gap(3).Children(func() {
						ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
							md3e.TitleText(c, "关于与开源许可", md3e.TextOptions{
								Role:       tokens.TitleMedium,
								Emphasized: true,
							})
							theme.MetricPill(c, about.ProjectLicense, theme.MetricPillOptions{
								ContainerColor: colors.SecondaryContainer,
								ContentColor:   colors.OnSecondaryContainer,
								Radius:         theme.RadiusBentoTag,
							})
						})
						md3e.BodyText(c, about.ProjectCopyright+" · 开源第三方客户端，数据仅存本地", md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: colors.OnSurfaceVariant,
						})
					})
				})

				ui.Row(c).Gap(8).Wrap().AlignItems(ui.Center).Children(func() {
					if md3e.Button(c.Key("settings-about-github"), "GitHub 仓库", md3e.ButtonOptions{
						Variant:     md3e.ButtonOutlined,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.OpenInNew.Draw,
					}).Clicked() {
						s.OpenInSystemBrowser(about.RepoURL)
					}
					if md3e.Button(c.Key("settings-open-about-dialog"), "许可声明与开源清单", md3e.ButtonOptions{
						Variant:     md3e.ButtonTonal,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.Article.Draw,
					}).Clicked() {
						s.Settings.AboutTab = 0
						s.Settings.AboutDialogOpen = true
					}
				})
			})
		})
	}, theme.TonalSurfaceCardOptions{Padding: 20, Radius: theme.RadiusCard})
}

func buildSettingsAboutDialog(c *ui.Context, s *app.State) {
	if !s.Settings.AboutDialogOpen {
		return
	}
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	deps := about.DesktopDependencies()

	theme.AlertDialog(c.Key("settings-about-dialog"), &s.Settings.AboutDialogOpen, md3e.AlertDialogOptions{
		Headline:       "许可声明与开源清单",
		SupportingText: fmt.Sprintf("%s · %s · %s", about.ProjectName, app.AppVersion, about.ProjectLicense),
		DismissOnScrim: true,
		Width:          880,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(12).Children(func() {
				theme.GlassSegmentedTabs(c.Key("settings-about-tabs"), []md3e.TabItem{
					{Key: "license", Label: "许可声明", Icon: symbols.VerifiedUser.Draw},
					{Key: "notices", Label: fmt.Sprintf("开源清单（%d 项）", len(deps)), Icon: symbols.Code.Draw},
				}, md3e.PillTabsOptions{
					Selected: &s.Settings.AboutTab,
					Label:    "许可声明与开源清单标签页",
				})

				ui.Scroll(c.Key("settings-about-scroll")).
					FillWidth().
					Height(420).
					TrackScroll(&s.Settings.AboutScroll).
					Children(func() {
						if s.Settings.AboutTab == 0 {
							buildAboutLicenseTab(c, s, cs)
						} else {
							buildAboutNoticesTab(c, s, cs, deps)
						}
					})
			})
		},
		Confirm: &md3e.DialogAction{
			Label: "关闭",
		},
	})
}

func buildAboutLicenseTab(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	ui.Column(c).FillWidth().Gap(12).Children(func() {
		ui.Column(c).
			FillWidth().
			Background(cs.SurfaceContainerHigh).
			Radius(theme.RadiusLarge).
			Padding(14).
			Gap(6).
			Children(func() {
				md3e.TitleText(c, "项目声明", md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
				})
				md3e.BodyText(c, about.DisclaimerSummary, md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
				ui.Row(c).Gap(8).Wrap().Children(func() {
					if md3e.Button(c.Key("about-open-repo"), "打开 GitHub 仓库", md3e.ButtonOptions{
						Variant:     md3e.ButtonTonal,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.OpenInNew.Draw,
					}).Clicked() {
						s.OpenInSystemBrowser(about.RepoURL)
					}
					if md3e.Button(c.Key("about-open-license"), "在线查看 LICENSE", md3e.ButtonOptions{
						Variant:     md3e.ButtonOutlined,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.OpenInNew.Draw,
					}).Clicked() {
						s.OpenInSystemBrowser(about.LicenseURL)
					}
				})
			})

		ui.Column(c).
			FillWidth().
			Background(cs.SurfaceContainerLow).
			Border(1, cs.OutlineVariant).
			Radius(theme.RadiusLarge).
			Padding(16).
			Gap(8).
			Children(func() {
				md3e.TitleText(c, "MIT License 原文", md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
				})
				md3e.BodyText(c, about.MITLicenseText, md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurface,
				})
			})
	})
}

func buildAboutNoticesTab(c *ui.Context, s *app.State, cs tokens.ColorScheme, deps []about.Dependency) {
	ui.Column(c).FillWidth().Gap(8).Children(func() {
		md3e.BodyText(c, "BetterHRBUST 桌面端使用了以下第三方开源软件与库，谨向各项目作者与社区致谢：", md3e.TextOptions{
			Role:  tokens.BodySmall,
			Color: cs.OnSurfaceVariant,
		})
		for i, dep := range deps {
			d := dep
			ui.Column(c.Key(fmt.Sprintf("about-dep-%d", i))).
				FillWidth().
				Background(cs.SurfaceContainerLow).
				Border(1, cs.OutlineVariant.Alpha(0.7)).
				Radius(theme.RadiusLarge).
				Padding(12, 14, 12, 14).
				Gap(4).
				Children(func() {
					ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
						ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
							md3e.TitleText(c, d.Name, md3e.TextOptions{
								Role:       tokens.TitleSmall,
								Emphasized: true,
							})
							theme.MetricPill(c, d.Version, theme.MetricPillOptions{
								ContainerColor: cs.SurfaceContainerHigh,
								ContentColor:   cs.OnSurfaceVariant,
								Radius:         theme.RadiusBentoTag,
								TabularNums:    true,
							})
							theme.MetricPill(c, d.License, theme.MetricPillOptions{
								ContainerColor: cs.SecondaryContainer,
								ContentColor:   cs.OnSecondaryContainer,
								Radius:         theme.RadiusBentoTag,
							})
						})
						if md3e.Button(c.Key(fmt.Sprintf("about-dep-url-%d", i)), "主页", md3e.ButtonOptions{
							Variant:     md3e.ButtonText,
							Size:        tokens.SizeXS,
							LeadingIcon: symbols.OpenInNew.Draw,
						}).Clicked() {
							s.OpenInSystemBrowser(d.URL)
						}
					})
					md3e.LabelText(c, d.Module, md3e.TextOptions{
						Role:  tokens.LabelSmall,
						Color: cs.OnSurfaceVariant,
					})
					if d.Description != "" {
						md3e.BodyText(c, d.Description+" · "+about.LicenseSummary(d.License), md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cs.OnSurfaceVariant,
						})
					}
				})
		}
	})
}
