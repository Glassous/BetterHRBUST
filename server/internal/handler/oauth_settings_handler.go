package handler

import (
	"errors"
	"log"
	"net/http"

	"github.com/gin-gonic/gin"

	"github.com/Glassous/BetterHRBUST/server/internal/i18n"
	"github.com/Glassous/BetterHRBUST/server/internal/pkg/response"
	"github.com/Glassous/BetterHRBUST/server/internal/service"
)

// OAuthSettingsHandler 提供公开读取与管理端维护 OAuth 可信来源域名的接口。
type OAuthSettingsHandler struct {
	svc *service.OAuthSettingsService
}

// NewOAuthSettingsHandler 构造处理器。
func NewOAuthSettingsHandler(svc *service.OAuthSettingsService) *OAuthSettingsHandler {
	return &OAuthSettingsHandler{svc: svc}
}

// PublicListTrustedOrigins GET /api/oauth/trusted-origins
func (h *OAuthSettingsHandler) PublicListTrustedOrigins(c *gin.Context) {
	origins, err := h.svc.GetTrustedOrigins(c.Request.Context())
	if err != nil {
		log.Printf("[oauth] 读取可信来源失败: %v", err)
		response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(i18n.FromContext(c), "oauth.read_origins_failed"))
		return
	}
	response.OK(c, gin.H{"origins": origins})
}

// AdminGetTrustedOrigins GET /api/admin/oauth/trusted-origins
func (h *OAuthSettingsHandler) AdminGetTrustedOrigins(c *gin.Context) {
	h.PublicListTrustedOrigins(c)
}

type updateTrustedOriginsReq struct {
	Origins []string `json:"origins"`
}

// AdminUpdateTrustedOrigins PUT /api/admin/oauth/trusted-origins
func (h *OAuthSettingsHandler) AdminUpdateTrustedOrigins(c *gin.Context) {
	locale := i18n.FromContext(c)
	var req updateTrustedOriginsReq
	if err := c.ShouldBindJSON(&req); err != nil {
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "common.invalid_request_format"))
		return
	}
	origins, err := h.svc.UpdateTrustedOrigins(c.Request.Context(), req.Origins)
	if err != nil {
		if errors.Is(err, service.ErrInvalidTrustedOrigin) {
			response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, err.Error())
			return
		}
		log.Printf("[oauth] 更新可信来源失败: %v", err)
		response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(locale, "oauth.save_origins_failed"))
		return
	}
	response.OK(c, gin.H{"origins": origins})
}
