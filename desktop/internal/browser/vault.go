package browser

import (
	"encoding/json"
	"os"
	"path/filepath"
	"slices"
	"strings"
	"sync"
	"time"

	"github.com/Glassous/BetterHRBUST/core/atrust"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/egoist/mygo"
)

const defaultSessionCookieTTL = 24 * time.Hour

// StoredCookie 是浏览器 Cookie 保险库落盘的单条 Cookie 记录。
type StoredCookie struct {
	Name      string `json:"name"`
	Value     string `json:"value"`
	Domain    string `json:"domain"`
	Path      string `json:"path"`
	ExpiresAt int64  `json:"expiresAt,omitempty"`
	Session   bool   `json:"session,omitempty"`
	Secure    bool   `json:"secure,omitempty"`
	HTTPOnly  bool   `json:"httpOnly,omitempty"`
	SameSite  string `json:"sameSite,omitempty"`
	UpdatedAt int64  `json:"updatedAt,omitempty"`
}

type cookieKey struct {
	Domain string
	Path   string
	Name   string
}

type vaultPayload struct {
	Version int            `json:"version"`
	Cookies []StoredCookie `json:"cookies"`
}

// CookieVault 为内置浏览器提供受管校内域名的持久化 Cookie 存储。
//
// 解决 Windows WebView2 在最后一个 WebView 销毁时丢弃无过期时间 Session Cookie 的问题，
// 同时按域名精确隔离：教务会话更新只影响教务域名，不触碰网上办事大厅、统一身份认证、图书馆等站点。
type CookieVault struct {
	path       string
	sessionTTL time.Duration
	now        func() time.Time

	mu      sync.Mutex
	cookies map[cookieKey]StoredCookie
}

// NewCookieVault 创建一个指向 path 的 CookieVault。
func NewCookieVault(path string) *CookieVault {
	return &CookieVault{
		path:       path,
		sessionTTL: defaultSessionCookieTTL,
		now:        time.Now,
		cookies:    make(map[cookieKey]StoredCookie),
	}
}

// Load 从磁盘加载已保存的 Cookie，并自动淘汰已过期条目。文件不存在时返回 nil。
func (v *CookieVault) Load() error {
	if v == nil || strings.TrimSpace(v.path) == "" {
		return nil
	}
	raw, err := os.ReadFile(v.path)
	if err != nil {
		if os.IsNotExist(err) {
			return nil
		}
		return err
	}
	var payload vaultPayload
	if err := json.Unmarshal(raw, &payload); err != nil {
		return err
	}
	now := v.now()
	v.mu.Lock()
	defer v.mu.Unlock()
	v.cookies = make(map[cookieKey]StoredCookie, len(payload.Cookies))
	for _, ck := range payload.Cookies {
		ck = normalizeStoredCookie(ck)
		if ck.Name == "" || ck.Value == "" || ck.Domain == "" {
			continue
		}
		if v.isExpiredLocked(ck, now) {
			continue
		}
		v.cookies[keyOf(ck)] = ck
	}
	return nil
}

// Save 将当前有效 Cookie 原子写入磁盘（权限 0600）。
func (v *CookieVault) Save() error {
	if v == nil || strings.TrimSpace(v.path) == "" {
		return nil
	}
	now := v.now()
	v.mu.Lock()
	v.pruneExpiredLocked(now)
	list := make([]StoredCookie, 0, len(v.cookies))
	for _, ck := range v.cookies {
		list = append(list, ck)
	}
	v.mu.Unlock()

	sortStoredCookies(list)
	raw, err := json.MarshalIndent(vaultPayload{Version: 1, Cookies: list}, "", "  ")
	if err != nil {
		return err
	}
	dir := filepath.Dir(v.path)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return err
	}
	tmp := v.path + ".tmp"
	if err := os.WriteFile(tmp, raw, 0o600); err != nil {
		return err
	}
	if err := os.Rename(tmp, v.path); err != nil {
		_ = os.Remove(tmp)
		return err
	}
	return nil
}

// MergeFromWebView 将 WebView 中捕获的受管校内域 Cookie 合并进 Vault。
// 返回值表示 Vault 内容是否发生变化。
func (v *CookieVault) MergeFromWebView(list []mygo.Cookie, academicBase string) bool {
	if v == nil {
		return false
	}
	now := v.now()
	nowUnix := now.Unix()
	v.mu.Lock()
	defer v.mu.Unlock()

	changed := v.pruneExpiredLocked(now)
	for _, ck := range list {
		if ck.Name == "" || ck.Value == "" {
			continue
		}
		if !IsManagedCookieDomain(ck.Domain, academicBase) {
			continue
		}
		sc := StoredCookie{
			Name:      ck.Name,
			Value:     ck.Value,
			Domain:    strings.ToLower(strings.TrimSpace(ck.Domain)),
			Path:      normalizeCookiePath(ck.Path),
			Secure:    ck.Secure,
			HTTPOnly:  ck.HTTPOnly,
			SameSite:  string(ck.SameSite),
			UpdatedAt: nowUnix,
		}
		if ck.Expires.IsZero() {
			sc.Session = true
		} else {
			if !ck.Expires.After(now) {
				continue
			}
			sc.ExpiresAt = ck.Expires.Unix()
		}
		k := keyOf(sc)
		if prev, ok := v.cookies[k]; ok && cookieContentEqual(prev, sc) {
			// 内容未变但刷新 UpdatedAt（对会话 Cookie 延长保活时间）
			if prev.Session && sc.UpdatedAt-prev.UpdatedAt > 60 {
				v.cookies[k] = sc
				changed = true
			}
			continue
		}
		v.cookies[k] = sc
		changed = true
	}
	return changed
}

// ReplaceAcademic 仅替换教务主机对应的 Cookie，保留其他所有校内站点的 Cookie。
func (v *CookieVault) ReplaceAcademic(academicHost string, list []campus.StoredCookie) bool {
	if v == nil {
		return false
	}
	targetHost := normalizeCookieHost(academicHost)
	if targetHost == "" {
		targetHost = campus.OfficialHost
	}
	now := v.now()
	nowUnix := now.Unix()

	v.mu.Lock()
	defer v.mu.Unlock()

	changed := false
	for k := range v.cookies {
		if normalizeCookieHost(k.Domain) == targetHost {
			delete(v.cookies, k)
			changed = true
		}
	}
	for _, ck := range list {
		if ck.Name == "" || ck.Value == "" {
			continue
		}
		host := normalizeCookieHost(ck.Host)
		if host == "" {
			host = targetHost
		}
		path := normalizeCookiePath(ck.Path)
		sc := StoredCookie{
			Name:      ck.Name,
			Value:     ck.Value,
			Domain:    host,
			Path:      path,
			UpdatedAt: nowUnix,
		}
		if ck.ExpiresAt > 0 {
			exp := time.UnixMilli(ck.ExpiresAt)
			if !exp.After(now) {
				continue
			}
			sc.ExpiresAt = exp.Unix()
		} else {
			sc.Session = true
		}
		v.cookies[keyOf(sc)] = sc
		changed = true
		// 教务部分页面/接口路径可能不在 /academic 下，保留根路径兜底副本
		if path != "/" {
			rootCopy := sc
			rootCopy.Path = "/"
			v.cookies[keyOf(rootCopy)] = rootCopy
		}
	}
	return changed
}

// DeleteAcademic 仅清理指定教务主机下的 Cookie，不影响网上办事大厅等其他站点。
func (v *CookieVault) DeleteAcademic(academicHost string) bool {
	if v == nil {
		return false
	}
	targetHost := normalizeCookieHost(academicHost)
	if targetHost == "" {
		targetHost = campus.OfficialHost
	}
	v.mu.Lock()
	defer v.mu.Unlock()
	changed := false
	for k := range v.cookies {
		if normalizeCookieHost(k.Domain) == targetHost {
			delete(v.cookies, k)
			changed = true
		}
	}
	return changed
}

// ReplaceATrust 同步 core/atrust 网关 Cookie（atrust.hrbust.edu.cn 与泛域名子域）进保险库。
func (v *CookieVault) ReplaceATrust(list []atrust.StoredCookie) bool {
	if v == nil {
		return false
	}
	now := v.now()
	nowUnix := now.Unix()
	v.mu.Lock()
	defer v.mu.Unlock()
	changed := v.deleteATrustLocked()
	for _, ck := range list {
		if ck.Name == "" || ck.Value == "" || ck.Domain == "" {
			continue
		}
		if !atrust.IsATrustHost(ck.Domain) {
			continue
		}
		dom := strings.ToLower(strings.TrimSpace(ck.Domain))
		if !ck.HostOnly && !strings.HasPrefix(dom, ".") {
			dom = "." + dom
		}
		sc := StoredCookie{
			Name:      ck.Name,
			Value:     ck.Value,
			Domain:    dom,
			Path:      normalizeCookiePath(ck.Path),
			Secure:    ck.Secure,
			HTTPOnly:  ck.HTTPOnly,
			UpdatedAt: nowUnix,
		}
		if ck.ExpiresAt > 0 {
			exp := time.UnixMilli(ck.ExpiresAt)
			if !exp.After(now) {
				continue
			}
			sc.ExpiresAt = exp.Unix()
		} else {
			sc.Session = true
		}
		v.cookies[keyOf(sc)] = sc
		changed = true
	}
	return changed
}

// SnapshotATrust 返回当前保险库中所有归属 aTrust 域名的 Cookie 键快照（用于清理 WebView）。
func (v *CookieVault) SnapshotATrust() []StoredCookie {
	if v == nil {
		return nil
	}
	v.mu.Lock()
	defer v.mu.Unlock()
	var out []StoredCookie
	for _, ck := range v.cookies {
		if atrust.IsATrustHost(ck.Domain) {
			out = append(out, ck)
		}
	}
	return out
}

// DeleteATrust 清理保险库中的 aTrust 网关 Cookie（保留非 aTrust 业务站点 Cookie）。
func (v *CookieVault) DeleteATrust() bool {
	if v == nil {
		return false
	}
	v.mu.Lock()
	defer v.mu.Unlock()
	return v.deleteATrustLocked()
}

func (v *CookieVault) deleteATrustLocked() bool {
	changed := false
	for k := range v.cookies {
		if atrust.IsATrustHost(k.Domain) {
			delete(v.cookies, k)
			changed = true
		}
	}
	return changed
}

// Clear 清空 Vault 中的全部 Cookie。
func (v *CookieVault) Clear() {
	if v == nil {
		return
	}
	v.mu.Lock()
	clear(v.cookies)
	v.mu.Unlock()
}

// CookiesForWebView 返回需要注入 WebView Session 的全部有效 Cookie。
// 对原本无 Expires 的 Session Cookie，补齐持久化 TTL，避免 WebView2 进程退出后丢失。
func (v *CookieVault) CookiesForWebView() []mygo.Cookie {
	if v == nil {
		return nil
	}
	now := v.now()
	v.mu.Lock()
	v.pruneExpiredLocked(now)
	list := make([]StoredCookie, 0, len(v.cookies))
	for _, ck := range v.cookies {
		list = append(list, ck)
	}
	v.mu.Unlock()

	sortStoredCookies(list)
	out := make([]mygo.Cookie, 0, len(list))
	for _, sc := range list {
		out = append(out, v.toMyGoCookie(sc, now))
	}
	return out
}

// CookiesForHost 返回适用于目标主机（含父域通配 Cookie）的有效 Cookie。
func (v *CookieVault) CookiesForHost(host string) []mygo.Cookie {
	if v == nil {
		return nil
	}
	target := normalizeCookieHost(host)
	if target == "" {
		return nil
	}
	now := v.now()
	v.mu.Lock()
	v.pruneExpiredLocked(now)
	list := make([]StoredCookie, 0)
	for _, ck := range v.cookies {
		if cookieMatchesHost(ck.Domain, target) {
			list = append(list, ck)
		}
	}
	v.mu.Unlock()

	sortStoredCookies(list)
	out := make([]mygo.Cookie, 0, len(list))
	for _, sc := range list {
		out = append(out, v.toMyGoCookie(sc, now))
	}
	return out
}

// Len 返回当前有效 Cookie 条数。
func (v *CookieVault) Len() int {
	if v == nil {
		return 0
	}
	v.mu.Lock()
	defer v.mu.Unlock()
	v.pruneExpiredLocked(v.now())
	return len(v.cookies)
}

func (v *CookieVault) toMyGoCookie(sc StoredCookie, now time.Time) mygo.Cookie {
	var expires time.Time
	if sc.ExpiresAt > 0 {
		expires = time.Unix(sc.ExpiresAt, 0)
	} else {
		base := now
		if sc.UpdatedAt > 0 {
			base = time.Unix(sc.UpdatedAt, 0)
		}
		expires = base.Add(v.sessionTTL)
		if !expires.After(now) {
			expires = now.Add(v.sessionTTL)
		}
	}
	return mygo.Cookie{
		Name:     sc.Name,
		Value:    sc.Value,
		Domain:   sc.Domain,
		Path:     normalizeCookiePath(sc.Path),
		Expires:  expires,
		Secure:   sc.Secure,
		HTTPOnly: sc.HTTPOnly,
		SameSite: mygo.CookieSameSite(sc.SameSite),
	}
}

func (v *CookieVault) isExpiredLocked(sc StoredCookie, now time.Time) bool {
	if sc.ExpiresAt > 0 {
		return !time.Unix(sc.ExpiresAt, 0).After(now)
	}
	if sc.UpdatedAt > 0 {
		return !time.Unix(sc.UpdatedAt, 0).Add(v.sessionTTL).After(now)
	}
	return false
}

func (v *CookieVault) pruneExpiredLocked(now time.Time) bool {
	changed := false
	for k, ck := range v.cookies {
		if v.isExpiredLocked(ck, now) {
			delete(v.cookies, k)
			changed = true
		}
	}
	return changed
}

func cookieMatchesHost(cookieDomain, targetHost string) bool {
	raw := strings.ToLower(strings.TrimSpace(cookieDomain))
	if raw == "" || targetHost == "" {
		return false
	}
	if strings.HasPrefix(raw, ".") {
		suffix := strings.TrimPrefix(raw, ".")
		return targetHost == suffix || strings.HasSuffix(targetHost, "."+suffix)
	}
	return raw == targetHost
}

func normalizeStoredCookie(sc StoredCookie) StoredCookie {
	sc.Name = strings.TrimSpace(sc.Name)
	sc.Domain = strings.ToLower(strings.TrimSpace(sc.Domain))
	sc.Path = normalizeCookiePath(sc.Path)
	return sc
}

func normalizeCookiePath(p string) string {
	p = strings.TrimSpace(p)
	if p == "" {
		return "/"
	}
	return p
}

func keyOf(sc StoredCookie) cookieKey {
	return cookieKey{
		Domain: strings.ToLower(strings.TrimSpace(sc.Domain)),
		Path:   normalizeCookiePath(sc.Path),
		Name:   sc.Name,
	}
}

func cookieContentEqual(a, b StoredCookie) bool {
	return a.Value == b.Value &&
		a.ExpiresAt == b.ExpiresAt &&
		a.Session == b.Session &&
		a.Secure == b.Secure &&
		a.HTTPOnly == b.HTTPOnly &&
		a.SameSite == b.SameSite
}

func sortStoredCookies(list []StoredCookie) {
	slices.SortFunc(list, func(a, b StoredCookie) int {
		if n := strings.Compare(a.Domain, b.Domain); n != 0 {
			return n
		}
		if n := strings.Compare(a.Path, b.Path); n != 0 {
			return n
		}
		return strings.Compare(a.Name, b.Name)
	})
}
