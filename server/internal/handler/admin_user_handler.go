package handler

import (
	"errors"
	"net/http"

	"github.com/gin-gonic/gin"

	"github.com/Glassous/BetterHRBUST/server/internal/i18n"
	"github.com/Glassous/BetterHRBUST/server/internal/middleware"
	"github.com/Glassous/BetterHRBUST/server/internal/pkg/response"
	"github.com/Glassous/BetterHRBUST/server/internal/service"
)

// AdminUserHandler 处理管理员账号管理接口（仅超级管理员可用）。
type AdminUserHandler struct {
	admins *service.AdminService
}

// NewAdminUserHandler 构造管理员账号处理器。
func NewAdminUserHandler(admins *service.AdminService) *AdminUserHandler {
	return &AdminUserHandler{admins: admins}
}

// List GET /api/admin/users
func (h *AdminUserHandler) List(c *gin.Context) {
	items, err := h.admins.List(c.Request.Context())
	if err != nil {
		response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(i18n.FromContext(c), "admin_user.list_failed"))
		return
	}
	response.OK(c, gin.H{"items": items, "total": len(items)})
}

// Create POST /api/admin/users
// 初始口令自动生成并仅在本次响应中返回一次，之后数据库中只保留哈希。
func (h *AdminUserHandler) Create(c *gin.Context) {
	locale := i18n.FromContext(c)
	actor, ok := middleware.CurrentAdmin(c)
	if !ok {
		response.Fail(c, http.StatusUnauthorized, response.CodeUnauthorized, i18n.T(locale, "auth.login_required"))
		return
	}

	var input service.CreateAdminInput
	if err := c.ShouldBindJSON(&input); err != nil {
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "common.invalid_params"))
		return
	}

	result, err := h.admins.CreateAdmin(c.Request.Context(), actor, input)
	if err != nil {
		switch {
		case errors.Is(err, service.ErrInvalidUsername):
			response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "admin_user.invalid_username"))
		case errors.Is(err, service.ErrInvalidNickname):
			response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "admin_user.invalid_nickname"))
		case errors.Is(err, service.ErrPasswordTooWeak):
			response.Fail(c, http.StatusBadRequest, response.CodePasswordTooWeak, i18n.T(locale, "admin_user.initial_password_too_short"))
		case errors.Is(err, service.ErrUsernameTaken):
			response.Fail(c, http.StatusConflict, response.CodeUsernameTaken, i18n.T(locale, "admin_user.username_taken"))
		default:
			response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(locale, "admin_user.create_failed"))
		}
		return
	}

	response.OK(c, gin.H{
		"user":            result.Admin,
		"initialPassword": result.GeneratedPassword,
		"generated":       result.Generated,
	})
}

type statusRequest struct {
	Status string `json:"status"`
}

// SetStatus PATCH /api/admin/users/:id/status
func (h *AdminUserHandler) SetStatus(c *gin.Context) {
	locale := i18n.FromContext(c)
	actor, ok := middleware.CurrentAdmin(c)
	if !ok {
		response.Fail(c, http.StatusUnauthorized, response.CodeUnauthorized, i18n.T(locale, "auth.login_required"))
		return
	}

	var req statusRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "common.invalid_params"))
		return
	}

	updated, err := h.admins.SetStatus(c.Request.Context(), actor, c.Param("id"), req.Status)
	if err != nil {
		switch {
		case errors.Is(err, service.ErrCannotSuspendSelf):
			response.Fail(c, http.StatusBadRequest, response.CodeForbidden, i18n.T(locale, "admin_user.cannot_suspend_self"))
		case errors.Is(err, service.ErrSuperNotSuspendable):
			response.Fail(c, http.StatusBadRequest, response.CodeForbidden, i18n.T(locale, "admin_user.cannot_suspend_super"))
		case errors.Is(err, service.ErrNotFound):
			response.Fail(c, http.StatusNotFound, response.CodeNotFound, i18n.T(locale, "admin_user.not_found"))
		default:
			response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(locale, "admin_user.update_failed"))
		}
		return
	}

	response.OK(c, gin.H{"user": updated})
}
