package app

import (
	"fmt"

	"github.com/Glassous/BetterHRBUST/core/atrust"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/desktop/internal/browser"
	"github.com/egoist/mygo/ui"
)

// CampusSite 描述一个可在内置浏览器打开的校园网页服务。
type CampusSite = browser.CampusSite

// CampusWebSites 为校内常用网页服务列表（内置浏览器打开，持久化 Cookie/登录态）。
var CampusWebSites = browser.CampusWebSites

func (s *State) initBrowser() {
	if s == nil {
		return
	}
	s.Browser = browser.NewService(browser.Hooks{
		DataDir:   s.DataDir,
		DisableIO: s.DisableIO,
		BackgroundHex: func() string {
			bg := s.CurrentTheme().Colors.Surface
			return fmt.Sprintf("#%02x%02x%02x", bg.R, bg.G, bg.B)
		},
		AcademicBase: func() string {
			return s.Config.EffectiveAcademicBase()
		},
		AcademicLoggedIn: func() bool {
			return s.Snapshot.LoggedIn() && !s.Snapshot.SessionExpired() && s.Campus != nil && s.Campus.Status().HasSession
		},
		AcademicCookies: func() []campus.StoredCookie {
			if s.Campus == nil {
				return nil
			}
			return s.Campus.SessionCookies()
		},
		ATrustCookies: func() []atrust.StoredCookie {
			if s.Campus == nil || s.Campus.ATrustSession() == nil {
				return nil
			}
			s.Campus.ATrustSession().Refresh()
			return s.Campus.ATrustSession().ExportCookies()
		},
		OnATrustCookiesCaptured:   s.onBrowserATrustCookiesCaptured,
		OnAcademicCookiesCaptured: s.onBrowserAcademicCookiesCaptured,
		VerifySession:             s.Campus.VerifySession,
		OnSessionExpired:        s.handleAcademicBrowserSessionExpired,
		OnVPNExpired:            s.handleBrowserVPNExpired,
		Dispatch:                s.Dispatch,
		RunAsync:                s.runAsync,
		Toast:                   s.Toast,
		OpenInSystemBrowser:     s.OpenInSystemBrowser,
	})
}

func (s *State) handleBrowserVPNExpired() {
	s.ATrust.Connected = false
	s.ATrust.HasWebProxy = false
}

func (s *State) onBrowserAcademicCookiesCaptured(cookies []campus.StoredCookie) {
	if s == nil || s.Campus == nil || len(cookies) == 0 {
		return
	}
	s.Campus.ApplySessionCookies(cookies)
}

func (s *State) handleAcademicBrowserSessionExpired() {
	if s.Config.LLM.SilentLogin && s.silentLoginReady() {
		s.Toast("教务会话已过期，正在静默登录后再打开教务源站…")
		s.TrySilentLogin()
	} else {
		s.Toast("教务会话已过期，请在源站重新登录")
	}
}

// SetBrowserViewBuilder 配置内置浏览器窗口的原生 UI 视图构建器。
func (s *State) SetBrowserViewBuilder(builder func(*ui.Context)) {
	if s == nil || s.Browser == nil {
		return
	}
	s.Browser.SetViewBuilder(builder)
}

// OpenCampusSite 在内置浏览器中打开指定校园网页，已存在窗口时直接切换路由并保留全部持久登录状态。
func (s *State) OpenCampusSite(site CampusSite) {
	if s == nil || s.Browser == nil {
		return
	}
	s.Browser.OpenCampusSite(site)
}

// OpenAcademicSourceSite 在内置浏览器窗口打开完整教务源站（已登录且会话有效时先校验会话并带入 Cookie）。
func (s *State) OpenAcademicSourceSite() {
	if s == nil || s.Browser == nil {
		return
	}
	s.Browser.OpenAcademicSource()
}

// OpenInAppBrowser 在应用内置 WebView 窗口中打开外部链接。
// Linux 保持零 WebView 打包，直接返回错误由调用方回退系统浏览器。
func (s *State) OpenInAppBrowser(rawURL, title string) error {
	if s == nil || s.Browser == nil {
		return fmt.Errorf("内置浏览器服务未初始化")
	}
	return s.Browser.OpenURL(rawURL, title)
}

// OpenInSystemBrowser 通过系统默认浏览器打开外链。
func (s *State) OpenInSystemBrowser(rawURL string) {
	target, err := normalizeExternalURL(rawURL)
	if err != nil {
		s.Toast(err.Error())
		return
	}
	if s.OpenExternalFn == nil {
		s.Toast("当前环境不支持打开外部链接")
		return
	}
	if err := s.OpenExternalFn(target); err != nil {
		s.Toast("打开外部链接失败：" + err.Error())
	}
}

func normalizeExternalURL(rawURL string) (string, error) {
	return browser.NormalizeExternalURL(rawURL)
}
