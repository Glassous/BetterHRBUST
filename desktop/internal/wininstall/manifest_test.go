package wininstall

import (
	"os"
	"path/filepath"
	"testing"
)

func TestManifestFiles(t *testing.T) {
	got := ManifestFiles(true, true)
	want := []string{"BetterHRBUST.exe", "BetterHRBUSTCLI.exe", "BetterHRBUSTTUI.exe", "Uninstall.exe"}
	if len(got) != len(want) {
		t.Fatalf("got %v, want %v", got, want)
	}
	for i := range want {
		if got[i] != want[i] {
			t.Fatalf("ManifestFiles(true,true)[%d] = %q, want %q", i, got[i], want[i])
		}
	}

	gotOnlyGUI := ManifestFiles(false, false)
	if len(gotOnlyGUI) != 2 || gotOnlyGUI[0] != "BetterHRBUST.exe" || gotOnlyGUI[1] != "Uninstall.exe" {
		t.Fatalf("ManifestFiles(false,false) = %v", gotOnlyGUI)
	}
}

func TestValidateAndNormalizeInstallDir(t *testing.T) {
	for _, bad := range []string{"", "relative/path", `C:\`, `D:`, `\\server\share`, `C:\Bad<Name`} {
		if err := ValidateInstallDir(bad); err == nil {
			t.Fatalf("expected error for invalid dir %q", bad)
		}
	}
	if err := ValidateInstallDir(`C:\Users\Test\AppData\Local\Programs\BetterHRBUST`); err != nil {
		t.Fatalf("unexpected error for valid dir: %v", err)
	}

	nonEmpty := t.TempDir()
	if err := os.WriteFile(filepath.Join(nonEmpty, "keep.txt"), []byte("user"), 0o600); err != nil {
		t.Fatal(err)
	}
	got, err := NormalizeInstallDir(nonEmpty, "")
	if err != nil {
		t.Fatal(err)
	}
	want := filepath.Join(nonEmpty, AppName)
	if !samePathNormalized(got, want) {
		t.Fatalf("non-empty dir normalized to %q, want %q", got, want)
	}

	// 升级已有安装目录时不再额外追加一层 BetterHRBUST。
	same, err := NormalizeInstallDir(nonEmpty, nonEmpty)
	if err != nil {
		t.Fatal(err)
	}
	if !samePathNormalized(same, nonEmpty) {
		t.Fatalf("existing install dir changed to %q, want %q", same, nonEmpty)
	}
}

func TestRemoveRegisteredProgramsTargetedAndSafe(t *testing.T) {
	dir := t.TempDir()
	for _, name := range []string{"BetterHRBUST.exe", "BetterHRBUSTCLI.exe", "Uninstall.exe", "user-note.txt"} {
		if err := os.WriteFile(filepath.Join(dir, name), []byte("data"), 0o600); err != nil {
			t.Fatal(err)
		}
	}
	// 清单里只注册了 BetterHRBUST.exe 和 Uninstall.exe（例如安装时未勾选 CLI），
	// 因此未注册的 BetterHRBUSTCLI.exe 与 user-note.txt 必须被保留。
	manifest := InstallManifest{
		Files:       []string{"BetterHRBUST.exe", "Uninstall.exe"},
		HasManifest: true,
	}
	if err := RemoveRegisteredPrograms(dir, manifest); err != nil {
		t.Fatal(err)
	}
	for _, kept := range []string{"BetterHRBUSTCLI.exe", "Uninstall.exe", "user-note.txt"} {
		if _, err := os.Stat(filepath.Join(dir, kept)); err != nil {
			t.Fatalf("expected %s to be preserved: %v", kept, err)
		}
	}
	if _, err := os.Stat(filepath.Join(dir, "BetterHRBUST.exe")); !os.IsNotExist(err) {
		t.Fatalf("expected BetterHRBUST.exe to be removed")
	}

	// 越界路径与绝对路径必须被拒绝，且不会删除外部文件。
	outside := filepath.Join(t.TempDir(), "victim.txt")
	if err := os.WriteFile(outside, []byte("keep"), 0o600); err != nil {
		t.Fatal(err)
	}
	for _, bad := range []string{`..\victim.txt`, outside, `..`, `.`} {
		err := RemoveRegisteredPrograms(dir, InstallManifest{Files: []string{bad}, HasManifest: true})
		if err == nil {
			t.Fatalf("accepted unsafe manifest entry %q", bad)
		}
	}
	if _, err := os.Stat(outside); err != nil {
		t.Fatalf("outside file should not be touched: %v", err)
	}

	// 注册条目指向目录时必须报错拒绝。
	subDir := filepath.Join(dir, "sub")
	if err := os.Mkdir(subDir, 0o700); err != nil {
		t.Fatal(err)
	}
	if err := RemoveRegisteredPrograms(dir, InstallManifest{Files: []string{"sub"}, HasManifest: true}); err == nil {
		t.Fatal("accepted directory entry in manifest")
	}
}

func TestIsSafePurgeDir(t *testing.T) {
	protected := []string{
		`C:\Users\Alice`,
		`C:\Users\Alice\AppData\Roaming`,
		`C:\Users\Alice\AppData\Local`,
		`C:\Users\Alice\Desktop`,
		`C:\Windows`,
		`C:\Program Files`,
	}
	for _, unsafe := range []string{
		"",
		"relative",
		`C:\`,
		`D:\`,
		`C:\Users`,
		`C:\Users\Alice`,
		`C:\Users\Alice\AppData`,
		`C:\Users\Alice\AppData\Roaming`,
		`C:\Users\Alice\Desktop`,
		`C:\Windows`,
		`C:\Program Files`,
	} {
		if isSafePurgeDir(unsafe, protected) {
			t.Fatalf("expected unsafe purge dir %q to be rejected", unsafe)
		}
	}
	for _, safe := range []string{
		`C:\Users\Alice\AppData\Roaming\edu.hrbust.betterhrbust`,
		`D:\BetterHRBUSTData`,
		`C:\Users\Alice\custom-betterhrbust-data`,
	} {
		if !isSafePurgeDir(safe, protected) {
			t.Fatalf("expected safe purge dir %q to be allowed", safe)
		}
	}
}

func TestRemoveShortcutFileRejectsNonLnk(t *testing.T) {
	dir := t.TempDir()
	lnk := filepath.Join(dir, "BetterHRBUST.lnk")
	txt := filepath.Join(dir, "keep.txt")
	sub := filepath.Join(dir, "folder.lnk")
	if err := os.WriteFile(lnk, []byte("lnk"), 0o600); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(txt, []byte("txt"), 0o600); err != nil {
		t.Fatal(err)
	}
	if err := os.Mkdir(sub, 0o700); err != nil {
		t.Fatal(err)
	}
	removeShortcutFile(lnk)
	removeShortcutFile(txt)
	removeShortcutFile(sub)

	if _, err := os.Stat(lnk); !os.IsNotExist(err) {
		t.Fatal("expected .lnk regular file to be removed")
	}
	if _, err := os.Stat(txt); err != nil {
		t.Fatal("expected non-.lnk file to be preserved")
	}
	if _, err := os.Stat(sub); err != nil {
		t.Fatal("expected directory ending with .lnk to be preserved")
	}
}
