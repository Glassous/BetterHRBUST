package store

import (
	"bytes"
	"context"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strconv"
	"strings"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
)

const (
	processWorkers = 8
	processWrites  = 5
)

// Re-execute the actual Go test binary so each writer has its own address space,
// like a desktop process and independent CLI/TUI processes sharing a data dir.
func TestStorageMultiProcessChild(t *testing.T) {
	if os.Getenv("BTH_MULTIPROCESS_CHILD") != "1" {
		t.Skip("subprocess helper")
	}
	dir := os.Getenv("BTH_MULTIPROCESS_DIR")
	id, err := strconv.Atoi(os.Getenv("BTH_MULTIPROCESS_ID"))
	if err != nil {
		t.Fatal(err)
	}
	w := NewWriter(dir)
	w.ports = []int{0} // no actual desktop or remote service
	if err := os.WriteFile(filepath.Join(dir, fmt.Sprintf("ready-%d", id)), []byte("ready"), 0o600); err != nil {
		t.Fatal(err)
	}
	deadline := time.Now().Add(20 * time.Second)
	for {
		if _, err := os.Stat(filepath.Join(dir, "start")); err == nil {
			break
		}
		if time.Now().After(deadline) {
			t.Fatal("parent did not release start barrier")
		}
		time.Sleep(5 * time.Millisecond)
	}
	for n := 0; n < processWrites; n++ {
		key := fmt.Sprintf("synthetic-key-%d-%d", id, n)
		if _, err := w.Apply(Patch{Set: map[string]string{key: key}, Delete: []string{fmt.Sprintf("synthetic-remove-%d", id)}}); err != nil {
			t.Fatal(err)
		}
		if _, _, err := w.UpsertCustomCourse(model.CustomCourseRecord{ID: fmt.Sprintf("synthetic-course-%d-%d", id, n), CourseName: "Synthetic course", Week: 3, Day: 2, SlotPeriod: 4}); err != nil {
			t.Fatal(err)
		}
	}
}

func TestConcurrentProcessesPreserveIndependentPatchesAndOverrides(t *testing.T) {
	dir := t.TempDir()
	w := NewWriter(dir)
	w.ports = []int{0}
	seed := map[string]string{"synthetic-unknown": strings.Repeat("x", 512<<10)}
	for i := 0; i < processWorkers; i++ {
		seed[fmt.Sprintf("synthetic-remove-%d", i)] = "old"
	}
	if _, err := w.Apply(Patch{Set: seed}); err != nil {
		t.Fatal(err)
	}
	bin, err := os.Executable()
	if err != nil {
		t.Fatal(err)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 45*time.Second)
	defer cancel()
	type child struct {
		cmd *exec.Cmd
		out *bytes.Buffer
	}
	workers := make([]child, 0, processWorkers)
	defer func() {
		for _, ch := range workers {
			if ch.cmd.Process != nil && ch.cmd.ProcessState == nil {
				_ = ch.cmd.Process.Kill()
				_ = ch.cmd.Wait()
			}
		}
	}()
	for i := 0; i < processWorkers; i++ {
		output := &bytes.Buffer{}
		cmd := exec.CommandContext(ctx, bin, "-test.run=^TestStorageMultiProcessChild$", "-test.count=1")
		cmd.Env = append(os.Environ(), "BTH_MULTIPROCESS_CHILD=1", "BTH_MULTIPROCESS_DIR="+dir, "BTH_MULTIPROCESS_ID="+strconv.Itoa(i))
		cmd.Stdout = output
		cmd.Stderr = output
		if err := cmd.Start(); err != nil {
			t.Fatal(err)
		}
		workers = append(workers, child{cmd, output})
	}
	deadline := time.Now().Add(20 * time.Second)
	for {
		ready := 0
		for i := 0; i < processWorkers; i++ {
			if _, err := os.Stat(filepath.Join(dir, fmt.Sprintf("ready-%d", i))); err == nil {
				ready++
			}
		}
		if ready == processWorkers {
			break
		}
		if time.Now().After(deadline) {
			t.Fatalf("only %d/%d processes became ready", ready, processWorkers)
		}
		time.Sleep(5 * time.Millisecond)
	}
	if err := os.WriteFile(filepath.Join(dir, "start"), []byte("start"), 0o600); err != nil {
		t.Fatal(err)
	}
	for i, ch := range workers {
		if err := ch.cmd.Wait(); err != nil {
			t.Fatalf("writer process %d failed: %v\n%s", i, err, ch.out.String())
		}
	}
	raw, err := w.ReadKeys()
	if err != nil {
		t.Fatal(err)
	}
	if raw["synthetic-unknown"] != seed["synthetic-unknown"] {
		t.Fatal("unrelated existing key changed")
	}
	kept, deleted := 0, 0
	for i := 0; i < processWorkers; i++ {
		if _, ok := raw[fmt.Sprintf("synthetic-remove-%d", i)]; !ok {
			deleted++
		}
		for n := 0; n < processWrites; n++ {
			key := fmt.Sprintf("synthetic-key-%d-%d", i, n)
			if raw[key] == key {
				kept++
			}
		}
	}
	overrides, err := w.LoadTimetableOverrides()
	if err != nil {
		t.Fatal(err)
	}
	ids := map[string]bool{}
	for _, course := range overrides.CustomCourses {
		ids[course.ID] = true
	}
	want := processWorkers * processWrites
	if kept != want || deleted != processWorkers || len(ids) != want {
		t.Fatalf("all %d processes returned success, but disk kept %d/%d independent keys, %d/%d deletions and %d/%d custom courses", processWorkers, kept, want, deleted, processWorkers, len(ids), want)
	}
	for i := 0; i < processWorkers; i++ {
		for n := 0; n < processWrites; n++ {
			if !ids[fmt.Sprintf("synthetic-course-%d-%d", i, n)] {
				t.Fatalf("custom course from child %d/%d lost", i, n)
			}
		}
	}
}

func TestStorageLockHolderChild(t *testing.T) {
	dir := os.Getenv("BTH_LOCK_HOLDER_DIR")
	if dir == "" {
		t.Skip("subprocess helper")
	}
	unlock, err := lockStorageFile(filepath.Join(dir, StorageFileName))
	if err != nil {
		t.Fatal(err)
	}
	defer unlock()
	if err := os.WriteFile(filepath.Join(dir, "holder-ready"), []byte("ready"), 0o600); err != nil {
		t.Fatal(err)
	}
	// Parent kills this real process without allowing defer/unlock to run.
	// Only operating-system lock release should permit the next write.
	time.Sleep(time.Hour)
}

func TestStorageLockTimeoutAndProcessExit(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, StorageFileName)
	w := NewWriter(dir)
	w.ports = []int{0}
	if _, err := w.Apply(Patch{Set: map[string]string{"synthetic-existing": "old"}}); err != nil {
		t.Fatal(err)
	}
	before, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	bin, err := os.Executable()
	if err != nil {
		t.Fatal(err)
	}
	output := &bytes.Buffer{}
	cmd := exec.Command(bin, "-test.run=^TestStorageLockHolderChild$", "-test.count=1")
	cmd.Env = append(os.Environ(), "BTH_LOCK_HOLDER_DIR="+dir)
	cmd.Stdout, cmd.Stderr = output, output
	if err := cmd.Start(); err != nil {
		t.Fatal(err)
	}
	defer func() {
		if cmd.ProcessState == nil {
			_ = cmd.Process.Kill()
			_ = cmd.Wait()
		}
	}()
	deadline := time.Now().Add(20 * time.Second)
	for {
		if _, err := os.Stat(filepath.Join(dir, "holder-ready")); err == nil {
			break
		}
		if time.Now().After(deadline) {
			t.Fatal("child did not acquire lock")
		}
		time.Sleep(5 * time.Millisecond)
	}
	started := time.Now()
	if unlock, err := lockStorageFileFor(path, 80*time.Millisecond); err == nil {
		unlock()
		t.Fatal("second process acquired an exclusive lock while the first held it")
	}
	if elapsed := time.Since(started); elapsed < 60*time.Millisecond || elapsed > 3*time.Second {
		t.Fatalf("bounded wait took %s", elapsed)
	}
	after, err := os.ReadFile(path)
	if err != nil || !bytes.Equal(before, after) {
		t.Fatal("timed-out lock attempt modified storage")
	}

	// A different data directory is unrelated and should not wait on this lock.
	other := NewWriter(t.TempDir())
	other.ports = []int{0}
	if _, err := other.Apply(Patch{Set: map[string]string{"synthetic-other": "ok"}}); err != nil {
		t.Fatal(err)
	}
	if err := cmd.Process.Kill(); err != nil {
		t.Fatal(err)
	}
	_ = cmd.Wait()
	// The stable sidecar must still exist; no cleanup or stale PID logic is needed.
	if _, err := os.Stat(path + ".lock"); err != nil {
		t.Fatal("stable lock file removed after process exit:", err)
	}
	if _, err := w.Apply(Patch{Set: map[string]string{"synthetic-after-exit": "ok"}}); err != nil {
		t.Fatal(err)
	}
	raw, err := w.ReadKeys()
	if err != nil || raw["synthetic-existing"] != "old" || raw["synthetic-after-exit"] != "ok" {
		t.Fatalf("failed to recover after process exit: %v %v", raw, err)
	}
}

func TestWriterDoesNotModifyStorageWhenLockCannotOpen(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, StorageFileName)
	original := []byte(`{"synthetic-existing":"old"}`)
	if err := os.WriteFile(path, original, 0o600); err != nil {
		t.Fatal(err)
	}
	// Portable failure fixture: a directory cannot be opened as a writable lock file.
	if err := os.Mkdir(path+".lock", 0o700); err != nil {
		t.Fatal(err)
	}
	w := NewWriter(dir)
	w.ports = []int{0}
	if _, err := w.Apply(Patch{Set: map[string]string{"synthetic-existing": "new"}}); err == nil {
		t.Fatal("lock failure returned success")
	}
	if _, _, err := w.UpsertCustomCourse(model.CustomCourseRecord{ID: "synthetic-record", CourseName: "Synthetic course", Week: 3, Day: 2, SlotPeriod: 4}); err == nil {
		t.Fatal("override wrote without a lock")
	}
	current, err := os.ReadFile(path)
	if err != nil || !bytes.Equal(original, current) {
		t.Fatal("failed lock changed storage")
	}
}
