// Package i18n provides lightweight multi-language support (zh-CN / en)
// for API response messages based on the HTTP Accept-Language header.
package i18n

import (
	"fmt"
	"sort"
	"strconv"
	"strings"

	"github.com/gin-gonic/gin"
)

const (
	// LocaleZH is the default Simplified Chinese locale.
	LocaleZH = "zh-CN"
	// LocaleEN is the English locale.
	LocaleEN = "en"
)

type langPreference struct {
	tag   string
	q     float64
	order int
}

// FromHeader resolves the effective locale from an HTTP Accept-Language header.
// Matching rules (aligned with shared/i18n/glossary.md):
//   - en* -> en
//   - zh* -> zh-CN
//   - missing / unsupported -> zh-CN (backward compatible with legacy clients)
func FromHeader(header string) string {
	trimmed := strings.TrimSpace(header)
	if trimmed == "" {
		return LocaleZH
	}

	parts := strings.Split(trimmed, ",")
	prefs := make([]langPreference, 0, len(parts))
	for i, raw := range parts {
		part := strings.TrimSpace(raw)
		if part == "" {
			continue
		}

		tag := part
		q := 1.0
		if semi := strings.IndexByte(part, ';'); semi >= 0 {
			tag = strings.TrimSpace(part[:semi])
			params := part[semi+1:]
			for _, param := range strings.Split(params, ";") {
				p := strings.TrimSpace(strings.ToLower(param))
				if strings.HasPrefix(p, "q=") {
					val, err := strconv.ParseFloat(strings.TrimSpace(p[2:]), 64)
					if err != nil || val < 0 || val > 1 {
						q = 0
					} else {
						q = val
					}
					break
				}
			}
		}

		if q <= 0 || tag == "" {
			continue
		}

		normalized := strings.ReplaceAll(strings.ToLower(tag), "_", "-")
		prefs = append(prefs, langPreference{tag: normalized, q: q, order: i})
	}

	sort.Slice(prefs, func(i, j int) bool {
		if prefs[i].q != prefs[j].q {
			return prefs[i].q > prefs[j].q
		}
		return prefs[i].order < prefs[j].order
	})

	for _, pref := range prefs {
		switch {
		case strings.HasPrefix(pref.tag, "en"):
			return LocaleEN
		case strings.HasPrefix(pref.tag, "zh"):
			return LocaleZH
		}
	}

	return LocaleZH
}

// FromContext extracts the effective locale from a Gin request context.
func FromContext(c *gin.Context) string {
	if c == nil || c.Request == nil {
		return LocaleZH
	}
	return FromHeader(c.GetHeader("Accept-Language"))
}

// T looks up a localized message by key and optional fmt arguments.
// Unsupported locales or missing keys fall back to zh-CN, and finally to key.
func T(locale, key string, args ...any) string {
	var tpl string
	if table, ok := messages[locale]; ok {
		tpl = table[key]
	}
	if tpl == "" {
		tpl = messages[LocaleZH][key]
	}
	if tpl == "" {
		return key
	}
	if len(args) > 0 {
		return fmt.Sprintf(tpl, args...)
	}
	return tpl
}

var messages = map[string]map[string]string{
	LocaleZH: {
		// Common / middleware
		"common.internal_error":         "服务内部错误",
		"common.invalid_params":         "参数格式不正确",
		"common.invalid_request_format": "请求格式不正确",
		"ratelimit.too_many_requests":   "提交过于频繁，请稍后再试",

		// Auth middleware & handler
		"auth.login_required":         "请先登录管理端",
		"auth.session_expired":        "登录状态已失效，请重新登录",
		"auth.account_suspended":      "账号已被暂停，请联系超级管理员",
		"auth.this_account_suspended": "该账号已被暂停，请联系超级管理员",
		"auth.super_only":             "仅超级管理员可执行该操作",
		"auth.credentials_required":   "请输入用户名与密码",
		"auth.invalid_credentials":    "用户名或密码错误",
		"auth.login_failed":           "登录失败，请稍后重试",
		"auth.old_password_wrong":     "原密码不正确",
		"auth.same_password":          "新密码不能与原密码相同",
		"auth.new_password_too_short": "新密码至少 8 位",
		"auth.change_password_failed": "修改失败，请稍后重试",
		"auth.password_updated":       "密码已更新，请使用新密码重新登录",

		// Admin feedback handler
		"feedback.list_failed":          "加载反馈列表失败",
		"feedback.unread_count_failed":  "加载未读数量失败",
		"feedback.not_found":            "反馈不存在或已被删除",
		"feedback.reply_sent":           "回复邮件已发送",
		"feedback.no_reply_target":      "请填写收件邮箱：该反馈的联系方式中没有可识别的邮箱",
		"feedback.invalid_reply_target": "收件邮箱格式不正确，请检查后重试",
		"feedback.mail_not_configured":  "服务端尚未配置邮件服务（SMTP），请联系超级管理员",
		"feedback.subject_required":     "请填写邮件标题",
		"feedback.subject_too_long":     "邮件标题过长，请精简后重试",
		"feedback.reply_body_required":  "请填写回复正文",
		"feedback.reply_body_too_long":  "回复正文过长，请精简后重试",
		"feedback.reply_send_failed":    "邮件发送失败：%s",
		"feedback.reply_failed":         "回复失败，请稍后重试",
		"feedback.delete_super_only":    "仅超级管理员可删除反馈",
		"feedback.delete_failed":        "删除失败，请稍后重试",

		// Admin user handler
		"admin_user.list_failed":                "加载管理员列表失败",
		"admin_user.invalid_username":           "用户名需为 3-32 位字母、数字、下划线、点或短横线",
		"admin_user.invalid_nickname":           "昵称必填且不超过 32 个字",
		"admin_user.initial_password_too_short": "初始密码至少 8 位",
		"admin_user.username_taken":             "该用户名已存在",
		"admin_user.create_failed":              "创建失败，请稍后重试",
		"admin_user.cannot_suspend_self":        "不能暂停自己的账号",
		"admin_user.cannot_suspend_super":       "超级管理员账号不可被暂停",
		"admin_user.not_found":                  "管理员不存在",
		"admin_user.update_failed":              "操作失败，请稍后重试",

		// OAuth settings handler
		"oauth.read_origins_failed": "读取可信来源失败",
		"oauth.save_origins_failed": "保存可信来源失败",

		// Public handler
		"public.invalid_feedback_format": "提交内容格式不正确",
		"public.dependency_unavailable":  "依赖服务不可用",
		"public.feedback_too_short":      "反馈内容太短，请至少填写 5 个字",
		"public.feedback_too_long":       "反馈内容过长，请控制在 2000 字以内",
		"public.contact_too_long":        "联系方式过长，请控制在 128 字以内",
		"public.signature_too_long":      "姓名过长，请控制在 64 字以内",
		"public.submit_failed":           "提交失败，请稍后重试",

		// Release handler
		"release.not_available":             "暂未同步到可用版本信息",
		"release.body_too_large":            "请求体过大",
		"release.webhook_secret_missing":    "服务端未配置 GITHUB_WEBHOOK_SECRET",
		"release.webhook_signature_invalid": "Webhook 签名校验失败",
		"release.repo_mismatch":             "仅接受本仓库的事件",
		"release.webhook_handle_failed":     "处理事件失败",
		"release.asset_not_found":           "未找到对应的 Release 附件",
		"release.download_url_failed":       "获取下载地址失败",
		"release.stats_failed":              "查询下载统计失败",
	},
	LocaleEN: {
		// Common / middleware
		"common.internal_error":         "Internal server error",
		"common.invalid_params":         "Invalid request parameters",
		"common.invalid_request_format": "Invalid request format",
		"ratelimit.too_many_requests":   "Too many requests. Please try again later",

		// Auth middleware & handler
		"auth.login_required":         "Please sign in to the admin console first",
		"auth.session_expired":        "Your session has expired. Please sign in again",
		"auth.account_suspended":      "Your account has been suspended. Please contact a super administrator",
		"auth.this_account_suspended": "This account has been suspended. Please contact a super administrator",
		"auth.super_only":             "Only super administrators can perform this action",
		"auth.credentials_required":   "Please enter your username and password",
		"auth.invalid_credentials":    "Incorrect username or password",
		"auth.login_failed":           "Sign-in failed. Please try again later",
		"auth.old_password_wrong":     "Current password is incorrect",
		"auth.same_password":          "New password must be different from the current password",
		"auth.new_password_too_short": "New password must be at least 8 characters",
		"auth.change_password_failed": "Failed to update password. Please try again later",
		"auth.password_updated":       "Password updated. Please sign in again with your new password",

		// Admin feedback handler
		"feedback.list_failed":          "Failed to load feedback list",
		"feedback.unread_count_failed":  "Failed to load unread count",
		"feedback.not_found":            "Feedback not found or has been deleted",
		"feedback.reply_sent":           "Reply email sent",
		"feedback.no_reply_target":      "Please enter a recipient email: no valid email address was found in the contact info",
		"feedback.invalid_reply_target": "Invalid recipient email address. Please check and try again",
		"feedback.mail_not_configured":  "Email service (SMTP) is not configured on the server. Please contact a super administrator",
		"feedback.subject_required":     "Please enter an email subject",
		"feedback.subject_too_long":     "Email subject is too long. Please shorten it and try again",
		"feedback.reply_body_required":  "Please enter a reply message",
		"feedback.reply_body_too_long":  "Reply message is too long. Please shorten it and try again",
		"feedback.reply_send_failed":    "Failed to send email: %s",
		"feedback.reply_failed":         "Failed to send reply. Please try again later",
		"feedback.delete_super_only":    "Only super administrators can delete feedback",
		"feedback.delete_failed":        "Failed to delete feedback. Please try again later",

		// Admin user handler
		"admin_user.list_failed":                "Failed to load administrator list",
		"admin_user.invalid_username":           "Username must be 3–32 characters using letters, numbers, underscores, dots, or hyphens",
		"admin_user.invalid_nickname":           "Display name is required and must be 32 characters or fewer",
		"admin_user.initial_password_too_short": "Initial password must be at least 8 characters",
		"admin_user.username_taken":             "This username is already taken",
		"admin_user.create_failed":              "Failed to create administrator. Please try again later",
		"admin_user.cannot_suspend_self":        "You cannot suspend your own account",
		"admin_user.cannot_suspend_super":       "Super administrator accounts cannot be suspended",
		"admin_user.not_found":                  "Administrator not found",
		"admin_user.update_failed":              "Operation failed. Please try again later",

		// OAuth settings handler
		"oauth.read_origins_failed": "Failed to load trusted origins",
		"oauth.save_origins_failed": "Failed to save trusted origins",

		// Public handler
		"public.invalid_feedback_format": "Invalid feedback format",
		"public.dependency_unavailable":  "Dependent service is unavailable",
		"public.feedback_too_short":      "Feedback is too short. Please enter at least 5 characters",
		"public.feedback_too_long":       "Feedback is too long. Please keep it within 2,000 characters",
		"public.contact_too_long":        "Contact info is too long. Please keep it within 128 characters",
		"public.signature_too_long":      "Name is too long. Please keep it within 64 characters",
		"public.submit_failed":           "Submission failed. Please try again later",

		// Release handler
		"release.not_available":             "No release information is available yet",
		"release.body_too_large":            "Request body is too large",
		"release.webhook_secret_missing":    "GITHUB_WEBHOOK_SECRET is not configured on the server",
		"release.webhook_signature_invalid": "Webhook signature verification failed",
		"release.repo_mismatch":             "Only events from this repository are accepted",
		"release.webhook_handle_failed":     "Failed to process event",
		"release.asset_not_found":           "Requested release asset not found",
		"release.download_url_failed":       "Failed to resolve download URL",
		"release.stats_failed":              "Failed to load download statistics",
	},
}
