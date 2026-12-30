package query

import (
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
)

type RevisionData struct {
	Exams      []academic.RevisionExam
	Allocation academic.RevisionAllocation
	Progress   academic.RevisionProgress
}

func (s *Service) Revision(plan academic.RevisionPlan) RevisionData {
	location := s.Clock.Location
	if location == nil {
		location = time.Local
	}
	d := s.Clock.Today
	now := time.Date(d.Year, time.Month(d.Month), d.Day, s.Clock.MinuteOfDay/60, s.Clock.MinuteOfDay%60, 0, 0, location)
	exams := academic.RevisionExams(s.Snapshot.Exams(), s.Snapshot.CurrentCourses(), now)
	var allTasks []academic.RevisionTask
	for _, exam := range exams {
		allTasks = append(allTasks, academic.RevisionTasks(plan, exam)...)
	}
	return RevisionData{Exams: exams, Allocation: academic.AllocateRevision(exams, plan, now), Progress: academic.RevisionTaskProgress(allTasks)}
}
