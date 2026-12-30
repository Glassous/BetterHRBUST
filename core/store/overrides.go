package store

import (
	"encoding/json"
	"path/filepath"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
)

// TimetableOverrides 表示持久化在 storage.json 中的课表覆写集合。
type TimetableOverrides struct {
	CustomCourses    []model.CustomCourseRecord        `json:"customCourses"`
	Reschedules      []model.TimetableRescheduleRecord `json:"reschedules"`
	CancelledCourses []model.CancelledCourseRecord     `json:"cancelledCourses"`
}

// ReadKeys 读取 storage.json 中的全量字符串键值（文件不存在返回空表，JSON 损坏报错且不覆盖）。
func (w *Writer) ReadKeys() (map[string]string, error) {
	return readRawMap(filepath.Join(w.dir, StorageFileName))
}

// ReadKey 读取 storage.json 中的单个键值。
func (w *Writer) ReadKey(key string) (string, bool, error) {
	raw, err := w.ReadKeys()
	if err != nil {
		return "", false, err
	}
	v, ok := raw[key]
	return v, ok, nil
}

// LoadTimetableOverrides 从磁盘读取并容错解码三种课表覆写列表（自定义课程、调课、停课）。
func (w *Writer) LoadTimetableOverrides() (TimetableOverrides, error) {
	path := filepath.Join(w.dir, StorageFileName)
	raw, err := readRawMap(path)
	if err != nil {
		return TimetableOverrides{}, err
	}
	snap := model.New(w.dir, path, len(raw) > 0, "", 0, raw)
	return TimetableOverrides{
		CustomCourses:    snap.CustomCourses(),
		Reschedules:      snap.Reschedules(),
		CancelledCourses: snap.CancelledCourses(),
	}, nil
}

// UpsertCustomCourse 新增或按 ID 更新自定义/实验课程并安全合并写回 storage.json。
func (w *Writer) UpsertCustomCourse(record model.CustomCourseRecord) (model.CustomCourseRecord, WriteReport, error) {
	var saved model.CustomCourseRecord
	report, err := w.mutateOverrides(model.KeyTimetableCustom, func(cur *TimetableOverrides, nowMillis int64) (any, bool) {
		next, normalized := academic.UpsertCustomCourse(cur.CustomCourses, record, nowMillis)
		saved = normalized
		return next, true
	})
	return saved, report, err
}

// RemoveCustomCourse 按 ID 删除自定义/实验课程并安全合并写回 storage.json。
func (w *Writer) RemoveCustomCourse(id string) (bool, WriteReport, error) {
	var removed bool
	report, err := w.mutateOverrides(model.KeyTimetableCustom, func(cur *TimetableOverrides, _ int64) (any, bool) {
		next, ok := academic.RemoveCustomCourse(cur.CustomCourses, id)
		removed = ok
		return next, ok
	})
	return removed, report, err
}

// UpsertTimetableReschedule 新增或按 ID 更新临时调课记录并安全合并写回 storage.json。
func (w *Writer) UpsertTimetableReschedule(
	record model.TimetableRescheduleRecord,
) (model.TimetableRescheduleRecord, WriteReport, error) {
	var saved model.TimetableRescheduleRecord
	report, err := w.mutateOverrides(model.KeyTimetableReschedules, func(cur *TimetableOverrides, nowMillis int64) (any, bool) {
		next, normalized := academic.UpsertTimetableReschedule(cur.Reschedules, record, nowMillis)
		saved = normalized
		return next, true
	})
	return saved, report, err
}

// RemoveTimetableReschedule 按 ID 撤销临时调课记录并安全合并写回 storage.json。
func (w *Writer) RemoveTimetableReschedule(id string) (bool, WriteReport, error) {
	var removed bool
	report, err := w.mutateOverrides(model.KeyTimetableReschedules, func(cur *TimetableOverrides, _ int64) (any, bool) {
		next, ok := academic.RemoveTimetableReschedule(cur.Reschedules, id)
		removed = ok
		return next, ok
	})
	return removed, report, err
}

// AddCancelledCourse 新增停课/取消排课记录（同周同课同位置去重跳过），并安全合并写回 storage.json。
func (w *Writer) AddCancelledCourse(
	record model.CancelledCourseRecord,
) (model.CancelledCourseRecord, WriteReport, error) {
	var saved model.CancelledCourseRecord
	report, err := w.mutateOverrides(model.KeyTimetableCancelled, func(cur *TimetableOverrides, nowMillis int64) (any, bool) {
		next, normalized, added := academic.AddCancelledCourse(cur.CancelledCourses, record, nowMillis)
		saved = normalized
		return next, added
	})
	return saved, report, err
}

// RemoveCancelledCourse 按 ID 恢复停课/取消排课记录并安全合并写回 storage.json。
func (w *Writer) RemoveCancelledCourse(id string) (bool, WriteReport, error) {
	var removed bool
	report, err := w.mutateOverrides(model.KeyTimetableCancelled, func(cur *TimetableOverrides, _ int64) (any, bool) {
		next, ok := academic.RemoveCancelledCourse(cur.CancelledCourses, id)
		removed = ok
		return next, ok
	})
	return removed, report, err
}

func (w *Writer) mutateOverrides(
	storageKey string,
	transform func(cur *TimetableOverrides, nowMillis int64) (any, bool),
) (WriteReport, error) {
	path := filepath.Join(w.dir, StorageFileName)
	unlock, err := lockStorageFile(path)
	if err != nil {
		return WriteReport{Path: path}, err
	}
	defer unlock()

	cur, err := w.LoadTimetableOverrides()
	if err != nil {
		return WriteReport{}, err
	}
	nextSlice, changed := transform(&cur, time.Now().UnixMilli())
	if !changed {
		return WriteReport{Path: path}, nil
	}
	raw, err := json.Marshal(nextSlice)
	if err != nil {
		return WriteReport{}, err
	}
	return w.applyLocked(Patch{
		Set: map[string]string{storageKey: string(raw)},
	})
}
