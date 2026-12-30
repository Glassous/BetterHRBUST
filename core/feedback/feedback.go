// Package feedback 实现意见反馈服务端客户端，对齐 web/src/services/feedback.js 与 Android FeedbackRepository/FeedbackText。
package feedback

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"strings"
	"time"
	"unicode/utf8"
)

const (
	// DefaultOrigin 是公共意见反馈服务端 Origin。
	DefaultOrigin = "https://bthadmin.vodyanitsa.top"
	// DefaultEndpoint 是意见反馈提交接口地址。
	DefaultEndpoint = DefaultOrigin + "/api/feedback"

	// 反馈内容与附属字段的 Unicode 码点长度限制（与服务端校验一致）。
	MinContentLength   = 5
	MaxContentLength   = 2000
	MaxContactLength   = 128
	MaxSignatureLength = 64

	maxResponseBytes = 1 << 20
)

// Payload 是提交意见反馈的请求体（不携带任何学号或会话凭证）。
type Payload struct {
	Content   string `json:"content"`
	Contact   string `json:"contact"`
	Signature string `json:"signature"`
	Anonymous bool   `json:"anonymous"`
}

// Receipt 是服务端返回的反馈回执。
type Receipt struct {
	ID        string `json:"id"`
	CreatedAt string `json:"createdAt"`
}

// Client 是意见反馈 HTTP 客户端。
type Client struct {
	HTTP     *http.Client
	Endpoint string
}

// NewClient 构造反馈客户端；endpointOrBase 留空使用 DefaultEndpoint。
func NewClient(endpointOrBase string) *Client {
	return &Client{
		HTTP:     &http.Client{Timeout: 15 * time.Second},
		Endpoint: resolveEndpoint(endpointOrBase),
	}
}

func resolveEndpoint(raw string) string {
	trimmed := strings.TrimRight(strings.TrimSpace(raw), "/")
	if trimmed == "" {
		return DefaultEndpoint
	}
	if strings.HasSuffix(trimmed, "/feedback") {
		return trimmed
	}
	if strings.HasSuffix(trimmed, "/api") {
		return trimmed + "/feedback"
	}
	return trimmed + "/api/feedback"
}

// TextLength 按 Unicode 码点计数（避免 emoji 被算作 2 个字符）。
func TextLength(value string) int {
	return utf8.RuneCountInString(value)
}

// TruncateCodePoints 按 Unicode 码点边界截断字符串；maxCodePoints <= 0 返回空串。
func TruncateCodePoints(value string, maxCodePoints int) string {
	if maxCodePoints <= 0 {
		return ""
	}
	if utf8.RuneCountInString(value) <= maxCodePoints {
		return value
	}
	var count int
	for idx := range value {
		if count == maxCodePoints {
			return value[:idx]
		}
		count++
	}
	return value
}

// FormatSubmittedAt 将服务端返回的 RFC3339 时间换算为本地时区 `2006/1/2 15:04:05`；解析失败返回「刚刚」。
func FormatSubmittedAt(raw string, loc *time.Location) string {
	text := strings.TrimSpace(raw)
	if text == "" {
		return "刚刚"
	}
	if loc == nil {
		loc = time.Local
	}
	t, err := time.Parse(time.RFC3339Nano, text)
	if err != nil {
		t, err = time.Parse(time.RFC3339, text)
		if err != nil {
			return "刚刚"
		}
	}
	return t.In(loc).Format("2006/1/2 15:04:05")
}

// ValidatePayload 按服务端规则校验反馈内容与长度限制（Unicode 码点）。
func ValidatePayload(p Payload) error {
	contentLen := TextLength(strings.TrimSpace(p.Content))
	if contentLen < MinContentLength {
		return fmt.Errorf("反馈正文至少 %d 个字", MinContentLength)
	}
	if TextLength(p.Content) > MaxContentLength {
		return fmt.Errorf("反馈正文不能超过 %d 字", MaxContentLength)
	}
	if TextLength(p.Contact) > MaxContactLength {
		return fmt.Errorf("联系方式不能超过 %d 字符", MaxContactLength)
	}
	if TextLength(p.Signature) > MaxSignatureLength {
		return fmt.Errorf("署名不能超过 %d 字符", MaxSignatureLength)
	}
	return nil
}

// ErrUnconfirmed means the client received no usable acknowledgement. The request may have arrived.
var ErrUnconfirmed = errors.New("未能确认反馈是否收到，已保留填写内容。")

// AccompanyingFields describes what was actually submitted without repeating contact details.
func (p Payload) AccompanyingFields() string {
	named := !p.Anonymous && strings.TrimSpace(p.Signature) != ""
	contact := strings.TrimSpace(p.Contact) != ""
	switch {
	case named && contact:
		return "附有署名和联系方式"
	case named:
		return "附有署名，未留联系方式"
	case contact:
		return "未署名，附有联系方式"
	default:
		return "仅发送正文"
	}
}

// Submit 提交一条意见反馈到服务端。
func (c *Client) Submit(ctx context.Context, p Payload) (Receipt, error) {
	p.Content, p.Contact = strings.TrimSpace(p.Content), strings.TrimSpace(p.Contact)
	if p.Anonymous {
		p.Signature = ""
	} else {
		p.Signature = strings.TrimSpace(p.Signature)
	}
	if err := ValidatePayload(p); err != nil {
		return Receipt{}, err
	}
	endpoint := DefaultEndpoint
	httpClient := http.DefaultClient
	if c != nil {
		if strings.TrimSpace(c.Endpoint) != "" {
			endpoint = resolveEndpoint(c.Endpoint)
		}
		if c.HTTP != nil {
			httpClient = c.HTTP
		}
	}

	rawBody, err := json.Marshal(p)
	if err != nil {
		return Receipt{}, err
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, endpoint, bytes.NewReader(rawBody))
	if err != nil {
		return Receipt{}, fmt.Errorf("构造反馈请求失败：%w", err)
	}
	req.Header.Set("Content-Type", "application/json")

	// A feedback form has its own destination and must not forward the submitted text on a redirect.
	client := *httpClient
	client.Jar = nil
	client.CheckRedirect = func(_ *http.Request, _ []*http.Request) error { return http.ErrUseLastResponse }
	resp, err := client.Do(req)
	if err != nil {
		return Receipt{}, ErrUnconfirmed
	}
	defer resp.Body.Close()

	body, err := io.ReadAll(io.LimitReader(resp.Body, maxResponseBytes))
	if err != nil {
		return Receipt{}, ErrUnconfirmed
	}
	var envelope struct {
		Code    *int    `json:"code"`
		Message string  `json:"message"`
		Data    Receipt `json:"data"`
	}
	if err := json.Unmarshal(body, &envelope); err != nil || envelope.Code == nil {
		return Receipt{}, ErrUnconfirmed
	}
	if *envelope.Code != 0 {
		msg := strings.TrimSpace(envelope.Message)
		if msg == "" {
			msg = "提交失败，请稍后重试"
		}
		return Receipt{}, errors.New(msg)
	}
	receipt := envelope.Data
	receipt.ID = strings.TrimSpace(receipt.ID)
	if resp.StatusCode < 200 || resp.StatusCode >= 300 || receipt.ID == "" {
		return Receipt{}, ErrUnconfirmed
	}
	if _, err := time.Parse(time.RFC3339Nano, receipt.CreatedAt); err != nil {
		return Receipt{}, ErrUnconfirmed
	}
	return receipt, nil
}
