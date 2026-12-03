package app

import (
	"context"
	"errors"
	"path/filepath"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

func TestRestoreCachedLoadsAcrossRestart(t *testing.T) {
	tmp := t.TempDir()
	cfgPath := filepath.Join(tmp, "config.json")
	dataDir := filepath.Join(tmp, "data")
	s := New(Options{DataDir: dataDir, ConfigPath: cfgPath})

	options := campus.ClassroomQueryOptions{
		Areas: []campus.NamedOption{{ID: "a1", Name: "西区"}, {ID: "a2", Name: "南区"}},
		Weeks: []campus.IntOption{{ID: 3, Name: "第3周"}, {ID: 7, Name: "第7周"}},
	}
	buildings := campus.ClassroomQueryOptions{
		Buildings: []campus.NamedOption{{ID: "b1", Name: "一号楼"}, {ID: "b2", Name: "二号楼"}},
	}
	schedule := campus.ClassroomWeekSchedule{BuildingName: "二号楼", Week: 7}
	s.persistCache(model.KeyCacheClassroomOptions, options)
	s.persistCache(model.KeyCacheClassroomBuildings, classroomBuildingsCache{AreaID: "a2", Options: buildings})
	s.persistCache(model.KeyCacheClassroomSchedule, classroomScheduleCache{AreaID: "a2", BuildingID: "b2", Week: 7, Schedule: schedule})
	s.persistCache(model.KeyCacheEvaluationTasks, []campus.EvaluationTask{{Key: "t1", Course: "高等数学", Pending: true}})
	s.persistCache(model.KeyCacheSkillTests, campus.SkillTestScores{Headers: []string{"考试名称"}, Rows: [][]string{{"CET-4"}}})

	reopened := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	cs := &reopened.Classroom
	if !cs.Options.Ready || !cs.Options.Stale || cs.Area != 1 {
		t.Fatalf("classroom options not restored: %+v area=%d", cs.Options, cs.Area)
	}
	if !cs.Buildings.Ready || !cs.Buildings.Stale || cs.Building != 1 {
		t.Fatalf("buildings not restored/aligned: %+v building=%d", cs.Buildings, cs.Building)
	}
	if !cs.Schedule.Ready || !cs.Schedule.Stale || cs.Week != 1 || cs.Schedule.Value.BuildingName != "二号楼" {
		t.Fatalf("schedule not restored/aligned: %+v week=%d", cs.Schedule, cs.Week)
	}
	if !reopened.Evaluation.Tasks.Ready || !reopened.Evaluation.Tasks.Stale || len(reopened.Evaluation.Tasks.Value) != 1 {
		t.Fatalf("evaluation tasks not restored: %+v", reopened.Evaluation.Tasks)
	}
	if !reopened.SkillTests.Ready || !reopened.SkillTests.Stale || len(reopened.SkillTests.Value.Rows) != 1 {
		t.Fatalf("skill tests not restored: %+v", reopened.SkillTests)
	}
}

func TestLoadKeepsStaleValueOnError(t *testing.T) {
	tmp := t.TempDir()
	s := New(Options{
		DataDir: tmp, ConfigPath: filepath.Join(tmp, "config.json"),
		RunAsync: func(f func()) { f() },
	})
	dst := &LoadState[int]{Value: 42, Ready: true, Stale: true}
	load(s, dst, time.Second, func(context.Context) (int, error) { return 0, errors.New("offline") }, nil)
	if !dst.Ready || !dst.Stale || dst.Value != 42 || dst.Error == "" || dst.Busy {
		t.Fatalf("stale value should survive a failed refresh: %+v", dst)
	}
	load(s, dst, time.Second, func(context.Context) (int, error) { return 7, nil }, nil)
	if dst.Value != 7 || dst.Stale || !dst.Ready || dst.Error != "" {
		t.Fatalf("successful refresh should clear stale flag: %+v", dst)
	}
}

func TestApplyAcademicBaseClearsDesktopCaches(t *testing.T) {
	tmp := t.TempDir()
	cfgPath := filepath.Join(tmp, "config.json")
	dataDir := filepath.Join(tmp, "data")
	s := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	s.persistCache(model.KeyCacheEvaluationTasks, []campus.EvaluationTask{{Key: "t1", Pending: true}})
	s.persistPortalColumn("col#1", []campus.PortalArticleItem{{ID: "n1", Title: "通知"}})

	if err := s.ApplyAcademicBase("http://mirror.example.edu.cn/academic/", true); err != nil {
		t.Fatal(err)
	}
	reopened := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if reopened.Evaluation.Tasks.Ready {
		t.Fatal("evaluation cache should be cleared after base switch")
	}
	if reopened.portalCache != nil && len(reopened.portalCache.Columns) != 0 {
		t.Fatal("portal cache should be cleared after base switch")
	}
}

func TestSetProcessClassPersistsAndRestores(t *testing.T) {
	tmp := t.TempDir()
	cfgPath := filepath.Join(tmp, "config.json")
	dataDir := filepath.Join(tmp, "data")
	s := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if len(s.Process.Data.Semesters) == 0 || len(s.Process.Data.Semesters[0].Campuses) == 0 {
		t.Skip("no embedded teaching process data")
	}
	s.Process.Semester = 0
	semester := s.Process.Data.Semesters[0]
	if len(semester.Campuses[0].Classes) == 0 {
		t.Skip("no classes in first campus")
	}
	want := semester.Campuses[0].Classes[0].Name
	s.SetProcessClass(want)

	reopened := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	reopened.Process.Semester = 0
	reopened.MatchProcessClass()
	if reopened.Process.ClassName != want || !reopened.Process.GuessConfirmed {
		t.Fatalf("saved class not restored: got %q confirmed=%v want %q",
			reopened.Process.ClassName, reopened.Process.GuessConfirmed, want)
	}

	reopened.SetProcessClass("")
	fresh := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	fresh.Process.Semester = 0
	fresh.MatchProcessClass()
	if fresh.Process.ClassName == want && fresh.Process.GuessConfirmed {
		t.Fatal("cleared class should not be restored as confirmed")
	}
}

func TestClearOfflineCacheKeepsCredentialsAndOverrides(t *testing.T) {
	tmp := t.TempDir()
	cfgPath := filepath.Join(tmp, "config.json")
	dataDir := filepath.Join(tmp, "data")
	s := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if _, err := s.Writer.Apply(store.Patch{Set: map[string]string{
		model.KeyScores:          `[{"courseName":"高数"}]`,
		model.KeyProfile:         `{"realName":"张三"}`,
		model.KeySavedCredential: `{"username":"u","password":"p"}`,
		model.KeySessionFlag:     "true",
		model.KeyTimetableCustom: `{"customCourses":[]}`,
		model.KeyAcademicBase:    "http://mirror.example.edu.cn/academic/",
	}}); err != nil {
		t.Fatal(err)
	}
	s.persistCache(model.KeyCacheSkillTests, campus.SkillTestScores{Headers: []string{"x"}})
	s.ReloadSnapshot()

	s.ClearOfflineCache()

	for _, key := range []string{model.KeyScores, model.KeyProfile, model.KeyCacheSkillTests, model.KeySyncMeta} {
		if _, ok, err := s.Writer.ReadKey(key); err != nil || ok {
			t.Fatalf("key %s should be cleared: ok=%v err=%v", key, ok, err)
		}
	}
	for _, key := range []string{model.KeySavedCredential, model.KeySessionFlag, model.KeyTimetableCustom, model.KeyAcademicBase} {
		if _, ok, err := s.Writer.ReadKey(key); err != nil || !ok {
			t.Fatalf("key %s should be preserved: ok=%v err=%v", key, ok, err)
		}
	}
}
