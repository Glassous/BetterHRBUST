package atrust

import (
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"time"
)

// StoredCookie 是落盘保存的单条 aTrust 网关 Cookie。
type StoredCookie struct {
	Name      string `json:"name"`
	Value     string `json:"value"`
	Domain    string `json:"domain"`
	HostOnly  bool   `json:"hostOnly,omitempty"`
	Path      string `json:"path,omitempty"`
	Secure    bool   `json:"secure,omitempty"`
	HTTPOnly  bool   `json:"httpOnly,omitempty"`
	ExpiresAt int64  `json:"expiresAt,omitempty"`
}

type sessionFile struct {
	Version   int            `json:"version"`
	Portal    string         `json:"portal"`
	Source    string         `json:"source"`
	UpdatedAt int64          `json:"updatedAt"`
	Username  string         `json:"username,omitempty"`
	DeviceID  string         `json:"deviceId,omitempty"`
	Cookies   []StoredCookie `json:"cookies"`
}

// Status 是 aTrust 网关会话状态快照。
type Status struct {
	Connected       bool      `json:"connected"`
	HasPortal       bool      `json:"hasPortal"`
	HasWebProxy     bool      `json:"hasWebProxy"`
	Username        string    `json:"username,omitempty"`
	Source          string    `json:"source,omitempty"`
	UpdatedAt       time.Time `json:"updatedAt,omitempty"`
	Path            string    `json:"path,omitempty"`
	LoadError       string    `json:"loadError,omitempty"`
	GatewayBaseURL  string    `json:"gatewayBaseUrl"`
	AcademicBaseURL string    `json:"academicBaseUrl"`
}

// Session 是跨端（桌面端 / 终端端）共享的 aTrust 网关 Cookie 存储。
//
// 刻意与教务 academic-session.json 分离：
//   - 退出教务不会踢断 aTrust 通道；
//   - 支持父域通配（如 .atrust.hrbust.edu.cn 的 sdp_user_token）与按路径隔离；
//   - 仅接管 aTrust 门户与泛域名网关 Cookie，绝不吸收 jwzx 的 JSESSIONID。
type Session struct {
	path            string
	now             func() time.Time
	portalOrigin    string
	academicBaseURL string
	portalHost      string
	panDomain       string
	mu              sync.Mutex
	cookies         map[string]StoredCookie
	source          string
	username        string
	deviceID        string
	stamp           time.Time
	dirty           bool
	gen             uint64
	loadErr         string
}

// OpenSession 从数据目录加载 atrust-session.json；文件缺失时返回空会话且不报错。
func OpenSession(dataDir string, now func() time.Time) *Session {
	if now == nil {
		now = time.Now
	}
	path := ""
	if strings.TrimSpace(dataDir) != "" {
		path = filepath.Join(dataDir, SessionFileName)
	}
	s := &Session{
		path:            path,
		now:             now,
		portalOrigin:    DefaultPortalOrigin,
		academicBaseURL: DefaultAcademicBaseURL,
		portalHost:      DefaultPortalHost,
		panDomain:       DefaultPanDomain,
		cookies:         map[string]StoredCookie{},
	}
	s.reload()
	return s
}

// SetHosts 覆盖门户主机与泛域名后缀（主要用于测试指向本地 mock 服务）。
func (s *Session) SetHosts(portalHost, panDomain string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if h := normalizeCookieDomain(portalHost); h != "" {
		s.portalHost = h
	}
	if d := normalizeCookieDomain(panDomain); d != "" {
		s.panDomain = d
	}
}

// SetEndpoints 设置当前会话对应的门户与教务根地址（供 Status / Save 返回动态地址）。
func (s *Session) SetEndpoints(portalOrigin, academicBaseURL string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if po := strings.TrimRight(strings.TrimSpace(portalOrigin), "/"); po != "" {
		s.portalOrigin = po
	}
	if ab := strings.TrimSpace(academicBaseURL); ab != "" {
		if !strings.HasSuffix(ab, "/") {
			ab += "/"
		}
		s.academicBaseURL = ab
	}
}

// PortalHost 返回当前会话绑定的 aTrust 门户主机名。
func (s *Session) PortalHost() string {
	if s == nil {
		return DefaultPortalHost
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.portalHost != "" {
		return s.portalHost
	}
	return DefaultPortalHost
}

func (s *Session) isATrustHostLocked(host string) bool {
	h := normalizeCookieDomain(host)
	if h == "" {
		return false
	}
	pan := s.panDomain
	if pan == "" {
		pan = DefaultPanDomain
	}
	portal := s.portalHost
	if portal == "" {
		portal = DefaultPortalHost
	}
	return h == portal || h == pan || strings.HasSuffix(h, "."+pan)
}

func cookieMapKey(domain, path, name string, hostOnly bool) string {
	d := normalizeCookieDomain(domain)
	p := normalizeCookiePath(path)
	ho := "0"
	if hostOnly {
		ho = "1"
	}
	return d + "\x1f" + p + "\x1f" + name + "\x1f" + ho
}

func normalizeCookieDomain(raw string) string {
	return stripHostPort(raw)
}

func normalizeCookiePath(raw string) string {
	p := strings.TrimSpace(raw)
	if p == "" || !strings.HasPrefix(p, "/") {
		return "/"
	}
	return p
}

// isGatewayCookieLocked 判断一条 Cookie 是否归属 aTrust 网关会话。
// 明确排除泛域名子站上的业务 Cookie（例如 jwzx 自己的 JSESSIONID）。
func (s *Session) isGatewayCookieLocked(u *url.URL, c *http.Cookie) bool {
	if c == nil || strings.TrimSpace(c.Name) == "" {
		return false
	}
	reqHost := ""
	if u != nil {
		reqHost = normalizeCookieDomain(u.Hostname())
	}
	domain := normalizeCookieDomain(c.Domain)
	if domain == "" {
		domain = reqHost
	}
	portal := s.portalHost
	if portal == "" {
		portal = DefaultPortalHost
	}
	pan := s.panDomain
	if pan == "" {
		pan = DefaultPanDomain
	}
	if strings.EqualFold(c.Name, "sdp_user_token") && s.isATrustHostLocked(domain) {
		return true
	}
	if domain == portal || domain == pan {
		if strings.EqualFold(c.Name, "JSESSIONID") {
			return false
		}
		return true
	}
	return false
}

// Path 返回会话文件路径。
func (s *Session) Path() string { return s.path }

// DeviceID 返回稳定的浏览器设备标识，不存在时自动生成并标记脏位。
func (s *Session) DeviceID() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.deviceID == "" {
		s.deviceID = GenerateDeviceID()
		s.dirty = true
		s.gen++
	}
	return s.deviceID
}

// Username 返回已记录的统一身份认证学工号。
func (s *Session) Username() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.username
}

// SetUsername 更新已记录的统一身份认证学工号。
func (s *Session) SetUsername(username string) {
	s.mu.Lock()
	trimmed := strings.TrimSpace(username)
	if s.username != trimmed {
		s.username = trimmed
		s.dirty = true
		s.gen++
	}
	s.mu.Unlock()
}

// HasWebProxyToken 判断当前是否持有未过期的 sdp_user_token。
func (s *Session) HasWebProxyToken() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	return s.hasWebProxyTokenLocked()
}

// 通票必须能随当前教务 URL 发出；仅存在于门户、其他路径或 HTTPS 的 Cookie 不算。
func (s *Session) hasWebProxyTokenLocked() bool {
	base := s.academicBaseURL
	if base == "" {
		base = DefaultAcademicBaseURL
	}
	u, err := url.Parse(base)
	if err != nil || !s.isATrustHostLocked(u.Hostname()) {
		return false
	}
	now := s.now().UnixMilli()
	for _, c := range s.cookies {
		if c.ExpiresAt > 0 && c.ExpiresAt <= now {
			continue
		}
		if c.Name != "sdp_user_token" || c.Value == "" || (c.Secure && !strings.EqualFold(u.Scheme, "https")) {
			continue
		}
		if domainMatches(normalizeCookieDomain(u.Hostname()), c.Domain, c.HostOnly) && pathMatches(u.Path, c.Path) {
			return true
		}
	}
	return false
}

func (s *Session) discardWebProxyToken() {
	s.mu.Lock()
	defer s.mu.Unlock()
	for key, c := range s.cookies {
		if c.Name == "sdp_user_token" {
			delete(s.cookies, key)
			s.dirty = true
			s.gen++
		}
	}
}

// HasPortalSession 判断当前是否持有未过期的 aTrust 门户 sid 会话。
func (s *Session) HasPortalSession() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	now := s.now().UnixMilli()
	var hasSid, hasSig bool
	for _, c := range s.cookies {
		if c.ExpiresAt > 0 && c.ExpiresAt <= now {
			continue
		}
		if c.Value == "" {
			continue
		}
		if c.Name == "sid" {
			hasSid = true
		} else if c.Name == "sid.sig" {
			hasSig = true
		}
	}
	return hasSid && hasSig
}

// HasGatewayToken 表示持有 WebProxy 通票或门户在线会话。
func (s *Session) HasGatewayToken() bool {
	return s.HasWebProxyToken() || s.HasPortalSession()
}

// Status 返回会话状态快照。
func (s *Session) Status() Status {
	s.mu.Lock()
	defer s.mu.Unlock()
	now := s.now().UnixMilli()
	var hasSid, hasSig bool
	for _, c := range s.cookies {
		if c.ExpiresAt > 0 && c.ExpiresAt <= now {
			continue
		}
		if c.Value == "" {
			continue
		}
		switch c.Name {
		case "sid":
			hasSid = true
		case "sid.sig":
			hasSig = true
		}
	}
	hasPortal := hasSid && hasSig
	hasToken := s.hasWebProxyTokenLocked()
	portalOrigin := s.portalOrigin
	if portalOrigin == "" {
		portalOrigin = DefaultPortalOrigin
	}
	academicBase := s.academicBaseURL
	if academicBase == "" {
		academicBase = DefaultAcademicBaseURL
	}
	return Status{
		Connected:       hasToken,
		HasPortal:       hasPortal,
		HasWebProxy:     hasToken,
		Username:        s.username,
		Source:          s.source,
		UpdatedAt:       s.stamp,
		Path:            s.path,
		LoadError:       s.loadErr,
		GatewayBaseURL:  portalOrigin,
		AcademicBaseURL: academicBase,
	}
}

// ExportCookies 返回所有未过期的网关 Cookie 快照（供同步给内置 WebView）。
func (s *Session) ExportCookies() []StoredCookie {
	s.mu.Lock()
	defer s.mu.Unlock()
	now := s.now().UnixMilli()
	out := make([]StoredCookie, 0, len(s.cookies))
	for _, c := range s.cookies {
		if c.ExpiresAt > 0 && c.ExpiresAt <= now {
			continue
		}
		if c.Name == "" || c.Value == "" {
			continue
		}
		out = append(out, c)
	}
	sort.Slice(out, func(i, j int) bool {
		if out[i].Domain != out[j].Domain {
			return out[i].Domain < out[j].Domain
		}
		return out[i].Name < out[j].Name
	})
	return out
}

// ImportCookies 将外部（例如桌面端内置 WebView）捕获的 aTrust Cookie 并入网关会话并落盘。
func (s *Session) ImportCookies(cookies []StoredCookie, username, source string) error {
	s.mu.Lock()
	now := s.now().UnixMilli()
	imported := 0
	portal := s.portalHost
	if portal == "" {
		portal = DefaultPortalHost
	}
	pan := s.panDomain
	if pan == "" {
		pan = DefaultPanDomain
	}
	for _, raw := range cookies {
		if strings.TrimSpace(raw.Name) == "" || strings.TrimSpace(raw.Value) == "" {
			continue
		}
		if raw.ExpiresAt > 0 && raw.ExpiresAt <= now {
			continue
		}
		dom := normalizeCookieDomain(raw.Domain)
		if !s.isATrustHostLocked(dom) {
			continue
		}
		// 复用 isGatewayCookieLocked 过滤掉业务 Cookie（如子站 JSESSIONID 或业务自定义 Cookie）
		var syntheticURL *url.URL
		if dom != "" {
			syntheticURL = &url.URL{Scheme: "https", Host: dom, Path: normalizeCookiePath(raw.Path)}
		}
		syntheticCookie := &http.Cookie{
			Name:     raw.Name,
			Value:    raw.Value,
			Domain:   dom,
			Path:     normalizeCookiePath(raw.Path),
			Secure:   raw.Secure,
			HttpOnly: raw.HTTPOnly,
		}
		if !s.isGatewayCookieLocked(syntheticURL, syntheticCookie) {
			continue
		}

		hostOnly := raw.HostOnly
		secure := raw.Secure
		switch {
		case strings.EqualFold(raw.Name, "sdp_user_token"):
			// sdp_user_token 归属泛域名父域通配且可用于 HTTP :1080
			dom = pan
			hostOnly = false
			secure = false
		case raw.Name == "sid" || raw.Name == "sid.sig":
			// 门户会话 Cookie 仅限门户主机且强制 Secure
			dom = portal
			hostOnly = true
			secure = true
		}
		stored := StoredCookie{
			Name:      raw.Name,
			Value:     raw.Value,
			Domain:    dom,
			HostOnly:  hostOnly,
			Path:      normalizeCookiePath(raw.Path),
			Secure:    secure,
			HTTPOnly:  raw.HTTPOnly,
			ExpiresAt: raw.ExpiresAt,
		}
		s.cookies[cookieMapKey(stored.Domain, stored.Path, stored.Name, stored.HostOnly)] = stored
		s.dirty = true
		s.gen++
		imported++
	}
	userChanged := false
	if trimmed := strings.TrimSpace(username); trimmed != "" && s.username != trimmed {
		s.username = trimmed
		s.dirty = true
		s.gen++
		userChanged = true
	}
	s.mu.Unlock()
	if imported == 0 && !userChanged {
		return nil
	}
	return s.Save(source)
}

// Refresh 在文件被其他端更新时重新加载。
func (s *Session) Refresh() {
	if s.path == "" {
		return
	}
	info, err := os.Stat(s.path)
	if err != nil {
		if errors.Is(err, os.ErrNotExist) {
			s.mu.Lock()
			if len(s.cookies) > 0 || !s.stamp.IsZero() {
				s.cookies = map[string]StoredCookie{}
				s.username = ""
				s.source = ""
				s.stamp = time.Time{}
				s.dirty = false
				s.gen++
			}
			s.mu.Unlock()
		}
		return
	}
	s.mu.Lock()
	stale := info.ModTime().After(s.stamp)
	s.mu.Unlock()
	if stale {
		s.reload()
	}
}

// Save 原子写回 atrust-session.json（权限 0600）。
func (s *Session) Save(source string) error {
	if s.path == "" {
		return nil
	}
	s.mu.Lock()
	if !s.dirty {
		s.mu.Unlock()
		return nil
	}
	if strings.TrimSpace(source) != "" {
		s.source = strings.TrimSpace(source)
	}
	if s.source == "" {
		s.source = "core"
	}
	if s.deviceID == "" {
		s.deviceID = GenerateDeviceID()
	}
	portalOrigin := s.portalOrigin
	if portalOrigin == "" {
		portalOrigin = DefaultPortalOrigin
	}
	saveTime := s.now()
	saveGen := s.gen
	payload := sessionFile{
		Version:   SessionVersion,
		Portal:    portalOrigin,
		Source:    s.source,
		UpdatedAt: saveTime.UnixMilli(),
		Username:  s.username,
		DeviceID:  s.deviceID,
		Cookies:   make([]StoredCookie, 0, len(s.cookies)),
	}
	for _, c := range s.cookies {
		payload.Cookies = append(payload.Cookies, c)
	}
	sort.Slice(payload.Cookies, func(i, j int) bool {
		if payload.Cookies[i].Domain != payload.Cookies[j].Domain {
			return payload.Cookies[i].Domain < payload.Cookies[j].Domain
		}
		return payload.Cookies[i].Name < payload.Cookies[j].Name
	})
	s.mu.Unlock()

	encoded, err := json.MarshalIndent(payload, "", "  ")
	if err != nil {
		return err
	}
	encoded = append(encoded, '\n')
	dir := filepath.Dir(s.path)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return err
	}
	tmpFile, err := os.CreateTemp(dir, ".atrust-session-*.tmp")
	if err != nil {
		return err
	}
	tmpPath := tmpFile.Name()
	cleanupTmp := func() {
		_ = os.Remove(tmpPath)
	}
	if err := tmpFile.Chmod(0o600); err != nil {
		_ = tmpFile.Close()
		cleanupTmp()
		return err
	}
	if _, err := tmpFile.Write(encoded); err != nil {
		_ = tmpFile.Close()
		cleanupTmp()
		return err
	}
	if err := tmpFile.Close(); err != nil {
		cleanupTmp()
		return err
	}
	if err := os.Rename(tmpPath, s.path); err != nil {
		cleanupTmp()
		return err
	}

	nextStamp := saveTime
	if info, err := os.Stat(s.path); err == nil {
		nextStamp = info.ModTime()
	}
	s.mu.Lock()
	if s.gen == saveGen {
		s.dirty = false
		s.stamp = nextStamp
	}
	s.mu.Unlock()
	return nil
}

// Clear 清空内存中的网关 Cookie 并删除 atrust-session.json。
func (s *Session) Clear() error {
	s.mu.Lock()
	s.cookies = map[string]StoredCookie{}
	s.username = ""
	s.source = ""
	s.stamp = time.Time{}
	s.dirty = false
	s.loadErr = ""
	s.gen++
	path := s.path
	s.mu.Unlock()
	if path == "" {
		return nil
	}
	err := os.Remove(path)
	if errors.Is(err, os.ErrNotExist) {
		return nil
	}
	return err
}

func (s *Session) reload() {
	if s.path == "" {
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()

	raw, err := os.ReadFile(s.path)
	if err != nil {
		if !errors.Is(err, os.ErrNotExist) {
			s.loadErr = fmt.Sprintf("无法读取 aTrust 会话文件（%v）", err)
		}
		return
	}
	if info, statErr := os.Stat(s.path); statErr == nil {
		s.stamp = info.ModTime()
	}

	var payload sessionFile
	if err := json.Unmarshal(raw, &payload); err != nil {
		s.cookies = map[string]StoredCookie{}
		s.username = ""
		s.source = ""
		s.dirty = false
		s.gen++
		s.loadErr = fmt.Sprintf("aTrust 会话文件格式错误（%v），已按未连接处理", err)
		return
	}
	s.loadErr = ""
	s.source = payload.Source
	s.username = payload.Username
	s.deviceID = payload.DeviceID
	now := s.now().UnixMilli()
	next := make(map[string]StoredCookie, len(payload.Cookies))
	for _, c := range payload.Cookies {
		if c.Name == "" || c.Value == "" {
			continue
		}
		if c.ExpiresAt > 0 && c.ExpiresAt <= now {
			continue
		}
		c.Domain = normalizeCookieDomain(c.Domain)
		c.Path = normalizeCookiePath(c.Path)
		next[cookieMapKey(c.Domain, c.Path, c.Name, c.HostOnly)] = c
	}
	s.cookies = next
	s.dirty = false
	s.gen++
}

// ---------- http.CookieJar 实现（RFC 6265 父域 + Path + Secure 匹配） ----------

// SetCookies 记录响应下发的网关 Cookie。
func (s *Session) SetCookies(u *url.URL, cookies []*http.Cookie) {
	if len(cookies) == 0 {
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	now := s.now()
	reqHost := ""
	if u != nil {
		reqHost = normalizeCookieDomain(u.Hostname())
	}
	for _, c := range cookies {
		if !s.isGatewayCookieLocked(u, c) {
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
			if _, ok := s.cookies[key]; ok {
				delete(s.cookies, key)
				s.dirty = true
				s.gen++
			}
			continue
		}
		stored := StoredCookie{
			Name:     c.Name,
			Value:    c.Value,
			Domain:   dom,
			HostOnly: hostOnly,
			Path:     path,
			Secure:   c.Secure,
			HTTPOnly: c.HttpOnly,
		}
		if c.MaxAge > 0 {
			stored.ExpiresAt = now.Add(time.Duration(c.MaxAge) * time.Second).UnixMilli()
		} else if !c.Expires.IsZero() {
			stored.ExpiresAt = c.Expires.UnixMilli()
		}
		s.cookies[key] = stored
		s.dirty = true
		s.gen++
	}
}

// Cookies 返回匹配目标 URL 的网关 Cookie（支持父域通配与 Secure/Path 规则）。
func (s *Session) Cookies(u *url.URL) []*http.Cookie {
	if u == nil {
		return nil
	}
	host := normalizeCookieDomain(u.Hostname())
	isHTTPS := strings.EqualFold(u.Scheme, "https")
	reqPath := u.Path
	if reqPath == "" {
		reqPath = "/"
	}

	s.mu.Lock()
	defer s.mu.Unlock()
	if !s.isATrustHostLocked(host) {
		return nil
	}
	now := s.now().UnixMilli()
	var matched []StoredCookie
	for _, c := range s.cookies {
		if c.ExpiresAt > 0 && c.ExpiresAt <= now {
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
		matched = append(matched, c)
	}
	// 更长路径优先（RFC 6265）
	sort.Slice(matched, func(i, j int) bool {
		if len(matched[i].Path) != len(matched[j].Path) {
			return len(matched[i].Path) > len(matched[j].Path)
		}
		return matched[i].Name < matched[j].Name
	})
	out := make([]*http.Cookie, 0, len(matched))
	for _, c := range matched {
		item := &http.Cookie{
			Name:     c.Name,
			Value:    c.Value,
			Domain:   c.Domain,
			Path:     c.Path,
			Secure:   c.Secure,
			HttpOnly: c.HTTPOnly,
		}
		if c.ExpiresAt > 0 {
			item.Expires = time.UnixMilli(c.ExpiresAt)
		}
		out = append(out, item)
	}
	return out
}

func domainMatches(host, cookieDomain string, hostOnly bool) bool {
	if cookieDomain == "" {
		return false
	}
	if host == cookieDomain {
		return true
	}
	if hostOnly {
		return false
	}
	return strings.HasSuffix(host, "."+cookieDomain)
}

func pathMatches(reqPath, cookiePath string) bool {
	if cookiePath == "" || cookiePath == "/" {
		return true
	}
	if reqPath == cookiePath {
		return true
	}
	if strings.HasPrefix(reqPath, cookiePath) {
		if strings.HasSuffix(cookiePath, "/") {
			return true
		}
		if len(reqPath) > len(cookiePath) && reqPath[len(cookiePath)] == '/' {
			return true
		}
	}
	return false
}
