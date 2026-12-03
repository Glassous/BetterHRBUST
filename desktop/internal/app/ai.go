package app

import (
	"context"
	"encoding/json"
	"fmt"
	"os"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/llm"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"
)

// ToolCallStatus 记录单次只读工具调用的实时状态。
type AIProposal struct {
	Proposal query.TimetableProposal
	Account  string
	Error    string
}

type ToolCallStatus struct {
	Name    string
	Summary string
	Done    bool
}

// ChatMessage 是 AI 抽屉渲染用的单条对话消息。
type ChatMessage struct {
	ID            string
	Role          string // "user" | "assistant" | "error"
	Content       string
	Reasoning     string
	ShowReasoning bool
	Tools         []ToolCallStatus
}

// ChatSessionRecord 对应一个可切换和持久化的对话会话。
type ChatSessionRecord struct {
	ID        string
	Title     string
	UpdatedAt int64
	Messages  []ChatMessage
	History   []llm.Message
	Proposals []AIProposal
}

// AIState 持有 SideSheet AI 对话抽屉的完整状态。
type AIState struct {
	Sessions          []*ChatSessionRecord
	ActiveSessionID   string
	SessionPickerOpen bool
	Input             string
	Streaming         bool
	StreamReasoning   string
	StreamContent     string
	StreamShowReason  bool
	StreamTools       []ToolCallStatus
	Scroll            ui.ScrollState
	cancelStream      context.CancelFunc
	nextMsgSeq        int
	streamID          int
}

func chatToolDefinitions(toolset *query.Toolset) []llm.Tool {
	source := toolset.Definitions()
	definitions := make([]llm.Tool, 0, len(source))
	for _, definition := range source {
		definitions = append(definitions, llm.Tool{
			Type: definition.Type,
			Function: llm.ToolFunction{
				Name: definition.Function.Name, Description: definition.Function.Description,
				Parameters: definition.Function.Parameters,
			},
		})
	}
	return definitions
}

func (s *State) queueAIProposal(rec *ChatSessionRecord, account string, raw json.RawMessage) {
	var proposal query.TimetableProposal
	if json.Unmarshal(raw, &proposal) != nil || proposal.Status != "pending" || proposal.ID == "" {
		return
	}
	for _, prior := range rec.Proposals {
		if prior.Proposal.ID == proposal.ID {
			return
		}
	}
	rec.Proposals = append(rec.Proposals, AIProposal{Proposal: proposal, Account: account})
	s.persistAISessions()
}

func (s *State) ConfirmAIProposal(card *AIProposal) {
	if card == nil || card.Proposal.Status != "pending" || s.DisableIO {
		return
	}
	if card.Account != s.Snapshot.Account() {
		card.Error = "教务账号已切换，请重新生成提案"
		return
	}
	if err := query.ApplyTimetableProposal(&card.Proposal, s.Snapshot); err != nil {
		card.Error = err.Error()
		s.ReloadSnapshot()
		return
	}
	card.Proposal.Status, card.Error = "applied", ""
	s.ReloadSnapshot()
	s.persistAISessions()
	s.Toast("已应用课表提案")
}

func (s *State) initAI() {
	if !s.DisableIO {
		stored := llm.LoadChatSessions(s.DataDir)
		for _, item := range stored {
			rec := &ChatSessionRecord{
				ID:        item.ID,
				Title:     item.Title,
				UpdatedAt: item.UpdatedAt,
				History:   item.History,
			}
			for i, entry := range item.Entries {
				rec.Messages = append(rec.Messages, ChatMessage{
					ID:        fmt.Sprintf("%s-m-%d", item.ID, i),
					Role:      entry.Role,
					Content:   entry.Text,
					Reasoning: entry.Reasoning,
				})
			}
			for _, raw := range item.Proposals {
				var card AIProposal
				if json.Unmarshal(raw, &card) == nil && card.Proposal.ID != "" {
					card.Error = ""
					rec.Proposals = append(rec.Proposals, card)
				}
			}
			s.AI.Sessions = append(s.AI.Sessions, rec)
		}
	}
	if len(s.AI.Sessions) == 0 {
		s.NewAISession()
	} else {
		s.AI.ActiveSessionID = s.AI.Sessions[0].ID
	}
}

// ActiveAISession 返回当前激活的 AI 对话会话。
func (s *State) ActiveAISession() *ChatSessionRecord {
	for _, rec := range s.AI.Sessions {
		if rec.ID == s.AI.ActiveSessionID {
			return rec
		}
	}
	if len(s.AI.Sessions) > 0 {
		s.AI.ActiveSessionID = s.AI.Sessions[0].ID
		return s.AI.Sessions[0]
	}
	return s.NewAISession()
}

// NewAISession 创建并切换到新的空白对话。
func (s *State) NewAISession() *ChatSessionRecord {
	s.CancelAIStream()
	id := fmt.Sprintf("chat-%d", time.Now().UnixNano())
	rec := &ChatSessionRecord{
		ID:        id,
		Title:     "新对话",
		UpdatedAt: time.Now().UnixMilli(),
	}
	s.AI.Sessions = append([]*ChatSessionRecord{rec}, s.AI.Sessions...)
	s.AI.ActiveSessionID = id
	s.AI.SessionPickerOpen = false
	s.persistAISessions()
	return rec
}

// SelectAISession 切换到指定历史会话。
func (s *State) SelectAISession(id string) {
	if s.AI.Streaming {
		s.CancelAIStream()
	}
	for _, rec := range s.AI.Sessions {
		if rec.ID == id {
			s.AI.ActiveSessionID = id
			s.AI.SessionPickerOpen = false
			return
		}
	}
}

// ClearCurrentAISession 清空当前对话记录。
func (s *State) ClearCurrentAISession() {
	s.CancelAIStream()
	rec := s.ActiveAISession()
	rec.Messages = nil
	rec.Proposals = nil
	rec.History = nil
	rec.Title = "新对话"
	rec.UpdatedAt = time.Now().UnixMilli()
	s.persistAISessions()
}

// CanUseAI 检查 AI 开关、隐私出网同意及密钥是否就绪。
func (s *State) CanUseAI() bool {
	ok, _ := s.Config.Ready(os.Getenv)
	return ok
}

// AIReadinessReason 返回当前 AI 不可用时的中文原因说明。
func (s *State) AIReadinessReason() string {
	_, reason := s.Config.Ready(os.Getenv)
	return reason
}

// ToggleAIConsent 快速切换数据出网隐私同意并持久化。
func (s *State) ToggleAIConsent(consent bool) {
	s.Settings.AIConsent = consent
	s.Config.LLM.Consent = consent
	if consent && !s.Config.LLM.Enabled && s.Config.ResolvedAPIKey(os.Getenv) != "" {
		s.Settings.AIEnabled = true
		s.Config.LLM.Enabled = true
	}
	if !s.DisableIO {
		if s.Config.Path != "" {
			_ = s.Config.Save()
		}
		if err := s.saveSharedAI(s.Config.LLM); err != nil {
			s.Toast("保存 AI 授权失败：" + err.Error())
		}
	}
}

// CancelAIStream 中止正在进行的流式回复。
func (s *State) CancelAIStream() {
	s.AI.streamID++
	if s.AI.cancelStream != nil {
		s.AI.cancelStream()
		s.AI.cancelStream = nil
	}
	s.AI.Streaming = false
}

// SendAIMessage 向配置的 OpenAI 兼容模型发起带查询和课表提案工具的流式对话。
func (s *State) SendAIMessage(prompt string) {
	text := strings.TrimSpace(prompt)
	if text == "" || s.AI.Streaming {
		return
	}
	if ok, reason := s.Config.Ready(os.Getenv); !ok {
		s.Toast(reason)
		return
	}

	rec := s.ActiveAISession()
	if rec.Title == "新对话" || rec.Title == "" {
		runes := []rune(text)
		if len(runes) > 16 {
			rec.Title = string(runes[:16]) + "…"
		} else {
			rec.Title = text
		}
	}
	s.AI.nextMsgSeq++
	rec.Messages = append(rec.Messages, ChatMessage{
		ID:      fmt.Sprintf("u-%d", s.AI.nextMsgSeq),
		Role:    "user",
		Content: text,
	})
	rec.UpdatedAt = time.Now().UnixMilli()
	s.AI.Input = ""
	s.AI.Streaming = true
	s.AI.StreamReasoning = ""
	s.AI.StreamContent = ""
	s.AI.StreamShowReason = false
	s.AI.StreamTools = nil

	timeout := time.Duration(s.Config.LLM.TimeoutSecond) * time.Second
	client := llm.NewClient(
		s.Config.LLM.BaseURL,
		s.Config.ResolvedAPIKey(os.Getenv),
		s.Config.LLM.Model,
		s.Config.LLM.Temperature,
		timeout,
	)
	tools := query.NewToolset(s.Query)
	session := llm.NewSession(
		client,
		tools,
		chatToolDefinitions(tools),
		llm.DefaultSystemPrompt+"\n课表提案须由用户在客户端确认应用后才生效，生成提案后告知用户在卡片上核对。",
		s.Config.LLM.MaxToolRounds,
	)
	if len(rec.History) > 0 {
		session.LoadHistory(rec.History)
	}

	ctx, cancel := context.WithTimeout(context.Background(), timeout)
	s.AI.cancelStream = cancel
	sessionID := rec.ID
	s.AI.streamID++
	streamID := s.AI.streamID
	account := s.Snapshot.Account()

	go func() {
		defer cancel()
		err := session.Ask(ctx, text, func(ev llm.Event) {
			s.Dispatch(func() {
				if s.AI.ActiveSessionID != sessionID || s.AI.streamID != streamID {
					return
				}
				switch ev.Kind {
				case llm.EventProposal:
					s.queueAIProposal(rec, account, ev.ProposalJSON)
				case llm.EventReasoning:
					s.AI.StreamReasoning += ev.Text
				case llm.EventText:
					s.AI.StreamContent += ev.Text
				case llm.EventToolStart:
					s.AI.StreamTools = append(s.AI.StreamTools, ToolCallStatus{
						Name: ev.Text,
						Done: false,
					})
				case llm.EventToolEnd:
					if n := len(s.AI.StreamTools); n > 0 {
						s.AI.StreamTools[n-1].Summary = ev.Text
						s.AI.StreamTools[n-1].Done = true
					}
				}
			})
		})

		hist := session.History()
		s.Dispatch(func() {
			if s.AI.streamID != streamID {
				return
			}
			s.AI.Streaming = false
			s.AI.cancelStream = nil
			target := s.findSession(sessionID)
			if target == nil {
				return
			}
			s.AI.nextMsgSeq++
			if err != nil {
				content := s.AI.StreamContent
				if content != "" {
					target.Messages = append(target.Messages, ChatMessage{
						ID:        fmt.Sprintf("a-%d", s.AI.nextMsgSeq),
						Role:      "assistant",
						Content:   content,
						Reasoning: s.AI.StreamReasoning,
						Tools:     append([]ToolCallStatus(nil), s.AI.StreamTools...),
					})
					s.AI.nextMsgSeq++
				}
				target.Messages = append(target.Messages, ChatMessage{
					ID:      fmt.Sprintf("e-%d", s.AI.nextMsgSeq),
					Role:    "error",
					Content: "请求中断：" + err.Error(),
				})
			} else {
				target.Messages = append(target.Messages, ChatMessage{
					ID:        fmt.Sprintf("a-%d", s.AI.nextMsgSeq),
					Role:      "assistant",
					Content:   s.AI.StreamContent,
					Reasoning: s.AI.StreamReasoning,
					Tools:     append([]ToolCallStatus(nil), s.AI.StreamTools...),
				})
				target.History = hist
			}
			target.UpdatedAt = time.Now().UnixMilli()
			s.AI.StreamContent = ""
			s.AI.StreamReasoning = ""
			s.AI.StreamTools = nil
			s.persistAISessions()
		})
	}()
}

// SolveLoginCaptcha 使用 core/llm.SolveCaptcha 异步识别当前验证码图片并自动填充。
func (s *State) SolveLoginCaptcha() {
	if s.Login.SolvingCaptcha {
		return
	}
	if len(s.Login.CaptchaBytes) == 0 {
		s.Login.Error = "请先加载验证码图片"
		return
	}
	if ok, reason := s.Config.Ready(os.Getenv); !ok {
		s.Login.Error = "AI 识码未就绪：" + reason
		return
	}
	if !s.Config.SupportsVision() {
		s.Login.Error = "当前模型不支持视觉识别，请在设置中切换到支持图像的模型（如 deepseek-flash）"
		return
	}

	imgCopy := append([]byte(nil), s.Login.CaptchaBytes...)
	s.Login.SolvingCaptcha = true
	s.Login.Error = ""
	s.Login.StatusText = "AI 正在识别验证码…"

	client := llm.NewClient(
		s.Config.LLM.BaseURL,
		s.Config.ResolvedAPIKey(os.Getenv),
		s.Config.LLM.Model,
		0,
		25*time.Second,
	)

	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 25*time.Second)
		defer cancel()
		code, err := llm.SolveCaptcha(ctx, client, imgCopy)
		s.Dispatch(func() {
			s.Login.SolvingCaptcha = false
			s.Login.StatusText = ""
			if err != nil {
				s.Login.Error = "AI 识别验证码失败：" + err.Error()
				return
			}
			s.Login.Captcha = code
			s.Toast("AI 已自动识别验证码：" + code)
		})
	}()
}

// TestAIConnection 异步测试当前 AI 设置草稿是否连通。
func (s *State) TestAIConnection() {
	if s.Settings.TestingAI {
		return
	}
	baseURL := strings.TrimSpace(s.Settings.AIBaseURL)
	modelName := strings.TrimSpace(s.Settings.AIModel)
	apiKey := strings.TrimSpace(s.Settings.AIAPIKey)
	if apiKey == "" && strings.TrimSpace(s.Settings.AIAPIKeyEnv) != "" {
		apiKey = strings.TrimSpace(os.Getenv(strings.TrimSpace(s.Settings.AIAPIKeyEnv)))
	}
	if baseURL == "" || modelName == "" || apiKey == "" {
		s.Settings.AITestOK = false
		s.Settings.AITestMessage = "请先填写接口地址、模型名和 API Key"
		return
	}
	s.Settings.TestingAI = true
	s.Settings.AITestMessage = "正在测试连接…"

	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		defer cancel()
		client := llm.NewClient(baseURL, apiKey, modelName, 0, 20*time.Second)
		msg, _, err := client.ChatStream(ctx, []llm.Message{
			{Role: llm.RoleUser, Content: "请仅回复 OK"},
		}, nil, nil)
		s.Dispatch(func() {
			s.Settings.TestingAI = false
			if err != nil {
				s.Settings.AITestOK = false
				s.Settings.AITestMessage = "连接失败：" + err.Error()
				return
			}
			s.Settings.AITestOK = true
			reply := strings.TrimSpace(msg.Content)
			if len([]rune(reply)) > 24 {
				reply = string([]rune(reply)[:24]) + "…"
			}
			s.Settings.AITestMessage = fmt.Sprintf("连接成功（模型返回：%s）", reply)
		})
	}()
}

func (s *State) findSession(id string) *ChatSessionRecord {
	for _, rec := range s.AI.Sessions {
		if rec.ID == id {
			return rec
		}
	}
	return nil
}

func (s *State) persistAISessions() {
	if s.DisableIO || s.DataDir == "" {
		return
	}
	list := make([]llm.StoredSession, 0, len(s.AI.Sessions))
	for _, rec := range s.AI.Sessions {
		entries := make([]llm.StoredChatEntry, 0, len(rec.Messages))
		for _, m := range rec.Messages {
			entries = append(entries, llm.StoredChatEntry{
				Role:      m.Role,
				Text:      m.Content,
				Reasoning: m.Reasoning,
			})
		}
		var proposals []json.RawMessage
		for _, card := range rec.Proposals {
			if raw, err := json.Marshal(card); err == nil {
				proposals = append(proposals, raw)
			}
		}
		list = append(list, llm.StoredSession{
			ID:        rec.ID,
			Title:     rec.Title,
			UpdatedAt: rec.UpdatedAt,
			Entries:   entries,
			History:   rec.History,
			Proposals: proposals,
		})
	}
	_ = llm.SaveChatSessions(s.DataDir, list)
}
