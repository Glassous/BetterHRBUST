package app

import (
	"testing"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestHandleDeepLinkRequiresLiveSession(t *testing.T) {
	// 即使本地快照标记为 LoggedIn() == true（离线缓存），未在线核验前也绝不放行。
	snap := model.NewFromPairs(t.TempDir(), map[string]string{
		model.KeySessionFlag: "true",
		model.KeyProfile:     `{"studentNumber":"2023010001"}`,
	})
	s := New(Options{
		Snapshot:  snap,
		DisableIO: true,
	})

	s.HandleDeepLink("betterhrbust://oauth/authorize?client_id=hrbust-nekohub&redirect_uri=https%3A%2F%2Fhrbustnekohub.vodyanitsa.top%2F%23%2Fprofile%3Fsection%3Dverify&state=st1")
	if !s.OAuth.UnauthDialogOpen {
		t.Fatal("expected UnauthDialogOpen to be true when live session cannot be verified")
	}
	if s.OAuth.ConsentDialogOpen {
		t.Fatal("expected ConsentDialogOpen to be false when offline/unauthenticated")
	}
	if s.OAuth.PendingReq == nil || s.OAuth.PendingReq.ClientID != "hrbust-nekohub" {
		t.Fatalf("expected PendingReq to be preserved, got %+v", s.OAuth.PendingReq)
	}

	s.GoToLoginForOAuth()
	if s.OAuth.UnauthDialogOpen {
		t.Fatal("expected UnauthDialogOpen to close after GoToLoginForOAuth")
	}
	if !s.OAuth.WaitingLogin {
		t.Fatal("expected WaitingLogin to be true")
	}
	if s.NavID != "login" {
		t.Fatalf("expected NavID to be login, got %q", s.NavID)
	}

	s.DismissOAuth()
	if s.OAuth.PendingReq != nil || s.OAuth.WaitingLogin {
		t.Fatal("expected DismissOAuth to clear OAuth state")
	}
}
