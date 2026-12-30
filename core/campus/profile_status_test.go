package campus

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"testing"
	"time"
)

func TestVerifiedProfileStatus(t *testing.T) {
	raw, err := os.ReadFile("../../shared/testdata/profile-status.json")
	if err != nil {
		t.Fatal(err)
	}
	var vectors struct {
		Parser []struct{ Name, HTML, Status string }
	}
	if err := json.Unmarshal(raw, &vectors); err != nil {
		t.Fatal(err)
	}
	for _, tc := range vectors.Parser {
		t.Run(tc.Name, func(t *testing.T) {
			p := parsePersonalInfo(tc.HTML)
			if p.Status != tc.Status || p.StatusKnown != (tc.Status != "") {
				t.Fatalf("status=(%q,%v), want (%q,%v)", p.Status, p.StatusKnown, tc.Status, tc.Status != "")
			}
			server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { _, _ = w.Write([]byte(tc.HTML)) }))
			defer server.Close()
			svc := NewService(t.TempDir(), time.Now)
			if err := svc.SetBaseURL(server.URL); err != nil {
				t.Fatal(err)
			}
			if err := writeSessionCookie(svc, "synthetic"); err != nil {
				t.Fatal(err)
			}
			id, err := svc.LiveStudentIdentity(context.Background())
			if err != nil {
				t.Fatal(err)
			}
			if id.StudentNumber != "synthetic" || id.Status != tc.Status || id.StatusKnown != (tc.Status != "") {
				t.Fatalf("identity status=(%q,%v)", id.Status, id.StatusKnown)
			}
		})
	}
	t.Run("existing-sanitized-fixture", func(t *testing.T) {
		raw, err := os.ReadFile("../../android/app/src/test/resources/fixtures/0015-student.myInfo.html")
		if err != nil {
			t.Fatal(err)
		}
		p := parsePersonalInfo(string(raw))
		if p.StudentNumber == "" || p.StatusKnown || p.Status != "" {
			t.Fatal("real structure has no status; cannot infer enrollment")
		}
	})
}
