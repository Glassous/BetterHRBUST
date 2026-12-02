package store

import (
	"os"
	"path/filepath"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestWriterTimetableOverridesCRUD(t *testing.T) {
	dir := t.TempDir()
	w := NewWriter(dir)

	// 预先种一个其它缓存键，验证合并写不丢其它键
	if _, err := w.Apply(Patch{Set: map[string]string{model.KeySavedNumber: "20240001"}}); err != nil {
		t.Fatal(err)
	}

	// 新增并更新自定义课程
	added, _, err := w.UpsertCustomCourse(model.CustomCourseRecord{
		ID:         "c1",
		CourseName: "物理实验",
		Week:       3,
		Day:        2,
		SlotPeriod: 4,
	})
	if err != nil || added.CourseName != "物理实验" || added.Kind != "custom" {
		t.Fatalf("UpsertCustomCourse = %+v, err=%v", added, err)
	}
	updated, _, err := w.UpsertCustomCourse(model.CustomCourseRecord{
		ID:         "c1",
		CourseName: "光学实验",
		Week:       3,
		Day:        2,
		SlotPeriod: 4,
	})
	if err != nil || updated.CreatedAt != added.CreatedAt || updated.CourseName != "光学实验" {
		t.Fatalf("update preserve CreatedAt failed: %+v", updated)
	}

	// 调课 & 停课
	resched, _, err := w.UpsertTimetableReschedule(model.TimetableRescheduleRecord{
		ID:                   "r1",
		Week:                 5,
		TargetWeek:           6,
		TargetDay:            4,
		TargetCombineSection: 2,
		SourceMatch: model.RescheduleSourceMatch{
			CourseName:           "线性代数",
			OriginDay:            1,
			OriginCombineSection: 1,
		},
	})
	if err != nil || resched.TargetWeek != 6 {
		t.Fatalf("UpsertTimetableReschedule = %+v, err=%v", resched, err)
	}

	cancelRec := model.CancelledCourseRecord{
		ID:   "x1",
		Week: 5,
		SourceMatch: model.RescheduleSourceMatch{
			CourseName:           "离散数学",
			OriginDay:            3,
			OriginCombineSection: 2,
		},
		Reason: "五一放假",
	}
	if _, _, err := w.AddCancelledCourse(cancelRec); err != nil {
		t.Fatal(err)
	}
	// 同周同课同位置重复停课应去重跳过
	if _, report, err := w.AddCancelledCourse(model.CancelledCourseRecord{
		ID:          "x2",
		Week:        5,
		SourceMatch: cancelRec.SourceMatch,
	}); err != nil || report.Written != 0 {
		t.Fatalf("expected duplicate cancel skip, got written=%d err=%v", report.Written, err)
	}

	loaded, err := w.LoadTimetableOverrides()
	if err != nil {
		t.Fatal(err)
	}
	if len(loaded.CustomCourses) != 1 || len(loaded.Reschedules) != 1 || len(loaded.CancelledCourses) != 1 {
		t.Fatalf("loaded = %+v", loaded)
	}

	// 删除 / 恢复
	if removed, _, err := w.RemoveCustomCourse("c1"); err != nil || !removed {
		t.Fatalf("RemoveCustomCourse failed: removed=%v err=%v", removed, err)
	}
	if removed, _, err := w.RemoveTimetableReschedule("r1"); err != nil || !removed {
		t.Fatalf("RemoveTimetableReschedule failed: removed=%v err=%v", removed, err)
	}
	if removed, _, err := w.RemoveCancelledCourse("x1"); err != nil || !removed {
		t.Fatalf("RemoveCancelledCourse failed: removed=%v err=%v", removed, err)
	}

	// 验证原键 untouched
	savedNum, ok, err := w.ReadKey(model.KeySavedNumber)
	if err != nil || !ok || savedNum != "20240001" {
		t.Fatalf("other key lost: ok=%v val=%q err=%v", ok, savedNum, err)
	}

	// 损坏的 storage.json 绝不覆盖
	if err := os.WriteFile(filepath.Join(dir, StorageFileName), []byte("{broken"), 0o600); err != nil {
		t.Fatal(err)
	}
	if _, _, err := w.UpsertCustomCourse(model.CustomCourseRecord{CourseName: "should-fail"}); err == nil {
		t.Fatalf("expected error on corrupt storage.json")
	}
}
