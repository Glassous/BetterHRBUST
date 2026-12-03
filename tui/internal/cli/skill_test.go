package cli

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

func TestSkillTextHasValidFrontmatterAndCommands(t *testing.T) {
	text := strings.TrimPrefix(SkillText(), "\ufeff")
	lines := strings.Split(strings.ReplaceAll(text, "\r\n", "\n"), "\n")
	if len(lines) < 3 || lines[0] != "---" {
		t.Fatalf("SKILL 必须以 YAML frontmatter 开头：%q", text[:min(len(text), 80)])
	}
	if !strings.Contains(text, "name: betterhrbust") || !strings.Contains(text, "description:") {
		t.Fatal("SKILL frontmatter 缺少 name/description")
	}
	for _, cmd := range []string{"status", "summary", "timetable", "scores", "exams", "plan", "doctor", "sync", "tui"} {
		if !strings.Contains(text, cmd) {
			t.Fatalf("SKILL 未覆盖命令 %q", cmd)
		}
	}
	for _, want := range []string{"--json", "退出码", "--year", "--term"} {
		if !strings.Contains(text, want) {
			t.Fatalf("SKILL 缺少关键字 %q", want)
		}
	}
}

func TestResolveSkillTargetDirAndFile(t *testing.T) {
	base := "/tmp/skills"
	if runtime.GOOS == "windows" {
		base = `D:\skills`
	}
	if got := resolveSkillTarget(base); got != filepath.Join(base, "betterhrbust", "SKILL.md") {
		t.Fatalf("目录目标解析错误：%q", got)
	}
	if got := resolveSkillTarget("custom.md"); got != "custom.md" {
		t.Fatalf("文件目标解析错误：%q", got)
	}
	if got := resolveSkillTarget("CUSTOM.MD"); got != "CUSTOM.MD" {
		t.Fatalf("大写后缀解析错误：%q", got)
	}
}

func TestSkillSaveRefusesToOverwriteForeignFile(t *testing.T) {
	root := t.TempDir()
	foreign := filepath.Join(root, "own.md")
	if err := os.WriteFile(foreign, []byte("用户自己的文档"), 0o644); err != nil {
		t.Fatal(err)
	}
	if err := writeSkill(foreign); err == nil {
		t.Fatal("不得覆盖非 BetterHRBUST 的文档")
	}

	out, buf := CapturePrinter()
	code := runSkill(out, Options{Save: root})
	if code != 0 {
		t.Fatalf("初次保存失败（%d）：%s", code, buf.String())
	}
	saved := filepath.Join(root, "betterhrbust", "SKILL.md")
	data, err := os.ReadFile(saved)
	if err != nil || string(data) != SkillText() {
		t.Fatalf("写入内容不符：%v", err)
	}
	// 版本升级时允许覆盖本工具写出的 SKILL
	if err := writeSkill(saved); err != nil {
		t.Fatalf("允许覆盖本工具自己的 SKILL 失败：%v", err)
	}
}
