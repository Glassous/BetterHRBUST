package app

import (
	"encoding/json"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"time"

	"github.com/Glassous/BetterHRBUST/core/store"
)

// Only built-in capability tips are eligible. No competition/deadline feed is consulted.
type MascotTip uint8

const (
	NoMascotTip MascotTip = iota
	MascotTipTheme
	MascotTipAI
	MascotTipExamRoom
	MascotTipExamOverlap
)
const mascotPrefsKey = "desktop.mascot-tips.v1"

type mascotTipPrefs struct {
	Disabled   bool  `json:"disabled,omitempty"`
	ThemeAt    int64 `json:"theme_at,omitempty"`
	AIAt       int64 `json:"ai_at,omitempty"`
	ExamRoomAt int64 `json:"exam_room_at,omitempty"`
}

type mascotTipsState struct {
	prefs            mascotTipPrefs
	visits           [5]uint8
	overlapLabel     string
	pending, visible MascotTip
	sessionUsed      bool
}

func (m *mascotTipsState) enter(route string, manual bool) {
	m.pending, m.visible = NoMascotTip, NoMascotTip
	if !manual || m.sessionUsed || m.prefs.Disabled {
		return
	}
	var id MascotTip
	switch route {
	case "timetable":
		id = MascotTipAI
	case "exams":
		id = MascotTipTheme
	case "dashboard":
		id = MascotTipExamRoom
	default:
		return
	}
	// First visit is always quiet; rerendering the same route doesn't count.
	if m.visits[id] < 2 {
		m.visits[id]++
	}
	if m.visits[id] >= 2 {
		m.pending = id
	}
}

func (m *mascotTipsState) next(now time.Time, blocked bool) (MascotTip, bool) {
	if blocked || m.prefs.Disabled {
		m.pending, m.visible = NoMascotTip, NoMascotTip
		return NoMascotTip, false
	}
	id := m.pending
	m.pending = NoMascotTip
	if m.visible != NoMascotTip || id == NoMascotTip || m.sessionUsed {
		return m.visible, false
	}
	ts := now.Unix()
	last := max(m.prefs.ThemeAt, m.prefs.AIAt, m.prefs.ExamRoomAt)
	own := m.prefs.ThemeAt
	if id == MascotTipAI {
		own = m.prefs.AIAt
	} else if id == MascotTipExamRoom || id == MascotTipExamOverlap {
		own = m.prefs.ExamRoomAt
	}
	elapsed := func(stamp int64, days int64) bool { return stamp == 0 || (ts >= stamp && ts-stamp >= days*24*60*60) }
	if ts <= 0 || !elapsed(last, 7) || !elapsed(own, 30) {
		return NoMascotTip, false
	}
	if id == MascotTipAI {
		m.prefs.AIAt = ts
	} else if id == MascotTipExamRoom || id == MascotTipExamOverlap {
		m.prefs.ExamRoomAt = ts
	} else {
		m.prefs.ThemeAt = ts
	}
	m.visible, m.sessionUsed = id, true
	return id, true
}

func (s *State) loadMascotTips() {
	if s.DisableIO || s.Writer == nil {
		return
	}
	raw, ok, err := s.Writer.ReadKey(mascotPrefsKey)
	if err != nil {
		s.mascotTips.prefs.Disabled = true
		return
	}
	if ok && json.Unmarshal([]byte(raw), &s.mascotTips.prefs) != nil {
		s.mascotTips.prefs.Disabled = true
	}
}
func (s *State) saveMascotTips() bool {
	if s.DisableIO || s.Writer == nil {
		return true
	}
	b, err := json.Marshal(s.mascotTips.prefs)
	if err == nil {
		_, err = s.Writer.Apply(store.Patch{Set: map[string]string{mascotPrefsKey: string(b)}})
	}
	return err == nil
}
func (s *State) MascotTipsEnabled() bool { return !s.mascotTips.prefs.Disabled }
func (s *State) SetMascotTipsEnabled(enabled bool) {
	s.mascotTips.prefs.Disabled = !enabled
	s.DismissMascotTip()
	if !s.saveMascotTips() {
		s.Toast("提示偏好仅在本次生效，未能保存到本机")
	}
}
func (s *State) DismissMascotTip() {
	s.mascotTips.pending, s.mascotTips.visible = NoMascotTip, NoMascotTip
}

// Only explicitly opted-in routes may present a tip. A currently visible tip is cleared when a
// dialog/guide appears and is not replayed after dismissal. No timer, modal or service call.
func (s *State) CurrentMascotTip(now time.Time) MascotTip {
	blocked := (s.NavID != "exams" && s.NavID != "timetable" && s.NavID != "dashboard") || s.Snapshot == nil || !s.Snapshot.LoggedIn() || s.Snapshot.SessionExpired() ||
		s.Guide.Active || !s.Guide.Celebration.IsZero() || s.AISheetOpen || s.Syncing || s.ExportingCalendar ||
		s.QuickLoginOpen || s.UpdateDialogOpen || s.ClearCacheConfirmOpen || s.ThemePopoverOpen || s.OAuth.PendingReq != nil ||
		s.Portal.DetailOpen || s.Portal.NoticeOpen || s.NekoHub.PendingReq != nil || s.Timetable.DetailOpen || s.Timetable.WeekPopoverOpen ||
		s.TimetableEdit.Open || s.Overrides.Open || s.NoticeImport.Open
	// Do not count a hint as seen if the page restored a scrolled-down viewport.
	if s.mascotTips.visible == NoMascotTip && ((s.NavID == "timetable" && s.TimetableScroll.Y > 0) || (s.NavID == "exams" && s.ExamsScroll.Y > 0)) {
		blocked = true
	}
	if !blocked && s.NavID == "dashboard" && (s.mascotTips.pending == MascotTipExamRoom || s.mascotTips.visible == MascotTipExamRoom || s.mascotTips.visible == MascotTipExamOverlap) {
		rows, meta := s.Snapshot.Exams(), s.Snapshot.SyncMeta()
		match := academic.UpcomingExamOverlap(rows, meta, now)
		if s.mascotTips.visible == MascotTipExamOverlap {
			blocked = match == nil || match.Label() != s.mascotTips.overlapLabel
		} else if s.mascotTips.pending == MascotTipExamRoom && match != nil {
			s.mascotTips.overlapLabel = match.Label()
			s.mascotTips.pending = MascotTipExamOverlap
		} else {
			blocked = !academic.HasExamWithoutRoom(rows, meta, now)
		}
	}
	id, shown := s.mascotTips.next(now, blocked)
	if shown {
		_ = s.saveMascotTips()
	}
	return id
}

func (s *State) OpenMascotTip(id MascotTip) {
	if id == NoMascotTip || id != s.mascotTips.visible {
		return
	}
	s.DismissMascotTip()
	switch id {
	case MascotTipAI:
		s.AISheetOpen = true
		if !s.CanUseAI() {
			// Feature discovery also serves first-time users: open the same
			// settings panel they can reach from the AI welcome page.
			s.Settings.ShowAPIKey = false
			s.OpenAIPanel(true)
		} else {
			// A previously closed drawer may still have its panel expanded.
			s.AI.PanelOpen = false
		}
	case MascotTipTheme:
		s.Navigate("settings")
	case MascotTipExamRoom, MascotTipExamOverlap:
		s.Navigate("exams")
	}
}

func (s *State) MascotExamOverlapLabel() string { return s.mascotTips.overlapLabel }
