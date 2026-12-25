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
	ServiceURL string `json:"serviceUrl"`
	LoginURL   string `json:"loginUrl"`
	Salt       string `json:"salt"`
	Execution  string `json:"execution"`
	LT         string `json:"lt,omitempty"`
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
	jar := &compositeJar{gateway: session, ephemeral: casJar}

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
	u, err := url.Parse(c.portalOrigin)
	if err != nil {
		return fmt.Sprintf("%s:443/passport/v1/auth/cas?sfDomain=%s", DefaultPortalOrigin, url.QueryEscape(c.casDomain))
	}
	host := u.Host
	if strings.EqualFold(u.Scheme, "https") && u.Port() == "" {
		host = u.Hostname() + ":443"
	}
	return fmt.Sprintf("%s://%s/passport/v1/auth/cas?sfDomain=%s", u.Scheme, host, url.QueryEscape(c.casDomain))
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
	path := strings.ToLower(u.Path)
	if strings.HasPrefix(path, "/portal/shortcut.html") {
		dest := strings.ToLower(u.Query().Get("dest"))
		if strings.Contains(dest, "login") {
			return true
		}
		if u.Query().Get("appUrl") != "" && u.Query().Get("source") == "" {
			return true
		}
	}
	return path == "/portal" || path == "/portal/" || strings.HasPrefix(path, "/portal/index.html")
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

	// 1. 预热门户 authConfig（初始化前置 trace / csrf）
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
	if challenge == nil || challenge.Execution == "" {
		var err error
		challenge, err = c.BeginLogin(ctx)
		if err != nil {
			return nil, err
		}
	}

	encryptedPwd, err := EncryptCASPassword(password, challenge.Salt)
	if err != nil {
		return nil, err
	}
	form := url.Values{}
	form.Set("username", user)
	form.Set("password", encryptedPwd)
	form.Set("captcha", strings.TrimSpace(captcha))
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
	for hop := 0; hop < 6 && nextLoc != ""; hop++ {
		resolved, err := resolveLocation(currentBase, nextLoc)
		if err != nil {
			return nil, fmt.Errorf("解析认证跳转地址失败：%w", err)
		}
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

		// 命中统一身份认证二次认证页面（reAuthCheck）
		if isCAS && strings.Contains(lowerPath, "/reauthcheck/") {
			return c.loadMFAChallenge(ctx, resolved, serviceURL, username)
		}
		// 命中 aTrust CAS 回调（携带 ticket=ST-...）
		if isPortal && strings.HasPrefix(lowerPath, "/passport/v1/auth/cas") {
			return c.completeATrustCallback(ctx, resolved, username)
		}
		// 否则继续跟进同源 CAS / 门户中间跳转
		resp, _, err := c.doRaw(ctx, http.MethodGet, resolved, nil, map[string]string{
			"Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
		})
		if err != nil {
			return nil, fmt.Errorf("跟进统一身份认证跳转失败：%w", err)
		}
		if !isRedirectStatus(resp.StatusCode) {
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
		return nil, fmt.Errorf("解析短信接口响应失败：%w", err)
	}
	res := strings.ToLower(strings.TrimSpace(payload.Res))
	if res != "success" && res != "ok" {
		msg := nonEmptyStr(strings.TrimSpace(payload.ReturnMessage), strings.TrimSpace(payload.Message))
		if msg == "" {
			msg = "短信验证码发送失败，请稍后重试"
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
	isMulti := nonEmptyStr(strings.TrimSpace(mfa.IsMultifactor), "true")
	reAuthType := nonEmptyStr(strings.TrimSpace(mfa.ReAuthType), "3")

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
	if skipTmpReAuth {
		form.Set("skipTmpReAuth", "true")
	} else {
		form.Set("skipTmpReAuth", "false")
	}

	submitURL := c.casOrigin + "/authserver/reAuthCheck/reAuthSubmit.do"
	resp, body, err := c.doRaw(ctx, http.MethodPost, submitURL, strings.NewReader(form.Encode()), map[string]string{
		"Content-Type":     "application/x-www-form-urlencoded; charset=UTF-8",
		"X-Requested-With": "XMLHttpRequest",
		"Origin":           c.casOrigin,
		"Referer":          nonEmptyStr(mfa.ViewURL, c.casOrigin+"/authserver/reAuthCheck/reAuthLoginView.do"),
		"Accept":           "application/json, text/javascript, */*; q=0.01",
	})
	if err != nil {
		return nil, fmt.Errorf("提交短信验证码失败：%w", err)
	}
	if resp.StatusCode >= 400 {
		return nil, fmt.Errorf("短信验证码校验接口返回异常（HTTP %d）", resp.StatusCode)
	}
	var payload struct {
		Code string `json:"code"`
		Msg  string `json:"msg"`
	}
	if err := json.Unmarshal(body, &payload); err != nil {
		return nil, fmt.Errorf("解析短信验证响应失败：%w", err)
	}
	codeVal := strings.ToLower(strings.TrimSpace(payload.Code))
	if codeVal != "reauth_success" && codeVal != "0" && codeVal != "success" && codeVal != "ok" {
		msg := strings.TrimSpace(payload.Msg)
		if msg == "" {
			msg = "短信验证码错误或已过期"
		}
		return nil, errors.New(msg)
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
	cbResp, _, err := c.doRaw(ctx, http.MethodGet, callbackURL, nil, map[string]string{
		"Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
	})
	if err != nil {
		return nil, fmt.Errorf("aTrust 回调认证失败：%w", err)
	}
	if cbResp.StatusCode >= 400 {
		return nil, fmt.Errorf("aTrust 回调返回异常（HTTP %d）", cbResp.StatusCode)
	}

	var envTicket string
	if loc := strings.TrimSpace(cbResp.Header.Get("Location")); loc != "" {
		if resolved, err := resolveLocation(callbackURL, loc); err == nil {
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

	traceID := c.currentTraceID()
	// 关键协议约束：必须携带 mod=1，否则 aTrust 会重置刚刚建立的 sid 会话！
	authCfgURL := fmt.Sprintf(
		"%s/passport/v1/public/authConfig?mod=1&clientType=%s&platform=Windows&lang=zh-CN",
		c.portalOrigin, BrowserClientType,
	)
	cfgResp, cfgBody, err := c.doRaw(ctx, http.MethodGet, authCfgURL, nil, map[string]string{
		"x-sdp-traceid": traceID,
		"Referer":       c.portalOrigin + "/portal/shortcut.html",
		"Accept":        "application/json, text/plain, */*",
	})
	if err != nil {
		return nil, fmt.Errorf("读取 aTrust 会话配置失败：%w", err)
	}
	if cfgResp.StatusCode >= 400 {
		return nil, fmt.Errorf("读取 aTrust 会话配置异常（HTTP %d）", cfgResp.StatusCode)
	}
	var cfgPayload struct {
		Code int `json:"code"`
		Data struct {
			CSRFToken string `json:"csrfToken"`
		} `json:"data"`
	}
	if err := json.Unmarshal(cfgBody, &cfgPayload); err != nil {
		return nil, fmt.Errorf("解析 aTrust 会话配置响应失败：%w", err)
	}
	if cfgPayload.Code != 0 {
		return nil, fmt.Errorf("读取 aTrust 会话配置失败（%d）", cfgPayload.Code)
	}
	csrfToken := strings.TrimSpace(cfgPayload.Data.CSRFToken)
	if csrfToken == "" {
		csrfToken = strings.TrimSpace(cfgResp.Header.Get("x-csrf-token"))
	}

	// 上报无客户端浏览器环境（pre-login env report）
	if envTicket != "" {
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
		reportURL := fmt.Sprintf(
			"%s/controller/v1/public/reportEnv?clientType=%s&platform=Windows&lang=zh-CN",
			c.portalOrigin, BrowserClientType,
		)
		repResp, repRaw, err := c.doRaw(ctx, http.MethodPost, reportURL, bytes.NewReader(envBody), map[string]string{
			"Content-Type":  "application/json;charset=UTF-8",
			"x-csrf-token":  csrfToken,
			"x-sdp-traceid": traceID,
			"Origin":        c.portalOrigin,
			"Referer":       c.portalOrigin + "/portal/shortcut.html",
			"Accept":        "application/json, text/plain, */*",
		})
		if err != nil {
			return nil, fmt.Errorf("上报 aTrust 浏览器环境失败：%w", err)
		}
		if repResp.StatusCode >= 400 {
			return nil, fmt.Errorf("上报 aTrust 浏览器环境失败（HTTP %d）", repResp.StatusCode)
		}
		var repPayload struct {
			Code    int    `json:"code"`
			Message string `json:"message"`
		}
		if err := json.Unmarshal(repRaw, &repPayload); err != nil {
			return nil, fmt.Errorf("解析 aTrust 环境上报响应失败：%w", err)
		}
		if repPayload.Code != 0 {
			return nil, fmt.Errorf("上报 aTrust 环境被拒绝（%d）：%s", repPayload.Code, repPayload.Message)
		}
	}

	// 完成最终认证检查，确认在线
	checkURL := fmt.Sprintf(
		"%s/passport/v1/auth/authCheck?clientType=%s&platform=Windows&lang=zh-CN",
		c.portalOrigin, BrowserClientType,
	)
	chkResp, chkRaw, err := c.doRaw(ctx, http.MethodGet, checkURL, nil, map[string]string{
		"x-csrf-token":  csrfToken,
		"x-sdp-traceid": traceID,
		"Referer":       c.portalOrigin + "/portal/shortcut.html",
		"Accept":        "application/json, text/plain, */*",
	})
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
			OnlineInfo  struct {
				IsOnline bool   `json:"isOnline"`
				UserName string `json:"userName"`
			} `json:"onlineInfo"`
		} `json:"data"`
	}
	if err := json.Unmarshal(chkRaw, &chkPayload); err != nil {
		return nil, fmt.Errorf("解析 aTrust 在线确认响应失败：%w", err)
	}
	if chkPayload.Code != 0 {
		return nil, fmt.Errorf("aTrust 认证确认失败（%d）：%s", chkPayload.Code, nonEmptyStr(chkPayload.Message, "请重试"))
	}
	if !chkPayload.Data.OnlineInfo.IsOnline {
		nextSvc := strings.TrimSpace(chkPayload.Data.NextService)
		if nextSvc != "" {
			return &LoginOutcome{
				Status:    StatusFallbackBrowser,
				Message:   fmt.Sprintf("aTrust 网关要求额外认证步骤（%s），请改用内置浏览器完成登录", nextSvc),
				PortalURL: c.portalOrigin,
			}, nil
		}
		return &LoginOutcome{
			Status:    StatusFallbackBrowser,
			Message:   "aTrust 网关未确认在线状态，请改用内置浏览器完成登录",
			PortalURL: c.portalOrigin,
		}, nil
	}

	if strings.TrimSpace(username) != "" {
		c.session.SetUsername(username)
	}
	if err := c.session.Save(c.source); err != nil {
		return nil, fmt.Errorf("保存 aTrust 会话失败：%w", err)
	}

	// 立即访问教务泛域名触发 /controller/v1/public/verify 换取 sdp_user_token
	if err := c.EnsureWebProxyToken(ctx); err != nil {
		return nil, err
	}

	return &LoginOutcome{
		Status:  StatusDone,
		Message: "校园 VPN（aTrust）已连接",
		Online: &OnlineInfo{
			IsOnline:    true,
			HasWebProxy: c.session.HasWebProxyToken(),
			Username:    c.session.Username(),
			DisplayName: strings.TrimSpace(chkPayload.Data.OnlineInfo.UserName),
		},
	}, nil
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
			if c.isPortalLoginRedirect(resolved) {
				return ErrVPNExpired
			}
			parsed, err := url.Parse(resolved)
			if err != nil {
				return fmt.Errorf("解析代理跳转地址失败：%w", err)
			}
			if !strings.EqualFold(parsed.Scheme, "http") && !strings.EqualFold(parsed.Scheme, "https") {
				return fmt.Errorf("代理跳转到不支持的协议（%s）", parsed.Scheme)
			}
			host := normalizeCookieDomain(parsed.Hostname())
			// 只允许在 aTrust 门户和教务泛域名之间跟进票据换取跳转
			if !c.isPortalURL(parsed) && host != c.academicHost && !IsATrustHost(host) {
				return fmt.Errorf("代理跳转到未知域名（%s）", host)
			}
			current = resolved
			continue
		}
		if resp.StatusCode >= 400 {
			if resp.StatusCode == http.StatusUnauthorized || resp.StatusCode == http.StatusForbidden {
				return ErrVPNExpired
			}
			return fmt.Errorf("通过 aTrust 代理访问教务入口异常（HTTP %d）", resp.StatusCode)
		}

		// 非重定向响应：检查是否落到了门户壳页
		parsedCur, _ := url.Parse(current)
		if parsedCur != nil && c.isPortalURL(parsedCur) {
			return ErrVPNExpired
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
	resp, body, err := c.doRaw(ctx, http.MethodGet, authCfgURL, nil, map[string]string{
		"x-sdp-traceid": c.currentTraceID(),
		"Accept":        "application/json, text/plain, */*",
	})
	if err != nil {
		return nil, fmt.Errorf("检查 aTrust 在线状态失败：%w", err)
	}
	if resp.StatusCode == http.StatusOK {
		var payload struct {
			Code int `json:"code"`
			Data struct {
				IsLogin any `json:"isLogin"`
			} `json:"data"`
		}
		if json.Unmarshal(body, &payload) == nil && payload.Code == 0 && isTruthyLogin(payload.Data.IsLogin) {
			if !c.session.HasWebProxyToken() {
				if err := c.EnsureWebProxyToken(ctx); err != nil {
					if errors.Is(err, ErrVPNExpired) {
						return &OnlineInfo{IsOnline: false}, nil
					}
					return nil, err
				}
			}
			return &OnlineInfo{
				IsOnline:    true,
				HasWebProxy: c.session.HasWebProxyToken(),
				Username:    c.session.Username(),
			}, nil
		}
	}

	// 兜底：若仅持有 sdp_user_token（例如由外部导入），探测一次教务代理入口确认是否可用
	if c.session.HasWebProxyToken() {
		if err := c.EnsureWebProxyToken(ctx); err == nil {
			return &OnlineInfo{
				IsOnline:    true,
				HasWebProxy: true,
				Username:    c.session.Username(),
			}, nil
		}
	}
	return &OnlineInfo{IsOnline: false}, nil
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
			var payload struct {
				Data struct {
					CSRFToken string `json:"csrfToken"`
				} `json:"data"`
			}
			if json.Unmarshal(body, &payload) == nil {
				csrfToken = strings.TrimSpace(payload.Data.CSRFToken)
			}
			if csrfToken == "" && cfgResp != nil {
				csrfToken = strings.TrimSpace(cfgResp.Header.Get("x-csrf-token"))
			}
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
	for _, ck := range c.session.ExportCookies() {
		if ck.Name == "straceid" && ck.Value != "" {
			return ck.Value
		}
	}
	return randomTraceID()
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
		LoginURL:   loginURL,
	}

	// 优先读取密码登录表单（#pwdFromId）内的隐藏字段，避免串用短信/扫码表单的 execution
	pwdForm := findElementByID(doc, "pwdFromId")
	if pwdForm != nil {
		collectCASInputs(pwdForm, ch)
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
	reMaskedPhoneRe     = regexp.MustCompile(`1\d{2}\*{4}\d{4}`)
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
		if v := strings.TrimSpace(fields["isMultifactor"]); v != "" {
			mfa.IsMultifactor = v
		}
		if v := strings.TrimSpace(fields["userName"]); v != "" && mfa.Username == "" {
			mfa.Username = v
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
		})
	}

	if mfa.MaskedPhone == "" {
		if m := reMaskedPhoneRe.FindString(rawHTML); m != "" {
			mfa.MaskedPhone = m
		}
	}
	if mfa.IsMultifactor == "" {
		mfa.IsMultifactor = "true"
	}
	mfa.SupportedSMS = mfa.ReAuthType == "3"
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

// compositeJar 把 aTrust 网关 Cookie 路由给持久化 Session，把 CAS 登录临时 Cookie 路由给内存 jar。
type compositeJar struct {
	gateway   *Session
	ephemeral *memoryJar
}

func (j *compositeJar) SetCookies(u *url.URL, cookies []*http.Cookie) {
	if len(cookies) == 0 {
		return
	}
	var gw, eph []*http.Cookie
	j.gateway.mu.Lock()
	for _, c := range cookies {
		if j.gateway.isGatewayCookieLocked(u, c) {
			gw = append(gw, c)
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
	seen := make(map[string]bool, len(gw))
	out := make([]*http.Cookie, 0, len(gw)+len(eph))
	for _, c := range gw {
		seen[c.Name] = true
		out = append(out, c)
	}
	for _, c := range eph {
		if !seen[c.Name] {
			out = append(out, c)
		}
	}
	return out
}
