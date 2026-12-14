package main

import (
	"io"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/parity"
)

func capture(t *testing.T, args ...string) (string, int) {
	t.Helper()
	original := os.Stdout
	reader, writer, err := os.Pipe()
	if err != nil {
		t.Fatalf("创建管道失败：%v", err)
	}
	os.Stdout = writer

	done := make(chan string, 1)
	go func() {
		content, _ := io.ReadAll(reader)
		done <- string(content)
	}()

	code := run(args)

	_ = writer.Close()
	os.Stdout = original
	output := <-done
	_ = reader.Close()
	return output, code
}

func fixtureDir(t *testing.T) string {
	t.Helper()
	dir, err := parity.Dir()
	if err != nil {
		t.Fatalf("定位共享目录失败：%v", err)
	}
	content, err := os.ReadFile(filepath.Join(dir, "fixtures", "storage-full.json"))
	if err != nil {
		t.Fatalf("读取夹具失败：%v", err)
	}
	root := t.TempDir()
	if err := os.WriteFile(filepath.Join(root, "storage.json"), content, 0o600); err != nil {
		t.Fatalf("写入夹具失败：%v", err)
	}
	return root
}

func TestCLIDefaultShowsHelpAndExitsZero(t *testing.T) {
	output, code := capture(t)
	if code != 0 {
		t.Fatalf("无参数应输出帮助并返回 0，实际 %d", code)
	}
	if !strings.Contains(output, "BetterHRBUSTCLI") || !strings.Contains(output, "tui") {
		t.Fatalf("CLI 帮助输出异常：%s", output)
	}
}

func TestCLIVersionContainsBetterHRBUSTCLI(t *testing.T) {
	output, code := capture(t, "--version")
	if code != 0 {
		t.Fatalf("退出码应为 0，实际 %d", code)
	}
	if !strings.Contains(output, "BetterHRBUSTCLI") {
		t.Fatalf("CLI 版本标识应为 BetterHRBUSTCLI，实际 %q", output)
	}
}

func TestCLITextAndJSONParity(t *testing.T) {
	dir := fixtureDir(t)

	// 文本模式成绩（含 --year / --term 筛选）
	output, code := capture(t, "scores", "--data-dir", dir, "--year", "2025", "--term", "秋")
	if code != 0 {
		t.Fatalf("CLI 文本查询失败（%d）：%s", code, output)
	}
	if !strings.Contains(output, "高等数学") || strings.Contains(output, "通识写作") {
		t.Fatalf("成绩输出筛选结果异常：%s", output)
	}

	// 单日课表（--date）
	tt, code := capture(t, "timetable", "--data-dir", dir, "--date", "2026-11-13")
	if code != 0 {
		t.Fatalf("CLI 课表查询失败（%d）：%s", code, tt)
	}
	if !strings.Contains(tt, "周一") && !strings.Contains(tt, "周五") && !strings.Contains(tt, "2026-11-13") {
		t.Fatalf("单日课表输出异常：%s", tt)
	}

	// tui 子命令在非 TTY / --json 模式下应返回退出码 1
	if _, tuiCode := capture(t, "--json", "tui"); tuiCode != 1 {
		t.Fatalf("tui --json 应返回 1，实际 %d", tuiCode)
	}
}

func TestTerminalEntryMode(t *testing.T) {
	for path, want := range map[string]string{"BetterHRBUSTTUI.exe": "tui", "bin/betterhrbust-tui": "tui", "BETTERHRBUSTTUI": "tui", "BetterHRBUSTCLI.exe": "cli", "betterhrbust-cli": "cli"} {
		if got := entryMode(path); string(got) != want {
			t.Errorf("%s: %s, want %s", path, got, want)
		}
	}
}
