package oauth

import (
	"crypto/ed25519"
	"crypto/rand"
	"strings"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/campus"
)

func TestParseAuthURLAndScopeFiltering(t *testing.T) {
	raw := "betterhrbust://oauth/authorize?client_id=hrbust-nekohub&redirect_uri=https%3A%2F%2Fhrbustnekohub.vodyanitsa.top%2F%23%2Fprofile%3Fsection%3Dverify&state=abc123&scope=college,real_name,id_card,major"
	req, err := ParseAuthURL(raw)
	if err != nil {
		t.Fatalf("ParseAuthURL failed: %v", err)
	}
	if req.ClientID != "hrbust-nekohub" {
		t.Fatalf("unexpected client_id: %q", req.ClientID)
	}
	if req.State != "abc123" {
		t.Fatalf("unexpected state: %q", req.State)
	}
	joined := strings.Join(req.Scopes, ",")
	if joined != "student_id,college,major" {
		t.Fatalf("expected filtered scopes student_id,college,major, got %q", joined)
	}
}

func TestParseAuthURLRejectsUnsafeRedirect(t *testing.T) {
	raw := "betterhrbust://oauth/authorize?client_id=test&redirect_uri=javascript:alert(1)"
	if _, err := ParseAuthURL(raw); err == nil {
		t.Fatal("expected error for javascript: redirect_uri")
	}
}

func TestIsTrustedRedirectURI(t *testing.T) {
	trusted := []string{"https://hrbustnekohub.vodyanitsa.top"}
	if err := IsTrustedRedirectURI("https://hrbustnekohub.vodyanitsa.top/#/profile", trusted); err != nil {
		t.Fatalf("expected trusted origin to pass: %v", err)
	}
	if err := IsTrustedRedirectURI("http://localhost:5173/#/profile", trusted); err == nil {
		t.Fatal("localhost must no longer be trusted")
	}
	if err := IsTrustedRedirectURI("http://hrbustnekohub.vodyanitsa.top/", trusted); err == nil {
		t.Fatal("plain http must be rejected")
	}
	if err := IsTrustedRedirectURI("https://evil.example.com/cb", trusted); err == nil {
		t.Fatal("expected untrusted origin to be rejected")
	}
}

func TestBuildCallbackURLWithHashRoute(t *testing.T) {
	got, err := BuildCallbackURL("https://hrbustnekohub.vodyanitsa.top/#/profile?section=verify", "tok123", "st456")
	if err != nil {
		t.Fatalf("BuildCallbackURL failed: %v", err)
	}
	want := "https://hrbustnekohub.vodyanitsa.top/#/profile?section=verify&sso_token=tok123&state=st456"
	if got != want {
		t.Fatalf("got %q, want %q", got, want)
	}
}

func TestSignAndVerifyIdentityToken(t *testing.T) {
	pub, priv, err := ed25519.GenerateKey(rand.Reader)
	if err != nil {
		t.Fatalf("GenerateKey failed: %v", err)
	}
	req := AuthRequest{
		ClientID: "hrbust-nekohub",
		Nonce:    "n-1",
		Scopes:   []string{ScopeStudentID, ScopeCollege},
	}
	id := campus.StudentIdentity{
		StudentNumber: "2023010001",
		College:       "计算机科学与技术学院",
		Major:         "计算机科学与技术",
	}
	now := time.Unix(1700000000, 0)
	tok, err := SignIdentityToken(req, id, priv, now, 3*time.Minute)
	if err != nil {
		t.Fatalf("SignIdentityToken failed: %v", err)
	}

	claims, err := VerifyIdentityToken(tok, pub, "hrbust-nekohub", now.Add(1*time.Minute))
	if err != nil {
		t.Fatalf("VerifyIdentityToken failed: %v", err)
	}
	if claims.StudentID != "2023010001" || claims.College != "计算机科学与技术学院" {
		t.Fatalf("unexpected claims: %+v", claims)
	}
	if claims.Major != "" {
		t.Fatalf("major was not requested in scope, should be empty, got %q", claims.Major)
	}

	if _, err := VerifyIdentityToken(tok, pub, "hrbust-nekohub", now.Add(5*time.Minute)); err != ErrTokenExpired {
		t.Fatalf("expected ErrTokenExpired, got %v", err)
	}
	if _, err := VerifyIdentityToken(tok, pub, "other-app", now.Add(1*time.Minute)); err != ErrAudienceMismatch {
		t.Fatalf("expected ErrAudienceMismatch, got %v", err)
	}
}

func TestSignClientAssertion(t *testing.T) {
	pub, priv, err := ed25519.GenerateKey(rand.Reader)
	if err != nil {
		t.Fatalf("GenerateKey failed: %v", err)
	}
	now := time.Unix(1700000000, 0)
	tok, err := SignClientAssertion("2023010001", "hrbust-nekohub", PurposeClientDetect, priv, now, 5*time.Minute)
	if err != nil {
		t.Fatalf("SignClientAssertion failed: %v", err)
	}
	claims, err := VerifyIdentityToken(tok, pub, "hrbust-nekohub", now.Add(time.Minute))
	if err != nil {
		t.Fatalf("VerifyIdentityToken failed: %v", err)
	}
	if claims.Purpose != PurposeClientDetect {
		t.Fatalf("expected purpose %q, got %q", PurposeClientDetect, claims.Purpose)
	}
	if claims.StudentID != "2023010001" {
		t.Fatalf("expected student_id 2023010001, got %q", claims.StudentID)
	}
}
