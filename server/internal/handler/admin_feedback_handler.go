package handler

import (
	"errors"
	"log"
	"net/http"
	"strconv"
	"strings"

	"github.com/gin-gonic/gin"

	"github.com/Glassous/BetterHRBUST/server/internal/i18n"
	"github.com/Glassous/BetterHRBUST/server/internal/middleware"
	"github.com/Glassous/BetterHRBUST/server/internal/model"
	"github.com/Glassous/BetterHRBUST/server/internal/pkg/response"
	"github.com/Glassous/BetterHRBUST/server/internal/repository"
	"github.com/Glassous/BetterHRBUST/server/internal/service"
)

const (
	defaultPageSize = 20
	maxPageSize     = 100
)

// AdminFeedbackHandler 处理反馈的阅读、标记与删除。
type AdminFeedbackHandler struct {
	feedback *service.FeedbackService
}

// NewAdminFeedbackHandler 构造反馈管理处理器。
func NewAdminFeedbackHandler(feedback *service.FeedbackService) *AdminFeedbackHandler {
	return &AdminFeedbackHandler{feedback: feedback}
}

// List GET /api/admin/feedback?keyword=&state=&page=&pageSize=
func (h *AdminFeedbackHandler) List(c *gin.Context) {
	page := parsePositiveInt(c.Query("page"), 1)
	pageSize := parsePositiveInt(c.Query("pageSize"), defaultPageSize)
	if pageSize > maxPageSize {
		pageSize = maxPageSize
	}

	filter := repository.FeedbackFilter{
		Keyword:   c.Query("keyword"),
		ReadState: strings.TrimSpace(c.Query("state")),
		Limit:     int64(pageSize),
		Offset:    int64((page - 1) * pageSize),
	}

	locale := i18n.FromContext(c)
	items, total, err := h.feedback.List(c.Request.Context(), filter)
	if err != nil {
		response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(locale, "feedback.list_failed"))
		return
	}

	unread, err := h.feedback.UnreadCount(c.Request.Context())
	if err != nil {
		response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(locale, "feedback.unread_count_failed"))
		return
	}

	response.OK(c, gin.H{
		"items":    items,
		"total":    total,
		"page":     page,
		"pageSize": pageSize,
		"unread":   unread,
	})
}

// Detail GET /api/admin/feedback/:id
func (h *AdminFeedbackHandler) Detail(c *gin.Context) {
	item, err := h.feedback.Get(c.Request.Context(), c.Param("id"))
	if err != nil {
		response.Fail(c, http.StatusNotFound, response.CodeNotFound, i18n.T(i18n.FromContext(c), "feedback.not_found"))
		return
	}
	response.OK(c, gin.H{"item": item})
}

type readRequest struct {
	IsRead bool `json:"isRead"`
}

// SetRead PATCH /api/admin/feedback/:id/read
func (h *AdminFeedbackHandler) SetRead(c *gin.Context) {
	locale := i18n.FromContext(c)
	var req readRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "common.invalid_params"))
		return
	}
	item, err := h.feedback.SetRead(c.Request.Context(), c.Param("id"), req.IsRead)
	if err != nil {
		response.Fail(c, http.StatusNotFound, response.CodeNotFound, i18n.T(locale, "feedback.not_found"))
		return
	}
	response.OK(c, gin.H{"item": item})
}

type replyRequest struct {
	// To 可留空：留空时由服务端从反馈的联系方式中提取收件邮箱
	To      string `json:"to"`
	Subject string `json:"subject"`
	Body    string `json:"body"`
}

// Reply POST /api/admin/feedback/:id/reply —— 通过 SMTP 回复反馈留下或提取到的邮箱
func (h *AdminFeedbackHandler) Reply(c *gin.Context) {
	locale := i18n.FromContext(c)
	admin, ok := middleware.CurrentAdmin(c)
	if !ok {
		response.Fail(c, http.StatusUnauthorized, response.CodeUnauthorized, i18n.T(locale, "auth.login_required"))
		return
	}

	var req replyRequest
	if err := c.ShouldBindJSON(&req); err != nil {
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "common.invalid_params"))
		return
	}

	item, err := h.feedback.Reply(c.Request.Context(), c.Param("id"), service.ReplyInput{
		To:      req.To,
		Subject: req.Subject,
		Body:    req.Body,
	}, admin)
	if err != nil {
		respondReplyError(c, err)
		return
	}

	// 日志只记录反馈 ID 与管理员，不打印收件邮箱与正文，避免邮件内容进入服务端日志。
	log.Printf("[feedback] 管理员 %s 已回复反馈 %s", admin.Username, c.Param("id"))
	response.OK(c, gin.H{"item": item, "message": i18n.T(locale, "feedback.reply_sent")})
}

// ReplyTemplates GET /api/admin/reply-templates —— 下发快捷回复文案、发信能力与发件人前缀
func (h *AdminFeedbackHandler) ReplyTemplates(c *gin.Context) {
	response.OK(c, gin.H{
		"templates":   h.feedback.ReplyTemplates(),
		"mailEnabled": h.feedback.MailEnabled(),
		"fromName":    h.feedback.SenderName(),
	})
}

// respondReplyError 把回复链路的业务错误映射为响应码与面向管理员的提示。
func respondReplyError(c *gin.Context, err error) {
	locale := i18n.FromContext(c)
	switch {
	case errors.Is(err, repository.ErrNotFound):
		response.Fail(c, http.StatusNotFound, response.CodeNotFound, i18n.T(locale, "feedback.not_found"))
	case errors.Is(err, service.ErrNoReplyTarget):
		response.Fail(c, http.StatusBadRequest, response.CodeNoReplyTarget, i18n.T(locale, "feedback.no_reply_target"))
	case errors.Is(err, service.ErrInvalidReplyTarget):
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidReplyTarget, i18n.T(locale, "feedback.invalid_reply_target"))
	case errors.Is(err, service.ErrMailNotConfigured):
		response.Fail(c, http.StatusServiceUnavailable, response.CodeMailNotConfigured, i18n.T(locale, "feedback.mail_not_configured"))
	case errors.Is(err, service.ErrSubjectRequired):
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "feedback.subject_required"))
	case errors.Is(err, service.ErrSubjectTooLong):
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "feedback.subject_too_long"))
	case errors.Is(err, service.ErrReplyBodyTooShort):
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "feedback.reply_body_required"))
	case errors.Is(err, service.ErrReplyBodyTooLong):
		response.Fail(c, http.StatusBadRequest, response.CodeInvalidParam, i18n.T(locale, "feedback.reply_body_too_long"))
	case errors.Is(err, service.ErrReplySendFailed):
		response.Fail(c, http.StatusBadGateway, response.CodeMailSendFailed, i18n.T(locale, "feedback.reply_send_failed", err.Error()))
	default:
		response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(locale, "feedback.reply_failed"))
	}
}

// Delete DELETE /api/admin/feedback/:id —— 仅超级管理员
func (h *AdminFeedbackHandler) Delete(c *gin.Context) {
	locale := i18n.FromContext(c)
	admin, ok := middleware.CurrentAdmin(c)
	if !ok {
		response.Fail(c, http.StatusUnauthorized, response.CodeUnauthorized, i18n.T(locale, "auth.login_required"))
		return
	}
	if admin.Role != model.RoleSuper {
		response.Fail(c, http.StatusForbidden, response.CodeForbidden, i18n.T(locale, "feedback.delete_super_only"))
		return
	}

	if err := h.feedback.Delete(c.Request.Context(), c.Param("id")); err != nil {
		if errors.Is(err, repository.ErrNotFound) {
			response.Fail(c, http.StatusNotFound, response.CodeNotFound, i18n.T(locale, "feedback.not_found"))
			return
		}
		response.Fail(c, http.StatusInternalServerError, response.CodeInternal, i18n.T(locale, "feedback.delete_failed"))
		return
	}
	response.OK(c, gin.H{"deleted": true})
}

func parsePositiveInt(raw string, fallback int) int {
	value, err := strconv.Atoi(strings.TrimSpace(raw))
	if err != nil || value < 1 {
		return fallback
	}
	return value
}
