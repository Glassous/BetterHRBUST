package oauth

import (
	"crypto/ed25519"
	"crypto/rand"
	"encoding/base64"
	"encoding/json"
	"strings"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/campus"
)

func TestSignVerifiedStatusOnly(t *testing.T) {
	pub, priv, err := ed25519.GenerateKey(rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	now := time.Unix(1700000000, 0)
	for _, tc := range []struct {
		name, value, want string
		known, requested  bool
	}{
		{"legacy", "在籍（注册）", "", false, true},
		{"verified", "休学", "休学", true, true},
		{"not-requested", "退学", "", true, false},
		{"empty", " 　", "", true, true},
	} {
		t.Run(tc.name, func(t *testing.T) {
			req := AuthRequest{ClientID: "synthetic", Scopes: []string{ScopeStudentID}}
			if tc.requested {
				req.Scopes = append(req.Scopes, ScopeStatus)
			}
			token, err := SignIdentityToken(req, campus.StudentIdentity{StudentNumber: "synthetic", Status: tc.value, StatusKnown: tc.known}, priv, now, time.Minute)
			if err != nil {
				t.Fatal(err)
			}
			claims, err := VerifyIdentityToken(token, pub, "synthetic", now)
			if err != nil || claims.Status != tc.want {
				t.Fatalf("actual signed status=%q, err=%v", claims.Status, err)
			}
			payload, err := base64.RawURLEncoding.DecodeString(strings.Split(token, ".")[1])
			if err != nil {
				t.Fatal(err)
			}
			var fields map[string]any
			if err := json.Unmarshal(payload, &fields); err != nil {
				t.Fatal(err)
			}
			if _, ok := fields["status"]; ok != (tc.want != "") {
				t.Fatal("unknown status must be absent from JWT, not a placeholder")
			}
		})
	}
}
