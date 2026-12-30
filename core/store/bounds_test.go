package store

import (
	"bytes"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestWriterRejectsOversizeExistingCache(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, StorageFileName)
	// A valid JSON cache, so ordinary corrupt-JSON rejection cannot mask this test.
	initial := []byte(`{"padding":"` + strings.Repeat("x", MaxStorageBytes) + `"}`)
	if err := os.WriteFile(path, initial, 0o600); err != nil {
		t.Fatal(err)
	}
	writer := NewWriter(dir)
	if snap := ReadSnapshot(dir); !strings.Contains(snap.LoadError, "过大") {
		t.Fatalf("reader unexpectedly accepts oversize cache: %q", snap.LoadError)
	}
	if _, err := writer.ReadKeys(); err == nil || !strings.Contains(err.Error(), "过大") {
		t.Error("writer read API must enforce the same limit as ReadSnapshot")
	}
	report, err := writer.Apply(Patch{Set: map[string]string{"new": "value"}})
	if err == nil || report.Written != 0 {
		t.Errorf("merge must reject oversize source without writing: report=%+v err=%v", report, err)
	}
	got, err := os.ReadFile(path)
	if err != nil || !bytes.Equal(got, initial) {
		t.Fatalf("existing cache must be preserved byte for byte: %v", err)
	}
}

func TestWriterRejectsOversizeResult(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, StorageFileName)
	initial := []byte(`{"keep":"value"}`)
	if err := os.WriteFile(path, initial, 0o600); err != nil {
		t.Fatal(err)
	}
	report, err := NewWriter(dir).Apply(Patch{Set: map[string]string{"new": strings.Repeat("x", MaxStorageBytes)}})
	if err == nil || !strings.Contains(err.Error(), "过大") || report.Written != 0 {
		t.Errorf("merge must not produce an unreadable cache: report=%+v err=%v", report, err)
	}
	got, err := os.ReadFile(path)
	if err != nil || !bytes.Equal(got, initial) {
		t.Fatalf("cache must be unchanged after oversized write: %v size=%d", err, len(got))
	}
	if matches, _ := filepath.Glob(filepath.Join(dir, StorageFileName+".*.tmp")); len(matches) != 0 {
		t.Fatalf("failed write left files behind: %v", matches)
	}
	if snap := ReadSnapshot(dir); snap.LoadError != "" {
		t.Errorf("original cache must remain readable: %q", snap.LoadError)
	}
}

func BenchmarkStorageIO(b *testing.B) {
	dir := b.TempDir()
	path := filepath.Join(dir, StorageFileName)
	raw := make(map[string]string)
	for i := range 64 {
		raw[fmt.Sprint(i)] = strings.Repeat("课程abc", 1800)
	}
	if err := writeRawMap(path, raw); err != nil {
		b.Fatal(err)
	}
	b.Run("snapshot", func(b *testing.B) {
		for b.Loop() {
			if snap := ReadSnapshot(dir); snap.LoadError != "" {
				b.Fatal(snap.LoadError)
			}
		}
	})
	b.Run("read-keys", func(b *testing.B) {
		for b.Loop() {
			if _, err := readRawMap(path); err != nil {
				b.Fatal(err)
			}
		}
	})
	b.Run("write", func(b *testing.B) {
		for b.Loop() {
			if err := writeRawMap(path, raw); err != nil {
				b.Fatal(err)
			}
		}
	})
}

// A file can grow after its size was checked (or be atomically replaced).
// Enforce the limit on the stream itself, not just the stat result.
func TestReadStorageContentsChecksActualBytes(t *testing.T) {
	for _, extra := range []int{0, 1} {
		input := strings.NewReader(strings.Repeat("x", MaxStorageBytes+extra))
		data, size, err := readStorageContents(input, MaxStorageBytes-1)
		if extra == 0 {
			if err != nil || size != MaxStorageBytes || len(data) != MaxStorageBytes {
				t.Fatalf("exactly-at-limit data should be accepted: size=%d len=%d err=%v", size, len(data), err)
			}
		} else if err == nil || size != MaxStorageBytes+1 || data != nil {
			t.Fatalf("growing input bypassed byte cap: size=%d len=%d err=%v", size, len(data), err)
		}
	}
}
