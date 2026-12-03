package cli

import (
	"strings"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/academic"
)

func TestWrapKeepsWideCharsIntact(t *testing.T) {
	lines := Wrap("这是一段用于测试折行的中文内容", 10)
	for _, line := range lines {
		if w := academic.DisplayWidth(line); w > 10 {
			t.Fatalf("折行超宽（%d > 10）：%q", w, line)
		}
	}
	if strings.Join(lines, "") != "这是一段用于测试折行的中文内容" {
		t.Fatalf("折行丢失字符：%v", lines)
	}
}

func TestTablePadsByDisplayWidth(t *testing.T) {
	table := NewTable("课程", "学分").RightAlign(1)
	table.Push("高等数学", "5")
	table.Push("Math", "1.5")

	out, buf := CapturePrinter()
	table.Render(out)
	lines := strings.Split(strings.TrimSuffix(buf.String(), "\n"), "\n")
	if len(lines) != 4 {
		t.Fatalf("期望 4 行表格，实际 %d：\n%s", len(lines), buf.String())
	}
	w0 := academic.DisplayWidth(lines[0])
	for i := 1; i < len(lines); i++ {
		if wi := academic.DisplayWidth(lines[i]); wi != w0 {
			t.Fatalf("第 %d 行宽度不一致（%d != %d）：\n%s", i, wi, w0, buf.String())
		}
	}
}

func TestProgressBarIsASCIIAndClamped(t *testing.T) {
	if got := ProgressBar(5, 10, 10); got != "#####-----" {
		t.Fatalf("预期 #####-----，实际 %q", got)
	}
	if got := ProgressBar(20, 10, 4); got != "####" {
		t.Fatalf("超额完成不应溢出，实际 %q", got)
	}
	if got := ProgressBar(1, 0, 3); got != "---" {
		t.Fatalf("无要求学分时应输出 ---，实际 %q", got)
	}
}
