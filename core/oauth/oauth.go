package oauth

import (
	"crypto/ed25519"
	"crypto/rand"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/url"
	"os"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/campus"
)

const (
	Scheme = "betterhrbust"
	Issuer = "betterhrbust-desktop"

	// DefaultTokenTTL 是授权凭证的默认有效期。
	DefaultTokenTTL = 3 * time.Minute
	// DefaultClientAssertionTTL 是客户端学号识别与快捷登录凭证的默认有效期。
	DefaultClientAssertionTTL = 10 * time.Minute

	PurposeCampusVerify = "campus_verify"
	PurposeClientDetect = "nekohub_client_detect"
	PurposeQuickLogin   = "nekohub_quick_login"

	ScopeStudentID   = "student_id"
	ScopeCollege     = "college"
	ScopeMajor       = "major"
	ScopeGrade       = "grade"
	ScopeClassName   = "class_name"
	ScopeStudentType = "student_type"
	ScopeStatus      = "status"
)

// embeddedPrivateKeyB64 可在构建发布包时通过 -ldflags "-X github.com/Glassous/BetterHRBUST/core/oauth.embeddedPrivateKeyB64=..." 注入。
var embeddedPrivateKeyB64 string

var (
	ErrInvalidScheme         = errors.New("不支持的唤起协议")
	ErrUnsupportedAction     = errors.New("不支持的授权操作")
	ErrInvalidRedirectURI    = errors.New("回调地址格式无效或不安全")
	ErrUntrustedRedirectHost = errors.New("回调来源域名不在可信列表中")
	ErrMissingClientID       = errors.New("缺少 client_id 参数")
	ErrSigningKeyMissing     = errors.New("未配置身份签名私钥（BETTERHRBUST_OAUTH_PRIVATE_KEY）")
	ErrInvalidToken          = errors.New("授权凭证格式无效或签名不合法")
	ErrTokenExpired          = errors.New("授权凭证已过期")
	ErrAudienceMismatch      = errors.New("授权凭证目标应用不匹配")
)

var allowedScopes = map[string]struct{}{
	ScopeStudentID:   {},
	ScopeCollege:     {},
	ScopeMajor:       {},
	ScopeGrade:       {},
	ScopeClassName:   {},
	ScopeStudentType: {},
	ScopeStatus:      {},
}

// AuthRequest 描述浏览器通过 betterhrbust:// 传入的授权请求。
type AuthRequest struct {
	ClientID    string
	RedirectURI string
	State       string
	Nonce       string
	Scopes      []string
	RawURL      string
}

// Claims 是 Ed25519 签发的非敏感学生身份 JWT 载荷。
type Claims struct {
	Issuer      string `json:"iss"`
	Subject     string `json:"sub"`
	Audience    string `json:"aud"`
	IssuedAt    int64  `json:"iat"`
	ExpiresAt   int64  `json:"exp"`
	JWTID       string `json:"jti"`
	Purpose     string `json:"purpose,omitempty"`
	Nonce       string `json:"nonce,omitempty"`
	StudentID   string `json:"student_id"`
	College     string `json:"college,omitempty"`
	Major       string `json:"major,omitempty"`
	Grade       string `json:"grade,omitempty"`
	ClassName   string `json:"class_name,omitempty"`
	StudentType string `json:"student_type,omitempty"`
	Status      string `json:"status,omitempty"`
}

// ParseAuthURL 解析 betterhrbust://oauth/authorize?... 链接。
// 兼容 betterhrbust://authorize?... 与 betterhrbust://verify?...。
func ParseAuthURL(raw string) (AuthRequest, error) {
	trimmed := strings.TrimSpace(raw)
	u, err := url.Parse(trimmed)
	if err != nil {
		return AuthRequest{}, fmt.Errorf("解析唤起链接失败: %w", err)
	}
	if !strings.EqualFold(u.Scheme, Scheme) {
		return AuthRequest{}, ErrInvalidScheme
	}

	host := strings.ToLower(strings.TrimSpace(u.Host))
	path := strings.ToLower(strings.Trim(strings.TrimSpace(u.Path), "/"))
	switch {
	case host == "oauth" && (path == "" || path == "authorize"):
	case host == "authorize" && path == "":
	case host == "verify" && path == "":
	default:
		return AuthRequest{}, ErrUnsupportedAction
	}

	q := u.Query()
	clientID := strings.TrimSpace(q.Get("client_id"))
	if clientID == "" {
		return AuthRequest{}, ErrMissingClientID
	}

	redirectURI := strings.TrimSpace(q.Get("redirect_uri"))
	if redirectURI != "" {
		if err := ValidateRedirectURIFormat(redirectURI); err != nil {
			return AuthRequest{}, err
		}
	}

	scopes := NormalizeScopes(q.Get("scope"))

	return AuthRequest{
		ClientID:    clientID,
		RedirectURI: redirectURI,
		State:       strings.TrimSpace(q.Get("state")),
		Nonce:       strings.TrimSpace(q.Get("nonce")),
		Scopes:      scopes,
		RawURL:      trimmed,
	}, nil
}

// NormalizeScopes 过滤并去重 scope，始终保证包含 student_id，且绝不放行任何敏感字段。
func NormalizeScopes(raw string) []string {
	seen := map[string]struct{}{ScopeStudentID: {}}
	out := []string{ScopeStudentID}

	parts := strings.FieldsFunc(raw, func(r rune) bool {
		return r == ',' || r == ' ' || r == ';'
	})
	for _, p := range parts {
		s := strings.ToLower(strings.TrimSpace(p))
		if _, ok := allowedScopes[s]; !ok {
			continue
		}
		if _, exists := seen[s]; exists {
			continue
		}
		seen[s] = struct{}{}
		out = append(out, s)
	}
	return out
}

// ValidateRedirectURIFormat 校验回调地址的基本协议安全性：仅放行 https://。
func ValidateRedirectURIFormat(rawURI string) error {
	u, err := url.Parse(strings.TrimSpace(rawURI))
	if err != nil || !u.IsAbs() || u.Host == "" || u.User != nil {
		return ErrInvalidRedirectURI
	}
	if strings.ToLower(u.Scheme) != "https" {
		return ErrInvalidRedirectURI
	}
	return nil
}

// IsTrustedRedirectURI 判断回调地址是否属于可信来源列表（不再放行 localhost）。
func IsTrustedRedirectURI(rawURI string, trustedOrigins []string) error {
	if err := ValidateRedirectURIFormat(rawURI); err != nil {
		return err
	}
	u, _ := url.Parse(strings.TrimSpace(rawURI))
	origin := strings.ToLower(u.Scheme + "://" + u.Host)
	for _, item := range trustedOrigins {
		norm := NormalizeOrigin(item)
		if norm != "" && norm == origin {
			return nil
		}
	}
	return ErrUntrustedRedirectHost
}

// NormalizeOrigin 将输入的 origin/URL 归一化为 "scheme://host[:port]"（小写）。
func NormalizeOrigin(raw string) string {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return ""
	}
	u, err := url.Parse(trimmed)
	if err != nil || u.Scheme == "" || u.Host == "" {
		return ""
	}
	scheme := strings.ToLower(u.Scheme)
	if scheme != "https" {
		return ""
	}
	// 拒绝包含路径、查询或用户信息以外的异常 host
	if _, _, err := net.SplitHostPort(u.Host); err != nil && strings.Contains(u.Host, ":") {
		return ""
	}
	return scheme + "://" + strings.ToLower(u.Host)
}

// RedirectHost 返回回调地址的展示用 host（含端口）。
func RedirectHost(rawURI string) string {
	u, err := url.Parse(strings.TrimSpace(rawURI))
	if err != nil {
		return ""
	}
	return u.Host
}

// BuildCallbackURL 将 sso_token 与 state 附加到回调 URL。
// 兼容带 Hash 路由的 URL（如 https://example.com/#/profile?section=verify）。
func BuildCallbackURL(redirectURI, token, state string) (string, error) {
	if err := ValidateRedirectURIFormat(redirectURI); err != nil {
		return "", err
	}
	u, err := url.Parse(strings.TrimSpace(redirectURI))
	if err != nil {
		return "", ErrInvalidRedirectURI
	}

	params := url.Values{}
	params.Set("sso_token", token)
	if state != "" {
		params.Set("state", state)
	}
	encoded := params.Encode()

	// 若存在 Hash 路由片段（例如 /#/profile?section=verify），将参数拼接在 fragment 内部查询串中，
	// 以便 Vue Router (createWebHashHistory) 通过 route.query 直接读取。
	if u.Fragment != "" {
		sep := "?"
		if strings.Contains(u.Fragment, "?") {
			sep = "&"
		}
		u.Fragment = u.Fragment + sep + encoded
		return u.String(), nil
	}

	q := u.Query()
	q.Set("sso_token", token)
	if state != "" {
		q.Set("state", state)
	}
	u.RawQuery = q.Encode()
	return u.String(), nil
}

// LoadSigningKey 加载 Ed25519 私钥（优先编译期注入，其次读取环境变量 BETTERHRBUST_OAUTH_PRIVATE_KEY）。
func LoadSigningKey() (ed25519.PrivateKey, error) {
	raw := strings.TrimSpace(embeddedPrivateKeyB64)
	if raw == "" {
		raw = strings.TrimSpace(os.Getenv("BETTERHRBUST_OAUTH_PRIVATE_KEY"))
	}
	if raw == "" {
		return nil, ErrSigningKeyMissing
	}
	return ParsePrivateKeyB64(raw)
}

// ParsePrivateKeyB64 解析 Base64 编码的 64 字节 Ed25519 私钥或 32 字节种子。
func ParsePrivateKeyB64(raw string) (ed25519.PrivateKey, error) {
	decoded, err := base64.StdEncoding.DecodeString(strings.TrimSpace(raw))
	if err != nil {
		decoded, err = base64.RawStdEncoding.DecodeString(strings.TrimSpace(raw))
		if err != nil {
			return nil, fmt.Errorf("解码签名私钥失败: %w", err)
		}
	}
	switch len(decoded) {
	case ed25519.PrivateKeySize:
		return ed25519.PrivateKey(decoded), nil
	case ed25519.SeedSize:
		return ed25519.NewKeyFromSeed(decoded), nil
	default:
		return nil, fmt.Errorf("无效的 Ed25519 私钥长度: %d", len(decoded))
	}
}

// ParsePublicKeyB64 解析 Base64 编码的 32 字节 Ed25519 公钥。
func ParsePublicKeyB64(raw string) (ed25519.PublicKey, error) {
	decoded, err := base64.StdEncoding.DecodeString(strings.TrimSpace(raw))
	if err != nil {
		decoded, err = base64.RawStdEncoding.DecodeString(strings.TrimSpace(raw))
		if err != nil {
			return nil, fmt.Errorf("解码验签公钥失败: %w", err)
		}
	}
	if len(decoded) != ed25519.PublicKeySize {
		return nil, fmt.Errorf("无效的 Ed25519 公钥长度: %d", len(decoded))
	}
	return ed25519.PublicKey(decoded), nil
}

// SignIdentityToken 按请求的 scope 签发短效 EdDSA (Ed25519) JWT。
func SignIdentityToken(req AuthRequest, id campus.StudentIdentity, priv ed25519.PrivateKey, now time.Time, ttl time.Duration) (string, error) {
	if len(priv) != ed25519.PrivateKeySize {
		return "", ErrSigningKeyMissing
	}
	studentID := strings.TrimSpace(id.StudentNumber)
	if studentID == "" {
		return "", errors.New("缺少学号")
	}
	if ttl <= 0 {
		ttl = DefaultTokenTTL
	}
	if now.IsZero() {
		now = time.Now()
	}

	jtiBytes := make([]byte, 16)
	if _, err := rand.Read(jtiBytes); err != nil {
		return "", err
	}

	scopeSet := make(map[string]bool, len(req.Scopes))
	for _, s := range req.Scopes {
		scopeSet[s] = true
	}

	claims := Claims{
		Issuer:    Issuer,
		Subject:   studentID,
		Audience:  strings.TrimSpace(req.ClientID),
		IssuedAt:  now.Unix(),
		ExpiresAt: now.Add(ttl).Unix(),
		JWTID:     hex.EncodeToString(jtiBytes),
		Purpose:   PurposeCampusVerify,
		Nonce:     req.Nonce,
		StudentID: studentID,
	}
	if scopeSet[ScopeCollege] {
		claims.College = id.College
	}
	if scopeSet[ScopeMajor] {
		claims.Major = id.Major
	}
	if scopeSet[ScopeGrade] {
		claims.Grade = id.Grade
	}
	if scopeSet[ScopeClassName] {
		claims.ClassName = id.ClassName
	}
	if scopeSet[ScopeStudentType] {
		claims.StudentType = id.StudentType
	}
	if scopeSet[ScopeStatus] && id.StatusKnown {
		claims.Status = strings.TrimSpace(id.Status)
	}

	headerJSON, _ := json.Marshal(map[string]string{
		"alg": "EdDSA",
		"typ": "JWT",
	})
	claimsJSON, err := json.Marshal(claims)
	if err != nil {
		return "", err
	}

	signingInput := base64.RawURLEncoding.EncodeToString(headerJSON) + "." + base64.RawURLEncoding.EncodeToString(claimsJSON)
	sig := ed25519.Sign(priv, []byte(signingInput))
	return signingInput + "." + base64.RawURLEncoding.EncodeToString(sig), nil
}

// SignClientAssertion 签发客户端已登录学号声明 JWT（用于 NekoHub 账号识别或快捷登录），与校园认证隔离 purpose。
func SignClientAssertion(studentID, audience, purpose string, priv ed25519.PrivateKey, now time.Time, ttl time.Duration) (string, error) {
	if len(priv) != ed25519.PrivateKeySize {
		return "", ErrSigningKeyMissing
	}
	normID := strings.TrimSpace(studentID)
	if normID == "" {
		return "", errors.New("缺少学号")
	}
	aud := strings.TrimSpace(audience)
	if aud == "" {
		return "", ErrMissingClientID
	}
	purp := strings.TrimSpace(purpose)
	if purp == "" {
		return "", errors.New("缺少 purpose 参数")
	}
	if ttl <= 0 {
		ttl = DefaultClientAssertionTTL
	}
	if now.IsZero() {
		now = time.Now()
	}

	jtiBytes := make([]byte, 16)
	if _, err := rand.Read(jtiBytes); err != nil {
		return "", err
	}

	claims := Claims{
		Issuer:    Issuer,
		Subject:   normID,
		Audience:  aud,
		IssuedAt:  now.Unix(),
		ExpiresAt: now.Add(ttl).Unix(),
		JWTID:     hex.EncodeToString(jtiBytes),
		Purpose:   purp,
		StudentID: normID,
	}

	headerJSON, _ := json.Marshal(map[string]string{
		"alg": "EdDSA",
		"typ": "JWT",
	})
	claimsJSON, err := json.Marshal(claims)
	if err != nil {
		return "", err
	}

	signingInput := base64.RawURLEncoding.EncodeToString(headerJSON) + "." + base64.RawURLEncoding.EncodeToString(claimsJSON)
	sig := ed25519.Sign(priv, []byte(signingInput))
	return signingInput + "." + base64.RawURLEncoding.EncodeToString(sig), nil
}

// VerifyIdentityToken 使用 Ed25519 公钥验签并校验时效与受众。
func VerifyIdentityToken(token string, pub ed25519.PublicKey, expectedAud string, now time.Time) (Claims, error) {
	if len(pub) != ed25519.PublicKeySize {
		return Claims{}, ErrInvalidToken
	}
	parts := strings.Split(strings.TrimSpace(token), ".")
	if len(parts) != 3 {
		return Claims{}, ErrInvalidToken
	}

	headerBytes, err := base64.RawURLEncoding.DecodeString(parts[0])
	if err != nil {
		return Claims{}, ErrInvalidToken
	}
	var header struct {
		Alg string `json:"alg"`
		Typ string `json:"typ"`
	}
	if err := json.Unmarshal(headerBytes, &header); err != nil || header.Alg != "EdDSA" {
		return Claims{}, ErrInvalidToken
	}

	sig, err := base64.RawURLEncoding.DecodeString(parts[2])
	if err != nil {
		return Claims{}, ErrInvalidToken
	}
	signingInput := parts[0] + "." + parts[1]
	if !ed25519.Verify(pub, []byte(signingInput), sig) {
		return Claims{}, ErrInvalidToken
	}

	claimsBytes, err := base64.RawURLEncoding.DecodeString(parts[1])
	if err != nil {
		return Claims{}, ErrInvalidToken
	}
	var claims Claims
	if err := json.Unmarshal(claimsBytes, &claims); err != nil {
		return Claims{}, ErrInvalidToken
	}

	if now.IsZero() {
		now = time.Now()
	}
	if claims.ExpiresAt <= now.Unix() {
		return Claims{}, ErrTokenExpired
	}
	if expectedAud != "" && claims.Audience != expectedAud {
		return Claims{}, ErrAudienceMismatch
	}
	if strings.TrimSpace(claims.StudentID) == "" || strings.TrimSpace(claims.JWTID) == "" {
		return Claims{}, ErrInvalidToken
	}
	return claims, nil
}
