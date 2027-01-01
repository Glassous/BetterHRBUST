package main

import (
	"bytes"
	"os"
	"path/filepath"
	"testing"

	"github.com/Glassous/BetterHRBUST/desktop/internal/setupzip"
)

func TestInstall(t *testing.T) {
	for _, pure := range []bool{false, true} {
		t.Run(map[bool]string{false: "auto", true: "pureGo"}[pure], func(t *testing.T) {
			if pure {
				t.Setenv("PATH", t.TempDir())
			}
			dir := t.TempDir()
			write := func(name string) string {
				path := filepath.Join(dir, name)
				if err := os.WriteFile(path, []byte(name), 0644); err != nil {
					t.Fatal(err)
				}
				return path
			}
			exe := filepath.Join(dir, "setup.exe")
			if err := pack(exe, write("stub"), write("gui"), write("terminal")); err != nil {
				t.Fatal(err)
			}
			p, err := setupzip.Open(exe)
			if err != nil {
				t.Fatal(err)
			}
			defer p.Close()
			if err := p.Verify(); err != nil {
				t.Fatal(err)
			}
			const installed = int64(len("stub") + 24 + len("gui"))
			if p.TotalSize(true) != installed+int64(len("terminal")) || p.TotalSize(false) != installed {
				t.Fatal("wrong disk estimate")
			}
			for _, name := range []string{"BetterHRBUST.exe", "Uninstall.exe"} {
				if err := p.Extract(name, dir); err != nil {
					t.Fatal(err)
				}
			}
			uninstall := filepath.Join(dir, setupzip.Uninstaller)
			u, err := setupzip.Open(uninstall)
			if err != nil {
				t.Fatal(err)
			}
			u.Close()
			if !u.IsUninstaller() || p.IsUninstaller() {
				t.Fatal("incorrect maintenance role")
			}
			data, err := os.ReadFile(uninstall)
			if err != nil || len(data) != 4+24 || string(data[:4]) != "stub" {
				t.Fatalf("wrong executable prefix: %v", err)
			}
			for _, pair := range [][2]bool{{true, true}, {true, false}, {false, true}, {false, false}} {
				if err := p.InstallTerminals(dir, pair[0], pair[1]); err != nil {
					t.Fatal(err)
				}
				for i, name := range []string{"BetterHRBUSTCLI.exe", "BetterHRBUSTTUI.exe"} {
					data, err := os.ReadFile(filepath.Join(dir, name))
					if pair[i] && (err != nil || string(data) != "terminal") || !pair[i] && !os.IsNotExist(err) {
						t.Fatalf("%v %s %q %v", pair, name, data, err)
					}
				}
			}
			raw, err := os.ReadFile(exe)
			if err != nil {
				t.Fatal(err)
			}
			i := bytes.Index(raw, []byte{0x28, 0xb5, 0x2f, 0xfd})
			if i < 0 {
				t.Fatal("missing Zstd frame")
			}
			raw[i] ^= 1
			bad := filepath.Join(dir, "bad.exe")
			if err := os.WriteFile(bad, raw, 0644); err != nil {
				t.Fatal(err)
			}
			corrupt, err := setupzip.Open(bad)
			if err != nil {
				t.Fatal(err)
			}
			defer corrupt.Close()
			if corrupt.Extract("BetterHRBUST.exe", dir) == nil {
				t.Fatal("accepted corrupt data")
			}
			if b, err := os.ReadFile(filepath.Join(dir, "BetterHRBUST.exe")); err != nil || string(b) != "gui" {
				t.Fatal("lost installed app")
			}

			// Verify parallel InstallFiles matches sequential extraction and reports progress.
			parDir := t.TempDir()
			var lastWritten, lastTotal int64
			if err := p.InstallFiles(parDir, true, true, func(written, total int64) {
				if written > lastWritten {
					lastWritten = written
				}
				lastTotal = total
			}); err != nil {
				t.Fatal(err)
			}
			if lastTotal != p.TotalSize(true) || lastWritten != lastTotal {
				t.Fatalf("unexpected progress: %d / %d (want %d)", lastWritten, lastTotal, p.TotalSize(true))
			}
			for _, tc := range []struct {
				name string
				want string
			}{
				{"BetterHRBUST.exe", "gui"},
				{"BetterHRBUSTCLI.exe", "terminal"},
				{"BetterHRBUSTTUI.exe", "terminal"},
			} {
				got, err := os.ReadFile(filepath.Join(parDir, tc.name))
				if err != nil || string(got) != tc.want {
					t.Fatalf("parallel %s: got %q err %v", tc.name, got, err)
				}
			}
			parUninst, err := setupzip.Open(filepath.Join(parDir, setupzip.Uninstaller))
			if err != nil {
				t.Fatal(err)
			}
			if !parUninst.IsUninstaller() {
				parUninst.Close()
				t.Fatal("parallel uninstaller missing role")
			}
			parUninst.Close()
		})
	}
}
