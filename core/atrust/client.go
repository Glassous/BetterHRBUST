package atrust

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"regexp"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"golang.org/x/net/html"
)

// RequestTimeout 是单个 aTrust / CAS 请求的默认超时时间。
const RequestTimeout = 25 * time.Second

// MaxResponseBytes 是单次 HTML/JSON/验证码响应的读取上限。
const MaxResponseBytes = 4 << 20

// LoginStatus 表示 aTrust 无客户端登录流程的当前状态。
type LoginStatus string

const (
	// StatusDone 表示已完成 CAS + aTrust 校验并换取到 WebProxy 通票。
	StatusDone LoginStatus = "done"
	// StatusNeedCaptcha 表示统一身份认证要求输入图片验证码。
	StatusNeedCaptcha LoginStatus = "need_captcha"
	// StatusNeedMFA 表示统一身份认证要求二次认证（当前原生支持短信验证码 reAuthType=3）。
	StatusNeedMFA LoginStatus = "need_mfa"
	// StatusFallbackBrowser 表示遇到非短信多因子或门户要求额外交互，需改用浏览器登录兜底。
	StatusFallbackBrowser LoginStatus = "fallback_browser"
)

// LoginChallenge 保存 CAS 登录表单的动态参数（盐、execution、lt）。
type LoginChallenge struct {
	ServiceURL                   string `json:"serviceUrl"`
	LoginURL                     string `json:"loginUrl"`
	Salt                         string `json:"salt"`
	Execution                    string `json:"execution"`
	LT                           string `json:"lt,omitempty"`
	AlreadyRedirectedCallbackURL string `json:"alreadyRedirectedCallbackUrl,omitempty"`
}

// MFAChallenge 保存统一身份认证二次验证（reAuthCheck）上下文。
type MFAChallenge struct {
	Service          string `json:"service"`
	ReAuthType       string `json:"reAuthType"`
	IsMultifactor    string `json:"isMultifactor"`
	Username         string `json:"username"`
	MaskedPhone      string `json:"maskedPhone,omitempty"`
	SupportedSMS     bool   `json:"supportedSms"`
	AuthCodeTypeName string `json:"authCodeTypeName"`
	ViewURL          string `json:"viewUrl"`
	Execution        string `json:"execution,omitempty"`
	LT               string `json:"lt,omitempty"`
	IsSleepAccount   string `json:"isSleepAccount,omitempty"`
}

// SMSResult 表示触发短信验证码下发的结果。
type SMSResult struct {
	Mobile          string `json:"mobile,omitempty"`
	Message         string `json:"message"`
	CooldownSeconds int    `json:"cooldownSeconds"`
}

// OnlineInfo 表示 aTrust 门户在线状态。
type OnlineInfo struct {
	IsOnline    bool   `json:"isOnline"`
	HasWebProxy bool   `json:"hasWebProxy"`
	Username    string `json:"username,omitempty"`
	DisplayName string `json:"displayName,omitempty"`
}

// LoginOutcome 是提交账号密码或短信验证码后的统一结果。
type LoginOutcome struct {
	Status             LoginStatus     `json:"status"`
	Message            string          `json:"message,omitempty"`
	Challenge          *LoginChallenge `json:"challenge,omitempty"`
	MFA                *MFAChallenge   `json:"mfa,omitempty"`
	CaptchaImage       []byte          `json:"-"`
	CaptchaContentType string          `json:"captchaContentType,omitempty"`
	PortalURL          string          `json:"portalUrl,omitempty"`
	Online             *OnlineInfo     `json:"online,omitempty"`
}

// ClientConfig 允许覆写服务端点与 HTTP Transport（主要用于单元测试）。
type ClientConfig struct {
	PortalOrigin string
	CASOrigin    string
	AcademicBase string
	CASDomain    string
	Source       string
	Transport    http.RoundTripper
	Timeout      time.Duration
}

// Client 实现哈理工 aTrust 2.0 无客户端（WebProxy）协议状态机。
type Client struct {
	session         *Session
	portalOrigin    string
	portalScheme    string
	portalHost      string
	portalAuthority string
	casOrigin       string
	casScheme       string
	casAuthority    string
	academicBase    string
	academicHost    string
	casDomain       string
	source          string

	casJar     *memoryJar
	jar        *compositeJar
	noRedirect *http.Client
}

// NewClient 使用默认哈理工端点构造 aTrust 客户端。
func NewClient(session *Session, source string) *Client {
	return NewClientWithConfig(session, ClientConfig{Source: source})
}

// NewClientWithConfig 使用指定配置构造 aTrust 客户端。
func NewClientWithConfig(session *Session, cfg ClientConfig) *Client {
	if session == nil {
		session = OpenSession("", nil)
	}
	portalOrigin := strings.TrimRight(strings.TrimSpace(cfg.PortalOrigin), "/")
	if portalOrigin == "" {
		portalOrigin = DefaultPortalOrigin
	}
	casOrigin := strings.TrimRight(strings.TrimSpace(cfg.CASOrigin), "/")
	if casOrigin == "" {
		casOrigin = DefaultCASOrigin
	}
	academicBase := strings.TrimSpace(cfg.AcademicBase)
	if academicBase == "" {
		academicBase = DefaultAcademicBaseURL
	}
	if !strings.HasSuffix(academicBase, "/") {
		academicBase += "/"
	}
	casDomain := strings.TrimSpace(cfg.CASDomain)
	if casDomain == "" {
		casDomain = DefaultCASDomain
	}
	source := strings.TrimSpace(cfg.Source)
	if source == "" {
		source = "core"
	}
	timeout := cfg.Timeout
	if timeout <= 0 {
		timeout = RequestTimeout
	}

	portalScheme := schemeFromRawURL(portalOrigin)
	portalHost := hostFromRawURL(portalOrigin)
	portalAuthority := authorityFromRawURL(portalOrigin)
	casScheme := schemeFromRawURL(casOrigin)
	casAuthority := authorityFromRawURL(casOrigin)
	academicHost := hostFromRawURL(academicBase)
	if strings.TrimSpace(cfg.PortalOrigin) != "" || strings.TrimSpace(cfg.AcademicBase) != "" {
		session.SetEndpoints(portalOrigin, academicBase)
	}
	casJar := newMemoryJar()
	jar := &compositeJar{gateway: session, ephemeral: casJar, portalHost: portalHost}

	return &Client{
		session:         session,
		portalOrigin:    portalOrigin,
		portalScheme:    portalScheme,
		portalHost:      portalHost,
		portalAuthority: portalAuthority,
		casOrigin:       casOrigin,
		casScheme:       casScheme,
		casAuthority:    casAuthority,
		academicBase:    academicBase,
		academicHost:    academicHost,
		casDomain:       casDomain,
		source:          source,
		casJar:          casJar,
		jar:             jar,
		noRedirect: &http.Client{
			Timeout:   timeout,
			Jar:       jar,
			Transport: cfg.Transport,
			CheckRedirect: func(_ *http.Request, _ []*http.Request) error {
				return http.ErrUseLastResponse
			},
		},
	}
}

// Session 返回绑定的持久化网关会话。
func (c *Client) Session() *Session { return c.session }

// PortalOrigin 返回当前 aTrust 门户根地址。
func (c *Client) PortalOrigin() string { return c.portalOrigin }

// AcademicBaseURL 返回当前 aTrust 教务根地址。
func (c *Client) AcademicBaseURL() string { return c.academicBase }

// serviceURL 生成 CAS service 参数。
// 生产默认地址保持与官方 casLogin 完全一致的 :443 形式：
// https://atrust.hrbust.edu.cn:443/passport/v1/auth/cas?sfDomain=cas98874
func (c *Client) serviceURL() string {
	return CASServiceURL(c.portalOrigin, c.casDomain)
}

func (c *Client) isPortalURL(u *url.URL) bool {
	if u == nil {
		return false
	}
	scheme := strings.ToLower(u.Scheme)
	auth := effectiveAuthority(u)
	if c.portalAuthority != "" && c.portalScheme != "" {
		return scheme == c.portalScheme && strings.EqualFold(auth, c.portalAuthority)
	}
	return scheme == "https" && strings.EqualFold(auth, DefaultPortalHost+":443")
}

func (c *Client) isCASURL(u *url.URL) bool {
	if u == nil || c.casAuthority == "" || c.casScheme == "" {
		return false
	}
	return strings.ToLower(u.Scheme) == c.casScheme &&
		strings.EqualFold(effectiveAuthority(u), c.casAuthority)
}

func (c *Client) isPortalLoginRedirect(raw string) bool {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil || !c.isPortalURL(u) {
		return false
	}
	return isPortalLoginPath(u)
}

func isPortalLoginPath(u *url.URL) bool {
	if u == nil {
		return false
	}
	path := strings.ToLower(u.Path)
	if strings.HasPrefix(path, "/portal/shortcut.html") {
		q := u.Query()
		// 门户回调失败错误页（type=common_error）单独透传具体原因，不按普通登录页处理
		if strings.EqualFold(q.Get("type"), "common_error") || q.Get("err_info") != "" {
			return false
		}
		dest := strings.ToLower(q.Get("dest"))
		if strings.Contains(dest, "login") {
			return true
		}
		if q.Get("appUrl") != "" && q.Get("source") == "" {
			return true
		}
	}
	return path == "/portal" || path == "/portal/" || strings.HasPrefix(path, "/portal/index.html")
}

// portalCommonError 解析 aTrust 门户回调失败跳转中的 err_info 与 query 错误码。
func portalCommonError(u *url.URL) (string, bool) {
	if u == nil {
		return "", false
	}
	q := u.Query()
	rawInfo := strings.TrimSpace(q.Get("err_info"))
	isCommonErr := strings.EqualFold(strings.TrimSpace(q.Get("type")), "common_error") || rawInfo != ""
	if !isCommonErr {
		return "", false
	}
	var info struct {
		ErrorTitle   string `json:"errorTitle"`
		ErrorMessage string `json:"errorMessage"`
		ErrorCode    int    `json:"errorCode"`
	}
	_ = json.Unmarshal([]byte(rawInfo), &info)
	title := strings.TrimSpace(info.ErrorTitle)
	msg := strings.TrimSpace(info.ErrorMessage)
	var b strings.Builder
	b.WriteString("aTrust 认证失败")
	if title != "" {
		b.WriteString("：" + title)
	}
	if msg != "" && msg != title {
		b.WriteString("（" + msg + "）")
	}
	if info.ErrorCode != 0 {
		b.WriteString(fmt.Sprintf(" [错误码 %d]", info.ErrorCode))
	}
	if title == "" && msg == "" {
		if code := strings.TrimSpace(q.Get("err_code")); code != "" {
			b.WriteString("（错误码 " + code + "）")
		}
	}
	return b.String(), true
}

func jsonBusinessError(body []byte) (int, string, bool) {
	trimmed := bytes.TrimSpace(body)
	if len(trimmed) == 0 || trimmed[0] != '{' {
		return 0, "", false
	}
	var payload struct {
		Code    *int   `json:"code"`
		Message string `json:"message"`
	}
	if err := json.Unmarshal(trimmed, &payload); err != nil || payload.Code == nil || *payload.Code == 0 {
		return 0, "", false
	}
	return *payload.Code, strings.TrimSpace(payload.Message), true
}

func extractCSRFToken(body []byte, resp *http.Response) string {
	var payload struct {
		Data struct {
			CSRFToken string `json:"csrfToken"`
			Security  struct {
				CSRFToken string `json:"csrfToken"`
			} `json:"security"`
		} `json:"data"`
	}
	if err := json.Unmarshal(body, &payload); err == nil {
		if tok := strings.TrimSpace(payload.Data.Security.CSRFToken); tok != "" {
			return tok
		}
		if tok := strings.TrimSpace(payload.Data.CSRFToken); tok != "" {
			return tok
		}
	}
	if resp != nil {
		if tok := strings.TrimSpace(resp.Header.Get("x-csrf-token")); tok != "" {
			return tok
		}
	}
	return ""
}

func (c *Client) gatewayAPIURL(pathAndQuery string) string {
	base, err := url.Parse(c.portalOrigin + pathAndQuery)
	if err != nil {
		return c.portalOrigin + pathAndQuery
	}
	q := base.Query()
	if q.Get("clientType") == "" {
		q.Set("clientType", BrowserClientType)
	}
	if q.Get("platform") == "" {
		q.Set("platform", "Windows")
	}
	if q.Get("lang") == "" {
		q.Set("lang", "zh-CN")
	}
	base.RawQuery = q.Encode()
	return base.String()
}

func (c *Client) gatewayAPIHeaders(csrf string) map[string]string {
	h := map[string]string{
		"x-sdp-traceid": c.currentTraceID(),
		"Referer":       c.portalOrigin + "/portal/shortcut.html",
		"Accept":        "application/json, text/plain, */*",
	}
	if strings.TrimSpace(csrf) != "" {
		h["x-csrf-token"] = strings.TrimSpace(csrf)
	}
	return h
}

func ensureServiceQuery(rawURL, service string) string {
	u, err := url.Parse(strings.TrimSpace(rawURL))
	if err != nil {
		return rawURL
	}
	service = strings.TrimSpace(service)
	if service != "" {
		q := u.Query()
		if q.Get("service") != service {
			q.Set("service", service)
			u.RawQuery = q.Encode()
		}
	}
	return u.String()
}

func (c *Client) isVerifyRedirect(raw string) bool {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil || !c.isPortalURL(u) {
		return false
	}
	return strings.HasPrefix(strings.ToLower(u.Path), "/controller/v1/public/verify")
}

// BeginLogin 初始化一次全新的 aTrust + CAS 登录流程，获取加密盐与表单 execution。
func (c *Client) BeginLogin(ctx context.Context) (*LoginChallenge, error) {
	c.casJar.Clear()
	c.jar.setPortalStaging(true)
	defer c.jar.setPortalStaging(false)

	// 1. 预热门户 authConfig（初始化前置 trace / csrf，暂存在内存 casJar 中，不污染持久化会话）
	initURL := fmt.Sprintf(
		"%s/passport/v1/public/authConfig?needTicket=1&clientType=%s&platform=Windows&lang=zh-CN",
		c.portalOrigin, BrowserClientType,
	)
	if _, _, err := c.doRaw(ctx, http.MethodGet, initURL, nil, map[string]string{
		"x-sdp-traceid": randomTraceID(),
		"Accept":        "application/json, text/plain, */*",
	}); err != nil {
		return nil, fmt.Errorf("无法连接校园 VPN 门户（%s）：%w", c.portalHost, err)
	}

	// 2. 直连 HTTPS 统一身份认证页，避免经过明文 :1080 代理提交密码
	svc := c.serviceURL()
	loginURL := fmt.Sprintf("%s/authserver/login?service=%s", c.casOrigin, url.QueryEscape(svc))
	resp, body, err := c.doRaw(ctx, http.MethodGet, loginURL, nil, map[string]string{
		"Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
	})
	if err != nil {
		return nil, fmt.Errorf("无法连接统一身份认证中心（%s）：%w", hostFromRawURL(c.casOrigin), err)
	}
	if isRedirectStatus(resp.StatusCode) {
		if loc := strings.TrimSpace(resp.Header.Get("Location")); loc != "" {
			if resolved, rErr := resolveLocation(loginURL, loc); rErr == nil && resolved != "" {
				return &LoginChallenge{
					ServiceURL:                   svc,
					LoginURL:                     loginURL,
					AlreadyRedirectedCallbackURL: resolved,
				}, nil
			}
		}
	}
	if resp.StatusCode >= 400 {
		return nil, fmt.Errorf("统一身份认证登录页返回异常（HTTP %d）", resp.StatusCode)
	}
	ch, err := parseCASLoginPage(string(body), svc, loginURL)
	if err != nil {
		return nil, err
	}
	return ch, nil
}

// CheckNeedCaptcha 查询指定学工号当前是否需要输入统一身份认证图片验证码。
// 需要时会自动拉取验证码图片字节一并返回。
func (c *Client) CheckNeedCaptcha(ctx context.Context, username string) (bool, []byte, string, error) {
	user := strings.TrimSpace(username)
	if user == "" {
		return false, nil, "", nil
	}
	endpoint := fmt.Sprintf(
		"%s/authserver/checkNeedCaptcha.htl?username=%s&_=%d",
		c.casOrigin, url.QueryEscape(user), time.Now().UnixMilli(),
	)
	resp, body, err := c.doRaw(ctx, http.MethodGet, endpoint, nil, map[string]string{
		"X-Requested-With": "XMLHttpRequest",
		"Accept":           "application/json, text/javascript, */*; q=0.01",
	})
	if err != nil {
		return false, nil, "", err
	}
	if resp.StatusCode >= 400 {
		return false, nil, "", nil
	}
	var parsed struct {
		IsNeed bool `json:"isNeed"`
	}
	if err := json.Unmarshal(body, &parsed); err != nil || !parsed.IsNeed {
		return false, nil, "", nil
	}
	img, ct, err := c.FetchCaptcha(ctx)
	if err != nil {
		return true, nil, "", err
	}
	return true, img, ct, nil
}

// FetchCaptcha 拉取统一身份认证图片验证码（JPEG/PNG）。
func (c *Client) FetchCaptcha(ctx context.Context) ([]byte, string, error) {
	endpoint := fmt.Sprintf("%s/authserver/getCaptcha.htl?_t=%d", c.casOrigin, time.Now().UnixMilli())
	resp, body, err := c.doRaw(ctx, http.MethodGet, endpoint, nil, map[string]string{
		"Accept": "image/avif,image/webp,image/apng,image/*,*/*;q=0.8",
	})
	if err != nil {
		return nil, "", fmt.Errorf("获取统一身份认证验证码失败：%w", err)
	}
	if resp.StatusCode >= 400 || len(body) == 0 {
		return nil, "", fmt.Errorf("获取统一身份认证验证码失败（HTTP %d）", resp.StatusCode)
	}
	ct := strings.TrimSpace(resp.Header.Get("Content-Type"))
	if ct == "" {
		ct = http.DetectContentType(body)
	}
	return body, ct, nil
}

// SubmitPassword 向统一身份认证提交学工号与密码（必要时带图片验证码）。
//
// 根据认证中心返回，可能直接完成 aTrust 登录（StatusDone）、要求图片验证码（StatusNeedCaptcha）、
// 进入短信二次验证（StatusNeedMFA）或提示浏览器兜底（StatusFallbackBrowser）。
func (c *Client) SubmitPassword(
	ctx context.Context,
	challenge *LoginChallenge,
	username, password, captcha string,
) (*LoginOutcome, error) {
	user := strings.TrimSpace(username)
	if user == "" {
		return nil, errors.New("请输入统一身份认证学工号")
	}
	if password == "" {
		return nil, errors.New("请输入统一身份认证密码")
	}
	if challenge == nil || (challenge.Execution == "" && challenge.AlreadyRedirectedCallbackURL == "") {
		var err error
		challenge, err = c.BeginLogin(ctx)
		if err != nil {
			return nil, err
		}
	}
	chCopy := *challenge
	chCopy.ServiceURL = nonEmptyStr(strings.TrimSpace(chCopy.ServiceURL), c.serviceURL())
	chCopy.LoginURL = ensureServiceQuery(chCopy.LoginURL, chCopy.ServiceURL)
	challenge = &chCopy
	if strings.TrimSpace(challenge.AlreadyRedirectedCallbackURL) != "" {
		c.jar.setPortalStaging(true)
		defer c.jar.setPortalStaging(false)
		return c.followCASRedirect(ctx, challenge.LoginURL, challenge.AlreadyRedirectedCallbackURL, challenge.ServiceURL, user)
	}
	trimmedCaptcha := strings.TrimSpace(captcha)

	// 提交前先查询验证码要求，避免在需要验证码时先发一次空验证码请求，白白消耗 execution 与失败次数。
	if trimmedCaptcha == "" {
		if need, img, ct, checkErr := c.CheckNeedCaptcha(ctx, user); checkErr == nil && need {
			msg := "统一身份认证需要输入图片验证码"
			return &LoginOutcome{
				Status:             StatusNeedCaptcha,
				Message:            msg,
				Challenge:          challenge,
				CaptchaImage:       img,
				CaptchaContentType: ct,
			}, nil
		}
	}

	encryptedPwd, err := EncryptCASPassword(password, challenge.Salt)
	if err != nil {
		return nil, err
	}
	form := url.Values{}
	form.Set("username", user)
	form.Set("password", encryptedPwd)
	form.Set("captcha", trimmedCaptcha)
	form.Set("_eventId", "submit")
	form.Set("cllt", "userNameLogin")
	form.Set("dllt", "generalLogin")
	form.Set("lt", challenge.LT)
	form.Set("execution", challenge.Execution)

	resp, body, err := c.doRaw(ctx, http.MethodPost, challenge.LoginURL, strings.NewReader(form.Encode()), map[string]string{
		"Content-Type": "application/x-www-form-urlencoded",
		"Origin":       c.casOrigin,
		"Referer":      challenge.LoginURL,
		"Accept":       "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
	})
	if err != nil {
		return nil, fmt.Errorf("提交统一身份认证失败：%w", err)
	}

	if isRedirectStatus(resp.StatusCode) {
		return c.followCASRedirect(ctx, challenge.LoginURL, resp.Header.Get("Location"), challenge.ServiceURL, user)
	}

	// 停留在 CAS 登录页：提取错误文案与刷新后的 execution / salt
	htmlText := string(body)
	refreshed, parseErr := parseCASLoginPage(htmlText, challenge.ServiceURL, challenge.LoginURL)
	if parseErr != nil {
		refreshed = challenge
	}
	errTip := extractCASErrorTip(htmlText)

	// 判断是否需要图片验证码
	var (
		needCaptcha bool
		capImg      []byte
		capCT       string
		capErr      error
	)
	if strings.Contains(errTip, "验证码") {
		needCaptcha = true
		capImg, capCT, capErr = c.FetchCaptcha(ctx)
	} else if need, img, ct, checkErr := c.CheckNeedCaptcha(ctx, user); need {
		needCaptcha = true
		capImg, capCT, capErr = img, ct, checkErr
	}
	if needCaptcha {
		msg := errTip
		if msg == "" {
			msg = "统一身份认证需要输入图片验证码"
		}
		if capErr != nil && len(capImg) == 0 {
			msg = msg + "（获取验证码图片失败：" + capErr.Error() + "）"
		}
		return &LoginOutcome{
			Status:             StatusNeedCaptcha,
			Message:            msg,
			Challenge:          refreshed,
			CaptchaImage:       capImg,
			CaptchaContentType: capCT,
		}, nil
	}

	if errTip == "" {
		errTip = fmt.Sprintf("统一身份认证登录失败（HTTP %d），请检查学工号与密码", resp.StatusCode)
	}
	return &LoginOutcome{
		Status:    "",
		Message:   errTip,
		Challenge: refreshed,
	}, errors.New(errTip)
}

func (c *Client) followCASRedirect(
	ctx context.Context,
	baseURL, location, serviceURL, username string,
) (*LoginOutcome, error) {
	currentBase := baseURL
	nextLoc := strings.TrimSpace(location)
	seen := make(map[string]bool)
	for hop := 0; hop < 8 && nextLoc != ""; hop++ {
		resolved, err := resolveLocation(currentBase, nextLoc)
		if err != nil {
			return nil, fmt.Errorf("解析认证跳转地址失败：%w", err)
		}
		if seen[resolved] {
			break
		}
		seen[resolved] = true
		parsed, err := url.Parse(resolved)
		if err != nil {
			return nil, fmt.Errorf("解析认证跳转地址失败：%w", err)
		}
		lowerPath := strings.ToLower(parsed.Path)
		isPortal := c.isPortalURL(parsed)
		isCAS := c.isCASURL(parsed)

		// 安全约束：仅允许在 CAS 与 aTrust 门户精确 origin（scheme+host+port）之间跟进跳转，
		// 拒绝 HTTP 降级、外域及任意泛域名子站重定向。
		if !isPortal && !isCAS {
			return &LoginOutcome{
				Status:    StatusFallbackBrowser,
				Message:   fmt.Sprintf("统一身份认证跳转至非预期地址（%s），请改用内置浏览器完成登录", parsed.Hostname()),
				PortalURL: c.portalOrigin,
			}, nil
		}

		if isPortal {
			if msg, ok := portalCommonError(parsed); ok {
				return nil, errors.New(msg)
			}
		}
		// 命中统一身份认证二次认证页面（reAuthCheck）
		if isCAS && strings.Contains(lowerPath, "/reauthcheck/") {
			return c.loadMFAChallenge(ctx, resolved, serviceURL, username)
		}
		// 命中 aTrust CAS 回调（携带 ticket=ST-...）
		if isPortal && strings.HasPrefix(lowerPath, "/passport/v1/auth/cas") {
			return c.completeATrustCallback(ctx, resolved, username)
		}
		// CAS 重定向回登录页（如 execution 过期/重放 exception.message，或登录流程被重置）
		if isCAS && strings.HasPrefix(lowerPath, "/authserver/login") {
			return c.recoverCASLoginBounce(ctx, resolved, serviceURL, username)
		}
		// 否则继续跟进同源 CAS / 门户中间跳转
		resp, _, err := c.doRaw(ctx, http.MethodGet, resolved, nil, map[string]string{
			"Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
		})
		if err != nil {
			return nil, fmt.Errorf("跟进统一身份认证跳转失败：%w", err)
		}
		if !isRedirectStatus(resp.StatusCode) {
			if isPortal {
				if _, ok := portalCommonError(parsed); ok {
					msg, _ := portalCommonError(parsed)
					return nil, errors.New(msg)
				}
				if c.isPortalLoginRedirect(resolved) {
					return nil, ErrVPNExpired
				}
			}
			break
		}
		currentBase = resolved
		nextLoc = strings.TrimSpace(resp.Header.Get("Location"))
	}
	return &LoginOutcome{
		Status:    StatusFallbackBrowser,
		Message:   "统一身份认证跳转至未预期的验证页，请改用浏览器登录 aTrust",
		PortalURL: c.portalOrigin,
	}, nil
}

// recoverCASLoginBounce 处理 CAS 302 跳回 /authserver/login 的情况（常见于 execution 过期/重放）。
// 若 CAS 已建立会话并继续 302 带 ticket 跳转，则继续跟进；否则解析最新表单参数并按需刷新验证码。
func (c *Client) recoverCASLoginBounce(
	ctx context.Context,
	loginPageURL, serviceURL, username string,
) (*LoginOutcome, error) {
	parsed, _ := url.Parse(loginPageURL)
	exceptionMsg := ""
	if parsed != nil {
		exceptionMsg = strings.TrimSpace(parsed.Query().Get("exception.message"))
		if exceptionMsg != "" {
			// 重放错误页 URL 通常不带最新 service 参数，恢复表单提交地址时补齐官方 service。
			cleanURL := *parsed
			q := cleanURL.Query()
			q.Del("exception.message")
			cleanURL.RawQuery = q.Encode()
			loginPageURL = cleanURL.String()
		}
	}

	resp, body, err := c.doRaw(ctx, http.MethodGet, loginPageURL, nil, map[string]string{
		"Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
	})
	if err != nil {
		return nil, fmt.Errorf("刷新统一身份认证登录状态失败：%w", err)
	}
	if isRedirectStatus(resp.StatusCode) && strings.TrimSpace(resp.Header.Get("Location")) != "" {
		loc := strings.TrimSpace(resp.Header.Get("Location"))
		if next, err := resolveLocation(loginPageURL, loc); err == nil {
			if u, err := url.Parse(next); err == nil && c.isCASURL(u) && strings.HasPrefix(strings.ToLower(u.Path), "/authserver/login") {
				// 避免登录页自跳转造成无限递归，落入下方表单刷新/报错逻辑。
			} else {
				return c.followCASRedirect(ctx, loginPageURL, loc, serviceURL, username)
			}
		}
	}

	htmlText := string(body)
	refreshed, parseErr := parseCASLoginPage(htmlText, serviceURL, loginPageURL)
	if parseErr != nil {
		return nil, fmt.Errorf("统一身份认证会话已失效且无法刷新登录表单：%v", parseErr)
	}
	errTip := extractCASErrorTip(htmlText)
	msg := errTip
	if msg == "" && exceptionMsg != "" {
		if len([]rune(exceptionMsg)) > 160 {
			exceptionMsg = string([]rune(exceptionMsg)[:160]) + "…"
		}
		msg = "统一身份认证登录会话已失效（" + exceptionMsg + "），请重新提交"
	}
	if msg == "" {
		msg = "统一身份认证会话已过期，请重新提交学工号与密码"
	}

	needCap := strings.Contains(msg, "验证码")
	var capImg []byte
	var capCT string
	if needCap {
		img, ct, capErr := c.FetchCaptcha(ctx)
		if capErr == nil {
			capImg, capCT = img, ct
		}
	} else if need, img, ct, checkErr := c.CheckNeedCaptcha(ctx, username); checkErr == nil && need {
		needCap = true
		capImg, capCT = img, ct
	}
	if needCap {
		if len(capImg) == 0 {
			msg += "（获取验证码图片失败，请稍后重试）"
		}
		return &LoginOutcome{
			Status:             StatusNeedCaptcha,
			Message:            msg,
			Challenge:          refreshed,
			CaptchaImage:       capImg,
			CaptchaContentType: capCT,
		}, nil
	}
	return &LoginOutcome{
		Message:   msg,
		Challenge: refreshed,
	}, errors.New(msg)
}

func (c *Client) loadMFAChallenge(
	ctx context.Context,
	viewURL, fallbackService, username string,
) (*LoginOutcome, error) {
	resp, body, err := c.doRaw(ctx, http.MethodGet, viewURL, nil, map[string]string{
		"Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
	})
	if err != nil {
		return nil, fmt.Errorf("加载二次验证页面失败：%w", err)
	}
	if resp.StatusCode >= 400 {
		return nil, fmt.Errorf("二次验证页面返回异常（HTTP %d）", resp.StatusCode)
	}
	mfa := parseReAuthPage(string(body), viewURL, fallbackService, username)
	if !mfa.SupportedSMS {
		return &LoginOutcome{
			Status:    StatusFallbackBrowser,
			Message:   fmt.Sprintf("当前账号触发了非短信二次验证（类型 %s），请改用内置浏览器完成 aTrust 登录", nonEmptyStr(mfa.ReAuthType, "未知")),
			MFA:       mfa,
			PortalURL: c.portalOrigin,
		}, nil
	}
	return &LoginOutcome{
		Status:  StatusNeedMFA,
		Message: "统一身份认证要求短信验证码二次验证",
		MFA:     mfa,
	}, nil
}

// SendSMSCode 向统一身份认证请求发送二次验证短信验证码。
func (c *Client) SendSMSCode(ctx context.Context, mfa *MFAChallenge) (*SMSResult, error) {
	if mfa == nil || strings.TrimSpace(mfa.Username) == "" {
		return nil, errors.New("缺少二次验证上下文，请先重新提交账号密码")
	}
	if !mfa.SupportedSMS {
		return nil, errors.New("当前二次验证方式不是短信验证码，请改用浏览器登录")
	}
	authCodeType := strings.TrimSpace(mfa.AuthCodeTypeName)
	if authCodeType == "" {
		authCodeType = "reAuthDynamicCodeType"
	}
	form := url.Values{}
	form.Set("userName", strings.TrimSpace(mfa.Username))
	form.Set("authCodeTypeName", authCodeType)
	if strings.TrimSpace(mfa.Execution) != "" {
		form.Set("execution", strings.TrimSpace(mfa.Execution))
	}
	if strings.TrimSpace(mfa.LT) != "" {
		form.Set("lt", strings.TrimSpace(mfa.LT))
	}

	endpoint := c.casOrigin + "/authserver/dynamicCode/getDynamicCodeByReauth.do"
	resp, body, err := c.doRaw(ctx, http.MethodPost, endpoint, strings.NewReader(form.Encode()), map[string]string{
		"Content-Type":     "application/x-www-form-urlencoded; charset=UTF-8",
		"X-Requested-With": "XMLHttpRequest",
		"Origin":           c.casOrigin,
		"Referer":          nonEmptyStr(mfa.ViewURL, c.casOrigin+"/authserver/reAuthCheck/reAuthLoginView.do"),
		"Accept":           "application/json, text/javascript, */*; q=0.01",
	})
	if err != nil {
		return nil, fmt.Errorf("请求发送短信验证码失败：%w", err)
	}
	if resp.StatusCode >= 400 {
		return nil, fmt.Errorf("短信验证码接口返回异常（HTTP %d）", resp.StatusCode)
	}
	var payload struct {
		Res           string `json:"res"`
		Mobile        string `json:"mobile"`
		ReturnMessage string `json:"returnMessage"`
		Message       string `json:"msg"`
		CodeTime      int    `json:"codeTime"`
	}
	if err := json.Unmarshal(body, &payload); err != nil {
		snippet := strings.TrimSpace(string(body))
		if len([]rune(snippet)) > 160 {
			snippet = string([]rune(snippet)[:160]) + "…"
		}
		return nil, fmt.Errorf("解析短信接口响应失败（HTTP %d，响应：%s）", resp.StatusCode, snippet)
	}
	res := strings.ToLower(strings.TrimSpace(payload.Res))
	if res != "success" && res != "ok" && res != "true" && res != "1" {
		msg := nonEmptyStr(strings.TrimSpace(payload.ReturnMessage), strings.TrimSpace(payload.Message))
		if msg == "" {
			msg = "短信验证码发送失败，请稍后重试"
		}
		if res != "" {
			msg += "（res=" + res + "）"
		}
		return nil, errors.New(msg)
	}
	if strings.TrimSpace(payload.Mobile) != "" {
		mfa.MaskedPhone = strings.TrimSpace(payload.Mobile)
	}
	cooldown := payload.CodeTime
	if cooldown <= 0 {
		cooldown = 120
	}
	msg := strings.TrimSpace(payload.ReturnMessage)
	if msg == "" {
		msg = "短信验证码已发送"
	}
	return &SMSResult{
		Mobile:          mfa.MaskedPhone,
		Message:         msg,
		CooldownSeconds: cooldown,
	}, nil
}

// SubmitSMSCode 提交短信验证码并完成 CAS 回调 + aTrust 门户环境上报与 WebProxy 通票换取。
func (c *Client) SubmitSMSCode(
	ctx context.Context,
	mfa *MFAChallenge,
	code string,
	skipTmpReAuth bool,
) (*LoginOutcome, error) {
	if mfa == nil {
		return nil, errors.New("缺少二次验证上下文，请先重新提交账号密码")
	}
	trimmedCode := strings.TrimSpace(code)
	if trimmedCode == "" {
		return nil, errors.New("请输入短信验证码")
	}
	service := nonEmptyStr(strings.TrimSpace(mfa.Service), c.serviceURL())
	isMulti := strings.TrimSpace(mfa.IsMultifactor)
	if strings.EqualFold(isMulti, "null") {
		isMulti = ""
	}
	reAuthType := nonEmptyStr(strings.TrimSpace(mfa.ReAuthType), "3")

	submitURL := c.casOrigin + "/authserver/reAuthCheck/reAuthSubmit.do"
	submitOnce := func(skipMode string) (bool, string, *http.Response, error) {
		form := url.Values{}
		form.Set("service", service)
		form.Set("reAuthType", reAuthType)
		form.Set("isMultifactor", isMulti)
		form.Set("password", "")
		form.Set("dynamicCode", trimmedCode)
		form.Set("uuid", "")
		form.Set("answer1", "")
		form.Set("answer2", "")
		form.Set("otpCode", "")
		if strings.TrimSpace(mfa.Execution) != "" {
			form.Set("execution", strings.TrimSpace(mfa.Execution))
		}
		if strings.TrimSpace(mfa.LT) != "" {
			form.Set("lt", strings.TrimSpace(mfa.LT))
		}
		if skipMode != "" {
			form.Set("skipTmpReAuth", skipMode)
		}
		resp, body, err := c.doRaw(ctx, http.MethodPost, submitURL, strings.NewReader(form.Encode()), map[string]string{
			"Content-Type":     "application/x-www-form-urlencoded; charset=UTF-8",
			"X-Requested-With": "XMLHttpRequest",
			"Origin":           c.casOrigin,
			"Referer":          nonEmptyStr(mfa.ViewURL, c.casOrigin+"/authserver/reAuthCheck/reAuthLoginView.do"),
			"Accept":           "application/json, text/javascript, */*; q=0.01",
		})
		if err != nil {
			return false, "", nil, fmt.Errorf("提交短信验证码失败：%w", err)
		}
		if isRedirectStatus(resp.StatusCode) {
			// 部分部署校验通过后直接 302 回 CAS 登录页换取票据，而非返回 JSON。
			return true, strings.TrimSpace(resp.Header.Get("Location")), resp, nil
		}
		if resp.StatusCode >= 400 {
			return false, "", resp, fmt.Errorf("短信验证码校验接口返回异常（HTTP %d）", resp.StatusCode)
		}
		var payload struct {
			Code    any    `json:"code"`
			Msg     string `json:"msg"`
			Message string `json:"message"`
		}
		if err := json.Unmarshal(body, &payload); err != nil {
			snippet := strings.TrimSpace(string(body))
			if len([]rune(snippet)) > 160 {
				snippet = string([]rune(snippet)[:160]) + "…"
			}
			return false, "", resp, fmt.Errorf("解析短信验证响应失败（HTTP %d，响应：%s）", resp.StatusCode, snippet)
		}
		codeVal := strings.ToLower(strings.TrimSpace(fmt.Sprint(payload.Code)))
		msg := nonEmptyStr(strings.TrimSpace(payload.Msg), strings.TrimSpace(payload.Message))
		if codeVal == "<nil>" {
			codeVal = ""
		}
		success := codeVal == "reauth_success" || codeVal == "reauth_passed" ||
			codeVal == "success" || codeVal == "0" || codeVal == "1" || codeVal == "200" || codeVal == "ok"
		if success {
			return true, "", resp, nil
		}
		if msg == "" {
			msg = "短信验证码错误或已过期"
		}
		return false, msg, resp, nil
	}

	initialSkip := ""
	if strings.TrimSpace(mfa.IsSleepAccount) != "1" {
		if skipTmpReAuth {
			initialSkip = "true"
		} else {
			initialSkip = "false"
		}
	}
	ok, detail, resp, err := submitOnce(initialSkip)
	if err != nil {
		return nil, err
	}
	if !ok && initialSkip == "true" {
		// 兼容部分部署不接受 skipTmpReAuth=true 的情况：用同一验证码以 false 重试一次。
		if ok2, detail2, resp2, err2 := submitOnce("false"); err2 == nil && ok2 {
			ok, detail, resp = ok2, detail2, resp2
		} else if err2 != nil {
			return nil, err2
		}
	}
	if !ok && initialSkip != "" {
		if ok3, detail3, resp3, err3 := submitOnce(""); err3 == nil && ok3 {
			ok, detail, resp = ok3, detail3, resp3
		} else if err3 != nil {
			return nil, err3
		}
	}
	if !ok {
		return nil, errors.New(nonEmptyStr(detail, "短信验证码错误或已过期"))
	}
	if resp != nil && isRedirectStatus(resp.StatusCode) && detail != "" {
		return c.followCASRedirect(ctx, submitURL, detail, service, mfa.Username)
	}

	// 二次认证通过后重新请求 CAS login 换取 ST 票据并跳往 aTrust 回调
	retryURL := fmt.Sprintf("%s/authserver/login?service=%s", c.casOrigin, url.QueryEscape(service))
	retryResp, _, err := c.doRaw(ctx, http.MethodGet, retryURL, nil, map[string]string{
		"Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
	})
	if err != nil {
		return nil, fmt.Errorf("换取统一身份认证票据失败：%w", err)
	}
	if !isRedirectStatus(retryResp.StatusCode) {
		return nil, fmt.Errorf("短信认证已通过，但未能获取 aTrust 登录票据（HTTP %d）", retryResp.StatusCode)
	}
	return c.followCASRedirect(ctx, retryURL, retryResp.Header.Get("Location"), service, mfa.Username)
}

// completeATrustCallback 执行 aTrust CAS 回调、authConfig?mod=1、reportEnv、authCheck 与 sdp_user_token 换取。
func (c *Client) completeATrustCallback(
	ctx context.Context,
	callbackURL, username string,
) (*LoginOutcome, error) {
	c.jar.setPortalStaging(true)
	defer c.jar.setPortalStaging(false)
	cbResp, cbBody, err := c.doRaw(ctx, http.MethodGet, callbackURL, nil, map[string]string{
		"Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
	})
	if err != nil {
		return nil, fmt.Errorf("aTrust 回调认证失败：%w", err)
	}
	if cbResp.StatusCode >= 400 {
		if code, msg, ok := jsonBusinessError(cbBody); ok {
			return nil, fmt.Errorf("aTrust 回调认证失败（%d）：%s", code, nonEmptyStr(msg, "网关拒绝票据"))
		}
		return nil, fmt.Errorf("aTrust 回调返回异常（HTTP %d）", cbResp.StatusCode)
	}
	if code, msg, ok := jsonBusinessError(cbBody); ok {
		return nil, fmt.Errorf("aTrust 回调认证失败（%d）：%s", code, nonEmptyStr(msg, "网关返回业务错误"))
	}

	var envTicket string
	if loc := strings.TrimSpace(cbResp.Header.Get("Location")); loc != "" {
		if resolved, err := resolveLocation(callbackURL, loc); err == nil {
			if u, err := url.Parse(resolved); err == nil {
				if msg, ok := portalCommonError(u); ok {
					return nil, errors.New(msg)
				}
			}
			if c.isPortalLoginRedirect(resolved) {
				return nil, ErrVPNExpired
			}
			if u, err := url.Parse(resolved); err == nil {
				if rawData := strings.TrimSpace(u.Query().Get("data")); rawData != "" {
					var scData struct {
						Ticket string `json:"ticket"`
					}
					if json.Unmarshal([]byte(rawData), &scData) == nil {
						envTicket = strings.TrimSpace(scData.Ticket)
					}
				}
			}
		}
	}

	// 关键协议约束：必须携带 mod=1，否则 aTrust 会重置刚刚建立的 sid 会话！
	authCfgURL := c.gatewayAPIURL("/passport/v1/public/authConfig?mod=1")
	cfgResp, cfgBody, err := c.doRaw(ctx, http.MethodGet, authCfgURL, nil, c.gatewayAPIHeaders(""))
	if err != nil {
		return nil, fmt.Errorf("读取 aTrust 会话配置失败：%w", err)
	}
	if cfgResp.StatusCode >= 400 {
		return nil, fmt.Errorf("读取 aTrust 会话配置异常（HTTP %d）", cfgResp.StatusCode)
	}
	var cfgPayload struct {
		Code    int    `json:"code"`
		Message string `json:"message"`
	}
	if err := json.Unmarshal(cfgBody, &cfgPayload); err != nil {
		return nil, fmt.Errorf("解析 aTrust 会话配置响应失败：%w", err)
	}
	if cfgPayload.Code != 0 {
		return nil, fmt.Errorf("读取 aTrust 会话配置失败（%d）：%s", cfgPayload.Code, cfgPayload.Message)
	}
	csrfToken := extractCSRFToken(cfgBody, cfgResp)
	if csrfToken == "" {
		return nil, errors.New("读取 aTrust 会话配置未返回 CSRF Token，无法继续认证确认")
	}

	// 上报无客户端浏览器环境（pre-login env report）
	if envTicket != "" {
		if err := c.reportBrowserEnv(ctx, envTicket, csrfToken); err != nil {
			return nil, err
		}
	}

	// authCheck 官方状态机：code==75500006 表示已登录（PASSPORT_ALREADY_LOGIN）；
	// nextService 为 auth/authCheck / auth/accessCheck 时需继续推进；并发登录冲突最多重试 4 次。
	const alreadyLoginCode = 75500006
	concurrencyRetries := 0
	stepRedirects := 0
	reportedTickets := map[string]bool{}
	if envTicket != "" {
		reportedTickets[envTicket] = true
	}

	for {
		checkURL := c.gatewayAPIURL("/passport/v1/auth/authCheck")
		chkResp, chkRaw, err := c.doRaw(ctx, http.MethodGet, checkURL, nil, c.gatewayAPIHeaders(csrfToken))
		if err != nil {
			return nil, fmt.Errorf("确认 aTrust 在线状态失败：%w", err)
		}
		if chkResp.StatusCode >= 400 {
			return nil, fmt.Errorf("aTrust 在线确认失败（HTTP %d）", chkResp.StatusCode)
		}
		var chkPayload struct {
			Code    int    `json:"code"`
			Message string `json:"message"`
			Data    struct {
				NextService string `json:"nextService"`
				Ticket      string `json:"ticket"`
				Env         *struct {
					Need bool `json:"need"`
				} `json:"env"`
			} `json:"data"`
		}
		if err := json.Unmarshal(chkRaw, &chkPayload); err != nil {
			return nil, fmt.Errorf("解析 aTrust 在线确认响应失败：%w", err)
		}

		if chkPayload.Data.Env != nil && chkPayload.Data.Env.Need {
			if tkt := strings.TrimSpace(chkPayload.Data.Ticket); tkt != "" && !reportedTickets[tkt] {
				if err := c.reportBrowserEnv(ctx, tkt, csrfToken); err != nil {
					return nil, err
				}
				reportedTickets[tkt] = true
			}
		}

		if chkPayload.Code != 0 && chkPayload.Code != alreadyLoginCode {
			msg := nonEmptyStr(strings.TrimSpace(chkPayload.Message), "请重试")
			if msg == "failed in concurrency login" && concurrencyRetries < 3 {
				concurrencyRetries++
				continue
			}
			return nil, fmt.Errorf("aTrust 认证确认失败（%d）：%s", chkPayload.Code, msg)
		}

		nextSvc := strings.TrimSpace(chkPayload.Data.NextService)
		if chkPayload.Code == alreadyLoginCode {
			nextSvc = ""
		}
		switch nextSvc {
		case "":
			goto authCheckDone
		case "auth/authCheck":
			stepRedirects++
			if stepRedirects <= 3 {
				continue
			}
			return nil, errors.New("aTrust 认证确认循环超时（authCheck 未收敛）")
		case "auth/accessCheck":
			accURL := c.gatewayAPIURL("/passport/v1/auth/accessCheck")
			accBody, _ := json.Marshal(map[string]any{"rnd": time.Now().UnixMilli()})
			headers := c.gatewayAPIHeaders(csrfToken)
			headers["Content-Type"] = "application/json;charset=UTF-8"
			headers["Origin"] = c.portalOrigin
			accResp, accRaw, err := c.doRaw(ctx, http.MethodPost, accURL, bytes.NewReader(accBody), headers)
			if err != nil {
				return nil, fmt.Errorf("aTrust 访问权限检查失败：%w", err)
			}
			if accResp.StatusCode >= 400 {
				return nil, fmt.Errorf("aTrust 访问权限检查失败（HTTP %d）", accResp.StatusCode)
			}
			var accPayload struct {
				Code    int    `json:"code"`
				Message string `json:"message"`
			}
			if err := json.Unmarshal(accRaw, &accPayload); err != nil || accPayload.Code != 0 {
				return nil, fmt.Errorf("aTrust 访问权限检查未通过：%s", nonEmptyStr(accPayload.Message, "请改用内置浏览器完成登录"))
			}
			stepRedirects++
			if stepRedirects <= 4 {
				continue
			}
			return nil, errors.New("aTrust 访问权限检查循环超时")
		default:
			return &LoginOutcome{
				Status:    StatusFallbackBrowser,
				Message:   fmt.Sprintf("aTrust 网关要求额外认证步骤（%s），请改用内置浏览器完成登录", nextSvc),
				PortalURL: c.portalOrigin,
			}, nil
		}
	}

authCheckDone:
	// 官方在线状态以独立接口 /passport/v1/user/onlineInfo 的 data.isOnline 为准（authCheck 本身不返回 onlineInfo）
	onlineURL := c.gatewayAPIURL("/passport/v1/user/onlineInfo")
	onResp, onRaw, err := c.doRaw(ctx, http.MethodGet, onlineURL, nil, c.gatewayAPIHeaders(csrfToken))
	if err != nil {
		return nil, fmt.Errorf("查询 aTrust 在线信息失败：%w", err)
	}
	if onResp.StatusCode >= 400 {
		return nil, fmt.Errorf("查询 aTrust 在线信息异常（HTTP %d）", onResp.StatusCode)
	}
	var onPayload struct {
		Code    int    `json:"code"`
		Message string `json:"message"`
		Data    struct {
			IsOnline    bool   `json:"isOnline"`
			UserName    string `json:"userName"`
			Username    string `json:"username"`
			DisplayName string `json:"displayName"`
		} `json:"data"`
	}
	if err := json.Unmarshal(onRaw, &onPayload); err != nil {
		return nil, fmt.Errorf("解析 aTrust 在线信息响应失败：%w", err)
	}
	if onPayload.Code != 0 || !onPayload.Data.IsOnline {
		return &LoginOutcome{
			Status:    StatusFallbackBrowser,
			Message:   "aTrust 网关未确认在线状态（" + nonEmptyStr(strings.TrimSpace(onPayload.Message), "会话未上线") + "），请重新登录或改用内置浏览器完成登录",
			PortalURL: c.portalOrigin,
		}, nil
	}

	// onlineInfo 已确认在线，将暂存在 casJar 中的门户 Cookie 提升写入持久化 Session
	c.promoteStagedPortalCookies()
	c.casJar.Clear()
	if strings.TrimSpace(username) != "" {
		c.session.SetUsername(username)
	}
	if err := c.session.Save(c.source); err != nil {
		return nil, fmt.Errorf("保存 aTrust 会话失败：%w", err)
	}

	// 结束门户暂存态，让后续 EnsureWebProxyToken 写入的 sdp_user_token 直接进入持久化 Session
	c.jar.setPortalStaging(false)
	// 立即访问教务泛域名触发 /controller/v1/public/verify 换取 sdp_user_token
	if err := c.EnsureWebProxyToken(ctx); err != nil {
		_ = c.session.Clear()
		return nil, err
	}

	displayName := nonEmptyStr(onPayload.Data.DisplayName, nonEmptyStr(onPayload.Data.UserName, onPayload.Data.Username))
	return &LoginOutcome{
		Status:  StatusDone,
		Message: "校园 VPN（aTrust）已连接",
		Online: &OnlineInfo{
			IsOnline:    true,
			HasWebProxy: c.session.HasWebProxyToken(),
			Username:    c.session.Username(),
			DisplayName: displayName,
		},
	}, nil
}

func (c *Client) reportBrowserEnv(ctx context.Context, envTicket, csrfToken string) error {
	deviceID := c.session.DeviceID()
	envBody, _ := json.Marshal(map[string]any{
		"ticket":   envTicket,
		"deviceId": deviceID,
		"env": map[string]any{
			"endpoint": map[string]any{
				"device_id": deviceID,
				"device":    map[string]any{"type": "browser"},
			},
		},
	})
	reportURL := c.gatewayAPIURL("/controller/v1/public/reportEnv")
	headers := c.gatewayAPIHeaders(csrfToken)
	headers["Content-Type"] = "application/json;charset=UTF-8"
	headers["Origin"] = c.portalOrigin
	repResp, repRaw, err := c.doRaw(ctx, http.MethodPost, reportURL, bytes.NewReader(envBody), headers)
	if err != nil {
		return fmt.Errorf("上报 aTrust 浏览器环境失败：%w", err)
	}
	if repResp.StatusCode >= 400 {
		return fmt.Errorf("上报 aTrust 浏览器环境失败（HTTP %d）", repResp.StatusCode)
	}
	var repPayload struct {
		Code    int    `json:"code"`
		Message string `json:"message"`
	}
	if err := json.Unmarshal(repRaw, &repPayload); err != nil {
		return fmt.Errorf("解析 aTrust 环境上报响应失败：%w", err)
	}
	if repPayload.Code != 0 {
		return fmt.Errorf("上报 aTrust 环境被拒绝（%d）：%s", repPayload.Code, repPayload.Message)
	}
	return nil
}

// EnsureWebProxyToken 沿泛域名教务入口自动跟进 /controller/v1/public/verify 换取/续签 sdp_user_token。
// 若网关门户已退回登录页则返回 ErrVPNExpired。
func (c *Client) EnsureWebProxyToken(ctx context.Context) error {
	c.session.Refresh()
	current := c.academicBase
	for hop := 0; hop < 10; hop++ {
		resp, body, err := c.doRaw(ctx, http.MethodGet, current, nil, map[string]string{
			"Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
		})
		if err != nil {
			return fmt.Errorf("通过 aTrust 代理访问教务入口失败：%w", err)
		}
		if isRedirectStatus(resp.StatusCode) {
			nextLoc := strings.TrimSpace(resp.Header.Get("Location"))
			if nextLoc == "" {
				break
			}
			resolved, err := resolveLocation(current, nextLoc)
			if err != nil {
				return fmt.Errorf("解析代理跳转地址失败：%w", err)
			}
			if c.isPortalLoginRedirect(resolved) || IsPortalLoginURLForHost(resolved, c.portalHost) {
				return ErrVPNExpired
			}
			parsed, err := url.Parse(resolved)
			if err != nil {
				return fmt.Errorf("解析代理跳转地址失败：%w", err)
			}
			if parsed.User != nil || (!strings.EqualFold(parsed.Scheme, "http") && !strings.EqualFold(parsed.Scheme, "https")) {
				return ErrVPNExpired
			}
			host := normalizeCookieDomain(parsed.Hostname())
			path := strings.ToLower(parsed.Path)
			if host == "jwzx.hrbust.edu.cn" && (strings.HasPrefix(path, "/academic/") || strings.HasPrefix(path, "/homepage/")) {
				if !c.session.HasWebProxyToken() {
					return ErrVPNExpired
				}
				if err := c.session.Save(c.source); err != nil {
					return fmt.Errorf("保存 aTrust 通票失败：%w", err)
				}
				return nil
			}
			// 任意其他站点的跳转都不能用旧通票充当成功证据。
			if !c.isPortalURL(parsed) && (authorityFromRawURL(resolved) != authorityFromRawURL(c.academicBase) || schemeFromRawURL(resolved) != schemeFromRawURL(c.academicBase)) {
				return ErrVPNExpired
			}

			current = resolved
			continue
		}
		if resp.StatusCode < 200 || resp.StatusCode >= 300 {
			if resp.StatusCode == http.StatusUnauthorized || resp.StatusCode == http.StatusForbidden {
				return ErrVPNExpired
			}
			return fmt.Errorf("通过 aTrust 代理访问教务入口异常（HTTP %d）", resp.StatusCode)
		}

		// 非重定向响应：检查是否落到了门户壳页或 WebProxy 的 HTTP 200 JS /verify 跳转页
		parsedCur, _ := url.Parse(current)
		if parsedCur != nil && c.isPortalURL(parsedCur) {
			return ErrVPNExpired
		}
		if jsVerify := ExtractVerifyJSRedirect(string(body), current, c.portalHost); jsVerify != "" {
			verifyURL, _ := url.Parse(jsVerify)
			if !c.isPortalURL(verifyURL) {
				return ErrVPNExpired
			}
			current = jsVerify
			continue
		}
		if LooksLikePortalShell(string(body)) {
			return ErrVPNExpired
		}
		if err := c.session.Save(c.source); err != nil {
			return fmt.Errorf("保存 aTrust 通票失败：%w", err)
		}
		if !c.session.HasWebProxyToken() {
			return ErrVPNExpired
		}
		return nil
	}
	return ErrVPNExpired
}

// CheckOnline 检查当前保存的 aTrust 会话是否仍在线（绝不重置会话：始终携带 mod=1）。
// 若门户在线但本地缺少 sdp_user_token，会自动静默补换。
func (c *Client) CheckOnline(ctx context.Context) (*OnlineInfo, error) {
	c.session.Refresh()
	if !c.session.HasGatewayToken() {
		return &OnlineInfo{IsOnline: false}, nil
	}
	authCfgURL := fmt.Sprintf(
		"%s/passport/v1/public/authConfig?mod=1&clientType=%s&platform=Windows&lang=zh-CN",
		c.portalOrigin, BrowserClientType,
	)
	resp, body, portalErr := c.doRaw(ctx, http.MethodGet, authCfgURL, nil, map[string]string{
		"x-sdp-traceid": c.currentTraceID(), "Accept": "application/json, text/plain, */*",
	})
	portalOnline := false
	if portalErr == nil && resp.StatusCode == http.StatusOK {
		var payload struct {
			Code int `json:"code"`
			Data struct {
				IsLogin any `json:"isLogin"`
			} `json:"data"`
		}
		if err := json.Unmarshal(body, &payload); err != nil {
			portalErr = fmt.Errorf("无法解析 aTrust 门户状态：%w", err)
		} else {
			portalOnline = payload.Code == 0 && isTruthyLogin(payload.Data.IsLogin)
		}
	} else if portalErr == nil && resp.StatusCode != 401 && resp.StatusCode != 403 {
		portalErr = fmt.Errorf("检查 aTrust 门户异常（HTTP %d）", resp.StatusCode)
	}
	// 门户在线和旧通票均非教务入口可用的证明；每次显式检测都探测教务。
	if !portalOnline && !c.session.HasWebProxyToken() {
		if portalErr != nil {
			return nil, fmt.Errorf("检查 aTrust 在线状态失败：%w", portalErr)
		}
		return &OnlineInfo{IsOnline: false}, nil
	}
	if err := c.EnsureWebProxyToken(ctx); err != nil {
		if errors.Is(err, ErrVPNExpired) {
			c.session.discardWebProxyToken()
			if err := c.session.Save(c.source); err != nil {
				return nil, fmt.Errorf("保存 aTrust 状态失败：%w", err)
			}
			return &OnlineInfo{IsOnline: false}, nil
		}
		return nil, err
	}
	return &OnlineInfo{IsOnline: true, HasWebProxy: true, Username: c.session.Username()}, nil
}

// Logout 注销 aTrust 门户会话并清空本地 atrust-session.json。
func (c *Client) Logout(ctx context.Context) error {
	c.session.Refresh()
	if c.session.HasPortalSession() {
		traceID := c.currentTraceID()
		authCfgURL := fmt.Sprintf(
			"%s/passport/v1/public/authConfig?mod=1&clientType=%s&platform=Windows&lang=zh-CN",
			c.portalOrigin, BrowserClientType,
		)
		var csrfToken string
		if cfgResp, body, err := c.doRaw(ctx, http.MethodGet, authCfgURL, nil, map[string]string{
			"x-sdp-traceid": traceID,
			"Accept":        "application/json, text/plain, */*",
		}); err == nil {
			csrfToken = extractCSRFToken(body, cfgResp)
		}
		logoutURL := fmt.Sprintf(
			"%s/passport/v1/auth/logout?clientType=%s&platform=Windows&lang=zh-CN",
			c.portalOrigin, BrowserClientType,
		)
		_, _, _ = c.doRaw(ctx, http.MethodPost, logoutURL, bytes.NewReader([]byte("{}")), map[string]string{
			"Content-Type":  "application/json;charset=UTF-8",
			"x-csrf-token":  csrfToken,
			"x-sdp-traceid": traceID,
			"Origin":        c.portalOrigin,
			"Referer":       c.portalOrigin + "/portal/",
		})
	}
	c.casJar.Clear()
	return c.session.Clear()
}

func (c *Client) currentTraceID() string {
	// 与官方 common.js SFSDP.createTraceID(8) 对齐：每次请求生成 16 位十六进制随机串。
	// 严禁把服务端下发的 73 位 straceid Cookie 写入 x-sdp-traceid 请求头，否则网关会返回 HTTP 401。
	return randomTraceID()
}

func (c *Client) promoteStagedPortalCookies() {
	portalU, err := url.Parse(c.portalOrigin + "/")
	if err != nil {
		return
	}
	staged := c.casJar.CookiesForHost(c.portalHost)
	if len(staged) == 0 {
		return
	}
	var filtered []*http.Cookie
	for _, ck := range staged {
		if ck == nil || strings.EqualFold(ck.Name, "JSESSIONID") {
			continue
		}
		filtered = append(filtered, ck)
	}
	if len(filtered) > 0 {
		c.session.SetCookies(portalU, filtered)
	}
}

func (c *Client) doRaw(
	ctx context.Context,
	method, endpoint string,
	body io.Reader,
	headers map[string]string,
) (*http.Response, []byte, error) {
	req, err := http.NewRequestWithContext(ctx, method, endpoint, body)
	if err != nil {
		return nil, nil, err
	}
	req.Header.Set("User-Agent", DefaultUserAgent)
	req.Header.Set("Accept-Language", "zh-CN,zh;q=0.9")
	for k, v := range headers {
		if v != "" {
			req.Header.Set(k, v)
		}
	}
	resp, err := c.noRedirect.Do(req)
	if err != nil {
		return nil, nil, err
	}
	defer func() { _ = resp.Body.Close() }()
	raw, err := io.ReadAll(io.LimitReader(resp.Body, MaxResponseBytes))
	if err != nil {
		return resp, nil, err
	}
	return resp, raw, nil
}

// ---------- HTML & JS 解析辅助 ----------

func parseCASLoginPage(rawHTML, serviceURL, loginURL string) (*LoginChallenge, error) {
	doc, err := html.Parse(strings.NewReader(rawHTML))
	if err != nil {
		return nil, fmt.Errorf("解析统一身份认证页面失败：%w", err)
	}
	ch := &LoginChallenge{
		ServiceURL: serviceURL,
		LoginURL:   ensureServiceQuery(loginURL, serviceURL),
	}

	// 优先读取密码登录表单（#pwdFromId）内的隐藏字段，避免串用短信/扫码表单的 execution
	pwdForm := findElementByID(doc, "pwdFromId")
	if pwdForm != nil {
		collectCASInputs(pwdForm, ch)
		// 线上 HTML 原始 action 常为 /authserver/login（?service 由官方 JS 动态拼接），
		// 解析 action 时必须确保保留 service 查询参数，且严格限制同源/同协议，防止密码外发。
		action := strings.TrimSpace(htmlAttr(pwdForm, "action"))
		if action != "" {
			if resolvedAction, err := resolveLocation(loginURL, action); err == nil {
				if baseU, err1 := url.Parse(loginURL); err1 == nil {
					if actU, err2 := url.Parse(resolvedAction); err2 == nil &&
						cSameAuthority(baseU, actU) &&
						strings.EqualFold(baseU.Scheme, actU.Scheme) {
						ch.LoginURL = ensureServiceQuery(resolvedAction, serviceURL)
					}
				}
			}
		}
	}
	// 部分页面 salt 放在表单外的隐藏 input
	if ch.Salt == "" || ch.Execution == "" {
		collectCASInputs(doc, ch)
	}
	if ch.Execution == "" {
		return nil, errors.New("统一身份认证页面缺少 execution 参数，页面结构可能已变化")
	}
	if strings.TrimSpace(ch.Salt) == "" {
		return nil, errors.New("统一身份认证页面缺少 pwdEncryptSalt 加密盐，页面结构可能已变化")
	}
	return ch, nil
}

func collectCASInputs(root *html.Node, ch *LoginChallenge) {
	walkHTML(root, func(n *html.Node) {
		if n.Type != html.ElementNode || !strings.EqualFold(n.Data, "input") {
			return
		}
		id := htmlAttr(n, "id")
		name := htmlAttr(n, "name")
		val := htmlAttr(n, "value")
		switch {
		case (id == "pwdEncryptSalt" || name == "pwdEncryptSalt") && ch.Salt == "" && val != "":
			ch.Salt = val
		case name == "execution" && ch.Execution == "" && val != "":
			ch.Execution = val
		case name == "lt" && ch.LT == "" && val != "":
			ch.LT = val
		}
	})
}

func extractCASErrorTip(rawHTML string) string {
	doc, err := html.Parse(strings.NewReader(rawHTML))
	if err != nil {
		return ""
	}
	for _, id := range []string{"showErrorTip", "msg", "errorMsg"} {
		if el := findElementByID(doc, id); el != nil {
			if text := collapseSpaces(extractText(el)); text != "" {
				return text
			}
		}
	}
	var found string
	walkHTML(doc, func(n *html.Node) {
		if found != "" || n.Type != html.ElementNode {
			return
		}
		cls := htmlAttr(n, "class")
		if strings.Contains(cls, "auth_error") || strings.Contains(cls, "error_tip") {
			if text := collapseSpaces(extractText(n)); text != "" {
				found = text
			}
		}
	})
	return found
}

var (
	reAuthParamsBlockRe = regexp.MustCompile(`(?s)\breAuthParams\s*=\s*(\{.*?\})\s*;`)
	reJSFieldRe         = regexp.MustCompile(`["']?([A-Za-z0-9_]+)["']?\s*:\s*(?:"([^"]*)"|'([^']*)'|([A-Za-z0-9_.-]+))`)
	reMaskedPhoneRe     = regexp.MustCompile(`1\d{2}\*{3,5}\d{3,4}`)
)

func parseReAuthPage(rawHTML, viewURL, fallbackService, username string) *MFAChallenge {
	mfa := &MFAChallenge{
		Service:          fallbackService,
		Username:         strings.TrimSpace(username),
		AuthCodeTypeName: "reAuthDynamicCodeType",
		ViewURL:          viewURL,
	}

	if m := reAuthParamsBlockRe.FindStringSubmatch(rawHTML); len(m) == 2 {
		fields := parseJSObjectFlat(m[1])
		if v := strings.TrimSpace(fields["service"]); v != "" {
			mfa.Service = v
		}
		if v := strings.TrimSpace(fields["reAuthType"]); v != "" {
			mfa.ReAuthType = v
		}
		if v := strings.TrimSpace(fields["isMultifactor"]); v != "" && !strings.EqualFold(v, "null") {
			mfa.IsMultifactor = v
		}
		if v := strings.TrimSpace(fields["isSleepAccount"]); v != "" && !strings.EqualFold(v, "null") {
			mfa.IsSleepAccount = v
		}
		if v := strings.TrimSpace(fields["reAuthUserId"]); v != "" && mfa.Username == "" {
			mfa.Username = v
		}
		if v := strings.TrimSpace(fields["userName"]); v != "" && mfa.Username == "" {
			mfa.Username = v
		}
		if v := strings.TrimSpace(fields["execution"]); v != "" && mfa.Execution == "" {
			mfa.Execution = v
		}
		if v := strings.TrimSpace(fields["lt"]); v != "" && mfa.LT == "" {
			mfa.LT = v
		}
	}

	if doc, err := html.Parse(strings.NewReader(rawHTML)); err == nil {
		if uInput := findElementByID(doc, "username"); uInput != nil {
			val := strings.TrimSpace(htmlAttr(uInput, "value"))
			if reMaskedPhoneRe.MatchString(val) {
				mfa.MaskedPhone = val
			} else if val != "" && mfa.Username == "" {
				mfa.Username = val
			}
		}
		walkHTML(doc, func(n *html.Node) {
			if n.Type != html.ElementNode || !strings.EqualFold(n.Data, "input") {
				return
			}
			name := htmlAttr(n, "name")
			val := strings.TrimSpace(htmlAttr(n, "value"))
			if name == "reAuthType" && mfa.ReAuthType == "" && val != "" {
				mfa.ReAuthType = val
			}
			if name == "service" && mfa.Service == "" && val != "" {
				mfa.Service = val
			}
			if name == "isMultifactor" && mfa.IsMultifactor == "" && val != "" {
				mfa.IsMultifactor = val
			}
			if name == "execution" && mfa.Execution == "" && val != "" {
				mfa.Execution = val
			}
			if name == "lt" && mfa.LT == "" && val != "" {
				mfa.LT = val
			}
			if name == "authCodeTypeName" && val != "" {
				mfa.AuthCodeTypeName = val
			}
		})
	}

	if mfa.MaskedPhone == "" {
		if m := reMaskedPhoneRe.FindString(rawHTML); m != "" {
			mfa.MaskedPhone = m
		}
	}
	lowerHTML := strings.ToLower(rawHTML)
	hasSmsForm := strings.Contains(lowerHTML, "getdynamiccodebyreauth") || strings.Contains(lowerHTML, `name="dynamiccode"`) || strings.Contains(lowerHTML, `name='dynamiccode'`)
	mfa.SupportedSMS = mfa.ReAuthType == "3" || (mfa.ReAuthType == "" && hasSmsForm)
	if mfa.SupportedSMS && mfa.ReAuthType == "" {
		mfa.ReAuthType = "3"
	}
	return mfa
}

func parseJSObjectFlat(objLiteral string) map[string]string {
	out := map[string]string{}
	// 优先尝试标准 JSON 解析
	var rawMap map[string]any
	if err := json.Unmarshal([]byte(objLiteral), &rawMap); err == nil {
		for k, v := range rawMap {
			if v == nil {
				continue
			}
			out[k] = fmt.Sprint(v)
		}
		return out
	}
	// 兼容单引号 / 未加引号键名的 JS 对象字面量
	for _, m := range reJSFieldRe.FindAllStringSubmatch(objLiteral, -1) {
		key := m[1]
		val := m[2]
		if val == "" {
			val = m[3]
		}
		if val == "" {
			val = m[4]
		}
		if key != "" && val != "null" && val != "undefined" {
			out[key] = val
		}
	}
	return out
}

func findElementByID(root *html.Node, id string) *html.Node {
	var target *html.Node
	walkHTML(root, func(n *html.Node) {
		if target != nil || n.Type != html.ElementNode {
			return
		}
		if htmlAttr(n, "id") == id {
			target = n
		}
	})
	return target
}

func walkHTML(n *html.Node, fn func(*html.Node)) {
	if n == nil {
		return
	}
	fn(n)
	for child := n.FirstChild; child != nil; child = child.NextSibling {
		walkHTML(child, fn)
	}
}

func htmlAttr(n *html.Node, key string) string {
	for _, a := range n.Attr {
		if strings.EqualFold(a.Key, key) {
			return a.Val
		}
	}
	return ""
}

func extractText(n *html.Node) string {
	var buf strings.Builder
	walkHTML(n, func(cur *html.Node) {
		if cur.Type == html.TextNode {
			buf.WriteString(cur.Data)
		}
	})
	return buf.String()
}

func collapseSpaces(s string) string {
	return strings.Join(strings.Fields(strings.TrimSpace(s)), " ")
}

func isRedirectStatus(code int) bool {
	return code == http.StatusMovedPermanently ||
		code == http.StatusFound ||
		code == http.StatusSeeOther ||
		code == http.StatusTemporaryRedirect ||
		code == http.StatusPermanentRedirect
}

func cSameAuthority(a, b *url.URL) bool {
	if a == nil || b == nil {
		return false
	}
	return strings.EqualFold(effectiveAuthority(a), effectiveAuthority(b))
}

func resolveLocation(baseRaw, loc string) (string, error) {
	base, err := url.Parse(baseRaw)
	if err != nil {
		return "", err
	}
	rel, err := url.Parse(strings.TrimSpace(loc))
	if err != nil {
		return "", err
	}
	return base.ResolveReference(rel).String(), nil
}

func schemeFromRawURL(raw string) string {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil {
		return ""
	}
	return strings.ToLower(u.Scheme)
}

func hostFromRawURL(raw string) string {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil {
		return ""
	}
	return normalizeCookieDomain(u.Hostname())
}

func authorityFromRawURL(raw string) string {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil {
		return ""
	}
	return effectiveAuthority(u)
}

func effectiveAuthority(u *url.URL) string {
	if u == nil {
		return ""
	}
	host := normalizeCookieDomain(u.Hostname())
	if host == "" {
		return ""
	}
	port := u.Port()
	if port == "" {
		if strings.EqualFold(u.Scheme, "https") {
			port = "443"
		} else if strings.EqualFold(u.Scheme, "http") {
			port = "80"
		}
	}
	if port == "" {
		return host
	}
	if strings.Contains(host, ":") {
		return "[" + host + "]:" + port
	}
	return host + ":" + port
}

func nonEmptyStr(a, b string) string {
	if strings.TrimSpace(a) != "" {
		return a
	}
	return b
}

func isTruthyLogin(v any) bool {
	switch x := v.(type) {
	case bool:
		return x
	case float64:
		return x != 0
	case int:
		return x != 0
	case string:
		t := strings.TrimSpace(strings.ToLower(x))
		if t == "true" {
			return true
		}
		if n, err := strconv.Atoi(t); err == nil {
			return n != 0
		}
	}
	return false
}

// ---------- 临时 CAS CookieJar 与复合 Jar ----------

type memoryCookie struct {
	cookie   *http.Cookie
	hostOnly bool
}

type memoryJar struct {
	mu      sync.Mutex
	cookies map[string]memoryCookie
}

func newMemoryJar() *memoryJar {
	return &memoryJar{cookies: map[string]memoryCookie{}}
}

func (m *memoryJar) Clear() {
	m.mu.Lock()
	m.cookies = map[string]memoryCookie{}
	m.mu.Unlock()
}

func (m *memoryJar) SetCookies(u *url.URL, cookies []*http.Cookie) {
	if u == nil || len(cookies) == 0 {
		return
	}
	m.mu.Lock()
	defer m.mu.Unlock()
	now := time.Now()
	reqHost := normalizeCookieDomain(u.Hostname())
	for _, c := range cookies {
		if c == nil || c.Name == "" {
			continue
		}
		rawDom := strings.TrimSpace(c.Domain)
		hostOnly := rawDom == ""
		dom := normalizeCookieDomain(rawDom)
		if dom == "" {
			dom = reqHost
		}
		// 校验域名归属（防止跨站写入无关域）
		if reqHost != "" && dom != reqHost && !strings.HasSuffix(reqHost, "."+dom) {
			continue
		}
		path := normalizeCookiePath(c.Path)
		key := cookieMapKey(dom, path, c.Name, hostOnly)
		if c.MaxAge < 0 || (!c.Expires.IsZero() && c.Expires.Before(now)) || c.Value == "" {
			delete(m.cookies, key)
			continue
		}
		cp := *c
		cp.Domain = dom
		cp.Path = path
		m.cookies[key] = memoryCookie{cookie: &cp, hostOnly: hostOnly}
	}
}

func (m *memoryJar) Cookies(u *url.URL) []*http.Cookie {
	if u == nil {
		return nil
	}
	m.mu.Lock()
	defer m.mu.Unlock()
	host := normalizeCookieDomain(u.Hostname())
	reqPath := u.Path
	if reqPath == "" {
		reqPath = "/"
	}
	isHTTPS := strings.EqualFold(u.Scheme, "https")
	now := time.Now()
	var out []*http.Cookie
	for _, entry := range m.cookies {
		c := entry.cookie
		if !c.Expires.IsZero() && c.Expires.Before(now) {
			continue
		}
		if c.Secure && !isHTTPS {
			continue
		}
		if !domainMatches(host, c.Domain, entry.hostOnly) {
			continue
		}
		if !pathMatches(reqPath, c.Path) {
			continue
		}
		cp := *c
		out = append(out, &cp)
	}
	return out
}

func (m *memoryJar) CookiesForHost(host string) []*http.Cookie {
	m.mu.Lock()
	defer m.mu.Unlock()
	normHost := normalizeCookieDomain(host)
	now := time.Now()
	var out []*http.Cookie
	for _, entry := range m.cookies {
		c := entry.cookie
		if !c.Expires.IsZero() && c.Expires.Before(now) {
			continue
		}
		if domainMatches(normHost, c.Domain, entry.hostOnly) {
			cp := *c
			out = append(out, &cp)
		}
	}
	return out
}

// compositeJar 把 aTrust 网关 Cookie 路由给持久化 Session，把 CAS 登录临时 Cookie 路由给内存 jar。
// 在登录握手尚未经 onlineInfo 确认在线前（portalStaging=true），门户 Cookie 也暂存在内存 jar 中。
type compositeJar struct {
	gateway       *Session
	ephemeral     *memoryJar
	portalHost    string
	portalStaging atomic.Bool
}

func (j *compositeJar) setPortalStaging(on bool) {
	j.portalStaging.Store(on)
}

func (j *compositeJar) SetCookies(u *url.URL, cookies []*http.Cookie) {
	if len(cookies) == 0 {
		return
	}
	staging := j.portalStaging.Load()
	reqHost := ""
	if u != nil {
		reqHost = normalizeCookieDomain(u.Hostname())
	}
	var gw, eph []*http.Cookie
	j.gateway.mu.Lock()
	for _, c := range cookies {
		if j.gateway.isGatewayCookieLocked(u, c) {
			if staging && reqHost != "" && strings.EqualFold(reqHost, j.portalHost) {
				eph = append(eph, c)
			} else {
				gw = append(gw, c)
			}
		} else {
			eph = append(eph, c)
		}
	}
	j.gateway.mu.Unlock()
	if len(gw) > 0 {
		j.gateway.SetCookies(u, gw)
	}
	if len(eph) > 0 {
		j.ephemeral.SetCookies(u, eph)
	}
}

func (j *compositeJar) Cookies(u *url.URL) []*http.Cookie {
	gw := j.gateway.Cookies(u)
	eph := j.ephemeral.Cookies(u)
	if len(gw) == 0 {
		return eph
	}
	if len(eph) == 0 {
		return gw
	}
	// ephemeral 中的暂存门户/CAS Cookie 优先覆盖持久化旧 Cookie，避免被残留 sid 干扰
	seen := make(map[string]bool, len(eph))
	out := make([]*http.Cookie, 0, len(gw)+len(eph))
	for _, c := range eph {
		seen[c.Name] = true
		out = append(out, c)
	}
	for _, c := range gw {
		if !seen[c.Name] {
			out = append(out, c)
		}
	}
	return out
}
