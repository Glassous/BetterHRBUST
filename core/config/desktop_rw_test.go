package config

import (
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

func TestDesktopAIReadWritePatchAndCorruptProtection(t *testing.T) {
	dir := t.TempDir()

	// 缺失文件返回默认值
	initial, err := ReadDesktopAI(dir)
	if err != nil {
		t.Fatalf("missing file should not error: %v", err)
	}
	if initial.BaseURL != desktopDefaultAIBaseURL || initial.Model != desktopDefaultAIModel || initial.TimeoutSeconds != 120 {
		t.Fatalf("unexpected defaults: %+v", initial)
	}

	// 局部写入与三态 key 测试
	en := true
	co := true
	modelChat := "deepseek-chat"
	key := "sk-secret-123"
	cfg, err := ApplyDesktopAIPatch(dir, DesktopAIPatch{
		Enabled: &en,
		Consent: &co,
		Model:   &modelChat,
		APIKey:  &key,
	})
	if err != nil {
		t.Fatal(err)
	}
	// deepseek official 下 deepseek-chat 自动归一化为 deepseek-flash
	if cfg.Model != "deepseek-flash" || cfg.APIKey != "sk-secret-123" {
		t.Fatalf("after first patch: %+v", cfg)
	}

	// 空 api_key 保留原有密钥
	blank := "   "
	timeoutInvalid := 9999
	cfg2, err := ApplyDesktopAIPatch(dir, DesktopAIPatch{
		APIKey:         &blank,
		TimeoutSeconds: &timeoutInvalid,
	})
	if err != nil {
		t.Fatal(err)
	}
	if cfg2.APIKey != "sk-secret-123" || cfg2.TimeoutSeconds != 120 {
		t.Fatalf("expected preserved key and clamped timeout, got %+v", cfg2)
	}

	// 脱敏视图不泄露密钥且不落盘 api_key_env
	view := RedactDesktopAI(cfg2, filepath.Join(dir, desktopAIConfigFile))
	if !view.HasKey || view.APIKeyMasked != "已设置（已隐藏）" {
		t.Fatalf("unexpected view: %+v", view)
	}
	rawDisk, err := os.ReadFile(filepath.Join(dir, desktopAIConfigFile))
	if err != nil {
		t.Fatal(err)
	}
	if strings.Contains(string(rawDisk), "api_key_env") {
		t.Fatalf("ai-config.json must not contain api_key_env: %s", string(rawDisk))
	}

	// clear_key 清除密钥
	clearTrue := true
	cfg3, err := ApplyDesktopAIPatch(dir, DesktopAIPatch{ClearKey: &clearTrue})
	if err != nil || cfg3.APIKey != "" {
		t.Fatalf("clear_key failed: %+v, err=%v", cfg3, err)
	}

	// 损坏文件绝不覆盖
	corruptContent := "{broken-json"
	if err := os.WriteFile(filepath.Join(dir, desktopAIConfigFile), []byte(corruptContent), 0o600); err != nil {
		t.Fatal(err)
	}
	if _, err := ApplyDesktopAIPatch(dir, DesktopAIPatch{Enabled: &en}); err == nil {
		t.Fatalf("expected error on corrupt ai-config.json")
	}
	afterCorrupt, _ := os.ReadFile(filepath.Join(dir, desktopAIConfigFile))
	if string(afterCorrupt) != corruptContent {
		t.Fatalf("corrupt ai-config.json must not be overwritten")
	}
}

func TestDesktopStorageAcademicBaseAndTheme(t *testing.T) {
	dir := t.TempDir()
	w := store.NewWriter(dir)
	if _, err := w.Apply(store.Patch{Set: map[string]string{model.KeySavedNumber: "20240099"}}); err != nil {
		t.Fatal(err)
	}

	// 写自定义教务地址
	st, _, err := WriteDesktopAcademicBase(dir, "mirror.example.edu")
	if err != nil || !st.IsCustom || st.Effective != "https://mirror.example.edu/academic/" {
		t.Fatalf("WriteDesktopAcademicBase = %+v, err=%v", st, err)
	}
	readBack, err := ReadDesktopAcademicBase(dir)
	if err != nil || readBack.Custom != st.Effective {
		t.Fatalf("ReadDesktopAcademicBase = %+v, err=%v", readBack, err)
	}

	// 写入主题
	theme, _, err := WriteDesktopTheme(dir, "dark")
	if err != nil || theme != "dark" {
		t.Fatalf("WriteDesktopTheme dark = %q, err=%v", theme, err)
	}
	if got, err := ReadDesktopTheme(dir); err != nil || got != "dark" {
		t.Fatalf("ReadDesktopTheme = %q, err=%v", got, err)
	}

	// 传入 system 删除主题键，同时验证非合法主题报错
	if _, _, err := WriteDesktopTheme(dir, "neon"); err == nil {
		t.Fatalf("expected error on invalid theme")
	}
	themeSys, _, err := WriteDesktopTheme(dir, "system")
	if err != nil || themeSys != "system" {
		t.Fatalf("WriteDesktopTheme system = %q, err=%v", themeSys, err)
	}
	if _, exists, err := w.ReadKey(model.KeyTheme); err != nil || exists {
		t.Fatalf("expected KeyTheme deleted on system, exists=%v err=%v", exists, err)
	}

	// 写入官方地址等价于删除键重置
	resetSt, _, err := WriteDesktopAcademicBase(dir, campus.OfficialBaseURL)
	if err != nil || resetSt.IsCustom || resetSt.Custom != "" {
		t.Fatalf("reset base = %+v, err=%v", resetSt, err)
	}
	if _, exists, err := w.ReadKey(model.KeyAcademicBase); err != nil || exists {
		t.Fatalf("expected KeyAcademicBase deleted, exists=%v err=%v", exists, err)
	}

	// 其它缓存键完好
	if val, ok, err := w.ReadKey(model.KeySavedNumber); err != nil || !ok || val != "20240099" {
		t.Fatalf("unrelated key lost: ok=%v val=%q err=%v", ok, val, err)
	}
}
