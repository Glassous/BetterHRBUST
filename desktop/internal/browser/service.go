package browser

import (
	"context"
	"errors"
	"fmt"
	"path/filepath"
	"runtime"
	"strings"
	"sync"
	"time"

	"github.com/Glassous/BetterHRBUST/core/atrust"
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

// Hooks 封装浏览器服务与主应用之间的松耦合回调。
type Hooks struct {
	DataDir                 string
	DisableIO               bool
	Session                 *mygo.Session
	ViewBuilder             func(*ui.Context)
	BackgroundHex           func() string
	AcademicBase            func() string
	AcademicLoggedIn        func() bool
	AcademicCookies         func() []campus.StoredCookie
	ATrustCookies           func() []atrust.StoredCookie
	OnATrustCookiesCaptured func(cookies []atrust.StoredCookie)
	VerifySession           func(ctx context.Context) error
	OnSessionExpired        func()
	OnVPNExpired            func()
	Dispatch                func(fn func())
	RunAsync                func(fn func())
	Toast                   func(msg string)
	OpenInSystemBrowser     func(rawURL string)
}

// Service 是桌面端独立的进程内内置浏览器服务。
//
// 负责：
//  1. 统一管理 WebView 窗口生命周期（关闭即销毁，并在关闭前持久化校内 Cookie）；
//  2. 内置 CookieVault 持久化存储受管校内域名（*.hrbust.edu.cn 及自定义教务镜像）Cookie，
//     为无过期时间的 Session Cookie 补齐持久化有效期，避免 WebView2 进程退出时丢失；
//  3. 拦截页面内链接跳转与 window.open/target="_blank"，确保跨站跳转（如 网上办事大厅 <-> 教务源站）
//     始终携带有效登录态，并将已登录时的教务根路径自动改写至 /academic/index_new.jsp。
type Service struct {
	hooks   Hooks
	session *mygo.Session
	vault   *CookieVault

	mu             sync.Mutex
	win            *mygo.Window
	view           *mygo.WebView
	currentURL     string
	vaultLoaded         bool
	vaultWarmed         bool
	academicSynced      bool
	atrustAutoOpenProxy bool

	captureMu    sync.Mutex
	captureTimer *time.Timer
}

// NewService 创建一个内置浏览器服务实例。
func NewService(hooks Hooks) *Service {
	sess := hooks.Session
	if sess == nil {
		sess = mygo.DefaultSession()
	}
	var vaultPath string
	if !hooks.DisableIO && strings.TrimSpace(hooks.DataDir) != "" {
		vaultPath = filepath.Join(hooks.DataDir, "browser-cookies.json")
	}
	return &Service{
		hooks:   hooks,
		session: sess,
		vault:   NewCookieVault(vaultPath),
	}
}

// SetViewBuilder 配置浏览器窗口原生工具栏与 WebView 容器视图构建器。
func (s *Service) SetViewBuilder(builder func(*ui.Context)) {
	if s == nil {
		return
	}
	s.mu.Lock()
	s.hooks.ViewBuilder = builder
	s.mu.Unlock()
}

// View 返回当前打开的内置 WebView 实例（窗口关闭后为 nil）。
func (s *Service) View() *mygo.WebView {
	if s == nil {
		return nil
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.view
}

// CurrentURL 返回内置浏览器当前地址栏 URL。
func (s *Service) CurrentURL() string {
	if s == nil {
		return ""
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.currentURL
}

// IsAcademicURL 判断浏览器当前是否正停留在教务源站域名下。
func (s *Service) IsAcademicURL() bool {
	if s == nil {
		return false
	}
	return IsAcademicHostURL(s.CurrentURL(), s.academicBase())
}

// Close 主动关闭内置浏览器窗口（会先触发 OnClose 完成 Cookie 持久化落盘）。
func (s *Service) Close() {
	if s == nil {
		return
	}
	s.mu.Lock()
	win := s.win
	s.mu.Unlock()
	if win != nil && !win.IsDestroyed() {
		win.Close()
	}
}

// Shutdown 在主应用退出前调用，确保最后一次校内 Cookie 快照落盘。
func (s *Service) Shutdown() {
	if s == nil || s.hooks.DisableIO {
		return
	}
	s.stopCaptureTimer()
	s.mu.Lock()
	hasWindow := s.win != nil && !s.win.IsDestroyed() && s.view != nil
	s.mu.Unlock()
	if hasWindow && supportsInAppWebView() {
		s.CaptureCookies()
	} else {
		_ = s.vault.Save()
	}
}

// OpenCampusSite 在内置浏览器中打开指定校园网页，已存在窗口时直接切换路由并保留全部持久登录状态。
func (s *Service) OpenCampusSite(site CampusSite) {
	if s == nil {
		return
	}
	if err := s.OpenURL(site.URL, site.Name); err != nil {
		s.fallbackSystemBrowser(site.URL)
	}
}

// OpenATrustPortal 在内置浏览器窗口直接打开 HTTPS 统一身份认证登录页（aTrust 免客户端通道）。
// 不经过 aTrust 门户本地登录页（备案密码/备案手机认证）与明文 :1080 WebProxy CAS 入口，
// 避免用户误用门户本地账号或收不到短信验证码。
func (s *Service) OpenATrustPortal() error {
	if s == nil {
		return fmt.Errorf("内置浏览器服务未初始化")
	}
	s.mu.Lock()
	s.atrustAutoOpenProxy = true
	s.mu.Unlock()
	// 若当前未持有有效 sdp_user_token，清理残留的半成品/失效网关 Cookie，避免干扰新一轮认证与短信下发。
	if s.vault != nil {
		s.ensureVaultLoaded()
		if !s.hasVaultWebProxyToken() {
			s.ClearATrustSession()
		}
	}
	target := atrust.DefaultPortalOrigin + "/"
	return s.OpenURL(target, "校外访问（aTrust）")
}

func (s *Service) hasVaultWebProxyToken() bool {
	if s.vault == nil {
		return false
	}
	for _, ck := range s.vault.SnapshotATrust() {
		if strings.EqualFold(ck.Name, "sdp_user_token") && ck.Value != "" {
			return true
		}
	}
	return false
}

// OpenAcademicSource 在内置浏览器窗口打开完整教务源站（已登录且会话有效时先校验会话并带入 Cookie）。
func (s *Service) OpenAcademicSource() {
	if s == nil {
		return
	}
	base := s.academicBase()
	openTarget := func(loggedIn bool) {
		target := ResolveAcademicEntryURL(base, loggedIn)
		if err := s.OpenURL(target, "教务源站"); err != nil {
			s.fallbackSystemBrowser(target)
		}
	}
	hasActiveSession := s.isAcademicLoggedIn()
	if s.hooks.DisableIO || !hasActiveSession || s.hooks.VerifySession == nil {
		openTarget(hasActiveSession)
		return
	}
	// 先快速校验服务端会话是否仍有效，避免带入已失效的 JSESSIONID 后直接落回登录页。
	s.runAsync(func() {
		ctx, cancel := context.WithTimeout(context.Background(), 8*time.Second)
		err := s.hooks.VerifySession(ctx)
		cancel()
		s.dispatch(func() {
			if errors.Is(err, campus.ErrVPNExpired) {
				if s.hooks.OnVPNExpired != nil {
					s.hooks.OnVPNExpired()
				}
				s.toast("校园 VPN（aTrust）未连接或已过期，请先重新连接 aTrust")
				openTarget(false)
				return
			}
			sessionValid := true
			if errors.Is(err, campus.ErrSessionExpired) {
				sessionValid = false
				if s.hooks.OnSessionExpired != nil {
					s.hooks.OnSessionExpired()
				}
			}
			openTarget(sessionValid)
		})
	})
}

// OpenURL 在应用内置 WebView 窗口中打开指定 HTTP/HTTPS 链接。
// Linux 保持零 WebView 打包，直接返回错误由调用方回退系统浏览器。
func (s *Service) OpenURL(rawURL, title string) error {
	if s == nil {
		return fmt.Errorf("内置浏览器服务未初始化")
	}
	if !supportsInAppWebView() {
		return fmt.Errorf("当前平台未启用内置 WebView")
	}
	target, err := NormalizeExternalURL(rawURL)
	if err != nil {
		return err
	}
	if rewritten := atrust.RewriteWebViewAuthURL(target); rewritten != "" && rewritten != target {
		target = rewritten
	}
	s.mu.Lock()
	builder := s.hooks.ViewBuilder
	win := s.win
	view := s.view
	curURL := s.currentURL
	s.mu.Unlock()

	if builder == nil {
		return fmt.Errorf("内置 WebView 视图未配置")
	}

	academicBase := s.academicBase()
	if rewritten, ok := ShouldRewriteAcademicNav(curURL, target, academicBase, s.isAcademicLoggedIn()); ok {
		target = rewritten
	}

	// 窗口尚未创建时：先将 Vault 全部受管校内 Cookie + aTrust 网关 Cookie + 当前教务会话 Cookie 预热写入 Session，
	// 确保无论是先开网上办事大厅再跳教务，还是先开教务再跳办事大厅，双方 Cookie 均已就位。
	if win == nil || win.IsDestroyed() || view == nil {
		s.ensureVaultWarmed()
		s.syncATrustToSession()
		s.syncAcademicToSession(IsAcademicHostURL(target, academicBase))
		return s.createWindow(target, title, builder)
	}

	// 已有窗口时：先捕获当前页面可能产生的新 Cookie，再按需同步网关与教务 Cookie 并跳转。
	s.CaptureCookies()
	if IsAcademicHostURL(target, academicBase) || atrust.IsATrustHost(URLHost(target)) {
		s.syncATrustToSession()
	}
	if IsAcademicHostURL(target, academicBase) {
		s.syncAcademicToSession(true)
	}
	return s.loadInExistingView(win, view, target, title)
}

// SyncATrustSession 将 core/atrust 最新网关 Cookie 同步到 Vault 与 WebView Session。
func (s *Service) SyncATrustSession() {
	if s == nil || s.hooks.DisableIO {
		return
	}
	s.ensureVaultLoaded()
	if s.hooks.ATrustCookies == nil {
		return
	}
	cookies := s.hooks.ATrustCookies()
	if len(cookies) == 0 {
		s.ClearATrustSession()
		return
	}
	if s.vault.ReplaceATrust(cookies) {
		_ = s.vault.Save()
	}
	s.mu.Lock()
	hasWindow := s.win != nil && !s.win.IsDestroyed() && s.view != nil
	s.mu.Unlock()
	if supportsInAppWebView() && (hasWindow || s.isVaultWarmed()) {
		s.pushATrustCookiesToWebView()
	}
}

// ClearATrustSession 清理 Vault 与 WebView 中的 aTrust 网关 Cookie。
func (s *Service) ClearATrustSession() {
	if s == nil {
		return
	}
	s.ensureVaultLoaded()
	tracked := s.vault.SnapshotATrust()
	if s.vault.DeleteATrust() {
		_ = s.vault.Save()
	}
	s.mu.Lock()
	hasWindow := s.win != nil && !s.win.IsDestroyed() && s.view != nil
	s.mu.Unlock()
	if supportsInAppWebView() && !s.hooks.DisableIO && (hasWindow || s.isVaultWarmed()) {
		mod := s.cookiesModule()
		for _, ck := range tracked {
			_ = mod.Delete(mygo.Cookie{Name: ck.Name, Domain: ck.Domain, Path: normalizeCookiePath(ck.Path)})
		}
		for _, name := range []string{
			"sid", "sid.sig", "sid-legacy", "sid-legacy.sig",
			"straceid", "straceid.sig", "sdp_limit_auth_tag", "sdp_limit_auth_tag.sig",
		} {
			_ = mod.Delete(mygo.Cookie{Name: name, Domain: atrust.DefaultPortalHost, Path: "/"})
		}
		_ = mod.Delete(mygo.Cookie{Name: "sdp_user_token", Domain: "." + atrust.DefaultPanDomain, Path: "/"})
		_ = mod.Delete(mygo.Cookie{Name: "sdp_user_token", Domain: atrust.DefaultPanDomain, Path: "/"})
		if list, err := mod.List(mygo.CookieFilter{}); err == nil {
			for _, ck := range list {
				if atrust.IsATrustHost(ck.Domain) {
					_ = mod.Delete(mygo.Cookie{Name: ck.Name, Domain: ck.Domain, Path: normalizeCookiePath(ck.Path)})
				}
			}
		}
	}
}

func (s *Service) syncATrustToSession() {
	if s.hooks.DisableIO || !supportsInAppWebView() || s.hooks.ATrustCookies == nil {
		return
	}
	s.ensureVaultLoaded()
	cookies := s.hooks.ATrustCookies()
	if len(cookies) == 0 {
		return
	}
	if s.vault.ReplaceATrust(cookies) {
		_ = s.vault.Save()
	}
	s.pushATrustCookiesToWebView()
}

func (s *Service) pushATrustCookiesToWebView() {
	mod := s.cookiesModule()
	for _, host := range []string{atrust.DefaultPortalHost, atrust.DefaultAcademicHost} {
		for _, ck := range s.vault.CookiesForHost(host) {
			if atrust.IsATrustHost(ck.Domain) &&
				(normalizeCookieHost(ck.Domain) == atrust.DefaultPortalHost || strings.EqualFold(ck.Name, "sdp_user_token")) {
				_ = mod.Set(ck)
			}
		}
	}
}

// SyncAcademicSession 将主应用最新的教务会话 Cookie 同步到 Vault 与 WebView Session。
// 仅更新教务主机 Cookie，不影响网上办事大厅、统一身份认证、图书馆等其他站点。
func (s *Service) SyncAcademicSession() {
	if s == nil || s.hooks.DisableIO {
		return
	}
	s.ensureVaultLoaded()
	s.mu.Lock()
	s.academicSynced = false
	hasWindow := s.win != nil && !s.win.IsDestroyed() && s.view != nil
	s.mu.Unlock()

	if !s.isAcademicLoggedIn() {
		s.ClearAcademicSession()
		return
	}
	academicHost := AcademicHostFromBase(s.academicBase())
	var cookies []campus.StoredCookie
	if s.hooks.AcademicCookies != nil {
		cookies = s.hooks.AcademicCookies()
	}
	if len(cookies) == 0 {
		return
	}
	if s.vault.ReplaceAcademic(academicHost, cookies) {
		_ = s.vault.Save()
	}
	if supportsInAppWebView() && (hasWindow || s.isVaultWarmed()) {
		s.pushHostCookiesToWebView(academicHost, false)
		s.mu.Lock()
		s.academicSynced = true
		s.mu.Unlock()
	}
}

// ClearAcademicSession 清理教务域名下的会话 Cookie（登出或会话过期时调用），
// 保留网上办事大厅等其他校内站点的持久登录态。
func (s *Service) ClearAcademicSession() {
	if s == nil {
		return
	}
	s.ensureVaultLoaded()
	academicHost := AcademicHostFromBase(s.academicBase())
	if s.vault.DeleteAcademic(academicHost) {
		_ = s.vault.Save()
	}
	s.mu.Lock()
	s.academicSynced = false
	hasWindow := s.win != nil && !s.win.IsDestroyed() && s.view != nil
	s.mu.Unlock()

	if supportsInAppWebView() && !s.hooks.DisableIO && (hasWindow || s.isVaultWarmed()) {
		s.deleteAcademicFromWebView(academicHost)
	}
}

// CaptureCookies 从当前 WebView Session 抓取受管校内域 Cookie 并持久化到 CookieVault，
// 同时把 aTrust 网关 Cookie 回传给 core/atrust（供浏览器兜底登录使用）。
func (s *Service) CaptureCookies() {
	if s == nil || s.hooks.DisableIO || !supportsInAppWebView() {
		return
	}
	s.ensureVaultLoaded()
	list, err := s.cookiesModule().List(mygo.CookieFilter{})
	if err != nil || len(list) == 0 {
		return
	}
	// 注意：教务会话以主应用 core/campus 为权威单向来源，这里合并非教务校内站点 Cookie；
	// 若当前应用未登录教务，也可保留用户在浏览器内的校内 Cookie。
	academicBase := s.academicBase()
	academicHost := AcademicHostFromBase(academicBase)
	appLoggedIn := s.isAcademicLoggedIn()

	filtered := make([]mygo.Cookie, 0, len(list))
	var capturedATrust []atrust.StoredCookie
	for _, ck := range list {
		host := normalizeCookieHost(ck.Domain)
		if atrust.IsATrustHost(host) &&
			(host == atrust.DefaultPortalHost || strings.EqualFold(ck.Name, "sdp_user_token")) {
			if !strings.EqualFold(ck.Name, "JSESSIONID") && ck.Name != "" && ck.Value != "" {
				var expMs int64
				if !ck.Expires.IsZero() {
					expMs = ck.Expires.UnixMilli()
				}
				capturedATrust = append(capturedATrust, atrust.StoredCookie{
					Name:      ck.Name,
					Value:     ck.Value,
					Domain:    host,
					HostOnly:  !strings.HasPrefix(strings.TrimSpace(ck.Domain), "."),
					Path:      ck.Path,
					Secure:    ck.Secure,
					HTTPOnly:  ck.HTTPOnly,
					ExpiresAt: expMs,
				})
			}
		}
		if appLoggedIn && host == academicHost && !strings.EqualFold(ck.Name, "sdp_user_token") {
			continue
		}
		filtered = append(filtered, ck)
	}
	if s.vault.MergeFromWebView(filtered, academicBase) {
		_ = s.vault.Save()
	}
	// 仅在真正拿到 sdp_user_token 时回传网关 Cookie 给主应用，防止未完成登录的半成品 sid 被误判为已连接。
	hasToken := false
	for _, ck := range capturedATrust {
		if strings.EqualFold(ck.Name, "sdp_user_token") && ck.Value != "" {
			hasToken = true
			break
		}
	}
	if hasToken && s.hooks.OnATrustCookiesCaptured != nil {
		s.hooks.OnATrustCookiesCaptured(capturedATrust)
	}
}

func (s *Service) createWindow(target, title string, builder func(*ui.Context)) error {
	bgHex := "#141418"
	if s.hooks.BackgroundHex != nil {
		if hex := strings.TrimSpace(s.hooks.BackgroundHex()); hex != "" {
			bgHex = hex
		}
	}
	win := mygo.NewWindow(mygo.WindowOptions{
		Title:           WindowTitle(title, target),
		Width:           1280,
		Height:          820,
		MinWidth:        560,
		MinHeight:       480,
		BackgroundColor: bgHex,
		Content:         ui.View(builder),
	})
	view, err := win.NewWebView(mygo.WebViewOptions{
		URL:             target,
		BackgroundColor: bgHex,
		Page: mygo.PageOptions{
			Session:  s.session,
			DevTools: mygo.DevToolsEnabled, // mygo 在 Windows 上将 WebView2 的 AreBrowserAcceleratorKeysEnabled 绑定至 DevTools，开启后恢复 Ctrl+V/C/A/F5 等快捷键
		},
	})
	if err != nil {
		win.Close()
		return err
	}

	s.mu.Lock()
	s.win = win
	s.view = view
	s.currentURL = target
	s.mu.Unlock()

	s.bindPageEvents(win, view)

	win.Show()
	win.Focus()
	win.Invalidate()
	return nil
}

func (s *Service) bindPageEvents(win *mygo.Window, view *mygo.WebView) {
	// 1. 拦截页面内跳转：仅在需要改写教务根路径或教务 Cookie 尚未同步时拦截并改道，
	//    避免干扰网上办事大厅 / CAS 统一认证的表单 POST 与 302 票据跳转。
	view.Page().OnWillNavigate(func(e *mygo.NavigateEvent) {
		if e == nil || strings.TrimSpace(e.URL) == "" {
			return
		}
		// aTrust 门户 casLogin / 明文 :1080 WebProxy CAS 入口统一改写为直连 HTTPS 统一身份认证。
		if rewritten := atrust.RewriteWebViewAuthURL(e.URL); rewritten != "" && rewritten != e.URL {
			e.PreventDefault()
			s.dispatch(func() {
				s.navigatePrepared(rewritten, "")
			})
			return
		}
		academicBase := s.academicBase()
		loggedIn := s.isAcademicLoggedIn()
		curURL := s.CurrentURL()

		if rewritten, ok := ShouldRewriteAcademicNav(curURL, e.URL, academicBase, loggedIn); ok {
			e.PreventDefault()
			s.dispatch(func() {
				s.navigatePrepared(rewritten, "")
			})
			return
		}
		if loggedIn && IsAcademicHostURL(e.URL, academicBase) && !s.isAcademicSynced() {
			e.PreventDefault()
			target := e.URL
			s.dispatch(func() {
				s.navigatePrepared(target, "")
			})
		}
	})

	// 2. 拦截 target="_blank" / window.open：统一在当前内置浏览器内打开并走 Cookie/路由保障流程。
	view.Page().SetWindowOpenHandler(func(req mygo.WindowOpenRequest) *mygo.WindowOptions {
		if strings.TrimSpace(req.URL) != "" {
			target := req.URL
			if rewritten := atrust.RewriteWebViewAuthURL(target); rewritten != "" && rewritten != target {
				target = rewritten
			}
			s.dispatch(func() {
				s.navigatePrepared(target, "")
			})
		}
		return nil
	})

	// 3. 导航提交后更新地址栏与窗口标题。
	view.Page().OnDidNavigate(func(navigated string) {
		s.dispatch(func() {
			s.mu.Lock()
			s.currentURL = navigated
			w := s.win
			s.mu.Unlock()
			if w != nil && !w.IsDestroyed() {
				w.SetTitle(WindowTitle("", navigated))
				w.Invalidate()
			}
		})
	})

	// 4. 页面加载完成后防抖捕获校内站点最新 Cookie 写回 Vault；
	//    - 处于统一身份认证页面时，自动填充并记住账号/密码/手机号（保存在 WebView2 同源 localStorage）；
	//    - 处于 aTrust 内置浏览器登录流程且已进入门户工作台时，自动跳转教务在线以触发 sdp_user_token 下发。
	view.Page().OnDidFinishLoad(func() {
		s.scheduleCapture()
		s.mu.Lock()
		cur := s.currentURL
		autoOpen := s.atrustAutoOpenProxy
		s.mu.Unlock()
		lower := strings.ToLower(cur)
		if strings.Contains(lower, "auth.hrbust.edu.cn/authserver/") {
			injectCASAutoFillScript(view)
		}
		if autoOpen &&
			strings.Contains(lower, atrust.DefaultPortalHost+"/portal") &&
			!strings.Contains(lower, "login") {
			s.mu.Lock()
			s.atrustAutoOpenProxy = false
			s.mu.Unlock()
			s.dispatch(func() {
				s.navigatePrepared(campus.ATrustBaseURL, "教务在线（aTrust）")
			})
		}
	})

	// 5. 窗口关闭前同步落盘全部校内 Cookie，确保关闭销毁后 Session Cookie 不丢失。
	win.OnClose(func(_ *mygo.CloseEvent) {
		s.stopCaptureTimer()
		s.CaptureCookies()
	})

	// 6. 窗口销毁后清理句柄，下次打开前会重新从 Vault 预热 Cookie。
	win.OnClosed(func() {
		s.stopCaptureTimer()
		s.mu.Lock()
		if s.win == win {
			s.win = nil
			s.view = nil
			s.currentURL = ""
			s.vaultWarmed = false
			s.academicSynced = false
		}
		s.mu.Unlock()
	})
}

func (s *Service) navigatePrepared(rawURL, title string) {
	target, err := NormalizeExternalURL(rawURL)
	if err != nil {
		return
	}
	if rewritten := atrust.RewriteWebViewAuthURL(target); rewritten != "" && rewritten != target {
		target = rewritten
	}
	s.mu.Lock()
	win := s.win
	view := s.view
	curURL := s.currentURL
	s.mu.Unlock()
	if win == nil || win.IsDestroyed() || view == nil {
		return
	}
	academicBase := s.academicBase()
	if rewritten, ok := ShouldRewriteAcademicNav(curURL, target, academicBase, s.isAcademicLoggedIn()); ok {
		target = rewritten
	}
	// 跨主机跳转前先保存当前站点 Cookie，避免丢失刚产生的会话状态。
	if curHost := URLHost(curURL); curHost != "" && curHost != URLHost(target) {
		s.CaptureCookies()
	}
	if IsAcademicHostURL(target, academicBase) {
		s.syncAcademicToSession(true)
	}
	_ = s.loadInExistingView(win, view, target, title)
}

func (s *Service) loadInExistingView(win *mygo.Window, view *mygo.WebView, target, title string) error {
	if err := view.Page().LoadURL(target); err != nil {
		return err
	}
	s.mu.Lock()
	s.currentURL = target
	s.mu.Unlock()
	win.SetTitle(WindowTitle(title, target))
	win.Show()
	win.Focus()
	win.Invalidate()
	return nil
}

const casAutoFillJS = `(function(){
  if (window.__bh_autofill_installed) return;
  window.__bh_autofill_installed = true;
  var KEY = 'bh_cas_saved_v1';
  function load(){
    try { return JSON.parse(localStorage.getItem(KEY) || '{}') || {}; } catch(e){ return {}; }
  }
  function save(patch){
    try {
      var cur = load();
      for (var k in patch) { if (patch[k]) cur[k] = patch[k]; }
      localStorage.setItem(KEY, JSON.stringify(cur));
    } catch(e){}
  }
  function setVal(el, v){
    if (!el || !v || el.value) return;
    var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
    if (setter && setter.set) setter.set.call(el, v); else el.value = v;
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
  }
  var userSel = '#username, input[name="username"], input[name="userName"]';
  var passSel = '#password, input[type="password"]';
  var phoneSel = '#phone, #mobile, input[name="phone"], input[name="mobile"], input[type="tel"]';
  function fill(){
    var d = load();
    setVal(document.querySelector(userSel), d.u);
    setVal(document.querySelector(passSel), d.p);
    setVal(document.querySelector(phoneSel), d.m);
  }
  function capture(){
    var u = document.querySelector(userSel);
    var p = document.querySelector(passSel);
    var m = document.querySelector(phoneSel);
    save({ u: u && u.value ? u.value.trim() : '', p: p && p.value ? p.value : '', m: m && m.value ? m.value.trim() : '' });
  }
  fill();
  setTimeout(fill, 400);
  setTimeout(fill, 1200);
  document.addEventListener('change', capture, true);
  document.addEventListener('submit', capture, true);
  document.addEventListener('click', function(ev){
    var t = ev.target;
    if (t && (t.type === 'submit' || t.tagName === 'BUTTON' || t.tagName === 'A')) capture();
  }, true);
})();`

func injectCASAutoFillScript(view *mygo.WebView) {
	if view == nil || view.IsDestroyed() {
		return
	}
	go func() {
		_, _ = view.Page().Eval(casAutoFillJS)
	}()
}

func (s *Service) ensureVaultLoaded() {
	s.mu.Lock()
	loaded := s.vaultLoaded
	s.mu.Unlock()
	if loaded {
		return
	}
	_ = s.vault.Load()
	s.mu.Lock()
	s.vaultLoaded = true
	s.mu.Unlock()
}

func (s *Service) ensureVaultWarmed() {
	s.ensureVaultLoaded()
	if s.hooks.DisableIO || !supportsInAppWebView() {
		return
	}
	s.mu.Lock()
	already := s.vaultWarmed
	s.mu.Unlock()
	if already {
		return
	}
	mod := s.cookiesModule()
	for _, ck := range s.vault.CookiesForWebView() {
		_ = mod.Set(ck)
	}
	s.mu.Lock()
	s.vaultWarmed = true
	s.mu.Unlock()
}

func (s *Service) syncAcademicToSession(notifyOnEmpty bool) {
	if s.hooks.DisableIO || !supportsInAppWebView() {
		return
	}
	s.ensureVaultLoaded()
	academicHost := AcademicHostFromBase(s.academicBase())
	if !s.isAcademicLoggedIn() {
		s.deleteAcademicFromWebView(academicHost)
		s.vault.DeleteAcademic(academicHost)
		s.mu.Lock()
		s.academicSynced = false
		s.mu.Unlock()
		return
	}
	var cookies []campus.StoredCookie
	if s.hooks.AcademicCookies != nil {
		cookies = s.hooks.AcademicCookies()
	}
	if len(cookies) == 0 {
		if notifyOnEmpty {
			s.toast("本地教务会话 Cookie 为空，请重新登录")
		}
		return
	}
	if s.vault.ReplaceAcademic(academicHost, cookies) {
		_ = s.vault.Save()
	}
	s.pushHostCookiesToWebView(academicHost, notifyOnEmpty)
	s.mu.Lock()
	s.academicSynced = true
	s.mu.Unlock()
}

func (s *Service) pushHostCookiesToWebView(host string, notifyOnError bool) {
	mod := s.cookiesModule()
	list := s.vault.CookiesForHost(host)
	var lastErr error
	var synced int
	for _, ck := range list {
		if err := mod.Set(ck); err != nil {
			lastErr = err
		} else {
			synced++
		}
	}
	if synced == 0 && lastErr != nil && notifyOnError {
		s.toast("同步教务登录状态到内置浏览器失败：" + lastErr.Error())
	}
}

func (s *Service) deleteAcademicFromWebView(host string) {
	mod := s.cookiesModule()
	_ = mod.Delete(mygo.Cookie{Name: "JSESSIONID", Domain: host, Path: "/"})
	_ = mod.Delete(mygo.Cookie{Name: "JSESSIONID", Domain: host, Path: "/academic"})
	_ = mod.Delete(mygo.Cookie{Name: "JSESSIONID", Domain: host, Path: "/academic/"})
}

func (s *Service) scheduleCapture() {
	if s.hooks.DisableIO || !supportsInAppWebView() {
		return
	}
	s.captureMu.Lock()
	defer s.captureMu.Unlock()
	if s.captureTimer != nil {
		s.captureTimer.Reset(800 * time.Millisecond)
		return
	}
	s.captureTimer = time.AfterFunc(800*time.Millisecond, func() {
		s.dispatch(func() {
			s.CaptureCookies()
		})
	})
}

func (s *Service) stopCaptureTimer() {
	s.captureMu.Lock()
	if s.captureTimer != nil {
		s.captureTimer.Stop()
		s.captureTimer = nil
	}
	s.captureMu.Unlock()
}

func (s *Service) cookiesModule() mygo.CookiesModule {
	if s.session != nil {
		return s.session.Cookies
	}
	return mygo.Cookies
}

func (s *Service) isVaultWarmed() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.vaultWarmed
}

func (s *Service) isAcademicSynced() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.academicSynced
}

func (s *Service) academicBase() string {
	if s.hooks.AcademicBase != nil {
		if base := strings.TrimSpace(s.hooks.AcademicBase()); base != "" {
			return base
		}
	}
	return campus.OfficialBaseURL
}

func (s *Service) isAcademicLoggedIn() bool {
	if s.hooks.AcademicLoggedIn != nil {
		return s.hooks.AcademicLoggedIn()
	}
	return false
}

func (s *Service) dispatch(fn func()) {
	if fn == nil {
		return
	}
	if s.hooks.Dispatch != nil {
		s.hooks.Dispatch(fn)
		return
	}
	fn()
}

func (s *Service) runAsync(fn func()) {
	if fn == nil {
		return
	}
	if s.hooks.RunAsync != nil {
		s.hooks.RunAsync(fn)
		return
	}
	go fn()
}

func (s *Service) toast(msg string) {
	if s.hooks.Toast != nil && strings.TrimSpace(msg) != "" {
		s.hooks.Toast(msg)
	}
}

func (s *Service) fallbackSystemBrowser(rawURL string) {
	if s.hooks.OpenInSystemBrowser != nil {
		s.hooks.OpenInSystemBrowser(rawURL)
	}
}

func supportsInAppWebView() bool {
	return runtime.GOOS == "windows" || runtime.GOOS == "darwin"
}
