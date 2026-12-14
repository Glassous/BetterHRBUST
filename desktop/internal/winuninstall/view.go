//go:build windows

package winuninstall

import (
	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"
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
		ui.Column(c).
			Grow(1).
			FillWidth().
			Justify(ui.Center).
			AlignItems(ui.Center).
			Padding(18, 36, 22, 36).
			Gap(12).
			Children(func() {
				switch s.Phase {
				case phaseConfirm:
					buildConfirm(c, s, th)
				case phaseRunning:
					buildRunning(c, s, th)
				case phaseDone:
					buildDone(c, s, th)
				case phaseError:
					buildError(c, s, th)
				}
			})
	})
}

func buildTitleBar(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	md3e.WindowTitleBar(c, md3e.WindowTitleBarOptions{
		Height:     48,
		Background: cs.Surface,
		Divider:    true,
		Label:      "卸载程序标题栏",
		Window:     s.Win,
		OnMinimize: func() {
			if s.Win != nil && !s.Win.IsDestroyed() {
				s.Win.Minimize()
			}
		},
		OnClose: func() {
			s.requestClose()
		},
		Leading: func() ui.Element {
			return ui.Row(c).AlignItems(ui.Center).Gap(10).Padding(0, 6, 0, 10).Children(func() {
				if bmp := assets.AppLogoBitmap(); bmp != nil {
					md3e.Image(c.Key("uninstall-title-icon"), bmp, md3e.ImageOptions{
						Width:  26,
						Height: 26,
						Fit:    ui.Contain,
						NoFade: true,
						Label:  "BetterHRBUST 卸载图标",
					})
				}
				md3e.TextWith(c, "BetterHRBUST 卸载程序", md3e.TextOptions{
					Role:       tokens.TitleMedium,
					Emphasized: true,
					Color:      cs.OnSurface,
					MaxLines:   1,
				})
			})
		},
	})
}

func buildConfirm(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	uninstallArt(c, tearyBitmap(), "泪眼汪汪的 BetterHRBUST 吉祥物")
	centeredText(c, "确定要卸载 BetterHRBUST 吗？", tokens.HeadlineSmall, true, cs.OnSurface)
	centeredText(c, "将移除桌面应用、命令行工具、快捷方式与 PATH 配置。默认保留本地登录数据与缓存。", tokens.BodyMedium, false, cs.OnSurfaceVariant)
	pathChip(c, cs, s.Dir)
	md3e.Checkbox(c.Key("uninstall-clear-data"), &s.ClearData, md3e.CheckboxOptions{
		Label: "同时清空本地数据、缓存与环境变量",
	})
	centeredText(c, "会删除登录状态、课表缓存、AI 配置与 BETTERHRBUST_* 环境变量，且不可撤销。", tokens.LabelSmall, false, cs.OnSurfaceVariant)
	ui.Row(c).Gap(10).AlignItems(ui.Center).Children(func() {
		if md3e.Button(c.Key("uninstall-cancel"), "取消", md3e.ButtonOptions{
			Variant: md3e.ButtonText,
			Size:    tokens.SizeS,
		}).Clicked() {
			s.requestClose()
		}
		if md3e.Button(c.Key("uninstall-confirm"), "卸载", md3e.ButtonOptions{
			Variant:     md3e.ButtonFilled,
			Size:        tokens.SizeS,
			LeadingIcon: symbols.Delete.Draw,
		}).Clicked() {
			s.startUninstall()
		}
	})
}

func buildRunning(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	uninstallArt(c, tearyBitmap(), "泪眼汪汪的 BetterHRBUST 吉祥物")
	centeredText(c, "正在卸载 BetterHRBUST", tokens.HeadlineSmall, true, cs.OnSurface)
	centeredText(c, s.Status, tokens.BodyMedium, false, cs.OnSurfaceVariant)
	md3e.LinearWavyProgress(c, s.Progress, md3e.ProgressOptions{
		Label:     "卸载进度",
		Width:     360,
		Thickness: 6,
		TrackGap:  5,
	})
}

func buildDone(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	uninstallArt(c, wavingBitmap(), "挥手告别的 BetterHRBUST 吉祥物")
	centeredText(c, "BetterHRBUST 已卸载", tokens.HeadlineSmall, true, cs.OnSurface)
	doneText := "感谢使用，期待下次再见。个人登录数据仍然保留。"
	if s.ClearData {
		doneText = "应用与全部本地数据已移除，感谢使用，期待下次再见。"
	}
	centeredText(c, doneText, tokens.BodyMedium, false, cs.OnSurfaceVariant)
	if md3e.Button(c.Key("uninstall-close"), "关闭", md3e.ButtonOptions{
		Variant: md3e.ButtonFilled,
		Size:    tokens.SizeS,
	}).Clicked() {
		s.requestClose()
	}
}

func buildError(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	uninstallArt(c, tearyBitmap(), "泪眼汪汪的 BetterHRBUST 吉祥物")
	centeredText(c, "卸载未完成", tokens.HeadlineSmall, true, cs.OnSurface)
	centeredText(c, s.ErrText, tokens.BodyMedium, false, cs.Error)
	ui.Row(c).Gap(10).AlignItems(ui.Center).Children(func() {
		if md3e.Button(c.Key("uninstall-retry"), "重试", md3e.ButtonOptions{
			Variant: md3e.ButtonFilled,
			Size:    tokens.SizeS,
		}).Clicked() {
			s.startUninstall()
		}
		if md3e.Button(c.Key("uninstall-error-close"), "关闭", md3e.ButtonOptions{
			Variant: md3e.ButtonText,
			Size:    tokens.SizeS,
		}).Clicked() {
			s.requestClose()
		}
	})
}

func uninstallArt(c *ui.Context, bmp *ui.Bitmap, label string) {
	if bmp == nil {
		ui.Box(c).Size(190, 190)
		return
	}
	md3e.Image(c.Key("uninstall-art-"+label), bmp, md3e.ImageOptions{
		Width:  190,
		Height: 190,
		Fit:    ui.Contain,
		NoFade: true,
		Label:  label,
	})
}

func centeredText(c *ui.Context, text string, role tokens.TypeRole, emphasized bool, color ui.Color) {
	md3e.TextWith(c, text, md3e.TextOptions{
		Role:       role,
		Emphasized: emphasized,
		Color:      color,
		MaxLines:   3,
	}).TextAlign(ui.Center)
}

func pathChip(c *ui.Context, cs tokens.ColorScheme, dir string) {
	ui.Box(c).
		MaxWidth(560).
		Background(cs.SurfaceContainerHigh).
		Radius(12).
		Padding(8, 14, 8, 14).
		Children(func() {
			md3e.TextWith(c, dir, md3e.TextOptions{
				Role:     tokens.LabelSmall,
				Color:    cs.OnSurfaceVariant,
				Mono:     true,
				MaxLines: 2,
				Truncate: md3e.TruncateMiddle,
			}).TextAlign(ui.Center)
		})
}
