package cli

import (
	"fmt"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
)

type RevisionFlags struct {
	Budget, Minutes, ExpectedDone *int
	Action, TaskID, Title         string
}

func (r RevisionFlags) validate(command, course string) error {
	has := r.Budget != nil || r.Minutes != nil || r.ExpectedDone != nil || r.Action != "" || r.TaskID != "" || r.Title != ""
	if !has {
		return nil
	}
	if command != "revision" {
		return fmt.Errorf("复习操作选项仅适用于 revision")
	}
	if r.Budget != nil {
		if r.Action != "" || r.Minutes != nil || r.ExpectedDone != nil || r.TaskID != "" || r.Title != "" || course != "" {
			return fmt.Errorf("请单独保存每日预算")
		}
		return nil
	}
	if strings.TrimSpace(course) == "" || r.Action == "" {
		return fmt.Errorf("复习任务操作需要 --course 与 --task-action")
	}
	switch r.Action {
	case "add":
		if strings.TrimSpace(r.Title) != "" && r.TaskID == "" && r.Minutes == nil && r.ExpectedDone == nil {
			return nil
		}
	case "edit":
		if r.TaskID != "" && strings.TrimSpace(r.Title) != "" && r.Minutes != nil && *r.Minutes >= 5 && r.ExpectedDone == nil {
			return nil
		}
	case "delete", "check", "uncheck":
		if r.TaskID != "" && r.Title == "" && r.Minutes == nil && r.ExpectedDone == nil {
			return nil
		}
	case "complete":
		if r.TaskID != "" && r.Title == "" && r.Minutes != nil && r.ExpectedDone != nil {
			return nil
		}
	default:
		return fmt.Errorf("未知复习任务操作 %q", r.Action)
	}
	return fmt.Errorf("复习任务 %s 的参数不完整或多余，查看 --help", r.Action)
}

type revisionCourseResult struct {
	Key        string                  `json:"key"`
	CourseID   string                  `json:"courseId"`
	Name       string                  `json:"name"`
	Time       string                  `json:"time"`
	Credit     *float64                `json:"credit"`
	Assessment string                  `json:"assessment"`
	Tasks      []academic.RevisionTask `json:"tasks"`
}
type revisionResult struct {
	Budget     int                         `json:"budget"`
	Courses    []revisionCourseResult      `json:"courses"`
	Progress   academic.RevisionProgress   `json:"progress"`
	Allocation academic.RevisionAllocation `json:"allocation"`
}

func runRevision(out, errOut *Printer, opts Options, service *query.Service, dir string) int {
	fail := func(e error) int {
		if opts.JSON {
			printJSON(out, service.Failure("revision", "REVISION_PLAN", e.Error()))
		} else {
			errOut.Line("复习计划：" + e.Error())
		}
		return store.ExitError
	}
	owner := service.Snapshot.Profile().StudentNumber
	writer := store.NewWriter(dir)
	plan, err := writer.LoadRevisionPlan(owner)
	if err != nil {
		return fail(err)
	}
	current := service.Revision(plan)
	r := opts.Revision
	var action *academic.RevisionAction
	if r.Budget != nil {
		action = &academic.RevisionAction{Kind: "budget", Value: *r.Budget}
	} else if r.Action != "" {
		selector := strings.TrimSpace(opts.Query.Course)
		candidates := []academic.RevisionExam{}
		for _, e := range current.Exams {
			if e.Key == selector || e.CourseID == selector || e.Name == selector {
				candidates = append(candidates, e)
			}
		}
		if len(candidates) != 1 {
			return fail(fmt.Errorf("未找到唯一待考课程，请使用 revision 输出中的完整考试键"))
		}
		a := academic.RevisionAction{Kind: r.Action, Exam: candidates[0], TaskID: r.TaskID, Title: r.Title}
		switch r.Action {
		case "edit":
			a.Value = *r.Minutes
		case "check", "uncheck":
			a.Kind = "checked"
			a.Checked = r.Action == "check"
		case "complete":
			a.Kind = "progress"
			a.Minutes = *r.Minutes
			a.ExpectedDone = r.ExpectedDone
		}
		action = &a
	}
	if action != nil {
		plan, err = writer.MutateRevisionPlan(owner, *action)
		if err != nil {
			return fail(err)
		}
		current = service.Revision(plan)
	}
	// A separate program may have changed the logged-in user while processing.
	if _, err = writer.LoadRevisionPlan(owner); err != nil {
		return fail(err)
	}
	result := revisionResult{Budget: plan.Budget, Courses: []revisionCourseResult{}, Progress: current.Progress, Allocation: current.Allocation}
	for _, e := range current.Exams {
		result.Courses = append(result.Courses, revisionCourseResult{Key: e.Key, CourseID: e.CourseID, Name: e.Name, Time: e.TimeLabel, Credit: e.Credit, Assessment: e.Assessment, Tasks: academic.RevisionTasks(plan, e)})
	}
	if opts.JSON {
		printJSON(out, service.Envelope("revision", result))
		return store.ExitOK
	}
	renderHeader(out, "期末复习计划")
	if action != nil {
		out.Line("已保存。")
	}
	out.Line(fmt.Sprintf("每日预算 %d 分钟 · 已完成 %d / %d 分钟 · %d 门待考", result.Budget, result.Progress.Done, result.Progress.Total, len(result.Courses)))
	if len(result.Courses) == 0 {
		out.Line("暂无近期待考课程。")
	}
	for _, day := range result.Allocation.Days {
		label := day.Day
		if day.Day == result.Allocation.Today {
			label += "（今天）"
		}
		out.Blank()
		out.Line(fmt.Sprintf("%s · %d 分钟", label, day.Total))
		for _, c := range day.Chunks {
			out.Line(fmt.Sprintf("  %s · %s · %d 分钟 [%s，已完成 %d]", c.Course, c.Title, c.Minutes, c.TaskID, c.ExpectedDone))
		}
	}
	for _, m := range result.Allocation.Unallocated {
		reason := "预算或截止时间不足"
		if m.Reason == "unknown-time" {
			reason = "考试日期待定"
		}
		out.Line(fmt.Sprintf("未安排：%s · %d 分钟 · %s", m.Course, m.Minutes, reason))
	}
	for _, e := range result.Courses {
		out.Blank()
		out.Line(e.Name + " · " + e.Time)
		if e.Credit != nil {
			out.Line(fmt.Sprintf("  学分 %g", *e.Credit))
		}
		if e.Assessment != "" {
			out.Line("  考核：" + e.Assessment)
		}
		out.Line("  课程号：" + e.CourseID + " · 考试键：" + e.Key)
		for _, t := range e.Tasks {
			out.Line(fmt.Sprintf("  [%s] %s · %d/%d 分钟", t.ID, t.Title, t.Done, t.Minutes))
		}
	}
	renderFooter(out, service)
	return store.ExitOK
}
