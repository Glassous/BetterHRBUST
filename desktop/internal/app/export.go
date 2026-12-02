package app

import (
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo"
)

func (s *State) ExportWeekCalendar() {
	week := s.Timetable.Week
	base := s.Timetable.BaseMode
	current, ok := academic.TeachingWeekOn(s.Clock.Today)
	if !ok {
		s.Toast("当前校历无法确定教学周日期")
		return
	}
	cells, _ := s.EffectiveWeekCells(week, base, true)
	s.exportCalendar(fmt.Sprintf("hrbust-week%d.ics", week), "-//BetterHRBUST//Timetable//ZH",
		academic.BuildTimetableIcsEvents(cells, current, week, base, s.Clock.Today, s.Clock.Location))
}

func (s *State) ExportExamCalendar(exams []query.ExamWithStatus) {
	events := make([]academic.IcsEvent, 0, len(exams))
	for _, exam := range exams {
		if event, ok := academic.BuildExamIcsEvent(exam.Exam, s.Clock.Location); ok {
			events = append(events, event)
		}
	}
	s.exportCalendar("hrbust-exams.ics", "-//BetterHRBUST//Exams//ZH", events)
}

func (s *State) exportCalendar(name, product string, events []academic.IcsEvent) {
	if s.ExportingCalendar {
		return
	}
	if len(events) == 0 {
		s.Toast("当前没有可导出的日历事件")
		return
	}
	content := academic.BuildIcsCalendar(events, product, time.Now())
	options := mygo.SaveDialogOptions{
		Parent: s.Win, Title: "导出日历", DefaultPath: name,
		Filters: []mygo.FileFilter{{Name: "iCalendar", Extensions: []string{"ics"}}},
	}
	s.ExportingCalendar = true
	s.runAsync(func() {
		path, err := s.SaveFile(options)
		if err == nil && path != "" {
			if !strings.EqualFold(filepath.Ext(path), ".ics") {
				path += ".ics"
				file, openErr := os.OpenFile(path, os.O_WRONLY|os.O_CREATE|os.O_EXCL, 0o600)
				err = openErr
				if err == nil {
					_, err = file.WriteString(content)
					if closeErr := file.Close(); err == nil {
						err = closeErr
					}
				}
			} else {
				err = os.WriteFile(path, []byte(content), 0o600)
			}
		}
		s.Dispatch(func() {
			s.ExportingCalendar = false
			if err != nil {
				s.Toast("导出日历失败：" + err.Error())
			} else if path != "" {
				s.Toast("已导出 " + filepath.Base(path))
			}
		})
	})
}
