package store

import (
	"encoding/json"
	"github.com/Glassous/BetterHRBUST/core/model"
	"testing"
	"time"
)

func putScope(t *testing.T, w *Writer, account, student, year, term string, complete bool) string {
	t.Helper()
	scope := model.MakeAcademicScope(account, student, year, term)
	date := model.CampusDateString(time.Now())
	ctx := model.AcademicTermContext{Scope: scope, StartDate: date, ThroughDate: date}
	encode := func(v any) string { b, _ := json.Marshal(v); return string(b) }
	table := model.Timetable{}
	if complete {
		table.CompleteGrid = true
		table.VerifiedStudyScope = scope
	}
	if _, err := w.Apply(Patch{Set: map[string]string{model.KeyProfile: encode(model.Profile{StudentNumber: account, InternalID: student}),
		model.KeyAcademicTerm: encode(ctx), model.KeyTimetableCombine: encode(table), model.KeyTimetableBase: encode(table)}}); err != nil {
		t.Fatal(err)
	}
	return scope
}

func TestScopedOverridesDoNotRewriteOtherTerms(t *testing.T) {
	w := NewWriter(t.TempDir())
	originalProfile, _ := json.Marshal(model.Profile{StudentNumber: "sample-a", InternalID: "a"})
	if _, err := w.Apply(Patch{Set: map[string]string{model.KeyProfile: string(originalProfile)}}); err != nil {
		t.Fatal(err)
	}
	_, _, err := w.UpsertCustomCourse(model.CustomCourseRecord{ID: "legacy", CourseName: "旧版实验"})
	if err != nil {
		t.Fatal(err)
	}
	a := putScope(t, w, "sample-a", "a", "2026", "1", true)
	if x, _ := w.LoadTimetableOverrides(); len(x.CustomCourses) != 0 {
		t.Fatalf("legacy projected on first sync: %+v", x)
	}
	if x, _ := w.LoadLegacyTimetableOverrides(); len(x.CustomCourses) != 1 {
		t.Fatal("legacy record was lost")
	}
	if _, err = w.AdoptLegacyOverride(model.KeyTimetableCustom, "legacy", a); err != nil {
		t.Fatal(err)
	}
	if _, _, err = w.UpsertCustomCourse(model.CustomCourseRecord{AcademicScope: a, ID: "same", CourseName: "第一学期", Week: 3, Day: 1}); err != nil {
		t.Fatal(err)
	}
	b := putScope(t, w, "sample-a", "a", "2026", "2", true)
	x, _ := w.LoadTimetableOverrides()
	if len(x.CustomCourses) != 0 {
		t.Fatal("previous term shown in second term")
	}
	if _, _, err = w.UpsertCustomCourse(model.CustomCourseRecord{AcademicScope: a, ID: "stale"}); err == nil {
		t.Fatal("stale draft accepted")
	}
	if _, _, err = w.UpsertCustomCourse(model.CustomCourseRecord{AcademicScope: b, ID: "same", CourseName: "第二学期", Week: 3, Day: 1}); err != nil {
		t.Fatal(err)
	}
	if _, _, err = w.RemoveCustomCourseScoped("same", a); err == nil {
		t.Fatal("late removal accepted")
	}
	if x, _ = w.LoadTimetableOverrides(); len(x.CustomCourses) != 1 || x.CustomCourses[0].CourseName != "第二学期" {
		t.Fatal("wrong current term")
	}
	putScope(t, w, "sample-a", "a", "2026", "1", true)
	if x, _ = w.LoadTimetableOverrides(); len(x.CustomCourses) != 2 {
		t.Fatal("old term records were overwritten")
	}
	putScope(t, w, "sample-a", "a", "2026", "2", false)
	if _, _, err = w.UpsertCustomCourse(model.CustomCourseRecord{CourseName: "未确认"}); err == nil {
		t.Fatal("incomplete timetable should block edits")
	}
	putScope(t, w, "sample-b", "b", "2026", "2", true)
	if x, _ = w.LoadTimetableOverrides(); len(x.CustomCourses) != 0 {
		t.Fatal("cross-account records shown")
	}
}

func TestLegacyOwnerCannotBeReassigned(t *testing.T) {
	w := NewWriter(t.TempDir())
	profile, _ := json.Marshal(model.Profile{StudentNumber: "sample-a", InternalID: "a"})
	_, _ = w.Apply(Patch{Set: map[string]string{model.KeyProfile: string(profile)}})
	_, _, _ = w.UpsertCustomCourse(model.CustomCourseRecord{ID: "legacy", CourseName: "A 的旧实验"})
	b := putScope(t, w, "sample-b", "b", "2026", "2", true)
	if x, _ := w.LoadLegacyTimetableOverrides(); len(x.CustomCourses) != 0 {
		t.Fatal("legacy data exposed to B")
	}
	if _, err := w.AdoptLegacyOverride(model.KeyTimetableCustom, "legacy", b); err == nil {
		t.Fatal("B claimed A's legacy record")
	}
	a := putScope(t, w, "sample-a", "a", "2026", "2", true)
	if x, _ := w.LoadLegacyTimetableOverrides(); len(x.CustomCourses) != 1 {
		t.Fatal("A lost its archived record")
	}
	if _, err := w.AdoptLegacyOverride(model.KeyTimetableCustom, "legacy", a); err != nil {
		t.Fatal(err)
	}
}
