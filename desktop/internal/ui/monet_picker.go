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
				md3e.TitleText(c, s.T("desktop.monet.title"), md3e.TextOptions{
					Role:       tokens.TitleSmall,
					Emphasized: true,
					Color:      cs.OnSurface,
				})
			})
			if s.ColorSource != theme.ColorSourceBrand || s.ColorVariant != tokens.TonalSpot {
				if md3e.Button(c.Key("monet-pop-reset"), s.T("desktop.common.reset"), md3e.ButtonOptions{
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
					s.T("desktop.monet.switchPreset", "name", preset.Name),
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
				md3e.LabelText(c, s.T("desktop.monet.extractedPalette"), md3e.TextOptions{
					Role:  tokens.LabelSmall,
					Color: cs.OnSurfaceVariant,
				})
				ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
					for i, col := range s.ExtractedPalette {
						picked := col
						buildMonetSwatchDot(
							c,
							fmt.Sprintf("monet-pop-img-%d", i),
							s.T("desktop.monet.applyExtracted", "hex", theme.FormatHexColor(picked)),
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
			md3e.LabelText(c, s.T("desktop.monet.styleLabel"), md3e.TextOptions{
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

		// 底部快捷操作：自定义取色 + 图片取色 + 跟随系统 / 外观设置
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
			seed := s.EffectiveSeedColor()
			md3e.ColorWell(c.Key("monet-pop-well"), &seed, md3e.ColorWellOptions{
				Label:   s.T("desktop.monet.customSeedLabel"),
				ShowHex: true,
				OnChanged: func(col ui.Color) {
					s.SetSeedColor(col)
				},
			})

			ui.Row(c).Gap(6).AlignItems(ui.Center).Children(func() {
				if md3e.Button(c.Key("monet-pop-img-btn"), s.T("desktop.monet.pickImage"), md3e.ButtonOptions{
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
				if md3e.Button(c.Key("monet-pop-sys-btn"), s.T("desktop.monet.followSystem"), md3e.ButtonOptions{
					Variant: sysVariant,
					Size:    tokens.SizeXS,
				}).Clicked() {
					s.SetColorSource(theme.ColorSourceSystem)
				}
			})
		})

		ui.Row(c).FillWidth().Justify(ui.End).Children(func() {
			if md3e.Button(c.Key("monet-pop-more"), s.T("desktop.monet.moreSettings"), md3e.ButtonOptions{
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
		// 配色来源切换
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(10).Children(func() {
			ui.Column(c).Gap(2).Children(func() {
				md3e.TextWith(c, s.T("desktop.monet.hctTitle"), md3e.TextOptions{
					Role:       tokens.BodyMedium,
					Emphasized: true,
				})
				md3e.TextWith(c, s.T("desktop.monet.hctDesc"), md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			})
			srcIdx := colorSourceIndex(s.ColorSource)
			theme.GlassSegmentedTabs(c.Key("settings-color-source"), []md3e.TabItem{
				{Key: "brand", Label: s.T("desktop.monet.srcBrand")},
				{Key: "monet", Label: s.T("desktop.monet.srcMonet"), Icon: symbols.Palette.Draw},
				{Key: "system", Label: s.T("desktop.monet.followSystem")},
			}, md3e.PillTabsOptions{
				Selected: &srcIdx,
				Label:    s.T("desktop.monet.srcLabel"),
				Changed: func(i int) {
					s.SetColorSource(colorSourceFromIndex(i))
				},
			})
		})

		if s.ColorSource == theme.ColorSourceSystem {
			msg := s.T("desktop.monet.sysFollowed", "hex", theme.FormatHexColor(s.SystemAccent))
			if s.SystemAccent.A == 0 {
				msg = s.T("desktop.monet.sysFallback", "hex", theme.FormatHexColor(s.EffectiveSeedColor()))
			}
			md3e.LabelText(c, msg, md3e.TextOptions{
				Role:        tokens.LabelSmall,
				Color:       cs.OnSurfaceVariant,
				TabularNums: true,
			})
		}

		// 精选莫奈色系预设卡片行
		ui.Column(c).FillWidth().Gap(8).Children(func() {
			md3e.LabelText(c, s.T("desktop.monet.presetsLabel"), md3e.TextOptions{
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
						Label(s.T("desktop.monet.selectPreset", "name", preset.Name)).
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
				md3e.LabelText(c, s.T("desktop.monet.customSeed"), md3e.TextOptions{
					Role:       tokens.LabelLarge,
					Emphasized: true,
					Color:      cs.OnSurfaceVariant,
				})
				seed := s.EffectiveSeedColor()
				md3e.ColorWell(c.Key("settings-monet-well"), &seed, md3e.ColorWellOptions{
					Label:   s.T("desktop.monet.selectCustomSeed"),
					ShowHex: true,
					OnChanged: func(col ui.Color) {
						s.SetSeedColor(col)
					},
				})
			})
			ui.Row(c).Gap(8).AlignItems(ui.Center).Wrap().Children(func() {
				if md3e.Button(c.Key("settings-monet-image-btn"), s.T("desktop.monet.extractBtn"), md3e.ButtonOptions{
					Variant:     md3e.ButtonTonal,
					Size:        tokens.SizeS,
					LeadingIcon: symbols.Photo.Draw,
				}).Clicked() {
					s.PickMonetImage()
				}
				if s.ColorSource != theme.ColorSourceBrand || s.ColorVariant != tokens.TonalSpot {
					if md3e.Button(c.Key("settings-monet-reset-btn"), s.T("desktop.monet.resetBrand"), md3e.ButtonOptions{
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
				md3e.LabelText(c, s.T("desktop.monet.extractedCand"), md3e.TextOptions{
					Role:  tokens.LabelMedium,
					Color: cs.OnSurfaceVariant,
				})
				for i, col := range s.ExtractedPalette {
					picked := col
					buildMonetSwatchDot(
						c,
						fmt.Sprintf("settings-extracted-%d", i),
						s.T("desktop.monet.selectExtracted", "hex", theme.FormatHexColor(picked)),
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
				md3e.TextWith(c, s.T("desktop.monet.styleLabel"), md3e.TextOptions{Role: tokens.BodyMedium})
				md3e.TextWith(c, s.T("desktop.monet.styleDesc"), md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			})
			varIdx := theme.VariantIndex(s.ColorVariant)
			varItems := make([]md3e.TabItem, 0, len(theme.MonetVariants))
			for _, opt := range theme.MonetVariants {
				varItems = append(varItems, md3e.TabItem{Key: opt.Key, Label: opt.Label})
			}
			theme.GlassSegmentedTabs(c.Key("settings-monet-variant"), varItems, md3e.PillTabsOptions{
				Selected: &varIdx,
				Label:    s.T("desktop.monet.styleSwitchLabel"),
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
		ui.Row(c).FillWidth().Background(cs.SurfaceContainerLow).Radius(theme.ScaledRadius(c, theme.RadiusLarge)).Padding(10, 12, 10, 12).Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(8).Children(func() {
			md3e.LabelText(c, s.T("desktop.monet.previewLabel"), md3e.TextOptions{
				Role:  tokens.LabelSmall,
				Color: cs.OnSurfaceVariant,
			})
			ui.Row(c).Gap(6).AlignItems(ui.Center).Wrap().Children(func() {
				theme.MetricPill(c, s.T("desktop.monet.primary"), theme.MetricPillOptions{
					ContainerColor: cs.PrimaryContainer,
					ContentColor:   cs.OnPrimaryContainer,
				})
				theme.MetricPill(c, s.T("desktop.monet.secondary"), theme.MetricPillOptions{
					ContainerColor: cs.SecondaryContainer,
					ContentColor:   cs.OnSecondaryContainer,
				})
				theme.MetricPill(c, s.T("desktop.monet.tertiary"), theme.MetricPillOptions{
					ContainerColor: cs.TertiaryContainer,
					ContentColor:   cs.OnTertiaryContainer,
				})
				theme.StatusPill(c, s.T("desktop.monet.okGreen"), theme.StatusSuccess, theme.StatusPillOptions{Dot: true})
				theme.MetricPill(c, s.T("desktop.monet.warning"), theme.MetricPillOptions{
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
