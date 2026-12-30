// Package llm 实现 OpenAI 兼容协议的流式客户端与多轮工具调用循环。
//
// 只依赖 `net/http` 与 `encoding/json`：一套协议即可对接 DeepSeek / OpenAI /
// Ollama / vLLM / 智谱 / Moonshot，无需为每家引入 SDK。
//
// 本包不知道教务数据长什么样：工具由 `internal/query` 注入，
// 因此"哪些数据可以离开本机"完全由注入方决定。
package llm

import (
	"context"
	"encoding/json"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/i18n"
)

// Role 取值。
const (
	RoleSystem    = "system"
	RoleUser      = "user"
	RoleAssistant = "assistant"
	RoleTool      = "tool"
)

// ImageURL 是多模态消息中的图片链接或 DataURL。
type ImageURL struct {
	URL string `json:"url"`
}

// ContentPart 是多模态消息的分片（文本或图片）。
type ContentPart struct {
	Type     string    `json:"type"`
	Text     string    `json:"text,omitempty"`
	ImageURL *ImageURL `json:"image_url,omitempty"`
}

// Message 是对话消息（OpenAI 兼容形状）。
type Message struct {
	Role    string `json:"role"`
	Content string `json:"-"`
	// Parts 非空时以多模态数组形式序列化 content。
	Parts []ContentPart `json:"-"`
	// ToolCalls 仅 assistant 消息使用。
	ToolCalls []ToolCall `json:"tool_calls,omitempty"`
	// ToolCallID 仅 tool 消息使用，对应被回答的那次调用。
	ToolCallID string `json:"tool_call_id,omitempty"`
}

// MarshalJSON 保持纯文本消息向后兼容，同时支持多模态 Parts 数组。
func (m Message) MarshalJSON() ([]byte, error) {
	type wireMessage struct {
		Role       string     `json:"role"`
		Content    any        `json:"content,omitempty"`
		ToolCalls  []ToolCall `json:"tool_calls,omitempty"`
		ToolCallID string     `json:"tool_call_id,omitempty"`
	}
	wire := wireMessage{
		Role:       m.Role,
		ToolCalls:  m.ToolCalls,
		ToolCallID: m.ToolCallID,
	}
	if len(m.Parts) > 0 {
		wire.Content = m.Parts
	} else if m.Content != "" {
		wire.Content = m.Content
	}
	return json.Marshal(wire)
}

// ToolCall 是模型发起的一次函数调用。
type ToolCall struct {
	ID       string       `json:"id"`
	Type     string       `json:"type"`
	Function FunctionCall `json:"function"`
}

// FunctionCall 是函数名与 JSON 参数原文。
type FunctionCall struct {
	Name      string `json:"name"`
	Arguments string `json:"arguments"`
}

// Tool 是工具定义（OpenAI 形状）。
type Tool struct {
	Type     string       `json:"type"`
	Function ToolFunction `json:"function"`
}

// ToolFunction 是函数签名。
type ToolFunction struct {
	Name        string          `json:"name"`
	Description string          `json:"description"`
	Parameters  json.RawMessage `json:"parameters"`
}

// ToolInvoker 执行工具调用。
//
// 由调用方注入（`internal/query` 的 Toolset），本包只负责转发与错误呈现。
type ToolInvoker interface {
	Invoke(ctx context.Context, name string, args json.RawMessage) (any, error)
}

// Delta 是流式增量。
type Delta struct {
	// Content 是正文增量。
	Content string
	// Reasoning 是推理过程增量（DeepSeek-R1 之类）。
	// 它**绝不回填进历史**：带 reasoning_content 的 assistant 消息再作为输入会报错。
	Reasoning string
	// ToolCalls 是工具调用增量，按 Index 累积。
	ToolCalls []ToolCallDelta
}

// ToolCallDelta 是工具调用的分片。
type ToolCallDelta struct {
	Index     int
	ID        string
	Name      string
	Arguments string
}

// Usage 是 token 用量。
type Usage struct {
	PromptTokens     int `json:"prompt_tokens"`
	CompletionTokens int `json:"completion_tokens"`
	TotalTokens      int `json:"total_tokens"`
}

// EventKind 是对话事件类型。
type EventKind int

const (
	// EventText 是正文增量。
	EventText EventKind = iota
	// EventReasoning 是推理增量。
	EventReasoning
	// EventToolStart 表示开始调用某个工具。
	EventToolStart
	// EventToolEnd 表示工具返回，Text 里是摘要。
	EventToolEnd
	// EventRound 表示开始新一轮。
	EventRound
	// EventProposal 表示工具返回了需要用户确认的课表变更提案。
	EventProposal
)

// Event 是对话过程中推给 UI 的事件。
type Event struct {
	Kind EventKind
	Text string
	// Round 是从 1 开始轮次号。
	Round        int
	ProposalJSON json.RawMessage
}

// ErrorKind 区分可重试与不可重试的错误。
type ErrorKind int

const (
	// ErrorUnknown 是未归类的错误。
	ErrorUnknown ErrorKind = iota
	// ErrorAuth 表示密钥无效（401）。
	ErrorAuth
	// ErrorEndpoint 表示路径不对（404，通常缺 /v1）。
	ErrorEndpoint
	// ErrorRateLimit 表示被限流（429）。
	ErrorRateLimit
	// ErrorTimeout 表示超时或长时间无数据。
	ErrorTimeout
	// ErrorCanceled 表示用户取消。
	ErrorCanceled
	// ErrorProtocol 表示响应不是预期的 SSE / JSON。
	ErrorProtocol
)

// Error 是带分类的对话错误。
type Error struct {
	Kind    ErrorKind
	Message string
	Status  int
}

// Error 实现 error。
func (e *Error) Error() string { return e.Message }

// classify 把 HTTP 状态码映射成错误类型与本地化说明（默认简体中文，兼容旧调用）。
func classify(status int, body string) *Error {
	return classifyForLocale(status, body, i18n.ZhCN)
}

// classifyForLocale 把 HTTP 状态码映射成指定语言的错误类型与说明。
func classifyForLocale(status int, body, locale string) *Error {
	summary := summarizeBodyForLocale(body, locale)
	base := &Error{Status: status}
	st := itoa(status)
	switch {
	case status == 401 || status == 403:
		base.Kind = ErrorAuth
		base.Message = i18n.T(locale, "errors.authFailed", "status", st, "detail", summary)
	case status == 404:
		base.Kind = ErrorEndpoint
		base.Message = i18n.T(locale, "errors.endpointNotFound", "status", st, "detail", summary)
	case status == 429:
		base.Kind = ErrorRateLimit
		base.Message = i18n.T(locale, "errors.rateLimited", "status", st, "detail", summary)
	case status >= 500:
		base.Kind = ErrorUnknown
		base.Message = i18n.T(locale, "errors.serverError", "status", st, "detail", summary)
	default:
		base.Kind = ErrorUnknown
		base.Message = i18n.T(locale, "errors.requestFailed", "status", st, "detail", summary)
	}
	return base
}

// summarizeBody 截断错误响应体（默认简体中文，兼容旧调用）。
func summarizeBody(body string) string {
	return summarizeBodyForLocale(body, i18n.ZhCN)
}

// summarizeBodyForLocale 截断错误响应体，避免把整页 HTML 塞进界面。
func summarizeBodyForLocale(body, locale string) string {
	text := strings.TrimSpace(body)
	if text == "" {
		return i18n.T(locale, "errors.emptyResponse")
	}
	if len(text) > 400 {
		return text[:400] + "…"
	}
	return text
}

// itoa 把整数转成字符串。
func itoa(value int) string {
	if value == 0 {
		return "0"
	}
	negative := value < 0
	if negative {
		value = -value
	}
	digits := make([]byte, 0, 4)
	for value > 0 {
		digits = append([]byte{byte('0' + value%10)}, digits...)
		value /= 10
	}
	if negative {
		return "-" + string(digits)
	}
	return string(digits)
}

// idleTimeout 是"多久没有收到任何数据就判定卡住"。
const idleTimeout = 60 * time.Second

// DefaultSystemPrompt 是对话的默认系统提示（简体中文）。
//
// 明确三件事：数据来自本地缓存、统计口径以工具结果为准、不得编造。
const DefaultSystemPrompt = `你是 BetterHRBUST 的教务助手，运行在用户自己的终端里。

事实边界（必须遵守）：
- 你只能通过提供的工具读取数据；没有调用工具就不要给出具体数字。
- 所有数据来自用户本机的 BetterHRBUST 缓存，可能不是最新的。回答时附带工具返回的 lastSyncText（上次同步时间）；离线状态下要说明"这是上次登录时的缓存"。
- 学籍中的证件号、手机号、邮箱、地址已打码，保持打码原样，不要尝试还原或推测。
- 绩点、已获学分、挂科、学位资格、推免与风险预警的口径以工具返回的 stats 为准，不要用原始记录自行重算后当作官方结论。
- 工具返回 ok=false 或 readiness 不是 ready 时，据实说明，并引导用户到图形界面登录或刷新；不要编造数据。
- 教学公告没有发布日期，不要编造日期。

回答风格：
- 默认使用简体中文回复；如果用户使用其他语言提问，请使用用户提问的语言回复。
- 简洁，先给结论再给依据。
- 涉及列表时用 Markdown 表格或短列表，便于阅读。
- 需要多个数据源时，可以连续调用多个工具，但同一轮不要重复调用相同参数。`

// SystemPromptForLocale returns the system prompt whose default reply language
// matches the resolved app locale while instructing the model to mirror the
// language used by the user.
func SystemPromptForLocale(locale string) string {
	if i18n.ResolveTag(locale) == i18n.En {
		return `You are the BetterHRBUST academic assistant running locally in the user's client.

Factual boundaries (must follow):
- Only read data via the provided tools; do not give specific numbers without calling a tool.
- All data comes from the user's local BetterHRBUST cache and may not be up to date. Include lastSyncText returned by the tool; when offline, note that it is from the last synced cache.
- Sensitive enrollment fields (ID number, phone, email, address) are masked; keep them masked and never attempt to infer them.
- GPA, earned credits, failed courses, degree eligibility, postgraduate recommendation, and academic warnings must follow the stats returned by the tools; do not recompute raw records as official conclusions.
- When a tool returns ok=false or readiness is not ready, state that honestly and guide the user to sign in or refresh; never fabricate data.
- Academic notices do not include publish dates; do not invent dates.

Response style:
- Default to replying in English. If the user asks in another language (e.g. Simplified Chinese), reply in the language the user used.
- Keep raw course names, teacher names, building/room codes, and notice titles in their original text without machine translation.
- Be concise: lead with the conclusion, then provide supporting details.
- Use Markdown tables or short lists when presenting multiple items.
- You may call multiple tools in sequence when needed, but do not repeat the same call with identical arguments in the same round.`
	}
	return DefaultSystemPrompt
}
