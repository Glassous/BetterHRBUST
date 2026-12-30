package app

import (
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/oauth"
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

func TestGuideWaitsForRetryAfterFirstVerifiedLogin(t *testing.T) {
	dir := t.TempDir()
	opts := Options{DataDir: dir, ConfigPath: dir + "/config.json"}
	s := New(opts)
	// No real credentials, network calls or user data.
	s.Snapshot = model.NewFromPairs(dir, map[string]string{
		model.KeySessionFlag: "true", model.KeySavedNumber: "fixture-account",
	})
	s.prepareGuideAfterVerifiedLogin()
	id, ok, err := s.Writer.ReadKey(guideKey)
	if err != nil || !ok || id != "await-sync" {
		t.Fatalf("first verified login must defer rather than lose guide: id=%q ok=%v err=%v", id, ok, err)
	}
	if s.Guide.Active {
		t.Fatal("guide shown before initial sync completes")
	}
	// Simulate closing the app after the initial sync fails.
	s = New(opts)
	s.Snapshot = model.NewFromPairs(dir, map[string]string{
		model.KeySessionFlag: "true", model.KeySavedNumber: "fixture-account",
	})
	s.RestoreGuide(false)
	if s.Guide.Active {
		t.Fatal("guide shown at cold start without a successful sync result")
	}
	s.resumeGuideAfterSuccessfulSync("other-account")
	if s.Guide.Active {
		t.Fatal("stale successful sync must not start the guide for another account")
	}
	s.resumeGuideAfterSuccessfulSync("fixture-account")
	if !s.Guide.Active || s.Guide.Index != 0 || s.Guide.Replay || s.NavID != "dashboard" {
		t.Fatal("successful retry should start the actual first-run guide")
	}
	s.MoveGuide(1)
	s.resumeGuideAfterSuccessfulSync("fixture-account")
	if !s.Guide.Active || s.Guide.Index != 1 {
		t.Fatal("later sync unexpectedly restarted active guide")
	}
	s.EndGuide()
	s.prepareGuideAfterVerifiedLogin()
	s.resumeGuideAfterSuccessfulSync("fixture-account")
	if s.Guide.Active {
		t.Fatal("completed guide must not be reopened")
	}
}

func TestGuideRetryDoesNotPromptLegacyUsersOrPendingOAuth(t *testing.T) {
	dir := t.TempDir()
	s := New(Options{DataDir: dir, ConfigPath: dir + "/config.json"})
	s.Snapshot = model.NewFromPairs(dir, map[string]string{
		model.KeySessionFlag: "true", model.KeySavedNumber: "fixture-account",
	})
	s.resumeGuideAfterSuccessfulSync("fixture-account")
	if s.Guide.Active {
		t.Fatal("manual sync alone must not opt legacy users into first-run guide")
	}
	s.OAuth.PendingReq = &oauth.AuthRequest{}
	s.prepareGuideAfterVerifiedLogin()
	if _, ok, err := s.Writer.ReadKey(guideKey); err != nil || ok {
		t.Fatalf("pending OAuth must not create guide progress: ok=%v err=%v", ok, err)
	}
	s.OAuth.PendingReq = nil
	s.prepareGuideAfterVerifiedLogin()
	s.OAuth.PendingReq = &oauth.AuthRequest{}
	s.resumeGuideAfterSuccessfulSync("fixture-account")
	if s.Guide.Active {
		t.Fatal("pending OAuth must not be covered by guide")
	}
	s.OAuth.PendingReq = nil
	s.resumeGuideAfterSuccessfulSync("fixture-account")
	if !s.Guide.Active {
		t.Fatal("deferred guide should still start after successful sync")
	}
}
