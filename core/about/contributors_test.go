package about

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"sync/atomic"
	"testing"
	"time"
)

func TestNormalizeContributorsFiltersBotsAndSorts(t *testing.T) {
	raw := []Contributor{
		{Login: "glassous", Contributions: 10, Type: "User"},
		{Login: "dependabot[bot]", Contributions: 99, Type: "User"},
		{Login: "github-actions[bot]", Contributions: 5, Type: "Bot"},
		{Login: "alice", Contributions: 30, Type: "User"},
		{Login: "bob", Contributions: 30, Type: "User"},
	}
	got := NormalizeContributors(raw)
	if len(got) != 3 {
		t.Fatalf("expected 3 contributors, got %d: %+v", len(got), got)
	}
	if got[0].Login != "alice" || got[1].Login != "bob" || got[2].Login != "glassous" {
		t.Fatalf("unexpected order: %+v", got)
	}
}

func TestSmallAvatarURL(t *testing.T) {
	c := Contributor{Login: "alice", AvatarURL: "https://avatars.githubusercontent.com/u/1?v=4"}
	if got := c.SmallAvatarURL(); got != "https://avatars.githubusercontent.com/u/1?v=4&s=96" {
		t.Fatalf("unexpected avatar url: %s", got)
	}
	if got := (Contributor{Login: "alice"}).SmallAvatarURL(); got != "https://github.com/alice.png?size=96" {
		t.Fatalf("unexpected fallback avatar url: %s", got)
	}
}

func TestContributorClientPaginationAndSorting(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		page := r.URL.Query().Get("page")
		var batch []Contributor
		switch page {
		case "1":
			for i := 0; i < ContributorsPerPage; i++ {
				batch = append(batch, Contributor{
					Login:         fmt.Sprintf("user%03d", i),
					Contributions: i,
					Type:          "User",
				})
			}
			batch[1].Type = "Bot"
		case "2":
			batch = []Contributor{
				{Login: "owner", Contributions: 500, Type: "User"},
				{Login: "helper[bot]", Contributions: 1000, Type: "User"},
			}
		}
		_ = json.NewEncoder(w).Encode(batch)
	}))
	defer server.Close()

	client := NewContributorClient(server.URL)
	got, err := client.Fetch(context.Background())
	if err != nil {
		t.Fatalf("fetch failed: %v", err)
	}
	if len(got) != ContributorsPerPage {
		t.Fatalf("expected %d contributors (100 users + 2 second page - 2 bots), got %d", ContributorsPerPage, len(got))
	}
	if got[0].Login != "owner" || got[0].Contributions != 500 {
		t.Fatalf("owner should be first and not filtered: %+v", got[0])
	}
	for _, c := range got {
		if c.IsBot() {
			t.Fatalf("bot leaked: %+v", c)
		}
	}
	for i := 1; i < len(got); i++ {
		if got[i-1].Contributions < got[i].Contributions {
			t.Fatalf("not sorted descending at %d: %d < %d", i, got[i-1].Contributions, got[i].Contributions)
		}
	}
}

func TestLoadContributorsCacheAndFallback(t *testing.T) {
	var calls int32
	fail := atomic.Bool{}
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		atomic.AddInt32(&calls, 1)
		if fail.Load() {
			http.Error(w, "rate limited", http.StatusForbidden)
			return
		}
		_ = json.NewEncoder(w).Encode([]Contributor{{Login: "alice", Contributions: 3, Type: "User"}})
	}))
	defer server.Close()

	cachePath := filepath.Join(t.TempDir(), "contributors.json")
	client := NewContributorClient(server.URL)

	first, err := LoadContributors(context.Background(), client, cachePath, time.Hour)
	if err != nil {
		t.Fatalf("first load failed: %v", err)
	}
	if first.FromCache || len(first.Contributors) != 1 {
		t.Fatalf("unexpected first result: %+v", first)
	}

	// 有效期内的二次加载直接走缓存，不再请求网络。
	fail.Store(true)
	second, err := LoadContributors(context.Background(), client, cachePath, time.Hour)
	if err != nil {
		t.Fatalf("cached load failed: %v", err)
	}
	if !second.FromCache || second.Stale {
		t.Fatalf("expected fresh cache, got %+v", second)
	}
	if atomic.LoadInt32(&calls) != 1 {
		t.Fatalf("expected no extra network call, got %d", calls)
	}

	// 过期后请求失败：回退到最近一次缓存并标记 Stale。
	third, err := LoadContributors(context.Background(), client, cachePath, time.Nanosecond)
	if err != nil {
		t.Fatalf("stale fallback should not fail: %v", err)
	}
	if !third.FromCache || !third.Stale || len(third.Contributors) != 1 {
		t.Fatalf("expected stale cache fallback, got %+v", third)
	}

	// 没有任何缓存时失败应返回错误。
	emptyPath := filepath.Join(t.TempDir(), "none.json")
	if _, err := LoadContributors(context.Background(), client, emptyPath, time.Hour); err == nil {
		t.Fatal("expected error when no cache exists")
	}
}
