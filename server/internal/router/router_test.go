package router_test

import (
	"bytes"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/Glassous/BetterHRBUST/server/internal/config"
	"github.com/Glassous/BetterHRBUST/server/internal/middleware"
	"github.com/Glassous/BetterHRBUST/server/internal/router"
	"github.com/Glassous/BetterHRBUST/server/internal/service"
)

// 路由注册阶段若出现静态路径与通配路径冲突，Gin 会直接 panic；
// 这里用最小依赖装配一次引擎，确保新增的回复相关路由不会破坏路由树。
func TestNewRegistersReplyRoutes(t *testing.T) {
	const secret = "test-secret"
	deps := router.Deps{
		Config:       config.Config{JWTSecret: secret},
		Feedback:     service.NewFeedbackService(nil, nil, nil, ""),
		Limiter:      middleware.NewRateLimiter(nil, secret, router.FeedbackRules...),
		LoginLimiter: middleware.NewRateLimiter(nil, secret, router.LoginRules...),
	}

	engine := router.New(deps)

	registered := make(map[string]bool)
	for _, route := range engine.Routes() {
		registered[route.Method+" "+route.Path] = true
	}

	want := []string{
		"POST /api/admin/feedback/:id/reply",
		"GET /api/admin/reply-templates",
		"PATCH /api/admin/feedback/:id/read",
	}
	for _, route := range want {
		if !registered[route] {
			t.Fatalf("路由未注册: %s（已注册 %d 条）", route, len(registered))
		}
	}
}

func TestBodyLimitBypassBoundaries(t *testing.T) {
	const secret = "test-secret"
	big := bytes.Repeat([]byte("x"), int(middleware.MaxRequestBodyBytes)+1024)

	// 启用 aTrust 代理时，/academic/ 与 /homepage/ 不应被 32KB 限额拦截，但 /academic-foo 仍受限
	enabledEngine := router.New(router.Deps{
		Config:       config.Config{JWTSecret: secret, ATrustProxyEnabled: true},
		Feedback:     service.NewFeedbackService(nil, nil, nil, ""),
		Limiter:      middleware.NewRateLimiter(nil, secret, router.FeedbackRules...),
		LoginLimiter: middleware.NewRateLimiter(nil, secret, router.LoginRules...),
	})
	wAcad := httptest.NewRecorder()
	reqAcad := httptest.NewRequest(http.MethodPost, "/academic/test.do", bytes.NewReader(big))
	reqAcad.Header.Set("X-BetterHRBUST-Academic-Base", "http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/academic/")
	enabledEngine.ServeHTTP(wAcad, reqAcad)
	// 未登录 aTrust 返回 511；关键验证是未被全局 BodyLimit 拒绝（未返回 413）
	if wAcad.Code != http.StatusNetworkAuthenticationRequired {
		t.Fatalf("expected /academic/ with aTrust enabled to bypass 32KB limit (511), got %d", wAcad.Code)
	}

	// /api/feedback 仍受 32KB 限制
	wAPI := httptest.NewRecorder()
	reqAPI := httptest.NewRequest(http.MethodPost, "/api/feedback", bytes.NewReader(big))
	reqAPI.Header.Set("Content-Type", "application/json")
	enabledEngine.ServeHTTP(wAPI, reqAPI)
	if wAPI.Code == http.StatusOK {
		t.Fatalf("expected /api/feedback >32KB to be rejected")
	}
}
