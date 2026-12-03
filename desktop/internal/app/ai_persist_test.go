package app

import (
	"context"
	"encoding/json"
	"path/filepath"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/query"
)

func TestAIProposalAndReasoningPersistAcrossRestart(t *testing.T) {
	dir := t.TempDir()
	cfgPath := filepath.Join(dir, "config.json")
	state := New(Options{DataDir: dir, ConfigPath: cfgPath})
	tools := query.NewToolset(state.Query)
	result, err := tools.Invoke(context.Background(), "propose_add_course",
		json.RawMessage(`{"course_name":"本地实验课","week":4,"day":2,"base_section":3}`))
	if err != nil {
		t.Fatal(err)
	}
	raw, err := json.Marshal(result.(query.ToolResult).Data.(map[string]any)["_proposal"])
	if err != nil {
		t.Fatal(err)
	}
	session := state.ActiveAISession()
	state.queueAIProposal(session, "", "a-1", raw)
	session.Messages = append(session.Messages, ChatMessage{Role: "assistant", Content: "答案", Reasoning: "推理过程"})
	state.persistAISessions()

	reopened := New(Options{DataDir: dir, ConfigPath: cfgPath})
	if len(reopened.ActiveAISession().Messages) != 0 {
		t.Fatalf("expected fresh empty session on startup, got %+v", reopened.ActiveAISession().Messages)
	}
	reopened.SelectAISession(session.ID)
	rec := reopened.ActiveAISession()
	if len(rec.Proposals) != 1 || rec.Proposals[0].Proposal.Status != "pending" {
		t.Fatalf("proposal not restored as pending: %+v", rec.Proposals)
	}
	if len(rec.Messages) != 1 || rec.Messages[0].Reasoning != "推理过程" {
		t.Fatalf("reasoning not restored: %+v", rec.Messages)
	}
	reopened.ConfirmAIProposal(&rec.Proposals[0])
	if rec.Proposals[0].Proposal.Status != "applied" {
		t.Fatalf("confirmation failed: %+v", rec.Proposals[0])
	}
	again := New(Options{DataDir: dir, ConfigPath: cfgPath})
	again.SelectAISession(session.ID)
	if got := again.ActiveAISession().Proposals[0].Proposal.Status; got != "applied" {
		t.Fatalf("applied status not persisted, got %q", got)
	}
}
