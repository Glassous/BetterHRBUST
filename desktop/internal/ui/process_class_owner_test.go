package ui

import (
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/egoist/mygo/ui"
	"path/filepath"
	"testing"
)

// Enter through the actual public teaching-process route as a guest, not through an academic account.
func TestProcessPublicPreviewCanBePinnedWithoutOverwritingOnNextBrowse(t *testing.T) {
	dir := t.TempDir()
	s := app.New(app.Options{DataDir: filepath.Join(dir, "data"), ConfigPath: filepath.Join(dir, "config.json")})
	s.Navigate("process")
	sem := s.Process.Data.Semesters[s.Process.Semester]
	c := sem.Campuses[0]
	first, second := c.Classes[0].Name, c.Classes[1].Name
	s.PreviewProcessClass(first)
	tt := ui.NewTester(BuildView(s), 1280, 1120)
	if !tt.HasText("设为我的班级") || !tt.HasText(first) {
		t.Fatal("public preview lacks explicit selection")
	}
	clickText(t, tt, "设为我的班级")
	if !s.Process.GuessConfirmed {
		t.Fatal("selection did not confirm")
	}
	s.PreviewProcessClass(second)
	tt = ui.NewTester(BuildView(s), 1280, 1120)
	if !tt.HasText(second) || !tt.HasText("设为我的班级") {
		t.Fatal("cannot preview another row")
	}
	s.MatchProcessClass()
	if s.Process.ClassName != first || !s.Process.GuessConfirmed {
		t.Fatal("browsing changed saved class")
	}
}
