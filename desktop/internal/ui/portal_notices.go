package ui

import (
	"fmt"
	"strconv"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildPortalView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	tabs := make([]md3e.TabItem, len(campus.PortalColumns))
	for i, col := range campus.PortalColumns {
		tabs[i] = md3e.TabItem{Key: col.ID, Label: col.Title}
	}

	pageContainer(c, &s.PortalScroll, func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
			ui.Column(c).Gap(2).Children(func() {
				md3e.TextWith(c, s.T("desktop.portal.title"), md3e.TextOptions{
					Role:       tokens.HeadlineMedium,
					Emphasized: true,
					Color:      cs.OnBackground,
				})
				md3e.TextWith(c, s.T("desktop.portal.subtitle"), md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			})

			ui.Row(c).Gap(8).Children(func() {
				if md3e.Button(c.Key("portal-refresh-btn"), s.T("desktop.portal.refresh"), md3e.ButtonOptions{
					Variant:     md3e.ButtonTonal,
					Size:        tokens.SizeXS,
					LeadingIcon: symbols.Refresh.Draw,
					Disabled:    s.Portal.Loading || s.Portal.Section != 0,
				}).Clicked() {
					s.LoadPortalColumn(s.Portal.ColumnIdx, s.Portal.Page)
				}
				if md3e.Button(c.Key("portal-open-home"), s.T("desktop.portal.openSystem"), md3e.ButtonOptions{
					Variant:      md3e.ButtonText,
					Size:         tokens.SizeXS,
					TrailingIcon: symbols.OpenInNew.Draw,
				}).Clicked() {
					s.OpenExternal(campus.HomepageBaseFromAcademic(s.Config.EffectiveAcademicBase()))
				}
			})
		})

		sectionTabs := []md3e.TabItem{
			{Key: "news", Label: s.T("desktop.portal.tabNews"), Icon: symbols.Article.Draw},
			{Key: "organization", Label: s.T("desktop.portal.tabOrg"), Icon: symbols.AccountCircle.Draw},
			{Key: "documents", Label: s.T("desktop.portal.tabDocs"), Icon: symbols.Description.Draw},
			{Key: "search", Label: s.T("desktop.portal.tabSearch"), Icon: symbols.Search.Draw},
		}
		// 窄窗口下四个带图标的分段会撑出页面宽度导致末项被裁切：隐藏图标，把宽度让给文字。
		if md3e.WindowSizeClassOf(c) == md3e.WindowCompact {
			for i := range sectionTabs {
				sectionTabs[i].Icon = nil
			}
		}
		theme.GlassSegmentedTabs(c.Key("portal-sections"), sectionTabs, md3e.PillTabsOptions{
			Selected: &s.Portal.Section,
			Label:    s.T("desktop.portal.tabSwitchLabel"),
		})

		md3e.AnimatedContent(c.Key("portal-section-content"), s.Portal.Section, func() {
			switch s.Portal.Section {
			case 1:
				buildPortalOrganization(c, s, cs)
			case 2:
				buildPortalDocuments(c, s, cs)
			case 3:
				buildPortalSearch(c, s)
			default:
				buildPortalColumns(c, s, cs, tabs)
			}
		}, md3e.TransitionOptions{Mode: md3e.TransitionFadeThrough})

		// 教务原站功能：完整教务源站入口 + 2 列 Bento 卡片（对标 NativeEntriesScreen.kt）
		theme.SectionHeader(c, s.T("desktop.portal.srcTitle"), s.T("desktop.portal.srcSubtitle"))
		theme.TonalSurfaceCard(c.Key("portal-source-site-card"), func() {
			ui.Row(c).FillWidth().Gap(12).AlignItems(ui.Center).Children(func() {
				theme.OrganicIconBadge(c, symbols.Public.Draw, theme.OrganicIconBadgeOptions{
					Shape:          theme.OrganicCookie9Sided,
					Size:           42,
					ContainerColor: cs.PrimaryContainer,
					IconColor:      cs.OnPrimaryContainer,
				})
				ui.Column(c).Grow(1).MinWidth(0).Gap(3).Children(func() {
					ui.Row(c).Gap(6).AlignItems(ui.Center).Wrap().Children(func() {
						md3e.TitleText(c, s.T("desktop.portal.enterSrc"), md3e.TextOptions{
							Role:       tokens.TitleSmall,
							Emphasized: true,
							Color:      cs.OnSurface,
						})
						theme.MetricPill(c, s.T("desktop.portal.builtInBrowser"), theme.MetricPillOptions{
							ContainerColor: cs.PrimaryContainer,
							ContentColor:   cs.OnPrimaryContainer,
							Radius:         theme.RadiusBentoTag,
						})
					})
					md3e.BodyText(c, s.T("desktop.portal.enterSrcDesc"), md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.OnSurfaceVariant,
					})
				})
				ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
					symbols.OpenInNew.Draw(p, r, cs.OnSurfaceVariant)
				})
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 16,
			Radius:  theme.RadiusBentoCard,
			Label:   s.T("desktop.portal.enterSrc"),
			OnClick: func() { s.OpenAcademicSourceSite() },
		})
		md3e.BentoGrid(c.Key("portal-native-entries"), func() {
			nativeShapes := []theme.OrganicKind{
				theme.OrganicCookie9Sided,
				theme.OrganicArch,
				theme.OrganicSoftBurst,
				theme.OrganicClover4Leaf,
			}
			for idx, entry := range campus.NativeEntries {
				entryCopy := entry
				icon := symbols.OpenInNew.Draw
				switch entryCopy.ModuleID {
				case 2050:
					icon = symbols.Checklist.Draw
				case 2090:
					icon = symbols.WorkspacePremium.Draw
				case 2010:
					icon = symbols.Replay.Draw
				case 155:
					icon = symbols.VpnKey.Draw
				}
				badgeBg, badgeFg := cs.PrimaryContainer, cs.OnPrimaryContainer
				switch idx % 4 {
				case 1:
					badgeBg, badgeFg = cs.TertiaryContainer, cs.OnTertiaryContainer
				case 2:
					badgeBg, badgeFg = cs.SecondaryContainer, cs.OnSecondaryContainer
				case 3:
					badgeBg, badgeFg = cs.SurfaceContainerHigh, cs.Primary
				}
				theme.TonalSurfaceCard(c.Key(fmt.Sprintf("portal-native-%d", entryCopy.ModuleID)), func() {
					ui.Row(c).FillWidth().Gap(12).AlignItems(ui.Start).Children(func() {
						theme.OrganicIconBadge(c, icon, theme.OrganicIconBadgeOptions{
							Shape:          nativeShapes[idx%len(nativeShapes)],
							Size:           42,
							ContainerColor: badgeBg,
							IconColor:      badgeFg,
						})
						ui.Column(c).Grow(1).MinWidth(0).Gap(4).Children(func() {
							ui.Row(c).Gap(6).AlignItems(ui.Center).Wrap().Children(func() {
								md3e.TitleText(c, entryCopy.Name, md3e.TextOptions{
									Role:       tokens.TitleSmall,
									Emphasized: true,
									Color:      cs.OnSurface,
								})
								theme.MetricPill(c, s.T("desktop.portal.srcTag"), theme.MetricPillOptions{
									ContainerColor: cs.SurfaceContainerHigh,
									ContentColor:   cs.OnSurfaceVariant,
									Radius:         theme.RadiusBentoTag,
								})
							})
							md3e.BodyText(c, entryCopy.Description, md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: cs.OnSurfaceVariant,
							})
							if entryCopy.Note != "" {
								md3e.LabelText(c, entryCopy.Note, md3e.TextOptions{
									Role:  tokens.LabelSmall,
									Color: cs.OnSurfaceVariant.Alpha(0.84),
								})
							}
						})
						ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
							symbols.OpenInNew.Draw(p, r, cs.OnSurfaceVariant)
						})
					})
				}, theme.TonalSurfaceCardOptions{
					Padding: 16,
					Radius:  theme.RadiusBentoCard,
					Label:   entryCopy.Name,
					OnClick: func() {
						link, err := campus.NativeEntryURL(s.Config.EffectiveAcademicBase(), entryCopy.ModuleID)
						if err != nil {
							s.Toast(err.Error())
							return
						}
						s.OpenExternal(link)
					},
				})
			}
		}, md3e.BentoGridOptions{
			CompactColumns:  1,
			MediumColumns:   2,
			ExpandedColumns: 2,
			Gap:             12,
			Label:           s.T("desktop.portal.srcGridLabel"),
		})

		// 处长信箱信息条
		theme.TonalSurfaceCard(c.Key("portal-mailbox-card"), func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
				ui.Row(c).Grow(1).MinWidth(220).Gap(12).AlignItems(ui.Center).Children(func() {
					theme.OrganicIconBadge(c, symbols.Mail.Draw, theme.OrganicIconBadgeOptions{
						Shape:          theme.OrganicClover4Leaf,
						Size:           38,
						ContainerColor: cs.SecondaryContainer,
						IconColor:      cs.OnSecondaryContainer,
					})
					ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
						md3e.TitleText(c, s.T("desktop.portal.mailboxTitle"), md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
						md3e.BodyText(c, s.T("desktop.portal.mailboxDesc", "mail", campus.PortalMailbox), md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cs.OnSurfaceVariant,
						})
					})
				})
				theme.MetricPill(c, campus.PortalMailbox, theme.MetricPillOptions{
					ContainerColor: cs.SurfaceContainerHigh,
					ContentColor:   cs.OnSurface,
					Icon:           symbols.Mail.Draw,
					Radius:         theme.RadiusBentoTag,
				})
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 14,
			Radius:  theme.RadiusLargeIncreased,
		})
	})
}

func buildPortalOrganization(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	theme.TonalSurfaceCard(c.Key("portal-org-card"), func() {
		ui.Column(c).FillWidth().Gap(10).Children(func() {
			md3e.TitleText(c, s.T("desktop.portal.tabOrg"), md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
			md3e.BodyText(c, s.T("desktop.portal.orgDesc"), md3e.TextOptions{
				Role:  tokens.BodySmall,
				Color: cs.OnSurfaceVariant,
			})
			md3e.BentoGrid(c.Key("portal-org-grid"), func() {
				for idx, entry := range campus.PortalPages {
					entryCopy := entry
					icon := symbols.Description.Draw
					switch entryCopy.Key {
					case "org":
						icon = symbols.Group.Draw
					case "duties":
						icon = symbols.Shield.Draw
					case "flows":
						icon = symbols.Route.Draw
					case "majors":
						icon = symbols.Checklist.Draw
					}
					md3e.Card(c.Key("portal-page-"+entryCopy.Key), func() {
						ui.Row(c).FillWidth().Gap(12).AlignItems(ui.Center).Children(func() {
							theme.OrganicIconBadge(c, icon, theme.OrganicIconBadgeOptions{
								Shape:          theme.OrganicKind(1 + idx%4),
								Size:           38,
								ContainerColor: cs.PrimaryContainer,
								IconColor:      cs.OnPrimaryContainer,
							})
							ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
								md3e.TitleText(c, entryCopy.Name, md3e.TextOptions{
									Role:       tokens.TitleSmall,
									Emphasized: true,
									Color:      cs.OnSurface,
								})
								if entryCopy.Summary != "" {
									md3e.LabelText(c, entryCopy.Summary, md3e.TextOptions{
										Role:     tokens.LabelSmall,
										Color:    cs.OnSurfaceVariant,
										MaxLines: 2,
									})
								}
							})
							ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.ChevronRight.Draw(p, r, cs.OnSurfaceVariant)
							})
						})
					}, md3e.CardOptions{
						Variant:        md3e.CardFilled,
						ContainerColor: cs.SurfaceContainerLow,
						Padding:        12,
						Radius:         theme.RadiusLarge,
						PressedScale:   0.985,
						Disabled:       s.Portal.DetailLoading,
						Label:          entryCopy.Name,
						OnClick:        func() { s.OpenPortalPage(entryCopy) },
					}).FillWidth()
				}
			}, md3e.BentoGridOptions{
				CompactColumns:  1,
				MediumColumns:   2,
				ExpandedColumns: 2,
				Gap:             10,
			})
		})
	}, theme.TonalSurfaceCardOptions{Padding: 18, Radius: theme.RadiusCard})
}

func buildPortalDocuments(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	theme.TonalSurfaceCard(c.Key("portal-docs-card"), func() {
		ui.Column(c).FillWidth().Gap(10).Children(func() {
			md3e.TitleText(c, s.T("desktop.portal.docsTitle"), md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
			md3e.BodyText(c, s.T("desktop.portal.docsDesc"), md3e.TextOptions{
				Role:  tokens.BodySmall,
				Color: cs.OnSurfaceVariant,
			})
			for _, entry := range campus.PortalUsefulArticles {
				item := campus.PortalArticleItem{ID: fmt.Sprint(entry.ID), Title: entry.Title}
				item.URL = campus.HomepageBaseFromAcademic(s.Config.EffectiveAcademicBase()) + "infoSingleArticle.do?articleId=" + item.ID
				itemCopy := item
				md3e.Card(c.Key("portal-doc-"+itemCopy.ID), func() {
					ui.Row(c).FillWidth().Gap(12).AlignItems(ui.Center).Children(func() {
						theme.OrganicIconBadge(c, symbols.Article.Draw, theme.OrganicIconBadgeOptions{
							Shape:          theme.OrganicArch,
							Size:           36,
							ContainerColor: cs.SecondaryContainer,
							IconColor:      cs.OnSecondaryContainer,
						})
						ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
							md3e.TitleText(c, entry.Title, md3e.TextOptions{
								Role:       tokens.TitleSmall,
								Emphasized: true,
								Color:      cs.OnSurface,
								MaxLines:   2,
							})
							if entry.Tag != "" {
								md3e.LabelText(c, entry.Tag, md3e.TextOptions{
									Role:  tokens.LabelSmall,
									Color: cs.OnSurfaceVariant,
								})
							}
						})
						ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
							symbols.ChevronRight.Draw(p, r, cs.OnSurfaceVariant)
						})
					})
				}, md3e.CardOptions{
					Variant:        md3e.CardFilled,
					ContainerColor: cs.SurfaceContainerLow,
					Padding:        12,
					Radius:         theme.RadiusLarge,
					PressedScale:   0.985,
					Disabled:       s.Portal.DetailLoading,
					Label:          entry.Title,
					OnClick:        func() { s.OpenPortalArticle(itemCopy) },
				}).FillWidth()
			}

			// 资料下载聚合栏目（columnId=344），按子栏目分组展示。
			ui.Box(c).FillWidth().Height(1).Background(cs.OutlineVariant.Alpha(0.45))
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
				ui.Column(c).Gap(2).Children(func() {
					md3e.TitleText(c, s.T("desktop.portal.dlTitle"), md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
					md3e.LabelText(c, s.T("desktop.portal.dlDesc"), md3e.TextOptions{
						Role:  tokens.LabelSmall,
						Color: cs.OnSurfaceVariant,
					})
				})
				if s.Portal.Downloads.Busy || s.Portal.Downloads.Error != "" {
					loadStatus(c, s, "portal-downloads-status", s.T("desktop.portal.dlLoading"), &s.Portal.Downloads)
				}
			})
			if s.Portal.Downloads.Ready {
				groups := s.Portal.Downloads.Value
				if len(groups) == 0 {
					emptyHint(c, cs, s.T("desktop.portal.dlEmpty"))
				} else {
					md3e.BentoGrid(c.Key("portal-download-groups"), func() {
						for gi, group := range groups {
							groupCopy := group
							theme.TonalSurfaceCard(c.Key(fmt.Sprintf("portal-download-%d", groupCopy.ID)), func() {
								ui.Column(c).FillWidth().Gap(6).Children(func() {
									md3e.TitleText(c, groupCopy.Name, md3e.TextOptions{
										Role:       tokens.TitleSmall,
										Emphasized: true,
										Color:      cs.OnSurface,
									})
									for ii, item := range groupCopy.Items {
										itemCopy := item
										md3e.Card(c.Key(fmt.Sprintf("portal-download-item-%d-%d", gi, ii)), func() {
											ui.Row(c).FillWidth().Gap(8).AlignItems(ui.Center).Children(func() {
												ui.Box(c).Size(14, 14).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
													symbols.Description.Draw(p, r, cs.OnSurfaceVariant)
												})
												md3e.TextWith(c, itemCopy.Title, md3e.TextOptions{
													Role:     tokens.LabelMedium,
													Color:    cs.OnSurface,
													MaxLines: 2,
												})
											})
										}, md3e.CardOptions{
											Variant:        md3e.CardFilled,
											ContainerColor: cs.SurfaceContainerLow,
											Padding:        8,
											Radius:         theme.RadiusMedium,
											PressedScale:   0.985,
											Disabled:       s.Portal.DetailLoading,
											Label:          itemCopy.Title,
											OnClick:        func() { s.OpenPortalArticle(itemCopy) },
										}).FillWidth()
									}
								})
							}, theme.TonalSurfaceCardOptions{
								Padding: 12,
								Radius:  theme.RadiusLarge,
							})
						}
					}, md3e.BentoGridOptions{
						CompactColumns:  1,
						MediumColumns:   2,
						ExpandedColumns: 2,
						Gap:             10,
						Label:           s.T("desktop.portal.dlGroupLabel"),
					})
				}
			}
		})
	}, theme.TonalSurfaceCardOptions{Padding: 18, Radius: theme.RadiusCard})
}

func buildPortalColumns(c *ui.Context, s *app.State, cs tokens.ColorScheme, tabs []md3e.TabItem) {
	ui.Row(c.Key("portal-col-tabs")).FillWidth().Wrap().Gap(8).Children(func() {
		for i, tab := range tabs {
			selected := s.Portal.ColumnIdx == i
			if md3e.FilterChip(c.Key(fmt.Sprintf("portal-col-tab-%d", i)), &selected, tab.Label, md3e.FilterChipOptions{
				Label: tab.Label,
			}).Clicked() {
				s.LoadPortalColumn(i, 1)
			}
		}
	})

	if s.Portal.Loading {
		md3e.LinearWavyProgress(c.Key("portal-loading"), -1, md3e.ProgressOptions{Label: s.T("desktop.portal.loadingCat")})
	}

	if s.Portal.Stale && !s.Portal.Loading {
		theme.FeedbackBanner(c, "portal-stale", theme.StatusWarning, s.T("desktop.tools.offlineCache"), s.T("desktop.portal.staleHint"))
	}

	if s.Portal.Error != "" {
		theme.TonalSurfaceCard(c.Key("portal-err-card"), func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
				md3e.TextWith(c, s.T("desktop.portal.loadFail", "err", s.Portal.Error), md3e.TextOptions{
					Role:  tokens.BodyMedium,
					Color: cs.OnErrorContainer,
				})
				if md3e.Button(c.Key("portal-retry-btn"), s.T("desktop.common.retry"), md3e.ButtonOptions{
					Variant: md3e.ButtonTonal,
					Size:    tokens.SizeXS,
				}).Clicked() {
					s.LoadPortalColumn(s.Portal.ColumnIdx, s.Portal.Page)
				}
			})
		}, theme.TonalSurfaceCardOptions{
			ContainerColor: cs.ErrorContainer,
			ContentColor:   cs.OnErrorContainer,
			Padding:        14,
			Radius:         theme.RadiusLarge,
		})
	}

	if len(s.Portal.Articles) == 0 && !s.Portal.Loading && s.Portal.Error == "" {
		theme.TonalSurfaceCard(c.Key("portal-empty-card"), func() {
			emptyHint(c, cs, s.T("desktop.portal.emptyHint"))
		})
	} else {
		for i, item := range s.Portal.Articles {
			itemCopy := item
			theme.TonalSurfaceCard(c.Key(fmt.Sprintf("portal-art-%d", i)), func() {
				ui.Row(c).FillWidth().Gap(12).AlignItems(ui.Center).Children(func() {
					ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
						md3e.TextWith(c, itemCopy.Title, md3e.TextOptions{
							Role:       tokens.TitleSmall,
							Emphasized: true,
							Color:      cs.OnSurface,
							MaxLines:   2,
						})
						if itemCopy.Date != "" {
							md3e.TextWith(c, itemCopy.Date, md3e.TextOptions{
								Role:        tokens.LabelSmall,
								Color:       cs.OnSurfaceVariant,
								TabularNums: true,
							})
						}
					})
					if md3e.IconButton(c.Key(fmt.Sprintf("portal-art-ext-%d", i)), s.T("desktop.portal.openArtExt"), symbols.OpenInNew.Draw, md3e.IconButtonOptions{
						Variant: md3e.IconButtonStandard,
						Size:    tokens.SizeXS,
					}).Clicked() {
						s.OpenExternal(itemCopy.URL)
					}
				})
			}, theme.TonalSurfaceCardOptions{
				Padding: 14,
				Radius:  theme.RadiusLargeIncreased,
				Label:   itemCopy.Title,
				OnClick: func() {
					s.OpenPortalArticle(itemCopy)
				},
			})
		}

		// 翻页控件
		ui.Row(c).FillWidth().Justify(ui.Center).AlignItems(ui.Center).Gap(10).Children(func() {
			if md3e.Button(c.Key("portal-prev-page"), s.T("desktop.common.prev"), md3e.ButtonOptions{
				Variant:  md3e.ButtonOutlined,
				Size:     tokens.SizeXS,
				Disabled: s.Portal.Page <= 1 || s.Portal.Loading,
			}).Clicked() {
				s.LoadPortalColumn(s.Portal.ColumnIdx, s.Portal.Page-1)
			}
			md3e.TextWith(c, s.T("desktop.portal.pageNum", "page", fmt.Sprintf("%d", s.Portal.Page)), md3e.TextOptions{
				Role:        tokens.LabelMedium,
				TabularNums: true,
			})
			if md3e.Button(c.Key("portal-next-page"), s.T("desktop.common.next"), md3e.ButtonOptions{
				Variant:  md3e.ButtonOutlined,
				Size:     tokens.SizeXS,
				Disabled: s.Portal.Loading || len(s.Portal.Articles) == 0,
			}).Clicked() {
				s.LoadPortalColumn(s.Portal.ColumnIdx, s.Portal.Page+1)
			}
		})
	}
}

func buildPortalSearch(c *ui.Context, s *app.State) {
	cs := md3e.CurrentTheme(c).Colors
	theme.TonalSurfaceCard(c.Key("portal-search-card"), func() {
		ui.Column(c).FillWidth().Gap(12).Children(func() {
			md3e.TitleText(c, s.T("desktop.portal.searchTitle"), md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
			ui.Row(c).FillWidth().Wrap().Gap(10).AlignItems(ui.Center).Children(func() {
				theme.TextInput(c, "portal-keyword", &s.Portal.Keyword, theme.TextInputOptions{
					Placeholder: s.T("desktop.portal.searchPh"),
					LeadingIcon: symbols.Search.Draw,
					Disabled:    s.Portal.Search.Busy,
					OnSubmitted: func(string) { s.SearchPortal() },
				}).Grow(1).MinWidth(240)
				if md3e.Button(c.Key("portal-search"), s.T("desktop.portal.searchBtn"), md3e.ButtonOptions{
					Variant:     md3e.ButtonFilled,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.Search.Draw,
					Disabled:    s.Portal.Search.Busy,
				}).Clicked() {
					s.SearchPortal()
				}
			})
			loadStatus(c, s, "portal-search-progress", s.T("desktop.portal.searching"), &s.Portal.Search)
			if s.Portal.Search.Ready && len(s.Portal.Search.Value) == 0 {
				emptyHint(c, cs, s.T("desktop.portal.searchEmpty"))
			}
			if s.Portal.Search.Ready && len(s.Portal.Search.Value) > 0 {
				for i, item := range s.Portal.Search.Value {
					itemCopy := item
					md3e.Card(c.Key(fmt.Sprintf("portal-search-result-%d", i)), func() {
						ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Children(func() {
							ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
								md3e.TitleText(c, itemCopy.Title, md3e.TextOptions{
									Role:       tokens.TitleSmall,
									Emphasized: true,
									Color:      cs.OnSurface,
									MaxLines:   2,
								})
								if itemCopy.Date != "" {
									md3e.LabelText(c, itemCopy.Date, md3e.TextOptions{
										Role:        tokens.LabelSmall,
										Color:       cs.OnSurfaceVariant,
										TabularNums: true,
									})
								}
							})
							ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.ChevronRight.Draw(p, r, cs.OnSurfaceVariant)
							})
						})
					}, md3e.CardOptions{
						Variant:        md3e.CardFilled,
						ContainerColor: cs.SurfaceContainerLow,
						Padding:        12,
						Radius:         theme.RadiusLarge,
						PressedScale:   0.985,
						Disabled:       s.Portal.DetailLoading,
						Label:          itemCopy.Title,
						OnClick:        func() { s.OpenPortalArticle(itemCopy) },
					}).FillWidth()
				}
			}
		})
	}, theme.TonalSurfaceCardOptions{Padding: 18, Radius: theme.RadiusCard})
}

func buildPortalDetailDialog(c *ui.Context, s *app.State) {
	var art campus.PortalArticleDetail
	if s.Portal.ActiveArticle != nil {
		art = *s.Portal.ActiveArticle
	}
	cs := md3e.CurrentTheme(c).Colors
	dialogWidth := float32(560)
	if art.Table == "majors" {
		dialogWidth = 880
	}

	theme.AlertDialog(c.Key("portal-article-dialog"), &s.Portal.DetailOpen, md3e.AlertDialogOptions{
		Headline:       nonEmptyText(art.Title, s.T("desktop.portal.artDetail")),
		DismissOnScrim: true,
		Width:          dialogWidth,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				if art.Table == "majors" {
					buildMajorsTable(c, s)
					return
				}
				if s.Portal.DetailLoading {
					md3e.LinearWavyProgress(c.Key("portal-art-loading"), -1)
				}
				if s.Portal.DetailError != "" {
					md3e.TextWith(c, s.Portal.DetailError, md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.Error,
					})
				}
				if s.Portal.DetailStale && !s.Portal.DetailLoading {
					md3e.TextWith(c, s.T("desktop.portal.cachedArtHint"), md3e.TextOptions{
						Role:  tokens.LabelSmall,
						Color: cs.OnSurfaceVariant,
					})
				}
				if art.Content != "" && !(len(art.Images) > 0 && strings.HasPrefix(art.Content, "[图片")) {
					md3e.TextWith(c, art.Content, md3e.TextOptions{
						Role:  tokens.BodyMedium,
						Color: cs.OnSurface,
					})
				}
				for idx, imgURL := range art.Images {
					s.EnsurePortalImage(imgURL)
					if bmp := s.Portal.ArticleImages[imgURL]; bmp != nil {
						bw, bh := bmp.Size()
						if bw > 0 && bh > 0 {
							maxW := dialogWidth - 56
							h := maxW * float32(bh) / float32(bw)
							ui.Image(c.Key(fmt.Sprintf("portal-detail-img-%d", idx)), bmp).
								Size(maxW, h).
								Radius(10)
						}
					} else if s.Portal.ImageLoading[imgURL] {
						md3e.TextWith(c, s.T("desktop.portal.imgLoading"), md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cs.OnSurfaceVariant,
						})
					} else if errMsg := s.Portal.ImageErrors[imgURL]; errMsg != "" {
						md3e.TextWith(c, s.T("desktop.portal.imgErr", "err", errMsg), md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cs.Error,
						})
					}
				}
				for i, attachment := range art.Attachments {
					attCopy := attachment
					if md3e.Button(c.Key(fmt.Sprintf("portal-detail-attachment-%d", i)), attCopy.Name, md3e.ButtonOptions{
						Variant:     md3e.ButtonTonal,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.Download.Draw,
					}).Clicked() {
						s.OpenExternal(attCopy.Href)
					}
				}

			})
		},
		Dismiss: &md3e.DialogAction{
			Label: s.T("desktop.portal.openBrowser"),
			OnClick: func() {
				s.OpenExternal(s.Portal.ActiveURL)
			},
		},
		Confirm: &md3e.DialogAction{
			Label: s.T("desktop.common.close"),
		},
	})
}

func buildNoticesCalendarView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	pageContainer(c, &s.NoticesScroll, func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
			md3e.TextWith(c, s.T("desktop.notices.title"), md3e.TextOptions{
				Role:       tokens.HeadlineMedium,
				Emphasized: true,
				Color:      cs.OnBackground,
			})
			theme.GlassSegmentedTabs(c.Key("notices-cal-tabs"), []md3e.TabItem{
				{Key: "notices", Label: s.T("desktop.notices.tabNotices"), Icon: symbols.Notifications.Draw},
				{Key: "calendar", Label: s.T("desktop.notices.tabCalendar"), Icon: symbols.CalendarToday.Draw},
			}, md3e.PillTabsOptions{
				Selected: &s.Portal.NoticesSubTab,
				Label:    s.T("desktop.notices.switchLabel"),
			})
		})

		md3e.AnimatedContent(c.Key("notices-cal-content"), s.Portal.NoticesSubTab, func() {
			if s.Portal.NoticesSubTab == 0 {
				buildNoticesTab(c, s, cs)
			} else {
				buildCalendarTab(c, s, cs)
			}
		}, md3e.TransitionOptions{Mode: md3e.TransitionFadeThrough})
	})
}

func buildNoticesTab(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	opts := query.Options{Query: s.Portal.NoticeQuery}
	if s.Portal.NoticeWeek > 0 {
		w := s.Portal.NoticeWeek
		opts.Week = &w
	}
	data := s.Query.Notices(opts)

	ui.Column(c).FillWidth().Gap(12).Children(func() {
		ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Wrap().Children(func() {
			nf := theme.TextInput(c, "notices-search", &s.Portal.NoticeQuery, theme.TextInputOptions{
				Placeholder: s.T("desktop.notices.searchPh"),
				LeadingIcon: symbols.Search.Draw,
			})
			nf.Grow(1).MinWidth(220)

			teachingWeeks := academic.TeachingWeeks(s.Clock.Today)
			if s.Portal.NoticeWeek < 0 || s.Portal.NoticeWeek > teachingWeeks {
				s.Portal.NoticeWeek = 0
			}
			weekChoices := make([]md3e.SelectChoice[int], 0, teachingWeeks+1)
			weekChoices = append(weekChoices, md3e.SelectChoice[int]{Value: 0, Label: s.T("desktop.notices.allWeeks")})
			for w := 1; w <= teachingWeeks; w++ {
				weekChoices = append(weekChoices, md3e.SelectChoice[int]{Value: w, Label: s.T("desktop.dash.weekNum", "n", fmt.Sprintf("%d", w))})
			}
			md3e.Select(c.Key("notice-week-select"), &s.Portal.NoticeWeek, weekChoices, md3e.SelectOptions[int]{
				Label:   s.T("desktop.room.week"),
				Variant: md3e.TextFieldOutlined,
				OnChanged: func(week int) {
					s.Portal.NoticeWeekError = ""
					if week > 0 {
						if _, cached := s.Snapshot.NoticeWeeks()[strconv.Itoa(week)]; !cached {
							s.FetchNoticesWeek(week)
						}
					}
				},
			}).MinWidth(150)

			if s.Portal.NoticeWeek > 0 {
				if md3e.Button(c.Key("notice-week-refresh"), s.T("desktop.notices.refreshWeek"), md3e.ButtonOptions{
					Variant:     md3e.ButtonTonal,
					Size:        tokens.SizeXS,
					LeadingIcon: symbols.Refresh.Draw,
					Disabled:    s.Portal.NoticeWeekBusy,
				}).Clicked() {
					s.Portal.NoticeWeekError = ""
					s.FetchNoticesWeek(s.Portal.NoticeWeek)
				}
			}
		})

		if s.Portal.NoticeWeekBusy {
			md3e.LinearWavyProgress(c.Key("notice-week-loading"), -1, md3e.ProgressOptions{Label: s.T("desktop.notices.loadingWeek")})
		}
		if s.Portal.NoticeWeekError != "" {
			theme.FeedbackBanner(c, "notice-week-error", theme.StatusDanger, s.T("desktop.notices.weekErr"), s.Portal.NoticeWeekError)
		}

		if len(data.Notices) == 0 {
			theme.TonalSurfaceCard(c.Key("notices-empty"), func() {
				emptyHint(c, cs, s.T("desktop.notices.empty"))
			})
			return
		}

		for i, item := range data.Notices {
			nCopy := item
			theme.TonalSurfaceCard(c.Key(fmt.Sprintf("notice-card-%d", i)), func() {
				ui.Column(c).FillWidth().Gap(4).Children(func() {
					md3e.TextWith(c, nonEmptyText(nCopy.Title, s.T("desktop.dash.noticeDefault")), md3e.TextOptions{
						Role:       tokens.TitleSmall,
						Emphasized: true,
					})
					if strings.TrimSpace(nCopy.Content) != "" {
						md3e.TextWith(c, nCopy.Content, md3e.TextOptions{
							Role:     tokens.BodySmall,
							Color:    cs.OnSurfaceVariant,
							MaxLines: 3,
						})
					}
				})
			}, theme.TonalSurfaceCardOptions{
				Padding: 14,
				Radius:  theme.RadiusLargeIncreased,
				Label:   nCopy.Title,
				OnClick: func() {
					picked := nCopy
					s.Portal.SelectedNotice = &picked
					s.Portal.NoticeOpen = true
				},
			})
		}
	})
}

func buildNoticeDetailDialog(c *ui.Context, s *app.State) {
	if s.Portal.SelectedNotice == nil {
		return
	}
	n := *s.Portal.SelectedNotice
	theme.AlertDialog(c.Key("notice-detail-dialog"), &s.Portal.NoticeOpen, md3e.AlertDialogOptions{
		Headline:       nonEmptyText(n.Title, s.T("desktop.dash.noticeDefault")),
		SupportingText: n.Content,
		DismissOnScrim: true,
		Width:          500,
		Confirm:        &md3e.DialogAction{Label: s.T("desktop.common.gotIt")},
	})
}

func buildCalendarTab(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	cal, err := academic.LoadCalendar()
	curSem, hasSem := academic.SemesterOn(s.Clock.Today)
	curWeek, hasWeek := academic.TeachingWeekOn(s.Clock.Today)

	ui.Column(c).FillWidth().Gap(14).Children(func() {
		if err != nil {
			md3e.TextWith(c, s.T("desktop.cal.parseErr", "err", err.Error()), md3e.TextOptions{
				Role:  tokens.BodyMedium,
				Color: cs.Error,
			})
			return
		}

		theme.TonalSurfaceCard(c.Key("cal-meta-card"), func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
				ui.Column(c).Gap(3).Children(func() {
					md3e.TextWith(c, s.T("desktop.cal.titleFmt", "year", nonEmptyText(cal.AcademicYear, s.T("desktop.cal.thisYear"))), md3e.TextOptions{
						Role:       tokens.TitleMedium,
						Emphasized: true,
					})
					md3e.TextWith(c, s.T("desktop.cal.verifiedOn", "date", nonEmptyText(cal.VerifiedOn, s.T("desktop.cal.unknown"))), md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.OnSurfaceVariant,
					})
				})
				if cal.SourceURL != "" {
					if md3e.Button(c.Key("cal-open-src"), s.T("desktop.cal.openSource"), md3e.ButtonOptions{
						Variant:      md3e.ButtonTonal,
						Size:         tokens.SizeXS,
						TrailingIcon: symbols.OpenInNew.Draw,
					}).Clicked() {
						s.OpenExternal(cal.SourceURL)
					}
				}
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 16,
			Radius:  theme.RadiusBentoCard,
		})

		s.EnsureCalendarImages()
		if s.Portal.CalendarLoading || s.Portal.CalendarError != "" || (s.Portal.CalendarDetail != nil && len(s.Portal.CalendarDetail.Images) > 0) {
			theme.TonalSurfaceCard(c.Key("cal-image-card"), func() {
				ui.Column(c).FillWidth().Gap(10).Children(func() {
					md3e.TextWith(c, s.T("desktop.cal.imagesTitle"), md3e.TextOptions{
						Role:       tokens.TitleMedium,
						Emphasized: true,
					})
					if s.Portal.CalendarLoading {
						md3e.LinearWavyProgress(c.Key("cal-img-loading"), -1, md3e.ProgressOptions{Label: s.T("desktop.cal.imagesLoading")})
					}
					if s.Portal.CalendarError != "" {
						md3e.TextWith(c, s.T("desktop.cal.imagesErr", "err", s.Portal.CalendarError), md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cs.Error,
						})
					}
					if s.Portal.CalendarDetail != nil {
						for idx, imgURL := range s.Portal.CalendarDetail.Images {
							s.EnsurePortalImage(imgURL)
							if bmp := s.Portal.ArticleImages[imgURL]; bmp != nil {
								bw, bh := bmp.Size()
								if bw > 0 && bh > 0 {
									maxW := float32(760)
									h := maxW * float32(bh) / float32(bw)
									ui.Image(c.Key(fmt.Sprintf("cal-img-%d", idx)), bmp).
										Size(maxW, h).
										Radius(10)
								}
							} else if s.Portal.ImageLoading[imgURL] {
								md3e.LinearWavyProgress(c.Key(fmt.Sprintf("cal-img-prog-%d", idx)), -1)
							} else if errMsg := s.Portal.ImageErrors[imgURL]; errMsg != "" {
								md3e.TextWith(c, s.T("desktop.portal.imgErr", "err", errMsg), md3e.TextOptions{
									Role:  tokens.BodySmall,
									Color: cs.Error,
								})
							}
						}
					}
				})
			}, theme.TonalSurfaceCardOptions{
				Padding: 16,
				Radius:  theme.RadiusBentoCard,
			})
		}

		for i, sem := range cal.Semesters {
			isCurrent := hasSem && curSem.Label == sem.Label
			bg := cs.SurfaceContainer
			fg := cs.OnSurface
			if isCurrent {
				bg = cs.PrimaryContainer
				fg = cs.OnPrimaryContainer
			}
			theme.TonalSurfaceCard(c.Key(fmt.Sprintf("cal-sem-%d", i)), func() {
				ui.Column(c).FillWidth().Gap(8).Children(func() {
					ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
						md3e.TextWith(c, sem.Label, md3e.TextOptions{
							Role:       tokens.TitleMedium,
							Emphasized: true,
							Color:      fg,
						})
						pillText := s.T("desktop.cal.weeksTotal", "n", fmt.Sprintf("%d", sem.TeachingWeeks))
						if isCurrent && hasWeek {
							pillText = s.T("desktop.cal.weeksCurrent", "cur", fmt.Sprintf("%d", curWeek), "total", fmt.Sprintf("%d", sem.TeachingWeeks))
						}
						theme.MetricPill(c, pillText, theme.MetricPillOptions{
							ContainerColor: cs.Primary,
							ContentColor:   cs.OnPrimary,
							TabularNums:    true,
						})
					})
					md3e.TextWith(c, s.T("desktop.cal.datesFmt", "start", sem.StartDate, "teachEnd", sem.TeachingEndDate, "periodEnd", sem.PeriodEndDate), md3e.TextOptions{
						Role:        tokens.BodySmall,
						Color:       fg.Alpha(0.84),
						TabularNums: true,
					})
					if isCurrent && hasWeek && sem.TeachingWeeks > 0 {
						md3e.LinearWavyProgress(c.Key(fmt.Sprintf("cal-sem-prog-%d", i)), float64(curWeek)/float64(sem.TeachingWeeks), md3e.ProgressOptions{
							Label: s.T("desktop.cal.progressLabel"),
						})
					}
				})
			}, theme.TonalSurfaceCardOptions{
				ContainerColor: bg,
				ContentColor:   fg,
				Padding:        16,
				Radius:         theme.RadiusBentoCard,
			})
		}
	})
}
