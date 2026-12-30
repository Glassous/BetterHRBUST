package screens

import (
	"context"
	"encoding/json"
	"fmt"
	"strings"
	"time"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"
	"charm.land/glamour/v2"

	"github.com/Glassous/BetterHRBUST/core/llm"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

// chatRole 是对话条目类型。
type chatRole int

const (
	roleUser chatRole = iota
	roleAssistant
	roleTool
	roleError
	roleNotice
	roleProposal
)

// chatEntry 是一条对话记录。
type chatEntry struct {
	role chatRole
	text string
	// rendered 是最终渲染结果（Markdown 已格式化）。
	rendered string
	// pending 表示仍在流式输出。
	pending  bool
	proposal *query.TimetableProposal
}

// Chat 是 AI 对话抽屉。
//
// 与普通页面不同，它的数据不来自本地缓存，而是来自用户配置的模型服务。
// 但所有工具调用仍走 `internal/query`，因此模型看到的数字与界面完全一致。
type Chat struct {
	ui.Base
	deps ui.Deps

	client  *llm.Client
	session *llm.Session

	entries   []chatEntry
	input     string
	streaming bool
	round     int
	offset    int
	lastErr   string

	sessions        []llm.StoredSession
	activeSessionID string
	showHistory     bool
	historyCursor   int

	cancel context.CancelFunc

	keys struct {
		Send    key.Binding
		Clear   key.Binding
		History key.Binding
		Cancel  key.Binding
		Scroll  key.Binding
	}
}

// NewChat 构造对话抽屉。
func NewChat(deps ui.Deps) ui.Screen {
	loc := deps.Locale()
	chat := &Chat{deps: deps}
	chat.ScreenID = "chat"
	chat.ScreenTitle = i18n.Text(loc, "AI 对话", "AI Chat")
	chat.keys.Send = key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", i18n.Text(loc, "发送", "Send")))
	chat.keys.Clear = key.NewBinding(key.WithKeys("ctrl+n"), key.WithHelp("ctrl+n", i18n.Text(loc, "新对话", "New")))
	chat.keys.History = key.NewBinding(key.WithKeys("ctrl+h"), key.WithHelp("ctrl+h", i18n.Text(loc, "历史", "History")))
	chat.keys.Cancel = key.NewBinding(key.WithKeys("ctrl+x"), key.WithHelp("ctrl+x", i18n.Text(loc, "中断", "Stop")))
	chat.keys.Scroll = key.NewBinding(key.WithKeys("pgup", "pgdown"), key.WithHelp("pgup/pgdn", i18n.Text(loc, "翻看", "Scroll")))
	if deps.Service != nil && deps.Service.Snapshot != nil {
		chat.sessions = llm.LoadChatSessions(deps.Service.Snapshot.Dir)
		if len(chat.sessions) > 0 {
			chat.loadStoredSession(chat.sessions[0])
		}
	}
	return chat
}

// Init 在配置齐全时准备客户端。
func (s *Chat) Init() tea.Cmd {
	s.ensureClient()
	return nil
}

// ensureClient 依据配置创建客户端与会话。
func (s *Chat) ensureClient() bool {
	ready, _ := s.deps.Config.Ready(nil)
	if !ready {
		return false
	}
	if s.session != nil {
		return true
	}
	settings := s.deps.Config.LLM
	if s.deps.Toolset == nil {
		return false
	}
	s.client = llm.NewClient(
		settings.BaseURL,
		s.deps.Config.ResolvedAPIKey(nil),
		settings.Model,
		settings.Temperature,
		time.Duration(settings.TimeoutSecond)*time.Second,
	)

	definitions := s.deps.Toolset.Definitions()
	if !settings.SendProfile {
		// 关闭「发送学籍」时直接把工具从定义里摘掉：
		// 模型看不到 query_profile，也就不可能调用它。
		filtered := definitions[:0:0]
		for _, definition := range definitions {
			if definition.Function.Name == "query_profile" {
				continue
			}
			filtered = append(filtered, definition)
		}
		definitions = filtered
	}

	tools := make([]llm.Tool, 0, len(definitions))
	for _, definition := range definitions {
		tools = append(tools, llm.Tool{
			Type: definition.Type,
			Function: llm.ToolFunction{
				Name:        definition.Function.Name,
				Description: definition.Function.Description,
				Parameters:  definition.Function.Parameters,
			},
		})
	}

	s.session = llm.NewSession(s.client, s.deps.Toolset, tools,
		llm.SystemPromptForLocale(s.deps.Locale()), settings.MaxToolRounds)
	if s.activeSessionID != "" {
		for _, item := range s.sessions {
			if item.ID == s.activeSessionID && len(item.History) > 0 {
				s.session.LoadHistory(item.History)
				break
			}
		}
	}
	return true
}

// Update 处理消息。
func (s *Chat) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	switch typed := msg.(type) {
	case ui.DrawerEventMsg:
		s.applyEvent(typed.Event)
		return s, nil
	case ui.DrawerDoneMsg:
		s.finish(typed.Err)
		return s, nil
	case tea.KeyPressMsg:
		return s.handleKey(typed)
	}
	return s, nil
}

// applyEvent 把流式事件写入条目。
func (s *Chat) applyEvent(event llm.Event) {
	switch event.Kind {
	case llm.EventRound:
		s.round = event.Round
	case llm.EventText:
		s.appendStream(event.Text)
	case llm.EventReasoning:
		// 推理过程不写入历史，只在界面上以弱化文本显示。
		s.appendReasoning(event.Text)
	case llm.EventToolStart:
		s.entries = append(s.entries, chatEntry{role: roleTool, text: i18n.Text(s.deps.Locale(), "调用 ", "Calling ") + event.Text, pending: true})
	case llm.EventToolEnd:
		for index := len(s.entries) - 1; index >= 0; index-- {
			if s.entries[index].role == roleTool && s.entries[index].pending {
				s.entries[index].text = event.Text
				s.entries[index].pending = false
				break
			}
		}
	case llm.EventProposal:
		var prop query.TimetableProposal
		if json.Unmarshal(event.ProposalJSON, &prop) == nil && prop.ID != "" {
			s.entries = append(s.entries, chatEntry{
				role:     roleProposal,
				text:     prop.Title,
				proposal: &prop,
			})
		}
	}
	s.scrollToBottom()
}

// appendStream 追加正文增量。
func (s *Chat) appendStream(delta string) {
	if len(s.entries) == 0 || s.entries[len(s.entries)-1].role != roleAssistant ||
		!s.entries[len(s.entries)-1].pending {
		s.entries = append(s.entries, chatEntry{role: roleAssistant, pending: true})
	}
	last := &s.entries[len(s.entries)-1]
	last.text += delta
	last.rendered = ""
	s.streaming = true
}

// appendReasoning 追加推理增量（与正文分开呈现）。
func (s *Chat) appendReasoning(delta string) {
	if len(s.entries) == 0 || s.entries[len(s.entries)-1].role != roleNotice ||
		!s.entries[len(s.entries)-1].pending {
		s.entries = append(s.entries, chatEntry{role: roleNotice, pending: true, text: "思考中…"})
		return
	}
	s.streaming = true
}

// finish 结束本轮对话。
func (s *Chat) finish(err error) {
	s.streaming = false
	s.round = 0

	kept := make([]chatEntry, 0, len(s.entries))
	for _, entry := range s.entries {
		// 推理占位只在生成期间有意义，结束后丢弃。
		if entry.role == roleNotice && entry.text == "思考中…" {
			continue
		}
		entry.pending = false
		kept = append(kept, entry)
	}
	s.entries = kept

	if err != nil {
		s.lastErr = err.Error()
		s.entries = append(s.entries, chatEntry{role: roleError, text: err.Error()})
	}

	// 完成后再渲染 Markdown：流式期间保持纯文本，避免每帧重排版。
	dark := s.deps.Themes.Get().Dark
	for index := range s.entries {
		if s.entries[index].role == roleAssistant && s.entries[index].rendered == "" {
			s.entries[index].rendered = renderMarkdown(
				s.entries[index].text, s.markdownWidth(), dark)
		}
	}
	s.persistActiveSession()
	s.scrollToBottom()
}

func (s *Chat) dataDir() string {
	if s.deps.Service != nil && s.deps.Service.Snapshot != nil {
		return s.deps.Service.Snapshot.Dir
	}
	return ""
}

func (s *Chat) persistActiveSession() {
	dir := s.dataDir()
	if dir == "" || len(s.entries) == 0 {
		return
	}
	storedEntries := make([]llm.StoredChatEntry, 0, len(s.entries))
	title := "新对话"
	foundTitle := false
	for _, e := range s.entries {
		if e.role == roleNotice {
			continue
		}
		if !foundTitle && e.role == roleUser && strings.TrimSpace(e.text) != "" {
			t := strings.Join(strings.Fields(e.text), " ")
			if len([]rune(t)) > 24 {
				t = string([]rune(t)[:24]) + "…"
			}
			title = t
			foundTitle = true
		}
		var propRaw json.RawMessage
		if e.proposal != nil {
			propRaw, _ = json.Marshal(e.proposal)
		}
		storedEntries = append(storedEntries, llm.StoredChatEntry{
			Role:         roleToStr(e.role),
			Text:         e.text,
			ProposalJSON: propRaw,
		})
	}
	if len(storedEntries) == 0 {
		return
	}
	if s.activeSessionID == "" {
		s.activeSessionID = fmt.Sprintf("tui_%d", time.Now().UnixNano())
	}
	var history []llm.Message
	if s.session != nil {
		history = s.session.History()
	}
	rec := llm.StoredSession{
		ID:        s.activeSessionID,
		Title:     title,
		UpdatedAt: time.Now().UnixMilli(),
		Entries:   storedEntries,
		History:   history,
	}
	next := make([]llm.StoredSession, 0, len(s.sessions)+1)
	next = append(next, rec)
	for _, old := range s.sessions {
		if old.ID != s.activeSessionID {
			next = append(next, old)
		}
	}
	s.sessions = next
	_ = llm.SaveChatSessions(dir, next)
}

func (s *Chat) loadStoredSession(item llm.StoredSession) {
	s.activeSessionID = item.ID
	s.session = nil
	s.entries = make([]chatEntry, 0, len(item.Entries))
	dark := false
	if s.deps.Themes != nil {
		dark = s.deps.Themes.Get().Dark
	}
	for _, se := range item.Entries {
		r := strToRole(se.Role)
		ce := chatEntry{role: r, text: se.Text}
		if r == roleAssistant {
			ce.rendered = renderMarkdown(se.Text, s.markdownWidth(), dark)
		}
		if len(se.ProposalJSON) > 0 {
			var p query.TimetableProposal
			if json.Unmarshal(se.ProposalJSON, &p) == nil {
				ce.proposal = &p
			}
		}
		s.entries = append(s.entries, ce)
	}
	s.scrollToBottom()
}

func roleToStr(r chatRole) string {
	switch r {
	case roleUser:
		return "user"
	case roleAssistant:
		return "assistant"
	case roleTool:
		return "tool"
	case roleError:
		return "error"
	case roleProposal:
		return "proposal"
	default:
		return "notice"
	}
}

func strToRole(s string) chatRole {
	switch s {
	case "user":
		return roleUser
	case "assistant":
		return roleAssistant
	case "tool":
		return roleTool
	case "error":
		return roleError
	case "proposal":
		return roleProposal
	default:
		return roleNotice
	}
}

// handleKey 处理按键。
func (s *Chat) handleKey(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	if s.showHistory {
		switch msg.String() {
		case "ctrl+h", "esc":
			s.showHistory = false
			return s, nil
		case "up", "k":
			if s.historyCursor > 0 {
				s.historyCursor--
			}
			return s, nil
		case "down", "j":
			if s.historyCursor < len(s.sessions)-1 {
				s.historyCursor++
			}
			return s, nil
		case "enter":
			if s.historyCursor >= 0 && s.historyCursor < len(s.sessions) {
				s.loadStoredSession(s.sessions[s.historyCursor])
				s.showHistory = false
			}
			return s, nil
		case "d", "delete":
			if s.historyCursor >= 0 && s.historyCursor < len(s.sessions) {
				delID := s.sessions[s.historyCursor].ID
				next := make([]llm.StoredSession, 0, len(s.sessions)-1)
				for _, item := range s.sessions {
					if item.ID != delID {
						next = append(next, item)
					}
				}
				s.sessions = next
				_ = llm.SaveChatSessions(s.dataDir(), next)
				if s.historyCursor >= len(s.sessions) && s.historyCursor > 0 {
					s.historyCursor--
				}
				if s.activeSessionID == delID {
					s.reset()
				}
			}
			return s, nil
		}
		return s, nil
	}

	switch msg.String() {
	case "enter":
		return s.send()
	case "ctrl+n":
		s.reset()
		return s, nil
	case "ctrl+h":
		s.showHistory = !s.showHistory
		s.historyCursor = 0
		return s, nil
	case "ctrl+x":
		if s.cancel != nil {
			s.cancel()
			s.cancel = nil
		}
		return s, nil
	case "y":
		if s.input == "" && s.confirmPendingProposal(true) {
			return s, nil
		}
	case "n":
		if s.input == "" && s.confirmPendingProposal(false) {
			return s, nil
		}
	case "pgup":
		s.offset -= maxInt(1, s.Height/2)
		if s.offset < 0 {
			s.offset = 0
		}
		return s, nil
	case "pgdown":
		s.offset += maxInt(1, s.Height/2)
		return s, nil
	case "backspace":
		runes := []rune(s.input)
		if len(runes) > 0 {
			s.input = string(runes[:len(runes)-1])
		}
		return s, nil
	}
	if text := msg.String(); len([]rune(text)) == 1 {
		s.input += text
	}
	return s, nil
}

// send 发起一轮对话。
func (s *Chat) send() (ui.Screen, tea.Cmd) {
	if s.streaming {
		return s, nil
	}
	prompt := strings.TrimSpace(s.input)
	if prompt == "" {
		return s, nil
	}
	if !s.ensureClient() {
		_, reason := s.deps.Config.Ready(nil)
		s.entries = append(s.entries, chatEntry{role: roleError, text: reason})
		return s, nil
	}

	s.input = ""
	s.entries = append(s.entries, chatEntry{role: roleUser, text: prompt})
	s.streaming = true
	s.scrollToBottom()

	ctx, cancel := context.WithCancel(context.Background())
	s.cancel = cancel
	session := s.session
	emit := s.deps.Emit

	return s, func() tea.Msg {
		go func() {
			err := session.Ask(ctx, prompt, func(event llm.Event) {
				emit(ui.DrawerEventMsg{Event: event})
			})
			cancel()
			emit(ui.DrawerDoneMsg{Err: err})
		}()
		return nil
	}
}

// reset 清空对话并开启新会话。
func (s *Chat) reset() {
	if s.cancel != nil {
		s.cancel()
		s.cancel = nil
	}
	s.activeSessionID = ""
	s.entries = nil
	s.session = nil
	s.client = nil
	s.streaming = false
	s.offset = 0
	s.lastErr = ""
}

func (s *Chat) confirmPendingProposal(accept bool) bool {
	for idx := len(s.entries) - 1; idx >= 0; idx-- {
		p := s.entries[idx].proposal
		if s.entries[idx].role == roleProposal && p != nil && p.Status == "pending" {
			if accept {
				if err := query.ApplyTimetableProposal(p, s.deps.Service.Snapshot); err != nil {
					s.entries = append(s.entries, chatEntry{role: roleError, text: "写入课表失败：" + err.Error()})
					return true
				}
				p.Status = "applied"
				s.entries = append(s.entries, chatEntry{role: roleNotice, text: "已写入课表：" + p.Title})
			} else {
				p.Status = "cancelled"
			}
			s.persistActiveSession()
			s.scrollToBottom()
			return true
		}
	}
	return false
}

// scrollToBottom 取消滚动偏移，跟随最新内容。
func (s *Chat) scrollToBottom() { s.offset = 0 }

// markdownWidth 返回 Markdown 渲染宽度。
func (s *Chat) markdownWidth() int {
	width := s.Width - 4
	if width < 20 {
		width = 20
	}
	return width
}

// WantsInput 抽屉始终接管输入。
func (s *Chat) WantsInput() bool { return true }

// Keys 返回抽屉按键。
func (s *Chat) Keys() []key.Binding {
	return []key.Binding{s.keys.Send, s.keys.Clear, s.keys.History, s.keys.Cancel}
}

// View 渲染抽屉。
func (s *Chat) View() string {
	th := s.deps.Themes.Get()
	if ready, reason := s.deps.Config.Ready(nil); !ready {
		return s.renderSetup(th, reason)
	}

	lines := make([]string, 0, s.Height)
	lines = append(lines, s.renderHeader(th))
	lines = append(lines, components.Divider(th, s.Width))

	body := s.renderEntries(th)
	lines = append(lines, body...)

	// 输入行固定在底部。
	for len(lines) < s.Height-2 {
		lines = append(lines, "")
	}
	if len(lines) > s.Height-2 {
		lines = lines[:s.Height-2]
	}
	lines = append(lines, components.Divider(th, s.Width))
	lines = append(lines, s.renderInput(th))
	return strings.Join(lines, "\n")
}

// renderHeader 渲染抽屉标题栏。
func (s *Chat) renderHeader(th theme.Theme) string {
	loc := s.deps.Locale()
	state := th.SubtleStyle().Render(i18n.Text(loc, "就绪", "Ready"))
	if s.streaming {
		round := ""
		if s.round > 0 {
			round = i18n.Textf(loc, " 第 %d 轮", " Round %d", s.round)
		}
		state = th.LevelColorStyle("info").Render(i18n.Text(loc, "生成中", "Generating") + round)
	}
	turns := 0
	if s.session != nil {
		turns = s.session.Turns()
	}
	right := i18n.Textf(loc, "%d 轮对话", "%d turns", turns)
	return " " + th.Title().Render(i18n.Text(loc, "AI 对话", "AI Chat")) + "  " + state +
		th.SubtleStyle().Render("   "+right)
}

// renderInput 渲染输入行。
func (s *Chat) renderInput(th theme.Theme) string {
	loc := s.deps.Locale()
	if s.streaming {
		return " " + th.LevelColorStyle("info").Render(th.Glyphs.Cursor) +
			th.SubtleStyle().Render(i18n.Text(loc, " 正在生成…  ctrl+x 中断", " Generating…  ctrl+x Stop"))
	}
	prompt := " " + th.Title().Render(th.Glyphs.Prompt+" ")
	if s.input == "" {
		return prompt + th.SubtleStyle().Render(i18n.Text(loc,
			"enter 发送 · ctrl+n 新对话 · ctrl+h 历史",
			"enter Send · ctrl+n New · ctrl+h History"))
	}
	return components.Truncate(prompt+th.Body().Render(s.input)+th.Title().Render(th.Glyphs.Cursor), s.Width)
}

// renderEntries 渲染对话记录，并应用滚动偏移。
func (s *Chat) renderEntries(th theme.Theme) []string {
	loc := s.deps.Locale()
	if s.showHistory {
		out := []string{
			" " + th.Title().Render(i18n.Text(loc, "历史对话", "Chat History")) +
				th.SubtleStyle().Render(i18n.Text(loc,
					"  (↑/↓ 选择 · enter 切换 · d 删除 · esc 关闭)",
					"  (↑/↓ Select · enter Open · d Delete · esc Close)")),
			"",
		}
		if len(s.sessions) == 0 {
			out = append(out, "  "+th.MutedStyle().Render(i18n.Text(loc, "暂无历史对话", "No saved chats")))
			return out
		}
		for i, item := range s.sessions {
			prefix := "  "
			style := th.Body()
			if i == s.historyCursor {
				prefix = "> "
				style = th.SelectedRow()
			}
			activeMark := ""
			if item.ID == s.activeSessionID {
				activeMark = i18n.Text(loc, " [当前]", " [active]")
			}
			out = append(out, " "+style.Render(components.Truncate(prefix+item.Title+activeMark, maxInt(16, s.Width-4))))
		}
		return out
	}

	if len(s.entries) == 0 {
		if i18n.IsEn(loc) {
			return []string{
				"",
				th.SubtleStyle().Render("  Try asking:"),
				th.MutedStyle().Render("  · How many credits do I still need this semester?"),
				th.MutedStyle().Render("  · What classes and exams do I have next week?"),
				th.MutedStyle().Render("  · Any failed courses or probation risk?"),
				th.MutedStyle().Render("  · Do I meet the degree GPA requirement?"),
				"",
				th.SubtleStyle().Render("  Tool calls read local cache, matching all views."),
			}
		}
		return []string{
			"",
			th.SubtleStyle().Render("  试着问："),
			th.MutedStyle().Render("  · 我这学期还有多少学分没修完？"),
			th.MutedStyle().Render("  · 下周有哪些课和考试？"),
			th.MutedStyle().Render("  · 有哪些挂科，会不会触发留降级？"),
			th.MutedStyle().Render("  · 我的学位绩点达标了吗？"),
			"",
			th.SubtleStyle().Render("  工具调用会读取本地缓存，数字与页面完全一致。"),
		}
	}

	lines := make([]string, 0, len(s.entries)*3)
	for _, entry := range s.entries {
		lines = append(lines, s.renderEntry(th, entry)...)
		lines = append(lines, "")
	}

	// 从底部向上取可见区间。
	available := s.Height - 6
	if available < 3 {
		available = 3
	}
	if s.offset > 0 {
		end := len(lines) - s.offset
		if end < 0 {
			end = 0
		}
		start := end - available
		if start < 0 {
			start = 0
		}
		return lines[start:end]
	}
	if len(lines) > available {
		return lines[len(lines)-available:]
	}
	return lines
}

// renderEntry 渲染单条对话。
func (s *Chat) renderEntry(th theme.Theme, entry chatEntry) []string {
	loc := s.deps.Locale()
	switch entry.role {
	case roleUser:
		head := " " + th.Title().Render(i18n.Text(loc, "你", "You"))
		body := components.Wrap(entry.text, maxInt(16, s.Width-4))
		out := []string{head}
		for _, line := range body {
			out = append(out, "   "+th.Body().Render(line))
		}
		return out
	case roleTool:
		glyph := th.Glyphs.Check
		level := "ok"
		if entry.pending {
			glyph = "·"
			level = "info"
		}
		return []string{" " + th.LevelColorStyle(level).Render(glyph) +
			th.SubtleStyle().Render(" "+components.Truncate(entry.text, maxInt(10, s.Width-4)))}
	case roleError:
		body := components.Wrap(entry.text, maxInt(16, s.Width-4))
		out := []string{" " + th.LevelColorStyle("fail").Render(th.Glyphs.Cross+i18n.Text(loc, " 出错了", " Error"))}
		for _, line := range body {
			out = append(out, "   "+th.LevelColorStyle("fail").Render(line))
		}
		return out
	case roleNotice:
		return []string{" " + th.SubtleStyle().Render("· "+entry.text)}
	case roleProposal:
		if entry.proposal == nil {
			return nil
		}
		p := entry.proposal
		statusLabel := i18n.Text(loc, "[y] 确认写入课表  [n] 取消", "[y] Apply to timetable  [n] Cancel")
		level := "info"
		if p.Status == "applied" {
			statusLabel = i18n.Text(loc, "✓ 已写入课表", "✓ Applied to timetable")
			level = "ok"
		} else if p.Status == "cancelled" {
			statusLabel = i18n.Text(loc, "已取消", "Cancelled")
			level = "warn"
		}
		return []string{
			" " + th.Heading().Render(i18n.Text(loc, "┌ 课表变更确认 · ", "┌ Timetable change · ")+p.Title),
			" " + th.Body().Render("│ "+components.Truncate(p.Summary, maxInt(16, s.Width-6))),
			" " + th.LevelColorStyle(level).Render("└ "+statusLabel),
		}
	default:
		head := " " + th.Heading().Render(i18n.Text(loc, "助手", "Assistant"))
		if entry.pending {
			head += th.SubtleStyle().Render(i18n.Text(loc, "  输出中…", "  Streaming…"))
		}
		out := []string{head}
		content := entry.rendered
		if content == "" {
			content = entry.text
		}
		for _, line := range strings.Split(content, "\n") {
			out = append(out, " "+line)
		}
		return out
	}
}

// renderSetup 在未配置时给出引导卡片。
func (s *Chat) renderSetup(th theme.Theme, reason string) string {
	loc := s.deps.Locale()
	var lines []string
	if i18n.IsEn(loc) {
		lines = []string{
			"",
			" " + th.Title().Render("AI Chat is not ready"),
			"",
			" " + th.Body().Render(reason),
			"",
			" " + th.MutedStyle().Render("Complete these 3 steps in Settings (press ,):"),
			" " + th.MutedStyle().Render("  1. Set Base URL and Model (OpenAI-compatible)"),
			" " + th.MutedStyle().Render("  2. Set API Key or env "+orDefault(s.deps.Config.LLM.APIKeyEnv, "BETTERHRBUST_LLM_KEY")),
			" " + th.MutedStyle().Render("  3. Enable AI Chat and allow outbound data"),
			"",
			" " + th.SubtleStyle().Render("Examples:"),
			" " + th.SubtleStyle().Render("  DeepSeek   https://api.deepseek.com/v1   deepseek-flash"),
			" " + th.SubtleStyle().Render("  Ollama     http://127.0.0.1:11434/v1     qwen2.5:7b"),
			"",
			" " + th.SubtleStyle().Render("Privacy: Only prompts and tool results are sent;"),
			" " + th.SubtleStyle().Render("ID numbers, phones, emails, and addresses are redacted."),
		}
	} else {
		lines = []string{
			"",
			" " + th.Title().Render("AI 对话尚未就绪"),
			"",
			" " + th.Body().Render(reason),
			"",
			" " + th.MutedStyle().Render("在设置页（按 ,）完成以下三步："),
			" " + th.MutedStyle().Render("  1. 填写接口地址与模型名（OpenAI 兼容协议）"),
			" " + th.MutedStyle().Render("  2. 填写 API Key，或设置环境变量 "+orDefault(s.deps.Config.LLM.APIKeyEnv, "BETTERHRBUST_LLM_KEY")),
			" " + th.MutedStyle().Render("  3. 打开「AI 对话」并同意数据出网"),
			"",
			" " + th.SubtleStyle().Render("支持的示例："),
			" " + th.SubtleStyle().Render("  DeepSeek   https://api.deepseek.com/v1   deepseek-flash"),
			" " + th.SubtleStyle().Render("  Ollama     http://127.0.0.1:11434/v1     qwen2.5:7b"),
			"",
			" " + th.SubtleStyle().Render("隐私：只有提问与工具返回的查询结果会发送；"),
			" " + th.SubtleStyle().Render("证件号、手机号、邮箱、地址始终打码；对话不落盘。"),
		}
	}
	for len(lines) < s.Height {
		lines = append(lines, "")
	}
	if len(lines) > s.Height {
		lines = lines[:s.Height]
	}
	for index, line := range lines {
		lines[index] = components.Truncate(line, s.Width)
	}
	return strings.Join(lines, "\n")
}

// renderMarkdown 用 glamour 渲染 Markdown，失败时退回原文。
//
// 只在消息完成后调用一次：流式期间每帧重排版会把界面拖卡。
func renderMarkdown(text string, width int, dark bool) string {
	style := "dark"
	if !dark {
		style = "light"
	}
	renderer, err := glamour.NewTermRenderer(
		glamour.WithStandardStyle(style),
		glamour.WithWordWrap(width),
		glamour.WithPreservedNewLines(),
	)
	if err != nil {
		return text
	}
	out, err := renderer.Render(text)
	if err != nil {
		return text
	}
	return strings.TrimRight(out, "\n")
}

// ChatFactory 返回创建对话抽屉的工厂，供 cmd 装配。
func ChatFactory() func(ui.Deps) ui.Screen {
	return func(deps ui.Deps) ui.Screen { return NewChat(deps) }
}
