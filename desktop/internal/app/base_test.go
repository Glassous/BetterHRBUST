package app

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

func TestApplyAcademicBasePersistsAndResetsAcrossRestart(t *testing.T) {
	tmp := t.TempDir()
	cfgPath := filepath.Join(tmp, "config.json")
	dataDir := filepath.Join(tmp, "data")
	custom := "http://jwzx.example.edu.cn/academic/"

	s := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if err := s.ApplyAcademicBase(custom, true); err != nil {
		t.Fatalf("apply custom base: %v", err)
	}
	st, err := config.ReadDesktopAcademicBase(dataDir)
	if err != nil || !st.IsCustom || st.Custom != custom {
		t.Fatalf("storage should record custom base: %+v %v", st, err)
	}
	if s.Campus.BaseURL() != custom || s.Login.CustomBaseURL != custom || s.Settings.AcademicBaseURL != custom {
		t.Fatalf("in-memory state not aligned: campus=%q login=%q settings=%q",
			s.Campus.BaseURL(), s.Login.CustomBaseURL, s.Settings.AcademicBaseURL)
	}

	reopened := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if reopened.Campus.BaseURL() != custom || reopened.Login.CustomBaseURL != custom {
		t.Fatalf("custom base did not survive restart: %q", reopened.Campus.BaseURL())
	}

	// 切回官方：storage 键删除、config 清空、重建 State 不复活
	if err := reopened.ApplyAcademicBase(campus.OfficialBaseURL, true); err != nil {
		t.Fatalf("reset to official: %v", err)
	}
	if _, ok, err := store.NewWriter(dataDir).ReadKey(model.KeyAcademicBase); err != nil || ok {
		t.Fatalf("storage key should be deleted after reset: ok=%v err=%v", ok, err)
	}
	if reloaded := config.Load(cfgPath); reloaded.Academic.BaseURL != "" {
		t.Fatalf("config academic base should be empty after reset, got %q", reloaded.Academic.BaseURL)
	}
	fresh := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if fresh.Campus.BaseURL() != campus.OfficialBaseURL || fresh.Settings.AcademicBaseURL != campus.OfficialBaseURL {
		t.Fatalf("custom base resurrected after reset: %q", fresh.Campus.BaseURL())
	}

	// 空输入按官方处理（登录页留空场景）
	if err := fresh.ApplyAcademicBase(custom, true); err != nil {
		t.Fatal(err)
	}
	if err := fresh.ApplyAcademicBase("", true); err != nil {
		t.Fatalf("empty input should reset to official: %v", err)
	}
	if fresh.Campus.BaseURL() != campus.OfficialBaseURL {
		t.Fatalf("empty input did not reset base: %q", fresh.Campus.BaseURL())
	}
}

func TestSaveSettingsResetsBaseEvenWhenSharedAIBroken(t *testing.T) {
	tmp := t.TempDir()
	cfgPath := filepath.Join(tmp, "config.json")
	dataDir := filepath.Join(tmp, "data")
	custom := "http://jwzx.example.edu.cn/academic/"

	s := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if err := s.ApplyAcademicBase(custom, true); err != nil {
		t.Fatal(err)
	}
	// 损坏共享 AI 配置：ApplyDesktopAIPatch 会拒写，但不得阻断基址重置
	if err := os.WriteFile(filepath.Join(dataDir, "ai-config.json"), []byte("{broken"), 0o600); err != nil {
		t.Fatal(err)
	}
	s.Settings.AcademicBaseURL = campus.OfficialBaseURL
	if err := s.SaveSettings(); err != nil {
		t.Fatalf("SaveSettings should degrade AI failure to warning, got %v", err)
	}
	if !strings.Contains(s.Settings.SaveMessage, "AI 配置保存失败") {
		t.Fatalf("expected degraded warning message, got %q", s.Settings.SaveMessage)
	}
	st, err := config.ReadDesktopAcademicBase(dataDir)
	if err != nil || st.IsCustom {
		t.Fatalf("base reset was blocked by broken AI config: %+v %v", st, err)
	}
	fresh := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if fresh.Campus.BaseURL() != campus.OfficialBaseURL {
		t.Fatalf("custom base resurrected: %q", fresh.Campus.BaseURL())
	}
}

func TestSetSidebarExpandedPersistsAcrossRestart(t *testing.T) {
	tmp := t.TempDir()
	cfgPath := filepath.Join(tmp, "config.json")
	dataDir := filepath.Join(tmp, "data")

	s := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if !s.SidebarExpanded {
		t.Fatal("expected sidebar expanded by default")
	}
	s.SetSidebarExpanded(false)
	if reloaded := config.Load(cfgPath); reloaded.UI.Sidebar {
		t.Fatal("collapsed state was not written to config.json")
	}
	reopened := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if reopened.SidebarExpanded {
		t.Fatal("collapsed sidebar did not survive restart")
	}
	reopened.SetSidebarExpanded(true)
	fresh := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if !fresh.SidebarExpanded {
		t.Fatal("expanded sidebar did not survive restart")
	}
}

func TestApplyAcademicBaseSameValueDoesNotRewrite(t *testing.T) {
	tmp := t.TempDir()
	cfgPath := filepath.Join(tmp, "config.json")
	dataDir := filepath.Join(tmp, "data")
	custom := "http://jwzx.example.edu.cn/academic/"

	s := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if err := s.ApplyAcademicBase(custom, true); err != nil {
		t.Fatal(err)
	}
	storagePath := filepath.Join(dataDir, "storage.json")
	storageInfo, err := os.Stat(storagePath)
	if err != nil {
		t.Fatal(err)
	}
	cfgInfo, err := os.Stat(cfgPath)
	if err != nil {
		t.Fatal(err)
	}
	time.Sleep(20 * time.Millisecond)
	if err := s.ApplyAcademicBase(custom, true); err != nil {
		t.Fatalf("re-apply same base: %v", err)
	}
	afterStorage, err := os.Stat(storagePath)
	if err != nil {
		t.Fatal(err)
	}
	afterCfg, err := os.Stat(cfgPath)
	if err != nil {
		t.Fatal(err)
	}
	if !afterStorage.ModTime().Equal(storageInfo.ModTime()) || !afterCfg.ModTime().Equal(cfgInfo.ModTime()) {
		t.Fatal("re-applying unchanged base rewrote storage.json or config.json")
	}
}
