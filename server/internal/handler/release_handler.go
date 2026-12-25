package handler

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"io"
	"log"
	"net/http"

	"github.com/gin-gonic/gin"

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
		response.Fail(c, http.StatusNotFound, response.CodeNotFound, "暂未同步到可用版本信息")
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
	body, err := io.ReadAll(c.Request.Body)
	if err != nil {
		response.Fail(c, http.StatusRequestEntityTooLarge, response.CodeInvalidParam, "请求体过大")
		return
	}

	if err := h.svc.VerifyWebhookSignature(body, c.GetHeader("X-Hub-Signature-256")); err != nil {
		if errors.Is(err, service.ErrWebhookSecretMissing) {
			response.Fail(c, http.StatusServiceUnavailable, response.CodeInternal, "服务端未配置 GITHUB_WEBHOOK_SECRET")
		} else {
			response.Fail(c, http.StatusUnauthorized, response.CodeUnauthorized, "Webhook 签名校验失败")
		}
		return
	}

	event := c.GetHeader("X-GitHub-Event")
	if err := h.svc.HandleWebhook(c.Request.Context(), event, body); err != nil {
		if errors.Is(err, service.ErrRepoMismatch) {
			response.Fail(c, http.StatusForbidden, response.CodeForbidden, "仅接受本仓库的事件")
			return
		}
		log.Printf("[release] 处理 webhook 失败: %v", err)
		response.Fail(c, http.StatusInternalServerError, response.CodeInternal, "处理事件失败")
		return
	}

	response.OK(c, gin.H{"received": true})
}

// MirroredCallback POST /api/hooks/release-mirrored
// 供 GitHub Actions 直传 COS 完成后回调：沿用 GITHUB_WEBHOOK_SECRET 进行 HMAC-SHA256 校验，
// 服务端仅做轻量 HEAD 核对（Size + x-cos-meta-sha256），通过后直接标记 ready。
func (h *ReleaseHandler) MirroredCallback(c *gin.Context) {
	body, err := io.ReadAll(io.LimitReader(c.Request.Body, 64*1024))
	if err != nil {
		response.Fail(c, http.StatusRequestEntityTooLarge, response.CodeInvalidParam, "请求体过大")
		return
	}
	if err := h.svc.VerifyWebhookSignature(body, c.GetHeader("X-Hub-Signature-256")); err != nil {
		if errors.Is(err, service.ErrWebhookSecretMissing) {
			response.Fail(c, http.StatusServiceUnavailable, response.CodeInternal, "服务端未配置 GITHUB_WEBHOOK_SECRET")
		} else {
			response.Fail(c, http.StatusUnauthorized, response.CodeUnauthorized, "回调签名校验失败")
		}
		return
	}

	var cb service.MirroredAssetCallback
	if err := json.Unmarshal(body, &cb); err != nil {
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, "请求 JSON 无效")
		return
	}
	if err := h.svc.HandleMirroredCallback(c.Request.Context(), cb); err != nil {
		if errors.Is(err, service.ErrNoRelease) {
			response.Fail(c, http.StatusNotFound, response.CodeNotFound, "未找到对应 Release")
			return
		}
		log.Printf("[release] 处理 mirrored 回调失败: %v", err)
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, err.Error())
		return
	}
	response.OK(c, gin.H{"mirrored": true})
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
