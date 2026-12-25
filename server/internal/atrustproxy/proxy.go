// Package atrustproxy 为自托管 Web 部署提供可选的、按浏览器会话严格隔离的
// 哈理工 aTrust 2.0 无客户端（WebProxy）认证与反代中继。
//
// 安全与隐私边界：
//   - 默认关闭（需显式配置 ATRUST_PROXY_ENABLED=true 才注册路由）；
//   - 严格域名白名单：仅允许访问 atrust.hrbust.edu.cn、auth.hrbust.edu.cn、
//     jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080（以及直连 jwzx.hrbust.edu.cn），拒绝 SSRF；
//   - 每位浏览器用户由独立随机 HttpOnly Cookie（bh_atrust_sid）隔离各自的上游 CookieJar，
//     有界容量 + 空闲 TTL 自动回收，绝不共享全局会话，绝不将密码或上游 Cookie 写入日志或数据库。
package atrustproxy

import (
	"bytes"
	"context"
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"math/big"
	"net/http"
	"net/url"
	"regexp"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/gin-gonic/gin"
	"golang.org/x/net/html"
)

const (
	DefaultPortalOrigin   = "https://atrust.hrbust.edu.cn"
	DefaultPortalHost     = "atrust.hrbust.edu.cn"
	DefaultPanDomain      = "atrust.hrbust.edu.cn"
	DefaultCASOrigin      = "https://auth.hrbust.edu.cn"
	DefaultCASDomain      = "cas98874"
	DefaultAcademicOrigin = "http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080"
	DefaultAcademicHost   = "jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn"
	OfficialAcademicBase  = "http://jwzx.hrbust.edu.cn"

	SessionCookieName    = "bh_atrust_sid"
	AcademicBaseHeader   = "X-BetterHRBUST-Academic-Base"
	VPNExpiredHeader     = "X-BetterHRBUST-VPN-Expired"
	BrowserClientType    = "SDPBrowserClient"
	DefaultUserAgent     = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36 BetterHRBUST"
	wiseduAESChars       = "ABCDEFGHJKMNPQRSTWXYZabcdefhijkmnprstwxyz2345678"
	maxSessionsDefault   = 256
	sessionTTLDefault    = 2 * time.Hour
	maxUpstreamBodyBytes = 12 << 20
)

var ErrVPNExpired = errors.New("校园 VPN（aTrust）未连接或会话已过期，请先重新连接 aTrust")

// Config 允许自定义端点与会话上限（主要用于单元测试）。
type Config struct {
	PortalOrigin   string
	CASOrigin      string
	AcademicOrigin string
	CASDomain      string
	MaxSessions    int
	SessionTTL     time.Duration
	SecureCookie   bool
}

type storedCookie struct {
	Name     string
	Value    string
	Domain   string
	HostOnly bool
	Path     string
	Secure   bool
	Expires  time.Time
}

type scopedJar struct {
	mu      sync.Mutex
	cookies map[string]storedCookie
}

func newScopedJar() *scopedJar {
	return &scopedJar{cookies: map[string]storedCookie{}}
}

func (j *scopedJar) Clear() {
	j.mu.Lock()
	j.cookies = map[string]storedCookie{}
	j.mu.Unlock()
}

func (j *scopedJar) SetCookies(u *url.URL, list []*http.Cookie) {
	if u == nil || len(list) == 0 {
		return
	}
	j.mu.Lock()
	defer j.mu.Unlock()
	now := time.Now()
	reqHost := normalizeDomain(u.Hostname())
	for _, c := range list {
		if c == nil || strings.TrimSpace(c.Name) == "" {
			continue
		}
		rawDom := strings.TrimSpace(c.Domain)
		hostOnly := rawDom == ""
		dom := normalizeDomain(rawDom)
		if dom == "" {
			dom = reqHost
		}
		if reqHost != "" && dom != reqHost && !strings.HasSuffix(reqHost, "."+dom) {
			continue
		}
		p := normalizePath(c.Path)
		key := dom + "\x1f" + p + "\x1f" + c.Name
		if c.MaxAge < 0 || (!c.Expires.IsZero() && c.Expires.Before(now)) || c.Value == "" {
			delete(j.cookies, key)
			continue
		}
		var exp time.Time
		if c.MaxAge > 0 {
			exp = now.Add(time.Duration(c.MaxAge) * time.Second)
		} else if !c.Expires.IsZero() {
			exp = c.Expires
		}
		j.cookies[key] = storedCookie{
			Name:     c.Name,
			Value:    c.Value,
			Domain:   dom,
			HostOnly: hostOnly,
			Path:     p,
			Secure:   c.Secure,
			Expires:  exp,
		}
	}
}

func (j *scopedJar) Cookies(u *url.URL) []*http.Cookie {
	if u == nil {
		return nil
	}
	j.mu.Lock()
	defer j.mu.Unlock()
	host := normalizeDomain(u.Hostname())
	isHTTPS := strings.EqualFold(u.Scheme, "https")
	reqPath := u.Path
	if reqPath == "" {
		reqPath = "/"
	}
	now := time.Now()
	var out []*http.Cookie
	for _, c := range j.cookies {
		if !c.Expires.IsZero() && c.Expires.Before(now) {
			continue
		}
		if c.Secure && !isHTTPS {
			continue
		}
		if !domainMatches(host, c.Domain, c.HostOnly) {
			continue
		}
		if !pathMatches(reqPath, c.Path) {
			continue
		}
		out = append(out, &http.Cookie{Name: c.Name, Value: c.Value, Domain: c.Domain, Path: c.Path})
	}
	return out
}

func (j *scopedJar) HasCookie(name string) bool {
	j.mu.Lock()
	defer j.mu.Unlock()
	now := time.Now()
	for _, c := range j.cookies {
		if !c.Expires.IsZero() && c.Expires.Before(now) {
			continue
		}
		if strings.EqualFold(c.Name, name) && c.Value != "" {
			return true
		}
	}
	return false
}

func (j *scopedJar) CookieValue(name string) string {
	j.mu.Lock()
	defer j.mu.Unlock()
	now := time.Now()
	for _, c := range j.cookies {
		if !c.Expires.IsZero() && c.Expires.Before(now) {
			continue
		}
		if c.Name == name && c.Value != "" {
			return c.Value
		}
	}
	return ""
}

type loginChallenge struct {
	ServiceURL string
	LoginURL   string
	Salt       string
	Execution  string
	LT         string
}

type mfaChallenge struct {
	Service       string
	ReAuthType    string
	IsMultifactor string
	Username      string
	MaskedPhone   string
	ViewURL       string
}

type userSession struct {
	id         string
	mu         sync.Mutex
	lastActive time.Time
	deviceID   string
	username   string
	gwJar      *scopedJar
	casJar     *scopedJar
	challenge  *loginChallenge
	mfa        *mfaChallenge
}

// Handler 管理多用户隔离的 aTrust 代理与认证接口。
type Handler struct {
	portalOrigin      string
	portalAuthority   string
	casOrigin         string
	casAuthority      string
	academicOrigin    string
	academicAuthority string
	academicHost      string
	casDomain         string
	maxSessions       int
	sessionTTL        time.Duration
	secureCookie      bool

	mu       sync.Mutex
	sessions map[string]*userSession
}

// New 创建 aTrust 代理处理器。
func New(cfg Config) *Handler {
	portalOrigin := strings.TrimRight(strings.TrimSpace(cfg.PortalOrigin), "/")
	if portalOrigin == "" {
		portalOrigin = DefaultPortalOrigin
	}
	casOrigin := strings.TrimRight(strings.TrimSpace(cfg.CASOrigin), "/")
	if casOrigin == "" {
		casOrigin = DefaultCASOrigin
	}
	academicOrigin := strings.TrimRight(strings.TrimSpace(cfg.AcademicOrigin), "/")
	if academicOrigin == "" {
		academicOrigin = DefaultAcademicOrigin
	}
	casDomain := strings.TrimSpace(cfg.CASDomain)
	if casDomain == "" {
		casDomain = DefaultCASDomain
	}
	maxSess := cfg.MaxSessions
	if maxSess <= 0 {
		maxSess = maxSessionsDefault
	}
	ttl := cfg.SessionTTL
	if ttl <= 0 {
		ttl = sessionTTLDefault
	}
	return &Handler{
		portalOrigin:      portalOrigin,
		portalAuthority:   effectiveAuthorityFromRaw(portalOrigin),
		casOrigin:         casOrigin,
		casAuthority:      effectiveAuthorityFromRaw(casOrigin),
		academicOrigin:    academicOrigin,
		academicAuthority: effectiveAuthorityFromRaw(academicOrigin),
		academicHost:      hostFromRaw(academicOrigin),
		casDomain:         casDomain,
		maxSessions:       maxSess,
		sessionTTL:        ttl,
		secureCookie:      cfg.SecureCookie,
		sessions:          map[string]*userSession{},
	}
}

// RegisterRoutes 在 Gin 引擎上注册 `/__atrust/*`、`/academic/*` 与 `/homepage/*` 路由。
func (h *Handler) RegisterRoutes(r gin.IRoutes) {
	r.GET("/__atrust/status", h.HandleStatus)
	r.GET("/__atrust/captcha", h.HandleCaptcha)
	r.POST("/__atrust/login", h.HandleLogin)
	r.POST("/__atrust/sms/send", h.HandleSendSMS)
	r.POST("/__atrust/sms/verify", h.HandleVerifySMS)
	r.POST("/__atrust/check", h.HandleCheckOnline)
	r.POST("/__atrust/logout", h.HandleLogout)

	r.Any("/academic/*path", h.HandleProxy("/academic"))
	r.Any("/homepage/*path", h.HandleProxy("/homepage"))
}

func (h *Handler) getOrCreateSession(c *gin.Context, create bool) *userSession {
	sid, _ := c.Cookie(SessionCookieName)
	sid = strings.TrimSpace(sid)

	h.mu.Lock()
	defer h.mu.Unlock()
	now := time.Now()
	// 定期惰性清理过期会话
	for k, s := range h.sessions {
		if now.Sub(s.lastActive) > h.sessionTTL {
			delete(h.sessions, k)
		}
	}
	if sid != "" {
		if s, ok := h.sessions[sid]; ok {
			s.lastActive = now
			return s
		}
	}
	if !create {
		return nil
	}
	// 容量达到上限时淘汰最久未活跃会话（LRU）
	if len(h.sessions) >= h.maxSessions {
		var oldestKey string
		var oldestTime time.Time
		for k, s := range h.sessions {
			if oldestKey == "" || s.lastActive.Before(oldestTime) {
				oldestKey = k
				oldestTime = s.lastActive
			}
		}
		if oldestKey != "" {
			delete(h.sessions, oldestKey)
		}
	}
	newID := randomHex(32)
	s := &userSession{
		id:         newID,
		lastActive: now,
		deviceID:   "00" + randomHex(16),
		gwJar:      newScopedJar(),
		casJar:     newScopedJar(),
	}
	h.sessions[newID] = s
	c.SetSameSite(http.SameSiteLaxMode)
	c.SetCookie(SessionCookieName, newID, int(h.sessionTTL.Seconds()), "/", "", h.isRequestHTTPS(c), true)
	return s
}

func (h *Handler) isRequestHTTPS(c *gin.Context) bool {
	return h.secureCookie ||
		c.Request.TLS != nil ||
		strings.EqualFold(strings.TrimSpace(c.GetHeader("X-Forwarded-Proto")), "https")
}

func (h *Handler) checkSameOriginPost(c *gin.Context) bool {
	if origin := strings.TrimSpace(c.GetHeader("Origin")); origin != "" {
		u, err := url.Parse(origin)
		if err != nil {
			return false
		}
		return strings.EqualFold(u.Host, c.Request.Host)
	}
	if referer := strings.TrimSpace(c.GetHeader("Referer")); referer != "" {
		u, err := url.Parse(referer)
		if err != nil {
			return false
		}
		return strings.EqualFold(u.Host, c.Request.Host)
	}
	return true
}

func (h *Handler) HandleStatus(c *gin.Context) {
	s := h.getOrCreateSession(c, false)
	if s == nil {
		c.JSON(http.StatusOK, gin.H{
			"supported":   true,
			"connected":   false,
			"hasPortal":   false,
			"hasWebProxy": false,
			"username":    "",
		})
		return
	}
	s.mu.Lock()
	hasPortal := s.gwJar.HasCookie("sid") && s.gwJar.HasCookie("sid.sig")
	hasWebProxy := s.gwJar.HasCookie("sdp_user_token")
	user := s.username
	s.mu.Unlock()
	c.JSON(http.StatusOK, gin.H{
		"supported":   true,
		"connected":   hasPortal || hasWebProxy,
		"hasPortal":   hasPortal,
		"hasWebProxy": hasWebProxy,
		"username":    user,
	})
}

func (h *Handler) HandleCaptcha(c *gin.Context) {
	s := h.getOrCreateSession(c, true)
	s.mu.Lock()
	defer s.mu.Unlock()
	img, ct, err := h.fetchCASCaptcha(c.Request.Context(), s)
	if err != nil {
		c.JSON(http.StatusBadGateway, gin.H{"error": err.Error()})
		return
	}
	c.JSON(http.StatusOK, gin.H{
		"captchaDataUrl": "data:" + ct + ";base64," + base64.StdEncoding.EncodeToString(img),
	})
}

func (h *Handler) HandleLogin(c *gin.Context) {
	if !h.checkSameOriginPost(c) {
		c.JSON(http.StatusForbidden, gin.H{"error": "拒绝跨站请求"})
		return
	}
	var req struct {
		Username string `json:"username"`
		Password string `json:"password"`
		Captcha  string `json:"captcha"`
	}
	if err := c.ShouldBindJSON(&req); err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "请求参数格式错误"})
		return
	}
	user := strings.TrimSpace(req.Username)
	if user == "" || req.Password == "" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "请输入统一身份认证学工号和密码"})
		return
	}
	s := h.getOrCreateSession(c, true)
	s.mu.Lock()
	defer s.mu.Unlock()

	ctx, cancel := context.WithTimeout(c.Request.Context(), 35*time.Second)
	defer cancel()

	if s.challenge == nil || s.challenge.Execution == "" {
		ch, err := h.beginCASLogin(ctx, s)
		if err != nil {
			c.JSON(http.StatusBadGateway, gin.H{"error": err.Error()})
			return
		}
		s.challenge = ch
	}

	encPwd, err := encryptCASPassword(req.Password, s.challenge.Salt)
	if err != nil {
		c.JSON(http.StatusInternalServerError, gin.H{"error": err.Error()})
		return
	}
	form := url.Values{}
	form.Set("username", user)
	form.Set("password", encPwd)
	form.Set("captcha", strings.TrimSpace(req.Captcha))
	form.Set("_eventId", "submit")
	form.Set("cllt", "userNameLogin")
	form.Set("dllt", "generalLogin")
	form.Set("lt", s.challenge.LT)
	form.Set("execution", s.challenge.Execution)

	resp, body, err := h.doNoRedirect(ctx, s, http.MethodPost, s.challenge.LoginURL, strings.NewReader(form.Encode()), map[string]string{
		"Content-Type": "application/x-www-form-urlencoded",
		"Origin":       h.casOrigin,
		"Referer":      s.challenge.LoginURL,
	})
	if err != nil {
		s.challenge = nil
		c.JSON(http.StatusBadGateway, gin.H{"error": "提交统一身份认证失败：" + err.Error()})
		return
	}
	if isRedirect(resp.StatusCode) {
		h.respondCASRedirect(c, ctx, s, s.challenge.LoginURL, resp.Header.Get("Location"), s.challenge.ServiceURL, user)
		return
	}
	htmlText := string(body)
	if refreshed, pErr := parseCASLoginHTML(htmlText, s.challenge.ServiceURL, s.challenge.LoginURL); pErr == nil {
		s.challenge = refreshed
	} else {
		s.challenge = nil
	}
	tip := extractCASError(htmlText)
	if strings.Contains(tip, "验证码") || h.checkNeedCASCaptcha(ctx, s, user) {
		img, ct, _ := h.fetchCASCaptcha(ctx, s)
		dataURL := ""
		if len(img) > 0 {
			dataURL = "data:" + ct + ";base64," + base64.StdEncoding.EncodeToString(img)
		}
		msg := tip
		if msg == "" {
			msg = "统一身份认证需要输入图片验证码"
		}
		c.JSON(http.StatusOK, gin.H{
			"status":         "need_captcha",
			"message":        msg,
			"captchaDataUrl": dataURL,
		})
		return
	}
	if tip == "" {
		tip = "统一身份认证登录失败，请检查学工号和密码"
	}
	c.JSON(http.StatusUnauthorized, gin.H{"error": tip})
}

func (h *Handler) HandleSendSMS(c *gin.Context) {
	if !h.checkSameOriginPost(c) {
		c.JSON(http.StatusForbidden, gin.H{"error": "拒绝跨站请求"})
		return
	}
	s := h.getOrCreateSession(c, false)
	if s == nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "请先提交统一身份认证学工号与密码"})
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.mfa == nil || s.mfa.ReAuthType != "3" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "当前不在短信二次验证阶段"})
		return
	}
	ctx, cancel := context.WithTimeout(c.Request.Context(), 25*time.Second)
	defer cancel()

	form := url.Values{}
	form.Set("userName", s.mfa.Username)
	form.Set("authCodeTypeName", "reAuthDynamicCodeType")
	endpoint := h.casOrigin + "/authserver/dynamicCode/getDynamicCodeByReauth.do"
	resp, body, err := h.doNoRedirect(ctx, s, http.MethodPost, endpoint, strings.NewReader(form.Encode()), map[string]string{
		"Content-Type":     "application/x-www-form-urlencoded; charset=UTF-8",
		"X-Requested-With": "XMLHttpRequest",
		"Origin":           h.casOrigin,
		"Referer":          s.mfa.ViewURL,
	})
	if err != nil || resp.StatusCode >= 400 {
		c.JSON(http.StatusBadGateway, gin.H{"error": "请求发送短信验证码失败"})
		return
	}
	var payload struct {
		Res           string `json:"res"`
		Mobile        string `json:"mobile"`
		ReturnMessage string `json:"returnMessage"`
		Msg           string `json:"msg"`
		CodeTime      int    `json:"codeTime"`
	}
	if err := json.Unmarshal(body, &payload); err != nil {
		c.JSON(http.StatusBadGateway, gin.H{"error": "解析短信接口响应失败"})
		return
	}
	if !strings.EqualFold(payload.Res, "success") && !strings.EqualFold(payload.Res, "ok") {
		msg := strings.TrimSpace(payload.ReturnMessage)
		if msg == "" {
			msg = strings.TrimSpace(payload.Msg)
		}
		if msg == "" {
			msg = "发送短信验证码失败"
		}
		c.JSON(http.StatusBadRequest, gin.H{"error": msg})
		return
	}
	if payload.Mobile != "" {
		s.mfa.MaskedPhone = payload.Mobile
	}
	cd := payload.CodeTime
	if cd <= 0 {
		cd = 120
	}
	c.JSON(http.StatusOK, gin.H{
		"mobile":          s.mfa.MaskedPhone,
		"message":         nonEmpty(payload.ReturnMessage, "短信验证码已发送"),
		"cooldownSeconds": cd,
	})
}

func (h *Handler) HandleVerifySMS(c *gin.Context) {
	if !h.checkSameOriginPost(c) {
		c.JSON(http.StatusForbidden, gin.H{"error": "拒绝跨站请求"})
		return
	}
	var req struct {
		Code          string `json:"code"`
		SkipTmpReAuth *bool  `json:"skipTmpReAuth"`
	}
	if err := c.ShouldBindJSON(&req); err != nil || strings.TrimSpace(req.Code) == "" {
		c.JSON(http.StatusBadRequest, gin.H{"error": "请输入短信验证码"})
		return
	}
	s := h.getOrCreateSession(c, false)
	if s == nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "请先提交统一身份认证学工号与密码"})
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.mfa == nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "当前不在短信二次验证阶段"})
		return
	}
	skip := true
	if req.SkipTmpReAuth != nil {
		skip = *req.SkipTmpReAuth
	}
	ctx, cancel := context.WithTimeout(c.Request.Context(), 40*time.Second)
	defer cancel()

	form := url.Values{}
	form.Set("service", s.mfa.Service)
	form.Set("reAuthType", nonEmpty(s.mfa.ReAuthType, "3"))
	form.Set("isMultifactor", nonEmpty(s.mfa.IsMultifactor, "true"))
	form.Set("password", "")
	form.Set("dynamicCode", strings.TrimSpace(req.Code))
	form.Set("uuid", "")
	form.Set("answer1", "")
	form.Set("answer2", "")
	form.Set("otpCode", "")
	form.Set("skipTmpReAuth", strconv.FormatBool(skip))

	submitURL := h.casOrigin + "/authserver/reAuthCheck/reAuthSubmit.do"
	resp, body, err := h.doNoRedirect(ctx, s, http.MethodPost, submitURL, strings.NewReader(form.Encode()), map[string]string{
		"Content-Type":     "application/x-www-form-urlencoded; charset=UTF-8",
		"X-Requested-With": "XMLHttpRequest",
		"Origin":           h.casOrigin,
		"Referer":          s.mfa.ViewURL,
	})
	if err != nil || resp.StatusCode >= 400 {
		c.JSON(http.StatusBadGateway, gin.H{"error": "提交短信验证码失败"})
		return
	}
	var payload struct {
		Code string `json:"code"`
		Msg  string `json:"msg"`
	}
	if err := json.Unmarshal(body, &payload); err != nil {
		c.JSON(http.StatusBadGateway, gin.H{"error": "解析短信验证响应失败"})
		return
	}
	if !strings.EqualFold(payload.Code, "reAuth_success") && !strings.Contains(strings.ToLower(payload.Code), "success") {
		c.JSON(http.StatusUnauthorized, gin.H{"error": nonEmpty(payload.Msg, "短信验证码错误或已过期")})
		return
	}

	retryURL := fmt.Sprintf("%s/authserver/login?service=%s", h.casOrigin, url.QueryEscape(s.mfa.Service))
	retryResp, _, err := h.doNoRedirect(ctx, s, http.MethodGet, retryURL, nil, nil)
	if err != nil || !isRedirect(retryResp.StatusCode) {
		c.JSON(http.StatusBadGateway, gin.H{"error": "短信验证通过，但获取 aTrust 登录票据失败"})
		return
	}
	h.respondCASRedirect(c, ctx, s, retryURL, retryResp.Header.Get("Location"), s.mfa.Service, s.mfa.Username)
}

func (h *Handler) HandleCheckOnline(c *gin.Context) {
	if !h.checkSameOriginPost(c) {
		c.JSON(http.StatusForbidden, gin.H{"error": "拒绝跨站请求"})
		return
	}
	s := h.getOrCreateSession(c, false)
	if s == nil {
		c.JSON(http.StatusOK, gin.H{"online": false, "hasWebProxy": false, "username": ""})
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	ctx, cancel := context.WithTimeout(c.Request.Context(), 20*time.Second)
	defer cancel()

	// 始终带 mod=1，避免重置网关会话
	cfgURL := fmt.Sprintf("%s/passport/v1/public/authConfig?mod=1&clientType=%s&platform=Windows&lang=zh-CN", h.portalOrigin, BrowserClientType)
	resp, body, err := h.doNoRedirect(ctx, s, http.MethodGet, cfgURL, nil, map[string]string{
		"x-sdp-traceid": nonEmpty(s.gwJar.CookieValue("straceid"), randomHex(8)),
	})
	online := false
	if err == nil && resp.StatusCode == http.StatusOK {
		var parsed struct {
			Data struct {
				IsLogin any `json:"isLogin"`
			} `json:"data"`
		}
		if json.Unmarshal(body, &parsed) == nil && isTruthyLogin(parsed.Data.IsLogin) {
			online = true
			if !s.gwJar.HasCookie("sdp_user_token") {
				_ = h.ensureWebProxyToken(ctx, s)
			}
		}
	}
	c.JSON(http.StatusOK, gin.H{
		"online":      online,
		"hasWebProxy": s.gwJar.HasCookie("sdp_user_token"),
		"username":    s.username,
	})
}

func (h *Handler) HandleLogout(c *gin.Context) {
	if !h.checkSameOriginPost(c) {
		c.JSON(http.StatusForbidden, gin.H{"error": "拒绝跨站请求"})
		return
	}
	sid, _ := c.Cookie(SessionCookieName)
	h.mu.Lock()
	s := h.sessions[strings.TrimSpace(sid)]
	delete(h.sessions, strings.TrimSpace(sid))
	h.mu.Unlock()
	if s != nil {
		s.mu.Lock()
		if s.gwJar.HasCookie("sid") || s.gwJar.HasCookie("sdp_user_token") {
			ctx, cancel := context.WithTimeout(c.Request.Context(), 5*time.Second)
			traceID := nonEmpty(s.gwJar.CookieValue("straceid"), randomHex(8))
			cfgURL := fmt.Sprintf("%s/passport/v1/public/authConfig?mod=1&clientType=%s&platform=Windows&lang=zh-CN", h.portalOrigin, BrowserClientType)
			csrf := ""
			if cfgResp, cfgBody, err := h.doNoRedirect(ctx, s, http.MethodGet, cfgURL, nil, map[string]string{
				"x-sdp-traceid": traceID,
				"Referer":       h.portalOrigin + "/portal/shortcut.html",
			}); err == nil {
				var cfgPayload struct {
					Data struct {
						CSRFToken string `json:"csrfToken"`
					} `json:"data"`
				}
				_ = json.Unmarshal(cfgBody, &cfgPayload)
				csrf = nonEmpty(strings.TrimSpace(cfgPayload.Data.CSRFToken), strings.TrimSpace(cfgResp.Header.Get("x-csrf-token")))
			}
			logoutURL := fmt.Sprintf("%s/passport/v1/auth/logout?clientType=%s&platform=Windows&lang=zh-CN", h.portalOrigin, BrowserClientType)
			_, _, _ = h.doNoRedirect(ctx, s, http.MethodPost, logoutURL, strings.NewReader(`{}`), map[string]string{
				"Content-Type":  "application/json;charset=UTF-8",
				"x-csrf-token":  csrf,
				"x-sdp-traceid": traceID,
				"Origin":        h.portalOrigin,
				"Referer":       h.portalOrigin + "/portal/shortcut.html",
			})
			cancel()
		}
		s.gwJar.Clear()
		s.casJar.Clear()
		s.mu.Unlock()
	}
	c.SetSameSite(http.SameSiteLaxMode)
	c.SetCookie(SessionCookieName, "", -1, "/", "", h.isRequestHTTPS(c), true)
	c.JSON(http.StatusOK, gin.H{"ok": true})
}

// HandleProxy 转发 `/academic/*` 与 `/homepage/*`，仅允许官方教务与哈理工 aTrust WebProxy 教务地址。
func (h *Handler) HandleProxy(prefix string) gin.HandlerFunc {
	return func(c *gin.Context) {
		rawBase := strings.TrimSpace(c.GetHeader(AcademicBaseHeader))
		useATrust := h.isATrustBaseHeader(rawBase)
		targetOrigin := OfficialAcademicBase
		if useATrust {
			targetOrigin = h.academicOrigin
		} else if rawBase != "" && !h.isOfficialBaseHeader(rawBase) {
			// 安全白名单：自托管服务端代理绝不做开放式任意目标转发
			c.JSON(http.StatusForbidden, gin.H{"error": "仅允许代理官方教务在线或哈理工 aTrust 网关地址"})
			return
		}

		var s *userSession
		if useATrust {
			s = h.getOrCreateSession(c, false)
			if s == nil || (!s.gwJar.HasCookie("sdp_user_token") && !s.gwJar.HasCookie("sid")) {
				c.Header(VPNExpiredHeader, "1")
				c.JSON(http.StatusNetworkAuthenticationRequired, gin.H{"error": ErrVPNExpired.Error()})
				return
			}
		}

		reqPath := prefix + c.Param("path")
		if c.Request.URL.RawQuery != "" {
			reqPath += "?" + c.Request.URL.RawQuery
		}
		targetURL := targetOrigin + reqPath

		var bodyBytes []byte
		if c.Request.Body != nil {
			var err error
			bodyBytes, err = io.ReadAll(io.LimitReader(c.Request.Body, maxUpstreamBodyBytes))
			if err != nil {
				c.JSON(http.StatusBadRequest, gin.H{"error": "读取请求体失败"})
				return
			}
		}

		ctx, cancel := context.WithTimeout(c.Request.Context(), 30*time.Second)
		defer cancel()

		resp, err := h.forwardOnce(ctx, c, s, useATrust, targetURL, targetOrigin, prefix, bodyBytes)
		if err != nil {
			c.JSON(http.StatusBadGateway, gin.H{"error": "连接上游教务失败：" + err.Error()})
			return
		}

		// 若 aTrust 通票过期触发 /controller/v1/public/verify，在服务端静默续签后重试一次
		if useATrust && isRedirect(resp.StatusCode) {
			loc := resolveLocation(targetURL, resp.Header.Get("Location"))
			if h.isVerifyURL(loc) {
				_ = resp.Body.Close()
				s.mu.Lock()
				renewErr := h.ensureWebProxyToken(ctx, s)
				s.mu.Unlock()
				if renewErr != nil {
					c.Header(VPNExpiredHeader, "1")
					c.JSON(http.StatusNetworkAuthenticationRequired, gin.H{"error": ErrVPNExpired.Error()})
					return
				}
				resp, err = h.forwardOnce(ctx, c, s, useATrust, targetURL, targetOrigin, prefix, bodyBytes)
				if err != nil {
					c.JSON(http.StatusBadGateway, gin.H{"error": "重试上游教务失败：" + err.Error()})
					return
				}
			} else if h.isPortalLoginURL(loc) {
				_ = resp.Body.Close()
				c.Header(VPNExpiredHeader, "1")
				c.JSON(http.StatusNetworkAuthenticationRequired, gin.H{"error": ErrVPNExpired.Error()})
				return
			}
		}
		defer func() { _ = resp.Body.Close() }()

		rawResp, err := io.ReadAll(io.LimitReader(resp.Body, maxUpstreamBodyBytes))
		if err != nil {
			c.JSON(http.StatusBadGateway, gin.H{"error": "读取教务响应失败"})
			return
		}
		if useATrust && looksLikePortalShell(string(rawResp)) {
			c.Header(VPNExpiredHeader, "1")
			c.JSON(http.StatusNetworkAuthenticationRequired, gin.H{"error": ErrVPNExpired.Error()})
			return
		}

		// 复制响应头：改写 Location 与 Set-Cookie，过滤 hop-by-hop 头
		targetParsed, _ := url.Parse(targetOrigin)
		for k, vals := range resp.Header {
			lk := strings.ToLower(k)
			if lk == "content-length" || lk == "transfer-encoding" || lk == "connection" || lk == "set-cookie" || lk == "location" {
				continue
			}
			for _, v := range vals {
				c.Writer.Header().Add(k, v)
			}
		}
		if loc := strings.TrimSpace(resp.Header.Get("Location")); loc != "" {
			rewritten := rewriteUpstreamLocation(loc, targetParsed.Host, prefix)
			c.Writer.Header().Set("Location", rewritten)
		}
		for _, ck := range resp.Cookies() {
			// 网关 Cookie 留存在服务端会话，绝不暴露给浏览器；/homepage 的 JSESSIONID 不覆盖 /academic
			if isGatewayCookieName(ck.Name) {
				if useATrust && s != nil {
					s.mu.Lock()
					s.gwJar.SetCookies(targetParsed, []*http.Cookie{ck})
					s.mu.Unlock()
				}
				continue
			}
			if prefix == "/homepage" && strings.EqualFold(ck.Name, "JSESSIONID") {
				continue
			}
			outCk := *ck
			outCk.Domain = ""
			outCk.Secure = h.isRequestHTTPS(c)
			if outCk.Path == "" {
				outCk.Path = prefix
			}
			http.SetCookie(c.Writer, &outCk)
		}

		ct := resp.Header.Get("Content-Type")
		if ct == "" {
			ct = "application/octet-stream"
		}
		c.Data(resp.StatusCode, ct, rawResp)
	}
}

func (h *Handler) forwardOnce(
	ctx context.Context,
	c *gin.Context,
	s *userSession,
	useATrust bool,
	targetURL, targetOrigin, prefix string,
	bodyBytes []byte,
) (*http.Response, error) {
	var bodyReader io.Reader
	if len(bodyBytes) > 0 {
		bodyReader = bytes.NewReader(bodyBytes)
	}
	req, err := http.NewRequestWithContext(ctx, c.Request.Method, targetURL, bodyReader)
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", DefaultUserAgent)
	req.Header.Set("Referer", targetOrigin+prefix+"/")
	if accept := c.GetHeader("Accept"); accept != "" {
		req.Header.Set("Accept", accept)
	}
	if ct := c.GetHeader("Content-Type"); ct != "" {
		req.Header.Set("Content-Type", ct)
	}
	if xrw := c.GetHeader("X-Requested-With"); xrw != "" {
		req.Header.Set("X-Requested-With", xrw)
	}

	// 组装 Cookie：过滤掉本服务自己的 bh_atrust_sid，叠加当前用户的 sdp_user_token
	var cookieParts []string
	for _, ck := range c.Request.Cookies() {
		if ck.Name == SessionCookieName || isGatewayCookieName(ck.Name) {
			continue
		}
		cookieParts = append(cookieParts, ck.Name+"="+ck.Value)
	}
	if useATrust && s != nil {
		parsedTarget, _ := url.Parse(targetURL)
		s.mu.Lock()
		for _, ck := range s.gwJar.Cookies(parsedTarget) {
			cookieParts = append(cookieParts, ck.Name+"="+ck.Value)
		}
		s.mu.Unlock()
	}
	if len(cookieParts) > 0 {
		req.Header.Set("Cookie", strings.Join(cookieParts, "; "))
	}

	client := &http.Client{
		Timeout: 30 * time.Second,
		CheckRedirect: func(_ *http.Request, _ []*http.Request) error {
			return http.ErrUseLastResponse
		},
	}
	return client.Do(req)
}

// ---------- aTrust 协议内部方法 ----------

func (h *Handler) serviceURL() string {
	u, err := url.Parse(h.portalOrigin)
	if err != nil {
		return fmt.Sprintf("%s:443/passport/v1/auth/cas?sfDomain=%s", DefaultPortalOrigin, url.QueryEscape(h.casDomain))
	}
	host := u.Host
	if strings.EqualFold(u.Scheme, "https") && u.Port() == "" {
		host = u.Hostname() + ":443"
	}
	return fmt.Sprintf("%s://%s/passport/v1/auth/cas?sfDomain=%s", u.Scheme, host, url.QueryEscape(h.casDomain))
}

func (h *Handler) beginCASLogin(ctx context.Context, s *userSession) (*loginChallenge, error) {
	s.casJar.Clear()
	initURL := fmt.Sprintf("%s/passport/v1/public/authConfig?needTicket=1&clientType=%s&platform=Windows&lang=zh-CN", h.portalOrigin, BrowserClientType)
	if _, _, err := h.doNoRedirect(ctx, s, http.MethodGet, initURL, nil, map[string]string{
		"x-sdp-traceid": randomHex(8),
	}); err != nil {
		return nil, fmt.Errorf("无法连接校园 VPN 门户：%w", err)
	}
	svc := h.serviceURL()
	loginURL := fmt.Sprintf("%s/authserver/login?service=%s", h.casOrigin, url.QueryEscape(svc))
	resp, body, err := h.doNoRedirect(ctx, s, http.MethodGet, loginURL, nil, nil)
	if err != nil {
		return nil, fmt.Errorf("无法连接统一身份认证中心：%w", err)
	}
	if resp.StatusCode >= 400 {
		return nil, fmt.Errorf("统一身份认证页面返回异常（HTTP %d）", resp.StatusCode)
	}
	return parseCASLoginHTML(string(body), svc, loginURL)
}

func (h *Handler) checkNeedCASCaptcha(ctx context.Context, s *userSession, user string) bool {
	u := fmt.Sprintf("%s/authserver/checkNeedCaptcha.htl?username=%s&_=%d", h.casOrigin, url.QueryEscape(user), time.Now().UnixMilli())
	resp, body, err := h.doNoRedirect(ctx, s, http.MethodGet, u, nil, map[string]string{"X-Requested-With": "XMLHttpRequest"})
	if err != nil || resp.StatusCode >= 400 {
		return false
	}
	var parsed struct {
		IsNeed bool `json:"isNeed"`
	}
	return json.Unmarshal(body, &parsed) == nil && parsed.IsNeed
}

func (h *Handler) fetchCASCaptcha(ctx context.Context, s *userSession) ([]byte, string, error) {
	u := fmt.Sprintf("%s/authserver/getCaptcha.htl?_t=%d", h.casOrigin, time.Now().UnixMilli())
	resp, body, err := h.doNoRedirect(ctx, s, http.MethodGet, u, nil, nil)
	if err != nil || resp.StatusCode >= 400 || len(body) == 0 {
		return nil, "", errors.New("获取统一身份认证图片验证码失败")
	}
	ct := strings.TrimSpace(resp.Header.Get("Content-Type"))
	if ct == "" {
		ct = http.DetectContentType(body)
	}
	return body, ct, nil
}

func (h *Handler) respondCASRedirect(c *gin.Context, ctx context.Context, s *userSession, baseURL, loc, svc, username string) {
	curBase := baseURL
	nextLoc := strings.TrimSpace(loc)
	for hop := 0; hop < 6 && nextLoc != ""; hop++ {
		resolved := resolveLocation(curBase, nextLoc)
		parsed, err := url.Parse(resolved)
		if err != nil || !h.isAllowedRedirectURL(parsed) {
			break
		}
		lp := strings.ToLower(parsed.Path)
		if strings.Contains(lp, "/reauthcheck/") {
			resp, body, err := h.doNoRedirect(ctx, s, http.MethodGet, resolved, nil, nil)
			if err != nil || resp.StatusCode >= 400 {
				c.JSON(http.StatusBadGateway, gin.H{"error": "加载二次验证页面失败"})
				return
			}
			mfa := parseReAuthHTML(string(body), resolved, svc, username)
			s.mfa = mfa
			if mfa.ReAuthType != "3" {
				c.JSON(http.StatusOK, gin.H{
					"status":    "fallback_browser",
					"message":   fmt.Sprintf("当前账号触发非短信二次验证（类型 %s），请使用桌面端或原生客户端登录", nonEmpty(mfa.ReAuthType, "未知")),
					"portalUrl": h.portalOrigin,
				})
				return
			}
			c.JSON(http.StatusOK, gin.H{
				"status":      "need_mfa",
				"message":     "统一身份认证需要短信验证码二次验证",
				"maskedPhone": mfa.MaskedPhone,
				"reAuthType":  mfa.ReAuthType,
			})
			return
		}
		if h.isPortalURL(parsed) && strings.HasPrefix(lp, "/passport/v1/auth/cas") {
			if err := h.completeATrustCallback(ctx, s, resolved, username); err != nil {
				c.JSON(http.StatusBadGateway, gin.H{"error": err.Error()})
				return
			}
			s.challenge = nil
			s.mfa = nil
			c.JSON(http.StatusOK, gin.H{
				"status":      "done",
				"connected":   true,
				"hasWebProxy": s.gwJar.HasCookie("sdp_user_token"),
				"username":    s.username,
				"message":     "校园 VPN（aTrust）已连接",
			})
			return
		}
		resp, _, err := h.doNoRedirect(ctx, s, http.MethodGet, resolved, nil, nil)
		if err != nil || !isRedirect(resp.StatusCode) {
			break
		}
		curBase = resolved
		nextLoc = strings.TrimSpace(resp.Header.Get("Location"))
	}
	c.JSON(http.StatusOK, gin.H{
		"status":    "fallback_browser",
		"message":   "统一身份认证跳转至未预期的验证步骤",
		"portalUrl": h.portalOrigin,
	})
}

func (h *Handler) completeATrustCallback(ctx context.Context, s *userSession, callbackURL, username string) error {
	cbResp, _, err := h.doNoRedirect(ctx, s, http.MethodGet, callbackURL, nil, nil)
	if err != nil || cbResp.StatusCode >= 400 {
		return errors.New("aTrust 回调认证失败")
	}
	var envTicket string
	if loc := strings.TrimSpace(cbResp.Header.Get("Location")); loc != "" {
		if u, err := url.Parse(resolveLocation(callbackURL, loc)); err == nil {
			var scData struct {
				Ticket string `json:"ticket"`
			}
			if json.Unmarshal([]byte(u.Query().Get("data")), &scData) == nil {
				envTicket = strings.TrimSpace(scData.Ticket)
			}
		}
	}
	traceID := nonEmpty(s.gwJar.CookieValue("straceid"), randomHex(8))
	// 必须带 mod=1，绝不重置刚刚建立的 sid 会话
	cfgURL := fmt.Sprintf("%s/passport/v1/public/authConfig?mod=1&clientType=%s&platform=Windows&lang=zh-CN", h.portalOrigin, BrowserClientType)
	cfgResp, cfgBody, err := h.doNoRedirect(ctx, s, http.MethodGet, cfgURL, nil, map[string]string{
		"x-sdp-traceid": traceID,
		"Referer":       h.portalOrigin + "/portal/shortcut.html",
	})
	if err != nil || cfgResp.StatusCode >= 400 {
		return errors.New("读取 aTrust 会话配置失败")
	}
	var cfgPayload struct {
		Data struct {
			CSRFToken string `json:"csrfToken"`
		} `json:"data"`
	}
	_ = json.Unmarshal(cfgBody, &cfgPayload)
	csrf := nonEmpty(strings.TrimSpace(cfgPayload.Data.CSRFToken), strings.TrimSpace(cfgResp.Header.Get("x-csrf-token")))

	if envTicket != "" {
		envRaw, _ := json.Marshal(map[string]any{
			"ticket":   envTicket,
			"deviceId": s.deviceID,
			"env": map[string]any{
				"endpoint": map[string]any{
					"device_id": s.deviceID,
					"device":    map[string]any{"type": "browser"},
				},
			},
		})
		repURL := fmt.Sprintf("%s/controller/v1/public/reportEnv?clientType=%s&platform=Windows&lang=zh-CN", h.portalOrigin, BrowserClientType)
		repResp, repBody, err := h.doNoRedirect(ctx, s, http.MethodPost, repURL, bytes.NewReader(envRaw), map[string]string{
			"Content-Type":  "application/json;charset=UTF-8",
			"x-csrf-token":  csrf,
			"x-sdp-traceid": traceID,
			"Origin":        h.portalOrigin,
			"Referer":       h.portalOrigin + "/portal/shortcut.html",
		})
		if err != nil || repResp.StatusCode >= 400 {
			return errors.New("上报 aTrust 浏览器环境失败")
		}
		var repPayload struct {
			Code    int    `json:"code"`
			Message string `json:"message"`
		}
		if json.Unmarshal(repBody, &repPayload) == nil && repPayload.Code != 0 {
			return fmt.Errorf("上报环境被拒绝：%s", repPayload.Message)
		}
	}

	chkURL := fmt.Sprintf("%s/passport/v1/auth/authCheck?clientType=%s&platform=Windows&lang=zh-CN", h.portalOrigin, BrowserClientType)
	chkResp, chkBody, err := h.doNoRedirect(ctx, s, http.MethodGet, chkURL, nil, map[string]string{
		"x-csrf-token":  csrf,
		"x-sdp-traceid": traceID,
		"Referer":       h.portalOrigin + "/portal/shortcut.html",
	})
	if err != nil || chkResp.StatusCode >= 400 {
		return errors.New("确认 aTrust 在线状态失败")
	}
	var chkPayload struct {
		Code    int    `json:"code"`
		Message string `json:"message"`
	}
	if json.Unmarshal(chkBody, &chkPayload) == nil && chkPayload.Code != 0 {
		return fmt.Errorf("aTrust 认证确认失败：%s", chkPayload.Message)
	}
	s.username = username
	return h.ensureWebProxyToken(ctx, s)
}

func (h *Handler) ensureWebProxyToken(ctx context.Context, s *userSession) error {
	cur := h.academicOrigin + "/academic/"
	for hop := 0; hop < 10; hop++ {
		resp, body, err := h.doNoRedirect(ctx, s, http.MethodGet, cur, nil, nil)
		if err != nil {
			return err
		}
		if isRedirect(resp.StatusCode) {
			loc := strings.TrimSpace(resp.Header.Get("Location"))
			if loc == "" {
				break
			}
			resolved := resolveLocation(cur, loc)
			nextURL, parseErr := url.Parse(resolved)
			if parseErr != nil || !h.isAllowedRedirectURL(nextURL) || h.isPortalLoginURL(resolved) {
				return ErrVPNExpired
			}
			cur = resolved
			continue
		}
		u, _ := url.Parse(cur)
		if h.isPortalURL(u) || looksLikePortalShell(string(body)) {
			return ErrVPNExpired
		}
		if !s.gwJar.HasCookie("sdp_user_token") && !s.gwJar.HasCookie("sid") {
			return ErrVPNExpired
		}
		return nil
	}
	return ErrVPNExpired
}

func (h *Handler) doNoRedirect(ctx context.Context, s *userSession, method, endpoint string, body io.Reader, headers map[string]string) (*http.Response, []byte, error) {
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
	jar := &dualJar{gw: s.gwJar, cas: s.casJar, portalAuth: h.portalAuthority}
	cli := &http.Client{
		Timeout: 25 * time.Second,
		Jar:     jar,
		CheckRedirect: func(_ *http.Request, _ []*http.Request) error {
			return http.ErrUseLastResponse
		},
	}
	resp, err := cli.Do(req)
	if err != nil {
		return nil, nil, err
	}
	defer func() { _ = resp.Body.Close() }()
	raw, err := io.ReadAll(io.LimitReader(resp.Body, 4<<20))
	return resp, raw, err
}

type dualJar struct {
	gw         *scopedJar
	cas        *scopedJar
	portalAuth string
}

func (d *dualJar) SetCookies(u *url.URL, list []*http.Cookie) {
	var gwList, casList []*http.Cookie
	isPortal := u != nil && (strings.EqualFold(u.Hostname(), DefaultPortalHost) || strings.EqualFold(effectiveAuthority(u), d.portalAuth))
	for _, ck := range list {
		if ck == nil || ck.Name == "" {
			continue
		}
		if isGatewayCookieName(ck.Name) || (isPortal && !strings.EqualFold(ck.Name, "JSESSIONID")) {
			gwList = append(gwList, ck)
		} else {
			casList = append(casList, ck)
		}
	}
	if len(gwList) > 0 {
		d.gw.SetCookies(u, gwList)
	}
	if len(casList) > 0 {
		d.cas.SetCookies(u, casList)
	}
}

func (d *dualJar) Cookies(u *url.URL) []*http.Cookie {
	gw := d.gw.Cookies(u)
	cas := d.cas.Cookies(u)
	if len(gw) == 0 {
		return cas
	}
	if len(cas) == 0 {
		return gw
	}
	seen := map[string]bool{}
	out := make([]*http.Cookie, 0, len(gw)+len(cas))
	for _, ck := range gw {
		seen[ck.Name] = true
		out = append(out, ck)
	}
	for _, ck := range cas {
		if !seen[ck.Name] {
			out = append(out, ck)
		}
	}
	return out
}

// ---------- 辅助函数 ----------

func (h *Handler) isPortalURL(u *url.URL) bool {
	if u == nil {
		return false
	}
	if strings.EqualFold(u.Hostname(), DefaultPortalHost) {
		return true
	}
	return h.portalAuthority != "" && strings.EqualFold(effectiveAuthority(u), h.portalAuthority)
}

func (h *Handler) isAllowedRedirectURL(u *url.URL) bool {
	if u == nil {
		return false
	}
	if !strings.EqualFold(u.Scheme, "http") && !strings.EqualFold(u.Scheme, "https") {
		return false
	}
	if h.isPortalURL(u) {
		return true
	}
	auth := effectiveAuthority(u)
	if (h.casAuthority != "" && strings.EqualFold(auth, h.casAuthority)) ||
		(h.academicAuthority != "" && strings.EqualFold(auth, h.academicAuthority)) {
		return true
	}
	host := normalizeDomain(u.Hostname())
	return host == DefaultPanDomain ||
		strings.HasSuffix(host, "."+DefaultPanDomain) ||
		host == "auth.hrbust.edu.cn"
}

func (h *Handler) isVerifyURL(raw string) bool {
	u, err := url.Parse(strings.TrimSpace(raw))
	return err == nil && h.isPortalURL(u) && strings.HasPrefix(strings.ToLower(u.Path), "/controller/v1/public/verify")
}

func (h *Handler) isPortalLoginURL(raw string) bool {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil || !h.isPortalURL(u) {
		return false
	}
	p := strings.ToLower(u.Path)
	if strings.HasPrefix(p, "/portal/shortcut.html") {
		if strings.Contains(strings.ToLower(u.Query().Get("dest")), "login") ||
			(u.Query().Get("appUrl") != "" && u.Query().Get("source") == "") {
			return true
		}
	}
	return p == "/portal" || p == "/portal/" || strings.HasPrefix(p, "/portal/index.html")
}

func (h *Handler) isATrustBaseHeader(raw string) bool {
	if raw == "" {
		return false
	}
	u, err := url.Parse(raw)
	if err != nil {
		return false
	}
	host := normalizeDomain(u.Hostname())
	return host == DefaultAcademicHost || (h.academicHost != "" && host == h.academicHost)
}

func (h *Handler) isOfficialBaseHeader(raw string) bool {
	u, err := url.Parse(raw)
	return err == nil && strings.EqualFold(u.Hostname(), "jwzx.hrbust.edu.cn")
}

func rewriteUpstreamLocation(loc, authority, prefix string) string {
	re := regexp.MustCompile(`(?i)^https?://` + regexp.QuoteMeta(authority) + regexp.QuoteMeta(prefix) + `/?`)
	return re.ReplaceAllString(loc, prefix+"/")
}

func isGatewayCookieName(name string) bool {
	switch strings.ToLower(strings.TrimSpace(name)) {
	case "sdp_user_token", "sid", "sid.sig", "sid-legacy", "sid-legacy.sig",
		"straceid", "straceid.sig", "sdp_limit_auth_tag", "sdp_limit_auth_tag.sig":
		return true
	default:
		return false
	}
}

func looksLikePortalShell(body string) bool {
	lower := strings.ToLower(body)
	return strings.Contains(lower, "shortcut_main.js") ||
		strings.Contains(lower, "shortcut_api.js") ||
		(strings.Contains(lower, "<title>loading...</title>") && strings.Contains(lower, "shortcutprereloadtime"))
}

func encryptCASPassword(password, salt string) (string, error) {
	trimmed := strings.TrimSpace(salt)
	if trimmed == "" {
		return password, nil
	}
	key := []byte(trimmed)
	if l := len(key); l != 16 && l != 24 && l != 32 {
		return "", fmt.Errorf("加密盐长度异常（%d）", l)
	}
	prefix, err := randWisedu(64)
	if err != nil {
		return "", err
	}
	iv, err := randWisedu(16)
	if err != nil {
		return "", err
	}
	blk, err := aes.NewCipher(key)
	if err != nil {
		return "", err
	}
	src := []byte(prefix + password)
	pad := aes.BlockSize - (len(src) % aes.BlockSize)
	plain := make([]byte, len(src)+pad)
	copy(plain, src)
	for i := len(src); i < len(plain); i++ {
		plain[i] = byte(pad)
	}
	out := make([]byte, len(plain))
	cipher.NewCBCEncrypter(blk, []byte(iv)).CryptBlocks(out, plain)
	return base64.StdEncoding.EncodeToString(out), nil
}

func randWisedu(n int) (string, error) {
	m := big.NewInt(int64(len(wiseduAESChars)))
	out := make([]byte, n)
	for i := 0; i < n; i++ {
		v, err := rand.Int(rand.Reader, m)
		if err != nil {
			return "", err
		}
		out[i] = wiseduAESChars[v.Int64()]
	}
	return string(out), nil
}

func parseCASLoginHTML(raw, serviceURL, loginURL string) (*loginChallenge, error) {
	doc, err := html.Parse(strings.NewReader(raw))
	if err != nil {
		return nil, err
	}
	ch := &loginChallenge{ServiceURL: serviceURL, LoginURL: loginURL}
	collect := func(root *html.Node) {
		walkNode(root, func(n *html.Node) {
			if n.Type != html.ElementNode || !strings.EqualFold(n.Data, "input") {
				return
			}
			id, name, val := nodeAttr(n, "id"), nodeAttr(n, "name"), nodeAttr(n, "value")
			if (id == "pwdEncryptSalt" || name == "pwdEncryptSalt") && ch.Salt == "" && val != "" {
				ch.Salt = val
			}
			if name == "execution" && ch.Execution == "" && val != "" {
				ch.Execution = val
			}
			if name == "lt" && ch.LT == "" && val != "" {
				ch.LT = val
			}
		})
	}
	if f := findByID(doc, "pwdFromId"); f != nil {
		collect(f)
	}
	if ch.Salt == "" || ch.Execution == "" {
		collect(doc)
	}
	if ch.Execution == "" {
		return nil, errors.New("统一身份认证页面缺少 execution 参数")
	}
	return ch, nil
}

func extractCASError(raw string) string {
	doc, err := html.Parse(strings.NewReader(raw))
	if err != nil {
		return ""
	}
	for _, id := range []string{"showErrorTip", "msg", "errorMsg"} {
		if el := findByID(doc, id); el != nil {
			if t := strings.Join(strings.Fields(nodeText(el)), " "); t != "" {
				return t
			}
		}
	}
	return ""
}

var (
	reAuthObjRe     = regexp.MustCompile(`(?s)\breAuthParams\s*=\s*(\{.*?\})\s*;`)
	reJSKVRe        = regexp.MustCompile(`["']?([A-Za-z0-9_]+)["']?\s*:\s*(?:"([^"]*)"|'([^']*)'|([A-Za-z0-9_.-]+))`)
	reMaskedPhoneRe = regexp.MustCompile(`1\d{2}\*{4}\d{4}`)
)

func parseReAuthHTML(raw, viewURL, fallbackService, username string) *mfaChallenge {
	mfa := &mfaChallenge{
		Service:       fallbackService,
		Username:      username,
		IsMultifactor: "true",
		ViewURL:       viewURL,
	}
	if m := reAuthObjRe.FindStringSubmatch(raw); len(m) == 2 {
		for _, kv := range reJSKVRe.FindAllStringSubmatch(m[1], -1) {
			v := kv[2]
			if v == "" {
				v = kv[3]
			}
			if v == "" {
				v = kv[4]
			}
			switch kv[1] {
			case "service":
				if v != "" {
					mfa.Service = v
				}
			case "reAuthType":
				if v != "" {
					mfa.ReAuthType = v
				}
			case "isMultifactor":
				if v != "" {
					mfa.IsMultifactor = v
				}
			}
		}
	}
	if m := reMaskedPhoneRe.FindString(raw); m != "" {
		mfa.MaskedPhone = m
	}
	return mfa
}

func findByID(root *html.Node, id string) *html.Node {
	var found *html.Node
	walkNode(root, func(n *html.Node) {
		if found == nil && n.Type == html.ElementNode && nodeAttr(n, "id") == id {
			found = n
		}
	})
	return found
}

func walkNode(n *html.Node, fn func(*html.Node)) {
	if n == nil {
		return
	}
	fn(n)
	for c := n.FirstChild; c != nil; c = c.NextSibling {
		walkNode(c, fn)
	}
}

func nodeAttr(n *html.Node, key string) string {
	for _, a := range n.Attr {
		if strings.EqualFold(a.Key, key) {
			return a.Val
		}
	}
	return ""
}

func nodeText(n *html.Node) string {
	var b strings.Builder
	walkNode(n, func(cur *html.Node) {
		if cur.Type == html.TextNode {
			b.WriteString(cur.Data)
		}
	})
	return b.String()
}

func isRedirect(code int) bool {
	return code == 301 || code == 302 || code == 303 || code == 307 || code == 308
}

func resolveLocation(baseRaw, loc string) string {
	b, err := url.Parse(baseRaw)
	if err != nil {
		return loc
	}
	r, err := url.Parse(strings.TrimSpace(loc))
	if err != nil {
		return loc
	}
	return b.ResolveReference(r).String()
}

func normalizeDomain(raw string) string {
	d := strings.ToLower(strings.TrimSpace(raw))
	if i := strings.IndexByte(d, ':'); i >= 0 {
		d = d[:i]
	}
	return strings.TrimPrefix(d, ".")
}

func normalizePath(raw string) string {
	p := strings.TrimSpace(raw)
	if p == "" || !strings.HasPrefix(p, "/") {
		return "/"
	}
	return p
}

func domainMatches(host, dom string, hostOnly bool) bool {
	if dom == "" {
		return false
	}
	if host == dom {
		return true
	}
	return !hostOnly && strings.HasSuffix(host, "."+dom)
}

func pathMatches(reqPath, cookiePath string) bool {
	if cookiePath == "" || cookiePath == "/" || reqPath == cookiePath {
		return true
	}
	if strings.HasPrefix(reqPath, cookiePath) {
		return strings.HasSuffix(cookiePath, "/") || (len(reqPath) > len(cookiePath) && reqPath[len(cookiePath)] == '/')
	}
	return false
}

func hostFromRaw(raw string) string {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil {
		return ""
	}
	return normalizeDomain(u.Hostname())
}

func effectiveAuthorityFromRaw(raw string) string {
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
	host := normalizeDomain(u.Hostname())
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
	return host + ":" + port
}

func randomHex(nBytes int) string {
	b := make([]byte, nBytes)
	_, _ = rand.Read(b)
	return hex.EncodeToString(b)
}

func nonEmpty(a, b string) string {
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
		t := strings.ToLower(strings.TrimSpace(x))
		return t == "true" || t == "1"
	}
	return false
}
