package app

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/captcha"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/core/llm"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo/ui"
)

// ToolCallStatus 记录单次只读工具调用的实时状态。
type AIProposal struct {
	Proposal  query.TimetableProposal
	Account   string
	Error     string
	MessageID string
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
	Sessions               []*ChatSessionRecord
	ActiveSessionID        string
	SessionPickerOpen      bool
	PanelOpen              bool
	PanelTab               int // 0=历史记录, 1=设置
	PanelScroll            ui.ScrollState
	AvatarEditorOpen       bool
	AvatarMattingBusy      bool
	NameEditorOpen         bool
	NameDraft              string
	PendingDeleteSessionID string
	ShowAdvancedSettings   bool
	Input                  string
	Streaming              bool
	StreamReasoning        string
	StreamContent          string
	StreamShowReason       bool
	StreamTools            []ToolCallStatus
	Scroll                 ui.ScrollState
	VoiceListening         bool
	VoiceTranscribing      bool
	VoicePendingSend       bool
	VoiceElapsedSec        int
	VoiceAmplitude         float32
	VoiceError             string
	voiceRec               *voiceRecorder
	voiceCancel            context.CancelFunc
	cancelStream           context.CancelFunc
	nextMsgSeq             int
	streamID               int
}

func chatToolDefinitions(toolset *query.Toolset, sendProfile ...bool) []llm.Tool {
	allowProfile := len(sendProfile) == 0 || sendProfile[0]
	source := toolset.Definitions()
	definitions := make([]llm.Tool, 0, len(source))
	for _, definition := range source {
		if !allowProfile && definition.Function.Name == "query_profile" {
			continue
		}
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

func (s *State) queueAIProposal(rec *ChatSessionRecord, account, messageID string, raw json.RawMessage) {
	var proposal query.TimetableProposal
	if json.Unmarshal(raw, &proposal) != nil || proposal.Status != "pending" || proposal.ID == "" {
		return
	}
	for _, prior := range rec.Proposals {
		if prior.Proposal.ID == proposal.ID {
			return
		}
	}
	rec.Proposals = append(rec.Proposals, AIProposal{Proposal: proposal, Account: account, MessageID: messageID})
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
	// 每次启动默认进入新对话，不主动加载历史会话内容（历史会话仍保留在选择器中）。
	s.startFreshAISession()
}

func (s *State) startFreshAISession() *ChatSessionRecord {
	id := fmt.Sprintf("chat-%d", time.Now().UnixNano())
	rec := &ChatSessionRecord{
		ID:        id,
		Title:     "新对话",
		UpdatedAt: time.Now().UnixMilli(),
	}
	s.AI.Sessions = append([]*ChatSessionRecord{rec}, s.AI.Sessions...)
	s.AI.ActiveSessionID = id
	s.AI.SessionPickerOpen = false
	return rec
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
			s.AI.PanelOpen = false
			s.AI.Scroll.Y = 0
			return
		}
	}
}

// DeleteAISession 删除指定历史对话会话；若删掉当前会话则自动新建空白对话。
func (s *State) DeleteAISession(id string) {
	idx := -1
	for i, rec := range s.AI.Sessions {
		if rec.ID == id {
			idx = i
			break
		}
	}
	if idx < 0 {
		return
	}
	if s.AI.ActiveSessionID == id {
		s.CancelAIStream()
	}
	s.AI.Sessions = append(s.AI.Sessions[:idx], s.AI.Sessions[idx+1:]...)
	if s.AI.ActiveSessionID == id {
		s.startFreshAISession()
	}
	s.persistAISessions()
}

// OpenAIPanel 打开顶部头像呼出的历史记录与设置面板。
func (s *State) OpenAIPanel(settingsOnly bool) {
	if settingsOnly || !s.CanUseAI() {
		s.AI.PanelTab = 1
	} else {
		s.AI.PanelTab = 0
	}
	s.AI.PanelScroll.Y = 0
	s.AI.PanelOpen = true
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

// CanUseVoiceInput 检查是否可使用 DeepSeek 语音输入（未配置 AI 或非 DeepSeek 时隐藏按钮）。
func (s *State) CanUseVoiceInput() bool {
	return s.CanUseAI() && llm.IsDeepSeekOfficial(s.Config.LLM.BaseURL)
}

// ToggleAIVoice 开始或停止语音录音（停止时默认转为插入文本）。
func (s *State) ToggleAIVoice() {
	if s.AI.VoiceTranscribing || s.AI.Streaming {
		return
	}
	if s.AI.VoiceListening {
		s.FinishAIVoice(false)
		return
	}
	if !s.CanUseVoiceInput() {
		return
	}
	s.AI.VoiceError = ""
	s.AI.VoiceElapsedSec = 0
	s.AI.VoiceAmplitude = 0
	s.AI.VoicePendingSend = false

	rec, err := startVoiceRecorder(
		func(elapsed int, amp float32) {
			s.Dispatch(func() {
				if !s.AI.VoiceListening {
					return
				}
				s.AI.VoiceElapsedSec = elapsed
				s.AI.VoiceAmplitude = amp
			})
		},
		func() {
			s.Dispatch(func() {
				if s.AI.VoiceListening {
					s.FinishAIVoice(false)
				}
			})
		},
	)
	if err != nil {
		s.AI.VoiceError = err.Error()
		s.Toast(err.Error())
		return
	}
	s.AI.voiceRec = rec
	s.AI.VoiceListening = true
}

// FinishAIVoice 结束录音并调用 DeepSeek ASR 转写；send 为 true 时转写完成后直接发送。
func (s *State) FinishAIVoice(send bool) {
	if !s.AI.VoiceListening || s.AI.voiceRec == nil {
		return
	}
	rec := s.AI.voiceRec
	s.AI.voiceRec = nil
	s.AI.VoiceListening = false
	s.AI.VoiceTranscribing = true
	s.AI.VoicePendingSend = send
	s.AI.VoiceAmplitude = 0
	s.AI.VoiceError = ""

	apiKey := s.Config.ResolvedAPIKey(os.Getenv)
	baseURL := s.Config.LLM.BaseURL
	model := s.Config.LLM.Model
	timeout := time.Duration(s.Config.LLM.TimeoutSecond) * time.Second
	if timeout <= 0 {
		timeout = 60 * time.Second
	}
	ctx, cancel := context.WithTimeout(context.Background(), timeout)
	s.AI.voiceCancel = cancel

	go func() {
		defer cancel()
		wavBytes, err := rec.StopAndEncodeWAV()
		if err != nil {
			s.Dispatch(func() {
				s.AI.VoiceTranscribing = false
				s.AI.VoicePendingSend = false
				s.AI.voiceCancel = nil
				s.AI.VoiceError = err.Error()
				s.Toast(err.Error())
			})
			return
		}
		client := llm.NewClient(baseURL, apiKey, model, 0, timeout)
		text, err := client.TranscribeASR(ctx, wavBytes)
		s.Dispatch(func() {
			s.AI.VoiceTranscribing = false
			shouldSend := s.AI.VoicePendingSend
			s.AI.VoicePendingSend = false
			s.AI.voiceCancel = nil
			if err != nil {
				if errors.Is(err, context.Canceled) {
					return
				}
				s.AI.VoiceError = err.Error()
				s.Toast(err.Error())
				return
			}
			spoken := strings.TrimSpace(text)
			if spoken == "" {
				s.AI.VoiceError = "未识别到语音内容"
				s.Toast("未识别到语音内容")
				return
			}
			cur := strings.TrimSpace(s.AI.Input)
			if cur == "" {
				s.AI.Input = spoken
			} else {
				s.AI.Input = cur + " " + spoken
			}
			if shouldSend {
				s.SendAIMessage(s.AI.Input)
			}
		})
	}()
}

// CancelAIVoice 取消正在进行的录音或语音转写。
func (s *State) CancelAIVoice() {
	if s.AI.voiceRec != nil {
		rec := s.AI.voiceRec
		s.AI.voiceRec = nil
		go rec.Cancel()
	}
	if s.AI.voiceCancel != nil {
		s.AI.voiceCancel()
		s.AI.voiceCancel = nil
	}
	s.AI.VoiceListening = false
	s.AI.VoiceTranscribing = false
	s.AI.VoicePendingSend = false
	s.AI.VoiceElapsedSec = 0
	s.AI.VoiceAmplitude = 0
	s.AI.VoiceError = ""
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
		if err := s.saveSharedAI(s.Config.LLM, s.Config.Assist()); err != nil {
			s.Toast("保存 AI 授权失败：" + err.Error())
		}
	}
}

// ClearAIKey 清空本地保存的 API Key 并持久化。
func (s *State) ClearAIKey() {
	s.Settings.AIAPIKey = ""
	if err := s.SaveSettings(); err != nil {
		s.Toast("清除 API Key 失败：" + err.Error())
	}
}

// ResetAISettings 恢复 AI 配置默认值（保留当前教务地址与主题）。
func (s *State) ResetAISettings() {
	def := config.DefaultDesktopAI()
	s.Settings.AIEnabled = def.Enabled
	s.Settings.AIConsent = def.Consent
	s.Settings.AIBaseURL = def.BaseURL
	s.Settings.AIModel = def.Model
	s.Settings.AIAPIKey = ""
	s.Settings.AITemperature = def.Temperature
	s.Settings.AIMaxToolRounds = def.MaxToolRounds
	s.Settings.AITimeoutSecond = def.TimeoutSeconds
	s.Settings.AISendProfile = def.SendProfile
	// 登录辅助开关（自动填充 / 静默登录）不属于 AI 设置，恢复 AI 默认值时不动它们
	if err := s.SaveSettings(); err != nil {
		s.Toast("恢复 AI 默认配置失败：" + err.Error())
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
	// 流式期间生成的提案先绑定即将落库的助手消息 ID，完成后即可渲染在对应回复下方。
	assistantID := fmt.Sprintf("a-%d", s.AI.nextMsgSeq+1)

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
		chatToolDefinitions(tools, s.Config.LLM.SendProfile),
		llm.SystemPromptForLocale(s.Locale())+s.T("desktop.ai.proposalHint"),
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
					s.queueAIProposal(rec, account, assistantID, ev.ProposalJSON)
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
			if err != nil {
				content := s.AI.StreamContent
				if content != "" {
					target.Messages = append(target.Messages, ChatMessage{
						ID:        assistantID,
						Role:      "assistant",
						Content:   content,
						Reasoning: s.AI.StreamReasoning,
						Tools:     append([]ToolCallStatus(nil), s.AI.StreamTools...),
					})
					s.AI.nextMsgSeq++
				} else {
					// 没有可挂载的助手消息时，让提案回到会话末尾，避免卡片消失。
					for i := range target.Proposals {
						if target.Proposals[i].MessageID == assistantID {
							target.Proposals[i].MessageID = ""
						}
					}
				}
				s.AI.nextMsgSeq++
				target.Messages = append(target.Messages, ChatMessage{
					ID:      fmt.Sprintf("e-%d", s.AI.nextMsgSeq),
					Role:    "error",
					Content: "请求中断：" + err.Error(),
				})
			} else {
				s.AI.nextMsgSeq++
				target.Messages = append(target.Messages, ChatMessage{
					ID:        assistantID,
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

// SolveLoginCaptcha 用内嵌模型在本机异步识别当前验证码图片并自动填充；
// 与 Web / TUI / Android 一致，通过 CheckCaptcha 校验并在低置信度或校验失败时最多重试 captcha.MaxAttempts 次。
func (s *State) SolveLoginCaptcha() {
	if s.Login.SolvingCaptcha || s.ConnectionChangeLocked() {
		return
	}
	if !s.LoginCaptchaReady() {
		s.Login.Error = "请先加载验证码图片"
		return
	}

	imgCopy := append([]byte(nil), s.Login.CaptchaBytes...)
	seq, typed, base := s.Login.captchaSeq, s.Login.Captcha, s.Campus.BaseURL()
	ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
	s.Login.solveCancel = cancel
	s.Login.SolvingCaptcha = true
	s.Login.Error = ""
	s.Login.StatusText = "正在识别验证码…"

	s.runAsync(func() {
		defer cancel()
		raw := imgCopy
		var lastErr error
		var code string
		for attempt := 0; attempt < captcha.MaxAttempts; attempt++ {
			if ctx.Err() != nil {
				return
			}
			if attempt > 0 {
				nextRaw, err := s.Campus.Captcha(ctx)
				if err != nil {
					lastErr = err
					continue
				}
				bmp, err := ui.DecodeBitmap(nextRaw)
				if err != nil || bmp == nil {
					if err != nil {
						lastErr = err
					}
					continue
				}
				raw = nextRaw
				rawCopy := append([]byte(nil), nextRaw...)
				s.Dispatch(func() {
					if seq != s.Login.captchaSeq || base != s.Campus.BaseURL() {
						return
					}
					s.Login.CaptchaBytes, s.Login.CaptchaBitmap, s.Login.CaptchaBase = rawCopy, bmp, base
					s.Login.CaptchaError = ""
				})
			}
			c, err := captcha.Recognize(raw)
			if err != nil || c == "" {
				lastErr = err
				continue
			}
			if !s.Campus.CheckCaptcha(ctx, c) {
				lastErr = errors.New("验证码校验未通过")
				continue
			}
			code = c
			lastErr = nil
			break
		}
		s.Dispatch(func() {
			if seq != s.Login.captchaSeq {
				return
			}
			s.Login.solveCancel = nil
			s.Login.SolvingCaptcha = false
			s.Login.StatusText = ""
			if code == "" {
				if lastErr != nil {
					s.Login.Error = "自动识别验证码失败：" + lastErr.Error()
				} else {
					s.Login.Error = fmt.Sprintf("自动识别验证码失败（已尝试 %d 次），请手动输入", captcha.MaxAttempts)
				}
				return
			}
			if s.Login.Captcha == typed {
				s.Login.Captcha = code
				s.Toast("验证码已识别，请核对后登录")
			}
		})
	})
}

// silentLoginCredentials 不依赖 AI 配置，只有已启用且本机有可用凭据时才允许静默登录。
func (s *State) silentLoginCredentials() (string, string, bool) {
	if !s.Config.Assist().SilentLogin || s.Campus == nil {
		return "", "", false
	}
	username, password, ok := s.Campus.SavedCredential(s.Snapshot)
	return username, password, ok && username != "" && password != ""
}

// TrySilentLogin 返回是否已启动或正在进行静默登录，供会话过期时决定是否提示手动登录。
func (s *State) TrySilentLogin() bool {
	if s.silentLoginRunning.Load() {
		return true
	}
	if s.DisableIO || s.ConnectionChangeLocked() || s.NavID == "login" || s.QuickLoginOpen || !s.LoginTransportReady() {
		return false
	}
	username, password, ok := s.silentLoginCredentials()
	if !ok {
		return false
	}
	if !s.silentLoginRunning.CompareAndSwap(false, true) {
		return true
	}
	go func() {
		defer s.silentLoginRunning.Store(false)

		// 在后台验证会话，避免阻塞 UI 启动或主线程；若会话已明确过期或无 Cookie，直接重登。
		if !s.Snapshot.SessionExpired() && s.Campus.Status().HasSession {
			checkCtx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
			err := s.Campus.VerifySession(checkCtx)
			cancel()
			if err == nil {
				return
			}
			// aTrust VPN 未连接/已过期时不尝试静默重登教务
			if errors.Is(err, campus.ErrVPNExpired) {
				return
			}
			// 仅当纯网络超时/连接错误时暂不覆盖本地有效会话；其余会话异常均尝试静默重登。
			if !errors.Is(err, campus.ErrSessionExpired) && errors.Is(err, context.DeadlineExceeded) {
				return
			}
		}

		const silentLoginMaxAttempts = captcha.MaxAttempts
		for attempt := 0; attempt < silentLoginMaxAttempts; attempt++ {
			ctx, cancel := context.WithTimeout(context.Background(), 40*time.Second)
			raw, err := s.Campus.Captcha(ctx)
			if err != nil {
				cancel()
				if errors.Is(err, campus.ErrVPNExpired) {
					return
				}
				continue
			}
			code, err := captcha.Recognize(raw)
			if err != nil || code == "" {
				cancel()
				continue
			}
			// 与 Android 端一致：先让教务校验验证码，避免用必然失效的验证码尝试登录。
			if !s.Campus.CheckCaptcha(ctx, code) {
				cancel()
				continue
			}
			res, err := s.Campus.Login(ctx, campus.LoginRequest{
				Username: username,
				Password: password,
				Captcha:  code,
				Remember: true,
			})
			cancel()
			if err != nil {
				if errors.Is(err, campus.ErrVPNExpired) ||
					strings.Contains(err.Error(), "学号") || strings.Contains(err.Error(), "密码") ||
					strings.Contains(err.Error(), "账号") || strings.Contains(err.Error(), "不存在") ||
					strings.Contains(err.Error(), "锁定") || strings.Contains(err.Error(), "不一致") {
					return
				}
				continue
			}
			s.Dispatch(func() {
				s.Syncing = true
				s.SyncError = ""
			})
			syncCtx, syncCancel := context.WithTimeout(context.Background(), 90*time.Second)
			_, syncErr := s.Campus.Sync(syncCtx, campus.SyncOptions{Account: res.StudentNumber})
			syncCancel()
			s.Dispatch(func() {
				s.Syncing = false
				s.Login.Username = username
				s.Login.Password = password
				s.Login.Remember = true
				s.Login.Error = ""
				s.QuickLoginOpen = false
				s.QuickLoginPrompted = false
				s.Classroom.QuickLoginOpen = false
				s.Classroom.QuickLoginPrompted = false
				if syncErr != nil {
					s.SyncError = syncErr.Error()
					s.LastSyncNote = "静默登录成功，但自动同步失败：" + syncErr.Error()
				} else {
					s.LastSyncNote = "静默登录成功，已自动同步教务数据"
				}
				s.ReloadSnapshot()
				s.Browser.SyncAcademicSession()
				s.RefreshCLIStatus()
				// 静默登录成功后刷新当前页面依赖的数据，而不是把用户强制带回概览。
				s.refreshCurrentPageAfterLogin()
			})
			return
		}
	}()
	return true
}

// refreshCurrentPageAfterLogin 在登录/静默登录成功后刷新当前页面依赖的数据与错误状态。
func (s *State) refreshCurrentPageAfterLogin() {
	switch s.NavID {
	case "portal":
		s.Portal.Downloads = LoadState[[]campus.PortalDownloadGroup]{}
		s.FetchPortalDownloads()
	case "profile":
		s.ProfilePhoto = LoadState[[]byte]{}
		s.ProfileBitmap = nil
		s.FetchProfilePhoto()
	case "academic":
		if s.Academic.SubTab == 1 {
			s.SkillTests = LoadState[campus.SkillTestScores]{}
			s.FetchSkillTests()
		}
	case "classrooms":
		s.Classroom.Options.Error = ""
		s.FetchClassroomOptions()
	case "evaluation":
		s.Evaluation.Tasks.Error = ""
		s.FetchEvaluations()
	case "courses":
		if s.CourseSearch.Mode == 1 && strings.TrimSpace(s.CourseSearch.Keyword) != "" {
			s.CourseSearch.Results.Error = ""
			s.SearchCourses()
		}
	}
	s.Navigate(s.NavID)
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
		if len(rec.Messages) == 0 && len(rec.History) == 0 && len(rec.Proposals) == 0 {
			continue
		}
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
