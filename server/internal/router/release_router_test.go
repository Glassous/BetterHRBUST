package router_test

import (
	"bytes"
	"context"
	"crypto/hmac"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/server/internal/config"
	"github.com/Glassous/BetterHRBUST/server/internal/middleware"
	"github.com/Glassous/BetterHRBUST/server/internal/model"
	"github.com/Glassous/BetterHRBUST/server/internal/repository"
	"github.com/Glassous/BetterHRBUST/server/internal/router"
	"github.com/Glassous/BetterHRBUST/server/internal/service"
)

type memStoreForRouter struct {
	mu       sync.Mutex
	releases map[string]*model.Release
	dlStats  map[string]model.ReleaseDownloadStat
	state    model.ReleaseSyncState
}

func (m *memStoreForRouter) UpsertRelease(_ context.Context, doc *model.Release) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	cp := *doc
	cp.Assets = append([]model.ReleaseAsset(nil), doc.Assets...)
	m.releases[doc.ID] = &cp
	return nil
}

func (m *memStoreForRouter) GetRelease(_ context.Context, tag string) (*model.Release, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	doc, ok := m.releases[tag]
	if !ok {
		return nil, repository.ErrNotFound
	}
	cp := *doc
	cp.Assets = append([]model.ReleaseAsset(nil), doc.Assets...)
	return &cp, nil
}

func (m *memStoreForRouter) ListReleasesByPublishedDesc(_ context.Context, limit int64) ([]model.Release, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	out := make([]model.Release, 0, len(m.releases))
	for _, d := range m.releases {
		out = append(out, *d)
	}
	if limit > 0 && int64(len(out)) > limit {
		out = out[:limit]
	}
	return out, nil
}

func (m *memStoreForRouter) DeleteRelease(_ context.Context, tag string) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	delete(m.releases, tag)
	return nil
}

func (m *memStoreForRouter) GetSyncState(_ context.Context) (*model.ReleaseSyncState, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	cp := m.state
	return &cp, nil
}

func (m *memStoreForRouter) SaveSyncState(_ context.Context, doc *model.ReleaseSyncState) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	m.state = *doc
	return nil
}

func (m *memStoreForRouter) IncrementDownload(_ context.Context, tag, assetName, platform string, now time.Time) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	if m.dlStats == nil {
		m.dlStats = map[string]model.ReleaseDownloadStat{}
	}
	id := tag + "\x00" + assetName
	row := m.dlStats[id]
	row.ID = id
	row.TagName = tag
	row.AssetName = assetName
	row.Platform = platform
	row.Count++
	row.LastDownloadedAt = now
	row.UpdatedAt = now
	m.dlStats[id] = row
	return nil
}

func (m *memStoreForRouter) ListDownloadStats(_ context.Context) ([]model.ReleaseDownloadStat, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	out := make([]model.ReleaseDownloadStat, 0, len(m.dlStats))
	for _, row := range m.dlStats {
		out = append(out, row)
	}
	return out, nil
}

func TestReleaseRoutesSecurityAndCaching(t *testing.T) {
	const whSecret = "router-webhook-secret-xyz"
	const cosSecret = "router-cos-secret-xyz"
	svc := service.NewReleaseService(service.ReleaseServiceConfig{
		Repo:          "Glassous/BetterHRBUST",
		WebhookSecret: whSecret,
	}, &memStoreForRouter{releases: map[string]*model.Release{}, dlStats: map[string]model.ReleaseDownloadStat{}}, nil)

	engine := router.New(router.Deps{
		Config:       config.Config{JWTSecret: "jwt-secret-for-test"},
		Feedback:     service.NewFeedbackService(nil, nil, nil, ""),
		Release:      svc,
		Limiter:      middleware.NewRateLimiter(nil, "jwt-secret-for-test"),
		LoginLimiter: middleware.NewRateLimiter(nil, "jwt-secret-for-test"),
	})

	// 1. 超大合法 webhook（>32KB 普通请求上限）且签名正确 -> 200；带大量填充 notes
	longNotes := strings.Repeat("更新说明内容", 5000)
	payload := map[string]any{
		"action":     "published",
		"repository": map[string]any{"full_name": "Glassous/BetterHRBUST"},
		"release": map[string]any{
			"tag_name":     "v2.5.0",
			"name":         "BetterHRBUST v2.5.0",
			"body":         longNotes,
			"html_url":     "https://github.com/Glassous/BetterHRBUST/releases/tag/v2.5.0",
			"published_at": "2026-12-24T08:00:00Z",
			"assets": []map[string]any{{
				"name": "BetterHRBUST-2.5.0-android.apk", "size": 100,
				"browser_download_url": "https://github.com/Glassous/BetterHRBUST/releases/download/v2.5.0/BetterHRBUST-2.5.0-android.apk",
			}},
		},
	}
	body, _ := json.Marshal(payload)
	if len(body) <= 32*1024 {
		t.Fatalf("测试体需超过 32KB，实际 %d", len(body))
	}
	mac := hmac.New(sha256.New, []byte(whSecret))
	mac.Write(body)
	sig := "sha256=" + hex.EncodeToString(mac.Sum(nil))

	doWebhook := func(sign string) int {
		req := httptest.NewRequest(http.MethodPost, "/api/hooks/github-release", bytes.NewReader(body))
		req.Header.Set("Content-Type", "application/json")
		req.Header.Set("X-GitHub-Event", "release")
		req.Header.Set("X-Hub-Signature-256", sign)
		w := httptest.NewRecorder()
		engine.ServeHTTP(w, req)
		return w.Code
	}

	if code := doWebhook("sha256=bad"); code != http.StatusUnauthorized {
		t.Fatalf("伪造签名应返回 401，实际 %d", code)
	}
	if code := doWebhook(sig); code != http.StatusOK {
		t.Fatalf("合法大体积 webhook 应返回 200，实际 %d", code)
	}

	// 他仓库事件即使签名正确也拒绝（403）
	payload["repository"] = map[string]any{"full_name": "other/repo"}
	otherBody, _ := json.Marshal(payload)
	otherMac := hmac.New(sha256.New, []byte(whSecret))
	otherMac.Write([]byte(otherBody))
	reqOther := httptest.NewRequest(http.MethodPost, "/api/hooks/github-release", bytes.NewReader(otherBody))
	reqOther.Header.Set("Content-Type", "application/json")
	reqOther.Header.Set("X-GitHub-Event", "release")
	reqOther.Header.Set("X-Hub-Signature-256", "sha256="+hex.EncodeToString(otherMac.Sum(nil)))
	wOther := httptest.NewRecorder()
	engine.ServeHTTP(wOther, reqOther)
	if wOther.Code != http.StatusForbidden {
		t.Fatalf("他仓库事件应返回 403，实际 %d", wOther.Code)
	}

	// 2. 公开版本中转接口 + ETag / 304 + 缓存头 + 跨域放行（landing 独立域名直连）
	reqPub := httptest.NewRequest(http.MethodGet, "/api/release/latest", nil)
	reqPub.Header.Set("Origin", "https://betterhrbust.kamisato.top")
	wPub := httptest.NewRecorder()
	engine.ServeHTTP(wPub, reqPub)
	if got := wPub.Header().Get("Access-Control-Allow-Origin"); got != "*" {
		t.Fatalf("公开版本接口应允许跨域读取（ACAO=*），实际 %q", got)
	}
	if wPub.Code != http.StatusOK {
		t.Fatalf("GET /api/release/latest 应返回 200，实际 %d body=%s", wPub.Code, wPub.Body.String())
	}
	if wPub.Header().Get("ETag") == "" || wPub.Header().Get("Cache-Control") == "" {
		t.Fatalf("缺少 ETag 或 Cache-Control 头: %v", wPub.Header())
	}
	var pubResp struct {
		Code int `json:"code"`
		Data struct {
			TagName string `json:"tagName"`
			Assets  []struct {
				DownloadURL string `json:"downloadUrl"`
				Mirrored    bool   `json:"mirrored"`
			} `json:"assets"`
		} `json:"data"`
	}
	if err := json.Unmarshal(wPub.Body.Bytes(), &pubResp); err != nil || pubResp.Code != 0 || pubResp.Data.TagName != "v2.5.0" {
		t.Fatalf("公开接口响应格式错误: %v %s", err, wPub.Body.String())
	}
	if pubResp.Data.Assets[0].Mirrored || !strings.HasPrefix(pubResp.Data.Assets[0].DownloadURL, "https://github.com/") {
		t.Fatal("未转存附件应对外提供 GitHub 兜底直链")
	}
	if strings.Contains(wPub.Body.String(), `"cosUrl"`) {
		t.Fatalf("公开接口响应不应包含 cosUrl 字段: %s", wPub.Body.String())
	}

	req304 := httptest.NewRequest(http.MethodGet, "/api/release/latest", nil)
	req304.Header.Set("If-None-Match", wPub.Header().Get("ETag"))
	w304 := httptest.NewRecorder()
	engine.ServeHTTP(w304, req304)
	if w304.Code != http.StatusNotModified {
		t.Fatalf("If-None-Match 命中应返回 304，实际 %d", w304.Code)
	}

	// 3. admin 状态接口未登录返回 401；伪造令牌同样返回 401
	for _, token := range []string{"", "Bearer invalid.token.value"} {
		reqAdmin := httptest.NewRequest(http.MethodGet, "/api/admin/release-sync", nil)
		if token != "" {
			reqAdmin.Header.Set("Authorization", token)
		}
		wAdmin := httptest.NewRecorder()
		engine.ServeHTTP(wAdmin, reqAdmin)
		if wAdmin.Code != http.StatusUnauthorized {
			t.Fatalf("未授权访问 admin 状态应返回 401，实际 %d", wAdmin.Code)
		}
	}

	// 4. 下载统计跳转端点：GET 计数，HEAD 与续传 Range 不计数，且 admin 统计接口需鉴权
	doDL := func(method, rangeHdr string) *httptest.ResponseRecorder {
		req := httptest.NewRequest(method, "/api/release/download/v2.5.0/BetterHRBUST-2.5.0-android.apk", nil)
		if rangeHdr != "" {
			req.Header.Set("Range", rangeHdr)
		}
		w := httptest.NewRecorder()
		engine.ServeHTTP(w, req)
		return w
	}
	w1 := doDL(http.MethodGet, "")
	if w1.Code != http.StatusFound || !strings.HasPrefix(w1.Header().Get("Location"), "https://github.com/") {
		t.Fatalf("GET 下载跳转应返回 302 指向 GitHub，实际 code=%d loc=%q", w1.Code, w1.Header().Get("Location"))
	}
	if w1.Header().Get("Cache-Control") != "no-store" {
		t.Fatalf("下载跳转应返回 Cache-Control: no-store，实际 %q", w1.Header().Get("Cache-Control"))
	}
	wHead := doDL(http.MethodHead, "")
	if wHead.Code != http.StatusFound {
		t.Fatalf("HEAD 下载跳转应返回 302，实际 %d", wHead.Code)
	}
	wPart := doDL(http.MethodGet, "bytes=2048-4095")
	if wPart.Code != http.StatusFound {
		t.Fatalf("分片 Range 下载跳转应返回 302，实际 %d", wPart.Code)
	}
	wZeroRange := doDL(http.MethodGet, "bytes=0-")
	if wZeroRange.Code != http.StatusFound {
		t.Fatalf("从 0 开始的 Range 下载跳转应返回 302，实际 %d", wZeroRange.Code)
	}
	stats, err := svc.DownloadStats(context.Background())
	if err != nil || stats.TotalDownloads != 2 {
		t.Fatalf("期望仅统计 2 次（忽略 HEAD 和续传分片），实际 %+v err=%v", stats, err)
	}
	reqStatsUnauth := httptest.NewRequest(http.MethodGet, "/api/admin/release-sync/stats", nil)
	wStatsUnauth := httptest.NewRecorder()
	engine.ServeHTTP(wStatsUnauth, reqStatsUnauth)
	if wStatsUnauth.Code != http.StatusUnauthorized {
		t.Fatalf("未授权访问 admin 统计应返回 401，实际 %d", wStatsUnauth.Code)
	}

	// 直接检查 Status 序列化不包含任何密钥
	rawStatus, _ := json.Marshal(svc.Status(context.Background()))
	if strings.Contains(string(rawStatus), whSecret) || strings.Contains(string(rawStatus), cosSecret) {
		t.Fatal("admin 状态响应泄露了密钥")
	}
}
