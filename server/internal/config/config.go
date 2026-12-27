// Package config 负责从环境变量（可选叠加 server/.env）加载服务端配置。
//
// 隐私约定：配置中不包含任何学生信息相关字段，服务端也不接受此类输入。
package config

import (
	"bufio"
	"crypto/rand"
	"encoding/hex"
	"log"
	"net/mail"
	"net/url"
	"os"
	"strconv"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/server/internal/pkg/mailer"
)

const (
	defaultPort       = "9191"
	defaultMongoURI   = "mongodb://127.0.0.1:27017"
	defaultMongoDB    = "betterhrbust"
	defaultJWTTTLHour = 12
	defaultMaxPage    = 100
	defaultSMTPPort   = 587
	// smtpImplicitTLSPort 该端口默认启用隐式 TLS（凭据不经过明文连接）。
	smtpImplicitTLSPort = 465
	// placeholderJWTSecret 是 .env.example 中的占位密钥，命中时提示替换。
	placeholderJWTSecret = "please-change-this-to-a-long-random-secret"
)

// ReplyTemplate 是管理端「快捷回复」的一段预设文案。
// Label 用于按钮展示，Content 为追加到正文输入框的完整文本。
type ReplyTemplate struct {
	Label   string `json:"label"`
	Content string `json:"content"`
}

// DefaultReplyTemplates 内置快捷回复文案；可用 REPLY_TEMPLATES 环境变量整体覆盖。
var DefaultReplyTemplates = []ReplyTemplate{
	{
		Label:   "已收到",
		Content: "您好，感谢您对 BetterHRBUST 的关注！这条反馈我们已经收到并记录，会在后续的迭代中评估处理。",
	},
	{
		Label:   "已修复",
		Content: "您好，您反馈的问题已在最新版本中修复，刷新页面后即可生效。如果仍有异常，欢迎再次反馈给我们。",
	},
	{
		Label:   "排期中",
		Content: "您好，感谢您的建议！该需求已经进入排期，我们会在后续版本中逐步实现，请留意更新说明。",
	},
	{
		Label:   "需要补充信息",
		Content: "您好，为了更准确地定位问题，方便的话请补充一下出现问题的页面、操作步骤与期望结果，我们会尽快跟进。",
	},
}

// Config 汇总服务端运行所需配置。
type Config struct {
	Port          string
	MongoURI      string
	MongoDB       string
	RedisAddr     string
	RedisPassword string
	RedisDB       int
	JWTSecret     string
	JWTTTL        time.Duration
	CORSOrigins   []string
	// TrustedProxies 为空表示不信任任何代理头，直接使用连接来源地址；
	// 容器部署时由反向代理转发，需要显式声明代理网段。
	TrustedProxies []string
	RateLimit      bool
	MaxPageSize    int64

	// ---------- 管理端「回复邮件」所用的 SMTP 参数 ----------
	// SMTPHost 或 SMTPFrom 为空表示邮件回复功能未启用（降级而非启动失败）。
	SMTPHost     string
	SMTPPort     int
	SMTPUsername string
	SMTPPassword string
	// SMTPFrom 发件邮箱地址，必须是 SMTP 服务允许的发件人。
	SMTPFrom string
	// SMTPFromName 发件人显示名前缀，最终显示为「前缀·管理员昵称」。
	SMTPFromName string
	// SMTPUseTLS 为 true 使用隐式 TLS（465）；为 false 时若服务端声明 STARTTLS 则自动升级。
	SMTPUseTLS bool
	// ReplyTemplates 管理端快捷回复预设文案，未配置时使用 DefaultReplyTemplates。
	ReplyTemplates []ReplyTemplate

	// ---------- 「收到新反馈」提醒邮件 ----------
	// NotifyEmail 为新反馈提醒邮件的收件地址（团队公共邮箱可填群组地址）；
	// 为空表示关闭提醒。发信复用上面的 SMTP 参数，SMTP 未配置时提醒同样不可用。
	NotifyEmail string
	// NotifyEnabled 单独控制是否发送提醒，便于保留收件配置的前提下临时关闭。
	NotifyEnabled bool

	// ---------- 「版本信息中转与 COS 附件转存」配置 ----------
	// ReleaseRepo GitHub 仓库标识（owner/repo），默认 Glassous/BetterHRBUST。
	ReleaseRepo string
	// ReleaseGitHubToken 可选 GitHub Token，用于提高 releases/latest 拉取限额与附件下载稳定性；
	// 只存于服务端环境变量，绝不写入日志、接口响应或前端代码。
	ReleaseGitHubToken string
	// ReleaseWebhookSecret GitHub release webhook 的 HMAC-SHA256 密钥；为空时 webhook 接口拒绝请求。
	ReleaseWebhookSecret string
	// ReleasePollMinutes 定时轮询对账间隔（分钟），默认 12。
	ReleasePollMinutes int
	// ReleaseKeepVersions COS 旧版本保留数量（含最新版），默认 2（最新版 + 上一版）。
	ReleaseKeepVersions int
	// COSRegion / COSBucket / COSSecretID / COSSecretKey 任一为空白表示未启用 COS 转存，
	// 版本中转接口仍正常工作（附件返回 GitHub 直链）。
	COSRegion    string
	COSBucket    string
	COSSecretID  string
	COSSecretKey string
	// COSPrefix 对象键前缀，默认 releases/。
	COSPrefix string
	// COSPublicBaseURL 可选的公开访问域名（CDN 加速域名或自定义域名，如 https://dl.example.com）；
	// 留空时按 <bucket>.cos.<region>.myqcloud.com 拼接直链。
	COSPublicBaseURL string
	// COSUploadEndpoint 可选的上传/管理端点（例如全球加速域名 https://<bucket>.cos.accelerate.myqcloud.com）；
	// 仅允许 https://，留空或非法时回退默认 <bucket>.cos.<region>.myqcloud.com。
	COSUploadEndpoint string
	// COSUploadThreads 单个大文件分片上传并发路数（1..8），默认 4。
	COSUploadThreads int
	// COSDownloadAuthMode 下载链接鉴权模式：auto（默认）| cdn_typea | presign | public。
	// auto 在已配置 COS_PUBLIC_BASE_URL 且未配置 COS_CDN_AUTH_KEY 时保持 public（无需动 CDN 控制台，也不绕过 CDN 打源站）；
	// 未配置 COS_PUBLIC_BASE_URL 时自动走 presign；已配置 CDN 鉴权密钥时走 cdn_typea。
	COSDownloadAuthMode string
	// COSCDNAuthKey 可选：腾讯云 CDN Type A 鉴权主密钥（仅存服务端环境变量，绝不进日志/响应）。
	COSCDNAuthKey string
	// COSCDNAuthParam 腾讯云 CDN Type A 鉴权参数名，默认 sign。
	COSCDNAuthParam string
	// COSDownloadURLTTLSeconds COS 预签名下载 URL 有效期（秒），默认 1800（30 分钟），钳制到 [60, 7200]。
	COSDownloadURLTTLSeconds int
	// ReleaseCOSLargeAssetMB 区分小包/大包的体积阈值（MB），默认 20；<= 阈值为小包，> 阈值为大包。
	ReleaseCOSLargeAssetMB int64
	// ReleaseCOSSmallHourlyLimitMB 小包每小时预估下行流量熔断阈值（MB），默认 5120（5 GB）；0 关闭。
	ReleaseCOSSmallHourlyLimitMB int64
	// ReleaseCOSSmallDailyLimitMB 小包每天预估下行流量熔断阈值（MB），默认 20480（20 GB）；0 关闭。
	ReleaseCOSSmallDailyLimitMB int64
	// ReleaseCOSLargeHourlyLimitMB 大包每小时预估下行流量熔断阈值（MB），默认 10240（10 GB）；0 关闭。
	ReleaseCOSLargeHourlyLimitMB int64
	// ReleaseCOSLargeDailyLimitMB 大包每天预估下行流量熔断阈值（MB），默认 40960（40 GB）；0 关闭。
	ReleaseCOSLargeDailyLimitMB int64
	// ReleaseDLWorkers GitHub 附件下载并发 worker 数（1..8），默认 4。
	ReleaseDLWorkers int
	// ReleaseULWorkers COS 上传并发 worker 数（1..6），默认 2。
	ReleaseULWorkers int
	// ReleaseDownloadBaseURL 用于拼接下载统计跳转链接（<base>/api/release/download/<tag>/<name>）；
	// 仅允许 https://，默认 https://bthadmin.vodyanitsa.top；设为 "none" 可关闭跳转统计直接返回 COS/GitHub 直链。
	ReleaseDownloadBaseURL string

	// ATrustProxyEnabled 控制是否开启自托管 Web 的按用户隔离 aTrust WebProxy 中继
	// （默认关闭，确保官方反馈服务器不触碰教务流量；自托管场景设 ATRUST_PROXY_ENABLED=true 启用）。
	ATrustProxyEnabled bool
	// ATrustProxySecureCookie 控制 aTrust 代理会话 Cookie 的 Secure 标记：
	// nil（默认/auto）按 TLS 或可信代理头自动判断；true 强制开启；false 强制关闭。
	ATrustProxySecureCookie *bool

	// Warnings 收集启动期的降级提示，由调用方决定是否输出（命令行工具可静默忽略）。
	Warnings []string
}

// Load 读取环境变量并返回配置；缺失项使用安全默认值。
func Load() Config {
	loadEnvFile(".env")
	loadEnvFile("server/.env")

	smtpPort := int(envInt("SMTP_PORT", defaultSMTPPort))
	if smtpPort <= 0 || smtpPort > 65535 {
		smtpPort = defaultSMTPPort
	}

	cfg := Config{
		Port:           envString("PORT", defaultPort),
		MongoURI:       envString("MONGO_URI", defaultMongoURI),
		MongoDB:        envString("MONGO_DB", defaultMongoDB),
		RedisAddr:      envString("REDIS_ADDR", ""),
		RedisPassword:  envString("REDIS_PASSWORD", ""),
		RedisDB:        int(envInt("REDIS_DB", 0)),
		JWTSecret:      envString("JWT_SECRET", ""),
		JWTTTL:         time.Duration(envInt("JWT_TTL_HOURS", defaultJWTTTLHour)) * time.Hour,
		CORSOrigins:    envList("CORS_ORIGINS", []string{"http://localhost:5173", "http://localhost:5174", "http://127.0.0.1:5173", "http://127.0.0.1:5174"}),
		TrustedProxies: envList("TRUSTED_PROXIES", nil),
		RateLimit:      envBool("RATE_LIMIT_ENABLED", true),
		MaxPageSize:    envInt("MAX_PAGE_SIZE", defaultMaxPage),

		SMTPHost:       envString("SMTP_HOST", ""),
		SMTPPort:       smtpPort,
		SMTPUsername:   envString("SMTP_USERNAME", ""),
		SMTPPassword:   envString("SMTP_PASSWORD", ""),
		SMTPFrom:       envString("SMTP_FROM", ""),
		SMTPFromName:   envString("SMTP_FROM_NAME", mailer.DefaultFromName),
		SMTPUseTLS:     envBool("SMTP_USE_TLS", smtpPort == smtpImplicitTLSPort),
		ReplyTemplates: parseReplyTemplates(os.Getenv("REPLY_TEMPLATES")),

		NotifyEmail:   normalizeMailbox(os.Getenv("FEEDBACK_NOTIFY_EMAIL")),
		NotifyEnabled: envBool("FEEDBACK_NOTIFY_ENABLED", true),

		ReleaseRepo:                  envString("RELEASE_GITHUB_REPO", "Glassous/BetterHRBUST"),
		ReleaseGitHubToken:           envString("RELEASE_GITHUB_TOKEN", envString("GITHUB_TOKEN", "")),
		ReleaseWebhookSecret:         envString("GITHUB_WEBHOOK_SECRET", ""),
		ReleasePollMinutes:           int(envInt("RELEASE_POLL_INTERVAL_MINUTES", 12)),
		ReleaseKeepVersions:          int(envInt("RELEASE_KEEP_VERSIONS", 2)),
		COSRegion:                    envString("COS_REGION", ""),
		COSBucket:                    envString("COS_BUCKET", ""),
		COSSecretID:                  envString("COS_SECRET_ID", ""),
		COSSecretKey:                 envString("COS_SECRET_KEY", ""),
		COSPrefix:                    normalizeCOSPrefix(envString("COS_PREFIX", "releases/")),
		COSPublicBaseURL:             strings.TrimRight(envString("COS_PUBLIC_BASE_URL", ""), "/"),
		COSUploadEndpoint:            envString("COS_UPLOAD_ENDPOINT", ""),
		COSUploadThreads:             int(envInt("COS_UPLOAD_THREADS", 4)),
		COSDownloadAuthMode:          strings.ToLower(envString("COS_DOWNLOAD_AUTH_MODE", "auto")),
		COSCDNAuthKey:                envString("COS_CDN_AUTH_KEY", ""),
		COSCDNAuthParam:              envString("COS_CDN_AUTH_PARAM", "sign"),
		COSDownloadURLTTLSeconds:     int(envInt("COS_DOWNLOAD_URL_TTL_SECONDS", 1800)),
		ReleaseCOSLargeAssetMB:       envInt("RELEASE_COS_LARGE_ASSET_MB", 20),
		ReleaseCOSSmallHourlyLimitMB: envInt("RELEASE_COS_SMALL_HOURLY_LIMIT_MB", 5120),
		ReleaseCOSSmallDailyLimitMB:  envInt("RELEASE_COS_SMALL_DAILY_LIMIT_MB", 20480),
		ReleaseCOSLargeHourlyLimitMB: envInt("RELEASE_COS_LARGE_HOURLY_LIMIT_MB", 10240),
		ReleaseCOSLargeDailyLimitMB:  envInt("RELEASE_COS_LARGE_DAILY_LIMIT_MB", 40960),
		ReleaseDLWorkers:             int(envInt("RELEASE_DL_WORKERS", 4)),
		ReleaseULWorkers:             int(envInt("RELEASE_UL_WORKERS", 2)),
		ReleaseDownloadBaseURL:       envString("RELEASE_DOWNLOAD_BASE_URL", "https://bthadmin.vodyanitsa.top"),
		ATrustProxyEnabled:           envBool("ATRUST_PROXY_ENABLED", false),
		ATrustProxySecureCookie:      envOptionalBool("ATRUST_PROXY_SECURE_COOKIE"),
	}

	if cfg.ReleasePollMinutes < 5 || cfg.ReleasePollMinutes > 60 {
		cfg.ReleasePollMinutes = 12
	}
	if cfg.ReleaseKeepVersions < 1 {
		cfg.ReleaseKeepVersions = 2
	}
	if strings.EqualFold(cfg.ReleaseDownloadBaseURL, "none") {
		cfg.ReleaseDownloadBaseURL = ""
	} else if cfg.ReleaseDownloadBaseURL != "" {
		normalized, ok := NormalizeHTTPSURL(cfg.ReleaseDownloadBaseURL)
		if !ok {
			cfg.Warnings = append(cfg.Warnings, "RELEASE_DOWNLOAD_BASE_URL 非法或不是 https:// 地址，已关闭下载跳转统计")
			cfg.ReleaseDownloadBaseURL = ""
		} else {
			cfg.ReleaseDownloadBaseURL = normalized
		}
	}
	if cfg.COSUploadEndpoint != "" {
		normalized, ok := NormalizeHTTPSURL(cfg.COSUploadEndpoint)
		if !ok {
			cfg.Warnings = append(cfg.Warnings, "COS_UPLOAD_ENDPOINT 非法或不是 https:// 地址，已回退默认 COS 上传域名")
			cfg.COSUploadEndpoint = ""
		} else {
			cfg.COSUploadEndpoint = normalized
		}
	}
	if cfg.COSUploadThreads < 1 || cfg.COSUploadThreads > 8 {
		cfg.COSUploadThreads = 4
	}
	switch cfg.COSDownloadAuthMode {
	case "auto", "cdn_typea", "presign", "public":
	default:
		cfg.Warnings = append(cfg.Warnings, "COS_DOWNLOAD_AUTH_MODE 取值非法，已回退为 auto")
		cfg.COSDownloadAuthMode = "auto"
	}
	if cfg.COSDownloadURLTTLSeconds < 60 {
		cfg.COSDownloadURLTTLSeconds = 60
	} else if cfg.COSDownloadURLTTLSeconds > 7200 {
		cfg.COSDownloadURLTTLSeconds = 7200
	}
	if cfg.ReleaseCOSLargeAssetMB <= 0 {
		cfg.ReleaseCOSLargeAssetMB = 20
	}
	if cfg.ReleaseCOSSmallHourlyLimitMB < 0 {
		cfg.ReleaseCOSSmallHourlyLimitMB = 0
	}
	if cfg.ReleaseCOSSmallDailyLimitMB < 0 {
		cfg.ReleaseCOSSmallDailyLimitMB = 0
	}
	if cfg.ReleaseCOSLargeHourlyLimitMB < 0 {
		cfg.ReleaseCOSLargeHourlyLimitMB = 0
	}
	if cfg.ReleaseCOSLargeDailyLimitMB < 0 {
		cfg.ReleaseCOSLargeDailyLimitMB = 0
	}
	if cfg.COSDownloadAuthMode == "cdn_typea" && (cfg.COSPublicBaseURL == "" || cfg.COSCDNAuthKey == "") {
		cfg.Warnings = append(cfg.Warnings, "COS_DOWNLOAD_AUTH_MODE=cdn_typea 但缺少 COS_PUBLIC_BASE_URL 或 COS_CDN_AUTH_KEY，已回退为 auto")
		cfg.COSDownloadAuthMode = "auto"
	}
	if cfg.ReleaseDownloadBaseURL == "" && cfg.COSConfigured() && cfg.EffectiveCOSDownloadAuthMode() != "public" {
		cfg.Warnings = append(cfg.Warnings, "RELEASE_DOWNLOAD_BASE_URL 已关闭但启用了 COS 签名鉴权，公开版本接口将回退 GitHub 直链以避免缓存签名 URL")
	}
	if cfg.ReleaseDLWorkers < 1 || cfg.ReleaseDLWorkers > 8 {
		cfg.ReleaseDLWorkers = 4
	}
	if cfg.ReleaseULWorkers < 1 || cfg.ReleaseULWorkers > 6 {
		cfg.ReleaseULWorkers = 2
	}

	if cfg.JWTSecret == "" {
		cfg.JWTSecret = randomSecret()
		cfg.Warnings = append(cfg.Warnings, "未提供 JWT_SECRET，已生成临时密钥（重启后旧登录令牌失效）；生产环境请显式配置")
	} else if cfg.JWTSecret == placeholderJWTSecret {
		cfg.Warnings = append(cfg.Warnings, "JWT_SECRET 仍是示例占位值，对外提供服务前请替换为足够长的随机串")
	}
	if cfg.RedisAddr == "" {
		cfg.RateLimit = false
		cfg.Warnings = append(cfg.Warnings, "未配置 REDIS_ADDR，限流已自动降级为关闭状态")
	}
	if cfg.MaxPageSize < 1 || cfg.MaxPageSize > 500 {
		cfg.MaxPageSize = defaultMaxPage
	}
	if cfg.SMTPHost == "" || cfg.SMTPFrom == "" {
		cfg.Warnings = append(cfg.Warnings, "未完整配置 SMTP_HOST / SMTP_FROM，管理端「回复邮件」与新反馈提醒功能已降级为不可用")
	}
	if cfg.NotifyEmail == "" {
		if raw := strings.TrimSpace(os.Getenv("FEEDBACK_NOTIFY_EMAIL")); raw != "" {
			cfg.Warnings = append(cfg.Warnings, "FEEDBACK_NOTIFY_EMAIL 不是合法邮箱地址，新反馈提醒已关闭")
		}
	} else if cfg.SMTPHost == "" || cfg.SMTPFrom == "" {
		cfg.Warnings = append(cfg.Warnings, "已配置 FEEDBACK_NOTIFY_EMAIL，但 SMTP 未就绪，新反馈提醒无法发送")
	} else if !cfg.NotifyEnabled {
		cfg.Warnings = append(cfg.Warnings, "FEEDBACK_NOTIFY_ENABLED=false，新反馈提醒已关闭")
	}
	if !cfg.COSConfigured() {
		cfg.Warnings = append(cfg.Warnings, "未完整配置 COS_REGION / COS_BUCKET / COS_SECRET_ID / COS_SECRET_KEY，版本中转仍可用，附件将返回 GitHub 直链")
	}
	if cfg.ReleaseWebhookSecret == "" {
		cfg.Warnings = append(cfg.Warnings, "未配置 GITHUB_WEBHOOK_SECRET，release webhook 接口将拒绝请求（定时轮询与手动同步不受影响）")
	}
	return cfg
}

// NormalizeHTTPSURL 仅接受合法的 https:// 且不含路径/查询/凭据的基础域名。
func NormalizeHTTPSURL(raw string) (string, bool) {
	trimmed := strings.TrimRight(strings.TrimSpace(raw), "/")
	if trimmed == "" {
		return "", false
	}
	parsed, err := url.Parse(trimmed)
	if err != nil || parsed.Scheme != "https" || parsed.Host == "" || parsed.User != nil {
		return "", false
	}
	if parsed.RawQuery != "" || parsed.Fragment != "" || (parsed.Path != "" && parsed.Path != "/") {
		return "", false
	}
	return "https://" + parsed.Host, true
}

// COSConfigured 判断 COS 转存所需参数是否齐全。
func (c Config) COSConfigured() bool {
	return c.COSRegion != "" && c.COSBucket != "" && c.COSSecretID != "" && c.COSSecretKey != ""
}

// EffectiveCOSDownloadAuthMode 解析最终生效的 COS 下载鉴权模式。
// 策略：尽量不破坏现有 CDN 配置（有 CDN 域名但未配鉴权密钥时保持 public，不绕过 CDN 直打源站）。
func (c Config) EffectiveCOSDownloadAuthMode() string {
	switch c.COSDownloadAuthMode {
	case "cdn_typea":
		if c.COSPublicBaseURL != "" && c.COSCDNAuthKey != "" {
			return "cdn_typea"
		}
	case "presign":
		return "presign"
	case "public":
		return "public"
	}
	if c.COSPublicBaseURL != "" && c.COSCDNAuthKey != "" {
		return "cdn_typea"
	}
	if c.COSPublicBaseURL == "" {
		return "presign"
	}
	return "public"
}

func normalizeCOSPrefix(raw string) string {
	cleaned := strings.Trim(strings.TrimSpace(raw), "/")
	if cleaned == "" || strings.Contains(cleaned, "..") {
		return "releases/"
	}
	return cleaned + "/"
}

// parseReplyTemplates 解析 REPLY_TEMPLATES：多条文案用 || 分隔，每条为「按钮文案::正文」；
// 省略 :: 时按钮文案自动截取正文前 10 个字。留空或全部非法时回退内置文案。
func parseReplyTemplates(raw string) []ReplyTemplate {
	raw = strings.TrimSpace(raw)
	if raw == "" {
		return DefaultReplyTemplates
	}

	templates := make([]ReplyTemplate, 0, 4)
	for _, chunk := range strings.Split(raw, "||") {
		chunk = strings.TrimSpace(chunk)
		if chunk == "" {
			continue
		}
		label, content, hasLabel := strings.Cut(chunk, "::")
		if !hasLabel {
			label, content = "", chunk
		}
		content = strings.TrimSpace(content)
		if content == "" {
			continue
		}
		label = strings.TrimSpace(label)
		if label == "" {
			label = truncateRunes(content, 10)
		}
		templates = append(templates, ReplyTemplate{Label: label, Content: content})
	}
	if len(templates) == 0 {
		return DefaultReplyTemplates
	}
	return templates
}

// normalizeMailbox 校验并规范化单个收件邮箱；允许填写「昵称 <邮箱>」形式，
// 统一取其中的地址部分。非法或为空时返回空串（调用方据此关闭提醒）。
func normalizeMailbox(raw string) string {
	value := strings.TrimSpace(raw)
	if value == "" {
		return ""
	}
	address, err := mail.ParseAddress(value)
	if err != nil || address.Address == "" {
		return ""
	}
	return address.Address
}

// truncateRunes 按字符（而非字节）截断，避免截出半个汉字。
func truncateRunes(value string, limit int) string {
	runes := []rune(value)
	if len(runes) <= limit {
		return value
	}
	return string(runes[:limit]) + "…"
}

// loadEnvFile 读取 KEY=VALUE 形式的配置文件；已存在的环境变量优先，不被覆盖。
func loadEnvFile(path string) {
	file, err := os.Open(path)
	if err != nil {
		return
	}
	defer file.Close()

	scanner := bufio.NewScanner(file)
	for scanner.Scan() {
		line := strings.TrimSpace(scanner.Text())
		if line == "" || strings.HasPrefix(line, "#") {
			continue
		}
		key, value, found := strings.Cut(line, "=")
		if !found {
			continue
		}
		key = strings.TrimSpace(key)
		value = strings.Trim(strings.TrimSpace(value), `"'`)
		if key == "" {
			continue
		}
		if _, exists := os.LookupEnv(key); !exists {
			_ = os.Setenv(key, value)
		}
	}
}

func envString(key, fallback string) string {
	if v := strings.TrimSpace(os.Getenv(key)); v != "" {
		return v
	}
	return fallback
}

func envInt(key string, fallback int64) int64 {
	v := strings.TrimSpace(os.Getenv(key))
	if v == "" {
		return fallback
	}
	n, err := strconv.ParseInt(v, 10, 64)
	if err != nil {
		log.Printf("[config] %s 取值非法，回退默认值 %d", key, fallback)
		return fallback
	}
	return n
}

func envBool(key string, fallback bool) bool {
	v := strings.TrimSpace(os.Getenv(key))
	if v == "" {
		return fallback
	}
	b, err := strconv.ParseBool(v)
	if err != nil {
		return fallback
	}
	return b
}

// envOptionalBool 解析可选布尔环境变量：留空或 "auto" 返回 nil；合法布尔值返回对应指针；
// 非法值记录提示并回退为 nil（自动判断）。
func envOptionalBool(key string) *bool {
	v := strings.TrimSpace(os.Getenv(key))
	if v == "" || strings.EqualFold(v, "auto") {
		return nil
	}
	b, err := strconv.ParseBool(v)
	if err != nil {
		log.Printf("[config] %s 取值非法，回退为 auto", key)
		return nil
	}
	return &b
}

func envList(key string, fallback []string) []string {
	v := strings.TrimSpace(os.Getenv(key))
	if v == "" {
		return fallback
	}
	if v == "*" {
		return []string{"*"}
	}
	parts := strings.Split(v, ",")
	out := make([]string, 0, len(parts))
	for _, p := range parts {
		if trimmed := strings.TrimSpace(p); trimmed != "" {
			out = append(out, trimmed)
		}
	}
	if len(out) == 0 {
		return fallback
	}
	return out
}

func randomSecret() string {
	buf := make([]byte, 32)
	if _, err := rand.Read(buf); err != nil {
		return "betterhrbust-development-secret"
	}
	return hex.EncodeToString(buf)
}
