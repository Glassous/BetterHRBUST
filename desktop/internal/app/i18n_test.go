package app

import (
	"encoding/json"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/i18n"
)

func TestLanguagePreferenceAndPersistence(t *testing.T) {
	dir := t.TempDir()
	cfgPath := filepath.Join(dir, "config.json")
	s := New(Options{DataDir: dir, ConfigPath: cfgPath})

	if got := s.LanguagePreference(); got != i18n.PrefSystem {
		t.Fatalf("expected default system preference, got %q", got)
	}

	s.SetLanguage(i18n.En)
	if got := s.Locale(); got != i18n.En {
		t.Fatalf("expected en locale, got %q", got)
	}
	if got := s.NavTitle("timetable"); got != "Timetable" {
		t.Fatalf("expected English nav title Timetable, got %q", got)
	}
	if got := s.T("desktop.settings.language"); got != "Language" {
		t.Fatalf("expected English label Language, got %q", got)
	}
	if got := s.T("common.cancel"); got != "Cancel" {
		t.Fatalf("expected core i18n fallback Cancel, got %q", got)
	}

	raw, err := os.ReadFile(cfgPath)
	if err != nil {
		t.Fatalf("expected config file to be written: %v", err)
	}
	var saved struct {
		UI struct {
			Language string `json:"language"`
		} `json:"ui"`
	}
	if err := json.Unmarshal(raw, &saved); err != nil {
		t.Fatalf("invalid config json: %v", err)
	}
	if saved.UI.Language != i18n.En {
		t.Fatalf("expected saved config ui.language=%q, got %q", i18n.En, saved.UI.Language)
	}

	s.SetLanguage(i18n.ZhCN)
	if got := s.Locale(); got != i18n.ZhCN {
		t.Fatalf("expected zh-CN locale, got %q", got)
	}
	if got := s.NavTitle("timetable"); got != "课程表" {
		t.Fatalf("expected Chinese nav title 课程表, got %q", got)
	}
}

func TestLanguageSwitchPreservesLoginAndGuideState(t *testing.T) {
	dir := t.TempDir()
	s := New(Options{DataDir: dir, ConfigPath: filepath.Join(dir, "config.json"), DisableIO: true})

	s.Login.Username = "2401234567"
	s.Login.Password = "secret"
	s.Login.Captcha = "1234"
	s.Guide = GuideState{Active: true, Index: 3}

	s.SetLanguage(i18n.En)

	if s.Login.Username != "2401234567" || s.Login.Password != "secret" || s.Login.Captcha != "1234" {
		t.Fatalf("login form inputs mutated on language switch: %+v", s.Login)
	}
	if !s.Guide.Active || s.Guide.Index != 3 {
		t.Fatalf("guide state mutated on language switch: %+v", s.Guide)
	}
}

func TestI18nFormattingAndDisplayMappings(t *testing.T) {
	if got := WeekdayShort(i18n.En, 1); got != "Mon" {
		t.Fatalf("expected Mon, got %q", got)
	}
	if got := WeekdayShort(i18n.En, 7); got != "Sun" {
		t.Fatalf("expected Sun, got %q", got)
	}
	if got := WeekLabel(i18n.En, 5); got != "Week 5" {
		t.Fatalf("expected Week 5, got %q", got)
	}
	if got := FormatDate(time.Date(2026, 12, 30, 13, 30, 0, 0, time.UTC)); got != "2026-12-30" {
		t.Fatalf("expected 2026-12-30, got %q", got)
	}
	if got := CourseTypeLabel(i18n.En, "必修"); got != "Required" {
		t.Fatalf("expected Required, got %q", got)
	}
	if got := CourseTypeLabel(i18n.En, "限选"); got != "Restricted Elective" {
		t.Fatalf("expected Restricted Elective, got %q", got)
	}
	if got := CourseTypeLabel(i18n.En, "任选"); got != "Free Elective" {
		t.Fatalf("expected Free Elective, got %q", got)
	}
	if got := GradeLevelLabel(i18n.En, "优秀"); got != "Excellent" {
		t.Fatalf("expected Excellent, got %q", got)
	}
	if got := GradeLevelLabel(i18n.ZhCN, "优秀"); got != "优秀" {
		t.Fatalf("expected raw zh-CN 优秀, got %q", got)
	}
	title, hint := LocalizedGuideStep(i18n.En, GuideSteps[0])
	if title == "" || hint == "" || title == GuideSteps[0].Title {
		t.Fatalf("expected localized English guide step, got %q / %q", title, hint)
	}
	opts := i18n.Options()
	if len(opts) != 3 {
		t.Fatalf("expected 3 language options, got %d", len(opts))
	}
}
