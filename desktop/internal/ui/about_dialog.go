package ui

import (
	"fmt"
	"strings"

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
							md3e.TitleText(c, s.T("desktop.about.title"), md3e.TextOptions{
								Role:       tokens.TitleMedium,
								Emphasized: true,
							})
							theme.MetricPill(c, about.ProjectLicense, theme.MetricPillOptions{
								ContainerColor: colors.SecondaryContainer,
								ContentColor:   colors.OnSecondaryContainer,
								Radius:         theme.RadiusBentoTag,
							})
						})
						md3e.BodyText(c, s.T("desktop.about.subtitle", "copyright", about.ProjectCopyright), md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: colors.OnSurfaceVariant,
						})
					})
				})

				ui.Row(c).Gap(8).Wrap().AlignItems(ui.Center).Children(func() {
					if md3e.Button(c.Key("settings-about-github"), s.T("desktop.about.repo"), md3e.ButtonOptions{
						Variant:     md3e.ButtonOutlined,
						Size:        tokens.SizeS,
						LeadingIcon: symbols.OpenInNew.Draw,
					}).Clicked() {
						s.OpenInSystemBrowser(about.RepoURL)
					}
					if md3e.Button(c.Key("settings-open-about-dialog"), s.T("desktop.about.openLicenses"), md3e.ButtonOptions{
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
	if s.Settings.AboutTab == 2 {
		s.LoadContributors(false)
	}
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	deps := about.DesktopDependencies()

	theme.AlertDialog(c.Key("settings-about-dialog"), &s.Settings.AboutDialogOpen, md3e.AlertDialogOptions{
		Headline:       s.T("desktop.about.openLicenses"),
		SupportingText: fmt.Sprintf("%s · %s · %s", about.ProjectName, app.AppVersion, about.ProjectLicense),
		DismissOnScrim: true,
		Width:          880,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(12).Children(func() {
				theme.GlassSegmentedTabs(c.Key("settings-about-tabs"), []md3e.TabItem{
					{Key: "license", Label: s.T("desktop.about.tabLicense"), Icon: symbols.VerifiedUser.Draw},
					{Key: "notices", Label: s.T("desktop.about.tabNotices", "count", fmt.Sprintf("%d", len(deps))), Icon: symbols.Code.Draw},
					{Key: "contributors", Label: s.T("desktop.about.tabContrib"), Icon: symbols.Group.Draw},
				}, md3e.PillTabsOptions{
					Selected: &s.Settings.AboutTab,
					Label:    s.T("desktop.about.openLicenses"),
					Changed: func(i int) {
						if i == 2 {
							s.LoadContributors(false)
						}
					},
				})

				ui.Scroll(c.Key("settings-about-scroll")).
					FillWidth().
					Height(420).
					TrackScroll(&s.Settings.AboutScroll).
					Children(func() {
						switch s.Settings.AboutTab {
						case 0:
							buildAboutLicenseTab(c, s, cs)
						case 1:
							buildAboutNoticesTab(c, s, cs, deps)
						default:
							buildAboutContributorsTab(c, s, cs)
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
			Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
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
			Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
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

func contributorInitial(login string) string {
	login = strings.TrimSpace(login)
	if login == "" {
		return "?"
	}
	r := []rune(login)[0]
	return strings.ToUpper(string(r))
}

func buildAboutContributorAvatar(c *ui.Context, s *app.State, cs tokens.ColorScheme, contributor about.Contributor, size float32) {
	avatarURL := contributor.SmallAvatarURL()
	s.EnsureContributorAvatar(avatarURL)
	if bmp := s.Contributors.Avatars[avatarURL]; bmp != nil {
		ui.Box(c.Key("about-contrib-avatar-"+contributor.Login)).
			Size(size, size).
			Radius(size / 2).
			Clip().
			Shrink(0).
			Children(func() {
				ui.Image(c, bmp).Size(size, size).Fit(ui.Cover)
			})
		return
	}
	ui.Box(c.Key("about-contrib-avatar-"+contributor.Login)).
		Size(size, size).
		Radius(size/2).
		Background(cs.PrimaryContainer).
		Border(1, cs.OutlineVariant.Alpha(0.6)).
		Justify(ui.Center).
		AlignItems(ui.Center).
		Shrink(0).
		Label("默认头像 " + contributor.Login).
		Children(func() {
			md3e.TitleText(c, contributorInitial(contributor.Login), md3e.TextOptions{
				Role:       tokens.TitleSmall,
				Emphasized: true,
				Color:      cs.OnPrimaryContainer,
			})
		})
}

func buildAboutContributorsTab(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	st := &s.Contributors
	contributors := st.Result.Contributors
	heading := "Contributors"
	if len(contributors) > 0 {
		heading = fmt.Sprintf("Contributors（%d）", len(contributors))
	}
	ui.Column(c).FillWidth().Gap(10).Children(func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
			ui.Row(c).Gap(10).AlignItems(ui.Center).Children(func() {
				md3e.TitleText(c, heading, md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
				})
				if st.Result.FromCache && len(contributors) > 0 {
					tag := "本地缓存"
					if st.Result.Stale {
						tag = "缓存（离线回退）"
					}
					theme.MetricPill(c, tag, theme.MetricPillOptions{
						ContainerColor: cs.SecondaryContainer,
						ContentColor:   cs.OnSecondaryContainer,
						Radius:         theme.RadiusBentoTag,
					})
				}
			})
			if len(contributors) > 0 && !st.Loading {
				if md3e.Button(c.Key("about-contributors-refresh"), "刷新贡献者", md3e.ButtonOptions{
					Variant:     md3e.ButtonText,
					Size:        tokens.SizeXS,
					LeadingIcon: symbols.Refresh.Draw,
				}).Clicked() {
					s.LoadContributors(true)
				}
			}
		})

		// 加载中占位（即使已有旧结果时也保持轻量提示）
		if st.Loading && len(contributors) == 0 {
			md3e.BodyText(c, "正在加载贡献者…", md3e.TextOptions{
				Role:  tokens.BodySmall,
				Color: cs.OnSurfaceVariant,
			})
			for i := 0; i < 4; i++ {
				ui.Row(c.Key(fmt.Sprintf("about-contrib-skeleton-%d", i))).
					FillWidth().
					AlignItems(ui.Center).
					Gap(10).
					Padding(10, 12, 10, 12).
					Background(cs.SurfaceContainerLow).
					Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
					Children(func() {
						ui.Box(c).Size(38, 38).Radius(19).Background(cs.SurfaceContainerHigh).Shrink(0)
						ui.Column(c).Grow(1).Gap(6).Children(func() {
							ui.Box(c).Height(12).Width(120).Radius(6).Background(cs.SurfaceContainerHigh)
							ui.Box(c).Height(10).Width(80).Radius(5).Background(cs.SurfaceContainerHigh)
						})
					})
			}
			return
		}

		if len(contributors) == 0 {
			if st.Error != "" {
				ui.Column(c).
					FillWidth().
					Background(cs.ErrorContainer.Alpha(0.55)).
					Border(1, cs.Error.Alpha(0.35)).
					Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
					Padding(16).
					Gap(10).
					Children(func() {
						md3e.TitleText(c, "暂时无法加载贡献者", md3e.TextOptions{
							Role:       tokens.TitleSmall,
							Emphasized: true,
							Color:      cs.OnErrorContainer,
						})
						md3e.BodyText(c, st.Error, md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cs.OnErrorContainer.Alpha(0.85),
						})
						ui.Row(c).Children(func() {
							if md3e.Button(c.Key("about-contributors-retry"), "重试", md3e.ButtonOptions{
								Variant:     md3e.ButtonTonal,
								Size:        tokens.SizeS,
								LeadingIcon: symbols.Refresh.Draw,
							}).Clicked() {
								s.LoadContributors(true)
							}
						})
					})
			} else {
				md3e.BodyText(c, "正在加载贡献者…", md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			}
			return
		}

		if st.Result.Stale {
			md3e.LabelText(c, "当前无法连接 GitHub，已显示最近一次成功缓存的贡献者列表。", md3e.TextOptions{
				Role:  tokens.LabelSmall,
				Color: cs.OnSurfaceVariant,
			})
		} else if st.Result.FromCache {
			when := st.Result.FetchedAt.Local().Format("2006-01-02 15:04")
			md3e.LabelText(c, "来自本地缓存 · 更新于 "+when, md3e.TextOptions{
				Role:  tokens.LabelSmall,
				Color: cs.OnSurfaceVariant,
			})
		}

		ui.Grid(c.Key("about-contributors-grid")).FillWidth().Columns(2).Gap(10).Children(func() {
			for _, item := range contributors {
				contributor := item
				ui.Column(c.Key("about-contrib-"+contributor.Login)).
					FillWidth().
					MinWidth(0).
					Background(cs.SurfaceContainerLow).
					Border(1, cs.OutlineVariant.Alpha(0.65)).
					Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
					Padding(10, 12, 10, 12).
					Gap(6).
					Children(func() {
						ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(10).Children(func() {
							buildAboutContributorAvatar(c, s, cs, contributor, 38)
							ui.Column(c).Grow(1).MinWidth(0).Gap(1).Children(func() {
								if md3e.Button(c.Key("about-contrib-login-"+contributor.Login), contributor.Login, md3e.ButtonOptions{
									Variant: md3e.ButtonText,
									Size:    tokens.SizeXS,
									Label:   "打开 " + contributor.Login + " 的 GitHub 主页",
								}).Clicked() {
									s.OpenInSystemBrowser(contributor.ProfileURL())
								}
								md3e.LabelText(c, fmt.Sprintf("%d 次提交", contributor.Contributions), md3e.TextOptions{
									Role:        tokens.LabelSmall,
									Color:       cs.OnSurfaceVariant,
									TabularNums: true,
								})
							})
							if md3e.IconButton(c.Key("about-contrib-open-"+contributor.Login), "打开 "+contributor.Login+" 的 GitHub 主页", symbols.OpenInNew.Draw, md3e.IconButtonOptions{
								Variant: md3e.IconButtonStandard,
								Size:    tokens.SizeXS,
							}).Clicked() {
								s.OpenInSystemBrowser(contributor.ProfileURL())
							}
						})
					})
			}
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
				Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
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
