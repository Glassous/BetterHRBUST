package llm

import (
	"encoding/json"
	"os"
	"path/filepath"
)

const historyFileName = "ai-chat-sessions.json"
const maxSavedSessions = 30

// StoredChatEntry 是持久化保存的聊天 UI 条目。
type StoredChatEntry struct {
	Role         string          `json:"role"`
	Text         string          `json:"text"`
	Reasoning    string          `json:"reasoning,omitempty"`
	ProposalJSON json.RawMessage `json:"proposal,omitempty"`
}

// StoredSession 是一段持久化保存的 AI 对话。
type StoredSession struct {
	ID        string            `json:"id"`
	Title     string            `json:"title"`
	UpdatedAt int64             `json:"updatedAt"`
	Entries   []StoredChatEntry `json:"entries"`
	History   []Message         `json:"history"`
	// Proposals 是会话级课表提案卡片（app.AIProposal 的 JSON），重启后可继续确认。
	Proposals []json.RawMessage `json:"proposals,omitempty"`
}

// LoadChatSessions 从 dataDir 读取历史会话列表。
func LoadChatSessions(dataDir string) []StoredSession {
	if dataDir == "" {
		return nil
	}
	raw, err := os.ReadFile(filepath.Join(dataDir, historyFileName))
	if err != nil {
		return nil
	}
	var list []StoredSession
	if json.Unmarshal(raw, &list) != nil {
		return nil
	}
	return list
}

// SaveChatSessions 保存历史会话列表（最多 30 条）。
func SaveChatSessions(dataDir string, list []StoredSession) error {
	if dataDir == "" {
		return nil
	}
	if len(list) > maxSavedSessions {
		list = list[:maxSavedSessions]
	}
	if err := os.MkdirAll(dataDir, 0o700); err != nil {
		return err
	}
	data, err := json.MarshalIndent(list, "", "  ")
	if err != nil {
		return err
	}
	tmp := filepath.Join(dataDir, historyFileName+".tmp")
	if err := os.WriteFile(tmp, data, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, filepath.Join(dataDir, historyFileName))
}
