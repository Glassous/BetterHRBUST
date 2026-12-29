package app

import (
	"image"
	"image/png"
	"os"
	"path/filepath"
	"testing"
)

func TestAppearanceResetPreservesCover(t *testing.T) {
	dir := t.TempDir()
	s := New(Options{DataDir: dir})
	d := &s.Dashboard.Layout
	d.CoverFile = "old.png"
	d.CoverOffsetX = .44
	d.CoverOffsetY = -.7
	d.CoverZoom = 1.65
	if err := os.WriteFile(filepath.Join(dir, d.CoverFile), []byte("demo"), 0600); err != nil {
		t.Fatal(err)
	}
	if (Appearance{}).normalized(true).Landscape != "custom" {
		t.Fatal("legacy migration")
	}
	d.Appearance.Font = 1.297
	d.Appearance.Radius = 0
	d.Appearance.LandscapeMonet = true
	s.ChooseLandscape("forest")
	if s.UsingCover() || s.CurrentTheme().Shapes.Large != 0 || s.CurrentTheme().TextScale != 1.297 {
		t.Fatal("settings not applied")
	}
	restart := New(Options{DataDir: dir})
	if restart.Dashboard.Layout.Appearance != d.Appearance {
		t.Fatal("appearance lost")
	}
	restart.ResetAppearance()
	restart.ChooseLandscape("custom")
	restored := restart.Dashboard.Layout
	if !restart.UsingCover() || restored.CoverZoom != 1.65 || restored.CoverOffsetX != .44 || restored.CoverOffsetY != -.7 || restored.Appearance.Font != 1 || restored.Appearance.Radius != 1 {
		t.Fatalf("%+v", restored)
	}
	if _, err := os.Stat(filepath.Join(dir, d.CoverFile)); err != nil {
		t.Fatal(err)
	}
}

func TestAssistantCropValidation(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, "source.png")
	f, err := os.Create(path)
	if err != nil {
		t.Fatal(err)
	}
	if err = png.Encode(f, image.NewRGBA(image.Rect(0, 0, 80, 40))); err != nil {
		t.Fatal(err)
	}
	f.Close()
	src, err := readAvatar(path)
	if err != nil {
		t.Fatal(err)
	}
	crop := AvatarCrop{Source: src, X: 1, Y: 0, Zoom: 2}
	if crop.rect() != image.Rect(60, 0, 80, 20) {
		t.Fatal(crop.rect())
	}
	s := New(Options{DataDir: dir})
	s.SaveAvatar(crop.Image())
	if s.avatar == nil || New(Options{DataDir: dir}).avatar == nil {
		t.Fatal("missing saved avatar")
	}
	for _, bad := range [][]byte{[]byte("broken"), make([]byte, avatarLimit+1)} {
		if err = os.WriteFile(path, bad, 0600); err != nil {
			t.Fatal(err)
		}
		if _, err := readAvatar(path); err == nil {
			t.Fatal("accepted invalid avatar")
		}
	}
	if _, err := readAvatar(s.avatarPath()); err != nil {
		t.Fatal(err)
	}
	s.ResetAppearance()
	if s.avatar != nil {
		t.Fatal("avatar not reset")
	}
}
