// Package atrust 实现哈尔滨理工大学深信服 aTrust 2.0 无客户端（WebProxy）协议。
//
// 全程仅使用 Go 标准库（MIT 协议兼容），不依赖闭源客户端或第三方隧道库：
//   - 统一身份认证（CAS）优先直连 HTTPS（https://auth.hrbust.edu.cn），
//     避免官方 casLogin 302 到明文 :1080 时密码盐与短信验证码裸奔；
//   - 支持图片验证码检测、AES-128-CBC 密码加密、短信多因子认证（reAuthType=3）
//     以及非短信认证类型的浏览器兜底提示；
//   - CAS 回调后严格按官方无客户端顺序执行：
//     authConfig?mod=1 -> reportEnv(browser) -> authCheck -> 换取 sdp_user_token；
//   - 网关 Cookie（atrust.hrbust.edu.cn / .atrust.hrbust.edu.cn）独立持久化到
//     atrust-session.json（0600），与教务 academic-session.json 隔离，
//     供桌面端与终端端共享，退教务不踢断 VPN。
package atrust

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"encoding/base64"
	"encoding/hex"
	"errors"
	"fmt"
	"math/big"
	"net"
	"net/url"
	"regexp"
	"strings"
)

const (
	// DefaultPortalOrigin 是哈理工 aTrust 2.0 门户根地址（HTTPS）。
	DefaultPortalOrigin = "https://atrust.hrbust.edu.cn"
	// DefaultPortalHost 是 aTrust 门户主机名。
	DefaultPortalHost = "atrust.hrbust.edu.cn"
	// DefaultPanDomain 是 aTrust 泛域名 WebProxy 根域。
	DefaultPanDomain = "atrust.hrbust.edu.cn"
	// DefaultCASOrigin 是哈理工统一身份认证公网 HTTPS 根地址。
	DefaultCASOrigin = "https://auth.hrbust.edu.cn"
	// DefaultCASDomain 是哈理工新版 VPN 在 aTrust 中配置的 CAS 登录域。
	DefaultCASDomain = "cas98874"
	// DefaultAcademicHost 是教务在线对应的 aTrust WebProxy 泛域名主机。
	DefaultAcademicHost = "jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn"
	// DefaultAcademicBaseURL 是教务在线经 aTrust WebProxy 访问的 /academic/ 根地址。
	DefaultAcademicBaseURL = "http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/academic/"
	// DefaultHomepageBaseURL 是教务处公开门户经 aTrust WebProxy 访问的 /homepage/ 根地址。
	DefaultHomepageBaseURL = "http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/homepage/"

	// SessionFileName 是桌面端与终端端共享的 aTrust 网关会话文件名。
	SessionFileName = "atrust-session.json"
	// SessionVersion 是网关会话文件结构版本。
	SessionVersion = 1

	// BrowserClientType 与 aTrust 2.0 浏览器免客户端模式保持一致。
	BrowserClientType = "SDPBrowserClient"
	// DefaultUserAgent 与 BetterHRBUST 保持一致。
	DefaultUserAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
		"(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36 BetterHRBUST"

	wiseduAESChars = "ABCDEFGHJKMNPQRSTWXYZabcdefhijkmnprstwxyz2345678"
)

// ErrVPNExpired 表示 aTrust 网关会话已失效或尚未连接，与教务系统自身会话失效区分。
var ErrVPNExpired = errors.New("校园 VPN（aTrust）未连接或会话已过期，请先重新连接 aTrust")

func stripHostPort(raw string) string {
	h := strings.ToLower(strings.TrimSpace(raw))
	if h == "" {
		return ""
	}
	if host, _, err := net.SplitHostPort(h); err == nil {
		h = host
	} else if strings.HasPrefix(h, "[") && strings.HasSuffix(h, "]") {
		h = strings.TrimSuffix(strings.TrimPrefix(h, "["), "]")
	} else if strings.Count(h, ":") == 1 {
		if idx := strings.IndexByte(h, ':'); idx >= 0 {
			h = h[:idx]
		}
	}
	return strings.TrimPrefix(h, ".")
}

// IsATrustHost 判断主机名是否属于哈理工 aTrust 门户或其 WebProxy 泛域名。
func IsATrustHost(host string) bool {
	h := stripHostPort(host)
	if h == "" {
		return false
	}
	return h == DefaultPanDomain || strings.HasSuffix(h, "."+DefaultPanDomain)
}

// IsATrustAcademicURL 判断 URL 是否指向教务在线的 aTrust WebProxy 地址。
func IsATrustAcademicURL(raw string) bool {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil || u.Hostname() == "" {
		return false
	}
	return strings.EqualFold(u.Hostname(), DefaultAcademicHost)
}

// IsVerifyURL 判断 URL 是否是默认 aTrust 门户的票据校验/续签跳转地址。
func IsVerifyURL(raw string) bool {
	return IsVerifyURLForHost(raw, DefaultPortalHost)
}

// IsVerifyURLForHost 判断 URL 是否是指定门户主机的票据校验/续签跳转地址。
func IsVerifyURLForHost(raw, portalHost string) bool {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil {
		return false
	}
	target := stripHostPort(portalHost)
	if target == "" {
		target = DefaultPortalHost
	}
	return strings.EqualFold(stripHostPort(u.Hostname()), target) &&
		strings.HasPrefix(strings.ToLower(u.Path), "/controller/v1/public/verify")
}

var verifyJSLocationRe = regexp.MustCompile(`(?i)\bvar\s+locationUrl\s*=\s*["']([^"']+)["']`)

// ExtractVerifyJSRedirect 从深信服 WebProxy 的 HTTP 200 JS 跳转壳页中提取 /controller/v1/public/verify 地址。
// 仅当解析结果严格命中指定门户的 /controller/v1/public/verify 时返回非空地址。
func ExtractVerifyJSRedirect(htmlBody, currentURL, portalHost string) string {
	if len(htmlBody) == 0 || len(htmlBody) > 32768 || !strings.Contains(strings.ToLower(htmlBody), "locationurl") {
		return ""
	}
	m := verifyJSLocationRe.FindStringSubmatch(htmlBody)
	if len(m) != 2 {
		return ""
	}
	raw := strings.TrimSpace(m[1])
	if raw == "" {
		return ""
	}
	resolved, err := resolveLocation(currentURL, raw)
	if err != nil {
		return ""
	}
	if !IsVerifyURLForHost(resolved, portalHost) {
		return ""
	}
	return resolved
}

// IsPortalLoginURL 判断 URL 是否落到了默认 aTrust 门户登录引导页（说明 sid 已失效）。
func IsPortalLoginURL(raw string) bool {
	return IsPortalLoginURLForHost(raw, DefaultPortalHost)
}

// IsPortalLoginURLForHost 判断 URL 是否落到了指定门户主机的登录引导页或统一身份认证页（说明 sid 已失效）。
func IsPortalLoginURLForHost(raw, portalHost string) bool {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil {
		return false
	}
	host := stripHostPort(u.Hostname())
	path := strings.ToLower(u.Path)
	if strings.EqualFold(host, "auth.hrbust.edu.cn") && strings.Contains(path, "/authserver/") {
		return true
	}
	target := stripHostPort(portalHost)
	if target == "" {
		target = DefaultPortalHost
	}
	if !strings.EqualFold(host, target) {
		return false
	}
	return isPortalLoginPath(u) || strings.HasPrefix(path, "/passport/v1/auth/cas")
}

// LooksLikePortalShell 判断 HTML 正文是否是 aTrust 门户的 shortcut/login 加载壳页或统一身份认证登录页。
func LooksLikePortalShell(html string) bool {
	if html == "" {
		return false
	}
	lower := strings.ToLower(html)
	// 教务原生登录页不属于 aTrust 门户壳
	if strings.Contains(lower, "j_acegi_security_check") {
		return false
	}
	if strings.Contains(lower, "shortcut_main.js") || strings.Contains(lower, "shortcut_api.js") ||
		strings.Contains(lower, "/portal/#!/login") ||
		strings.Contains(lower, "sdpbrowserclient") ||
		strings.Contains(lower, "passport/v1/public/authconfig") {
		return true
	}
	if strings.Contains(lower, "pwdencryptsalt") && strings.Contains(lower, "authserver") {
		return true
	}
	if strings.Contains(lower, "<title>loading...</title>") &&
		(strings.Contains(lower, "shortcutprereloadtime") || strings.Contains(lower, "data-e2e=\"自动化工作台\"")) {
		return true
	}
	return false
}

// CASServiceURL 生成 aTrust 网关的 CAS service 回调地址，与官方 casLogin 的 service 参数保持一致。
func CASServiceURL(portalOrigin, casDomain string) string {
	origin := strings.TrimRight(strings.TrimSpace(portalOrigin), "/")
	if origin == "" {
		origin = DefaultPortalOrigin
	}
	u, err := url.Parse(origin)
	if err != nil || u.Scheme == "" || u.Hostname() == "" {
		domain := strings.TrimSpace(casDomain)
		if domain == "" {
			domain = DefaultCASDomain
		}
		return fmt.Sprintf("%s:443/passport/v1/auth/cas?sfDomain=%s", DefaultPortalOrigin, url.QueryEscape(domain))
	}
	host := u.Host
	if strings.EqualFold(u.Scheme, "https") && u.Port() == "" {
		host = u.Hostname() + ":443"
	}
	domain := strings.TrimSpace(casDomain)
	if domain == "" {
		domain = DefaultCASDomain
	}
	return fmt.Sprintf("%s://%s/passport/v1/auth/cas?sfDomain=%s", u.Scheme, host, url.QueryEscape(domain))
}

// DirectCASLoginURL 直连 HTTPS 统一身份认证登录页（不经过 aTrust 门户本地登录页与明文 :1080 WebProxy）。
func DirectCASLoginURL(portalOrigin, casDomain string) string {
	return DefaultCASOrigin + "/authserver/login?service=" + url.QueryEscape(CASServiceURL(portalOrigin, casDomain))
}

// RewriteWebViewAuthURL 将内置 WebView 中会落到 aTrust 门户本地登录页或明文 WebProxy CAS 的地址，
// 统一改写为直连 HTTPS 统一身份认证地址；无需改写时返回空字符串。
//
// 覆盖三类导航：
//  1. 门户登录入口 `/passport/v1/public/casLogin?sfDomain=...` -> 直连 CAS 登录页；
//  2. `*.atrust.hrbust.edu.cn[:1080]/authserver/...` -> 直连 HTTPS CAS 同路径同参数；
//  3. 明文 `http://auth.hrbust.edu.cn/authserver/...` -> 升级为 HTTPS。
func RewriteWebViewAuthURL(raw string) string {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil || u.Hostname() == "" {
		return ""
	}
	host := strings.ToLower(stripHostPort(u.Hostname()))
	path := u.EscapedPath()
	lowerPath := strings.ToLower(path)
	isAuthServerPath := lowerPath == "/authserver" || strings.HasPrefix(lowerPath, "/authserver/")

	if host == DefaultPortalHost && lowerPath == "/passport/v1/public/caslogin" {
		sf := strings.TrimSpace(u.Query().Get("sfDomain"))
		return DirectCASLoginURL("", sf)
	}
	if IsATrustHost(host) && isAuthServerPath {
		target := DefaultCASOrigin + path
		query := u.RawQuery
		if lowerPath == "/authserver/login" && u.Query().Get("service") == "" {
			extra := "service=" + url.QueryEscape(CASServiceURL("", ""))
			if query == "" {
				query = extra
			} else {
				query += "&" + extra
			}
		}
		if query != "" {
			target += "?" + query
		}
		return target
	}
	if host == "auth.hrbust.edu.cn" && !strings.EqualFold(u.Scheme, "https") && isAuthServerPath {
		target := DefaultCASOrigin + path
		if u.RawQuery != "" {
			target += "?" + u.RawQuery
		}
		return target
	}
	return ""
}

// EncryptCASPassword 实现金智教育（Wisedu）统一身份认证标准 AES-128-CBC 密码加密：
// Base64(AES-CBC(key=trim(salt), iv=rand(16), PKCS7(rand(64) + password)))。
func EncryptCASPassword(password, salt string) (string, error) {
	trimmedSalt := strings.TrimSpace(salt)
	if trimmedSalt == "" {
		return "", errors.New("统一身份认证加密盐为空，已拒绝明文提交密码")
	}
	key := []byte(trimmedSalt)
	if l := len(key); l != 16 && l != 24 && l != 32 {
		return "", fmt.Errorf("统一身份认证加密盐长度异常（%d 字节）", l)
	}
	prefix, err := randomWiseduString(64)
	if err != nil {
		return "", err
	}
	ivStr, err := randomWiseduString(16)
	if err != nil {
		return "", err
	}
	block, err := aes.NewCipher(key)
	if err != nil {
		return "", err
	}
	plain := pkcs7Pad([]byte(prefix+password), aes.BlockSize)
	ciphertext := make([]byte, len(plain))
	cipher.NewCBCEncrypter(block, []byte(ivStr)).CryptBlocks(ciphertext, plain)
	return base64.StdEncoding.EncodeToString(ciphertext), nil
}

func randomWiseduString(n int) (string, error) {
	max := big.NewInt(int64(len(wiseduAESChars)))
	out := make([]byte, n)
	for i := 0; i < n; i++ {
		num, err := rand.Int(rand.Reader, max)
		if err != nil {
			return "", err
		}
		out[i] = wiseduAESChars[num.Int64()]
	}
	return string(out), nil
}

func pkcs7Pad(src []byte, blockSize int) []byte {
	pad := blockSize - (len(src) % blockSize)
	out := make([]byte, len(src)+pad)
	copy(out, src)
	for i := len(src); i < len(out); i++ {
		out[i] = byte(pad)
	}
	return out
}

// GenerateDeviceID 生成与官方浏览器端格式一致的设备标识（"00" + 32 位十六进制）。
func GenerateDeviceID() string {
	var b [16]byte
	if _, err := rand.Read(b[:]); err != nil {
		return "00betterhrbust000000000000000000"
	}
	return "00" + hex.EncodeToString(b[:])
}

func randomTraceID() string {
	var b [8]byte
	if _, err := rand.Read(b[:]); err != nil {
		return "0123456789abcdef"
	}
	return hex.EncodeToString(b[:])
}
