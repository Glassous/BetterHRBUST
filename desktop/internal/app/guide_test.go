package app

import (
	"github.com/Glassous/BetterHRBUST/core/model"
	"testing"
)

func TestGuideRoutesAndReturn(t *testing.T) {
	s := New(Options{DisableIO: true, ReduceMotion: true})
	s.Navigate("settings")
	s.StartGuide(true)
	for i, step := range GuideSteps {
		if s.Guide.Index != i || !s.Guide.Active {
			t.Fatalf("lost step %d", i)
		}
		if step.Manual {
			if s.NavID == step.Nav {
				t.Fatalf("opened %s without user input", step.Nav)
			}
			s.Navigate(step.Nav)
		}
		if s.NavID != step.Nav || s.Router.Path() != RouteForNav(step.Nav) {
			t.Fatalf("wrong page at %d", i)
		}
		s.MoveGuide(1)
	}
	if s.Guide.Active || s.NavID != "settings" {
		t.Fatal("replay must return to settings")
	}
	s.StartGuide(false)
	s.MoveGuide(-1)
	if s.Guide.Index != 0 {
		t.Fatal("negative step")
	}
	for range GuideSteps {
		s.MoveGuide(1)
	}
	if s.NavID != "dashboard" || s.Guide.Active || s.ClearCacheConfirmOpen {
		t.Fatal("bad first finish")
	}
}

func TestGuideSavedProgressAndSkip(t *testing.T) {
	dir := t.TempDir()
	s := New(Options{DataDir: dir, ConfigPath: dir + "/config.json"})
	s.StartGuide(false)
	s.MoveGuide(1)
	s = New(Options{DataDir: dir, ConfigPath: dir + "/config.json"})
	if s.Guide.Active {
		t.Fatal("never cover login")
	}
	s.Snapshot = model.NewFromPairs(dir, map[string]string{model.KeySessionFlag: "true"})
	s.RestoreGuide(true)
	if s.NavID != "timetable" || !s.Guide.Active {
		t.Fatal("expected saved timetable step")
	}
	s.EndGuide()
	s.RestoreGuide(true)
	if s.Guide.Active {
		t.Fatal("shown again after skip")
	}
	s.StartGuide(true)
	s.MoveGuide(1)
	s.EndGuide()
	if s.NavID != "settings" {
		t.Fatal("replay exit destination")
	}
	s.RestoreGuide(true)
	if s.Guide.Active {
		t.Fatal("replay overwrote completion")
	}
}
