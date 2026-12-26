package browser

import (
	"context"
	"errors"
	"fmt"
	"math"
	"os/exec"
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
	ATrustCookies             func() []atrust.StoredCookie
	OnATrustCookiesCaptured   func(cookies []atrust.StoredCookie)
	OnAcademicCookiesCaptured func(cookies []campus.StoredCookie)
	VerifySession             func(ctx context.Context) error
	OnSessionExpired        func()
	OnVPNExpired            func()
	Dispatch                func(fn func())
	RunAsync                func(fn func())
	Toast                   func(msg string)
	OpenInSystemBrowser     func(rawURL string)
}

// TabSnapshot 是提供给原生 UI 渲染的只读标签页快照。
type TabSnapshot struct {
	ID           int
	URL          string
	Title        string
	Loading      bool
	CanGoBack    bool
	CanGoForward bool
	ZoomFactor   float64
	Audible      bool
	Muted        bool
	LoadError    string
	Active       bool
}

// DownloadItem 记录内置浏览器中发起的文件下载状态。
type DownloadItem struct {
	ID        int
	URL       string
	Filename  string
	Path      string
	Done      bool
	Err       string
	StartedAt time.Time
}

type browserTab struct {
	id           int
	view         *mygo.WebView
	url          string
	title        string
	loading      bool
	canGoBack    bool
	canGoForward bool
	zoomFactor   float64
	audible      bool
	muted        bool
	loadError    string
}

var zoomLevels = []float64{0.67, 0.75, 0.8, 0.9, 1.0, 1.1, 1.25, 1.5, 1.75, 2.0}

// Service 是桌面端独立的进程内多标签内置浏览器服务。
//
// 负责：
//  1. 统一管理浏览器窗口与多标签页 WebView 生命周期（关闭前持久化校内 Cookie）；
//  2. 内置 CookieVault 持久化存储受管校内域名（*.hrbust.edu.cn 及自定义教务镜像）Cookie，
//     为无过期时间的 Session Cookie 补齐持久化有效期，避免 WebView2 进程退出时丢失；
//  3. 完整支持地址栏输入、多标签页、页内查找、缩放控制、文件下载、打印与开发者工具；
//  4. 针对 aTrust 与统一身份认证优化：默认简体中文、直连 HTTPS 统一身份认证（修复短信发送失败）、
//     不干扰 /reAuthCheck/ 与 /portal/shortcut.html 握手，登录后自动同步通票。
type Service struct {
	hooks   Hooks
	session *mygo.Session
	vault   *CookieVault

	mu                  sync.Mutex
	win                 *mygo.Window
	tabs                []*browserTab
	activeTabID         int
	nextTabID           int
	addressInput        string
	findOpen            bool
	findQuery           string
	findCaseSensitive   bool
	findActive          int
	findMatches         int
	downloads           []DownloadItem
	nextDownloadID      int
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

// View 返回当前活动标签页的内置 WebView 实例（窗口关闭后为 nil）。
func (s *Service) View() *mygo.WebView {
	if s == nil {
		return nil
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if tab := s.activeTabLocked(); tab != nil {
		return tab.view
	}
	return nil
}

// CurrentURL 返回当前活动标签页 URL。
func (s *Service) CurrentURL() string {
	if s == nil {
		return ""
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if tab := s.activeTabLocked(); tab != nil {
		return tab.url
	}
	return ""
}

// Tabs 返回所有标签页的只读快照。
func (s *Service) Tabs() []TabSnapshot {
	if s == nil {
		return nil
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	out := make([]TabSnapshot, 0, len(s.tabs))
	for _, t := range s.tabs {
		z := t.zoomFactor
		if z <= 0 {
			z = 1.0
		}
		out = append(out, TabSnapshot{
			ID:           t.id,
			URL:          t.url,
			Title:        t.title,
			Loading:      t.loading,
			CanGoBack:    t.canGoBack,
			CanGoForward: t.canGoForward,
			ZoomFactor:   z,
			Audible:      t.audible,
			Muted:        t.muted,
			LoadError:    t.loadError,
			Active:       t.id == s.activeTabID,
		})
	}
	return out
}

// ActiveTab 返回当前活动标签页的只读快照。
func (s *Service) ActiveTab() (TabSnapshot, bool) {
	if s == nil {
		return TabSnapshot{}, false
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	t := s.activeTabLocked()
	if t == nil {
		return TabSnapshot{}, false
	}
	z := t.zoomFactor
	if z <= 0 {
		z = 1.0
	}
	return TabSnapshot{
		ID:           t.id,
		URL:          t.url,
		Title:        t.title,
		Loading:      t.loading,
		CanGoBack:    t.canGoBack,
		CanGoForward: t.canGoForward,
		ZoomFactor:   z,
		Audible:      t.audible,
		Muted:        t.muted,
		LoadError:    t.loadError,
		Active:       true,
	}, true
}

// AddressInputPtr 返回可编辑地址栏的文本绑定指针（仅在 UI 主线程读写）。
func (s *Service) AddressInputPtr() *string {
	return &s.addressInput
}

// FindOpen 返回页内查找条是否处于展开状态。
func (s *Service) FindOpen() bool {
	if s == nil {
		return false
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.findOpen
}

// FindQueryPtr 返回页内查找关键词指针（仅在 UI 主线程读写）。
func (s *Service) FindQueryPtr() *string {
	return &s.findQuery
}

// FindCaseSensitivePtr 返回页内查找区分大小写开关指针。
func (s *Service) FindCaseSensitivePtr() *bool {
	return &s.findCaseSensitive
}

// FindStats 返回当前页内查找命中统计（当前第几个 / 总命中数）。
func (s *Service) FindStats() (active, matches int) {
	if s == nil {
		return 0, 0
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.findActive, s.findMatches
}

// RecentDownloads 返回最近的下载记录（最多 5 条，最新在前）。
func (s *Service) RecentDownloads() []DownloadItem {
	if s == nil {
		return nil
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	out := make([]DownloadItem, len(s.downloads))
	copy(out, s.downloads)
	return out
}

// DismissDownloads 清空底部下载提示栏记录。
func (s *Service) DismissDownloads() {
	if s == nil {
		return
	}
	s.mu.Lock()
	s.downloads = nil
	win := s.win
	s.mu.Unlock()
	if win != nil && !win.IsDestroyed() {
		win.Invalidate()
	}
}

// IsAcademicURL 判断活动标签页当前是否正停留在教务源站域名下。
func (s *Service) IsAcademicURL() bool {
	if s == nil {
		return false
	}
	return IsAcademicHostURL(s.CurrentURL(), s.academicBase())
}

// IsATrustAuthPage 判断活动标签页当前是否正停留在 aTrust 门户或统一身份认证页面。
func (s *Service) IsATrustAuthPage() bool {
	if s == nil {
		return false
	}
	return IsATrustAuthURL(s.CurrentURL())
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
	hasWindow := s.win != nil && !s.win.IsDestroyed() && len(s.tabs) > 0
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
// 绕过 aTrust 门户本地登录页（备案密码/备案手机认证，该页不支持学校短信验证）与明文 :1080 WebProxy CAS，
// 确保短信验证码可正常发送；认证进入门户工作台后自动访问教务代理换取 sdp_user_token。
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
	target := atrust.DirectCASLoginURL("", "")
	return s.OpenURL(target, "校外访问（统一身份认证）")
}

// OpenATrustWorkspace 在内置浏览器打开 aTrust 门户工作台（已连接时直接看应用列表，未连接时走统一身份认证）。
func (s *Service) OpenATrustWorkspace() error {
	if s == nil {
		return fmt.Errorf("内置浏览器服务未初始化")
	}
	s.ensureVaultLoaded()
	if s.hasVaultWebProxyToken() {
		return s.OpenURL(atrust.DefaultPortalOrigin+"/portal/?lang=zh-CN", "aTrust 门户")
	}
	return s.OpenATrustPortal()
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

// OpenURL 在应用内置 WebView 窗口当前标签页打开指定 HTTP/HTTPS 链接（窗口未打开时新建窗口与首个标签页）。
// Linux 保持零 WebView 打包，直接返回错误由调用方回退系统浏览器。
func (s *Service) OpenURL(rawURL, title string) error {
	return s.openURLInternal(rawURL, title, false)
}

// NewTab 在内置浏览器窗口中新建一个标签页并切换至该标签页。
func (s *Service) NewTab(rawURL, title string) error {
	if strings.TrimSpace(rawURL) == "" {
		rawURL = CampusWebSites[0].URL
		title = CampusWebSites[0].Name
	}
	return s.openURLInternal(rawURL, title, true)
}

func (s *Service) openURLInternal(rawURL, title string, forceNewTab bool) error {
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
	if rewritten := RewriteInAppAuthURL(target); rewritten != "" && rewritten != target {
		target = rewritten
	}
	s.mu.Lock()
	builder := s.hooks.ViewBuilder
	win := s.win
	activeTab := s.activeTabLocked()
	curURL := ""
	if activeTab != nil {
		curURL = activeTab.url
	}
	s.mu.Unlock()

	if builder == nil {
		return fmt.Errorf("内置 WebView 视图未配置")
	}

	academicBase := s.academicBase()
	if rewritten, ok := ShouldRewriteAcademicNav(curURL, target, academicBase, s.isAcademicLoggedIn()); ok {
		target = rewritten
	}

	// 窗口尚未创建时：先将 Vault 全部受管校内 Cookie + aTrust 网关 Cookie + 当前教务会话 Cookie 预热写入 Session。
	if win == nil || win.IsDestroyed() || len(s.Tabs()) == 0 {
		s.ensureVaultWarmed()
		s.syncATrustToSession()
		s.syncAcademicToSession(IsAcademicHostURL(target, academicBase))
		return s.createWindowWithTab(target, title, builder)
	}

	// 已有窗口时：先捕获当前页面可能产生的新 Cookie，再按需同步网关与教务 Cookie。
	s.CaptureCookies()
	if IsAcademicHostURL(target, academicBase) || atrust.IsATrustHost(URLHost(target)) {
		s.syncATrustToSession()
	}
	if IsAcademicHostURL(target, academicBase) {
		s.syncAcademicToSession(true)
	}
	if forceNewTab || activeTab == nil || activeTab.view == nil || activeTab.view.IsDestroyed() {
		return s.addTabToWindow(win, target, title)
	}
	return s.loadInTab(win, activeTab, target, title)
}

// SwitchTab 切换活动标签页。
func (s *Service) SwitchTab(tabID int) {
	if s == nil {
		return
	}
	s.CaptureCookies()
	s.mu.Lock()
	var target *browserTab
	for _, t := range s.tabs {
		if t.id == tabID {
			target = t
			break
		}
	}
	if target == nil {
		s.mu.Unlock()
		return
	}
	prev := s.activeTabLocked()
	s.activeTabID = tabID
	s.addressInput = target.url
	s.findActive = 0
	s.findMatches = 0
	win := s.win
	findOpen := s.findOpen
	findQuery := s.findQuery
	s.mu.Unlock()

	if prev != nil && prev.id != target.id && prev.view != nil && !prev.view.IsDestroyed() {
		prev.view.Page().StopFindInPage()
	}
	if win != nil && !win.IsDestroyed() {
		win.SetTitle(WindowTitle(target.title, target.url))
		if target.view != nil && !target.view.IsDestroyed() {
			target.view.Focus()
		}
		win.Invalidate()
	}
	if findOpen && strings.TrimSpace(findQuery) != "" {
		s.FindInPage(false, false)
	}
}

// CloseTab 关闭指定标签页；若关闭的是最后一个标签页则关闭浏览器窗口。
func (s *Service) CloseTab(tabID int) {
	if s == nil {
		return
	}
	s.CaptureCookies()
	s.mu.Lock()
	idx := -1
	for i, t := range s.tabs {
		if t.id == tabID {
			idx = i
			break
		}
	}
	if idx < 0 {
		s.mu.Unlock()
		return
	}
	closing := s.tabs[idx]
	if len(s.tabs) == 1 {
		win := s.win
		s.mu.Unlock()
		if win != nil && !win.IsDestroyed() {
			win.Close()
		}
		return
	}
	s.tabs = append(s.tabs[:idx], s.tabs[idx+1:]...)
	if s.activeTabID == tabID {
		nextIdx := idx
		if nextIdx >= len(s.tabs) {
			nextIdx = len(s.tabs) - 1
		}
		nextTab := s.tabs[nextIdx]
		s.activeTabID = nextTab.id
		s.addressInput = nextTab.url
	}
	active := s.activeTabLocked()
	win := s.win
	s.mu.Unlock()

	if closing.view != nil && !closing.view.IsDestroyed() {
		closing.view.Destroy()
	}
	if win != nil && !win.IsDestroyed() {
		if active != nil {
			win.SetTitle(WindowTitle(active.title, active.url))
			if active.view != nil && !active.view.IsDestroyed() {
				active.view.Focus()
			}
		}
		win.Invalidate()
	}
}

// NavigateAddressBar 解析地址栏输入并在当前标签页打开。
func (s *Service) NavigateAddressBar(raw string) {
	if s == nil {
		return
	}
	target, err := NormalizeBrowserInput(raw)
	if err != nil {
		s.toast(err.Error())
		return
	}
	if err := s.OpenURL(target, ""); err != nil {
		s.toast("无法打开页面：" + err.Error())
	}
}

// GoBack 当前标签页后退。
func (s *Service) GoBack() {
	if v := s.View(); v != nil && !v.IsDestroyed() {
		v.Page().GoBack()
	}
}

// GoForward 当前标签页前进。
func (s *Service) GoForward() {
	if v := s.View(); v != nil && !v.IsDestroyed() {
		v.Page().GoForward()
	}
}

// Reload 刷新当前标签页。
func (s *Service) Reload() {
	if v := s.View(); v != nil && !v.IsDestroyed() {
		s.mu.Lock()
		if tab := s.activeTabLocked(); tab != nil {
			tab.loadError = ""
			tab.loading = true
		}
		win := s.win
		s.mu.Unlock()
		v.Page().Reload()
		if win != nil && !win.IsDestroyed() {
			win.Invalidate()
		}
	}
}

// Stop 停止当前标签页加载。
func (s *Service) Stop() {
	if v := s.View(); v != nil && !v.IsDestroyed() {
		v.Page().Stop()
		s.mu.Lock()
		if tab := s.activeTabLocked(); tab != nil {
			tab.loading = false
		}
		win := s.win
		s.mu.Unlock()
		if win != nil && !win.IsDestroyed() {
			win.Invalidate()
		}
	}
}

// GoHome 在当前标签页回到学校官网首页。
func (s *Service) GoHome() {
	if len(CampusWebSites) > 0 {
		s.OpenCampusSite(CampusWebSites[0])
	}
}

// CopyCurrentURL 将当前标签页链接复制到剪贴板。
func (s *Service) CopyCurrentURL() {
	u := strings.TrimSpace(s.CurrentURL())
	if u == "" {
		return
	}
	mygo.Clipboard.WriteText(u)
	s.toast("已复制当前网址")
}

// ZoomIn 放大当前标签页缩放比例。
func (s *Service) ZoomIn() {
	s.stepZoom(1)
}

// ZoomOut 缩小当前标签页缩放比例。
func (s *Service) ZoomOut() {
	s.stepZoom(-1)
}

// ResetZoom 重置当前标签页缩放到 100%。
func (s *Service) ResetZoom() {
	s.setZoom(1.0)
}

func (s *Service) stepZoom(delta int) {
	s.mu.Lock()
	tab := s.activeTabLocked()
	cur := 1.0
	if tab != nil && tab.zoomFactor > 0 {
		cur = tab.zoomFactor
	}
	s.mu.Unlock()

	closest := 4 // 1.0
	bestDiff := math.MaxFloat64
	for i, z := range zoomLevels {
		if d := math.Abs(z - cur); d < bestDiff {
			bestDiff = d
			closest = i
		}
	}
	next := closest + delta
	if next < 0 {
		next = 0
	}
	if next >= len(zoomLevels) {
		next = len(zoomLevels) - 1
	}
	s.setZoom(zoomLevels[next])
}

func (s *Service) setZoom(factor float64) {
	s.mu.Lock()
	tab := s.activeTabLocked()
	win := s.win
	if tab == nil || tab.view == nil || tab.view.IsDestroyed() {
		s.mu.Unlock()
		return
	}
	tab.zoomFactor = factor
	view := tab.view
	s.mu.Unlock()

	view.Page().SetZoomFactor(factor)
	if win != nil && !win.IsDestroyed() {
		win.Invalidate()
	}
}

// ToggleMute 切换指定标签页静音状态。
func (s *Service) ToggleMute(tabID int) {
	s.mu.Lock()
	var target *browserTab
	for _, t := range s.tabs {
		if t.id == tabID {
			target = t
			break
		}
	}
	win := s.win
	if target == nil || target.view == nil || target.view.IsDestroyed() {
		s.mu.Unlock()
		return
	}
	target.muted = !target.muted
	muted := target.muted
	view := target.view
	s.mu.Unlock()

	view.Page().SetAudioMuted(muted)
	if win != nil && !win.IsDestroyed() {
		win.Invalidate()
	}
}

// Print 打开当前标签页打印对话框。
func (s *Service) Print() {
	if v := s.View(); v != nil && !v.IsDestroyed() {
		v.Page().Print()
	}
}

// ToggleDevTools 打开/关闭当前标签页开发者工具。
func (s *Service) ToggleDevTools() {
	if v := s.View(); v != nil && !v.IsDestroyed() {
		v.Page().ToggleDevTools()
	}
}

// ToggleFind 切换页内查找条展开状态。
func (s *Service) ToggleFind() {
	s.mu.Lock()
	s.findOpen = !s.findOpen
	open := s.findOpen
	if !open {
		s.findActive = 0
		s.findMatches = 0
	}
	tab := s.activeTabLocked()
	win := s.win
	s.mu.Unlock()

	if !open && tab != nil && tab.view != nil && !tab.view.IsDestroyed() {
		tab.view.Page().StopFindInPage()
	}
	if win != nil && !win.IsDestroyed() {
		win.Invalidate()
	}
}

// CloseFind 关闭页内查找条并清除高亮。
func (s *Service) CloseFind() {
	s.mu.Lock()
	wasOpen := s.findOpen
	s.findOpen = false
	s.findActive = 0
	s.findMatches = 0
	tab := s.activeTabLocked()
	win := s.win
	s.mu.Unlock()

	if tab != nil && tab.view != nil && !tab.view.IsDestroyed() {
		tab.view.Page().StopFindInPage()
	}
	if wasOpen && win != nil && !win.IsDestroyed() {
		win.Invalidate()
	}
}

// FindInPage 在当前标签页中执行页内查找并更新命中计数。
func (s *Service) FindInPage(findNext, backward bool) {
	s.mu.Lock()
	query := s.findQuery
	matchCase := s.findCaseSensitive
	tab := s.activeTabLocked()
	win := s.win
	if tab == nil || tab.view == nil || tab.view.IsDestroyed() {
		s.mu.Unlock()
		return
	}
	view := tab.view
	tabID := tab.id
	if strings.TrimSpace(query) == "" {
		s.findActive = 0
		s.findMatches = 0
		s.mu.Unlock()
		view.Page().StopFindInPage()
		if win != nil && !win.IsDestroyed() {
			win.Invalidate()
		}
		return
	}
	s.mu.Unlock()

	s.runAsync(func() {
		res, err := view.Page().FindInPage(query, mygo.FindOptions{
			MatchCase: matchCase,
			Backward:  backward,
			FindNext:  findNext,
		})
		if err != nil {
			return
		}
		s.dispatch(func() {
			s.mu.Lock()
			if s.activeTabID == tabID && s.findQuery == query {
				s.findActive = res.Active
				s.findMatches = res.Matches
			}
			w := s.win
			s.mu.Unlock()
			if w != nil && !w.IsDestroyed() {
				w.Invalidate()
			}
		})
	})
}

// OpenDownloadFolder 在系统文件管理器中定位已下载的文件。
func (s *Service) OpenDownloadFolder(path string) {
	clean := filepath.Clean(strings.TrimSpace(path))
	if clean == "" {
		return
	}
	switch runtime.GOOS {
	case "windows":
		_ = exec.Command("explorer.exe", "/select,"+clean).Start()
	case "darwin":
		_ = exec.Command("open", "-R", clean).Start()
	default:
		_ = exec.Command("xdg-open", filepath.Dir(clean)).Start()
	}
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
	hasWindow := s.win != nil && !s.win.IsDestroyed() && len(s.tabs) > 0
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
	hasWindow := s.win != nil && !s.win.IsDestroyed() && len(s.tabs) > 0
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
func (s *Service) SyncAcademicSession() {
	if s == nil || s.hooks.DisableIO {
		return
	}
	s.ensureVaultLoaded()
	s.mu.Lock()
	s.academicSynced = false
	hasWindow := s.win != nil && !s.win.IsDestroyed() && len(s.tabs) > 0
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
	hasWindow := s.win != nil && !s.win.IsDestroyed() && len(s.tabs) > 0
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
	academicBase := s.academicBase()
	academicHost := AcademicHostFromBase(academicBase)
	appLoggedIn := s.isAcademicLoggedIn()

	filtered := make([]mygo.Cookie, 0, len(list))
	var capturedATrust []atrust.StoredCookie
	var capturedAcademic []campus.StoredCookie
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
		if host == academicHost && !strings.EqualFold(ck.Name, "sdp_user_token") &&
			strings.EqualFold(ck.Name, "JSESSIONID") && ck.Value != "" &&
			!strings.HasPrefix(strings.ToLower(strings.TrimSpace(ck.Path)), "/homepage") {
			var expMs int64
			if !ck.Expires.IsZero() {
				expMs = ck.Expires.UnixMilli()
			}
			capturedAcademic = append(capturedAcademic, campus.StoredCookie{
				Name:      ck.Name,
				Value:     ck.Value,
				Path:      normalizeCookiePath(ck.Path),
				ExpiresAt: expMs,
				Host:      host,
			})
		}
		if appLoggedIn && host == academicHost && !strings.EqualFold(ck.Name, "sdp_user_token") {
			continue
		}
		filtered = append(filtered, ck)
	}
	if s.vault.MergeFromWebView(filtered, academicBase) {
		_ = s.vault.Save()
	}
	// 当主应用教务会话尚未建立或已失效，而用户在内置浏览器里登录了教务时，自动回传 JSESSIONID 给主应用。
	if !appLoggedIn && len(capturedAcademic) > 0 && s.hooks.OnAcademicCookiesCaptured != nil {
		s.hooks.OnAcademicCookiesCaptured(capturedAcademic)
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

func (s *Service) activeTabLocked() *browserTab {
	for _, t := range s.tabs {
		if t.id == s.activeTabID {
			return t
		}
	}
	if len(s.tabs) > 0 {
		return s.tabs[0]
	}
	return nil
}

func (s *Service) tabByIDLocked(tabID int) *browserTab {
	for _, t := range s.tabs {
		if t.id == tabID {
			return t
		}
	}
	return nil
}

func (s *Service) currentBackgroundHex() string {
	bgHex := "#141418"
	if s.hooks.BackgroundHex != nil {
		if hex := strings.TrimSpace(s.hooks.BackgroundHex()); hex != "" {
			bgHex = hex
		}
	}
	return bgHex
}

func (s *Service) newWebViewForTab(win *mygo.Window, target string) (*mygo.WebView, error) {
	return win.NewWebView(mygo.WebViewOptions{
		URL:             target,
		BackgroundColor: s.currentBackgroundHex(),
		Page: mygo.PageOptions{
			Session:          s.session,
			DevTools:         mygo.DevToolsEnabled, // 启用 DevTools 及 Ctrl+C/V/A/F5/Ctrl+R/Ctrl+P 等浏览器快捷键
			ZoomControl:      true,                 // 支持 Ctrl+滚轮 与 Ctrl+加减号缩放
			PinchZoom:        true,                 // 支持触控板双指缩放
			SwipeNavigation:  true,                 // 支持手势前进后退
			PictureInPicture: true,                 // 支持视频画中画
			PreloadScript:    browserPreloadJS,     // 默认中文环境与 aTrust 门户中文偏好
		},
	})
}

func (s *Service) createWindowWithTab(target, title string, builder func(*ui.Context)) error {
	bgHex := s.currentBackgroundHex()
	win := mygo.NewWindow(mygo.WindowOptions{
		Title:           WindowTitle(title, target),
		Width:           1320,
		Height:          860,
		MinWidth:        640,
		MinHeight:       500,
		BackgroundColor: bgHex,
		Content:         ui.View(builder),
	})
	view, err := s.newWebViewForTab(win, target)
	if err != nil {
		win.Close()
		return err
	}

	s.mu.Lock()
	s.nextTabID++
	tab := &browserTab{
		id:         s.nextTabID,
		view:       view,
		url:        target,
		title:      strings.TrimSpace(title),
		loading:    true,
		zoomFactor: 1.0,
	}
	s.win = win
	s.tabs = []*browserTab{tab}
	s.activeTabID = tab.id
	s.addressInput = target
	s.findOpen = false
	s.findQuery = ""
	s.findActive = 0
	s.findMatches = 0
	s.mu.Unlock()

	s.bindWindowEvents(win)
	s.bindTabEvents(win, tab)

	win.Show()
	win.Focus()
	win.Invalidate()
	return nil
}

func (s *Service) addTabToWindow(win *mygo.Window, target, title string) error {
	view, err := s.newWebViewForTab(win, target)
	if err != nil {
		return err
	}

	s.mu.Lock()
	s.nextTabID++
	tab := &browserTab{
		id:         s.nextTabID,
		view:       view,
		url:        target,
		title:      strings.TrimSpace(title),
		loading:    true,
		zoomFactor: 1.0,
	}
	s.tabs = append(s.tabs, tab)
	s.activeTabID = tab.id
	s.addressInput = target
	s.findActive = 0
	s.findMatches = 0
	s.mu.Unlock()

	s.bindTabEvents(win, tab)

	win.SetTitle(WindowTitle(title, target))
	win.Show()
	win.Focus()
	view.Focus()
	win.Invalidate()
	return nil
}

func (s *Service) bindWindowEvents(win *mygo.Window) {
	// 窗口关闭前同步落盘全部校内 Cookie，确保关闭销毁后 Session Cookie 不丢失。
	win.OnClose(func(_ *mygo.CloseEvent) {
		s.stopCaptureTimer()
		s.CaptureCookies()
	})

	// 窗口销毁后清理句柄，下次打开前会重新从 Vault 预热 Cookie。
	win.OnClosed(func() {
		s.stopCaptureTimer()
		s.mu.Lock()
		if s.win == win {
			s.win = nil
			s.tabs = nil
			s.activeTabID = 0
			s.addressInput = ""
			s.findOpen = false
			s.findActive = 0
			s.findMatches = 0
			s.vaultWarmed = false
			s.academicSynced = false
			s.atrustAutoOpenProxy = false
		}
		s.mu.Unlock()
	})
}

func (s *Service) bindTabEvents(win *mygo.Window, tab *browserTab) {
	tabID := tab.id
	view := tab.view
	page := view.Page()

	// 1. 拦截页面内跳转：仅改写需要绕过明文 :1080 / casLogin 的登录入口与教务根路径，
	//    绝不拦截 /reAuthCheck/ 或 /dynamicCode/，确保短信验证码流程正常执行。
	page.OnWillNavigate(func(e *mygo.NavigateEvent) {
		if e == nil || strings.TrimSpace(e.URL) == "" {
			return
		}
		if rewritten := RewriteInAppAuthURL(e.URL); rewritten != "" && rewritten != e.URL {
			e.PreventDefault()
			s.dispatch(func() {
				s.navigateTabPrepared(tabID, rewritten, "")
			})
			return
		}
		academicBase := s.academicBase()
		loggedIn := s.isAcademicLoggedIn()
		s.mu.Lock()
		curURL := ""
		if t := s.tabByIDLocked(tabID); t != nil {
			curURL = t.url
		}
		s.mu.Unlock()

		if rewritten, ok := ShouldRewriteAcademicNav(curURL, e.URL, academicBase, loggedIn); ok {
			e.PreventDefault()
			s.dispatch(func() {
				s.navigateTabPrepared(tabID, rewritten, "")
			})
			return
		}
		if loggedIn && IsAcademicHostURL(e.URL, academicBase) && !s.isAcademicSynced() {
			e.PreventDefault()
			target := e.URL
			s.dispatch(func() {
				s.navigateTabPrepared(tabID, target, "")
			})
			return
		}

		s.dispatch(func() {
			s.mu.Lock()
			if t := s.tabByIDLocked(tabID); t != nil {
				t.loading = true
				t.loadError = ""
			}
			w := s.win
			s.mu.Unlock()
			if w != nil && !w.IsDestroyed() {
				w.Invalidate()
			}
		})
	})

	// 2. 拦截 target="_blank" / window.open：在新标签页中打开，保留原标签页的表单与浏览上下文。
	page.SetWindowOpenHandler(func(req mygo.WindowOpenRequest) *mygo.WindowOptions {
		if strings.TrimSpace(req.URL) != "" {
			target := req.URL
			if rewritten := RewriteInAppAuthURL(target); rewritten != "" && rewritten != target {
				target = rewritten
			}
			s.dispatch(func() {
				_ = s.NewTab(target, "")
			})
		}
		return nil
	})

	// 3. 导航提交后更新标签页 URL、前进后退状态、地址栏与窗口标题。
	page.OnDidNavigate(func(navigated string) {
		canBack := page.CanGoBack()
		canFwd := page.CanGoForward()
		s.dispatch(func() {
			s.mu.Lock()
			t := s.tabByIDLocked(tabID)
			isActive := false
			autoOpen := false
			if t != nil {
				t.url = navigated
				t.canGoBack = canBack
				t.canGoForward = canFwd
				t.loadError = ""
				if s.activeTabID == tabID {
					s.addressInput = navigated
					isActive = true
				}
			}
			if s.atrustAutoOpenProxy && ShouldAutoOpenATrustProxy(navigated) {
				s.atrustAutoOpenProxy = false
				autoOpen = true
			}
			w := s.win
			title := ""
			if t != nil {
				title = t.title
			}
			s.mu.Unlock()

			if w != nil && !w.IsDestroyed() {
				if isActive {
					w.SetTitle(WindowTitle(title, navigated))
				}
				w.Invalidate()
			}
			if autoOpen {
				s.scheduleATrustProxyBridge(tabID)
			}
		})
	})

	// 4. 页面 <title> 更新时同步更新标签页标题与窗口标题。
	page.OnPageTitleUpdated(func(e *mygo.TitleEvent) {
		if e == nil {
			return
		}
		newTitle := strings.TrimSpace(e.Title)
		s.dispatch(func() {
			s.mu.Lock()
			t := s.tabByIDLocked(tabID)
			isActive := false
			curURL := ""
			if t != nil {
				t.title = newTitle
				curURL = t.url
				isActive = s.activeTabID == tabID
			}
			w := s.win
			s.mu.Unlock()
			if w != nil && !w.IsDestroyed() {
				if isActive {
					w.SetTitle(WindowTitle(newTitle, curURL))
				}
				w.Invalidate()
			}
		})
	})

	// 5. 页面加载完成：防抖持久化 Cookie、仅在统一身份认证密码登录页注入自动填充、
	//    在真正进入 aTrust 门户工作台（非 login 且非 shortcut.html）后自动换取教务通票。
	page.OnDidFinishLoad(func() {
		s.scheduleCapture()
		canBack := page.CanGoBack()
		canFwd := page.CanGoForward()
		zoom := page.ZoomFactor()
		if zoom <= 0 {
			zoom = 1.0
		}
		s.dispatch(func() {
			s.mu.Lock()
			t := s.tabByIDLocked(tabID)
			cur := ""
			autoOpen := false
			if t != nil {
				t.loading = false
				t.canGoBack = canBack
				t.canGoForward = canFwd
				t.zoomFactor = zoom
				cur = t.url
			}
			if s.atrustAutoOpenProxy && ShouldAutoOpenATrustProxy(cur) {
				s.atrustAutoOpenProxy = false
				autoOpen = true
			}
			w := s.win
			s.mu.Unlock()

			if w != nil && !w.IsDestroyed() {
				w.Invalidate()
			}
			lower := strings.ToLower(cur)
			// 仅在密码登录页注入自动填充，绝不触碰 /reAuthCheck/ 等短信验证页面。
			if strings.Contains(lower, "auth.hrbust.edu.cn/authserver/login") &&
				!strings.Contains(lower, "reauthcheck") {
				injectCASAutoFillScript(view)
			}
			if autoOpen {
				s.scheduleATrustProxyBridge(tabID)
			}
		})
	})

	// 6. 页面加载失败时展示清晰的中文错误提示与重试入口。
	page.OnDidFailLoad(func(err *mygo.LoadError) {
		if err == nil {
			return
		}
		// 忽略由主动重定向或新导航引发的取消错误
		if err.Code == -999 || err.Code == 14 || strings.Contains(strings.ToLower(err.Description), "cancel") {
			return
		}
		msg := friendlyLoadError(err)
		s.dispatch(func() {
			s.mu.Lock()
			if t := s.tabByIDLocked(tabID); t != nil {
				t.loading = false
				t.loadError = msg
			}
			w := s.win
			s.mu.Unlock()
			if w != nil && !w.IsDestroyed() {
				w.Invalidate()
			}
		})
	})

	// 7. 渲染进程异常退出恢复提示。
	page.OnRenderProcessGone(func(_ string) {
		s.dispatch(func() {
			s.mu.Lock()
			if t := s.tabByIDLocked(tabID); t != nil {
				t.loading = false
				t.loadError = "网页渲染进程意外中断，请点击刷新按钮恢复页面。"
			}
			w := s.win
			s.mu.Unlock()
			if w != nil && !w.IsDestroyed() {
				w.Invalidate()
			}
		})
	})

	// 8. 音视频发声状态通知（用于标签页扬声器/静音切换）。
	page.OnAudibleChanged(func(audible bool) {
		s.dispatch(func() {
			s.mu.Lock()
			if t := s.tabByIDLocked(tabID); t != nil {
				t.audible = audible
			}
			w := s.win
			s.mu.Unlock()
			if w != nil && !w.IsDestroyed() {
				w.Invalidate()
			}
		})
	})

	// 9. 文件下载管理：自动保存到系统下载目录并在浏览器底部显示下载状态条。
	page.OnWillDownload(func(e *mygo.DownloadEvent) {
		if e == nil {
			return
		}
		name := strings.TrimSpace(e.SuggestedName)
		if name == "" {
			name = filepath.Base(e.Path)
		}
		path := e.Path
		dlURL := e.URL
		s.dispatch(func() {
			s.mu.Lock()
			s.nextDownloadID++
			item := DownloadItem{
				ID:        s.nextDownloadID,
				URL:       dlURL,
				Filename:  name,
				Path:      path,
				StartedAt: time.Now(),
			}
			s.downloads = append([]DownloadItem{item}, s.downloads...)
			if len(s.downloads) > 5 {
				s.downloads = s.downloads[:5]
			}
			w := s.win
			s.mu.Unlock()
			s.toast("开始下载：" + name)
			if w != nil && !w.IsDestroyed() {
				w.Invalidate()
			}
		})
	})

	page.OnDownloadDone(func(d *mygo.Download) {
		if d == nil {
			return
		}
		s.dispatch(func() {
			s.mu.Lock()
			name := filepath.Base(d.Path)
			for i := range s.downloads {
				if s.downloads[i].Path == d.Path || (s.downloads[i].URL == d.URL && !s.downloads[i].Done) {
					s.downloads[i].Done = true
					s.downloads[i].Path = d.Path
					if d.Err != nil {
						s.downloads[i].Err = d.Err.Error()
					}
					if s.downloads[i].Filename != "" {
						name = s.downloads[i].Filename
					}
					break
				}
			}
			w := s.win
			s.mu.Unlock()
			if d.Err != nil {
				s.toast("下载失败：" + name)
			} else {
				s.toast("下载完成：" + name)
			}
			if w != nil && !w.IsDestroyed() {
				w.Invalidate()
			}
		})
	})
}

func (s *Service) scheduleATrustProxyBridge(tabID int) {
	// 稍候 600ms，让 aTrust 门户工作台完成初始会话脚本后再访问教务代理触发 sdp_user_token 下发。
	time.AfterFunc(600*time.Millisecond, func() {
		s.dispatch(func() {
			s.CaptureCookies()
			s.navigateTabPrepared(tabID, campus.ATrustBaseURL, "教务在线（aTrust）")
		})
	})
}

func friendlyLoadError(err *mygo.LoadError) string {
	if err == nil {
		return "页面加载失败"
	}
	host := URLHost(err.URL)
	if host == campus.OfficialHost {
		return fmt.Sprintf("无法访问校园内网教务（%s）。若当前在校外，请先切换为「校外 aTrust」并连接校园 VPN。", host)
	}
	if host != "" {
		return fmt.Sprintf("无法加载 %s（错误码 %d），请检查网络连接后重试。", host, err.Code)
	}
	return fmt.Sprintf("页面加载失败（错误码 %d），请检查网络后重试。", err.Code)
}

func (s *Service) navigateTabPrepared(tabID int, rawURL, title string) {
	target, err := NormalizeExternalURL(rawURL)
	if err != nil {
		return
	}
	if rewritten := RewriteInAppAuthURL(target); rewritten != "" && rewritten != target {
		target = rewritten
	}
	s.mu.Lock()
	win := s.win
	tab := s.tabByIDLocked(tabID)
	curURL := ""
	if tab != nil {
		curURL = tab.url
	}
	s.mu.Unlock()
	if win == nil || win.IsDestroyed() || tab == nil || tab.view == nil || tab.view.IsDestroyed() {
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
	_ = s.loadInTab(win, tab, target, title)
}

func (s *Service) loadInTab(win *mygo.Window, tab *browserTab, target, title string) error {
	if err := tab.view.Page().LoadURL(target); err != nil {
		return err
	}
	s.mu.Lock()
	tab.url = target
	if strings.TrimSpace(title) != "" {
		tab.title = strings.TrimSpace(title)
	}
	tab.loading = true
	tab.loadError = ""
	if s.activeTabID == tab.id {
		s.addressInput = target
	}
	isActive := s.activeTabID == tab.id
	s.mu.Unlock()

	if isActive {
		win.SetTitle(WindowTitle(title, target))
	}
	win.Show()
	win.Focus()
	win.Invalidate()
	return nil
}

// browserPreloadJS 在文档创建初期运行：确保 aTrust 门户与校内页面默认使用简体中文，
// 不修改页面业务逻辑与表单提交流程。
const browserPreloadJS = `(function(){
  try {
    var h = (location.hostname || '').toLowerCase();
    if (h === 'atrust.hrbust.edu.cn' || h.endsWith('.atrust.hrbust.edu.cn')) {
      if (!localStorage.getItem('lang')) {
        localStorage.setItem('lang', 'zh-CN');
      }
      if (!localStorage.getItem('locale')) {
        localStorage.setItem('locale', 'zh-CN');
      }
    }
    if (document.documentElement && !document.documentElement.lang) {
      document.documentElement.lang = 'zh-CN';
    }
  } catch (e) {}
})();`

// casAutoFillJS 仅在统一身份认证密码登录页（/authserver/login）自动填充并记住学工号与密码，
// 绝不触碰二次验证页面（/reAuthCheck/）与手机/短信输入框，避免干扰验证码发送。
const casAutoFillJS = `(function(){
  if (window.__bh_autofill_installed) return;
  window.__bh_autofill_installed = true;
  if ((location.pathname || '').toLowerCase().indexOf('reauthcheck') >= 0) return;
  var KEY = 'bh_cas_saved_v2';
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
  var root = document.getElementById('pwdFromId') || document;
  var userSel = '#username, input[name="username"]';
  var passSel = '#password, input[type="password"]';
  function fill(){
    var d = load();
    setVal(root.querySelector(userSel), d.u);
    setVal(root.querySelector(passSel), d.p);
  }
  function capture(){
    var u = root.querySelector(userSel);
    var p = root.querySelector(passSel);
    save({ u: u && u.value ? u.value.trim() : '', p: p && p.value ? p.value : '' });
  }
  fill();
  setTimeout(fill, 400);
  if (root && root.addEventListener) {
    root.addEventListener('submit', capture, true);
  }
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
