package app

import (
	"fmt"
	"strconv"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/query"
)

type RevisionUIState struct {
	Open, Loaded, ShowFuture                          bool
	Owner, Error, SelectedKey, BudgetText, DraftTitle string
	EditID, EditTitle, EditMinutes                    string
	Plan                                              academic.RevisionPlan
}

func (s *State) RevisionOwner() string {
	if s.Snapshot == nil {
		return ""
	}
	return strings.TrimSpace(s.Snapshot.Profile().StudentNumber)
}
func (s *State) OpenRevisionPlan() {
	owner := s.RevisionOwner()
	s.Revision = RevisionUIState{Open: true, Owner: owner, Plan: academic.BlankRevisionPlan()}
	if owner == "" {
		s.Revision.Error = "同步学籍账号后可建立复习计划"
		return
	}
	if !s.DisableIO {
		plan, err := s.Writer.LoadRevisionPlan(owner)
		if err != nil {
			s.Revision.Error = err.Error()
			return
		}
		s.Revision.Plan = plan
	}
	s.Revision.Loaded = true
	s.Revision.BudgetText = strconv.Itoa(s.Revision.Plan.Budget)
	data := s.RevisionData()
	if len(data.Exams) > 0 {
		s.Revision.SelectedKey = data.Exams[0].Key
	}
}
func (s *State) RevisionData() query.RevisionData {
	if s.Query == nil || !s.Revision.Loaded || s.Revision.Owner != s.RevisionOwner() {
		return query.RevisionData{}
	}
	return s.Query.Revision(s.Revision.Plan)
}
func (s *State) UpdateRevision(action academic.RevisionAction) bool {
	if !s.Revision.Loaded || s.RevisionOwner() == "" || s.Revision.Owner != s.RevisionOwner() {
		s.Revision.Error = "账号已变更，请重新打开复习计划"
		return false
	}
	var plan academic.RevisionPlan
	var err error
	if s.DisableIO {
		plan, err = academic.UpdateRevisionPlan(s.Revision.Plan, action)
	} else {
		plan, err = s.Writer.MutateRevisionPlan(s.Revision.Owner, action)
	}
	if err != nil {
		s.Revision.Error = err.Error()
		return false
	}
	s.Revision.Plan = plan
	s.Revision.Error = ""
	s.Revision.BudgetText = strconv.Itoa(plan.Budget)
	return true
}
func (s *State) SaveRevisionBudget() bool {
	value, err := strconv.Atoi(strings.TrimSpace(s.Revision.BudgetText))
	if err != nil || value < 15 || value > 480 {
		s.Revision.Error = "每日预算为15–480分钟"
		return false
	}
	return s.UpdateRevision(academic.RevisionAction{Kind: "budget", Value: value})
}
func (s *State) EditRevisionTask(exam academic.RevisionExam) bool {
	n, err := strconv.Atoi(strings.TrimSpace(s.Revision.EditMinutes))
	if err != nil || n < 5 || n > 720 {
		s.Revision.Error = "任务时长为5–720分钟"
		return false
	}
	if !s.UpdateRevision(academic.RevisionAction{Kind: "edit", Exam: exam, TaskID: s.Revision.EditID, Title: s.Revision.EditTitle, Value: n}) {
		return false
	}
	s.Revision.EditID = ""
	return true
}
func (s *State) AddRevisionTask(exam academic.RevisionExam) bool {
	if !s.UpdateRevision(academic.RevisionAction{Kind: "add", Exam: exam, Title: s.Revision.DraftTitle}) {
		return false
	}
	s.Revision.DraftTitle = ""
	return true
}
func (s *State) CompleteRevisionChunk(chunk academic.RevisionChunk) bool {
	for _, exam := range s.RevisionData().Exams {
		if exam.Key == chunk.ExamKey {
			return s.UpdateRevision(academic.RevisionAction{Kind: "progress", Exam: exam, TaskID: chunk.TaskID, Minutes: chunk.Minutes, ExpectedDone: &chunk.ExpectedDone})
		}
	}
	s.Revision.Error = fmt.Sprintf("%s考试日程已变更", chunk.Course)
	return false
}
