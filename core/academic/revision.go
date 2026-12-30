package academic

import (
	"encoding/json"
	"fmt"
	"math"
	"sort"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
	"golang.org/x/text/unicode/norm"
)

const RevisionDefaultBudget = 180
const revisionMaxDays = 45

var revisionZone = time.FixedZone("Asia/Shanghai", 8*60*60)

type RevisionExam struct {
	Key, Name, CourseID, Session, Day, TimeLabel, Assessment string
	Start                                                    *time.Time
	signature                                                string
	Credit                                                   *float64
}

func revisionKey(parts ...string) string { b, _ := json.Marshal(parts); return string(b) }
func revisionDay(t time.Time) string     { return t.In(revisionZone).Format("2006-01-02") }
func revisionMidnight(day string) time.Time {
	t, _ := time.ParseInLocation("2006-01-02", day, revisionZone)
	return t
}
func revisionPeriod(day string) string {
	t := revisionMidnight(day)
	if s, ok := SemesterOn(Date{Year: t.Year(), Month: int(t.Month()), Day: t.Day()}); ok {
		return s.Label
	}
	return day
}
func revisionExamTime(text string) (string, *time.Time) {
	p, ok := ParseExamTime(norm.NFKC.String(text))
	if !ok {
		return "", nil
	}
	d := time.Date(p.Date.Year, time.Month(p.Date.Month), p.Date.Day, 0, 0, 0, 0, revisionZone)
	if d.Year() != p.Date.Year || int(d.Month()) != p.Date.Month || d.Day() != p.Date.Day {
		return "", nil
	}
	day := revisionDay(d)
	if !p.HasStart || !p.HasEnd || p.StartHour < 0 || p.StartHour > 23 || p.EndHour < 0 || p.EndHour > 23 ||
		p.StartMinute < 0 || p.StartMinute > 59 || p.EndMinute < 0 || p.EndMinute > 59 ||
		p.EndHour*60+p.EndMinute <= p.StartHour*60+p.StartMinute {
		return day, nil
	}
	start := d.Add(time.Duration(p.StartHour*60+p.StartMinute) * time.Minute)
	return day, &start
}
func revisionCourse(ex model.ExamRecord, courses []model.CurrentCourse) *model.CurrentCourse {
	id, name := strings.TrimSpace(ex.CourseID), strings.TrimSpace(ex.CourseName)
	var matches []model.CurrentCourse
	if id != "" {
		for _, c := range courses {
			if strings.TrimSpace(c.CourseID) == id {
				matches = append(matches, c)
			}
		}
	}
	if len(matches) == 0 && name != "" {
		for _, c := range courses {
			if strings.TrimSpace(c.CourseName) == name && (id == "" || strings.TrimSpace(c.CourseID) == "") {
				matches = append(matches, c)
			}
		}
	}
	if len(matches) == 0 {
		return nil
	}
	first := matches[0]
	for _, c := range matches[1:] {
		if c.Credit != first.Credit || c.CreditKnown != first.CreditKnown || c.Property != first.Property || c.ExamWay != first.ExamWay {
			return nil
		}
	}
	return &first
}
func revisionLess(a, b RevisionExam) bool {
	if a.Day != b.Day {
		if a.Day == "" {
			return false
		}
		if b.Day == "" {
			return true
		}
		return a.Day < b.Day
	}
	if a.Start != nil && b.Start != nil && !a.Start.Equal(*b.Start) {
		return a.Start.Before(*b.Start)
	}
	if (a.Start == nil) != (b.Start == nil) {
		return a.Start != nil
	}
	if a.Name != b.Name {
		return a.Name < b.Name
	}
	return a.Key < b.Key
}

// RevisionExams uses the real exam dates and course codes. Past/ongoing exams and
// historical records with no confirmed current course are not planning targets.
func RevisionExams(exams []model.ExamRecord, courses []model.CurrentCourse, now time.Time) []RevisionExam {
	today := revisionDay(now)
	groups := map[string][]RevisionExam{}
	seen := map[string]bool{}
	for _, ex := range exams {
		id, name := strings.TrimSpace(ex.CourseID), strings.TrimSpace(ex.CourseName)
		if name == "" {
			name = id
		}
		if name == "" {
			continue
		}
		day, start := revisionExamTime(ex.Time)
		c := revisionCourse(ex, courses)
		if day != "" {
			if day < today || (start != nil && !start.After(now)) {
				continue
			}
		} else if c == nil {
			continue
		}
		session := strings.TrimSpace(ex.Property)
		if session == "" {
			session = "考试"
		}
		period := today
		if day != "" {
			period = day
		}
		identity := id
		if identity == "" {
			identity = name
		}
		key := "exam:" + revisionKey(revisionPeriod(period), identity, session)
		signature := revisionKey(key, strings.TrimSpace(ex.Time), strings.TrimSpace(ex.Location))
		if seen[signature] {
			continue
		}
		seen[signature] = true
		label := "考试时间待定"
		if day != "" {
			label = day + " · 时间待定"
		}
		if start != nil {
			label = strings.TrimSpace(ex.Time)
		}
		entry := RevisionExam{Key: key, Name: name, CourseID: id, Session: session, Day: day, Start: start, TimeLabel: label, signature: signature}
		if c != nil {
			entry.Assessment = strings.TrimSpace(c.ExamWay)
			if (c.CreditKnown || c.Credit > 0) && !math.IsNaN(c.Credit) && !math.IsInf(c.Credit, 0) && c.Credit >= 0 {
				credit := c.Credit
				entry.Credit = &credit
			}
		}
		groups[key] = append(groups[key], entry)
	}
	out := []RevisionExam{}
	for _, group := range groups {
		if len(group) > 1 {
			// Use original raw records' schedule identity for competing events. The raw
			// signatures above distinguish duplicate rows; distinct labels stay separate.
			for i := range group {
				group[i].Key = group[i].signature
			}
		}
		out = append(out, group...)
	}
	sort.SliceStable(out, func(i, j int) bool { return revisionLess(out[i], out[j]) })
	return out
}

type RevisionTask struct {
	ID      string `json:"id"`
	Title   string `json:"title"`
	Minutes int    `json:"minutes"`
	Done    int    `json:"done"`
}
type RevisionRecord struct {
	Name  string         `json:"name"`
	Tasks []RevisionTask `json:"tasks"`
}
type RevisionPlan struct {
	Version int                       `json:"version"`
	Budget  int                       `json:"budget"`
	Exams   map[string]RevisionRecord `json:"exams"`
}

func BlankRevisionPlan() RevisionPlan {
	return RevisionPlan{Version: 1, Budget: RevisionDefaultBudget, Exams: map[string]RevisionRecord{}}
}
func revisionClamp(value, low, high int) int { return max(low, min(high, value)) }
func revisionTrim(value string, limit int) string {
	r := []rune(strings.TrimSpace(value))
	if len(r) > limit {
		r = r[:limit]
	}
	return string(r)
}
func revisionQuarter(value float64) int { return max(15, int(math.Round(value/15))*15) }
func SuggestedRevisionTasks(entry RevisionExam) []RevisionTask {
	total := 120
	if entry.Credit != nil && *entry.Credit > 0 {
		total = revisionClamp(revisionQuarter(math.Min(*entry.Credit, 8)*90), 60, 720)
	}
	outline, practice := revisionQuarter(float64(total)*.30), revisionQuarter(float64(total)*.50)
	return []RevisionTask{{ID: "outline", Title: "梳理考点与复习资料", Minutes: outline}, {ID: "practice", Title: "练习题或往年试卷", Minutes: practice}, {ID: "review", Title: "整理错题与易错点", Minutes: max(15, total-outline-practice)}}
}
func RevisionTasks(plan RevisionPlan, e RevisionExam) []RevisionTask {
	if rec, ok := plan.Exams[e.Key]; ok {
		return rec.Tasks
	}
	return SuggestedRevisionTasks(e)
}
func NormalizeRevisionPlan(p RevisionPlan) (RevisionPlan, error) {
	if p.Version != 1 || p.Exams == nil || len(p.Exams) > 120 {
		return RevisionPlan{}, fmt.Errorf("无法读取复习计划格式")
	}
	out := BlankRevisionPlan()
	out.Budget = revisionClamp(p.Budget, 15, 480)
	for key, rec := range p.Exams {
		if (!strings.HasPrefix(key, "exam:") && !strings.HasPrefix(key, `["exam:`)) || len(key) > 1024 || len(rec.Tasks) > 30 {
			return RevisionPlan{}, fmt.Errorf("复习任务记录格式异常")
		}
		next := RevisionRecord{Name: revisionTrim(rec.Name, 120), Tasks: []RevisionTask{}}
		seen := map[string]bool{}
		for _, task := range rec.Tasks {
			task.ID, task.Title = revisionTrim(task.ID, 80), revisionTrim(task.Title, 80)
			if task.ID == "" || task.Title == "" || seen[task.ID] {
				return RevisionPlan{}, fmt.Errorf("复习任务标识异常")
			}
			seen[task.ID] = true
			task.Minutes = revisionClamp(task.Minutes, 5, 720)
			task.Done = revisionClamp(task.Done, 0, task.Minutes)
			next.Tasks = append(next.Tasks, task)
		}
		out.Exams[key] = next
	}
	return out, nil
}

type RevisionAction struct {
	Kind           string
	Exam           RevisionExam
	TaskID, Title  string
	Value, Minutes int
	Checked        bool
	ExpectedDone   *int
}

func UpdateRevisionPlan(p RevisionPlan, a RevisionAction) (RevisionPlan, error) {
	out, err := NormalizeRevisionPlan(p)
	if err != nil {
		return p, err
	}
	if a.Kind == "budget" {
		out.Budget = revisionClamp(a.Value, 15, 480)
		return out, nil
	}
	if a.Exam.Key == "" {
		return p, fmt.Errorf("找不到考试")
	}
	tasks := append([]RevisionTask{}, RevisionTasks(out, a.Exam)...)
	if a.Kind == "add" {
		title := revisionTrim(a.Title, 80)
		if title == "" || len(tasks) >= 30 {
			return p, fmt.Errorf("请输入任务标题，单门考试最多30项")
		}
		n := 1
		for {
			found := false
			for _, t := range tasks {
				if t.ID == fmt.Sprintf("custom-%d", n) {
					found = true
					break
				}
			}
			if !found {
				break
			}
			n++
		}
		tasks = append(tasks, RevisionTask{ID: fmt.Sprintf("custom-%d", n), Title: title, Minutes: 30})
	} else {
		found := -1
		for i, t := range tasks {
			if t.ID == a.TaskID {
				found = i
				break
			}
		}
		if found < 0 {
			return p, fmt.Errorf("任务已变更，请刷新")
		}
		t := &tasks[found]
		switch a.Kind {
		case "delete":
			tasks = append(tasks[:found], tasks[found+1:]...)
		case "title":
			if revisionTrim(a.Title, 80) == "" {
				return p, fmt.Errorf("任务标题不能为空")
			}
			t.Title = revisionTrim(a.Title, 80)
		case "edit":
			if revisionTrim(a.Title, 80) == "" {
				return p, fmt.Errorf("任务标题不能为空")
			}
			t.Title = revisionTrim(a.Title, 80)
			t.Minutes = revisionClamp(a.Value, 5, 720)
			t.Done = min(t.Done, t.Minutes)
		case "duration":
			t.Minutes = revisionClamp(a.Value, 5, 720)
			t.Done = min(t.Done, t.Minutes)
		case "checked":
			if a.Checked {
				t.Done = t.Minutes
			} else {
				t.Done = 0
			}
		case "progress":
			if a.ExpectedDone != nil && t.Done != *a.ExpectedDone {
				return p, fmt.Errorf("任务进度已更新，请刷新")
			}
			t.Done = revisionClamp(t.Done+a.Minutes, 0, t.Minutes)
		default:
			return p, fmt.Errorf("未知复习操作")
		}
	}
	out.Exams[a.Exam.Key] = RevisionRecord{Name: a.Exam.Name, Tasks: tasks}
	return NormalizeRevisionPlan(out)
}

type RevisionProgress struct {
	Total     int `json:"total"`
	Done      int `json:"done"`
	Remaining int `json:"remaining"`
}

func RevisionTaskProgress(tasks []RevisionTask) RevisionProgress {
	p := RevisionProgress{}
	for _, t := range tasks {
		p.Total += t.Minutes
		p.Done += t.Done
	}
	p.Remaining = p.Total - p.Done
	return p
}

type RevisionChunk struct {
	ExamKey      string `json:"examKey"`
	Course       string `json:"course"`
	TaskID       string `json:"taskId"`
	Title        string `json:"title"`
	Minutes      int    `json:"minutes"`
	ExpectedDone int    `json:"expectedDone"`
}
type RevisionDay struct {
	Day    string          `json:"day"`
	Total  int             `json:"total"`
	Chunks []RevisionChunk `json:"chunks"`
}
type RevisionUnallocated struct {
	ExamKey string `json:"examKey"`
	Course  string `json:"course"`
	Reason  string `json:"reason"`
	Minutes int    `json:"minutes"`
}
type RevisionAllocation struct {
	Today       string                `json:"today"`
	Days        []RevisionDay         `json:"days"`
	Unallocated []RevisionUnallocated `json:"unallocated"`
}

func AllocateRevision(entries []RevisionExam, p RevisionPlan, now time.Time) RevisionAllocation {
	today := revisionDay(now)
	budget := revisionClamp(p.Budget, 15, 480)
	type state struct {
		Exam  RevisionExam
		Tasks []RevisionTask
		Left  []int
	}
	states := []state{}
	for _, exam := range entries {
		tasks := RevisionTasks(p, exam)
		left := make([]int, len(tasks))
		for i, t := range tasks {
			left[i] = max(0, t.Minutes-t.Done)
		}
		states = append(states, state{exam, tasks, left})
	}
	sort.SliceStable(states, func(i, j int) bool { return revisionLess(states[i].Exam, states[j].Exam) })
	result := RevisionAllocation{Today: today, Days: []RevisionDay{}, Unallocated: []RevisionUnallocated{}}
	for n := 0; n < revisionMaxDays; n++ {
		d := revisionMidnight(today).AddDate(0, 0, n)
		day := revisionDay(d)
		dayBudget := budget
		if n == 0 {
			dayBudget = max(0, min(budget, int(d.AddDate(0, 0, 1).Sub(now)/time.Minute)))
		}
		row := RevisionDay{Day: day, Chunks: []RevisionChunk{}}
		for i := range states {
			s := &states[i]
			exam := s.Exam
			if exam.Day == "" || exam.Day < day {
				continue
			}
			cutoff := dayBudget
			if exam.Day == day {
				cutoff = 0
				if exam.Start != nil {
					base := d
					if now.After(base) {
						base = now
					}
					cutoff = int(exam.Start.Sub(base)/time.Minute) - 30
				}
			}
			room := max(0, min(dayBudget, cutoff)-row.Total)
			for j, t := range s.Tasks {
				if room <= 0 {
					break
				}
				minutes := min(s.Left[j], room)
				if minutes <= 0 {
					continue
				}
				row.Chunks = append(row.Chunks, RevisionChunk{ExamKey: exam.Key, Course: exam.Name, TaskID: t.ID, Title: t.Title, Minutes: minutes, ExpectedDone: t.Done})
				row.Total += minutes
				room -= minutes
				s.Left[j] -= minutes
			}
			if row.Total >= dayBudget {
				break
			}
		}
		if len(row.Chunks) > 0 {
			result.Days = append(result.Days, row)
		}
	}
	for _, s := range states {
		minutes := 0
		for _, left := range s.Left {
			minutes += left
		}
		if minutes > 0 {
			reason := "deadline"
			if s.Exam.Day == "" {
				reason = "unknown-time"
			}
			result.Unallocated = append(result.Unallocated, RevisionUnallocated{s.Exam.Key, s.Exam.Name, reason, minutes})
		}
	}
	return result
}
