package app

import (
	"fmt"
	"net/url"
	"runtime"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"
)

func (s *State) syncAcademicCookiesToWebView() {
	if s == nil || s.Campus == nil || !s.Snapshot.LoggedIn() || s.Snapshot.SessionExpired() {
		return
	}
	cookies := s.Campus.SessionCookies()
	if len(cookies) == 0 {
		return
	}
	defaultHost := campus.OfficialHost
	if u, err := url.Parse(s.Campus.BaseURL()); err == nil && u.Hostname() != "" {
		defaultHost = strings.ToLower(u.Hostname())
	}
	for _, ck := range cookies {
		if ck.Name == "" {
			continue
		}
		domain := strings.ToLower(strings.TrimSpace(ck.Host))
		if domain == "" {
			domain = defaultHost
		}
		// 去掉可能存在的端口
		if idx := strings.IndexByte(domain, ':'); idx > 0 {
			domain = domain[:idx]
		}
		path := ck.Path
		if path == "" {
			path = "/"
		}
		var expires time.Time
		if ck.ExpiresAt > 0 {
			expires = time.UnixMilli(ck.ExpiresAt)
		}
		_ = mygo.Cookies.Set(mygo.Cookie{
			Name:    ck.Name,
			Value:   ck.Value,
			Domain:  domain,
			Path:    path,
			Expires: expires,
		})
	}
}

// OpenInAppBrowser 在应用内置 WebView 窗口中打开外部链接。
// Linux 保持零 WebView 打包，直接返回错误由调用方回退系统浏览器。
func (s *State) OpenInAppBrowser(rawURL, title string) error {
	if runtime.GOOS != "windows" && runtime.GOOS != "darwin" {
		return fmt.Errorf("当前平台未启用内置 WebView")
	}
	target, err := normalizeExternalURL(rawURL)
	if err != nil {
		return err
	}
	if s.BrowserViewBuilder == nil {
		return fmt.Errorf("内置 WebView 视图未配置")
	}

	s.syncAcademicCookiesToWebView()

	if s.BrowserWin != nil && !s.BrowserWin.IsDestroyed() && s.BrowserView != nil {
		if err := s.BrowserView.Page().LoadURL(target); err != nil {
			return err
		}
		s.BrowserURL = target
		s.BrowserWin.SetTitle(browserWindowTitle(title, target))
		s.BrowserWin.Show()
		s.BrowserWin.Focus()
		s.BrowserWin.Invalidate()
		return nil
	}

	th := s.CurrentTheme()
	bg := th.Colors.Surface
	bgHex := fmt.Sprintf("#%02x%02x%02x", bg.R, bg.G, bg.B)
	win := mygo.NewWindow(mygo.WindowOptions{
		Title:           browserWindowTitle(title, target),
		Width:           1280,
		Height:          820,
		MinWidth:        560,
		MinHeight:       480,
		BackgroundColor: bgHex,
		Content:         ui.View(s.BrowserViewBuilder),
	})
	view, err := win.NewWebView(mygo.WebViewOptions{
		URL:             target,
		BackgroundColor: bgHex,
	})
	if err != nil {
		win.Close()
		return err
	}
	s.BrowserWin = win
	s.BrowserView = view
	s.BrowserURL = target
	view.Page().SetWindowOpenHandler(func(req mygo.WindowOpenRequest) *mygo.WindowOptions {
		if req.URL != "" {
			s.Dispatch(func() {
				if s.BrowserView != nil && s.BrowserWin != nil && !s.BrowserWin.IsDestroyed() {
					_ = s.BrowserView.Page().LoadURL(req.URL)
					s.BrowserURL = req.URL
					s.BrowserWin.Invalidate()
				}
			})
		}
		return nil
	})
	view.Page().OnDidNavigate(func(navigated string) {
		s.Dispatch(func() {
			s.BrowserURL = navigated
			if s.BrowserWin != nil && !s.BrowserWin.IsDestroyed() {
				s.BrowserWin.SetTitle(browserWindowTitle("", navigated))
				s.BrowserWin.Invalidate()
			}
		})
	})
	win.OnClosed(func() {
		s.BrowserWin = nil
		s.BrowserView = nil
		s.BrowserURL = ""
	})
	win.Show()
	win.Focus()
	win.Invalidate()
	return nil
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
	target := strings.TrimSpace(rawURL)
	if target == "" {
		return "", fmt.Errorf("链接地址为空")
	}
	parsed, err := url.Parse(target)
	if err != nil || parsed.Hostname() == "" || parsed.User != nil ||
		(parsed.Scheme != "http" && parsed.Scheme != "https") {
		return "", fmt.Errorf("仅可打开有效的 HTTP 或 HTTPS 链接")
	}
	return target, nil
}

func browserWindowTitle(title, rawURL string) string {
	title = strings.TrimSpace(title)
	if title != "" {
		return "BetterHRBUST 浏览器 · " + title
	}
	if parsed, err := url.Parse(rawURL); err == nil && parsed.Hostname() != "" {
		return "BetterHRBUST 浏览器 · " + parsed.Hostname()
	}
	return "BetterHRBUST 浏览器"
}
