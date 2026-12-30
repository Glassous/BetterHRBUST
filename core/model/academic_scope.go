package model

import (
	"encoding/json"
	"strings"
	"time"
)

// AcademicTermContext names the verified remote account and term. Dates are campus-calendar dates.
type AcademicTermContext struct {
	Scope         string `json:"scope"`
	CalendarLabel string `json:"calendarLabel"`
	StartDate     string `json:"startDate"`
	ThroughDate   string `json:"throughDate"`
}

func MakeAcademicScope(account, studentID, year, term string) string {
	parts := []string{account, studentID, year, term}
	for i, p := range parts {
		parts[i] = strings.TrimSpace(p)
		if parts[i] == "" {
			return ""
		}
	}
	encoded, _ := json.Marshal(parts)
	return string(encoded)
}

func (s *Snapshot) AcademicScopeAt(date string) string {
	var context AcademicTermContext
	if json.Unmarshal([]byte(s.raw[KeyAcademicTerm]), &context) != nil || context.Scope == "" || date == "" ||
		context.StartDate == "" || context.ThroughDate == "" || date < context.StartDate || date > context.ThroughDate {
		return ""
	}
	var parts []string
	if json.Unmarshal([]byte(context.Scope), &parts) != nil || len(parts) != 4 {
		return ""
	}
	p := s.Profile()
	if p.StudentNumber == "" || p.InternalID == "" || p.StudentNumber != parts[0] || p.InternalID != parts[1] || parts[2] == "" || parts[3] == "" {
		return ""
	}
	return context.Scope
}

func (s *Snapshot) VerifiedStudyScopeAt(date string) string {
	scope := s.AcademicScopeAt(date)
	if scope == "" || !s.Timetable(true).CompleteGrid || !s.Timetable(false).CompleteGrid || s.Timetable(true).VerifiedStudyScope != scope || s.Timetable(false).VerifiedStudyScope != scope {
		return ""
	}
	return scope
}

// CampusDateString uses the school's date regardless of the machine's locale.
func CampusDateString(now time.Time) string {
	return now.In(time.FixedZone("HRBUST", 8*3600)).Format("2006-01-02")
}
func filterAcademicScope[T any](values []T, scope string, key func(T) string) []T {
	out := make([]T, 0, len(values))
	if scope == "" {
		return out
	}
	for _, v := range values {
		if key(v) == scope {
			out = append(out, v)
		}
	}
	return out
}
func (s *Snapshot) ScopedReschedules(scope string) []TimetableRescheduleRecord {
	return filterAcademicScope(s.RawReschedules(), scope, func(v TimetableRescheduleRecord) string { return v.AcademicScope })
}
func (s *Snapshot) ScopedCustomCourses(scope string) []CustomCourseRecord {
	return filterAcademicScope(s.RawCustomCourses(), scope, func(v CustomCourseRecord) string { return v.AcademicScope })
}
func (s *Snapshot) ScopedCancelledCourses(scope string) []CancelledCourseRecord {
	return filterAcademicScope(s.RawCancelledCourses(), scope, func(v CancelledCourseRecord) string { return v.AcademicScope })
}

// AcademicOverrideOwner identifies the legacy cache owner without guessing a term.
func AcademicOverrideOwner(account, studentID string) string {
	if strings.TrimSpace(account) == "" || strings.TrimSpace(studentID) == "" {
		return ""
	}
	b, _ := json.Marshal([]string{strings.TrimSpace(account), strings.TrimSpace(studentID)})
	return string(b)
}

func (s *Snapshot) LegacyOverrideOwnerMatches(scope string) bool {
	var parts []string
	if json.Unmarshal([]byte(scope), &parts) != nil || len(parts) != 4 {
		return false
	}
	owner := AcademicOverrideOwner(parts[0], parts[1])
	return owner != "" && s.raw[KeyLegacyOverrideOwner] == owner
}
