package ui

import (
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/egoist/mygo/ui"
	"testing"
	"time"
)

func TestTimetableLegacyRecoveryAndStaleDraft(t *testing.T) {
	s := newFixture(t, true, true)
	profile := s.Snapshot.Profile()
	profile.InternalID = "synthetic"
	date := model.CampusDateString(time.Now())
	seed := func(term string) {
		scope := model.MakeAcademicScope(profile.StudentNumber, profile.InternalID, "2026", term)
		combine, base := s.Snapshot.Timetable(false), s.Snapshot.Timetable(true)
		combine.CompleteGrid = true
		base.CompleteGrid = true
		combine.VerifiedStudyScope = scope
		base.VerifiedStudyScope = scope
		_, err := s.Writer.Apply(store.Patch{Set: map[string]string{model.KeyProfile: mustJSON(t, profile),
			model.KeyAcademicTerm:     mustJSON(t, model.AcademicTermContext{Scope: scope, StartDate: date, ThroughDate: date}),
			model.KeyTimetableCombine: mustJSON(t, combine), model.KeyTimetableBase: mustJSON(t, base)}})
		if err != nil {
			t.Fatal(err)
		}
		s.ReloadSnapshot()
	}
	if _, err := s.Writer.Apply(store.Patch{Set: map[string]string{model.KeyProfile: mustJSON(t, profile), model.KeyTimetableCustom: mustJSON(t, []model.CustomCourseRecord{{ID: "legacy", CourseName: "旧版实验", Week: 9, Day: 2}})}}); err != nil {
		t.Fatal(err)
	}
	seed("1")
	s.Navigate("timetable")
	tt := ui.NewTester(BuildView(s), 1280, 950)
	clickText(t, tt, "管理课表覆写")
	if !tt.HasText("旧版本的本地课程") || !tt.HasText("旧版实验") {
		t.Fatal("legacy recovery missing")
	}
	clickText(t, tt, "恢复到本学期")
	if len(s.Snapshot.CustomCourses()) != 1 {
		t.Fatal("legacy adoption failed")
	}
	clickText(t, tt, "关闭")
	clickText(t, tt, "新增自定义课程")
	s.TimetableEdit.Name = "旧编辑草稿"
	seed("2")
	tt.Frame()
	clickText(t, tt, "保存课表变更")
	if len(s.Snapshot.CustomCourses()) != 0 || !s.TimetableEdit.Open || s.TimetableEdit.Error == "" {
		t.Fatal("stale draft was saved or discarded")
	}
}
