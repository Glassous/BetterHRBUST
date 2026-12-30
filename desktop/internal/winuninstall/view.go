//go:build windows

package winuninstall

import (
	"github.com/Glassous/BetterHRBUST/core/i18n"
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

func ut(key string) string {
	loc := i18n.DetectSystemLocale()
	if loc == i18n.En {
		switch key {
		case "titleBar":
			return "Uninstaller title bar"
		case "titleIcon":
			return "BetterHRBUST uninstaller icon"
		case "title":
			return "BetterHRBUST Uninstaller"
		case "confirmTitle":
			return "Uninstall BetterHRBUST?"
		case "confirmBody":
			return "Removes the desktop app, CLI tools, shortcuts, and PATH entries. Local sign-in data and cache are kept by default."
		case "clearData":
			return "Also remove local data, cache, and environment variables"
		case "clearDataHint":
			return "Permanently deletes sign-in state, timetable cache, AI config, and BETTERHRBUST_* variables."
		case "uninstall":
			return "Uninstall"
		case "runningTitle":
			return "Uninstalling BetterHRBUST"
		case "progress":
			return "Uninstall progress"
		case "doneTitle":
			return "BetterHRBUST has been uninstalled"
		case "doneKeep":
			return "Thanks for using BetterHRBUST. Your local sign-in data has been kept."
		case "doneCleared":
			return "The app and all local data have been removed. Thanks for using BetterHRBUST."
		case "errorTitle":
			return "Uninstall incomplete"
		case "mascotTeary":
			return "Teary-eyed BetterHRBUST mascot"
		case "mascotWaving":
			return "Waving BetterHRBUST mascot"
		}
	}
	switch key {
	case "titleBar":
		return "卸载程序标题栏"
	case "titleIcon":
		return "BetterHRBUST 卸载图标"
	case "title":
		return "BetterHRBUST 卸载程序"
	case "confirmTitle":
		return "确定要卸载 BetterHRBUST 吗？"
	case "confirmBody":
		return "将移除桌面应用、命令行工具、快捷方式与 PATH 配置。默认保留本地登录数据与缓存。"
	case "clearData":
		return "同时清空本地数据、缓存与环境变量"
	case "clearDataHint":
		return "会删除登录状态、课表缓存、AI 配置与 BETTERHRBUST_* 环境变量，且不可撤销。"
	case "uninstall":
		return "卸载"
	case "runningTitle":
		return "正在卸载 BetterHRBUST"
	case "progress":
		return "卸载进度"
	case "doneTitle":
		return "BetterHRBUST 已卸载"
	case "doneKeep":
		return "感谢使用，期待下次再见。个人登录数据仍然保留。"
	case "doneCleared":
		return "应用与全部本地数据已移除，感谢使用，期待下次再见。"
	case "errorTitle":
		return "卸载未完成"
	case "mascotTeary":
		return "泪眼汪汪的 BetterHRBUST 吉祥物"
	case "mascotWaving":
		return "挥手告别的 BetterHRBUST 吉祥物"
	default:
		return i18n.T(loc, key)
	}
}

func buildTitleBar(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	md3e.WindowTitleBar(c, md3e.WindowTitleBarOptions{
		Height:     48,
		Background: cs.Surface,
		Divider:    true,
		Label:      ut("titleBar"),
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
						Label:  ut("titleIcon"),
					})
				}
				md3e.TextWith(c, ut("title"), md3e.TextOptions{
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
	uninstallArt(c, tearyBitmap(), ut("mascotTeary"))
	centeredText(c, ut("confirmTitle"), tokens.HeadlineSmall, true, cs.OnSurface)
	centeredText(c, ut("confirmBody"), tokens.BodyMedium, false, cs.OnSurfaceVariant)
	pathChip(c, cs, s.Dir)
	md3e.Checkbox(c.Key("uninstall-clear-data"), &s.ClearData, md3e.CheckboxOptions{
		Label: ut("clearData"),
	})
	centeredText(c, ut("clearDataHint"), tokens.LabelSmall, false, cs.OnSurfaceVariant)
	ui.Row(c).Gap(10).AlignItems(ui.Center).Children(func() {
		if md3e.Button(c.Key("uninstall-cancel"), i18n.T(i18n.DetectSystemLocale(), "common.cancel"), md3e.ButtonOptions{
			Variant: md3e.ButtonText,
			Size:    tokens.SizeS,
		}).Clicked() {
			s.requestClose()
		}
		if md3e.Button(c.Key("uninstall-confirm"), ut("uninstall"), md3e.ButtonOptions{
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
	uninstallArt(c, tearyBitmap(), ut("mascotTeary"))
	centeredText(c, ut("runningTitle"), tokens.HeadlineSmall, true, cs.OnSurface)
	centeredText(c, s.Status, tokens.BodyMedium, false, cs.OnSurfaceVariant)
	md3e.LinearWavyProgress(c, s.Progress, md3e.ProgressOptions{
		Label:     ut("progress"),
		Width:     360,
		Thickness: 6,
		TrackGap:  5,
	})
}

func buildDone(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	uninstallArt(c, wavingBitmap(), ut("mascotWaving"))
	centeredText(c, ut("doneTitle"), tokens.HeadlineSmall, true, cs.OnSurface)
	doneText := ut("doneKeep")
	if s.ClearData {
		doneText = ut("doneCleared")
	}
	centeredText(c, doneText, tokens.BodyMedium, false, cs.OnSurfaceVariant)
	if md3e.Button(c.Key("uninstall-close"), i18n.T(i18n.DetectSystemLocale(), "common.close"), md3e.ButtonOptions{
		Variant: md3e.ButtonFilled,
		Size:    tokens.SizeS,
	}).Clicked() {
		s.requestClose()
	}
}

func buildError(c *ui.Context, s *State, th *md3e.Theme) {
	cs := th.Colors
	uninstallArt(c, tearyBitmap(), ut("mascotTeary"))
	centeredText(c, ut("errorTitle"), tokens.HeadlineSmall, true, cs.OnSurface)
	centeredText(c, s.ErrText, tokens.BodyMedium, false, cs.Error)
	ui.Row(c).Gap(10).AlignItems(ui.Center).Children(func() {
		if md3e.Button(c.Key("uninstall-retry"), i18n.T(i18n.DetectSystemLocale(), "common.retry"), md3e.ButtonOptions{
			Variant: md3e.ButtonFilled,
			Size:    tokens.SizeS,
		}).Clicked() {
			s.startUninstall()
		}
		if md3e.Button(c.Key("uninstall-error-close"), i18n.T(i18n.DetectSystemLocale(), "common.close"), md3e.ButtonOptions{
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
