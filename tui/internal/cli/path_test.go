package cli

import (
	"runtime"
	"strings"
	"testing"
)

func TestMergeAndRemovePathCaseInsensitiveAndTrimmed(t *testing.T) {
	updated, changed := MergePath(`C:\Windows\System32;D:\Tools\`, `d:\tools`)
	if changed || updated != "" {
		t.Fatalf("同目录大小写及尾斜杠差异不应重复追加：changed=%v updated=%q", changed, updated)
	}

	updated, changed = MergePath(`C:\Windows\System32;`, `D:\Program Files\BetterHRBUST`)
	if !changed || updated != `C:\Windows\System32;D:\Program Files\BetterHRBUST` {
		t.Fatalf("追加失败：changed=%v updated=%q", changed, updated)
	}

	updated, changed = MergePath("", `D:\BetterHRBUST`)
	if !changed || updated != `D:\BetterHRBUST` {
		t.Fatalf("空 PATH 追加失败：changed=%v updated=%q", changed, updated)
	}

	removed, changed := RemovePath(`C:\A;"d:\Program Files\BetterHRBUST\";C:\B`, `D:\Program Files\BetterHRBUST`)
	if !changed || removed != `C:\A;C:\B` {
		t.Fatalf("移除失败：changed=%v removed=%q", changed, removed)
	}

	removed, changed = RemovePath(`C:\A;C:\B`, `D:\Missing`)
	if changed || removed != "" {
		t.Fatalf("不存在目录移除应 unchanged：changed=%v removed=%q", changed, removed)
	}
}

func TestRunPathNonWindowsPrintAndInstallGuard(t *testing.T) {
	if runtime.GOOS == "windows" {
		t.Skip("本用例验证非 Windows 平台行为")
	}

	out, buf := CapturePrinter()
	code := runPath(out, Options{PathAction: PathPrint, PathScope: ScopeAuto})
	if code != 0 {
		t.Fatalf("非 Windows print 应返回 0，实际 %d", code)
	}
	if strings.TrimSpace(buf.String()) == "" && out != nil {
		// 空 PATH 也算合法输出，但一般 CI/开发机不为空
	}

	outErr, bufErr := CapturePrinter()
	code = runPath(outErr, Options{PathAction: PathInstall, PathScope: ScopeUser, Dir: "/tmp"})
	if code != 1 || !strings.Contains(bufErr.String(), "当前平台") {
		t.Fatalf("非 Windows --install 应返回明确错误：%d %q", code, bufErr.String())
	}
}
