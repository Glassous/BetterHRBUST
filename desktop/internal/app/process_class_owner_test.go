package app

import (
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
	"path/filepath"
	"testing"
)

func TestClassChoiceAccountSwitchGuestPreviewAndRestore(t *testing.T) {
	dir := t.TempDir()
	s := New(Options{DataDir: filepath.Join(dir, "data"), ConfigPath: filepath.Join(dir, "config.json")})
	s.Process.Semester = 0
	campus := s.Process.Data.Semesters[0].Campuses[0]
	first, second := campus.Classes[0].Name, campus.Classes[1].Name
	raw := map[string]string{model.KeyProcessClass: `{"name":"仅属于旧设备的班级"}`}
	apply := func(set map[string]string) {
		t.Helper()
		if _, err := s.Writer.Apply(store.Patch{Set: set}); err != nil {
			t.Fatal(err)
		}
		s.ReloadSnapshot()
	}
	apply(raw)
	s.MatchProcessClass()
	if s.Process.ClassName != "" || s.Process.GuessConfirmed {
		t.Fatal("legacy record became a guest confirmation")
	}
	s.SetProcessClass(first)
	account := func(n string, login string) {
		apply(map[string]string{model.KeySavedNumber: n, model.KeySessionFlag: login, model.KeyProfile: `{"studentNumber":"` + n + `"}`})
	}
	account("sample-A", "true")
	if s.Process.ClassName != "" {
		t.Fatal("A inherited guest")
	}
	s.SetProcessClass(second)
	s.PreviewProcessClass(first)
	s.MatchProcessClass()
	if s.Process.ClassName != second || !s.Process.GuessConfirmed {
		t.Fatal("public browsing overwrote confirmed class")
	}
	account("sample-B", "true")
	if s.Process.ClassName != "" {
		t.Fatal("B inherited A")
	}
	s.SetProcessClass(first)
	account("sample-A", "true")
	if s.Process.ClassName != second || !s.Process.GuessConfirmed {
		t.Fatal("A lost its class")
	}
	account("sample-A", "false")
	if s.Process.ClassName != first || !s.Process.GuessConfirmed {
		t.Fatal("logout did not switch back to guest")
	}
	account("sample-B", "true")
	if s.Process.ClassName != first {
		t.Fatal("B lost its own class")
	}
}
