package handler

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"io"
	"log"
	"net/http"
	"strconv"
	"strings"

	"github.com/gin-gonic/gin"

	"github.com/Glassous/BetterHRBUST/server/internal/i18n"
	"github.com/Glassous/BetterHRBUST/server/internal/pkg/response"
	"github.com/Glassous/BetterHRBUST/server/internal/service"
)

// WebhookMaxBodyBytes GitHub release webhook 含附件清单与 Markdown 说明，单独放宽到 2MB。
const WebhookMaxBodyBytes int64 = 2 * 1024 * 1024

// ReleaseHandler 提供版本信息中转、GitHub webhook 与 admin 版本同步管理接口。
type ReleaseHandler struct {
	svc *service.ReleaseService
}

// NewReleaseHandler 构造版本中转处理器。
func NewReleaseHandler(svc *service.ReleaseService) *ReleaseHandler {
	return &ReleaseHandler{svc: svc}
}

// Latest GET /api/release/latest
// 公开接口：不读取 Cookie、不收集学生信息，带 Cache-Control / ETag，失败时由服务层回退缓存并标 stale。
func (h *ReleaseHandler) Latest(c *gin.Context) {
	// 公开只读版本源（不读取 Cookie、无凭据），显式允许任意网站跨域读取，
	// 确保独立域名部署的 landing（如 https://betterhrbust.kamisato.top）无需改 CORS_ORIGINS 也能接入。
	c.Header("Access-Control-Allow-Origin", "*")
	c.Header("Vary", "Origin")

	doc, err := h.svc.PublicLatest(c.Request.Context())
	if err != nil {
		c.Header("Cache-Control", "no-store")
		response.Fail(c, http.StatusNotFound, response.CodeNotFound, i18n.T(i18n.FromContext(c), "release.not_available"))
		return
	}

	cacheControl := "public, max-age=60"
	if doc.Stale {
		cacheControl = "no-cache"
	}
	payload, _ := json.Marshal(response.Body{Code: response.CodeOK, Message: "ok", Data: doc})
	sum := sha256.Sum256(payload)
	etag := `"` + hex.EncodeToString(sum[:16]) + `"`

	c.Header("Cache-Control", cacheControl)
	c.Header("ETag", etag)
	if match := c.GetHeader("If-None-Match"); match != "" && (match == etag || match == "W/"+etag || containsETag(match, etag)) {
		c.Status(http.StatusNotModified)
		return
	}
	c.Data(http.StatusOK, "application/json; charset=utf-8", payload)
}

func containsETag(header, etag string) bool {
	for len(header) > 0 {
		part := header
		if idx := indexByte(header, ','); idx >= 0 {
			part = header[:idx]
			header = header[idx+1:]
		} else {
			header = ""
		}
		for len(part) > 0 && part[0] == ' ' {
			part = part[1:]
		}
		if part == etag || part == "W/"+etag {
			return true
		}
	}
	return false
}

func indexByte(s string, b byte) int {
	for i := 0; i < len(s); i++ {
		if s[i] == b {
			return i
		}
	}
	return -1
}

// GitHubWebhook POST /api/hooks/github-release
// 仅接受配置了 GITHUB_WEBHOOK_SECRET 且 HMAC 签名通过、repository.full_name 等于本仓库的事件。
func (h *ReleaseHandler) GitHubWebhook(c *gin.Context) {
	locale := i18n.FromContext(c)
	body, err := io.ReadAll(c.Request.Body)
	if err != nil {
		response.Fail(c, http.StatusRequestEntityTooLarge, response.CodeInvalidParam, i18n.T(locale, "release.body_too_large"))
		return
	}

	if err := h.svc.VerifyWebhookSignature(body, c.GetHeader("X-Hub-Signature-256")); err != nil {
		if errors.Is(err, service.ErrWebhookSecretMissing) {
			response.Fail(c, http.StatusServiceUnavailable, response.CodeInternal, i18n.T(locale, "release.webhook_secret_missing"))
		} else {
			response.Fail(c, http.StatusUnauthorized, response.CodeUnauthorized, i18n.T(locale, "release.webhook_signature_invalid"))
		}
		return
	}

	event := c.GetHeader("X-GitHub-Event")
	if err := h.svc.HandleWebhook(c.Request.Context(), event, body); err != nil {
		if errors.Is(err, service.ErrRepoMismatch) {
			response.Fail(c, http.StatusForbidden, response.CodeForbidden, i18n.T(locale, "release.repo_mismatch"))
			return
		}
		log.Printf("[release] 处理 webhook 失败: %v", err)
		response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(locale, "release.webhook_handle_failed"))
		return
	}

	response.OK(c, gin.H{"received": true})
}

// DownloadRedirect GET|HEAD /api/release/download/:tag/:name
// 公开跳转统计端点：零文件带宽开销，仅在首次 GET（忽略 HEAD 与续传分片 Range）时原子累加持久计数，
// 随后 302 跳转到最优直链（COS 优先，GitHub 兜底）。
func (h *ReleaseHandler) DownloadRedirect(c *gin.Context) {
	c.Header("Access-Control-Allow-Origin", "*")
	c.Header("Cache-Control", "no-store")

	tag := c.Param("tag")
	name := c.Param("name")
	count := shouldCountDownload(c.Request.Method, c.GetHeader("Range"))

	target, err := h.svc.ResolveDownloadRedirect(c.Request.Context(), tag, name, count)
	if err != nil {
		locale := i18n.FromContext(c)
		if errors.Is(err, service.ErrNoRelease) || errors.Is(err, service.ErrAssetNotFound) {
			response.Fail(c, http.StatusNotFound, response.CodeNotFound, i18n.T(locale, "release.asset_not_found"))
			return
		}
		log.Printf("[release] 解析下载跳转失败: %v", err)
		response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(locale, "release.download_url_failed"))
		return
	}
	c.Redirect(http.StatusFound, target)
}

func shouldCountDownload(method, rangeHeader string) bool {
	if method != http.MethodGet {
		return false
	}
	r := strings.ToLower(strings.TrimSpace(rangeHeader))
	if r == "" {
		return true
	}
	spec, ok := strings.CutPrefix(r, "bytes=")
	if !ok {
		return true
	}
	// 仅统计从 byte 0 开始且非极小探针的请求，避免多线程下载/断点续传重复计数。
	firstRange := strings.TrimSpace(strings.Split(spec, ",")[0])
	startStr, endStr, found := strings.Cut(firstRange, "-")
	if !found || strings.TrimSpace(startStr) != "0" {
		return false
	}
	endStr = strings.TrimSpace(endStr)
	if endStr == "" {
		return true
	}
	end, err := strconv.ParseInt(endStr, 10, 64)
	if err != nil {
		return false
	}
	return end > 1024
}

// AdminDownloadStats GET /api/admin/release-sync/stats —— 返回持久下载统计汇总
func (h *ReleaseHandler) AdminDownloadStats(c *gin.Context) {
	stats, err := h.svc.DownloadStats(c.Request.Context())
	if err != nil {
		log.Printf("[release] 查询下载统计失败: %v", err)
		response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(i18n.FromContext(c), "release.stats_failed"))
		return
	}
	response.OK(c, stats)
}

// AdminStatus GET /api/admin/release-sync
func (h *ReleaseHandler) AdminStatus(c *gin.Context) {
	response.OK(c, h.svc.Status(c.Request.Context()))
}

type releaseSyncRequest struct {
	Force bool `json:"force"`
}

// AdminSync POST /api/admin/release-sync/sync —— 手动立即检查 / 重新同步
func (h *ReleaseHandler) AdminSync(c *gin.Context) {
	var req releaseSyncRequest
	if c.Request.Body != nil {
		body, _ := io.ReadAll(io.LimitReader(c.Request.Body, 4096))
		if len(body) > 0 {
			_ = json.Unmarshal(body, &req)
		}
	}
	started := h.svc.TriggerSync(service.TriggerManual, req.Force)
	response.OK(c, gin.H{"started": started})
}
