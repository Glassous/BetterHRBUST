package academic

import (
	"fmt"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/Glassous/BetterHRBUST/core/model"
)

// IcsEvent 描述单条导出到 iCalendar (.ics) 的日程事件。
type IcsEvent struct {
	UID          string
	Summary      string
	Location     string
	Description  string
	Start        time.Time
	End          time.Time
	AlarmMinutes int
}

// EscapeIcsText 按 RFC 5545 §3.3.11 转义 TEXT 值中的特殊字符。
func EscapeIcsText(text string) string {
	replacer := strings.NewReplacer(
		`\`, `\\`,
		`;`, `\;`,
		`,`, `\,`,
		"\r\n", `\n`,
		"\r", `\n`,
		"\n", `\n`,
	)
	return replacer.Replace(text)
}

// FormatIcsDateTime 将时间格式化为 RFC 5545 本地浮动时间 `YYYYMMDDTHHMMSS`。
func FormatIcsDateTime(t time.Time) string {
	return t.Format("20060102T150405")
}

// FoldIcsLine 按 RFC 5545 §3.2.2 将超过 75 字节（UTF-8）的内容行折叠，续行以空格开头。
func FoldIcsLine(line string) []string {
	var chunks []string
	var current strings.Builder
	currentBytes := 0
	for _, r := range line {
		byteLen := utf8.RuneLen(r)
		if byteLen < 0 {
			byteLen = 1
		}
		if currentBytes+byteLen > 75 && current.Len() > 0 {
			chunks = append(chunks, current.String())
			current.Reset()
			current.WriteByte(' ')
			current.WriteRune(r)
			currentBytes = 1 + byteLen
		} else {
			current.WriteRune(r)
			currentBytes += byteLen
		}
	}
	chunks = append(chunks, current.String())
	return chunks
}

func hashIcsSeed(seed string) string {
	var hash uint32 = 5381
	for _, r := range seed {
		hash = (hash << 5) + hash + uint32(r)
	}
	return strconv.FormatUint(uint64(hash), 36)
}

// BuildIcsCalendar 组装符合 RFC 5545 的 VCALENDAR 文本（CRLF 行尾 + 75 字节折行）。
func BuildIcsCalendar(events []IcsEvent, prodID string, stamp time.Time) string {
	if strings.TrimSpace(prodID) == "" {
		prodID = "-//BetterHRBUST//CN"
	}
	if stamp.IsZero() {
		if len(events) > 0 && !events[0].Start.IsZero() {
			stamp = events[0].Start
		} else {
			stamp = time.Unix(0, 0).UTC()
		}
	}
	stampText := FormatIcsDateTime(stamp)

	lines := []string{
		"BEGIN:VCALENDAR",
		"VERSION:2.0",
		"PRODID:" + prodID,
		"CALSCALE:GREGORIAN",
	}
	for _, ev := range events {
		if ev.Start.IsZero() || ev.End.IsZero() {
			continue
		}
		uid := strings.TrimSpace(ev.UID)
		if uid == "" {
			uid = hashIcsSeed(fmt.Sprintf("%s|%d", ev.Summary, ev.Start.UnixMilli())) + "@betterhrbust"
		}
		lines = append(lines, "BEGIN:VEVENT", "UID:"+uid, "DTSTAMP:"+stampText)
		if ev.AlarmMinutes > 0 {
			lines = append(lines,
				"BEGIN:VALARM",
				"ACTION:DISPLAY",
				fmt.Sprintf("TRIGGER:-PT%dM", ev.AlarmMinutes),
				"DESCRIPTION:"+EscapeIcsText(ev.Summary),
				"END:VALARM",
			)
		}
		lines = append(lines,
			"DTSTART:"+FormatIcsDateTime(ev.Start),
			"DTEND:"+FormatIcsDateTime(ev.End),
			"SUMMARY:"+EscapeIcsText(ev.Summary),
			"LOCATION:"+EscapeIcsText(ev.Location),
			"DESCRIPTION:"+EscapeIcsText(ev.Description),
			"END:VEVENT",
		)
	}
	lines = append(lines, "END:VCALENDAR")

	folded := make([]string, 0, len(lines))
	for _, line := range lines {
		folded = append(folded, FoldIcsLine(line)...)
	}
	return strings.Join(folded, "\r\n") + "\r\n"
}

// WeekDayDate 解析指定教学周第 day（1..7）天对应的公历日期。
func WeekDayDate(currentWeek, selectedWeek, day int, today Date) (Date, bool) {
	if day < 1 || day > 7 {
		return Date{}, false
	}
	if semester, ok := SemesterOn(today); ok {
		if selectedWeek < 1 || selectedWeek > semester.TeachingWeeks {
			return Date{}, false
		}
		start, okStart := ParseISODate(semester.StartDate)
		if !okStart {
			return Date{}, false
		}
		offset := (selectedWeek-1)*7 + day - 1
		return FromDayNumber(start.DayNumber() + int64(offset)), true
	}
	if currentWeek < 1 || currentWeek > 26 || selectedWeek < 1 || selectedWeek > 26 {
		return Date{}, false
	}
	monday := today.DayNumber() - int64(today.Weekday()-1)
	offset := (selectedWeek-currentWeek)*7 + day - 1
	return FromDayNumber(monday + int64(offset)), true
}

func parseSlotClockRange(text string) (sh, sm, eh, em int, ok bool) {
	parts := strings.SplitN(text, "-", 2)
	if len(parts) != 2 {
		return 0, 0, 0, 0, false
	}
	sh, sm, ok1 := parseClockText(parts[0])
	eh, em, ok2 := parseClockText(parts[1])
	if !ok1 || !ok2 {
		return 0, 0, 0, 0, false
	}
	return sh, sm, eh, em, true
}

// BuildTimetableIcsEvents 将指定教学周的有效课表单元格转换为 ICS 日程列表（忽略已调出与已停课课程）。
func BuildTimetableIcsEvents(
	cells []model.TimetableCell,
	currentWeek, selectedWeek int,
	base bool,
	today Date,
	loc *time.Location,
) []IcsEvent {
	if loc == nil {
		loc = time.Local
	}
	events := make([]IcsEvent, 0, len(cells))
	for _, cell := range cells {
		if cell.IsMovedOut || cell.IsCancelled {
			continue
		}
		if !IsCourseActiveInWeek(cell.Weeks, selectedWeek) {
			continue
		}
		date, ok := WeekDayDate(currentWeek, selectedWeek, cell.Day, today)
		if !ok {
			continue
		}
		rangeText := strings.TrimSpace(cell.CustomTime)
		if rangeText == "" {
			if base {
				if cell.SectionIndex >= 1 && cell.SectionIndex <= len(BaseSlots) {
					rangeText = BaseSlots[cell.SectionIndex-1]
				}
			} else {
				rangeText = CombineSlotTime(cell.SectionIndex)
			}
		}
		sh, sm, eh, em, okTime := parseSlotClockRange(rangeText)
		if !okTime {
			continue
		}
		weeksText := cell.Weeks
		if strings.TrimSpace(weeksText) == "" {
			weeksText = "全学期"
		}
		desc := fmt.Sprintf("教师: %s 周次: %s", cell.Teacher, weeksText)
		if strings.TrimSpace(cell.Note) != "" {
			desc += " 备注: " + strings.TrimSpace(cell.Note)
		}
		events = append(events, IcsEvent{
			Summary:     cell.CourseName,
			Location:    cell.Location,
			Description: desc,
			Start:       time.Date(date.Year, time.Month(date.Month), date.Day, sh, sm, 0, 0, loc),
			End:         time.Date(date.Year, time.Month(date.Month), date.Day, eh, em, 0, 0, loc),
		})
	}
	return events
}

// BuildExamIcsEvent 将单场考试转换为 ICS 日程事件（默认含 30 分钟前提醒）。
func BuildExamIcsEvent(exam model.ExamRecord, loc *time.Location) (IcsEvent, bool) {
	if loc == nil {
		loc = time.Local
	}
	parsed, ok := ParseExamTime(exam.Time)
	if !ok {
		return IcsEvent{}, false
	}
	var start, end time.Time
	if parsed.HasStart {
		start = time.Date(parsed.Date.Year, time.Month(parsed.Date.Month), parsed.Date.Day,
			parsed.StartHour, parsed.StartMinute, 0, 0, loc)
		if parsed.HasEnd {
			end = time.Date(parsed.Date.Year, time.Month(parsed.Date.Month), parsed.Date.Day,
				parsed.EndHour, parsed.EndMinute, 0, 0, loc)
		} else {
			end = start.Add(2 * time.Hour)
		}
	} else {
		start = time.Date(parsed.Date.Year, time.Month(parsed.Date.Month), parsed.Date.Day, 8, 0, 0, 0, loc)
		end = start.Add(2 * time.Hour)
	}
	return IcsEvent{
		Summary:      "考试: " + exam.CourseName,
		Location:     exam.Location,
		Description:  strings.TrimSpace(fmt.Sprintf("%s 时间:%s", exam.Property, exam.Time)),
		Start:        start,
		End:          end,
		AlarmMinutes: 30,
	}, true
}
