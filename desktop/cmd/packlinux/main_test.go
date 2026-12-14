package main

import (
	"archive/tar"
	"bytes"
	"compress/gzip"
	"io"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/ulikunitz/xz"
)

func TestPackLinuxProducesTarballDebAndRPM(t *testing.T) {
	stage := t.TempDir()
	out := t.TempDir()
	binDir := t.TempDir()

	writeDummy := func(path, content string) string {
		if err := os.WriteFile(path, []byte(content), 0o755); err != nil {
			t.Fatal(err)
		}
		return path
	}

	writeDummy(filepath.Join(stage, "betterhrbust"), "desktop-elf")
	writeDummy(filepath.Join(stage, "betterhrbust.desktop"), "[Desktop Entry]\nName=BetterHRBUST\nExec=/opt/betterhrbust/betterhrbust\n")
	writeDummy(filepath.Join(stage, "betterhrbust.png"), "png-bytes")
	cliPath := writeDummy(filepath.Join(binDir, "BetterHRBUSTCLI"), "cli-elf")
	tuiPath := writeDummy(filepath.Join(binDir, "BetterHRBUSTTUI"), "tui-elf")
	shPath := writeDummy(filepath.Join(binDir, "install.sh"), "#!/bin/sh\necho ok\n")

	err := Run(Options{
		StageDir:      stage,
		CLIPath:       cliPath,
		TUIPath:       tuiPath,
		InstallScript: shPath,
		Version:       "0.2.0-beta.1",
		Arch:          "amd64",
		OutDir:        out,
	})
	if err != nil {
		t.Fatalf("packlinux 执行失败：%v", err)
	}

	wantFiles := []string{
		"BetterHRBUST-0.2.0-beta.1-linux-amd64.tar.gz",
		"BetterHRBUST-cli-0.2.0-beta.1-linux-amd64.deb",
		"BetterHRBUST-cli-0.2.0-beta.1-linux-x86_64.rpm",
		"BetterHRBUST-tui-0.2.0-beta.1-linux-amd64.deb",
		"BetterHRBUST-tui-0.2.0-beta.1-linux-x86_64.rpm",
	}
	for _, name := range wantFiles {
		info, err := os.Stat(filepath.Join(out, name))
		if err != nil || info.Size() == 0 {
			t.Fatalf("缺少或空产物 %s：%v", name, err)
		}
	}

	// 验证 tar.gz 内同时包含 desktop / CLI / TUI / install.sh
	tarBytes, err := os.ReadFile(filepath.Join(out, wantFiles[0]))
	if err != nil {
		t.Fatal(err)
	}
	gz, err := gzip.NewReader(bytes.NewReader(tarBytes))
	if err != nil {
		t.Fatal(err)
	}
	tr := tar.NewReader(gz)
	entries := map[string]bool{}
	for {
		hdr, err := tr.Next()
		if err == io.EOF {
			break
		}
		if err != nil {
			t.Fatal(err)
		}
		entries[hdr.Name] = true
	}
	for _, want := range []string{"betterhrbust", "betterhrbust.desktop", "betterhrbust.png", "BetterHRBUSTCLI", "BetterHRBUSTTUI", "install.sh"} {
		if !entries[want] {
			t.Fatalf("tar.gz 缺少 %q：%v", want, entries)
		}
	}

	// 验证 .deb ar magic 与 control 内容（不含 libwebkit / libgtk）
	cliDeb, err := os.ReadFile(filepath.Join(out, wantFiles[1]))
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.HasPrefix(cliDeb, []byte("!<arch>\n")) {
		t.Fatal("CLI .deb 缺少 !<arch> 头")
	}
	ctlFiles := readDebMemberTar(t, cliDeb, "control.tar.gz")
	ctl := ctlFiles["./control"]
	if !strings.Contains(ctl, "Package: betterhrbust-cli\n") || !strings.Contains(ctl, "Replaces: better-hrbust") || strings.Contains(ctl, "webkit") {
		t.Fatalf("CLI control 内容异常：\n%s", ctl)
	}
	dataFiles := readDebMemberTar(t, cliDeb, "data.tar.xz")
	if _, ok := dataFiles["./usr/bin/BetterHRBUSTCLI"]; !ok {
		t.Fatalf("CLI deb 缺少 /usr/bin/BetterHRBUSTCLI：%v", dataFiles)
	}
}

func readDebMemberTar(t *testing.T, deb []byte, targetName string) map[string]string {
	t.Helper()
	pos := len("!<arch>\n")
	for pos+60 <= len(deb) {
		hdr := deb[pos : pos+60]
		pos += 60
		name := strings.TrimSpace(string(hdr[0:16]))
		sizeStr := strings.TrimSpace(string(hdr[48:58]))
		var size int
		for _, ch := range sizeStr {
			if ch >= '0' && ch <= '9' {
				size = size*10 + int(ch-'0')
			}
		}
		payload := deb[pos : pos+size]
		pos += size
		if size%2 == 1 {
			pos++
		}
		if name == targetName {
			var stream io.Reader
			var err error
			if strings.HasSuffix(name, ".xz") {
				stream, err = xz.NewReader(bytes.NewReader(payload))
			} else {
				stream, err = gzip.NewReader(bytes.NewReader(payload))
			}
			if err != nil {
				t.Fatal(err)
			}
			tr := tar.NewReader(stream)
			out := map[string]string{}
			for {
				h, err := tr.Next()
				if err == io.EOF {
					break
				}
				if err != nil {
					t.Fatal(err)
				}
				if h.Typeflag == tar.TypeDir {
					continue
				}
				data, _ := io.ReadAll(tr)
				out[h.Name] = string(data)
			}
			return out
		}
	}
	t.Fatalf("在 deb 中未找到成员 %s", targetName)
	return nil
}

func TestSharedTerminalArchive(t *testing.T) {
	path := filepath.Join(t.TempDir(), "test.tar.gz")
	bin := filePayload{data: []byte("terminal"), mode: 0755}
	if err := writeTarball(path, map[string]filePayload{"BetterHRBUSTCLI": bin, "BetterHRBUSTTUI": bin}); err != nil {
		t.Fatal(err)
	}
	f, err := os.Open(path)
	if err != nil {
		t.Fatal(err)
	}
	defer f.Close()
	gz, err := gzip.NewReader(f)
	if err != nil {
		t.Fatal(err)
	}
	defer gz.Close()
	tr := tar.NewReader(gz)
	if _, err := tr.Next(); err != nil {
		t.Fatal(err)
	}
	h, err := tr.Next()
	if err != nil || h.Typeflag != tar.TypeLink || h.Linkname != "BetterHRBUSTCLI" || h.Name != "BetterHRBUSTTUI" {
		t.Fatalf("unexpected link %v: %v", h, err)
	}
}
