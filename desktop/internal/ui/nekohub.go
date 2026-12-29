package ui

import (
	"fmt"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/core/oauth"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildNekoHubView(c *ui.Context, s *app.State) {
	cs := md3e.CurrentTheme(c).Colors

	guideArea := ui.Column(c.Key("nekohub-page-root")).Fill().MinWidth(0).MinHeight(0).Background(cs.Surface).Children(func() {
		// 主内容区（标题与刷新控件已上移至应用顶栏，此处直接全屏承载 WebView + 加载动画 + 页内验证卡片）
		ui.Box(c.Key("nekohub-stage")).Grow(1).FillWidth().MinHeight(0).Children(func() {
			if s.NekoHub.UnsupportedReason != "" {
				buildNekoHubFallbackCard(c, s, cs, "当前平台暂不支持内嵌页面", s.NekoHub.UnsupportedReason, true)
				return
			}

			if s.NekoHub.View != nil {
				ui.WebView(c.Key("nekohub-webview"), s.NekoHub.View).Fill()
			}

			if s.NekoHub.InitialLoading {
				buildNekoHubLoadingOverlay(c, cs)
			} else if s.NekoHub.LoadError != "" {
				buildNekoHubFallbackCard(c, s, cs, "无法打开 NekoHub", s.NekoHub.LoadError, false)
			}

			if s.NekoHub.Verifying || s.NekoHub.UnauthCardOpen || s.NekoHub.ConsentCardOpen || s.NekoHub.ErrorCardMessage != "" {
				buildNekoHubOAuthCardOverlay(c, s, cs)
			}

			if s.NekoHub.DownloadCard != nil {
				buildNekoHubDownloadCardOverlay(c, s, cs, s.NekoHub.DownloadCard)
			}
		})
	})
	guideAnchor(c, s, "community", guideArea)
}

func buildNekoHubLoadingOverlay(c *ui.Context, cs tokens.ColorScheme) {
	ui.Column(c.Key("nekohub-loading-overlay")).
		Absolute().
		Top(0).Left(0).Right(0).Bottom(0).
		Background(cs.Surface).
		Justify(ui.Center).
		AlignItems(ui.Center).
		Gap(16).
		Children(func() {
			md3e.LoadingIndicator(c.Key("nekohub-loading-indicator"), md3e.LoadingOptions{
				Style: md3e.LoadingContained,
				Size:  60,
				Label: "正在加载 NekoHub",
			})
			ui.Column(c).AlignItems(ui.Center).Gap(4).Children(func() {
				md3e.TextWith(c, "正在进入 NekoHub", md3e.TextOptions{
					Role:       tokens.TitleMedium,
					Emphasized: true,
					Color:      cs.OnSurface,
				})
				md3e.TextWith(c, "正在连接哈理工校园社区…", md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			})
			md3e.LinearWavyProgress(c.Key("nekohub-loading-bar"), -1, md3e.ProgressOptions{
				Width: 220,
				Label: "页面加载中",
			})
		})
}

func buildNekoHubFallbackCard(c *ui.Context, s *app.State, cs tokens.ColorScheme, title, msg string, openExternal bool) {
	ui.Box(c.Key("nekohub-fallback-wrap")).
		Absolute().
		Top(0).Left(0).Right(0).Bottom(0).
		Background(cs.Surface).
		Justify(ui.Center).
		AlignItems(ui.Center).
		Padding(24, 24, 24, 24).
		Children(func() {
			ui.Column(c).
				Width(380).
				Background(cs.SurfaceContainerLow).
				Radius(28).
				Padding(24, 24, 24, 24).
				AlignItems(ui.Center).
				Gap(12).
				Children(func() {
					ui.Box(c).Size(36, 36).Draw(func(p *ui.Painter, r ui.Rect) {
						symbols.Error.Draw(p, r, cs.Error)
					})
					md3e.TextWith(c, title, md3e.TextOptions{
						Role:       tokens.TitleMedium,
						Emphasized: true,
						Color:      cs.OnSurface,
					})
					md3e.TextWith(c, msg, md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.OnSurfaceVariant,
					})
					if openExternal {
						if md3e.Button(c.Key("nekohub-open-ext"), "在系统浏览器中打开", md3e.ButtonOptions{
							Variant: md3e.ButtonFilled,
						}).Clicked() {
							s.OpenInSystemBrowser(app.NekoHubURL)
						}
					} else {
						if md3e.Button(c.Key("nekohub-retry"), "重新加载", md3e.ButtonOptions{
							Variant: md3e.ButtonFilled,
						}).Clicked() {
							s.ReloadNekoHub()
						}
					}
				})
		})
}

func buildNekoHubOAuthCardOverlay(c *ui.Context, s *app.State, cs tokens.ColorScheme) {
	ui.Box(c.Key("nekohub-oauth-scrim")).
		Absolute().
		Top(0).Left(0).Right(0).Bottom(0).
		Background(cs.Scrim.Alpha(0.45)).
		Justify(ui.Center).
		AlignItems(ui.Center).
		Padding(20, 20, 20, 20).
		Children(func() {
			ui.Column(c.Key("nekohub-oauth-card")).
				Width(440).
				Background(cs.SurfaceContainerHigh).
				Radius(28).
				Padding(24, 24, 24, 24).
				Gap(14).
				Children(func() {
					switch {
					case s.NekoHub.Verifying:
						ui.Row(c).AlignItems(ui.Center).Gap(12).Children(func() {
							md3e.LoadingIndicator(c.Key("nekohub-verify-spinner"), md3e.LoadingOptions{
								Size:  32,
								Label: "正在核验",
							})
							md3e.TextWith(c, "正在核验学生身份", md3e.TextOptions{
								Role:       tokens.TitleMedium,
								Emphasized: true,
								Color:      cs.OnSurface,
							})
						})
						md3e.TextWith(c, "正在向教务系统实时校验登录状态与学籍信息，绝不读取本地离线缓存…", md3e.TextOptions{
							Role:  tokens.BodyMedium,
							Color: cs.OnSurfaceVariant,
						})
						ui.Row(c).FillWidth().Justify(ui.End).Children(func() {
							if md3e.Button(c.Key("nekohub-verify-cancel"), "取消", md3e.ButtonOptions{
								Variant: md3e.ButtonOutlined,
							}).Clicked() {
								s.DismissNekoHubOAuth()
							}
						})

					case s.NekoHub.UnauthCardOpen:
						ui.Row(c).AlignItems(ui.Center).Gap(12).Children(func() {
							ui.Box(c).Size(28, 28).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.Lock.Draw(p, r, cs.Error)
							})
							md3e.TextWith(c, "请先登录教务系统", md3e.TextOptions{
								Role:       tokens.TitleMedium,
								Emphasized: true,
								Color:      cs.OnSurface,
							})
						})
						md3e.TextWith(c, "收到学生身份认证请求，但当前未登录教务系统或会话已过期。", md3e.TextOptions{
							Role:  tokens.BodyMedium,
							Color: cs.OnSurface,
						})
						ui.Column(c).
							FillWidth().
							Background(cs.SurfaceContainerLow).
							Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
							Padding(12, 12, 12, 12).
							Gap(4).
							Children(func() {
								md3e.TextWith(c, "安全说明", md3e.TextOptions{
									Role:       tokens.LabelLarge,
									Emphasized: true,
									Color:      cs.Primary,
								})
								md3e.TextWith(c, "为确保学生身份真实性，身份认证仅支持在线实时核验，绝不读取本地离线缓存。请先完成一次有效登录后再继续授权。", md3e.TextOptions{
									Role:  tokens.BodySmall,
									Color: cs.OnSurfaceVariant,
								})
							})
						if s.NekoHub.VerifyError != "" {
							md3e.TextWith(c, "检测详情："+s.NekoHub.VerifyError, md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: cs.Error,
							})
						}
						ui.Row(c).FillWidth().Justify(ui.End).Gap(10).Children(func() {
							if md3e.Button(c.Key("nekohub-unauth-cancel"), "取消", md3e.ButtonOptions{
								Variant: md3e.ButtonOutlined,
							}).Clicked() {
								s.DismissNekoHubOAuth()
							}
							if md3e.Button(c.Key("nekohub-unauth-login"), "前往登录", md3e.ButtonOptions{
								Variant: md3e.ButtonFilled,
							}).Clicked() {
								s.GoToLoginForNekoHub()
							}
						})

					case s.NekoHub.ConsentCardOpen && s.NekoHub.PendingReq != nil && s.NekoHub.LiveIdentity != nil:
						req := s.NekoHub.PendingReq
						id := s.NekoHub.LiveIdentity
						targetHost := oauth.RedirectHost(req.RedirectURI)
						if targetHost == "" {
							targetHost = "当前页面"
						}
						ui.Row(c).AlignItems(ui.Center).Gap(12).Children(func() {
							ui.Box(c).Size(28, 28).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.Verified.Draw(p, r, cs.Primary)
							})
							md3e.TextWith(c, "授权提供哈理工学生身份", md3e.TextOptions{
								Role:       tokens.TitleMedium,
								Emphasized: true,
								Color:      cs.OnSurface,
							})
						})
						ui.Column(c).
							FillWidth().
							Background(cs.SurfaceContainerLow).
							Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
							Padding(14, 14, 14, 14).
							Gap(6).
							Children(func() {
								buildOAuthMetaRow(c, "请求应用", req.ClientID, cs)
								buildOAuthMetaRow(c, "回调来源", targetHost, cs)
							})
						ui.Column(c).
							FillWidth().
							Background(cs.PrimaryContainer.Alpha(0.35)).
							Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
							Padding(14, 14, 14, 14).
							Gap(6).
							Children(func() {
								md3e.TextWith(c, "将实时提供以下非敏感学籍信息：", md3e.TextOptions{
									Role:       tokens.LabelLarge,
									Emphasized: true,
									Color:      cs.OnSurface,
								})
								for _, scope := range req.Scopes {
									label, val := oauthScopePreview(scope, id)
									if val == "" {
										val = "（未获取到）"
									}
									buildOAuthMetaRow(c, label, val, cs)
								}
							})
						md3e.TextWith(c, "隐私保护：不会提供真实姓名、身份证号、手机号、邮箱、教务密码或会话 Cookie。", md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cs.OnSurfaceVariant,
						})
						if s.NekoHub.VerifyError != "" {
							md3e.TextWith(c, s.NekoHub.VerifyError, md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: cs.Error,
							})
						}
						ui.Row(c).FillWidth().Justify(ui.End).Gap(10).Children(func() {
							if md3e.Button(c.Key("nekohub-consent-deny"), "拒绝", md3e.ButtonOptions{
								Variant: md3e.ButtonOutlined,
							}).Clicked() {
								s.DismissNekoHubOAuth()
							}
							if md3e.Button(c.Key("nekohub-consent-approve"), "同意授权", md3e.ButtonOptions{
								Variant: md3e.ButtonFilled,
							}).Clicked() {
								s.ApproveNekoHubOAuth()
							}
						})

					case s.NekoHub.ErrorCardMessage != "":
						ui.Row(c).AlignItems(ui.Center).Gap(12).Children(func() {
							ui.Box(c).Size(28, 28).Draw(func(p *ui.Painter, r ui.Rect) {
								symbols.Error.Draw(p, r, cs.Error)
							})
							md3e.TextWith(c, "无法完成身份验证", md3e.TextOptions{
								Role:       tokens.TitleMedium,
								Emphasized: true,
								Color:      cs.OnSurface,
							})
						})
						md3e.TextWith(c, s.NekoHub.ErrorCardMessage, md3e.TextOptions{
							Role:  tokens.BodyMedium,
							Color: cs.OnSurfaceVariant,
						})
						ui.Row(c).FillWidth().Justify(ui.End).Children(func() {
							if md3e.Button(c.Key("nekohub-err-close"), "关闭", md3e.ButtonOptions{
								Variant: md3e.ButtonFilled,
							}).Clicked() {
								s.DismissNekoHubOAuth()
							}
						})
					}
				})
		})
}

func buildNekoHubDownloadCardOverlay(c *ui.Context, s *app.State, cs tokens.ColorScheme, task *app.NekoHubDownloadTask) {
	if task == nil {
		return
	}

	title := "正在下载到下载目录"
	badgeBg := cs.PrimaryContainer
	badgeFg := cs.OnPrimaryContainer
	badgeIcon := symbols.Download.Draw
	switch task.Status {
	case "done":
		title = "下载完成"
		badgeIcon = symbols.CheckCircle.Draw
	case "error":
		title = "下载失败"
		badgeBg = cs.ErrorContainer
		badgeFg = cs.OnErrorContainer
		badgeIcon = symbols.Error.Draw
	case "canceled":
		title = "已取消下载"
		badgeBg = cs.SurfaceContainerHighest
		badgeFg = cs.OnSurfaceVariant
		badgeIcon = symbols.Close.Draw
	}

	ui.Column(c.Key("nekohub-download-card")).
		Absolute().
		Right(16).
		Bottom(16).
		Width(340).
		Background(cs.SurfaceContainerHigh).
		Border(1, cs.OutlineVariant.Alpha(0.55)).
		Radius(20).
		Padding(14, 16, 14, 16).
		Gap(10).
		Children(func() {
			ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(10).Children(func() {
				ui.Box(c).
					Size(34, 34).
					Shrink(0).
					Radius(17).
					Background(badgeBg).
					Justify(ui.Center).
					AlignItems(ui.Center).
					Children(func() {
						ui.Box(c).Size(18, 18).Draw(func(p *ui.Painter, r ui.Rect) {
							badgeIcon(p, r, badgeFg)
						})
					})

				ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
					md3e.TextWith(c, title, md3e.TextOptions{
						Role:       tokens.LabelLarge,
						Emphasized: true,
						Color:      cs.OnSurface,
					})
					md3e.TextWith(c, task.FileName, md3e.TextOptions{
						Role:     tokens.BodySmall,
						Color:    cs.OnSurfaceVariant,
						MaxLines: 1,
					})
				})

				closeLabel := "关闭下载卡片"
				if task.Status == "downloading" {
					closeLabel = "取消下载"
				}
				if md3e.IconButton(c.Key("nekohub-dl-close"), closeLabel, symbols.Close.Draw, md3e.IconButtonOptions{
					Variant: md3e.IconButtonStandard,
					Size:    tokens.SizeXS,
				}).Clicked() {
					if task.Status == "downloading" {
						s.CancelNekoHubDownload()
					} else {
						s.DismissNekoHubDownloadCard()
					}
				}
			})

			switch task.Status {
			case "downloading":
				val := -1.0
				if task.Total > 0 {
					val = float64(task.Received) / float64(task.Total)
					if val < 0 {
						val = 0
					}
					if val > 1 {
						val = 1
					}
				}
				md3e.LinearProgress(c.Key("nekohub-dl-progress"), val, md3e.ProgressOptions{
					Label: "下载进度",
				})
			case "done":
				md3e.LinearProgress(c.Key("nekohub-dl-progress"), 1.0, md3e.ProgressOptions{
					Label: "下载完成",
				})
			}

			ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(8).Children(func() {
				detail := ""
				detailColor := cs.OnSurfaceVariant
				switch task.Status {
				case "downloading":
					if task.Total > 0 {
						pct := int(float64(task.Received) * 100 / float64(task.Total))
						detail = fmt.Sprintf("%s / %s · %d%%", formatDownloadBytes(task.Received), formatDownloadBytes(task.Total), pct)
					} else if task.Received > 0 {
						detail = fmt.Sprintf("已下载 %s", formatDownloadBytes(task.Received))
					} else {
						detail = "正在连接服务器…"
					}
				case "done":
					sizeText := formatDownloadBytes(task.Received)
					if task.Total > 0 {
						sizeText = formatDownloadBytes(task.Total)
					}
					if sizeText != "" {
						detail = sizeText + " · 已保存到下载目录"
					} else {
						detail = "已保存到下载目录"
					}
				case "error":
					detail = task.ErrMessage
					if detail == "" {
						detail = "下载过程中发生错误"
					}
					detailColor = cs.Error
				case "canceled":
					detail = "已取消"
				}

				ui.Box(c).Grow(1).MinWidth(0).Children(func() {
					md3e.TextWith(c, detail, md3e.TextOptions{
						Role:        tokens.BodySmall,
						Color:       detailColor,
						MaxLines:    2,
						TabularNums: true,
					})
				})
			})
		})
}

func formatDownloadBytes(n int64) string {
	if n <= 0 {
		return "0 B"
	}
	const (
		kb = 1024
		mb = 1024 * kb
		gb = 1024 * mb
	)
	switch {
	case n >= gb:
		return fmt.Sprintf("%.2f GB", float64(n)/float64(gb))
	case n >= mb:
		return fmt.Sprintf("%.1f MB", float64(n)/float64(mb))
	case n >= kb:
		return fmt.Sprintf("%.1f KB", float64(n)/float64(kb))
	default:
		return fmt.Sprintf("%d B", n)
	}
}
