package handler

import (
	"errors"
	"net/http"
	"strings"

	"github.com/gin-gonic/gin"

	"github.com/Glassous/BetterHRBUST/server/internal/i18n"
	"github.com/Glassous/BetterHRBUST/server/internal/middleware"
	"github.com/Glassous/BetterHRBUST/server/internal/pkg/response"
	"github.com/Glassous/BetterHRBUST/server/internal/service"
)

// AdminAuthHandler 处理管理端登录与口令相关接口。
type AdminAuthHandler struct {
	admins *service.AdminService
}

// NewAdminAuthHandler 构造鉴权处理器。
func NewAdminAuthHandler(admins *service.AdminService) *AdminAuthHandler {
	return &AdminAuthHandler{admins: admins}
}

type loginRequest struct {
	Username string `json:"username"`
	Password string `json:"password"`
}

// Login POST /api/admin/auth/login
func (h *AdminAuthHandler) Login(c *gin.Context) {
	locale := i18n.FromContext(c)
	var req loginRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "auth.credentials_required"))
		return
	}
	req.Username = strings.TrimSpace(req.Username)
	if req.Username == "" || req.Password == "" {
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "auth.credentials_required"))
		return
	}

	result, err := h.admins.Login(c.Request.Context(), req.Username, req.Password)
	if err != nil {
		switch {
		case errors.Is(err, service.ErrAccountSuspended):
			response.Fail(c, http.StatusForbidden, response.CodeAccountSuspended, i18n.T(locale, "auth.this_account_suspended"))
		case errors.Is(err, service.ErrInvalidCredentials):
			response.Fail(c, http.StatusUnauthorized, response.CodeInvalidCredential, i18n.T(locale, "auth.invalid_credentials"))
		default:
			response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(locale, "auth.login_failed"))
		}
		return
	}

	response.OK(c, gin.H{
		"token": result.Token,
		"user":  result.Admin,
	})
}

// Me GET /api/admin/auth/me
func (h *AdminAuthHandler) Me(c *gin.Context) {
	admin, ok := middleware.CurrentAdmin(c)
	if !ok {
		response.Fail(c, http.StatusUnauthorized, response.CodeUnauthorized, i18n.T(i18n.FromContext(c), "auth.login_required"))
		return
	}
	response.OK(c, gin.H{"user": admin})
}

type changePasswordRequest struct {
	OldPassword string `json:"oldPassword"`
	NewPassword string `json:"newPassword"`
}

// ChangePassword POST /api/admin/auth/change-password
func (h *AdminAuthHandler) ChangePassword(c *gin.Context) {
	locale := i18n.FromContext(c)
	admin, ok := middleware.CurrentAdmin(c)
	if !ok {
		response.Fail(c, http.StatusUnauthorized, response.CodeUnauthorized, i18n.T(locale, "auth.login_required"))
		return
	}

	var req changePasswordRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "common.invalid_params"))
		return
	}

	updated, err := h.admins.ChangePassword(c.Request.Context(), admin.ID.Hex(), req.OldPassword, req.NewPassword)
	if err != nil {
		switch {
		case errors.Is(err, service.ErrOldPasswordWrong):
			response.Fail(c, http.StatusBadRequest, response.CodePasswordMismatch, i18n.T(locale, "auth.old_password_wrong"))
		case errors.Is(err, service.ErrSamePassword):
			response.Fail(c, http.StatusBadRequest, response.CodePasswordTooWeak, i18n.T(locale, "auth.same_password"))
		case errors.Is(err, service.ErrPasswordTooWeak):
			response.Fail(c, http.StatusBadRequest, response.CodePasswordTooWeak, i18n.T(locale, "auth.new_password_too_short"))
		default:
			response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(locale, "auth.change_password_failed"))
		}
		return
	}

	response.OK(c, gin.H{
		"user":    updated,
		"message": i18n.T(locale, "auth.password_updated"),
	})
}
