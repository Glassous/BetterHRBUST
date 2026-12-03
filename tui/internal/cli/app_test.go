package cli

import (
	"encoding/json"
	"io"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/parity"
	"github.com/Glassous/BetterHRBUST/core/store"
)

func captureRun(t *testing.T, mode EntryMode, args ...string) (stdoutText, stderrText string, code int) {
	t.Helper()
	origOut, origErr := os.Stdout, os.Stderr
	outR, outW, err := os.Pipe()
	if err != nil {
		t.Fatal(err)
	}
	errR, errW, err := os.Pipe()
	if err != nil {
		t.Fatal(err)
	}
	os.Stdout = outW
	os.Stderr = errW

	outCh := make(chan string, 1)
	errCh := make(chan string, 1)
	go func() { b, _ := io.ReadAll(outR); outCh <- string(b) }()
	go func() { b, _ := io.ReadAll(errR); errCh <- string(b) }()

	code = Run(mode, args)

	_ = outW.Close()
	_ = errW.Close()
	os.Stdout = origOut
	os.Stderr = origErr
	stdoutText = <-outCh
	stderrText = <-errCh
	_ = outR.Close()
	_ = errR.Close()
	return stdoutText, stderrText, code
}

func copyFixture(t *testing.T) string {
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
		t.Fatal(err)
	}
	return root
}

func TestTextCommandsSucceedAndMaskSensitiveFields(t *testing.T) {
	dir := copyFixture(t)
	commands := [][]string{
		{"status"},
		{"summary", "--date", "2026-11-13"},
		{"timetable", "--date", "2026-11-13"},
		{"scores"},
		{"scores", "--merged"},
		{"exams", "--all"},
		{"plan"},
		{"notices"},
		{"profile"},
		{"courses"},
		{"doctor"},
		{"check"},
		{"skill"},
	}

	for _, cmd := range commands {
		args := append([]string{}, cmd...)
		if cmd[0] != "skill" {
			args = append(args, "--data-dir", dir)
		}
		out, errOut, code := captureRun(t, ModeCLI, args...)
		if code != 0 {
			t.Fatalf("%v 文本命令失败（%d）：stdout=%s stderr=%s", cmd, code, out, errOut)
		}
		if strings.TrimSpace(out) == "" {
			t.Fatalf("%v 文本输出不应为空", cmd)
		}
		for _, secret := range []string{
			"110101199001011234",
			"13800001111",
			"zhangsan@example.com",
			"b2JmdXNjYXRlZA==",
		} {
			if strings.Contains(out, secret) {
				t.Fatalf("%v 泄露了敏感明文 %q", cmd, secret)
			}
		}
	}
}

func TestTextBlockedExitCodesGoToStderr(t *testing.T) {
	empty := t.TempDir()
	out, errOut, code := captureRun(t, ModeCLI, "scores", "--data-dir", empty)
	if code != store.ExitNeedLogin {
		t.Fatalf("无数据应返回退出码 %d，实际 %d", store.ExitNeedLogin, code)
	}
	if out != "" {
		t.Fatalf("非 JSON 报错不应污染 stdout：%q", out)
	}
	if !strings.Contains(errOut, "无法查询") {
		t.Fatalf("非 JSON 报错应写入 stderr：%q", errOut)
	}

	noData := t.TempDir()
	if err := os.WriteFile(filepath.Join(noData, "storage.json"), []byte(`{"better_hrbust_has_session":"true"}`), 0o600); err != nil {
		t.Fatal(err)
	}
	_, errOut, code = captureRun(t, ModeCLI, "scores", "--data-dir", noData)
	if code != store.ExitNoData {
		t.Fatalf("已登录但无缓存应返回 %d，实际 %d（%s）", store.ExitNoData, code, errOut)
	}
}

func TestDoctorIncludesCalendarJSON(t *testing.T) {
	dir := copyFixture(t)
	out, _, code := captureRun(t, ModeCLI, "--json", "doctor", "--data-dir", dir)
	if code != 0 {
		t.Fatalf("doctor 失败：%d\n%s", code, out)
	}
	var decoded map[string]any
	if err := json.Unmarshal([]byte(out), &decoded); err != nil {
		t.Fatal(err)
	}
	data := decoded["data"].(map[string]any)
	if _, ok := data["calendar"]; !ok {
		t.Fatalf("doctor 缺少 calendar 字段：%v", data)
	}
}

func TestBothModesRefuseInteractiveWithoutTTY(t *testing.T) {
	dir := copyFixture(t)
	for _, tc := range []struct {
		mode EntryMode
		args []string
	}{
		{ModeTUI, []string{"--data-dir", dir}},
		{ModeCLI, []string{"tui", "--data-dir", dir}},
		{ModeCLI, []string{"login", "--data-dir", dir}},
	} {
		_, errOut, code := captureRun(t, tc.mode, tc.args...)
		if code != store.ExitError || !strings.Contains(errOut, "交互式终端") {
			t.Fatalf("%s %v 非 TTY 应报错并返回 1：code=%d stderr=%q", tc.mode, tc.args, code, errOut)
		}
	}
}
