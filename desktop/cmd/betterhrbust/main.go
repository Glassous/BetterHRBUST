package main

import (
	"fmt"
	"log"
	"os"
	"runtime"
	"strings"

	"github.com/egoist/mygo"
	_ "github.com/egoist/mygo/locales/zh-Hans"
	"github.com/egoist/mygo/ui"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	desktopui "github.com/Glassous/BetterHRBUST/desktop/internal/ui"
)

func main() {
	mygo.App.SetName("BetterHRBUST")
	mygo.App.SetVersion(app.AppVersion)
	mygo.App.SetLanguages("zh-CN", "zh")
	mygo.App.SetLocale("zh-CN")
	if runtime.GOOS == "windows" {
		ensureWebView2ChineseArgs()
	}

	// 单实例锁：重复启动时唤醒并聚焦已有主窗口。
	if !mygo.App.RequestSingleInstanceLock() {
		return
	}

	state := app.New(app.Options{})
	state.SetBrowserViewBuilder(atDisplayRate(state, desktopui.BuildWebViewWindowView(state)))
	// Linux 保持零 WebView 打包，外链继续交给系统默认浏览器。
	if runtime.GOOS == "windows" || runtime.GOOS == "darwin" {
		state.OpenInAppFn = state.OpenInAppBrowser
	}
	mygo.App.OnWillQuit(func(_ *mygo.QuitEvent) {
		state.Browser.Shutdown()
	})

	// macOS 通过 Info.plist 的 CFBundleURLTypes（mygo.json urlSchemes）唤起；
	// Windows / Linux 在安装器或 EnsureURLProtocol 注册后，第二实例也会走到这里或 OnSecondInstance。
	mygo.App.OnOpenURL(func(u string) {
		state.HandleDeepLink(u)
	})

	mygo.App.OnSecondInstance(func(args []string, _ string) {
		for _, arg := range args {
			if strings.HasPrefix(strings.ToLower(strings.TrimSpace(arg)), "betterhrbust://") {
				// HandleDeepLink 会先识别原浏览器再置顶主窗口，避免焦点抢占影响浏览器识别。
				state.HandleDeepLink(arg)
				return
			}
		}
		state.Dispatch(func() {
			if state.Win != nil && !state.Win.IsDestroyed() {
				state.Win.Restore()
				state.Win.Show()
				state.Win.Focus()
			}
		})
	})

	var offTheme func()
	mygo.App.WhenReady(func() {
		syncSystemTheme := func() {
			state.SystemDark = mygo.Theme.IsDark()
			prefs := mygo.Theme.Preferences()
			if prefs.Accent.A > 0 {
				state.SystemAccent = ui.RGB(prefs.Accent.R, prefs.Accent.G, prefs.Accent.B)
			} else {
				state.SystemAccent = ui.Color{}
			}
		}
		syncSystemTheme()
		offTheme = mygo.Theme.OnUpdated(func() {
			dark := mygo.Theme.IsDark()
			prefs := mygo.Theme.Preferences()
			var accent ui.Color
			if prefs.Accent.A > 0 {
				accent = ui.RGB(prefs.Accent.R, prefs.Accent.G, prefs.Accent.B)
			}
			state.Dispatch(func() {
				state.SystemDark = dark
				state.SystemAccent = accent
			})
		})

		initTheme := state.CurrentTheme()
		bg := initTheme.Colors.Surface
		initBgHex := fmt.Sprintf("#%02x%02x%02x", bg.R, bg.G, bg.B)

		state.Win = mygo.NewWindow(mygo.WindowOptions{
			Title:             "BetterHRBUST",
			Width:             1280,
			Height:            820,
			MinWidth:          440,
			MinHeight:         580,
			TitleBarStyle:     mygo.TitleBarHidden,
			HideWindowButtons: runtime.GOOS != "darwin",
			BackgroundColor:   initBgHex,
			Content:           ui.View(atDisplayRate(state, desktopui.BuildView(state))),
		})
		state.SyncWindowTheme(initTheme)
		app.EnsureURLProtocol()
		state.TrySilentLogin()
		state.MaybeAutoCheckUpdate()
		for _, arg := range os.Args[1:] {
			if strings.HasPrefix(strings.ToLower(strings.TrimSpace(arg)), "betterhrbust://") {
				state.HandleDeepLink(arg)
				break
			}
		}
	})

	err := mygo.App.Run()
	if offTheme != nil {
		offTheme()
	}
	if err != nil {
		log.Fatal(err)
	}
}

// atDisplayRate 让原生窗口跟随所在屏幕的刷新节奏。只请求重绘，静止时
// MyGo 可复用布局和绘制指令，窗口最小化时由宿主暂停调度。
func atDisplayRate(s *app.State, build func(*ui.Context)) func(*ui.Context) {
	return func(c *ui.Context) {
		build(c)
		if !s.Dashboard.Layout.Appearance.PowerSaving {
			c.Root().Draw(func(p *ui.Painter, _ ui.Rect) {
				p.AnimationFrame()
			})
		}
	}
}

// ensureWebView2ChineseArgs 确保 Windows WebView2 进程默认以简体中文运行并发送 zh-CN Accept-Language。
func ensureWebView2ChineseArgs() {
	const key = "WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS"
	existing := strings.TrimSpace(os.Getenv(key))
	lower := strings.ToLower(existing)
	var extra []string
	if !strings.Contains(lower, "--lang=") {
		extra = append(extra, "--lang=zh-CN")
	}
	if !strings.Contains(lower, "--accept-lang=") {
		extra = append(extra, "--accept-lang=zh-CN,zh")
	}
	if len(extra) == 0 {
		return
	}
	joined := strings.Join(extra, " ")
	if existing != "" {
		joined = existing + " " + joined
	}
	_ = os.Setenv(key, joined)
}
