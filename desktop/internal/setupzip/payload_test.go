package setupzip

import (
	"os"
	"path/filepath"
	"testing"
)

func TestRejectInvalidUninstaller(t *testing.T) {
	// Neither a rename nor truncating a setup must enable silent uninstall.
	for _, tc := range []struct {
		name   string
		suffix []byte
	}{
		{Uninstaller, nil},
		{Uninstaller, InstallerTrailer(4, 0)},
		{Uninstaller, trailer(removeMagic, 5, 0)},
		{Uninstaller, trailer(removeMagic, 4, 1)},
		{Uninstaller, trailer(removeMagic, 4, 0)[:23]},
		{"Setup.exe", trailer(removeMagic, 4, 0)},
	} {
		path := filepath.Join(t.TempDir(), tc.name)
		if err := os.WriteFile(path, append([]byte("stub"), tc.suffix...), 0600); err != nil {
			t.Fatal(err)
		}
		if p, err := Open(path); err == nil {
			p.Close()
			t.Fatalf("accepted invalid role: %s %x", tc.name, tc.suffix)
		}
	}
}
