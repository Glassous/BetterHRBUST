package browser

import (
	"fmt"
	"net"
	"net/url"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/atrust"
	"github.com/Glassous/BetterHRBUST/core/campus"
)

const campusRootDomain = "hrbust.edu.cn"

// NormalizeExternalURL 校验并规范化待打开的外部 HTTP/HTTPS 链接。
func NormalizeExternalURL(rawURL string) (string, error) {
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

// NormalizeBrowserInput 将浏览器地址栏用户输入规范化为合法 HTTP/HTTPS URL。
// 支持直接输入裸域名（如 ehall.hrbust.edu.cn、jwzx.hrbust.edu.cn）或带协议的完整链接。
func NormalizeBrowserInput(raw string) (string, error) {
	text := strings.TrimSpace(raw)
	if text == "" {
		return "", fmt.Errorf("请输入网址")
	}
	lower := strings.ToLower(text)
	if strings.HasPrefix(lower, "http://") || strings.HasPrefix(lower, "https://") {
		return NormalizeExternalURL(text)
	}
	if strings.Contains(text, "://") {
		return "", fmt.Errorf("仅支持 http:// 或 https:// 协议网址")
	}
	if strings.ContainsAny(text, " \t\r\n") {
		return "", fmt.Errorf("请输入有效的网址（不能包含空格）")
	}
	hostPart := text
	if idx := strings.IndexAny(hostPart, "/?#"); idx >= 0 {
		hostPart = hostPart[:idx]
	}
	bareHost := hostPart
	if h, _, err := net.SplitHostPort(hostPart); err == nil {
		bareHost = h
	}
	bareLower := strings.ToLower(strings.Trim(bareHost, "[]"))
	scheme := "https://"
	if bareLower == "localhost" || bareLower == campus.OfficialHost ||
		bareLower == campus.ATrustHost || net.ParseIP(bareLower) != nil {
		scheme = "http://"
	}
	return NormalizeExternalURL(scheme + text)
}

// RewriteInAppAuthURL 仅在需要绕过 aTrust 本地登录/明文 :1080 CAS 入口时改写为直连 HTTPS CAS 登录页。
// 不改写已进入 /reAuthCheck/ 等二次认证流程的链接，避免打断短信验证码下发与表单会话。
func RewriteInAppAuthURL(rawURL string) string {
	u, err := url.Parse(strings.TrimSpace(rawURL))
	if err != nil || u.Hostname() == "" {
		return ""
	}
	lowerPath := strings.ToLower(u.Path)
	if strings.Contains(lowerPath, "/reauthcheck/") || strings.Contains(lowerPath, "/dynamiccode/") {
		return ""
	}
	return atrust.RewriteWebViewAuthURL(rawURL)
}

// IsATrustAuthURL 判断 URL 是否处于 aTrust 门户或统一身份认证（CAS）页面。
func IsATrustAuthURL(rawURL string) bool {
	host := URLHost(rawURL)
	return host == atrust.DefaultPortalHost || host == "auth.hrbust.edu.cn"
}

// ShouldAutoOpenATrustProxy 判断浏览器当前页面是否已真正进入 aTrust 门户工作台
// （排除登录页与仍在执行 JS 握手的 shortcut.html），此时可自动打开教务代理以换取 sdp_user_token。
func ShouldAutoOpenATrustProxy(rawURL string) bool {
	u, err := url.Parse(strings.TrimSpace(rawURL))
	if err != nil {
		return false
	}
	if !strings.EqualFold(u.Hostname(), atrust.DefaultPortalHost) {
		return false
	}
	lowerPath := strings.ToLower(u.Path)
	lowerFull := strings.ToLower(rawURL)
	if !strings.HasPrefix(lowerPath, "/portal") {
		return false
	}
	if strings.Contains(lowerPath, "shortcut.html") {
		return false
	}
	if strings.Contains(lowerFull, "login") || strings.Contains(lowerFull, "common_error") {
		return false
	}
	return true
}

// ShortTabTitle 生成标签栏展示用的简短中文标题。
func ShortTabTitle(title, rawURL string) string {
	t := strings.TrimSpace(title)
	if t == "" {
		host := URLHost(rawURL)
		switch {
		case host == "www.hrbust.edu.cn":
			t = "哈理工官网"
		case host == "ehall.hrbust.edu.cn":
			t = "网上办事大厅"
		case host == "faculty.hrbust.edu.cn":
			t = "教师个人主页"
		case host == "lib.hrbust.edu.cn":
			t = "图书馆"
		case host == "auth.hrbust.edu.cn":
			t = "统一身份认证"
		case host == atrust.DefaultPortalHost:
			t = "aTrust 门户"
		case host == campus.OfficialHost || host == campus.ATrustHost:
			t = "教务在线"
		case host != "":
			t = host
		default:
			t = "新标签页"
		}
	}
	runes := []rune(t)
	if len(runes) > 16 {
		return string(runes[:15]) + "…"
	}
	return t
}

// AcademicHostFromBase 返回当前教务配置对应的主机名（小写、无端口）。
func AcademicHostFromBase(academicBase string) string {
	if u, err := url.Parse(strings.TrimSpace(academicBase)); err == nil && u.Hostname() != "" {
		return strings.ToLower(u.Hostname())
	}
	return campus.OfficialHost
}

// IsAcademicHostURL 判断 rawURL 是否指向当前教务系统（官方域名或自定义镜像域名）。
func IsAcademicHostURL(rawURL, academicBase string) bool {
	u, err := url.Parse(strings.TrimSpace(rawURL))
	if err != nil {
		return false
	}
	host := strings.ToLower(u.Hostname())
	if host == "" {
		return false
	}
	if host == AcademicHostFromBase(academicBase) {
		return true
	}
	return host == campus.OfficialHost
}

// IsManagedCookieDomain 判断 Cookie 的 Domain 是否属于受内置浏览器服务托管的校内域名。
// 覆盖 hrbust.edu.cn 及其全部子域（ehall、authserver、lib、faculty、jwzx、www 等）以及自定义教务镜像域。
func IsManagedCookieDomain(domain, academicBase string) bool {
	host := normalizeCookieHost(domain)
	if host == "" {
		return false
	}
	if host == campusRootDomain || strings.HasSuffix(host, "."+campusRootDomain) {
		return true
	}
	academicHost := AcademicHostFromBase(academicBase)
	if academicHost != "" && (host == academicHost || strings.HasSuffix(host, "."+academicHost)) {
		return true
	}
	return false
}

// IsCampusDomainURL 判断 URL 是否属于受托管的校内站点或自定义教务镜像站点。
func IsCampusDomainURL(rawURL, academicBase string) bool {
	u, err := url.Parse(strings.TrimSpace(rawURL))
	if err != nil {
		return false
	}
	return IsManagedCookieDomain(u.Hostname(), academicBase)
}

// IsAcademicRootPath 判断 URL 是否为教务根路径（/academic、/academic/ 或 /academic/index.jsp）。
// 教务系统的这些路径即使携带有效 JSESSIONID 也会无条件 302 跳转至登录页。
func IsAcademicRootPath(rawURL string) bool {
	u, err := url.Parse(strings.TrimSpace(rawURL))
	if err != nil {
		return false
	}
	path := strings.ToLower(strings.TrimSpace(u.Path))
	switch path {
	case "", "/", "/academic", "/academic/", "/academic/index.jsp":
		return true
	default:
		return false
	}
}

// IsAcademicPortalURL 判断 URL 是否指向教务登录后主框架入口（/academic/index_new.jsp）。
func IsAcademicPortalURL(rawURL string) bool {
	u, err := url.Parse(strings.TrimSpace(rawURL))
	if err != nil {
		return false
	}
	return strings.ToLower(strings.TrimSpace(u.Path)) == "/academic/index_new.jsp"
}

// ResolveAcademicEntryURL 返回教务源站入口地址。
// 已登录状态下直接进入门户主框架 /academic/index_new.jsp（未登录时服务端也会自动回落到登录页）。
func ResolveAcademicEntryURL(academicBase string, loggedIn bool) string {
	base := strings.TrimSpace(academicBase)
	if base == "" {
		base = campus.OfficialBaseURL
	}
	if !loggedIn {
		return base
	}
	return strings.TrimRight(base, "/") + "/index_new.jsp"
}

// ShouldRewriteAcademicNav 判断页面内导航（含链接点击、window.open 等）是否应将教务根路径改写为 index_new.jsp。
// 为避免服务端会话失效时从 index_new.jsp 302 回退到 index.jsp 造成死循环，
// 当 currentURL 已经是 index_new.jsp 时直接放行，不再改写。
func ShouldRewriteAcademicNav(currentURL, targetURL, academicBase string, loggedIn bool) (string, bool) {
	if !loggedIn {
		return "", false
	}
	if !IsAcademicHostURL(targetURL, academicBase) || !IsAcademicRootPath(targetURL) {
		return "", false
	}
	if IsAcademicHostURL(currentURL, academicBase) && IsAcademicPortalURL(currentURL) {
		return "", false
	}
	u, err := url.Parse(strings.TrimSpace(targetURL))
	if err != nil || u.Hostname() == "" {
		return "", false
	}
	u.Path = "/academic/index_new.jsp"
	u.RawPath = ""
	u.RawQuery = ""
	u.Fragment = ""
	return u.String(), true
}

// URLHost 提取 URL 的小写主机名（无端口）。
func URLHost(rawURL string) string {
	u, err := url.Parse(strings.TrimSpace(rawURL))
	if err != nil {
		return ""
	}
	return strings.ToLower(u.Hostname())
}

// WindowTitle 生成内置浏览器窗口标题。
func WindowTitle(title, rawURL string) string {
	title = strings.TrimSpace(title)
	if title != "" {
		return "BetterHRBUST 浏览器 · " + title
	}
	if host := URLHost(rawURL); host != "" {
		return "BetterHRBUST 浏览器 · " + host
	}
	return "BetterHRBUST 浏览器"
}

func normalizeCookieHost(domain string) string {
	d := strings.ToLower(strings.TrimSpace(domain))
	d = strings.TrimPrefix(d, ".")
	if idx := strings.IndexByte(d, ':'); idx > 0 {
		d = d[:idx]
	}
	return d
}
