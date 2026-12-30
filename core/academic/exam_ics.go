package academic

import (
	"fmt"
	"regexp"
	"strconv"
	"strings"
	"time"
	"unicode/utf16"

	"github.com/Glassous/BetterHRBUST/core/model"
)

var (
	examIcsDate      = regexp.MustCompile(`^([0-9]{4})[-/.年]([0-9]{1,2})[-/.月]([0-9]{1,2})日?`)
	examIcsWeekday   = regexp.MustCompile(`^([（(]\s*(星期|周)[一二三四五六日天]\s*[）)]|(星期|周)[一二三四五六日天])\s*`)
	examIcsClock     = regexp.MustCompile(`^[0-9]{1,2}:[0-9]{2}$`)
	examIcsSeparator = regexp.MustCompile(`\s*([-–—~～]+|至|to)\s*`)
	examIcsUnknown   = regexp.MustCompile(`^(时间)?(待定|待通知|未定)$`)
	examSchoolZone   = time.FixedZone("Asia/Shanghai", 8*60*60)
)

func readExamIcsDate(raw string) (time.Time, string, bool) {
	m := examIcsDate.FindStringSubmatch(raw)
	if m == nil {
		return time.Time{}, "", false
	}
	y, _ := strconv.Atoi(m[1])
	mo, _ := strconv.Atoi(m[2])
	d, _ := strconv.Atoi(m[3])
	date := time.Date(y, time.Month(mo), d, 0, 0, 0, 0, examSchoolZone)
	if y < 100 || date.Year() != y || int(date.Month()) != mo || date.Day() != d {
		return time.Time{}, "", false
	}
	tail := strings.TrimSpace(raw[len(m[0]):])
	if !strings.HasSuffix(m[0], "日") && len(raw) > len(m[0]) && raw[len(m[0])] >= '0' && raw[len(m[0])] <= '9' {
		return time.Time{}, "", false
	}
	return date, examIcsWeekday.ReplaceAllString(tail, ""), true
}

func examIcsAt(day time.Time, clock string) (time.Time, bool) {
	if !examIcsClock.MatchString(clock) {
		return time.Time{}, false
	}
	h, m, ok := parseClockText(clock)
	if !ok {
		return time.Time{}, false
	}
	return time.Date(day.Year(), day.Month(), day.Day(), h, m, 0, 0, examSchoolZone), true
}

// examUID follows the Web/native event identity. Use a civil date at UTC midnight
// for date-only events and UTF-16 units for the same hash across all clients.
func examUID(summary string, start time.Time, kind IcsTimeKind) string {
	if kind == IcsDate {
		start = time.Date(start.Year(), start.Month(), start.Day(), 0, 0, 0, 0, time.UTC)
	}
	hash := uint32(5381)
	for _, unit := range utf16.Encode([]rune(fmt.Sprintf("%s|%d", summary, start.UnixMilli()))) {
		hash = hash*33 + uint32(unit)
	}
	return strconv.FormatUint(uint64(hash), 36) + "@betterhrbust"
}

// BuildExamIcsEvent 只写入教务提供的时间；考试钟点始终按学校时区解读。
// 保留第二个参数以兼容现有调用方，设备时区不应改变考试安排。
func BuildExamIcsEvent(exam model.ExamRecord, _ *time.Location) (IcsEvent, bool) {
	raw := strings.TrimSpace(strings.ReplaceAll(exam.Time, "：", ":"))
	day, tail, ok := readExamIcsDate(raw)
	if !ok {
		return IcsEvent{}, false
	}
	event := IcsEvent{
		Summary:     "考试: " + exam.CourseName,
		Location:    exam.Location,
		Description: strings.TrimSpace(fmt.Sprintf("%s 时间:%s", exam.Property, exam.Time)),
	}
	if tail == "" || examIcsUnknown.MatchString(tail) {
		event.Kind = IcsDate
		event.Start = day
		event.Summary += "（时间待定）"
		event.UID = examUID(event.Summary, event.Start, event.Kind)
		return event, true
	}
	first := tail
	sep := examIcsSeparator.FindStringIndex(tail)
	if sep != nil {
		first = tail[:sep[0]]
	}
	event.Start, ok = examIcsAt(day, first)
	if !ok {
		return IcsEvent{}, false
	}
	event.Kind = IcsInstant
	event.UID = examUID(event.Summary, event.Start, event.Kind)
	event.AlarmMinutes = 30
	if sep == nil {
		return event, true
	}
	last := tail[sep[1]:]
	if last == "" || examIcsUnknown.MatchString(last) {
		return event, true
	}
	if rest, found := strings.CutPrefix(last, "次日"); found {
		day = day.AddDate(0, 0, 1)
		last = strings.TrimSpace(rest)
	} else if examIcsDate.MatchString(last) {
		day, last, ok = readExamIcsDate(last)
		if !ok {
			return IcsEvent{}, false
		}
	}
	event.End, ok = examIcsAt(day, last)
	if !ok || !event.End.After(event.Start) {
		return IcsEvent{}, false
	}
	return event, true
}
