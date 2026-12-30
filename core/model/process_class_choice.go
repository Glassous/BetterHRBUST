package model

import "strings"

const processClassPrefix = KeyProcessClass + ":v2:"

// ProcessClassChoiceKey separates a public guest choice from each authenticated cache.
// A remembered account and a contradictory profile are not a usable identity.
func (s *Snapshot) ProcessClassChoiceKey() string {
	if s == nil {
		return ""
	}
	if !s.LoggedIn() && !s.SessionExpired() {
		return processClassPrefix + "guest"
	}
	number, _ := s.Get(KeySavedNumber)
	a, b := strings.TrimSpace(number), strings.TrimSpace(s.Profile().StudentNumber)
	if a != "" && b != "" && a != b {
		return ""
	}
	if b != "" {
		return processClassPrefix + "user:" + b
	}
	if a != "" {
		return processClassPrefix + "user:" + a
	}
	return ""
}

// CanSuggestProcessClass requires a profile explicitly tied to the active account.
// A remembered login alone may load a choice, but cannot authenticate a cached profile.
func (s *Snapshot) CanSuggestProcessClass() bool {
	return s != nil && strings.TrimSpace(s.Profile().StudentNumber) != "" &&
		strings.HasPrefix(s.ProcessClassChoiceKey(), processClassPrefix+"user:")
}
