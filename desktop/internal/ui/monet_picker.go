package ui

import (
	"fmt"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func swatchCheckColor(bg ui.Color) ui.Color {
	if tokens.RelativeLuminance(bg) > 0.36 {
		return ui.Hex("#14181F")
	}
	return ui.Hex("#FFFFFF")
}

func colorSourceIndex(src theme.ColorSource) int {
	switch theme.NormalizeColorSource(string(src)) {
	case theme.ColorSourceMonet:
		return 1
	case theme.ColorSourceSystem:
		return 2
	default:
		return 0
	}
}

func colorSourceFromIndex(i int) theme.ColorSource {
	switch i {
	case 1:
		return theme.ColorSourceMonet
	case 2:
		return theme.ColorSourceSystem
	default:
		return theme.ColorSourceBrand
	}
}

func isPresetSelected(s *app.State, p theme.MonetPreset) bool {
	if p.Brand {
		return s.ColorSource == theme.ColorSourceBrand
	}
	return s.ColorSource == theme.ColorSourceMonet && s.SeedColor == p.Color
}

// buildMonetSwatchDot 渲染单个可点击的莫奈圆形色点，带选中环与勾选图标。
func buildMonetSwatchDot(c *ui.Context, key, label string, col ui.Color, selected bool, size float32, onClick func()) {
	cs := md3e.CurrentTheme(c).Colors
	dotSize := size - 6
	if dotSize < 16 {
		dotSize = size
	}
	borderW := float32(1)
	borderCol := cs.OutlineVariant.Alpha(0.65)
	bg := ui.Color{}
	if selected {
		borderW = 2
		borderCol = cs.Primary
		bg = cs.PrimaryContainer.Alpha(0.55)
	}
	el := ui.Box(c.Key(key)).
		Size(size, size).
		Radius(theme.RadiusPill).
		Background(bg).
		Border(borderW, borderCol).
		Justify(ui.Center).
		AlignItems(ui.Center).
		Shrink(0).
		Label(label).
		Children(func() {
			ui.Box(c).
				Size(dotSize, dotSize).
				Radius(theme.RadiusPill).
				Background(col).
				Justify(ui.Center).
				AlignItems(ui.Center).
				Draw(func(p *ui.Painter, r ui.Rect) {
					if !selected {
						return
					}
					iconSize := dotSize * 0.56
					insetX := (r.W - iconSize) * 0.5
					insetY := (r.H - iconSize) * 0.5
					symbols.Check.Draw(p, ui.Rect{
						X: r.X + insetX,
						Y: r.Y + insetY,
						W: iconSize,
						H: iconSize,
					}, swatchCheckColor(col))
				})
		})
	el = md3e.AttachRipple(c, el, md3e.StateLayerOptions{
		Color:  cs.Primary,
		Radius: theme.RadiusPill,
	})
	if el.Clicked() && onClick != nil {
		onClick()
	}
}

// buildMonetPopoverContent 渲染标题栏莫奈快捷取色浮层，支持在概览页即时预览色系切换。
func buildMonetPopoverContent(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	ui.Column(c).FillWidth().Padding(14, 16, 14, 16).Gap(12).Children(func() {
		// 标题行
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(8).Children(func() {
			ui.Row(c).Gap(6).AlignItems(ui.Center).Children(func() {
				ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
					symbols.Palette.Draw(p, r, cs.Primary)
				})
				md3e.TitleText(c, "莫奈动态取色", md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
					Color:      cs.OnSurface,
				})
			})
			if s.ColorSource != theme.ColorSourceBrand || s.ColorVariant != tokens.TonalSpot {
				if md3e.Button(c.Key("monet-pop-reset"), "恢复默认", md3e.ButtonOptions{
					Variant: md3e.ButtonText,
					Size:    tokens.SizeXS,
				}).Clicked() {
					s.ResetBrandTheme()
				}
			}
		})

		// 预设色点网格（4×2 紧凑排列）
		ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
			for _, p := range theme.MonetPresets {
				preset := p
				buildMonetSwatchDot(
					c,
					"monet-pop-preset-"+preset.ID,
					"切换色系 "+preset.Name,
					preset.Color,
					isPresetSelected(s, preset),
					32,
					func() {
						if preset.Brand {
							s.ResetBrandTheme()
						} else {
							s.SetSeedColor(preset.Color)
						}
					},
				)
			}
		})

		// 已从图片提取的色板候选
		if len(s.ExtractedPalette) > 0 {
			ui.Column(c).FillWidth().Gap(6).Children(func() {
				md3e.LabelText(c, "图片提取色板", md3e.TextOptions{
					Role:  tokens.LabelSmall,
					Color: cs.OnSurfaceVariant,
				})
				ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
					for i, col := range s.ExtractedPalette {
						picked := col
						buildMonetSwatchDot(
							c,
							fmt.Sprintf("monet-pop-img-%d", i),
							"应用提取色 "+theme.FormatHexColor(picked),
							picked,
							s.ColorSource == theme.ColorSourceMonet && s.SeedColor == picked,
							28,
							func() { s.SetSeedColor(picked) },
						)
					}
				})
			})
		}

		// 风格切换（精简 4 项）
		ui.Column(c).FillWidth().Gap(6).Children(func() {
			md3e.LabelText(c, "莫奈色彩风格", md3e.TextOptions{
				Role:  tokens.LabelSmall,
				Color: cs.OnSurfaceVariant,
			})
			ui.Row(c).FillWidth().Wrap().Gap(6).Children(func() {
				for _, opt := range theme.MonetVariants {
					opt := opt
					active := s.ColorSource != theme.ColorSourceBrand && s.ColorVariant == opt.Variant
					variant := md3e.ButtonOutlined
					if active {
						variant = md3e.ButtonTonal
					}
					if md3e.Button(c.Key("monet-pop-var-"+opt.Key), opt.Label, md3e.ButtonOptions{
						Variant: variant,
						Size:    tokens.SizeXS,
					}).Clicked() {
						s.SetColorVariant(opt.Variant)
					}
				}
			})
		})

		ui.Box(c).FillWidth().Height(1).Background(cs.OutlineVariant.Alpha(0.45))

		// 底部快捷操作：自定义取色 + 图片取色 + 跟随系统 / 外观设置
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
			seed := s.EffectiveSeedColor()
			md3e.ColorWell(c.Key("monet-pop-well"), &seed, md3e.ColorWellOptions{
				Label:   "自定义莫奈种子色",
				ShowHex: true,
				OnChanged: func(col ui.Color) {
					s.SetSeedColor(col)
				},
			})

			ui.Row(c).Gap(6).AlignItems(ui.Center).Children(func() {
				if md3e.Button(c.Key("monet-pop-img-btn"), "图片取色", md3e.ButtonOptions{
					Variant:     md3e.ButtonTonal,
					Size:        tokens.SizeXS,
					LeadingIcon: symbols.Photo.Draw,
				}).Clicked() {
					s.PickMonetImage()
				}
				sysVariant := md3e.ButtonOutlined
				if s.ColorSource == theme.ColorSourceSystem {
					sysVariant = md3e.ButtonTonal
				}
				if md3e.Button(c.Key("monet-pop-sys-btn"), "跟随系统", md3e.ButtonOptions{
					Variant: sysVariant,
					Size:    tokens.SizeXS,
				}).Clicked() {
					s.SetColorSource(theme.ColorSourceSystem)
				}
			})
		})

		ui.Row(c).FillWidth().Justify(ui.End).Children(func() {
			if md3e.Button(c.Key("monet-pop-more"), "更多外观与色板设置 →", md3e.ButtonOptions{
				Variant: md3e.ButtonText,
				Size:    tokens.SizeXS,
			}).Clicked() {
				s.ThemePopoverOpen = false
				s.Navigate("settings")
			}
		})
	})
}

// buildSettingsMonetSection 渲染设置页内完整的莫奈动态取色与语义协调预览区。
func buildSettingsMonetSection(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	ui.Column(c).FillWidth().Gap(12).Children(func() {
		ui.Box(c).FillWidth().Height(1).Background(cs.OutlineVariant.Alpha(0.45))

		// 配色来源切换
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
			ui.Column(c).Gap(2).Children(func() {
				md3e.TextWith(c, "莫奈动态取色（Material You HCT）", md3e.TextOptions{
					Role:       tokens.BodyMedium,
					Emphasized: true,
				})
				md3e.TextWith(c, "基于种子色或壁纸图片动态派生整套表面、容器与协调语义色", md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			})
			srcIdx := colorSourceIndex(s.ColorSource)
			md3e.SegmentedTabs(c.Key("settings-color-source"), []md3e.TabItem{
				{Key: "brand", Label: "品牌靛蓝"},
				{Key: "monet", Label: "莫奈取色", Icon: symbols.Palette.Draw},
				{Key: "system", Label: "跟随系统"},
			}, md3e.PillTabsOptions{
				Selected: &srcIdx,
				Label:    "配色来源切换",
				Changed: func(i int) {
					s.SetColorSource(colorSourceFromIndex(i))
				},
			})
		})

		if s.ColorSource == theme.ColorSourceSystem {
			msg := "已跟随系统桌面强调色 " + theme.FormatHexColor(s.SystemAccent) + " 实时生成莫奈色板。"
			if s.SystemAccent.A == 0 {
				msg = "当前桌面环境未提供系统强调色，已回退使用当前种子色 " + theme.FormatHexColor(s.EffectiveSeedColor()) + "。"
			}
			md3e.LabelText(c, msg, md3e.TextOptions{
				Role:        tokens.LabelSmall,
				Color:       cs.OnSurfaceVariant,
				TabularNums: true,
			})
		}

		// 精选莫奈色系预设卡片行
		ui.Column(c).FillWidth().Gap(8).Children(func() {
			md3e.LabelText(c, "精选色系预设", md3e.TextOptions{
				Role:       tokens.LabelLarge,
				Emphasized: true,
				Color:      cs.OnSurfaceVariant,
			})
			ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
				for _, p := range theme.MonetPresets {
					preset := p
					selected := isPresetSelected(s, preset)
					chipBg := cs.SurfaceContainerLow
					chipBorder := cs.OutlineVariant.Alpha(0.55)
					chipText := cs.OnSurface
					if selected {
						chipBg = cs.PrimaryContainer
						chipBorder = cs.Primary.Alpha(0.70)
						chipText = cs.OnPrimaryContainer
					}
					el := ui.Row(c.Key("settings-preset-"+preset.ID)).
						Background(chipBg).
						Border(1, chipBorder).
						Radius(theme.RadiusPill).
						Padding(6, 12, 6, 8).
						Gap(8).
						AlignItems(ui.Center).
						Shrink(0).
						Label("选择预设色系 " + preset.Name).
						Children(func() {
							ui.Box(c).
								Size(18, 18).
								Radius(theme.RadiusPill).
								Background(preset.Color).
								Draw(func(p *ui.Painter, r ui.Rect) {
									if !selected {
										return
									}
									symbols.Check.Draw(p, ui.Rect{
										X: r.X + 3,
										Y: r.Y + 3,
										W: 12,
										H: 12,
									}, swatchCheckColor(preset.Color))
								})
							md3e.LabelText(c, preset.Name, md3e.TextOptions{
								Role:       tokens.LabelMedium,
								Emphasized: selected,
								Color:      chipText,
							})
						})
					el = md3e.AttachRipple(c, el, md3e.StateLayerOptions{
						Color:  cs.Primary,
						Radius: theme.RadiusPill,
					})
					if el.Clicked() {
						if preset.Brand {
							s.ResetBrandTheme()
						} else {
							s.SetSeedColor(preset.Color)
						}
					}
				}
			})
		})

		// 自定义取色器 + 从图片提取莫奈色板
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
			ui.Row(c).Gap(10).AlignItems(ui.Center).Wrap().Children(func() {
				md3e.LabelText(c, "自定义种子色", md3e.TextOptions{
					Role:       tokens.LabelLarge,
					Emphasized: true,
					Color:      cs.OnSurfaceVariant,
				})
				seed := s.EffectiveSeedColor()
				md3e.ColorWell(c.Key("settings-monet-well"), &seed, md3e.ColorWellOptions{
					Label:   "选择自定义莫奈种子色",
					ShowHex: true,
					OnChanged: func(col ui.Color) {
						s.SetSeedColor(col)
					},
				})
			})
			ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
				if md3e.Button(c.Key("settings-monet-image-btn"), "从图片提取莫奈色板", md3e.ButtonOptions{
					Variant:     md3e.ButtonTonal,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.Photo.Draw,
				}).Clicked() {
					s.PickMonetImage()
				}
				if s.ColorSource != theme.ColorSourceBrand || s.ColorVariant != tokens.TonalSpot {
					if md3e.Button(c.Key("settings-monet-reset-btn"), "恢复品牌默认", md3e.ButtonOptions{
						Variant: md3e.ButtonOutlined,
						Size:    tokens.SizeS,
					}).Clicked() {
						s.ResetBrandTheme()
					}
				}
			})
		})

		if len(s.ExtractedPalette) > 0 {
			ui.Row(c).FillWidth().Gap(10).AlignItems(ui.Center).Wrap().Children(func() {
				md3e.LabelText(c, "图片提取候选色", md3e.TextOptions{
					Role:  tokens.LabelMedium,
					Color: cs.OnSurfaceVariant,
				})
				for i, col := range s.ExtractedPalette {
					picked := col
					buildMonetSwatchDot(
						c,
						fmt.Sprintf("settings-extracted-%d", i),
						"选择提取色 "+theme.FormatHexColor(picked),
						picked,
						s.ColorSource == theme.ColorSourceMonet && s.SeedColor == picked,
						30,
						func() { s.SetSeedColor(picked) },
					)
				}
			})
		}

		// 莫奈色彩风格
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
			ui.Column(c).Gap(2).Children(func() {
				md3e.TextWith(c, "莫奈色彩风格", md3e.TextOptions{Role: tokens.BodyMedium})
				md3e.TextWith(c, "调整 HCT 色相旋转与色度张力（标准 / 表现力 / 鲜活 / 还原 / 克制）", md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			})
			varIdx := theme.VariantIndex(s.ColorVariant)
			varItems := make([]md3e.TabItem, 0, len(theme.MonetVariants))
			for _, opt := range theme.MonetVariants {
				varItems = append(varItems, md3e.TabItem{Key: opt.Key, Label: opt.Label})
			}
			md3e.SegmentedTabs(c.Key("settings-monet-variant"), varItems, md3e.PillTabsOptions{
				Selected: &varIdx,
				Label:    "莫奈色彩风格切换",
				Changed: func(i int) {
					if i >= 0 && i < len(theme.MonetVariants) {
						s.SetColorVariant(theme.MonetVariants[i].Variant)
					}
				},
			})
		})

		// 实时色板与协调语义色预览
		okPal := theme.SuccessColorsFor(th)
		warnPal := theme.WarningColorsFor(th)
		ui.Row(c).FillWidth().Background(cs.SurfaceContainerLow).Radius(theme.RadiusLarge).Padding(10, 12, 10, 12).Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
			md3e.LabelText(c, "色系与语义色协调预览", md3e.TextOptions{
				Role:  tokens.LabelSmall,
				Color: cs.OnSurfaceVariant,
			})
			ui.Row(c).Gap(6).AlignItems(ui.Center).Wrap().Children(func() {
				theme.MetricPill(c, "主色", theme.MetricPillOptions{
					ContainerColor: cs.PrimaryContainer,
					ContentColor:   cs.OnPrimaryContainer,
				})
				theme.MetricPill(c, "辅色", theme.MetricPillOptions{
					ContainerColor: cs.SecondaryContainer,
					ContentColor:   cs.OnSecondaryContainer,
				})
				theme.MetricPill(c, "点缀", theme.MetricPillOptions{
					ContainerColor: cs.TertiaryContainer,
					ContentColor:   cs.OnTertiaryContainer,
				})
				theme.StatusPill(c, "正常 · 协调绿", theme.StatusSuccess, theme.StatusPillOptions{Dot: true})
				theme.MetricPill(c, "预警", theme.MetricPillOptions{
					ContainerColor: warnPal.Container,
					ContentColor:   warnPal.Content,
				})
				md3e.LabelText(c, theme.FormatHexColor(okPal.Accent), md3e.TextOptions{
					Role:        tokens.LabelSmall,
					Emphasized:  true,
					Color:       okPal.Accent,
					TabularNums: true,
				})
			})
		})
	})
}
