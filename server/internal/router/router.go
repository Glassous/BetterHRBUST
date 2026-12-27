// Package router 负责路由注册与中间件装配。
package router

import (
	"bytes"
	"context"
	"encoding/json"
	"io"
	"log"
	"strings"
	"time"

	"github.com/gin-gonic/gin"

	"github.com/Glassous/BetterHRBUST/server/internal/atrustproxy"
	"github.com/Glassous/BetterHRBUST/server/internal/config"
	"github.com/Glassous/BetterHRBUST/server/internal/handler"
	"github.com/Glassous/BetterHRBUST/server/internal/middleware"
	"github.com/Glassous/BetterHRBUST/server/internal/repository"
	"github.com/Glassous/BetterHRBUST/server/internal/service"
)

// 限流档位：反馈提交按来源限制分钟级与天级频次；管理端登录按来源+用户名限制爆破。
var (
	// FeedbackRules 反馈提交限流：10 分钟内 5 条，24 小时内 30 条。
	FeedbackRules = []middleware.RateLimitRule{
		{Limit: 5, Window: 10 * time.Minute},
		{Limit: 30, Window: 24 * time.Hour},
	}
	// LoginRules 管理端登录限流：15 分钟内 10 次。
	LoginRules = []middleware.RateLimitRule{
		{Limit: 10, Window: 15 * time.Minute},
	}
	// ReleaseRules 版本信息中转公开查询限流：每分钟 120 次（客户端已有按天节流）。
	ReleaseRules = []middleware.RateLimitRule{
		{Limit: 120, Window: time.Minute},
	}
	// DownloadRules 下载跳转端点限流：面向校园网 NAT 大规模共享出口 IP 放宽上限，
	// 仅拦截单 IP 异常脚本狂刷。
	DownloadRules = []middleware.RateLimitRule{
		{Limit: 120, Window: 10 * time.Minute},
		{Limit: 1000, Window: 24 * time.Hour},
	}
	// ATrustAuthRules aTrust 认证接口（验证码、登录、短信收发与校验）限流：每分钟 30 次。
	ATrustAuthRules = []middleware.RateLimitRule{
		{Limit: 30, Window: time.Minute},
	}
)

// Deps 路由依赖集合。
type Deps struct {
	Config          config.Config
	Feedback        *service.FeedbackService
	Admins          *service.AdminService
	OAuthSettings   *service.OAuthSettingsService
	Release         *service.ReleaseService
	AdminRepo       *repository.AdminRepository
	Limiter         *middleware.RateLimiter
	LoginLimiter    *middleware.RateLimiter
	ReleaseLimiter  *middleware.RateLimiter
	DownloadLimiter *middleware.RateLimiter
	// HealthCheck 探活依赖，为空时 /api/healthz 仅返回进程存活。
	HealthCheck func(ctx context.Context) error
}

// New 构建 Gin 引擎。
func New(deps Deps) *gin.Engine {
	gin.SetMode(gin.ReleaseMode)

	engine := gin.New()

	// 反向代理头仅在显式配置 TRUSTED_PROXIES 时可信，
	// 否则直接使用连接来源地址，避免客户端伪造 X-Forwarded-For 绕过限流。
	if len(deps.Config.TrustedProxies) == 0 {
		_ = engine.SetTrustedProxies(nil)
	} else if err := engine.SetTrustedProxies(deps.Config.TrustedProxies); err != nil {
		log.Printf("[router] TRUSTED_PROXIES 配置无效，已回退为不信任任何代理: %v", err)
		_ = engine.SetTrustedProxies(nil)
	}

	engine.Use(middleware.Recovery())
	engine.Use(middleware.PrivacyLogger())
	if deps.Config.ATrustProxyEnabled {
		// 仅在启用 aTrust 代理时对 /academic 与 /homepage 放开 32KB 全局限制，由代理层执行 12MB 上限与 413。
		engine.Use(middleware.BodyLimitWithBypass(middleware.MaxRequestBodyBytes, "/academic", "/homepage"))
	} else {
		engine.Use(middleware.BodyLimit(middleware.MaxRequestBodyBytes))
	}
	engine.Use(middleware.CORS(deps.Config.CORSOrigins))

	publicHandler := handler.NewPublicHandler(deps.Feedback, deps.HealthCheck)
	authHandler := handler.NewAdminAuthHandler(deps.Admins)
	userHandler := handler.NewAdminUserHandler(deps.Admins)
	feedbackHandler := handler.NewAdminFeedbackHandler(deps.Feedback)
	var oauthHandler *handler.OAuthSettingsHandler
	if deps.OAuthSettings != nil {
		oauthHandler = handler.NewOAuthSettingsHandler(deps.OAuthSettings)
	}

	api := engine.Group("/api")

	// ---------------- 公开接口 ----------------
	api.GET("/healthz", publicHandler.Health)
	api.POST("/feedback",
		deps.Limiter.Middleware("feedback", nil),
		publicHandler.SubmitFeedback,
	)
	if oauthHandler != nil {
		api.GET("/oauth/trusted-origins", oauthHandler.PublicListTrustedOrigins)
	}
	var releaseHandler *handler.ReleaseHandler
	if deps.Release != nil {
		releaseHandler = handler.NewReleaseHandler(deps.Release)
		releaseLimiter := deps.ReleaseLimiter
		if releaseLimiter == nil {
			releaseLimiter = middleware.NewRateLimiter(nil, deps.Config.JWTSecret)
		}
		downloadLimiter := deps.DownloadLimiter
		if downloadLimiter == nil {
			if releaseLimiter.Enabled() {
				downloadLimiter = releaseLimiter.WithRules(DownloadRules...)
			} else {
				downloadLimiter = middleware.NewRateLimiter(nil, deps.Config.JWTSecret)
			}
		}
		api.GET("/release/latest", releaseLimiter.Middleware("release-latest", nil), releaseHandler.Latest)
		api.GET("/release/download/:tag/:name", downloadLimiter.Middleware("release-download", nil), releaseHandler.DownloadRedirect)
		api.HEAD("/release/download/:tag/:name", downloadLimiter.Middleware("release-download", nil), releaseHandler.DownloadRedirect)
		api.POST("/hooks/github-release", middleware.BodyLimit(handler.WebhookMaxBodyBytes), releaseHandler.GitHubWebhook)
	}

	// ---------------- 管理端接口 ----------------
	adminGroup := api.Group("/admin")
	adminGroup.POST("/auth/login",
		deps.LoginLimiter.Middleware("login", loginUsernameKey),
		authHandler.Login,
	)

	authorized := adminGroup.Group("")
	authorized.Use(middleware.RequireAuth(deps.Config.JWTSecret, deps.AdminRepo))
	authorized.GET("/auth/me", authHandler.Me)
	authorized.POST("/auth/change-password", authHandler.ChangePassword)

	authorized.GET("/feedback", feedbackHandler.List)
	authorized.GET("/feedback/:id", feedbackHandler.Detail)
	authorized.PATCH("/feedback/:id/read", feedbackHandler.SetRead)
	authorized.POST("/feedback/:id/reply", feedbackHandler.Reply)
	authorized.DELETE("/feedback/:id", feedbackHandler.Delete)
	// 快捷回复文案独立成枝，避免与 /feedback/:id 在同一层级产生路由冲突
	authorized.GET("/reply-templates", feedbackHandler.ReplyTemplates)
	if oauthHandler != nil {
		authorized.GET("/oauth/trusted-origins", oauthHandler.AdminGetTrustedOrigins)
		authorized.PUT("/oauth/trusted-origins", oauthHandler.AdminUpdateTrustedOrigins)
	}
	if releaseHandler != nil {
		authorized.GET("/release-sync", releaseHandler.AdminStatus)
		authorized.GET("/release-sync/stats", releaseHandler.AdminDownloadStats)
		authorized.POST("/release-sync/sync", releaseHandler.AdminSync)
	}

	superOnly := authorized.Group("")
	superOnly.Use(middleware.RequireSuper())
	superOnly.GET("/users", userHandler.List)
	superOnly.POST("/users", userHandler.Create)
	superOnly.PATCH("/users/:id/status", userHandler.SetStatus)

	// 可选：自托管 Web 部署启用 ATRUST_PROXY_ENABLED=true 时，提供按浏览器隔离的 aTrust WebProxy 中继
	if deps.Config.ATrustProxyEnabled {
		var atrustRateLimit gin.HandlerFunc
		if deps.Limiter != nil && deps.Limiter.Enabled() {
			atrustRateLimit = deps.Limiter.WithRules(ATrustAuthRules...).Middleware("atrust-auth", nil)
		}
		atrustproxy.New(atrustproxy.Config{
			SecureCookie:        deps.Config.ATrustProxySecureCookie,
			TrustProxyHeaders:   len(deps.Config.TrustedProxies) > 0,
			RateLimitMiddleware: atrustRateLimit,
		}).RegisterRoutes(engine)
	}

	return engine
}

// loginUsernameKey 从登录请求体中提取用户名用于限流键。
// 读取后立即回填请求体，保证后续绑定不受影响；请求体已由 BodyLimit 限制大小。
func loginUsernameKey(c *gin.Context) string {
	if c.Request.Body == nil {
		return ""
	}
	body, err := io.ReadAll(c.Request.Body)
	if err != nil {
		return ""
	}
	c.Request.Body = io.NopCloser(bytes.NewReader(body))

	var payload struct {
		Username string `json:"username"`
	}
	if err := json.Unmarshal(body, &payload); err != nil {
		return ""
	}
	return strings.ToLower(strings.TrimSpace(payload.Username))
}
