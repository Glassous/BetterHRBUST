package browser

import (
	"fmt"
	"net/url"
	"strings"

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
