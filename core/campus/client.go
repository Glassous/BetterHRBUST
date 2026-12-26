package campus

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"regexp"
	"strings"
	"time"
	"unicode/utf8"

	"golang.org/x/text/encoding/simplifiedchinese"

	"github.com/Glassous/BetterHRBUST/core/atrust"
)

// 教务在线 HTTP 客户端。
//
// 与 `web/src/services/academic/client.js` 对齐的三件事：
//   - 编码自适应：响应头声明 GBK 就按 GBK 解，否则先试 UTF-8、失败再回退 GBK；
//   - 会话失效判定：返回登录页即视为会话失效（`ErrSessionExpired`）；
//   - 失败原因文案：与图形界面登录页展示的同一批中文提示。

// OfficialBaseURL 是官方教务系统的 /academic 根（默认地址）。
const OfficialBaseURL = "http://jwzx.hrbust.edu.cn/academic/"

// BaseURL 保留旧名，等价于官方默认地址（既有测试与调用方引用）。
const BaseURL = OfficialBaseURL

// OfficialHost 是官方教务系统主机名，用于旧会话文件的 Cookie 归属判定。
const OfficialHost = "jwzx.hrbust.edu.cn"

// ATrustBaseURL 是校外经哈理工 aTrust 2.0 WebProxy 访问教务系统的 /academic 根地址。
const ATrustBaseURL = atrust.DefaultAcademicBaseURL

// ATrustHost 是教务在线对应的 aTrust WebProxy 泛域名主机名。
const ATrustHost = atrust.DefaultAcademicHost

// IsATrustBase 判断教务地址是否指向哈理工 aTrust WebProxy 教务入口。
func IsATrustBase(raw string) bool {
	return atrust.IsATrustAcademicURL(raw)
}

// NormalizeBase 归一化自定义教务地址：统一为 `协议://主机[:端口]/academic/`。
//
// 与前端 normalizeAcademicBase、桌面端 Upstream::from_base_url 等价：
//   - 空串 → 官方默认；
//   - 可粘贴主页链接或裸域名，路径 / 查询串一律丢弃；
//   - 缺协议时官方域名与 aTrust WebProxy 域名用 http（均无 443），其他部署默认 https；
//   - 非 http(s)、空主机、带用户名密码 → 返回中文错误。
func NormalizeBase(raw string) (string, error) {
	text := strings.TrimSpace(raw)
	if text == "" {
		return OfficialBaseURL, nil
	}
	lower := strings.ToLower(text)
	hasScheme := false
	if index := strings.Index(lower, "://"); index >= 0 {
		hasScheme = true
		switch lower[:index] {
		case "http", "https":
		default:
			return "", errors.New("教务地址只支持 http:// 或 https:// 开头")
		}
	} else {
		text = "http://" + text
	}
	parsed, err := url.Parse(text)
	if err != nil || parsed.Hostname() == "" {
		return "", errors.New("教务地址格式不正确，请填写形如 https://jwzx.example.edu.cn 的地址")
	}
	if parsed.User != nil {
		return "", errors.New("教务地址不能包含用户名或密码")
	}
	scheme := strings.ToLower(parsed.Scheme)
	host := strings.ToLower(parsed.Host)
	if strings.EqualFold(parsed.Hostname(), ATrustHost) {
		port := parsed.Port()
		if hasScheme && scheme == "https" && port == "443" {
			// 显式指定 https://...:443 时保持原协议与端口，避免改写为 http://...:443
			host = strings.ToLower(parsed.Host)
		} else {
			scheme = "http"
			if port == "" {
				host = strings.ToLower(parsed.Hostname()) + ":1080"
			}
		}
	} else if !hasScheme {
		switch {
		case strings.EqualFold(parsed.Hostname(), OfficialHost):
			scheme = "http"
		default:
			scheme = "https"
		}
	}
	return scheme + "://" + host + "/academic/", nil
}

// MaxBodyBytes 是单个响应的读取上限（教务页面最大约数百 KB）。
const MaxBodyBytes = 8 << 20

// RequestTimeout 是单个请求的整体超时。
const RequestTimeout = 30 * time.Second

// userAgent 与桌面端 WebView 保持一致，避免被教务当成未知客户端。
const userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
	"(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36 BetterHRBUST-TUI"

// ErrSessionExpired 表示教务返回了登录页，需要重新登录。
var ErrSessionExpired = errors.New("教务会话已失效或未登录")

// ErrVPNExpired 表示 aTrust 校园 VPN 未连接或会话已过期（与教务会话失效区分，避免误触发静默重登）。
var ErrVPNExpired = atrust.ErrVPNExpired

// Client 是一个绑定了共享会话（以及可选 aTrust 网关会话）的 HTTP 客户端。
type Client struct {
	session *Session
	gateway *atrust.Session
	http    *http.Client
	base    *url.URL
}

func gatewayPortalHost(gw *atrust.Session) string {
	if gw != nil {
		if h := gw.PortalHost(); h != "" {
			return h
		}
	}
	return atrust.DefaultPortalHost
}

func (c *Client) portalHost() string {
	if c == nil {
		return atrust.DefaultPortalHost
	}
	return gatewayPortalHost(c.gateway)
}

// NewClient 构造客户端。所有请求都会带上共享会话的 Cookie。
func NewClient(session *Session) *Client { return NewClientAt(session, BaseURL) }

// NewClientAt 指定 base（以 /academic/ 结尾）构造客户端：
// 测试指向本地假服务，运行时指向用户自定义的教务地址。
func NewClientAt(session *Session, baseURL string) *Client {
	return NewClientWithGateway(session, nil, baseURL)
}

// NewClientWithGateway 构造同时携带教务会话与 aTrust 网关会话的客户端。
func NewClientWithGateway(session *Session, gateway *atrust.Session, baseURL string) *Client {
	base, err := url.Parse(baseURL)
	if err != nil || base.Host == "" {
		base, _ = url.Parse(OfficialBaseURL)
	}
	var jar http.CookieJar = session
	if gateway != nil {
		jar = &academicGatewayJar{academic: session, gateway: gateway, academicHost: strings.ToLower(base.Hostname())}
	}
	return &Client{
		session: session,
		gateway: gateway,
		http: &http.Client{
			Timeout: RequestTimeout,
			Jar:     jar,
			CheckRedirect: func(req *http.Request, via []*http.Request) error {
				portalHost := gatewayPortalHost(gateway)
				// aTrust 网关要求重新登录或统一身份认证时立刻停下，由上层返回 ErrVPNExpired
				if atrust.IsPortalLoginURLForHost(req.URL.String(), portalHost) {
					return http.ErrUseLastResponse
				}
				// POST 被网关跳往 /verify 时立刻停下，避免 net/http 静默降级为 GET
				if len(via) > 0 && via[0].Method == http.MethodPost &&
					atrust.IsVerifyURLForHost(req.URL.String(), portalHost) {
					return http.ErrUseLastResponse
				}
				// POST 遇到 307/308 时立刻停下，避免自动重放凭据或表单
				if len(via) > 0 && via[0].Method == http.MethodPost && req.Response != nil &&
					(req.Response.StatusCode == http.StatusTemporaryRedirect ||
						req.Response.StatusCode == http.StatusPermanentRedirect) {
					return http.ErrUseLastResponse
				}
				// aTrust 代理模式下，若教务后端返回绝对官方域名重定向（jwzx.hrbust.edu.cn），
				// 自动改写回当前 aTrust 代理源站，避免校外直连内网域名超时失败。
				if IsATrustBase(base.String()) && strings.EqualFold(req.URL.Hostname(), OfficialHost) {
					lowerPath := strings.ToLower(req.URL.Path)
					if strings.HasPrefix(lowerPath, "/academic/") || strings.HasPrefix(lowerPath, "/homepage/") {
						req.URL.Scheme = base.Scheme
						req.URL.Host = base.Host
					}
				}
				// 跨源跳转到 /controller/v1/public/verify 续签时清除教务 Referer
				if atrust.IsVerifyURLForHost(req.URL.String(), portalHost) {
					req.Header.Del("Referer")
				}
				// 登录 POST 跳转：仅跟进同源教务 login.jsp 以读取失败原因；
				// 其余落地页（不可用 HTTPS 或代理外门户）直接停下并保留 Cookie，由 Login 用个人资料核验。
				original := via[0]
				if len(via) == 1 && original.Method == http.MethodPost && original.URL.Path == "/academic/"+loginFormPath {
					if isSameOriginLoginPage(req.URL, base) {
						return nil
					}
					return http.ErrUseLastResponse
				}
				if len(via) >= 10 {
					return http.ErrUseLastResponse
				}
				return nil
			},
		},
		base: base,
	}
}

// Response 是一次请求的结果。
type Response struct {
	Status      int
	ContentType string
	HTML        string
	Body        []byte
	URL         string
}

// Get 发起一次 GET。
func (c *Client) Get(ctx context.Context, path string) (*Response, error) {
	return c.doWithHeader(ctx, http.MethodGet, path, nil, nil)
}

// PostForm 发起一次 UTF-8 表单 POST。
func (c *Client) PostForm(ctx context.Context, path string, form url.Values) (*Response, error) {
	body := form.Encode()
	header := http.Header{}
	header.Set("Content-Type", "application/x-www-form-urlencoded")
	return c.doWithHeader(ctx, http.MethodPost, path, strings.NewReader(body), header)
}

// FormField 表示一个保留字段顺序与重名键的表单项。
type FormField struct {
	Name  string
	Value string
}

// ResolveURL 返回绑定在当前教务根地址上的绝对请求 URL。
func (c *Client) ResolveURL(path string) string {
	return c.resolve(path).String()
}

// PostEncoded 提交已编码的请求体，允许覆写 Content-Type 与 Referer。
func (c *Client) PostEncoded(
	ctx context.Context,
	path string,
	encodedBody string,
	contentType string,
	referer string,
) (*Response, error) {
	header := http.Header{}
	if strings.TrimSpace(contentType) == "" {
		contentType = "application/x-www-form-urlencoded"
	}
	header.Set("Content-Type", contentType)
	if strings.TrimSpace(referer) != "" {
		header.Set("Referer", c.resolve(referer).String())
	}
	return c.doWithHeader(ctx, http.MethodPost, path, strings.NewReader(encodedBody), header)
}

// PostFormGBK 将表单按 GBK application/x-www-form-urlencoded 编码后提交。
func (c *Client) PostFormGBK(
	ctx context.Context,
	path string,
	fields []FormField,
	referer string,
) (*Response, error) {
	encoded, err := EncodeFormGBK(fields)
	if err != nil {
		return nil, err
	}
	return c.PostEncoded(ctx, path, encoded, "application/x-www-form-urlencoded", referer)
}

// EncodeFormUTF8 将有序表单字段按 UTF-8 application/x-www-form-urlencoded 编码。
func EncodeFormUTF8(fields []FormField) string {
	parts := make([]string, 0, len(fields))
	for _, f := range fields {
		parts = append(parts, url.QueryEscape(f.Name)+"="+url.QueryEscape(f.Value))
	}
	return strings.Join(parts, "&")
}

// EncodeFormGBK 将有序表单字段按 GBK application/x-www-form-urlencoded 编码。
//
// 仅保留 `[A-Za-z0-9*_.-]` 原样，空格编为 `+`，其余字节大写 `%XX`。
func EncodeFormGBK(fields []FormField) (string, error) {
	parts := make([]string, 0, len(fields))
	for _, f := range fields {
		name, err := encodeGBKComponent(f.Name)
		if err != nil {
			return "", fmt.Errorf("字段名 %q 无法使用 GBK 编码：%w", f.Name, err)
		}
		val, err := encodeGBKComponent(f.Value)
		if err != nil {
			return "", fmt.Errorf("字段 %q 的值无法使用 GBK 编码：%w", f.Name, err)
		}
		parts = append(parts, name+"="+val)
	}
	return strings.Join(parts, "&"), nil
}

func encodeGBKComponent(text string) (string, error) {
	raw, err := simplifiedchinese.GBK.NewEncoder().Bytes([]byte(text))
	if err != nil {
		return "", err
	}
	var buf bytes.Buffer
	buf.Grow(len(raw) * 2)
	for _, b := range raw {
		if (b >= '0' && b <= '9') ||
			(b >= 'A' && b <= 'Z') ||
			(b >= 'a' && b <= 'z') ||
			b == '*' || b == '-' || b == '.' || b == '_' {
			buf.WriteByte(b)
		} else if b == ' ' {
			buf.WriteByte('+')
		} else {
			fmt.Fprintf(&buf, "%%%02X", b)
		}
	}
	return buf.String(), nil
}

// doWithHeader 是请求的公共实现。
func (c *Client) doWithHeader(
	ctx context.Context, method, path string, body io.Reader, header http.Header,
) (*Response, error) {
	// 图形界面可能刚刚登录：每次请求前检查会话文件与 aTrust 网关会话有没有更新
	c.session.Refresh()
	if c.gateway != nil {
		c.gateway.Refresh()
	}

	target := c.resolve(path)
	request, err := http.NewRequestWithContext(ctx, method, target.String(), body)
	if err != nil {
		return nil, fmt.Errorf("请求构造失败：%w", err)
	}
	request.Header.Set("Accept",
		"text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
	request.Header.Set("Accept-Language", "zh-CN,zh;q=0.9")
	request.Header.Set("User-Agent", userAgent)
	request.Header.Set("X-Requested-With", "XMLHttpRequest")
	request.Header.Set("Cache-Control", "no-cache")
	request.Header.Set("Referer", c.base.String())
	for name, values := range header {
		for _, value := range values {
			request.Header.Set(name, value)
		}
	}

	response, err := c.http.Do(request)
	if err != nil {
		return nil, fmt.Errorf("网络连接失败：%w", err)
	}
	defer func() { _ = response.Body.Close() }()

	portalHost := c.portalHost()
	// 检测被 aTrust 网关拦截重定向到门户登录页、POST 被重定向去换票、或 GET 换票触达重定向上限
	if response.StatusCode >= 300 && response.StatusCode < 400 {
		if loc := strings.TrimSpace(response.Header.Get("Location")); loc != "" {
			resolvedLoc := loc
			if response.Request != nil && response.Request.URL != nil {
				if rel, parseErr := url.Parse(loc); parseErr == nil {
					resolvedLoc = response.Request.URL.ResolveReference(rel).String()
				}
			}
			if atrust.IsPortalLoginURLForHost(resolvedLoc, portalHost) ||
				atrust.IsVerifyURLForHost(resolvedLoc, portalHost) {
				return nil, ErrVPNExpired
			}
		}
		if response.Request != nil && response.Request.URL != nil &&
			atrust.IsVerifyURLForHost(response.Request.URL.String(), portalHost) {
			return nil, ErrVPNExpired
		}
		if method == http.MethodPost &&
			(response.StatusCode == http.StatusTemporaryRedirect ||
				response.StatusCode == http.StatusPermanentRedirect) {
			return nil, errors.New("教务要求重新提交表单，已停止以避免重复提交")
		}
	}
	if response.Request != nil && response.Request.URL != nil &&
		atrust.IsPortalLoginURLForHost(response.Request.URL.String(), portalHost) {
		return nil, ErrVPNExpired
	}

	raw, err := io.ReadAll(io.LimitReader(response.Body, MaxBodyBytes))
	if err != nil {
		return nil, fmt.Errorf("读取教务响应失败：%w", err)
	}
	// 教务下发的 Cookie 已由 Jar 收集，落盘后图形界面可直接复用；
	// 若经过 /controller/v1/public/verify 静默续签了 sdp_user_token，同时落盘网关会话。
	if err := c.session.Save(); err != nil {
		return nil, fmt.Errorf("保存会话失败：%w", err)
	}
	if c.gateway != nil {
		_ = c.gateway.Save("")
	}

	contentType := response.Header.Get("Content-Type")
	decodedHTML := decodeBody(raw, contentType)
	if c.gateway != nil && response.Request != nil && response.Request.URL != nil {
		if jsVerify := atrust.ExtractVerifyJSRedirect(decodedHTML, response.Request.URL.String(), portalHost); jsVerify != "" {
			if method != http.MethodGet {
				return nil, ErrVPNExpired
			}
			// 跟进 WebProxy 返回的 HTTP 200 JS /verify 续签页以换取最新 sdp_user_token，再重试一次 GET。
			if verifyReq, vErr := http.NewRequestWithContext(ctx, http.MethodGet, jsVerify, nil); vErr == nil {
				verifyReq.Header.Set("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
				verifyReq.Header.Set("Accept-Language", "zh-CN,zh;q=0.9")
				verifyReq.Header.Set("User-Agent", userAgent)
				if verifyResp, vDoErr := c.http.Do(verifyReq); vDoErr == nil {
					_, _ = io.Copy(io.Discard, io.LimitReader(verifyResp.Body, MaxBodyBytes))
					_ = verifyResp.Body.Close()
					_ = c.gateway.Save("")
					if verifyResp.Request != nil && verifyResp.Request.URL != nil &&
						atrust.IsPortalLoginURLForHost(verifyResp.Request.URL.String(), portalHost) {
						return nil, ErrVPNExpired
					}
					if c.gateway.HasWebProxyToken() {
						retryReq, rErr := http.NewRequestWithContext(ctx, http.MethodGet, target.String(), nil)
						if rErr == nil {
							retryReq.Header.Set("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
							retryReq.Header.Set("Accept-Language", "zh-CN,zh;q=0.9")
							retryReq.Header.Set("User-Agent", userAgent)
							retryReq.Header.Set("X-Requested-With", "XMLHttpRequest")
							retryReq.Header.Set("Cache-Control", "no-cache")
							retryReq.Header.Set("Referer", c.base.String())
							for name, values := range header {
								for _, value := range values {
									retryReq.Header.Set(name, value)
								}
							}
							if retryResp, rDoErr := c.http.Do(retryReq); rDoErr == nil {
								defer func() { _ = retryResp.Body.Close() }()
								if retryResp.Request != nil && retryResp.Request.URL != nil &&
									atrust.IsPortalLoginURLForHost(retryResp.Request.URL.String(), portalHost) {
									return nil, ErrVPNExpired
								}
								if retryRaw, readErr := io.ReadAll(io.LimitReader(retryResp.Body, MaxBodyBytes)); readErr == nil {
									_ = c.session.Save()
									_ = c.gateway.Save("")
									retryCT := retryResp.Header.Get("Content-Type")
									retryHTML := decodeBody(retryRaw, retryCT)
									if atrust.LooksLikePortalShell(retryHTML) ||
										atrust.ExtractVerifyJSRedirect(retryHTML, retryResp.Request.URL.String(), portalHost) != "" {
										return nil, ErrVPNExpired
									}
									return &Response{
										Status:      retryResp.StatusCode,
										ContentType: retryCT,
										HTML:        retryHTML,
										Body:        retryRaw,
										URL:         retryResp.Request.URL.String(),
									}, nil
								}
							}
						}
					}
				}
			}
			return nil, ErrVPNExpired
		}
	}
	if atrust.LooksLikePortalShell(decodedHTML) {
		return nil, ErrVPNExpired
	}
	return &Response{
		Status:      response.StatusCode,
		ContentType: contentType,
		HTML:        decodedHTML,
		Body:        raw,
		URL:         response.Request.URL.String(),
	}, nil
}

// academicGatewayJar 把教务 Cookie 路由给 academic-session.json，把 aTrust 网关 Cookie 路由给 atrust-session.json。
type academicGatewayJar struct {
	academic     *Session
	gateway      *atrust.Session
	academicHost string
}

func (j *academicGatewayJar) SetCookies(u *url.URL, cookies []*http.Cookie) {
	if len(cookies) == 0 {
		return
	}
	var acad, gw []*http.Cookie
	reqHost := ""
	if u != nil {
		reqHost = strings.ToLower(u.Hostname())
	}
	portalHost := gatewayPortalHost(j.gateway)
	for _, ck := range cookies {
		if ck == nil || ck.Name == "" {
			continue
		}
		if isGatewayOnlyCookieName(ck.Name) || (reqHost != "" && strings.EqualFold(reqHost, portalHost)) {
			gw = append(gw, ck)
		} else if reqHost == "" || reqHost == j.academicHost {
			acad = append(acad, ck)
		} else if atrust.IsATrustHost(reqHost) {
			gw = append(gw, ck)
		}
	}
	if len(gw) > 0 && j.gateway != nil {
		j.gateway.SetCookies(u, gw)
	}
	if len(acad) > 0 && j.academic != nil {
		j.academic.SetCookies(u, acad)
	}
}

func (j *academicGatewayJar) Cookies(u *url.URL) []*http.Cookie {
	var gw, acad []*http.Cookie
	if j.gateway != nil {
		gw = j.gateway.Cookies(u)
	}
	if j.academic != nil && (u == nil || strings.EqualFold(u.Hostname(), j.academicHost)) {
		acad = j.academic.Cookies(u)
	}
	// 过滤掉学术 jar 中可能残留的旧版网关 Cookie，确保不会遮蔽新鲜的网关通票。
	seen := make(map[string]bool, len(gw)+len(acad))
	out := make([]*http.Cookie, 0, len(gw)+len(acad))
	for _, ck := range gw {
		if ck == nil {
			continue
		}
		if isGatewayOnlyCookieName(ck.Name) {
			seen[strings.ToLower(ck.Name)] = true
			out = append(out, ck)
		}
	}
	for _, ck := range acad {
		if ck == nil || isGatewayOnlyCookieName(ck.Name) {
			continue
		}
		key := strings.ToLower(ck.Name)
		if !seen[key] {
			seen[key] = true
			out = append(out, ck)
		}
	}
	for _, ck := range gw {
		if ck == nil {
			continue
		}
		key := strings.ToLower(ck.Name)
		if !seen[key] {
			seen[key] = true
			out = append(out, ck)
		}
	}
	return out
}

// resolve 把教务路径拼成绝对 URL。
//
// 与前端 resolveUrl 一致：无论传入什么形式（含带域名的绝对地址），
// 一律剥掉域名后挂到教务 /academic/ 下，避免被浏览器/客户端升级到 HTTPS。
func (c *Client) resolve(path string) *url.URL {
	clean := strings.TrimSpace(path)
	// 剥离当前教务地址、官方域名与 aTrust 代理域名的 origin：教务常返回带域名的绝对地址，
	// 而真正的目标 origin 由 c.base 决定，保留域名会把请求打到别的站点。
	lower := strings.ToLower(clean)
	prefixes := []string{
		strings.ToLower(c.base.Scheme + "://" + c.base.Host),
		"https://jwzx.hrbust.edu.cn",
		"http://jwzx.hrbust.edu.cn",
		"http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080",
		"https://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080",
		"http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn",
		"https://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn",
	}
	for _, prefix := range prefixes {
		if strings.HasPrefix(lower, prefix) {
			clean = clean[len(prefix):]
			lower = strings.ToLower(clean)
			break
		}
	}
	clean = strings.TrimLeft(clean, "/")
	clean = strings.TrimPrefix(clean, "academic/")

	// 查询串必须单独放进 RawQuery：直接塞进 Path 会被转义成 %3F，
	// 服务端拿到的路径就多出一段，教务只会回 404。
	pathPart := clean
	queryPart := ""
	if index := strings.IndexByte(clean, '?'); index >= 0 {
		pathPart = clean[:index]
		queryPart = clean[index+1:]
	}

	target := *c.base
	target.Path = "/academic/" + pathPart
	target.RawQuery = queryPart
	return &target
}

// decodeBody 按响应头与内容自适应解码。
func decodeBody(raw []byte, contentType string) string {
	lower := strings.ToLower(contentType)
	declaredGBK := strings.Contains(lower, "gbk") ||
		strings.Contains(lower, "gb2312") ||
		strings.Contains(lower, "gb18030")

	if declaredGBK {
		if text, err := decodeGBK(raw); err == nil {
			return text
		}
	}
	if utf8.Valid(raw) {
		return string(raw)
	}
	if text, err := decodeGBK(raw); err == nil {
		return text
	}
	return string(raw)
}

// decodeGBK 把 GBK 字节解码成 UTF-8 文本。
func decodeGBK(raw []byte) (string, error) {
	decoded, err := simplifiedchinese.GBK.NewDecoder().Bytes(raw)
	if err != nil {
		return "", err
	}
	return string(decoded), nil
}

// ---------- 登录页与会话判定 ----------

// commentBlockPattern 匹配 HTML 注释。
var commentBlockPattern = regexp.MustCompile(`(?s)<!--.*?-->`)

// scriptBlockPattern 匹配 script 标签及其内容。
var scriptBlockPattern = regexp.MustCompile(`(?is)<script\b[^>]*>.*?</script>`)

// tagAnyPattern 匹配任意标签。
var tagAnyPattern = regexp.MustCompile(`<[^>]*>`)

// loginFormPattern 匹配登录表单。
var loginFormPattern = regexp.MustCompile(`(?i)<form\b[^>]*\baction\s*=\s*["'][^"']*j_acegi_security_check`)

// captchaInputPattern 匹配验证码输入框。
var captchaInputPattern = regexp.MustCompile(`(?i)<input\b[^>]*\bname\s*=\s*["']j_captcha["']`)

// isSameOriginLoginPage 判断重定向目标是否为当前教务同源下的 login.jsp（兼容 ;jsessionid=）。
func isSameOriginLoginPage(target, base *url.URL) bool {
	if target == nil || base == nil {
		return false
	}
	if !strings.EqualFold(target.Scheme, base.Scheme) || !strings.EqualFold(target.Host, base.Host) {
		return false
	}
	cleanPath := strings.ToLower(strings.Split(target.Path, ";")[0])
	return strings.HasPrefix(cleanPath, "/academic/") && strings.HasSuffix(cleanPath, "/login.jsp")
}

// isLoginPage 判断响应是否为登录页（与 client.js 的 isLoginPage 一致）。
func isLoginPage(source string) bool {
	if source == "" {
		return false
	}
	content := commentBlockPattern.ReplaceAllString(source, "")
	content = scriptBlockPattern.ReplaceAllString(content, "")
	if loginFormPattern.MatchString(content) || captchaInputPattern.MatchString(content) {
		return true
	}
	prompt := ParseUrupError(content)
	return (prompt != nil && strings.TrimRight(prompt.Code, "！!") == "请重新登录") ||
		strings.Contains(content, "登录信息失效")
}

// loginFailureMarkers 是登录失败页面的特征串。
var loginFailureMarkers = []string{
	"badCredentials", "密码错误", "用户名不存在", "验证码错误", "Bad credentials", "用户不存在",
}

// visibleText 去掉注释 / 脚本 / 样式与标签，只留可读文本。
func visibleText(source string) string {
	text := commentBlockPattern.ReplaceAllString(source, " ")
	text = scriptBlockPattern.ReplaceAllString(text, " ")
	text = styleBlockPattern.ReplaceAllString(text, " ")
	text = tagAnyPattern.ReplaceAllString(text, " ")
	return strings.Join(strings.Fields(text), " ")
}

// styleBlockPattern 匹配 style 标签及其内容。
var styleBlockPattern = regexp.MustCompile(`(?is)<style\b[^>]*>.*?</style>`)

// 登录失败原因的模式（顺序与 client.js 的 parseLoginFailureReason 一致）。
var (
	lockedPattern      = regexp.MustCompile(`锁定|已冻结|已禁用|accountLocked`)
	noSuchUserPattern  = regexp.MustCompile(`用户不存在|学号不存在|用户名不存在`)
	badCaptchaPattern  = regexp.MustCompile(`验证码\s*(?:输入|校验|验证)?\s*(?:错误|已?过期|失效|不正确|无效)|captcha\s*(invalid|incorrect|expired)`)
	badPasswordPattern = regexp.MustCompile(`密码\s*(?:输入)?\s*(?:错误|不正确|无效)|badCredentials|Bad credentials`)
)

// loginFailureReason 从失败页提取中文原因。
func loginFailureReason(source string) string {
	text := visibleText(source)
	switch {
	case lockedPattern.MatchString(text):
		return "账号已被系统锁定，请稍后再试"
	case noSuchUserPattern.MatchString(text):
		return "该学号不存在"
	case badCaptchaPattern.MatchString(text):
		return "验证码错误或已过期，请刷新重试"
	case badPasswordPattern.MatchString(text):
		return "学号或密码错误"
	default:
		return "登录失败，请检查学号与密码"
	}
}
