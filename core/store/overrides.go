package store

import (
	"encoding/json"
	"errors"
	"path/filepath"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
)

// TimetableOverrides 表示持久化在 storage.json 中的课表覆写集合。
type TimetableOverrides struct {
	Scope            string                            `json:"scope,omitempty"`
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
		Scope:            snap.AcademicScopeAt(model.CampusDateString(time.Now())),
		CustomCourses:    snap.CustomCourses(),
		Reschedules:      snap.Reschedules(),
		CancelledCourses: snap.CancelledCourses(),
	}, nil
}

// UpsertCustomCourse 新增或按 ID 更新自定义/实验课程并安全合并写回 storage.json。
func (w *Writer) UpsertCustomCourse(record model.CustomCourseRecord) (model.CustomCourseRecord, WriteReport, error) {
	var saved model.CustomCourseRecord
	report, err := w.mutateOverrides(model.KeyTimetableCustom, record.AcademicScope, func(cur *TimetableOverrides, nowMillis int64) (any, bool) {
		record.AcademicScope = cur.Scope
		next, normalized := academic.UpsertCustomCourse(cur.CustomCourses, record, nowMillis)
		saved = normalized
		return next, true
	})
	return saved, report, err
}

// RemoveCustomCourse 按 ID 删除自定义/实验课程并安全合并写回 storage.json。
func (w *Writer) RemoveCustomCourse(id string) (bool, WriteReport, error) {
	return w.RemoveCustomCourseScoped(id, "")
}
func (w *Writer) RemoveCustomCourseScoped(id, scope string) (bool, WriteReport, error) {
	var removed bool
	report, err := w.mutateOverrides(model.KeyTimetableCustom, scope, func(cur *TimetableOverrides, _ int64) (any, bool) {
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
	report, err := w.mutateOverrides(model.KeyTimetableReschedules, record.AcademicScope, func(cur *TimetableOverrides, nowMillis int64) (any, bool) {
		record.AcademicScope = cur.Scope
		next, normalized := academic.UpsertTimetableReschedule(cur.Reschedules, record, nowMillis)
		saved = normalized
		return next, true
	})
	return saved, report, err
}

// RemoveTimetableReschedule 按 ID 撤销临时调课记录并安全合并写回 storage.json。
func (w *Writer) RemoveTimetableReschedule(id string) (bool, WriteReport, error) {
	return w.RemoveTimetableRescheduleScoped(id, "")
}
func (w *Writer) RemoveTimetableRescheduleScoped(id, scope string) (bool, WriteReport, error) {
	var removed bool
	report, err := w.mutateOverrides(model.KeyTimetableReschedules, scope, func(cur *TimetableOverrides, _ int64) (any, bool) {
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
	report, err := w.mutateOverrides(model.KeyTimetableCancelled, record.AcademicScope, func(cur *TimetableOverrides, nowMillis int64) (any, bool) {
		record.AcademicScope = cur.Scope
		next, normalized, added := academic.AddCancelledCourse(cur.CancelledCourses, record, nowMillis)
		saved = normalized
		return next, added
	})
	return saved, report, err
}

// RemoveCancelledCourse 按 ID 恢复停课/取消排课记录并安全合并写回 storage.json。
func (w *Writer) RemoveCancelledCourse(id string) (bool, WriteReport, error) {
	return w.RemoveCancelledCourseScoped(id, "")
}
func (w *Writer) RemoveCancelledCourseScoped(id, scope string) (bool, WriteReport, error) {
	var removed bool
	report, err := w.mutateOverrides(model.KeyTimetableCancelled, scope, func(cur *TimetableOverrides, _ int64) (any, bool) {
		next, ok := academic.RemoveCancelledCourse(cur.CancelledCourses, id)
		removed = ok
		return next, ok
	})
	return removed, report, err
}

func (w *Writer) mutateOverrides(
	storageKey, expectedScope string,
	transform func(cur *TimetableOverrides, nowMillis int64) (any, bool),
) (WriteReport, error) {
	path := filepath.Join(w.dir, StorageFileName)
	unlock, err := lockStorageFile(path)
	if err != nil {
		return WriteReport{Path: path}, err
	}
	defer unlock()

	rawMap, err := readRawMap(path)
	if err != nil {
		return WriteReport{}, err
	}
	snap := model.New(w.dir, path, len(rawMap) > 0, "", 0, rawMap)
	scope := snap.VerifiedStudyScopeAt(model.CampusDateString(time.Now()))
	scoped := snap.HasKey(model.KeyAcademicTerm) || snap.HasKey(model.KeyLegacyOverrideOwner)
	if scoped && scope == "" {
		return WriteReport{}, errors.New("请先同步完整课表，确认当前学期")
	}
	if expectedScope != "" && expectedScope != scope {
		return WriteReport{}, errors.New("编辑所属账号或学期已变化，请重新打开课表")
	}
	cur := TimetableOverrides{Scope: scope, CustomCourses: snap.CustomCourses(), Reschedules: snap.Reschedules(), CancelledCourses: snap.CancelledCourses()}
	nextSlice, changed := transform(&cur, time.Now().UnixMilli())
	if !changed {
		return WriteReport{Path: path}, nil
	}
	{
		switch values := nextSlice.(type) {
		case []model.CustomCourseRecord:
			for _, v := range snap.RawCustomCourses() {
				if v.AcademicScope != scope {
					values = append(values, v)
				}
			}
			nextSlice = values
		case []model.TimetableRescheduleRecord:
			for _, v := range snap.RawReschedules() {
				if v.AcademicScope != scope {
					values = append(values, v)
				}
			}
			nextSlice = values
		case []model.CancelledCourseRecord:
			for _, v := range snap.RawCancelledCourses() {
				if v.AcademicScope != scope {
					values = append(values, v)
				}
			}
			nextSlice = values
		}
	}
	raw, err := json.Marshal(nextSlice)
	if err != nil {
		return WriteReport{}, err
	}
	return w.applyLocked(Patch{
		Set: map[string]string{storageKey: string(raw)},
	})
}

// AdoptLegacyOverride is deliberately per record: old versions did not preserve a term.
func (w *Writer) AdoptLegacyOverride(storageKey, id, expectedScope string) (WriteReport, error) {
	path := filepath.Join(w.dir, StorageFileName)
	unlock, err := lockStorageFile(path)
	if err != nil {
		return WriteReport{}, err
	}
	defer unlock()
	raw, err := readRawMap(path)
	if err != nil {
		return WriteReport{}, err
	}
	snap := model.New(w.dir, path, len(raw) > 0, "", 0, raw)
	scope := snap.VerifiedStudyScopeAt(model.CampusDateString(time.Now()))
	if scope == "" || expectedScope != scope || !snap.LegacyOverrideOwnerMatches(scope) {
		return WriteReport{}, errors.New("请先确认当前账号及学期")
	}
	var values any
	found := false
	switch storageKey {
	case model.KeyTimetableCustom:
		records := snap.RawCustomCourses()
		for _, v := range records {
			if v.ID == id && v.AcademicScope == scope {
				return WriteReport{}, errors.New("本学期已存在该记录")
			}
		}
		for i := range records {
			if records[i].ID == id && records[i].AcademicScope == "" {
				records[i].AcademicScope = scope
				found = true
				break
			}
		}
		values = records
	case model.KeyTimetableReschedules:
		records := snap.RawReschedules()
		for _, v := range records {
			if v.ID == id && v.AcademicScope == scope {
				return WriteReport{}, errors.New("本学期已存在该记录")
			}
		}
		for i := range records {
			if records[i].ID == id && records[i].AcademicScope == "" {
				records[i].AcademicScope = scope
				found = true
				break
			}
		}
		values = records
	case model.KeyTimetableCancelled:
		records := snap.RawCancelledCourses()
		for _, v := range records {
			if v.ID == id && v.AcademicScope == scope {
				return WriteReport{}, errors.New("本学期已存在该记录")
			}
		}
		for i := range records {
			if records[i].ID == id && records[i].AcademicScope == "" {
				records[i].AcademicScope = scope
				found = true
				break
			}
		}
		values = records
	default:
		return WriteReport{}, errors.New("未知课表记录类型")
	}
	if !found {
		return WriteReport{}, errors.New("旧记录不存在")
	}
	encoded, err := json.Marshal(values)
	if err != nil {
		return WriteReport{}, err
	}
	return w.applyLocked(Patch{Set: map[string]string{storageKey: string(encoded)}})
}

func (w *Writer) LoadLegacyTimetableOverrides() (TimetableOverrides, error) {
	raw, err := w.ReadKeys()
	if err != nil {
		return TimetableOverrides{}, err
	}
	snap := model.New(w.dir, filepath.Join(w.dir, StorageFileName), len(raw) > 0, "", 0, raw)
	result := TimetableOverrides{Scope: snap.VerifiedStudyScopeAt(model.CampusDateString(time.Now()))}
	if !snap.LegacyOverrideOwnerMatches(result.Scope) {
		return result, nil
	}
	for _, v := range snap.RawCustomCourses() {
		if v.AcademicScope == "" {
			result.CustomCourses = append(result.CustomCourses, v)
		}
	}
	for _, v := range snap.RawReschedules() {
		if v.AcademicScope == "" {
			result.Reschedules = append(result.Reschedules, v)
		}
	}
	for _, v := range snap.RawCancelledCourses() {
		if v.AcademicScope == "" {
			result.CancelledCourses = append(result.CancelledCourses, v)
		}
	}
	return result, nil
}
