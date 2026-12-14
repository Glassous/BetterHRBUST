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
			if err := pack(exe, write("stub"), []string{write("gui"), write("terminal"), write("uninstall")}); err != nil {
				t.Fatal(err)
			}
			p, err := setupzip.Open(exe)
			if err != nil {
				t.Fatal(err)
			}
			defer p.Close()
			if p.TotalSize(true) != 20 || p.TotalSize(false) != 12 {
				t.Fatal("wrong disk estimate")
			}
			for _, name := range []string{"BetterHRBUST.exe", "Uninstall.exe"} {
				if err := p.Extract(name, dir); err != nil {
					t.Fatal(err)
				}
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
			i := bytes.Index(raw, []byte("\xfd7zXZ"))
			if i < 0 {
				t.Fatal("missing XZ")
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
		})
	}
}
