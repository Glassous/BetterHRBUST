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
				md3e.TextWith(c, "教务门户", md3e.TextOptions{
					Role:       tokens.HeadlineMedium,
					Emphasized: true,
					Color:      cs.OnBackground,
				})
				md3e.TextWith(c, "教务处公开栏目直连（无需登录，文章可弹窗阅读或跳转浏览器）", md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			})

			ui.Row(c).Gap(8).Children(func() {
				if md3e.Button(c.Key("portal-refresh-btn"), "刷新栏目", md3e.ButtonOptions{
					Variant:     md3e.ButtonTonal,
					Size:        tokens.SizeXS,
					LeadingIcon: symbols.Refresh.Draw,
					Disabled:    s.Portal.Loading || s.Portal.Section != 0,
				}).Clicked() {
					s.LoadPortalColumn(s.Portal.ColumnIdx, s.Portal.Page)
				}
				if md3e.Button(c.Key("portal-open-home"), "系统浏览器打开", md3e.ButtonOptions{
					Variant:      md3e.ButtonText,
					Size:         tokens.SizeXS,
					TrailingIcon: symbols.OpenInNew.Draw,
				}).Clicked() {
					s.OpenExternal(campus.HomepageBaseFromAcademic(s.Config.EffectiveAcademicBase()))
				}
			})
		})

		sectionTabs := []md3e.TabItem{
			{Key: "news", Label: "栏目", Icon: symbols.Article.Draw},
			{Key: "organization", Label: "机构与制度", Icon: symbols.AccountCircle.Draw},
			{Key: "documents", Label: "常用文档", Icon: symbols.Description.Draw},
			{Key: "search", Label: "站内搜索", Icon: symbols.Search.Draw},
		}
		// 窄窗口下四个带图标的分段会撑出页面宽度导致末项被裁切：隐藏图标，把宽度让给文字。
		if md3e.WindowSizeClassOf(c) == md3e.WindowCompact {
			for i := range sectionTabs {
				sectionTabs[i].Icon = nil
			}
		}
		theme.GlassSegmentedTabs(c.Key("portal-sections"), sectionTabs, md3e.PillTabsOptions{
			Selected: &s.Portal.Section,
			Label:    "门户功能",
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
		theme.SectionHeader(c, "教务原站功能", "完整教务源站及选课、等级考试报名、重修与改密，统一在内置浏览器打开并同步登录态")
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
						md3e.TitleText(c, "进入教务源站", md3e.TextOptions{
							Role:       tokens.TitleSmall,
							Emphasized: true,
							Color:      cs.OnSurface,
						})
						theme.MetricPill(c, "内置浏览器", theme.MetricPillOptions{
							ContainerColor: cs.PrimaryContainer,
							ContentColor:   cs.OnPrimaryContainer,
							Radius:         theme.RadiusBentoTag,
						})
					})
					md3e.BodyText(c, "完整进入哈尔滨理工大学教务在线原站；应用内已登录时自动带入会话 Cookie，无需重复登录", md3e.TextOptions{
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
			Label:   "进入教务源站",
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
								theme.MetricPill(c, "教务原站", theme.MetricPillOptions{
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
			Label:           "教务原站功能入口",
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
						md3e.TitleText(c, "教务处处长信箱", md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
						md3e.BodyText(c, "对教学工作有建议或意见可直接来信 · 处长信箱 · "+campus.PortalMailbox, md3e.TextOptions{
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
			md3e.TitleText(c, "机构与制度", md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
			md3e.BodyText(c, "教务处组织架构、岗位职责、办事流程与管理制度（点击阅读详情）", md3e.TextOptions{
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
			md3e.TitleText(c, "常用资料与文档", md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
			md3e.BodyText(c, "校历、作息时间表与教学工作要点（点击直接阅读正文或下载附件）", md3e.TextOptions{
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
					md3e.TitleText(c, "资料下载", md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
					md3e.LabelText(c, "按用途分区，附件与正文直接跳转教务处官网", md3e.TextOptions{
						Role:  tokens.LabelSmall,
						Color: cs.OnSurfaceVariant,
					})
				})
				if s.Portal.Downloads.Busy || s.Portal.Downloads.Error != "" {
					loadStatus(c, "portal-downloads-status", "正在加载资料下载", &s.Portal.Downloads)
				}
			})
			if s.Portal.Downloads.Ready {
				groups := s.Portal.Downloads.Value
				if len(groups) == 0 {
					emptyHint(c, cs, "资料下载栏目暂无可用条目")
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
						Label:           "资料下载分组",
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
		md3e.LinearWavyProgress(c.Key("portal-loading"), -1, md3e.ProgressOptions{Label: "正在加载门户栏目"})
	}

	if s.Portal.Stale && !s.Portal.Loading {
		theme.FeedbackBanner(c, "portal-stale", theme.StatusWarning, "离线缓存", "当前展示的是上次成功加载的栏目内容，点击「刷新栏目」即可更新。")
	}

	if s.Portal.Error != "" {
		theme.TonalSurfaceCard(c.Key("portal-err-card"), func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Children(func() {
				md3e.TextWith(c, "加载失败："+s.Portal.Error, md3e.TextOptions{
					Role:  tokens.BodyMedium,
					Color: cs.OnErrorContainer,
				})
				if md3e.Button(c.Key("portal-retry-btn"), "重试", md3e.ButtonOptions{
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
			emptyHint(c, cs, "点击「刷新栏目」拉取教务处最新通知与新闻")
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
					if md3e.IconButton(c.Key(fmt.Sprintf("portal-art-ext-%d", i)), "浏览器打开文章", symbols.OpenInNew.Draw, md3e.IconButtonOptions{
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
			if md3e.Button(c.Key("portal-prev-page"), "上一页", md3e.ButtonOptions{
				Variant:  md3e.ButtonOutlined,
				Size:     tokens.SizeXS,
				Disabled: s.Portal.Page <= 1 || s.Portal.Loading,
			}).Clicked() {
				s.LoadPortalColumn(s.Portal.ColumnIdx, s.Portal.Page-1)
			}
			md3e.TextWith(c, fmt.Sprintf("第 %d 页", s.Portal.Page), md3e.TextOptions{
				Role:        tokens.LabelMedium,
				TabularNums: true,
			})
			if md3e.Button(c.Key("portal-next-page"), "下一页", md3e.ButtonOptions{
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
			md3e.TitleText(c, "门户站内搜索", md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true})
			ui.Row(c).FillWidth().Wrap().Gap(10).AlignItems(ui.Center).Children(func() {
				theme.TextInput(c, "portal-keyword", &s.Portal.Keyword, theme.TextInputOptions{
					Placeholder: "输入公告关键词，如 选课、缓考、四六级…",
					LeadingIcon: symbols.Search.Draw,
					Disabled:    s.Portal.Search.Busy,
					OnSubmitted: func(string) { s.SearchPortal() },
				}).Grow(1).MinWidth(240)
				if md3e.Button(c.Key("portal-search"), "搜索门户", md3e.ButtonOptions{
					Variant:     md3e.ButtonFilled,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.Search.Draw,
					Disabled:    s.Portal.Search.Busy,
				}).Clicked() {
					s.SearchPortal()
				}
			})
			loadStatus(c, "portal-search-progress", "正在检索教务处门户", &s.Portal.Search)
			if s.Portal.Search.Ready && len(s.Portal.Search.Value) == 0 {
				emptyHint(c, cs, "未找到匹配的门户文章，试试更短的关键词")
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
		Headline:       nonEmptyText(art.Title, "门户文章详情"),
		DismissOnScrim: true,
		Width:          dialogWidth,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				if art.Table == "majors" {
					buildMajorsTable(c)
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
					md3e.TextWith(c, "离线缓存内容，联网后重新打开可更新", md3e.TextOptions{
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
						md3e.TextWith(c, "正在加载图片…", md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cs.OnSurfaceVariant,
						})
					} else if errMsg := s.Portal.ImageErrors[imgURL]; errMsg != "" {
						md3e.TextWith(c, "图片加载失败："+errMsg, md3e.TextOptions{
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
			Label: "浏览器打开",
			OnClick: func() {
				s.OpenExternal(s.Portal.ActiveURL)
			},
		},
		Confirm: &md3e.DialogAction{
			Label: "关闭",
		},
	})
}

func buildNoticesCalendarView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	pageContainer(c, &s.NoticesScroll, func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
			md3e.TextWith(c, "教学公告与校历", md3e.TextOptions{
				Role:       tokens.HeadlineMedium,
				Emphasized: true,
				Color:      cs.OnBackground,
			})
			theme.GlassSegmentedTabs(c.Key("notices-cal-tabs"), []md3e.TabItem{
				{Key: "notices", Label: "教学公告", Icon: symbols.Notifications.Draw},
				{Key: "calendar", Label: "学校校历", Icon: symbols.CalendarToday.Draw},
			}, md3e.PillTabsOptions{
				Selected: &s.Portal.NoticesSubTab,
				Label:    "公告与校历切换",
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
				Placeholder: "搜索公告标题或正文…",
				LeadingIcon: symbols.Search.Draw,
			})
			nf.Grow(1).MinWidth(220)

			teachingWeeks := academic.TeachingWeeks(s.Clock.Today)
			if s.Portal.NoticeWeek < 0 || s.Portal.NoticeWeek > teachingWeeks {
				s.Portal.NoticeWeek = 0
			}
			weekChoices := make([]md3e.SelectChoice[int], 0, teachingWeeks+1)
			weekChoices = append(weekChoices, md3e.SelectChoice[int]{Value: 0, Label: "全部周次"})
			for w := 1; w <= teachingWeeks; w++ {
				weekChoices = append(weekChoices, md3e.SelectChoice[int]{Value: w, Label: fmt.Sprintf("第 %d 周", w)})
			}
			md3e.Select(c.Key("notice-week-select"), &s.Portal.NoticeWeek, weekChoices, md3e.SelectOptions[int]{
				Label:   "教学周",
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
				if md3e.Button(c.Key("notice-week-refresh"), "刷新本周", md3e.ButtonOptions{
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
			md3e.LinearWavyProgress(c.Key("notice-week-loading"), -1, md3e.ProgressOptions{Label: "正在拉取本周教学公告"})
		}
		if s.Portal.NoticeWeekError != "" {
			theme.FeedbackBanner(c, "notice-week-error", theme.StatusDanger, "本周公告加载失败", s.Portal.NoticeWeekError)
		}

		if len(data.Notices) == 0 {
			theme.TonalSurfaceCard(c.Key("notices-empty"), func() {
				emptyHint(c, cs, "暂无教学公告缓存")
			})
			return
		}

		for i, item := range data.Notices {
			nCopy := item
			theme.TonalSurfaceCard(c.Key(fmt.Sprintf("notice-card-%d", i)), func() {
				ui.Column(c).FillWidth().Gap(4).Children(func() {
					md3e.TextWith(c, nonEmptyText(nCopy.Title, "教学公告"), md3e.TextOptions{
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
		Headline:       nonEmptyText(n.Title, "教学公告"),
		SupportingText: n.Content,
		DismissOnScrim: true,
		Width:          500,
		Confirm:        &md3e.DialogAction{Label: "知道了"},
	})
}

func buildCalendarTab(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	cal, err := academic.LoadCalendar()
	curSem, hasSem := academic.SemesterOn(s.Clock.Today)
	curWeek, hasWeek := academic.TeachingWeekOn(s.Clock.Today)

	ui.Column(c).FillWidth().Gap(14).Children(func() {
		if err != nil {
			md3e.TextWith(c, "校历数据解析失败："+err.Error(), md3e.TextOptions{
				Role:  tokens.BodyMedium,
				Color: cs.Error,
			})
			return
		}

		theme.TonalSurfaceCard(c.Key("cal-meta-card"), func() {
			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
				ui.Column(c).Gap(3).Children(func() {
					md3e.TextWith(c, "哈尔滨理工大学校历 · "+nonEmptyText(cal.AcademicYear, "本学年"), md3e.TextOptions{
						Role:       tokens.TitleMedium,
						Emphasized: true,
					})
					md3e.TextWith(c, "核对日期："+nonEmptyText(cal.VerifiedOn, "未知"), md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.OnSurfaceVariant,
					})
				})
				if cal.SourceURL != "" {
					if md3e.Button(c.Key("cal-open-src"), "查看官方校历来源", md3e.ButtonOptions{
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
					md3e.TextWith(c, "官方校历图览", md3e.TextOptions{
						Role:       tokens.TitleMedium,
						Emphasized: true,
					})
					if s.Portal.CalendarLoading {
						md3e.LinearWavyProgress(c.Key("cal-img-loading"), -1, md3e.ProgressOptions{Label: "正在加载官方校历图片"})
					}
					if s.Portal.CalendarError != "" {
						md3e.TextWith(c, "校历图片加载失败："+s.Portal.CalendarError, md3e.TextOptions{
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
								md3e.TextWith(c, "图片加载失败："+errMsg, md3e.TextOptions{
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
						pillText := fmt.Sprintf("共 %d 教学周", sem.TeachingWeeks)
						if isCurrent && hasWeek {
							pillText = fmt.Sprintf("当前第 %d / %d 周", curWeek, sem.TeachingWeeks)
						}
						theme.MetricPill(c, pillText, theme.MetricPillOptions{
							ContainerColor: cs.Primary,
							ContentColor:   cs.OnPrimary,
							TabularNums:    true,
						})
					})
					md3e.TextWith(c, fmt.Sprintf("开学日期：%s · 教学结束：%s · 学期结束：%s", sem.StartDate, sem.TeachingEndDate, sem.PeriodEndDate), md3e.TextOptions{
						Role:        tokens.BodySmall,
						Color:       fg.Alpha(0.84),
						TabularNums: true,
					})
					if isCurrent && hasWeek && sem.TeachingWeeks > 0 {
						md3e.LinearWavyProgress(c.Key(fmt.Sprintf("cal-sem-prog-%d", i)), float64(curWeek)/float64(sem.TeachingWeeks), md3e.ProgressOptions{
							Label: "当前学期进度",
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
