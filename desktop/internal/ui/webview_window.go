package ui

import (
	"fmt"
	"math"
	"strings"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/core/atrust"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/browser"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

// BuildWebViewWindowView 构建内置多标签浏览器的完整原生 UI（标签栏、可编辑地址栏、
// 书签快捷栏、页内查找条、缩放/打印/开发者工具、错误恢复条与下载管理条）。
func BuildWebViewWindowView(s *app.State) func(c *ui.Context) {
	return func(c *ui.Context) {
		md3e.AnimatedThemeScope(c, s.CurrentTheme(), func() {
			th := md3e.CurrentTheme(c)
			cs := th.Colors
			tabs := s.Browser.Tabs()
			activeTab, hasTab := s.Browser.ActiveTab()
			browserView := s.Browser.View()
			browserURL := s.Browser.CurrentURL()
			downloads := s.Browser.RecentDownloads()

			ui.Column(c.Key("webview-window-root")).Fill().MinWidth(0).MinHeight(0).Background(cs.Surface).Children(func() {
				// 1. 顶部多标签栏
				ui.Row(c.Key("webview-tab-strip")).
					FillWidth().
					Shrink(0).
					Padding(6, 10, 4, 10).
					Gap(6).
					AlignItems(ui.Center).
					Wrap().
					Background(cs.SurfaceContainer).
					Children(func() {
						for _, tab := range tabs {
							t := tab
							tabBg := cs.SurfaceContainerLow
							tabText := cs.OnSurfaceVariant
							borderCol := cs.OutlineVariant
							if t.Active {
								tabBg = cs.Surface
								tabText = cs.OnSurface
								borderCol = cs.Primary
							}
							row := ui.Row(c.Key(fmt.Sprintf("webview-tab-pill-%d", t.ID))).
								Height(32).
								Padding(0, 6, 0, 10).
								Gap(6).
								AlignItems(ui.Center).
								Background(tabBg).
								Border(1, borderCol).
								Radius(theme.ScaledRadius(c, theme.RadiusMedium)).
								Children(func() {
									// 加载态或站点小图标
									icon := symbols.Public.Draw
									iconColor := tabText
									if t.Loading {
										icon = symbols.HourglassEmpty.Draw
										iconColor = cs.Primary
									} else if strings.HasPrefix(strings.ToLower(t.URL), "https://") {
										icon = symbols.Lock.Draw
										if t.Active {
											iconColor = cs.Primary
										}
									} else if atrust.IsATrustHost(browser.URLHost(t.URL)) {
										icon = symbols.Shield.Draw
										iconColor = cs.Primary
									}
									ui.Box(c).Size(14, 14).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
										icon(p, r, iconColor)
									})

									titleBtn := ui.Box(c.Key(fmt.Sprintf("webview-tab-select-%d", t.ID))).
										Padding(2, 2, 2, 2).
										Children(func() {
											md3e.TextWith(c, browser.ShortTabTitle(t.Title, t.URL), md3e.TextOptions{
												Role:       tokens.LabelMedium,
												Emphasized: t.Active,
												Color:      tabText,
												MaxLines:   1,
											})
										})
									if titleBtn.Clicked() {
										s.Browser.SwitchTab(t.ID)
									}

									// 音频播放中时展示静音切换按钮
									if t.Audible || t.Muted {
										volIcon := symbols.VolumeUp.Draw
										volTip := "静音此标签页"
										if t.Muted {
											volIcon = symbols.VolumeOff.Draw
											volTip = "取消静音"
										}
										if md3e.IconButton(c.Key(fmt.Sprintf("webview-tab-mute-%d", t.ID)), volTip, volIcon, md3e.IconButtonOptions{
											Variant: md3e.IconButtonStandard,
											Size:    tokens.SizeXS,
										}).Clicked() {
											s.Browser.ToggleMute(t.ID)
										}
									}

									if md3e.IconButton(c.Key(fmt.Sprintf("webview-tab-close-%d", t.ID)), "关闭标签页", symbols.Close.Draw, md3e.IconButtonOptions{
										Variant: md3e.IconButtonStandard,
										Size:    tokens.SizeXS,
									}).Clicked() {
										s.Browser.CloseTab(t.ID)
									}
								})
							if row.Clicked() && !t.Active {
								s.Browser.SwitchTab(t.ID)
							}
						}

						if md3e.IconButton(c.Key("webview-new-tab"), "新建标签页", symbols.Add.Draw, md3e.IconButtonOptions{
							Variant: md3e.IconButtonTonal,
							Size:    tokens.SizeXS,
						}).Clicked() {
							_ = s.Browser.NewTab("", "")
						}
					})

				// 2. 主导航与可编辑地址栏
				ui.Row(c.Key("webview-window-toolbar")).
					FillWidth().
					Shrink(0).
					Padding(6, 12, 6, 12).
					Gap(6).
					AlignItems(ui.Center).
					Background(cs.SurfaceContainerLow).
					Children(func() {
						if md3e.IconButton(c.Key("webview-back"), "后退", symbols.ArrowBack.Draw, md3e.IconButtonOptions{
							Variant:  md3e.IconButtonStandard,
							Size:     tokens.SizeXS,
							Disabled: !hasTab || !activeTab.CanGoBack,
						}).Clicked() {
							s.Browser.GoBack()
						}
						if md3e.IconButton(c.Key("webview-forward"), "前进", symbols.ArrowForward.Draw, md3e.IconButtonOptions{
							Variant:  md3e.IconButtonStandard,
							Size:     tokens.SizeXS,
							Disabled: !hasTab || !activeTab.CanGoForward,
						}).Clicked() {
							s.Browser.GoForward()
						}
						if hasTab && activeTab.Loading {
							if md3e.IconButton(c.Key("webview-stop"), "停止加载", symbols.Close.Draw, md3e.IconButtonOptions{
								Variant: md3e.IconButtonStandard,
								Size:    tokens.SizeXS,
							}).Clicked() {
								s.Browser.Stop()
							}
						} else {
							if md3e.IconButton(c.Key("webview-reload"), "刷新页面", symbols.Refresh.Draw, md3e.IconButtonOptions{
								Variant:  md3e.IconButtonStandard,
								Size:     tokens.SizeXS,
								Disabled: !hasTab,
							}).Clicked() {
								s.Browser.Reload()
							}
						}
						if md3e.IconButton(c.Key("webview-home"), "学校官网首页", symbols.Home.Draw, md3e.IconButtonOptions{
							Variant: md3e.IconButtonStandard,
							Size:    tokens.SizeXS,
						}).Clicked() {
							s.Browser.GoHome()
						}

						// 可编辑地址栏
						addrIcon := symbols.Public.Draw
						if atrust.IsATrustHost(browser.URLHost(browserURL)) {
							addrIcon = symbols.Shield.Draw
						} else if strings.HasPrefix(strings.ToLower(browserURL), "https://") {
							addrIcon = symbols.Lock.Draw
						} else if strings.HasPrefix(strings.ToLower(browserURL), "http://") {
							addrIcon = symbols.LockOpen.Draw
						}
						addrInput := theme.TextInput(c, "webview-address-input", s.Browser.AddressInputPtr(), theme.TextInputOptions{
							Placeholder:   "输入网址（例如 ehall.hrbust.edu.cn）并回车访问",
							LeadingIcon:   addrIcon,
							TrailingIcon:  symbols.ContentCopy.Draw,
							TrailingLabel: "复制网址",
							Height:        36,
							OnTrailing: func() {
								s.Browser.CopyCurrentURL()
							},
							OnSubmitted: func(val string) {
								s.Browser.NavigateAddressBar(val)
							},
						})
						addrInput.Grow(1).MinWidth(180)

						// 在 aTrust 或统一身份认证页面时，提供醒目的「同步 aTrust」按钮
						if s.Browser.IsATrustAuthPage() {
							if md3e.Button(c.Key("webview-sync-atrust"), "同步 aTrust", md3e.ButtonOptions{
								Variant:     md3e.ButtonTonal,
								Size:        tokens.SizeXS,
								LeadingIcon: symbols.Sync.Draw,
							}).Clicked() {
								s.SyncATrustFromBrowser()
							}
						}

						// 页内查找开关
						findVariant := md3e.IconButtonStandard
						if s.Browser.FindOpen() {
							findVariant = md3e.IconButtonTonal
						}
						if md3e.IconButton(c.Key("webview-find-toggle"), "页内查找", symbols.Search.Draw, md3e.IconButtonOptions{
							Variant:  findVariant,
							Size:     tokens.SizeXS,
							Disabled: !hasTab,
						}).Clicked() {
							s.Browser.ToggleFind()
						}

						// 缩放控制（- / 100% / +）
						if md3e.IconButton(c.Key("webview-zoom-out"), "缩小页面", symbols.ZoomOut.Draw, md3e.IconButtonOptions{
							Variant:  md3e.IconButtonStandard,
							Size:     tokens.SizeXS,
							Disabled: !hasTab,
						}).Clicked() {
							s.Browser.ZoomOut()
						}
						zoomPct := 100
						if hasTab && activeTab.ZoomFactor > 0 {
							zoomPct = int(math.Round(activeTab.ZoomFactor * 100))
						}
						if md3e.Button(c.Key("webview-zoom-reset"), fmt.Sprintf("%d%%", zoomPct), md3e.ButtonOptions{
							Variant:  md3e.ButtonText,
							Size:     tokens.SizeXS,
							Disabled: !hasTab,
						}).Clicked() {
							s.Browser.ResetZoom()
						}
						if md3e.IconButton(c.Key("webview-zoom-in"), "放大页面", symbols.ZoomIn.Draw, md3e.IconButtonOptions{
							Variant:  md3e.IconButtonStandard,
							Size:     tokens.SizeXS,
							Disabled: !hasTab,
						}).Clicked() {
							s.Browser.ZoomIn()
						}

						if md3e.IconButton(c.Key("webview-print"), "打印页面", symbols.Print.Draw, md3e.IconButtonOptions{
							Variant:  md3e.IconButtonStandard,
							Size:     tokens.SizeXS,
							Disabled: !hasTab,
						}).Clicked() {
							s.Browser.Print()
						}
						if md3e.IconButton(c.Key("webview-devtools"), "开发者工具", symbols.Code.Draw, md3e.IconButtonOptions{
							Variant:  md3e.IconButtonStandard,
							Size:     tokens.SizeXS,
							Disabled: !hasTab,
						}).Clicked() {
							s.Browser.ToggleDevTools()
						}
						if md3e.IconButton(c.Key("webview-open-default"), "在系统默认浏览器打开", symbols.OpenInNew.Draw, md3e.IconButtonOptions{
							Variant:  md3e.IconButtonTonal,
							Size:     tokens.SizeXS,
							Disabled: strings.TrimSpace(browserURL) == "",
						}).Clicked() {
							s.OpenInSystemBrowser(browserURL)
						}
					})

				// 3. 轻量加载进度指示条
				if hasTab && activeTab.Loading {
					ui.Box(c.Key("webview-loading-bar")).FillWidth().Height(2).Shrink(0).Background(cs.Primary)
				}

				// 4. 可展开的页内查找条
				if s.Browser.FindOpen() {
					activeIdx, totalMatches := s.Browser.FindStats()
					ui.Row(c.Key("webview-find-bar")).
						FillWidth().
						Shrink(0).
						Padding(6, 12, 6, 12).
						Gap(8).
						AlignItems(ui.Center).
						Background(cs.SurfaceContainer).
						Children(func() {
							findInput := theme.TextInput(c, "webview-find-input", s.Browser.FindQueryPtr(), theme.TextInputOptions{
								Placeholder: "在当前页面中查找文字…",
								LeadingIcon: symbols.Search.Draw,
								Height:      34,
								OnChanged: func(_ string) {
									s.Browser.FindInPage(false, false)
								},
								OnSubmitted: func(_ string) {
									s.Browser.FindInPage(true, false)
								},
							})
							findInput.Width(280)

							statsLabel := "0 / 0"
							if totalMatches > 0 {
								statsLabel = fmt.Sprintf("%d / %d", activeIdx, totalMatches)
							}
							md3e.TextWith(c, statsLabel, md3e.TextOptions{
								Role:  tokens.LabelMedium,
								Color: cs.OnSurfaceVariant,
							})

							if md3e.IconButton(c.Key("webview-find-prev"), "上一个匹配项", symbols.ExpandLess.Draw, md3e.IconButtonOptions{
								Variant: md3e.IconButtonStandard,
								Size:    tokens.SizeXS,
							}).Clicked() {
								s.Browser.FindInPage(true, true)
							}
							if md3e.IconButton(c.Key("webview-find-next"), "下一个匹配项", symbols.ExpandMore.Draw, md3e.IconButtonOptions{
								Variant: md3e.IconButtonStandard,
								Size:    tokens.SizeXS,
							}).Clicked() {
								s.Browser.FindInPage(true, false)
							}
							md3e.Checkbox(c.Key("webview-find-case"), s.Browser.FindCaseSensitivePtr(), md3e.CheckboxOptions{
								Label: "区分大小写",
							})
							ui.Box(c).Grow(1)
							if md3e.IconButton(c.Key("webview-find-close"), "关闭查找", symbols.Close.Draw, md3e.IconButtonOptions{
								Variant: md3e.IconButtonStandard,
								Size:    tokens.SizeXS,
							}).Clicked() {
								s.Browser.CloseFind()
							}
						})
				}

				// 5. 校内站点书签快捷切换栏
				ui.Row(c.Key("webview-site-switcher")).
					FillWidth().
					Shrink(0).
					Padding(4, 12, 6, 12).
					Gap(6).
					AlignItems(ui.Center).
					Wrap().
					Background(cs.SurfaceContainerLow).
					Children(func() {
						for _, site := range app.CampusWebSites {
							siteCopy := site
							active := strings.Contains(strings.ToLower(browserURL), strings.TrimPrefix(strings.TrimSuffix(siteCopy.URL, "/"), "https://"))
							variant := md3e.ButtonText
							if active {
								variant = md3e.ButtonTonal
							}
							if md3e.Button(c.Key("webview-switch-"+siteCopy.ID), siteCopy.Name, md3e.ButtonOptions{
								Variant: variant,
								Size:    tokens.SizeXS,
							}).Clicked() {
								s.OpenCampusSite(siteCopy)
							}
						}
						academicVariant := md3e.ButtonText
						if s.Browser.IsAcademicURL() {
							academicVariant = md3e.ButtonTonal
						}
						if md3e.Button(c.Key("webview-switch-academic"), "教务源站", md3e.ButtonOptions{
							Variant: academicVariant,
							Size:    tokens.SizeXS,
						}).Clicked() {
							s.OpenAcademicSourceSite()
						}
						atrustVariant := md3e.ButtonText
						if s.Browser.IsATrustAuthPage() {
							atrustVariant = md3e.ButtonTonal
						}
						if md3e.Button(c.Key("webview-switch-atrust"), "校外 aTrust", md3e.ButtonOptions{
							Variant:     atrustVariant,
							Size:        tokens.SizeXS,
							LeadingIcon: symbols.VpnKey.Draw,
						}).Clicked() {
							_ = s.Browser.OpenATrustWorkspace()
						}
					})

				// 6. 页面加载失败恢复条
				if hasTab && activeTab.LoadError != "" {
					ui.Row(c.Key("webview-load-error")).
						FillWidth().
						Shrink(0).
						Padding(8, 14, 8, 14).
						Gap(10).
						AlignItems(ui.Center).
						Background(cs.ErrorContainer).
						Children(func() {
							ui.Box(c).Size(18, 18).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.Warning.Draw(p, r, cs.OnErrorContainer)
							})
							md3e.TextWith(c, activeTab.LoadError, md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: cs.OnErrorContainer,
							})
							ui.Box(c).Grow(1)
							if md3e.Button(c.Key("webview-error-retry"), "重新加载", md3e.ButtonOptions{
								Variant:     md3e.ButtonTonal,
								Size:        tokens.SizeXS,
								LeadingIcon: symbols.Refresh.Draw,
							}).Clicked() {
								s.Browser.Reload()
							}
							if s.Browser.IsAcademicURL() && !s.ATrust.Connected {
								if md3e.Button(c.Key("webview-error-atrust"), "前往 aTrust 认证", md3e.ButtonOptions{
									Variant:     md3e.ButtonFilled,
									Size:        tokens.SizeXS,
									LeadingIcon: symbols.VpnKey.Draw,
								}).Clicked() {
									_ = s.Browser.OpenATrustPortal()
								}
							}
						})
				}

				// 7. 活动标签页 WebView 渲染容器
				if browserView != nil && hasTab {
					ui.WebView(c.Key(fmt.Sprintf("webview-window-content-%d", activeTab.ID)), browserView).Grow(1)
				} else {
					ui.Box(c).Fill().Justify(ui.Center).AlignItems(ui.Center).Children(func() {
						md3e.TextWith(c, "页面已关闭", md3e.TextOptions{
							Role:  tokens.BodyMedium,
							Color: cs.OnSurfaceVariant,
						})
					})
				}

				// 8. 底部文件下载状态条
				if len(downloads) > 0 {
					latest := downloads[0]
					statusText := "正在下载：" + latest.Filename
					statusColor := cs.OnSurface
					if latest.Done && latest.Err != "" {
						statusText = "下载失败：" + latest.Filename + "（" + latest.Err + "）"
						statusColor = cs.Error
					} else if latest.Done {
						statusText = "已下载：" + latest.Filename
						statusColor = theme.SuccessColorsFor(th).Accent
					}
					ui.Row(c.Key("webview-download-bar")).
						FillWidth().
						Shrink(0).
						Padding(6, 14, 6, 14).
						Gap(8).
						AlignItems(ui.Center).
						Background(cs.SurfaceContainer).
						Children(func() {
							ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.Download.Draw(p, r, statusColor)
							})
							md3e.TextWith(c, statusText, md3e.TextOptions{
								Role:     tokens.LabelMedium,
								Color:    statusColor,
								MaxLines: 1,
							})
							ui.Box(c).Grow(1)
							if latest.Done && latest.Err == "" && latest.Path != "" {
								if md3e.Button(c.Key("webview-dl-reveal"), "打开所在目录", md3e.ButtonOptions{
									Variant:     md3e.ButtonTonal,
									Size:        tokens.SizeXS,
									LeadingIcon: symbols.FolderOpen.Draw,
								}).Clicked() {
									s.Browser.OpenDownloadFolder(latest.Path)
								}
							}
							if md3e.IconButton(c.Key("webview-dl-dismiss"), "隐藏下载栏", symbols.Close.Draw, md3e.IconButtonOptions{
								Variant: md3e.IconButtonStandard,
								Size:    tokens.SizeXS,
							}).Clicked() {
								s.Browser.DismissDownloads()
							}
						})
				}
			})
		}).Fill()
	}
}
