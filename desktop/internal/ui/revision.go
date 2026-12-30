package ui

import (
	"fmt"
	"strconv"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/tokens"
)

func revisionButton(c *ui.Context, label string) bool {
	return md3e.Button(c, label, md3e.ButtonOptions{Variant: md3e.ButtonTonal, Size: tokens.SizeS}).Clicked()
}

// Both the academic tab and the independent exams page reach this panel via buildExamsTab.
func buildRevisionPanel(c *ui.Context, s *app.State, th *md3e.Theme) {
	cs := th.Colors
	r := &s.Revision
	theme.TonalSurfaceCard(c.Key("revision-planner"), func() {
		ui.Column(c).FillWidth().MinWidth(0).Gap(12).Children(func() {
			ui.Row(c).FillWidth().Wrap().AlignItems(ui.Center).Gap(10).Justify(ui.SpaceBetween).Children(func() {
				ui.Column(c).Grow(1).MinWidth(0).Gap(3).Children(func() {
					md3e.TextWith(c, "期末复习计划", md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true, Color: cs.OnSurface})
					md3e.TextWith(c, "根据真实考试日程制定每日复习任务", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
				})
				label := "打开复习计划"
				if r.Open {
					label = "收起复习计划"
				}
				if revisionButton(c.Key("revision-open"), label) {
					if r.Open {
						r.Open = false
					} else {
						s.OpenRevisionPlan()
					}
				}
			})
			if !r.Open {
				return
			}
			if r.Owner != s.RevisionOwner() || !r.Loaded {
				text := r.Error
				if text == "" {
					text = "当前账号已变更，请重新打开计划"
				}
				md3e.TextWith(c, text, md3e.TextOptions{Role: tokens.BodyMedium, Color: cs.OnSurfaceVariant})
				if revisionButton(c.Key("revision-reload"), "重新读取计划") {
					s.OpenRevisionPlan()
				}
				return
			}
			if r.Error != "" {
				md3e.TextWith(c, r.Error, md3e.TextOptions{Role: tokens.BodySmall, Color: cs.Error})
			}
			data := s.RevisionData()
			if len(data.Exams) == 0 {
				md3e.TextWith(c, "目前没有可安排的近期考试；已保存任务仍在本机。", md3e.TextOptions{Color: cs.OnSurfaceVariant})
				return
			}
			ui.Row(c).FillWidth().Wrap().AlignItems(ui.Center).Gap(10).Children(func() {
				md3e.TextWith(c, fmt.Sprintf("复习进度 %d / %d 分钟", data.Progress.Done, data.Progress.Total), md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true, Color: cs.Primary})
				theme.TextInput(c, "revision-budget", &r.BudgetText, theme.TextInputOptions{Label: "每日复习预算（分钟）", MaxLength: 3}).Width(160)
				if revisionButton(c.Key("revision-budget-save"), "应用预算") {
					s.SaveRevisionBudget()
				}
			})
			md3e.TextWith(c, "今日复习", md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true, Color: cs.OnSurface})
			var today *academic.RevisionDay
			for _, day := range data.Allocation.Days {
				if day.Day == data.Allocation.Today {
					d := day
					today = &d
					break
				}
			}
			if today == nil {
				md3e.TextWith(c, "今日暂无待安排任务。", md3e.TextOptions{Color: cs.OnSurfaceVariant})
			} else {
				md3e.TextWith(c, fmt.Sprintf("%d / %d 分钟", today.Total, r.Plan.Budget), md3e.TextOptions{Color: cs.OnSurfaceVariant})
				for _, chunk := range today.Chunks {
					ch := chunk
					ui.Row(c.Key("revision-chunk-" + ch.ExamKey + ch.TaskID)).FillWidth().Wrap().AlignItems(ui.Center).Gap(8).Children(func() {
						ui.Column(c).Grow(1).MinWidth(0).Gap(3).Children(func() {
							md3e.TextWith(c, ch.Title, md3e.TextOptions{Role: tokens.BodyMedium, Color: cs.OnSurface})
							md3e.TextWith(c, fmt.Sprintf("%s · %d 分钟", ch.Course, ch.Minutes), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
						})
						if revisionButton(c.Key("revision-complete-"+ch.ExamKey+ch.TaskID), fmt.Sprintf("完成 %d 分钟", ch.Minutes)) {
							s.CompleteRevisionChunk(ch)
						}
					})
				}
			}
			if revisionButton(c.Key("revision-future"), "后续安排") {
				r.ShowFuture = !r.ShowFuture
			}
			if r.ShowFuture {
				for _, day := range data.Allocation.Days {
					if day.Day == data.Allocation.Today {
						continue
					}
					md3e.TextWith(c, fmt.Sprintf("%s · %d 分钟", day.Day, day.Total), md3e.TextOptions{Role: tokens.TitleSmall, Color: cs.OnSurface})
					for _, chunk := range day.Chunks {
						md3e.TextWith(c, fmt.Sprintf("%s · %s · %d 分钟", chunk.Course, chunk.Title, chunk.Minutes), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
					}
				}
			}
			if len(data.Allocation.Unallocated) > 0 {
				md3e.TextWith(c, "尚未排入计划", md3e.TextOptions{Role: tokens.TitleSmall, Color: cs.OnSurface})
				for _, row := range data.Allocation.Unallocated {
					reason := ""
					if row.Reason == "unknown-time" {
						reason = "（考试日期待定）"
					}
					md3e.TextWith(c, fmt.Sprintf("%s · %d 分钟%s", row.Course, row.Minutes, reason), md3e.TextOptions{Color: cs.OnSurfaceVariant})
				}
				md3e.TextWith(c, "考试当天预留30分钟准备时间；可调整预算或任务时长。", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			}

			var current academic.RevisionExam
			choices := make([]md3e.SelectChoice[string], 0, len(data.Exams))
			for _, exam := range data.Exams {
				choices = append(choices, md3e.SelectChoice[string]{Value: exam.Key, Label: exam.Name + " · " + exam.TimeLabel})
				if exam.Key == r.SelectedKey {
					current = exam
				}
			}
			if current.Key == "" {
				current = data.Exams[0]
			}
			md3e.Select(c.Key("revision-course-select"), &r.SelectedKey, choices, md3e.SelectOptions[string]{Label: "按考试安排", Variant: md3e.TextFieldOutlined, OnChanged: func(key string) { r.SelectedKey = key; r.EditID = "" }}).MinWidth(260)
			label := current.TimeLabel
			if current.Credit != nil {
				label += fmt.Sprintf(" · %g 学分", *current.Credit)
			}
			md3e.TextWith(c, label, md3e.TextOptions{Color: cs.OnSurfaceVariant})
			if current.Assessment != "" {
				md3e.TextWith(c, "考核方式："+current.Assessment, md3e.TextOptions{Color: cs.OnSurfaceVariant})
			}
			for _, task := range academic.RevisionTasks(r.Plan, current) {
				t := task
				checked := t.Done >= t.Minutes
				ui.Row(c.Key("revision-task-" + current.Key + t.ID)).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
					if md3e.Checkbox(c.Key("revision-check-"+t.ID), &checked, md3e.CheckboxOptions{Label: ""}).Changed() {
						s.UpdateRevision(academic.RevisionAction{Kind: "checked", Exam: current, TaskID: t.ID, Checked: checked})
					}
					ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
						md3e.TextWith(c, t.Title, md3e.TextOptions{Color: cs.OnSurface})
						md3e.TextWith(c, fmt.Sprintf("%d / %d 分钟", t.Done, t.Minutes), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
					})
					if revisionButton(c.Key("revision-edit-"+t.ID), "编辑") {
						r.EditID = t.ID
						r.EditTitle = t.Title
						r.EditMinutes = strconv.Itoa(t.Minutes)
					}
				})
				if r.EditID == t.ID {
					ui.Row(c).FillWidth().Wrap().AlignItems(ui.Center).Gap(8).Children(func() {
						theme.TextInput(c, "revision-edit-title", &r.EditTitle, theme.TextInputOptions{Label: "任务名称", MaxLength: 80}).Grow(1).MinWidth(140)
						theme.TextInput(c, "revision-edit-minutes", &r.EditMinutes, theme.TextInputOptions{Label: "任务时长（分）", MaxLength: 3}).Width(130)
						if revisionButton(c.Key("revision-edit-save"), "保存修改") {
							s.EditRevisionTask(current)
						}
						if revisionButton(c.Key("revision-delete"), "删除任务") {
							if s.UpdateRevision(academic.RevisionAction{Kind: "delete", Exam: current, TaskID: t.ID}) {
								r.EditID = ""
							}
						}
					})
				}
			}
			ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
				theme.TextInput(c, "revision-add-title", &r.DraftTitle, theme.TextInputOptions{Placeholder: "写下需要复习的具体内容", MaxLength: 80}).Grow(1).MinWidth(180)
				if revisionButton(c.Key("revision-add"), "添加任务") {
					s.AddRevisionTask(current)
				}
			})
			md3e.TextWith(c, "复习时间为可调整的计划量，任务在当前学籍账号本地保存，考试改期时保留任务。", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
		})
	})
}
