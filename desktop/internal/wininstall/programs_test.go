package wininstall

import (
	"os"
	"path/filepath"
	"testing"
)

func TestRemovePrograms(t *testing.T) {
	dir := t.TempDir()
	for _, name := range []string{"BetterHRBUST.exe", "BetterHRBUSTCLI.exe", "Uninstall.exe", "notes.txt"} {
		if err := os.WriteFile(filepath.Join(dir, name), nil, 0600); err != nil {
			t.Fatal(err)
		}
	}
	if err := os.Link(filepath.Join(dir, "BetterHRBUSTCLI.exe"), filepath.Join(dir, "BetterHRBUSTTUI.exe")); err != nil {
		t.Fatal(err)
	}
	for range 2 {
		if err := RemovePrograms(dir); err != nil {
			t.Fatal(err)
		}
	}
	entries, err := os.ReadDir(dir)
	if err != nil || len(entries) != 2 || entries[0].Name() != "Uninstall.exe" || entries[1].Name() != "notes.txt" {
		t.Fatalf("remaining entries %v: %v", entries, err)
	}
	if err := os.Mkdir(filepath.Join(dir, "BetterHRBUST.exe"), 0700); err != nil {
		t.Fatal(err)
	}
	if RemovePrograms(dir) == nil {
		t.Fatal("unexpected directory removed")
	}
}
