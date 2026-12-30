package campus

import (
	"context"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/store"
)

// Go's shared Desktop/TUI writer already commits data and its metadata atomically.
// A real non-writable directory is intentionally used, not a mocked success flag.
func TestSyncCannotPromoteFailedAtomicCacheWrite(t *testing.T) {
	if runtime.GOOS == "windows" || os.Getuid() == 0 {
		t.Skip("fixture requires enforceable Unix directory write permissions")
	}
	server := fakeCampus(t, contextHTML)
	defer server.Close()
	dir := t.TempDir()
	svc := NewService(dir, func() time.Time { return time.Unix(1700000000, 0) })
	svc.client = NewClientAt(svc.session, server.URL+"/academic/")
	u, err := url.Parse(server.URL)
	if err != nil {
		t.Fatal(err)
	}
	svc.session.SetCookies(u, []*http.Cookie{{Name: "JSESSIONID", Value: "ok", Path: "/academic"}})
	if err := svc.session.Save(); err != nil {
		t.Fatal(err)
	}
	writer := store.NewWriter(dir)
	old := map[string]string{KeyScores: `[{"courseId":"SYNTHETIC","score":"65"}]`, KeySyncMeta: `{"lastSyncAt":1,"lastSyncDate":"synthetic-old","lastError":""}`}
	if _, err := writer.Apply(store.Patch{Set: old}); err != nil {
		t.Fatal(err)
	}
	path := filepath.Join(dir, store.StorageFileName)
	before, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	svc.SetWriter(func(p Patch) (WriteReport, error) {
		r, e := writer.Apply(store.Patch{Set: p.Set, Delete: p.Delete})
		return WriteReport{Written: r.Written, StoragePath: r.Path}, e
	})
	if err := os.Chmod(dir, 0500); err != nil {
		t.Fatal(err)
	}
	defer os.Chmod(dir, 0700)
	result, err := svc.Sync(context.Background(), SyncOptions{})
	if err == nil || result.Written != 0 || result.Expired || !strings.Contains(err.Error(), "临时缓存文件") {
		t.Fatalf("failed durable write reported success: result=%+v err=%v", result, err)
	}
	after, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	if string(after) != string(before) {
		t.Fatal("failed sync changed old persisted data or its timestamp")
	}
	if err := os.Chmod(dir, 0700); err != nil {
		t.Fatal(err)
	}
	result, err = svc.Sync(context.Background(), SyncOptions{})
	if err != nil || result.Written == 0 {
		t.Fatalf("retry failed: result=%+v err=%v", result, err)
	}
	after, err = os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	if string(after) == string(before) {
		t.Fatal("successful retry did not persist the data")
	}
}
