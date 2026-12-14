package app

import (
	"context"
	"errors"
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
	if s == nil || s.Campus == nil {
		return
	}
	defaultHost := campus.OfficialHost
	if u, err := url.Parse(s.Config.EffectiveAcademicBase()); err == nil && u.Hostname() != "" {
		defaultHost = strings.ToLower(u.Hostname())
	} else if u, err := url.Parse(s.Campus.BaseURL()); err == nil && u.Hostname() != "" {
		defaultHost = strings.ToLower(u.Hostname())
	}

	if !s.Snapshot.LoggedIn() || s.Snapshot.SessionExpired() {
		// 未登录或会话已过期时，清理教务域名下的 JSESSIONID（不影响网上办事大厅等其他站点）
		_ = mygo.Cookies.Delete(mygo.Cookie{Name: "JSESSIONID", Domain: defaultHost, Path: "/"})
		_ = mygo.Cookies.Delete(mygo.Cookie{Name: "JSESSIONID", Domain: defaultHost, Path: "/academic"})
		_ = mygo.Cookies.Delete(mygo.Cookie{Name: "JSESSIONID", Domain: defaultHost, Path: "/academic/"})
		return
	}
	cookies := s.Campus.SessionCookies()
	if len(cookies) == 0 {
		s.Toast("本地教务会话 Cookie 为空，请重新登录")
		return
	}
	var lastErr error
	var synced int
	for _, ck := range cookies {
		if ck.Name == "" || ck.Value == "" {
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
		// WebView2 中无过期时间的会话 Cookie 在隐藏 Cookie 视图关闭时可能被丢弃；
		// 缺省给予 12 小时有效期，确保写入持久化 Cookie Store，并在登出/过期时主动清理。
		expires := time.Now().Add(12 * time.Hour)
		if ck.ExpiresAt > 0 {
			expires = time.UnixMilli(ck.ExpiresAt)
		}
		if err := mygo.Cookies.Set(mygo.Cookie{
			Name:    ck.Name,
			Value:   ck.Value,
			Domain:  domain,
			Path:    path,
			Expires: expires,
		}); err != nil {
			lastErr = err
		} else {
			synced++
		}
		if path != "/" {
			if err := mygo.Cookies.Set(mygo.Cookie{
				Name:    ck.Name,
				Value:   ck.Value,
				Domain:  domain,
				Path:    "/",
				Expires: expires,
			}); err != nil {
				lastErr = err
			} else {
				synced++
			}
		}
	}
	if synced == 0 && lastErr != nil {
		s.Toast("同步教务登录状态到内置浏览器失败：" + lastErr.Error())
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

// OpenAcademicSourceSite 在内置浏览器窗口打开完整教务源站（已登录且会话有效时先校验会话并带入 Cookie）。
func (s *State) OpenAcademicSourceSite() {
	if s == nil {
		return
	}
	base := s.Config.EffectiveAcademicBase()
	openNow := func() {
		if err := s.OpenInAppBrowser(base, "教务源站"); err != nil {
			s.OpenInSystemBrowser(base)
		}
	}
	if s.DisableIO || !s.Snapshot.LoggedIn() || s.Snapshot.SessionExpired() || !s.Campus.Status().HasSession {
		openNow()
		return
	}
	// 先快速校验服务端会话是否仍有效，避免带入已失效的 JSESSIONID 后直接落回登录页。
	s.runAsync(func() {
		ctx, cancel := context.WithTimeout(context.Background(), 8*time.Second)
		err := s.Campus.VerifySession(ctx)
		cancel()
		s.Dispatch(func() {
			if errors.Is(err, campus.ErrSessionExpired) {
				if s.Config.LLM.SilentLogin && s.silentLoginReady() {
					s.Toast("教务会话已过期，正在静默登录后再打开教务源站…")
					s.TrySilentLogin()
				} else {
					s.Toast("教务会话已过期，请在源站重新登录")
				}
			}
			openNow()
		})
	})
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
	if isAcademicHostURL(target, academicBase) {
		s.syncAcademicCookiesToWebView()
	}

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
	// mygo.Cookies.Set 完成后创建 NewWebView(URL: target)，mygo 会保证首次导航等待进行中的 Cookie 写入。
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
