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

// CampusSite 描述一个可在内置浏览器打开的校园网页服务。
type CampusSite struct {
	ID          string
	Name        string
	URL         string
	Description string
	Tag         string
}

// CampusWebSites 为校内常用网页服务列表（内置浏览器打开，持久化 Cookie/登录态）。
var CampusWebSites = []CampusSite{
	{
		ID:          "official",
		Name:        "哈尔滨理工大学官网",
		URL:         "https://www.hrbust.edu.cn/",
		Description: "学校主页、新闻公告与院系部门导航",
		Tag:         "学校官网",
	},
	{
		ID:          "ehall",
		Name:        "网上办事大厅",
		URL:         "https://ehall.hrbust.edu.cn/",
		Description: "一站式校内办事服务与统一身份认证（持久化保存登录状态）",
		Tag:         "持久登录",
	},
	{
		ID:          "faculty",
		Name:        "教师个人主页",
		URL:         "https://faculty.hrbust.edu.cn/",
		Description: "全校教师简介、研究方向与联系方式检索",
		Tag:         "师资主页",
	},
	{
		ID:          "lib",
		Name:        "图书馆",
		URL:         "https://lib.hrbust.edu.cn/",
		Description: "馆藏检索、电子资源与座位预约服务",
		Tag:         "图书资源",
	},
}

func isAcademicHostURL(rawURL, academicBase string) bool {
	u, err := url.Parse(rawURL)
	if err != nil {
		return false
	}
	host := strings.ToLower(u.Hostname())
	if host == "" {
		return false
	}
	if base, err := url.Parse(academicBase); err == nil && base.Hostname() != "" {
		if host == strings.ToLower(base.Hostname()) {
			return true
		}
	}
	return host == campus.OfficialHost
}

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
		// 同时注入原始 Path 与根路径 "/"，避免 WebView2 对 /academic 与 /academic/ 的前缀匹配差异导致首次请求漏带 JSESSIONID
		_ = mygo.Cookies.Set(mygo.Cookie{
			Name:    ck.Name,
			Value:   ck.Value,
			Domain:  domain,
			Path:    path,
			Expires: expires,
		})
		if path != "/" {
			_ = mygo.Cookies.Set(mygo.Cookie{
				Name:    ck.Name,
				Value:   ck.Value,
				Domain:  domain,
				Path:    "/",
				Expires: expires,
			})
		}
	}
}

// OpenCampusSite 在内置浏览器中打开指定校园网页，已存在窗口时直接切换路由并保留全部持久登录状态。
func (s *State) OpenCampusSite(site CampusSite) {
	if s == nil {
		return
	}
	if err := s.OpenInAppBrowser(site.URL, site.Name); err != nil {
		s.OpenInSystemBrowser(site.URL)
	}
}

// OpenAcademicSourceSite 在内置浏览器窗口打开完整教务源站（已登录且会话有效时自动带入 Cookie）。
func (s *State) OpenAcademicSourceSite() {
	if s == nil {
		return
	}
	base := s.Config.EffectiveAcademicBase()
	if err := s.OpenInAppBrowser(base, "教务源站"); err != nil {
		s.OpenInSystemBrowser(base)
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

	academicBase := s.Config.EffectiveAcademicBase()
	if s.BrowserWin != nil && !s.BrowserWin.IsDestroyed() && s.BrowserView != nil {
		if isAcademicHostURL(target, academicBase) {
			s.syncAcademicCookiesToWebView()
		}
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
	// 先创建 WebView2 实例（空 URL）以确保 CookieManager 已就绪，再注入教务 Cookie，最后导航目标地址。
	view, err := win.NewWebView(mygo.WebViewOptions{
		URL:             "",
		BackgroundColor: bgHex,
	})
	if err != nil {
		win.Close()
		return err
	}
	s.BrowserWin = win
	s.BrowserView = view
	s.BrowserURL = target
	if isAcademicHostURL(target, academicBase) {
		s.syncAcademicCookiesToWebView()
	}
	if err := view.Page().LoadURL(target); err != nil {
		win.Close()
		return err
	}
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
