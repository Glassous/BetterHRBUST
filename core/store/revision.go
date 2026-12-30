package store

import (
	"encoding/json"
	"fmt"
	"net/url"
	"path/filepath"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
)

// RevisionPlanKey scopes local revision records to the verified academic account.
func RevisionPlanKey(owner string) string {
	owner = strings.TrimSpace(owner)
	if owner == "" {
		return ""
	}
	return "better_hrbust_revision_plan_v1:" + url.PathEscape(owner)
}
func (w *Writer) revisionPlanFrom(raw map[string]string, owner string) (academic.RevisionPlan, error) {
	key := RevisionPlanKey(owner)
	snap := model.New(w.dir, filepath.Join(w.dir, StorageFileName), len(raw) > 0, "", 0, raw)
	if key == "" || strings.TrimSpace(snap.Profile().StudentNumber) != strings.TrimSpace(owner) {
		return academic.RevisionPlan{}, fmt.Errorf("学籍账号已变更或尚未同步")
	}
	if raw[key] == "" {
		return academic.BlankRevisionPlan(), nil
	}
	var plan academic.RevisionPlan
	if err := json.Unmarshal([]byte(raw[key]), &plan); err != nil {
		return academic.RevisionPlan{}, fmt.Errorf("无法读取已保存的复习计划: %w", err)
	}
	return academic.NormalizeRevisionPlan(plan)
}
func (w *Writer) LoadRevisionPlan(owner string) (academic.RevisionPlan, error) {
	raw, err := readRawMap(filepath.Join(w.dir, StorageFileName))
	if err != nil {
		return academic.RevisionPlan{}, err
	}
	return w.revisionPlanFrom(raw, owner)
}
func (w *Writer) MutateRevisionPlan(owner string, action academic.RevisionAction) (academic.RevisionPlan, error) {
	path := filepath.Join(w.dir, StorageFileName)
	unlock := lockStorageFile(path)
	defer unlock()
	raw, err := readRawMap(path)
	if err != nil {
		return academic.RevisionPlan{}, err
	}
	plan, err := w.revisionPlanFrom(raw, owner)
	if err != nil {
		return academic.RevisionPlan{}, err
	}
	next, err := academic.UpdateRevisionPlan(plan, action)
	if err != nil {
		return academic.RevisionPlan{}, err
	}
	data, err := json.Marshal(next)
	if err != nil {
		return academic.RevisionPlan{}, err
	}
	if _, err = w.applyLocked(Patch{Set: map[string]string{RevisionPlanKey(owner): string(data)}}); err != nil {
		return academic.RevisionPlan{}, err
	}
	return next, nil
}
