package app

import (
	"encoding/json"
	"path/filepath"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestMascotTipFrequency(t *testing.T) {
	now := time.Unix(1700000000, 0)
	type tc struct {
		name      string
		last, own int
		expected  bool
	}
	for _, c := range []tc{
		{"new", 0, 0, true}, {"global day six", 6, 0, false}, {"global day seven", 7, 0, true},
		{"same day twenty-nine", 0, 29, false}, {"same day thirty", 0, 30, true}, {"clock behind", -1, 0, false},
	} {
		t.Run(c.name, func(t *testing.T) {
			m := mascotTipsState{}
			if c.last != 0 {
				m.prefs.AIAt = now.Add(-time.Duration(c.last) * 24 * time.Hour).Unix()
			}
			if c.own != 0 {
				m.prefs.ThemeAt = now.Add(-time.Duration(c.own) * 24 * time.Hour).Unix()
			}
			m.enter("exams", true)
			id, w := m.next(now, false)
			if id != NoMascotTip || w {
				t.Fatal("first visit should be quiet")
			}
			m.enter("settings", true)
			m.enter("exams", true)
			id, w = m.next(now, false)
			if (id == MascotTipTheme) != c.expected || w != c.expected {
				t.Fatalf("seen %v write %v", id, w)
			}
			if c.expected {
				id, w = m.next(now, true)
				if id != NoMascotTip || w {
					t.Fatal("modal should hide tip")
				}
				m.enter("timetable", true)
				m.enter("settings", true)
				m.enter("timetable", true)
				id, w = m.next(now.Add(31*24*time.Hour), false)
				if id != NoMascotTip || w {
					t.Fatal("more than one hint per app session")
				}
			}
		})
	}
}
func TestMascotTipQuietRoutesAndBlockedVisits(t *testing.T) {
	n := time.Unix(1700000000, 0)
	m := mascotTipsState{}
	for i := 0; i < 10; i++ {
		m.enter("timetable", false)
		m.enter("portal", true)
		if id, _ := m.next(n, false); id != NoMascotTip {
			t.Fatal(id)
		}
	}
	m.enter("timetable", true)
	m.enter("settings", true)
	m.enter("timetable", true)
	if id, _ := m.next(n, true); id != NoMascotTip {
		t.Fatal("blocked")
	}
	if id, _ := m.next(n, false); id != NoMascotTip {
		t.Fatal("do not pop up after interrupted entry")
	}
}
func TestMascotTipPersistence(t *testing.T) {
	dir := t.TempDir()
	o := Options{DataDir: dir, ConfigPath: filepath.Join(dir, "config.json"), ReduceMotion: true}
	fix := func() *State {
		s := New(o)
		s.Snapshot = model.NewFromPairs(dir, map[string]string{model.KeySessionFlag: "true"})
		return s
	}
	enter := func(s *State) { s.Navigate("exams"); s.Navigate("settings"); s.Navigate("exams") }
	n := time.Unix(1800000000, 0)
	s := fix()
	enter(s)
	if s.CurrentMascotTip(n) != MascotTipTheme {
		t.Fatal("theme not shown")
	}
	s = fix()
	enter(s)
	if s.CurrentMascotTip(n.Add(time.Hour)) != NoMascotTip {
		t.Fatal("cooldown lost after restart")
	}
	s.SetMascotTipsEnabled(false)
	s = fix()
	enter(s)
	if s.MascotTipsEnabled() || s.CurrentMascotTip(n.Add(33*24*time.Hour)) != NoMascotTip {
		t.Fatal("disable did not persist")
	}
	s.SetMascotTipsEnabled(true)
	s = fix()
	if !s.MascotTipsEnabled() {
		t.Fatal("reenable did not persist")
	}
	enter(s)
	if s.CurrentMascotTip(n.Add(33*24*time.Hour)) != MascotTipTheme {
		t.Fatal("reenabled hint not eligible")
	}
}

func TestMascotTipSuppressesRestoredScrollAndExpiredAccount(t *testing.T) {
	n := time.Unix(1800000000, 0)
	for _, scenario := range []string{"scrolled", "logged-out", "expired"} {
		t.Run(scenario, func(t *testing.T) {
			s := New(Options{DisableIO: true, ReduceMotion: true})
			if scenario == "expired" {
				s.Snapshot = model.NewFromPairs("", map[string]string{model.KeySessionFlag: "true", model.KeySessionExpired: "true"})
			}
			if scenario == "scrolled" {
				s.Snapshot = model.NewFromPairs("", map[string]string{model.KeySessionFlag: "true"})
				s.ExamsScroll.Y = 250
			}
			s.Navigate("exams")
			s.Navigate("settings")
			s.Navigate("exams")
			if s.CurrentMascotTip(n) != NoMascotTip {
				t.Fatal("ineligible tip")
			}
			if s.mascotTips.sessionUsed || s.mascotTips.prefs.ThemeAt != 0 {
				t.Fatal("invisible hint spent cooldown")
			}
		})
	}
}

func TestMascotTipUnconfiguredOpensOriginalSettings(t *testing.T) {
	now := time.Unix(1800000000, 0)
	for _, ready := range []bool{false, true} {
		name := "unconfigured"
		if ready {
			name = "configured"
		}
		t.Run(name, func(t *testing.T) {
			s := New(Options{DisableIO: true, ReduceMotion: true})
			s.Snapshot = model.NewFromPairs("", map[string]string{model.KeySessionFlag: "true"})
			s.Config.LLM.APIKey = ""
			s.Config.LLM.APIKeyEnv = ""
			s.Config.LLM.Enabled, s.Config.LLM.Consent = ready, ready
			if ready {
				s.Config.LLM.APIKey = "demo-key"
			}
			s.Navigate("timetable")
			s.Navigate("settings")
			s.Navigate("timetable")
			if s.CurrentMascotTip(now) != MascotTipAI {
				t.Fatal("hint must be independent of AI setup")
			}
			s.AI.PanelOpen = ready // previous hidden overlay state should not intercept this route.
			s.Settings.ShowAPIKey = true
			s.OpenMascotTip(MascotTipAI)
			if !s.AISheetOpen || s.AI.Streaming {
				t.Fatal("should open real AI without sending")
			}
			if !ready && (!s.AI.PanelOpen || s.AI.PanelTab != 1 || s.Settings.ShowAPIKey) {
				t.Fatal("missing key should open original masked AI settings")
			}
			if ready && s.AI.PanelOpen {
				t.Fatal("ready user should return to real conversation")
			}
		})
	}
}

func TestExamRoomMascotRechecksTheScheduleBeforeDisplay(t *testing.T) {
	now := time.Date(2026, 12, 30, 8, 0, 0, 0, time.UTC)
	s := New(Options{DisableIO: true})
	source := func(room string) *model.Snapshot {
		row := model.ExamRecord{CourseName: "示例", Time: "2026-12-30 17:00--18:00", Location: room}
		exams, _ := json.Marshal([]model.ExamRecord{row})
		m, _ := json.Marshal(model.SyncMeta{LastSyncAt: uint64(now.UnixMilli())})
		return model.NewFromPairs(t.TempDir(), map[string]string{model.KeyExams: string(exams), model.KeySyncMeta: string(m), model.KeySessionFlag: "true"})
	}
	s.Snapshot = source("")
	s.DisableIO = true
	s.NavID = "dashboard"
	s.mascotTips.enter("dashboard", true)
	if s.CurrentMascotTip(now) != NoMascotTip {
		t.Fatal("first visit")
	}
	s.mascotTips.enter("settings", true)
	s.mascotTips.enter("dashboard", true)
	if s.CurrentMascotTip(now) != MascotTipExamRoom {
		t.Fatal("missing room should surface")
	}
	s.Snapshot = source("H407")
	if s.CurrentMascotTip(now) != NoMascotTip {
		t.Fatal("do not keep an obsolete tip after room update")
	}
	s.mascotTips.visible = MascotTipExamRoom
	s.OpenMascotTip(MascotTipExamRoom)
	if s.NavID != "exams" {
		t.Fatal(s.NavID)
	}
}
