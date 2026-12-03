//go:build windows

package main

import (
	"fmt"
	"math"
	"strings"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	apptheme "github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/Glassous/BetterHRBUST/desktop/internal/wininstall"
)

func buildView(s *State) func(c *ui.Context) {
	return func(c *ui.Context) {
		th := s.Theme
		if th == nil {
			th = md3e.DefaultTheme(c)
		}
		md3e.ThemeScope(c, th, func() {
			buildWindow(c, s, md3e.CurrentTheme(c))
		}).Fill()
	}
}

func buildWindow(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	ui.Column(c).Fill().Background(cs.Surface).Children(func() {
		buildTitleBar(c, s, th)
		ui.Row(c).Grow(1).FillWidth().MinHeight(0).Children(func() {
			buildHero(c, s, th)
			buildContent(c, s, th)
		})
	})
}

func buildTitleBar(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	md3e.WindowTitleBar(c, md3e.WindowTitleBarOptions{
		Height:     48,
		Background: cs.Surface,
		Divider:    true,
		Label:      "安装程序标题栏",
		Window:     s.Win,
		OnMinimize: func() {
			if s.Win != nil && !s.Win.IsDestroyed() {
				s.Win.Minimize()
			}
		},
		OnClose: func() {
			if s.Installing {
				return
			}
			if s.Win != nil && !s.Win.IsDestroyed() {
				s.Win.Close()
			}
		},
		Leading: func() ui.Element {
			return ui.Row(c).AlignItems(ui.Center).Gap(10).Padding(0, 6, 0, 10).Children(func() {
				if bmp := assets.AppLogoBitmap(); bmp != nil {
					md3e.Image(c.Key("titlebar-logo"), bmp, md3e.ImageOptions{
						Width:  26,
						Height: 26,
						Fit:    ui.Contain,
						Radius: 7,
						NoFade: true,
						Label:  "BetterHRBUST 图标",
					})
				}
				md3e.TextWith(c, "BetterHRBUST 安装程序", md3e.TextOptions{
					Role:       tokens.TitleMedium,
					Emphasized: true,
					Color:      cs.OnSurface,
					MaxLines:   1,
				})
			})
		},
		Trailing: func() ui.Element {
			return ui.Row(c).AlignItems(ui.Center).Gap(8).Padding(0, 10, 0, 4).Children(func() {
				chip(c, cs, displayVersion(), chipPrimary)
				chip(c, cs, "离线安装", chipNeutral)
			})
		},
	})
}

type chipTone int

const (
	chipNeutral chipTone = iota
	chipPrimary
)

func displayVersion() string {
	if version == "" || version == "dev" {
		return "开发预览"
	}
	return "v" + strings.TrimPrefix(version, "v")
}

func chip(c *ui.Context, cs tokens.ColorScheme, label string, tone chipTone) ui.Element {
	bg := cs.SurfaceContainerHigh
	fg := cs.OnSurfaceVariant
	if tone == chipPrimary {
		bg = cs.Primary
		fg = cs.OnPrimary
	}
	return ui.Box(c).
		Background(bg).
		Radius(999).
		Padding(5, 10, 5, 10).
		AlignItems(ui.Center).
		Children(func() {
			md3e.TextWith(c, label, md3e.TextOptions{
				Role:       tokens.LabelSmall,
				Emphasized: true,
				Color:      fg,
				MaxLines:   1,
			})
		})
}

func buildHero(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	ui.Column(c).
		Width(360).
		FillHeight().
		Background(cs.SurfaceContainerLow).
		Padding(28).
		Children(func() {
			ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(12).Children(func() {
				if bmp := assets.AppLogoBitmap(); bmp != nil {
					md3e.Image(c.Key("hero-logo"), bmp, md3e.ImageOptions{
						Width:  46,
						Height: 46,
						Fit:    ui.Contain,
						NoFade: true,
						Label:  "BetterHRBUST 图标",
					})
				}
				ui.Column(c).Grow(1).MinWidth(0).Children(func() {
					md3e.TextWith(c, "BetterHRBUST", md3e.TextOptions{
						Role:       tokens.TitleLarge,
						Emphasized: true,
						Color:      cs.OnSurface,
						MaxLines:   1,
					})
				})
			})

			ui.Box(c).Grow(1).FillWidth().Justify(ui.Center).AlignItems(ui.Center).Children(func() {
				buildMascotStage(c, cs)
			})

			ui.Column(c).FillWidth().Gap(4).Children(func() {
				md3e.TextWith(c, "哈尔滨理工大学教务在线", md3e.TextOptions{
					Role:       tokens.BodyMedium,
					Emphasized: true,
					Color:      cs.OnSurface,
				})
				md3e.TextWith(c, "课表 · 成绩 · 考试 · AI 学业助手", md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			})
		})
}

func buildMascotStage(c *ui.Context, cs tokens.ColorScheme) ui.Element {
	return ui.Box(c.Key("hero-stage")).Size(300, 300).Children(func() {
		ui.Box(c).Absolute().Left(8).Top(8).Size(284, 284).IgnoreInput(true).Draw(func(p *ui.Painter, r ui.Rect) {
			p.Fill(r, cs.PrimaryContainer, r.W*0.5)
			p.Stroke(ui.Rect{X: r.X + 12, Y: r.Y + 12, W: r.W - 24, H: r.H - 24}, cs.Primary.Alpha(0.25), (r.W-24)*0.5, 1)
		})
		ui.Box(c).Absolute().Left(16).Top(52).Size(18, 18).IgnoreInput(true).Draw(func(p *ui.Painter, r ui.Rect) {
			p.Fill(r, cs.Tertiary, 5)
		})
		ui.Box(c).Absolute().Left(254).Top(66).Size(28, 28).IgnoreInput(true).Draw(func(p *ui.Painter, r ui.Rect) {
			p.Stroke(r, cs.Primary.Alpha(0.5), r.W*0.5, 2)
		})
		ui.Box(c).Absolute().Left(44).Top(228).Size(12, 12).IgnoreInput(true).Draw(func(p *ui.Painter, r ui.Rect) {
			p.Fill(r, cs.Secondary, 6)
		})
		if bmp := assets.AppLogoBitmap(); bmp != nil {
			md3e.Image(c.Key("hero-mascot"), bmp, md3e.ImageOptions{
				Width:  248,
				Height: 248,
				Fit:    ui.Contain,
				NoFade: true,
				Label:  "BetterHRBUST 吉祥物",
			}).Absolute().Left(26).Top(26)
		}
	})
}

func buildContent(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	ui.Column(c).Grow(1).FillHeight().MinWidth(0).Background(cs.Surface).Children(func() {
		ui.Scroll(c.Key("setup-scroll")).Grow(1).FillWidth().TrackScroll(&s.Scroll).Children(func() {
			ui.Column(c).FillWidth().Padding(24, 40, 20, 40).Gap(14).Children(func() {
				buildStepIndicator(c, s, th)
				switch s.Page {
				case pageScope:
					buildScopePage(c, s, th)
				case pageComponents:
					buildComponentsPage(c, s, th)
				case pageInstalling:
					buildInstallingPage(c, s, th)
				case pageDone:
					buildDonePage(c, s, th)
				}
			})
		})
		buildFooter(c, s, th)
	})
}

func buildStepIndicator(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	labels := []string{"安装范围", "安装选项", "安装完成"}
	current := int(s.Page)
	if current > 2 {
		current = 2
	}
	ui.Row(c.Key("step-indicator")).FillWidth().AlignItems(ui.Center).Children(func() {
		for i, label := range labels {
			i, label := i, label
			if i > 0 {
				line := cs.OutlineVariant
				if i <= current {
					line = cs.Primary.Alpha(0.6)
				}
				ui.Box(c).Grow(1).Height(2).Margin(0, 10, 0, 10).Background(line)
			}
			ui.Row(c).Shrink(0).AlignItems(ui.Center).Gap(8).Children(func() {
				circle := ui.Box(c).Size(26, 26).Radius(999).Justify(ui.Center).AlignItems(ui.Center)
				switch {
				case i < current:
					circle = circle.Background(cs.Primary)
				case i == current:
					circle = circle.Background(cs.Primary)
				default:
					circle = circle.Background(cs.SurfaceContainerHighest)
				}
				circle.Children(func() {
					if i < current {
						ui.Box(c).Size(13, 13).Draw(func(p *ui.Painter, r ui.Rect) {
							p.StrokePolyline([][2]float32{
								{r.X, r.Y + r.H*0.55},
								{r.X + r.W*0.4, r.Y + r.H},
								{r.X + r.W, r.Y + r.H*0.12},
							}, 2, cs.OnPrimary)
						})
						return
					}
					color := cs.OnPrimary
					if i > current {
						color = cs.OnSurfaceVariant
					}
					md3e.TextWith(c, fmt.Sprintf("%d", i+1), md3e.TextOptions{
						Role:       tokens.LabelMedium,
						Emphasized: true,
						Color:      color,
					})
				})
				md3e.TextWith(c, label, md3e.TextOptions{
					Role:       tokens.LabelMedium,
					Emphasized: i == current,
					Color:      cs.OnSurfaceVariant,
				})
			})
		}
	})
}

func pageHeader(c *ui.Context, cs tokens.ColorScheme, title, subtitle string) ui.Element {
	return ui.Column(c).FillWidth().Gap(6).Children(func() {
		md3e.TextWith(c, title, md3e.TextOptions{
			Role:       tokens.HeadlineMedium,
			Emphasized: true,
			Color:      cs.OnSurface,
		})
		md3e.TextWith(c, subtitle, md3e.TextOptions{
			Role:  tokens.BodyMedium,
			Color: cs.OnSurfaceVariant,
		})
	})
}

func buildScopePage(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	pageHeader(c, cs, "选择安装范围", "安装器已获得管理员授权。升级安装会沿用原有位置并覆盖旧版本，个人登录数据不受影响。")

	if s.Existing != nil {
		title := fmt.Sprintf("检测到已安装的 BetterHRBUST %s", versionOrDash(s.Existing.Version))
		apptheme.FeedbackBanner(c, "existing-banner", apptheme.StatusInfo, title, "继续安装会覆盖升级当前版本，并保留本地登录状态与缓存。")
	}
	if s.Legacy != nil {
		apptheme.FeedbackBanner(c, "legacy-banner", apptheme.StatusWarning, "检测到旧版 Tauri 安装", "安装时会自动卸载旧版（"+s.Legacy.Dir+"），登录数据会保留。")
	}

	ui.Row(c).FillWidth().AlignItems(ui.Stretch).Gap(14).Children(func() {
		scopeCard(c, s, th, wininstall.ScopeUser, "仅为我安装", "安装到当前用户目录，不写入 Program Files 或系统 PATH。").Grow(1)
		scopeCard(c, s, th, wininstall.ScopeAll, "为所有用户安装", "安装到 Program Files，并配置系统级快捷方式与 PATH。").Grow(1)
	})

	buildDirCard(c, s, th)

	if s.ErrText != "" {
		apptheme.FeedbackBanner(c, "scope-error", apptheme.StatusDanger, "无法继续", s.ErrText)
	}
}

func versionOrDash(v string) string {
	if strings.TrimSpace(v) == "" {
		return ""
	}
	return "v" + strings.TrimPrefix(v, "v")
}

func scopeCard(c *ui.Context, s *State, th *md3e.Theme, scope wininstall.Scope, title, desc string) ui.Element {
	cs := th.Colors
	selected := s.Scope.Normalize() == scope
	bg := cs.SurfaceContainerLow
	fg := cs.OnSurface
	if selected {
		bg = cs.PrimaryContainer
		fg = cs.OnPrimaryContainer
	}
	badge := ""
	if s.Existing != nil && s.Existing.Scope.Normalize() == scope {
		badge = "当前安装"
	} else if s.Existing == nil && scope == wininstall.ScopeUser {
		badge = "推荐"
	}
	icon := symbols.Person.Draw
	if scope == wininstall.ScopeAll {
		icon = symbols.Group.Draw
	}

	return md3e.Card(c.Key("scope-"+string(scope)), func() {
		ui.Column(c).Gap(10).Children(func() {
			ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(10).Children(func() {
				apptheme.OrganicIconBadge(c, icon, apptheme.OrganicIconBadgeOptions{
					Shape:          apptheme.OrganicSoftBurst,
					Size:           40,
					ContainerColor: fg.Alpha(0.12),
					IconColor:      fg,
					Label:          title,
				})
				ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
					md3e.TextWith(c, title, md3e.TextOptions{
						Role:       tokens.TitleMedium,
						Emphasized: true,
						Color:      fg,
						MaxLines:   1,
					})
					md3e.TextWith(c, desc, md3e.TextOptions{
						Role:     tokens.BodySmall,
						Color:    fg.Alpha(0.78),
						MaxLines: 2,
					})
				})
				selectionDot(c, cs, selected)
			})
			if badge != "" {
				ui.Box(c).Radius(999).Background(fg.Alpha(0.10)).Padding(4, 10, 4, 10).AlignSelf(ui.Start).Children(func() {
					md3e.TextWith(c, badge, md3e.TextOptions{
						Role:       tokens.LabelSmall,
						Emphasized: true,
						Color:      fg,
					})
				})
			}
			md3e.TextWith(c, s.dirForScope(scope), md3e.TextOptions{
				Role:     tokens.LabelSmall,
				Color:    fg.Alpha(0.72),
				Mono:     true,
				MaxLines: 2,
				Truncate: md3e.TruncateMiddle,
			})
		})
	}, md3e.CardOptions{
		Variant:        md3e.CardFilled,
		ContainerColor: bg,
		ContentColor:   fg,
		Padding:        18,
		Radius:         24,
		Hairline:       selected,
		HairlineColor:  cs.Primary.Alpha(0.45),
		PressedScale:   0.985,
		OnClick: func() {
			s.setScope(scope)
		},
		Label: title,
	})
}

func selectionDot(c *ui.Context, cs tokens.ColorScheme, selected bool) ui.Element {
	border := cs.Outline
	if selected {
		border = cs.Primary
	}
	dot := ui.Box(c).Size(22, 22).Radius(999).Border(2, border).Justify(ui.Center).AlignItems(ui.Center)
	dot.Children(func() {
		if selected {
			ui.Box(c).Size(10, 10).Radius(999).Background(cs.Primary)
		}
	})
	return dot
}

func buildDirCard(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	md3e.Card(c.Key("dir-card"), func() {
		ui.Column(c).Gap(10).Children(func() {
			ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(10).Children(func() {
				md3e.TextWith(c, "安装位置", md3e.TextOptions{
					Role:       tokens.LabelLarge,
					Emphasized: true,
					Color:      cs.OnSurface,
				})
				ui.Box(c).Grow(1)
				if md3e.Button(c.Key("browse-dir"), "浏览…", md3e.ButtonOptions{
					Variant:     md3e.ButtonText,
					Size:        tokens.SizeXS,
					LeadingIcon: symbols.FolderOpen.Draw,
					Label:       "浏览安装位置",
				}).Clicked() {
					s.chooseDir()
				}
			})
			apptheme.TextInput(c, "install-dir-"+string(s.Scope), &s.Dir, apptheme.TextInputOptions{
				Placeholder: wininstall.DefaultDir(s.Scope),
				LeadingIcon: symbols.Folder.Draw,
				OnChanged: func(string) {
					s.DirEdited = true
					s.ErrText = ""
				},
			})
			md3e.TextWith(c, "安装目录会写入桌面应用、命令行工具与卸载程序；如需升级，请保持原有目录。", md3e.TextOptions{
				Role:  tokens.BodySmall,
				Color: cs.OnSurfaceVariant,
			})
		})
	}, md3e.CardOptions{
		Variant:        md3e.CardFilled,
		ContainerColor: cs.SurfaceContainerLow,
		Padding:        18,
		Radius:         24,
	})
}

func buildComponentsPage(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	pageHeader(c, cs, "选择要安装的内容", "桌面应用为必装项；命令行工具与终端界面可按需勾选，安装后仍可重新运行安装程序调整。")

	sectionLabel(c, cs, "应用组件")
	ui.Column(c).FillWidth().Gap(10).Children(func() {
		componentRow(c, s, th, "component-desktop", symbols.DesktopWindows.Draw, "BetterHRBUST 桌面应用", "图形界面主程序，包含课表、成绩、考试与 AI 助手。", true, nil)
		componentRow(c, s, th, "component-cli", symbols.Terminal.Draw, "命令行工具", "BetterHRBUSTCLI.exe，支持文本表格、--json 输出与 sync。", s.ComponentsCLI, func() {
			s.ComponentsCLI = !s.ComponentsCLI
			normalizeAddPath(s)
		})
		componentRow(c, s, th, "component-tui", symbols.Keyboard.Draw, "终端界面", "BetterHRBUSTTUI.exe，全屏交互式终端界面，同样支持所有命令。", s.ComponentsTUI, func() {
			s.ComponentsTUI = !s.ComponentsTUI
			normalizeAddPath(s)
		})
	})

	sectionLabel(c, cs, "其他选项")
	pathEnabled := s.ComponentsCLI || s.ComponentsTUI
	ui.Column(c).FillWidth().Gap(10).Children(func() {
		componentRowWithDisabled(c, s, th, "option-path", symbols.Terminal.Draw, "将命令工具添加到 PATH", "安装后可在任意终端直接输入 BetterHRBUSTCLI 或 BetterHRBUSTTUI。", s.AddPath && pathEnabled, !pathEnabled, func() {
			s.AddPath = !s.AddPath
		})
		componentRow(c, s, th, "option-desktop", symbols.Window.Draw, "创建桌面快捷方式", "在桌面放置 BetterHRBUST 图标，方便日常打开。", s.DesktopShortcut, func() {
			s.DesktopShortcut = !s.DesktopShortcut
		})
	})

	if s.ErrText != "" {
		apptheme.FeedbackBanner(c, "components-error", apptheme.StatusDanger, "无法开始安装", s.ErrText)
	}

	md3e.TextWith(c, "开始安装时会自动关闭正在运行的 BetterHRBUST 与命令行工具。", md3e.TextOptions{
		Role:  tokens.LabelSmall,
		Color: cs.OnSurfaceVariant,
	})
}

func normalizeAddPath(s *State) {
	if !s.ComponentsCLI && !s.ComponentsTUI {
		s.AddPath = false
	}
}

func sectionLabel(c *ui.Context, cs tokens.ColorScheme, label string) ui.Element {
	return md3e.TextWith(c, label, md3e.TextOptions{
		Role:       tokens.LabelMedium,
		Emphasized: true,
		Color:      cs.OnSurfaceVariant,
	})
}

func componentRow(c *ui.Context, s *State, th *md3e.Theme, key string, icon md3e.IconDraw, title, desc string, checked bool, onToggle func()) ui.Element {
	return componentRowWithDisabled(c, s, th, key, icon, title, desc, checked, false, onToggle)
}

func componentRowWithDisabled(c *ui.Context, s *State, th *md3e.Theme, key string, icon md3e.IconDraw, title, desc string, checked, disabled bool, onToggle func()) ui.Element {
	cs := th.Colors
	required := onToggle == nil && !disabled
	bg := cs.SurfaceContainerLow
	if checked && !disabled {
		bg = cs.SurfaceContainerHigh
	}
	fg := cs.OnSurface
	if disabled {
		fg = cs.OnSurfaceVariant.Alpha(0.7)
	}
	return md3e.Card(c.Key(key), func() {
		ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(14).Children(func() {
			checkMark(c, cs, checked, disabled)
			apptheme.OrganicIconBadge(c, icon, apptheme.OrganicIconBadgeOptions{
				Shape:          apptheme.OrganicCookie9Sided,
				Size:           36,
				ContainerColor: cs.PrimaryContainer,
				IconColor:      cs.OnPrimaryContainer,
				Label:          title,
			})
			ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
				md3e.TextWith(c, title, md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
					Color:      fg,
					MaxLines:   1,
				})
				md3e.TextWith(c, desc, md3e.TextOptions{
					Role:     tokens.BodySmall,
					Color:    fg.Alpha(0.75),
					MaxLines: 2,
				})
			})
			if required {
				ui.Box(c).Radius(999).Background(cs.Primary.Alpha(0.10)).Padding(4, 10, 4, 10).Children(func() {
					md3e.TextWith(c, "必装", md3e.TextOptions{
						Role:       tokens.LabelSmall,
						Emphasized: true,
						Color:      cs.Primary,
					})
				})
			}
		})
	}, md3e.CardOptions{
		Variant:        md3e.CardFilled,
		ContainerColor: bg,
		ContentColor:   fg,
		Padding:        10,
		Radius:         18,
		Hairline:       checked && !disabled,
		HairlineColor:  cs.Primary.Alpha(0.28),
		Disabled:       disabled,
		PressedScale:   0.99,
		OnClick: func() {
			if onToggle != nil && !disabled {
				onToggle()
			}
		},
		Label: title,
	})
}

func checkMark(c *ui.Context, cs tokens.ColorScheme, checked, disabled bool) ui.Element {
	bg := cs.Primary
	border := ui.Color{}
	fg := cs.OnPrimary
	if !checked {
		bg = cs.Surface
		border = cs.Outline
	}
	if disabled {
		bg = cs.SurfaceContainerHighest
		border = cs.OutlineVariant
	}
	box := ui.Box(c).Size(22, 22).Radius(6).Justify(ui.Center).AlignItems(ui.Center).Background(bg)
	if !checked {
		box = box.Border(2, border)
	}
	box.Children(func() {
		if !checked || disabled {
			return
		}
		ui.Box(c).Size(12, 12).Draw(func(p *ui.Painter, r ui.Rect) {
			p.StrokePolyline([][2]float32{
				{r.X, r.Y + r.H*0.55},
				{r.X + r.W*0.4, r.Y + r.H},
				{r.X + r.W, r.Y + r.H*0.15},
			}, 2, fg)
		})
	})
	return box
}

func buildInstallingPage(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	title := "正在安装 BetterHRBUST"
	if s.ErrText != "" {
		title = "安装未完成"
	}
	pageHeader(c, cs, title, s.Status)

	md3e.Card(c.Key("install-progress"), func() {
		ui.Column(c).Gap(16).Children(func() {
			md3e.LinearWavyProgress(c, s.Progress, md3e.ProgressOptions{
				Label:     "安装进度",
				Thickness: 6,
				TrackGap:  5,
			})
			ui.Row(c).FillWidth().AlignItems(ui.Center).Children(func() {
				md3e.TextWith(c, s.Status, md3e.TextOptions{
					Role:  tokens.LabelMedium,
					Color: cs.OnSurfaceVariant,
				})
				ui.Box(c).Grow(1)
				md3e.TextWith(c, fmt.Sprintf("%d%%", int(math.Round(s.Progress*100))), md3e.TextOptions{
					Role:        tokens.LabelMedium,
					Emphasized:  true,
					TabularNums: true,
					Color:       cs.Primary,
				})
			})
			ui.Box(c).FillWidth().Height(1).Background(cs.OutlineVariant.Alpha(0.5))
			ui.Column(c).Gap(2).Children(func() {
				for _, step := range s.Steps {
					stepRow(c, cs, step)
				}
			})
		})
	}, md3e.CardOptions{
		Variant:        md3e.CardFilled,
		ContainerColor: cs.SurfaceContainerLow,
		Padding:        20,
		Radius:         24,
	})

	if s.ErrText != "" {
		apptheme.FeedbackBanner(c, "install-error", apptheme.StatusDanger, "安装过程中出现问题", s.ErrText)
	}
}

func stepRow(c *ui.Context, cs tokens.ColorScheme, step installStep) ui.Element {
	color := cs.OnSurfaceVariant
	switch step.Status {
	case stepActive:
		color = cs.Primary
	case stepDone:
		color = cs.OnSurface
	case stepFailed:
		color = cs.Error
	}
	return ui.Row(c).FillWidth().AlignItems(ui.Center).Gap(10).Padding(4, 0, 4, 0).Children(func() {
		stepIcon(c, cs, step.Status)
		md3e.TextWith(c, step.Title, md3e.TextOptions{
			Role:       tokens.BodyMedium,
			Emphasized: step.Status == stepActive,
			Color:      color,
		})
	})
}

func stepIcon(c *ui.Context, cs tokens.ColorScheme, status stepStatus) ui.Element {
	icon := ui.Box(c).Size(18, 18).Radius(999).Background(cs.SurfaceContainerHighest).Justify(ui.Center).AlignItems(ui.Center)
	switch status {
	case stepActive:
		icon = icon.Background(cs.Primary.Alpha(0.16))
	case stepDone:
		icon = icon.Background(cs.Primary)
	case stepFailed:
		icon = icon.Background(cs.ErrorContainer)
	}
	icon.Children(func() {
		switch status {
		case stepDone:
			ui.Box(c).Size(9, 9).Draw(func(p *ui.Painter, r ui.Rect) {
				p.StrokePolyline([][2]float32{
					{r.X, r.Y + r.H*0.55},
					{r.X + r.W*0.4, r.Y + r.H},
					{r.X + r.W, r.Y + r.H*0.12},
				}, 1.8, cs.OnPrimary)
			})
		case stepActive:
			ui.Box(c).Size(8, 8).Radius(999).Background(cs.Primary)
		case stepFailed:
			ui.Box(c).Size(8, 8).Radius(999).Background(cs.Error)
		}
	})
	return icon
}

func buildDonePage(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	ui.Column(c).FillWidth().AlignItems(ui.Center).Padding(6, 0, 6, 0).Gap(14).Children(func() {
		apptheme.OrganicIconBadge(c, symbols.TaskAlt.Draw, apptheme.OrganicIconBadgeOptions{
			Shape:          apptheme.OrganicSoftBurst,
			Size:           92,
			IconSize:       46,
			ContainerColor: cs.PrimaryContainer,
			IconColor:      cs.Primary,
			Label:          "安装完成",
		})
		md3e.TextWith(c, "安装完成", md3e.TextOptions{
			Role:       tokens.HeadlineMedium,
			Emphasized: true,
			Color:      cs.OnSurface,
		})
		md3e.TextWith(c, "BetterHRBUST 已成功安装到", md3e.TextOptions{
			Role:  tokens.BodyMedium,
			Color: cs.OnSurfaceVariant,
		})
		ui.Box(c).MaxWidth(520).Background(cs.SurfaceContainerHigh).Radius(14).Padding(10, 14, 10, 14).Children(func() {
			md3e.TextWith(c, s.Dir, md3e.TextOptions{
				Role:     tokens.LabelSmall,
				Color:    cs.OnSurfaceVariant,
				Mono:     true,
				MaxLines: 2,
				Truncate: md3e.TruncateMiddle,
			})
		})
		if s.WarnText != "" {
			apptheme.FeedbackBanner(c, "install-warning", apptheme.StatusWarning, "部分可选配置未完成", s.WarnText)
		}
		md3e.Checkbox(c, &s.LaunchAfter, md3e.CheckboxOptions{
			Label: "立即启动 BetterHRBUST",
		})
	})
}

func buildFooter(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	ui.Column(c).FillWidth().Children(func() {
		ui.Box(c).FillWidth().Height(1).Background(cs.OutlineVariant.Alpha(0.5))
		ui.Row(c).FillWidth().Padding(14, 40, 18, 40).AlignItems(ui.Center).Gap(10).Children(func() {
			hint := s.diskText()
			if s.Page == pageInstalling {
				hint = s.Status
			}
			if s.Page == pageDone {
				hint = "安装包不会收集任何个人数据"
			}
			md3e.TextWith(c, hint, md3e.TextOptions{
				Role:     tokens.LabelSmall,
				Color:    cs.OnSurfaceVariant,
				MaxLines: 1,
			})
			ui.Box(c).Grow(1)

			secondary := ""
			switch s.Page {
			case pageScope:
				secondary = "取消"
			case pageComponents:
				secondary = "上一步"
			case pageInstalling:
				if s.ErrText != "" {
					secondary = "返回选项"
				}
			}
			if secondary != "" {
				if md3e.Button(c.Key("footer-secondary"), secondary, md3e.ButtonOptions{
					Variant: md3e.ButtonText,
					Size:    tokens.SizeS,
					Label:   secondary,
				}).Clicked() {
					switch s.Page {
					case pageScope:
						s.cancel()
					case pageComponents:
						s.back()
					case pageInstalling:
						s.Page = pageComponents
						s.ErrText = ""
						s.Installing = false
						s.Scroll.Y = 0
					}
				}
			}

			label := s.primaryLabel()
			primary := md3e.Button(c.Key("footer-primary"), label, md3e.ButtonOptions{
				Variant:      md3e.ButtonFilled,
				Size:         tokens.SizeS,
				TrailingIcon: symbols.ArrowForward.Draw,
				Disabled:     s.Installing,
				Label:        label,
			})
			if primary.Clicked() {
				if s.Page == pageInstalling {
					if s.ErrText != "" {
						s.retryInstall()
					}
					return
				}
				s.next()
			}
		})
	})
}
