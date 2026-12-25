package middleware

import (
	"net/http"
	"strings"

	"github.com/gin-gonic/gin"
)

// MaxRequestBodyBytes 限制请求体大小：反馈正文上限 2000 字，
// 32KB 足以容纳全部合法请求，同时避免超长载荷占用内存。
const MaxRequestBodyBytes int64 = 32 * 1024

// BodyLimit 拦截超长请求体。
// /api/hooks/ 前缀（GitHub release webhook）携带完整附件清单与更新说明，
// 会跳过本全局限额，由对应路由单独挂载更大的 BodyLimit。
func BodyLimit(limit int64) gin.HandlerFunc {
	return BodyLimitWithBypass(limit)
}

// BodyLimitWithBypass 拦截超长请求体，允许指定精确或斜杠边界前缀（如 "/academic"、"/homepage"）
// 跳过全局限额，由下游处理器自行执行更大的体积限制。
func BodyLimitWithBypass(limit int64, bypassPrefixes ...string) gin.HandlerFunc {
	normalized := make([]string, 0, len(bypassPrefixes))
	for _, p := range bypassPrefixes {
		trimmed := strings.TrimRight(strings.TrimSpace(p), "/")
		if trimmed != "" {
			normalized = append(normalized, trimmed)
		}
	}
	return func(c *gin.Context) {
		reqPath := c.Request.URL.Path
		if strings.HasPrefix(reqPath, "/api/hooks/") {
			c.Next()
			return
		}
		for _, p := range normalized {
			if reqPath == p || strings.HasPrefix(reqPath, p+"/") {
				c.Next()
				return
			}
		}
		if c.Request.Body != nil {
			c.Request.Body = http.MaxBytesReader(c.Writer, c.Request.Body, limit)
		}
		c.Next()
	}
}
