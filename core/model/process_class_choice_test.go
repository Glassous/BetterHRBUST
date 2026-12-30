package model

import (
	"encoding/json"
	"testing"
)

func TestProcessClassIdentity(t *testing.T) {
	for _, tt := range []struct {
		name, number, profile string
		signed, expired       bool
		suffix                string
		suggest               bool
	}{
		{"guest with old profile", "sample-A", "sample-A", false, false, "guest", false},
		{"working login", "sample-A", "sample-A", true, false, "user:sample-A", true},
		{"saved account but no profile", "sample-A", "", true, false, "user:sample-A", false},
		{"expired same account", "sample-A", "sample-A", false, true, "user:sample-A", true},
		{"mismatched", "sample-A", "sample-B", true, false, "", false},
		{"pending", "", "", true, false, "", false},
	} {
		t.Run(tt.name, func(t *testing.T) {
			p, _ := json.Marshal(map[string]string{"studentNumber": tt.profile})
			raw := map[string]string{KeySavedNumber: tt.number, KeyProfile: string(p)}
			if tt.signed {
				raw[KeySessionFlag] = "true"
			}
			if tt.expired {
				raw[KeySessionExpired] = "true"
			}
			snap := New("", "", true, "", 0, raw)
			want := ""
			if tt.suffix != "" {
				want = processClassPrefix + tt.suffix
			}
			if got := snap.ProcessClassChoiceKey(); got != want || snap.CanSuggestProcessClass() != tt.suggest {
				t.Fatalf("scope=%q, suggestion=%v", got, snap.CanSuggestProcessClass())
			}
		})
	}
}
