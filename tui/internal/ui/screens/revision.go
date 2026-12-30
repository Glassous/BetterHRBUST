package screens

import (
	"fmt"
	"strings"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

type revisionScreen struct {
	open, busy, taskMode, futureMode                bool
	owner, errorText, input, inputMode              string
	courseIndex, taskIndex, chunkIndex, futureIndex int
	plan                                            academic.RevisionPlan
	data                                            query.RevisionData
}
type revisionPlanMsg struct {
	epoch int
	owner string
	plan  academic.RevisionPlan
	data  query.RevisionData
	err   error
}

func (s *Exams) revisionOwner() string {
	if s.deps.Service == nil || s.deps.Service.Snapshot == nil {
		return ""
	}
	return strings.TrimSpace(s.deps.Service.Snapshot.Profile().StudentNumber)
}
func (s *Exams) revisionCommand(action *academic.RevisionAction) tea.Cmd {
	owner := s.revisionOwner()
	service := s.deps.Service
	s.revisionEpoch++
	epoch := s.revisionEpoch
	s.revision.busy = true
	return func() tea.Msg {
		if owner == "" || service == nil {
			return revisionPlanMsg{epoch: epoch, owner: owner, err: fmt.Errorf("同步学籍账号后可建立复习计划")}
		}
		writer := store.NewWriter(service.Snapshot.Dir)
		var plan academic.RevisionPlan
		var err error
		if action == nil {
			plan, err = writer.LoadRevisionPlan(owner)
		} else {
			plan, err = writer.MutateRevisionPlan(owner, *action)
		}
		if err != nil {
			return revisionPlanMsg{epoch: epoch, owner: owner, err: err}
		}
		return revisionPlanMsg{epoch: epoch, owner: owner, plan: plan, data: service.Revision(plan)}
	}
}
func (s *Exams) openRevision() tea.Cmd {
	s.revision = revisionScreen{open: true, owner: s.revisionOwner(), plan: academic.BlankRevisionPlan()}
	return s.revisionCommand(nil)
}
func (s *Exams) revisionChunks() []academic.RevisionChunk {
	for _, day := range s.revision.data.Allocation.Days {
		if day.Day == s.revision.data.Allocation.Today {
			return day.Chunks
		}
	}
	return nil
}
func (s *Exams) currentRevisionExam() (academic.RevisionExam, bool) {
	if len(s.revision.data.Exams) == 0 {
		return academic.RevisionExam{}, false
	}
	return s.revision.data.Exams[min(max(0, s.revision.courseIndex), len(s.revision.data.Exams)-1)], true
}
func (s *Exams) revisionAction(action academic.RevisionAction) tea.Cmd {
	if s.revision.busy || s.revision.owner == "" || s.revision.owner != s.revisionOwner() {
		s.revision.errorText = "账号已变更或正在读取计划，请重新打开"
		return nil
	}
	return s.revisionCommand(&action)
}
func (s *Exams) handleRevisionKey(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	r := &s.revision
	k := msg.String()
	if r.inputMode != "" {
		switch k {
		case "enter":
			exam, ok := s.currentRevisionExam()
			mode := r.inputMode
			title := strings.TrimSpace(r.input)
			r.inputMode = ""
			r.input = ""
			if !ok || title == "" {
				return s, nil
			}
			action := academic.RevisionAction{Kind: mode, Exam: exam, Title: title}
			tasks := academic.RevisionTasks(r.plan, exam)
			if mode == "title" && len(tasks) > 0 {
				action.TaskID = tasks[min(r.taskIndex, len(tasks)-1)].ID
			}
			return s, s.revisionAction(action)
		case "backspace":
			text := []rune(r.input)
			if len(text) > 0 {
				r.input = string(text[:len(text)-1])
			}
		default:
			if msg.Text != "" {
				text := []rune(r.input + msg.Text)
				if len(text) > 80 {
					text = text[:80]
				}
				r.input = string(text)
			}
		}
		return s, nil
	}
	if k == "r" {
		r.open = false
		return s, nil
	}
	if k == "u" && !r.busy {
		return s, s.revisionCommand(nil)
	}
	if r.busy {
		return s, nil
	}
	if k == "f" {
		r.futureMode = !r.futureMode
		r.taskMode = false
		return s, nil
	}
	if k == "t" {
		r.futureMode = false
		r.taskMode = !r.taskMode
		return s, nil
	}
	if r.futureMode {
		total := len(s.revisionFutureRows())
		if k == "up" || k == "k" {
			r.futureIndex = max(0, r.futureIndex-1)
		}
		if k == "down" || k == "j" {
			r.futureIndex = max(0, min(total-1, r.futureIndex+1))
		}
		return s, nil
	}
	if !r.taskMode {
		chunks := s.revisionChunks()
		switch k {
		case "up", "k":
			r.chunkIndex = max(0, r.chunkIndex-1)
		case "down", "j":
			r.chunkIndex = max(0, min(len(chunks)-1, r.chunkIndex+1))
		case "+", "=":
			return s, s.revisionAction(academic.RevisionAction{Kind: "budget", Value: r.plan.Budget + 15})
		case "-":
			return s, s.revisionAction(academic.RevisionAction{Kind: "budget", Value: r.plan.Budget - 15})
		case "space", " ":
			if len(chunks) > 0 {
				chunk := chunks[min(r.chunkIndex, len(chunks)-1)]
				for _, exam := range r.data.Exams {
					if exam.Key == chunk.ExamKey {
						return s, s.revisionAction(academic.RevisionAction{Kind: "progress", Exam: exam, TaskID: chunk.TaskID, Minutes: chunk.Minutes, ExpectedDone: &chunk.ExpectedDone})
					}
				}
			}
		}
		return s, nil
	}
	exam, ok := s.currentRevisionExam()
	if !ok {
		return s, nil
	}
	tasks := academic.RevisionTasks(r.plan, exam)
	switch k {
	case "left", "h":
		r.courseIndex = max(0, r.courseIndex-1)
		r.taskIndex = 0
	case "right", "l":
		r.courseIndex = min(len(r.data.Exams)-1, r.courseIndex+1)
		r.taskIndex = 0
	case "up", "k":
		r.taskIndex = max(0, r.taskIndex-1)
	case "down", "j":
		r.taskIndex = max(0, min(len(tasks)-1, r.taskIndex+1))
	case "n":
		r.inputMode = "add"
		r.input = ""
	default:
		if len(tasks) == 0 {
			return s, nil
		}
		task := tasks[min(r.taskIndex, len(tasks)-1)]
		switch k {
		case "e":
			r.inputMode = "title"
			r.input = task.Title
		case "space", " ":
			return s, s.revisionAction(academic.RevisionAction{Kind: "checked", Exam: exam, TaskID: task.ID, Checked: task.Done < task.Minutes})
		case "+", "=":
			return s, s.revisionAction(academic.RevisionAction{Kind: "duration", Exam: exam, TaskID: task.ID, Value: task.Minutes + 5})
		case "-":
			return s, s.revisionAction(academic.RevisionAction{Kind: "duration", Exam: exam, TaskID: task.ID, Value: task.Minutes - 5})
		case "delete":
			return s, s.revisionAction(academic.RevisionAction{Kind: "delete", Exam: exam, TaskID: task.ID})
		}
	}
	return s, nil
}
func (s *Exams) revisionMessage(msg revisionPlanMsg) {
	r := &s.revision
	if msg.epoch != s.revisionEpoch || !r.open {
		return
	}
	r.busy = false
	if msg.owner != r.owner || msg.owner != s.revisionOwner() {
		r.errorText = "账户已切换，请重新读取计划"
		return
	}
	if msg.err != nil {
		r.errorText = msg.err.Error()
		return
	}
	r.errorText = ""
	r.plan = msg.plan
	r.data = msg.data
	r.chunkIndex = max(0, min(r.chunkIndex, len(s.revisionChunks())-1))
	r.courseIndex = max(0, min(r.courseIndex, len(r.data.Exams)-1))
	if exam, ok := s.currentRevisionExam(); ok {
		r.taskIndex = max(0, min(r.taskIndex, len(academic.RevisionTasks(r.plan, exam))-1))
	}
}
func (s *Exams) ConsumesKey(name string) bool {
	if s.revision.open {
		return s.revision.inputMode != "" || strings.Contains(" r u t f n e j k h l + = - space ", " "+name+" ") || name == "r" || name == " "
	}
	return name == "r"
}
func (s *Exams) WantsInput() bool { return s.revision.open && s.revision.inputMode != "" }
func (s *Exams) HandleEsc() (bool, tea.Cmd) {
	if !s.revision.open {
		return false, nil
	}
	if s.revision.inputMode != "" {
		s.revision.inputMode = ""
		s.revision.input = ""
		return true, nil
	}
	s.revision.open = false
	return true, nil
}
func (s *Exams) revisionKeys() []key.Binding {
	if !s.revision.open {
		return []key.Binding{key.NewBinding(key.WithKeys("r"), key.WithHelp("r", "复习计划"))}
	}
	return []key.Binding{key.NewBinding(key.WithKeys("r"), key.WithHelp("r", "返回考试")), key.NewBinding(key.WithKeys("t", "f"), key.WithHelp("t/f", "课程任务/后续")), key.NewBinding(key.WithKeys(" ", "space"), key.WithHelp("空格", "完成")), key.NewBinding(key.WithKeys("+", "-"), key.WithHelp("+/-", "预算/时长")), key.NewBinding(key.WithKeys("n", "e"), key.WithHelp("n/e", "添加/编辑"))}
}
func revisionWindow(lines []string, cursor, maxRows int) []string {
	if maxRows < 1 {
		maxRows = 1
	}
	start := max(0, cursor-maxRows+1)
	end := min(len(lines), start+maxRows)
	if start > end {
		start = end
	}
	return lines[start:end]
}
func (s *Exams) revisionFutureRows() []string {
	rows := []string{}
	for _, day := range s.revision.data.Allocation.Days {
		if day.Day == s.revision.data.Allocation.Today {
			continue
		}
		for _, chunk := range day.Chunks {
			rows = append(rows, fmt.Sprintf("%s · %s · %s · %d分", day.Day, chunk.Course, chunk.Title, chunk.Minutes))
		}
	}
	return rows
}
func (s *Exams) renderRevision(th theme.Theme) string {
	r := &s.revision
	title := "期末复习计划"
	lines := []string{}
	footer := "r 返回考试 · u 重新读取 · t 课程任务"
	if r.busy {
		lines = append(lines, "正在读取或保存本地计划…")
	}
	if r.errorText != "" {
		lines = append(lines, th.SubtleStyle().Render(r.errorText))
	}
	if r.owner != "" && r.owner != s.revisionOwner() {
		lines = append(lines, "账号已变更，请返回后重新打开")
		return components.Card{Title: title, Body: strings.Join(lines, "\n"), Footer: footer, Width: s.Width, Height: s.Height}.Render(th)
	}
	lines = append(lines, fmt.Sprintf("复习进度 %d / %d 分钟 · 每日预算 %d 分钟", r.data.Progress.Done, r.data.Progress.Total, r.plan.Budget))
	if len(r.data.Exams) == 0 {
		if !r.busy {
			lines = append(lines, "目前没有可安排的近期考试")
		}
	} else if r.futureMode {
		rows := s.revisionFutureRows()
		if len(rows) == 0 {
			lines = append(lines, "暂无后续安排")
		} else {
			for i := range rows {
				if i == r.futureIndex {
					rows[i] = "▶ " + rows[i]
				} else {
					rows[i] = "  " + rows[i]
				}
			}
			lines = append(lines, revisionWindow(rows, r.futureIndex, max(1, s.Height-6))...)
		}
		footer = "f 今日 · t 课程任务 · ↑↓滚动 · r 返回"
	} else if !r.taskMode {
		chunks := s.revisionChunks()
		if len(chunks) == 0 {
			lines = append(lines, "今天暂无待安排任务")
		}
		rows := []string{}
		total := 0
		for i, chunk := range chunks {
			mark := "  "
			if i == r.chunkIndex {
				mark = "▶ "
			}
			total += chunk.Minutes
			rows = append(rows, fmt.Sprintf("%s%s · %s · %d分", mark, chunk.Course, chunk.Title, chunk.Minutes))
		}
		lines = append(lines, fmt.Sprintf("今天 %d / %d 分钟", total, r.plan.Budget))
		lines = append(lines, revisionWindow(rows, r.chunkIndex, max(1, s.Height-10))...)
		futureDays, futureMinutes := 0, 0
		for _, day := range r.data.Allocation.Days {
			if day.Day != r.data.Allocation.Today {
				futureDays++
				futureMinutes += day.Total
			}
		}
		lines = append(lines, fmt.Sprintf("后续安排 %d 天 · %d 分钟", futureDays, futureMinutes))
		missing := 0
		for _, row := range r.data.Allocation.Unallocated {
			missing += row.Minutes
		}
		if missing > 0 {
			lines = append(lines, fmt.Sprintf("尚未排入计划 %d 分钟（日期待定或考前预算不足）", missing))
		}
		footer = "r 返回 · t 课程任务 · f 后续 · ↑↓选择 · 空格完成 · +/-预算"
	} else if exam, ok := s.currentRevisionExam(); ok {
		lines = append(lines, fmt.Sprintf("考试 %d/%d · %s", r.courseIndex+1, len(r.data.Exams), exam.Name), exam.TimeLabel)
		if exam.Credit != nil {
			lines = append(lines, fmt.Sprintf("%g 学分", *exam.Credit))
		}
		if exam.Assessment != "" {
			lines = append(lines, "考核方式："+exam.Assessment)
		}
		rows := []string{}
		for i, task := range academic.RevisionTasks(r.plan, exam) {
			mark := "  "
			if i == r.taskIndex {
				mark = "▶ "
			}
			check := "□"
			if task.Done >= task.Minutes {
				check = "✓"
			}
			rows = append(rows, fmt.Sprintf("%s%s %s · %d/%d 分", mark, check, task.Title, task.Done, task.Minutes))
		}
		lines = append(lines, revisionWindow(rows, r.taskIndex, max(1, s.Height-12))...)
		if r.inputMode != "" {
			lines = append(lines, "任务名称："+r.input+"▏")
			footer = "Enter 保存 · Esc 取消"
		} else {
			footer = "←→考试 · ↑↓任务 · n 添加 · e 编辑 · +/-时长 · 空格完成 · Delete删除 · t返回今日"
		}
	}
	return components.Card{Icon: th.Glyphs.Icons.Exams, Title: title, Body: strings.Join(lines, "\n"), Footer: footer, Width: s.Width, Height: s.Height}.Render(th)
}
