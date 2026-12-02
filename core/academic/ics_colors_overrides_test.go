package academic

import (
	"strings"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestIcsEscapingFoldingAndTimetableExamExport(t *testing.T) {
	escaped := EscapeIcsText("A\\B;C,D\r\nE\nF")
	if escaped != `A\\B\;C\,D\nE\nF` {
		t.Fatalf("EscapeIcsText 异常：%q", escaped)
	}

	longLine := "SUMMARY:" + strings.Repeat("高数实验课程名称测试", 10)
	folded := FoldIcsLine(longLine)
	if len(folded) < 2 {
		t.Fatalf("超长行应折行：%v", folded)
	}
	for i, part := range folded {
		if len(part) > 75 {
			t.Fatalf("第 %d 段超过 75 UTF-8 字节：%d", i, len(part))
		}
		if i > 0 && !strings.HasPrefix(part, " ") {
			t.Fatalf("续行必须以空格开头：%q", part)
		}
	}

	cst := time.FixedZone("CST", 8*3600)
	ics := BuildIcsCalendar([]IcsEvent{{
		Summary:      "高等数学, 重点;复习",
		Location:     "西1-0303",
		Description:  "第一行\n第二行",
		Start:        time.Date(2026, 11, 13, 8, 10, 0, 0, cst),
		End:          time.Date(2026, 11, 13, 9, 50, 0, 0, cst),
		AlarmMinutes: 30,
	}}, "-//BetterHRBUST//Test//CN", time.Date(2026, 11, 13, 8, 0, 0, 0, cst))

	if !strings.Contains(ics, "\r\n") || !strings.HasSuffix(ics, "\r\n") {
		t.Fatal("ICS 必须使用 CRLF 行尾")
	}
	if !strings.Contains(ics, "BEGIN:VALARM") || !strings.Contains(ics, "TRIGGER:-PT30M") {
		t.Fatalf("缺少 VALARM：%s", ics)
	}
	if !strings.Contains(ics, `SUMMARY:高等数学\, 重点\;复习`) {
		t.Fatalf("SUMMARY 未正确转义：%s", ics)
	}

	events := BuildTimetableIcsEvents([]model.TimetableCell{
		{CourseName: "高数", Day: 5, SectionIndex: 2, Location: "西1-0303", Teacher: "张老师", Weeks: "1-18周"},
		{CourseName: "已调出", Day: 1, SectionIndex: 1, Weeks: "1-18周", IsMovedOut: true},
	}, 11, 11, false, Date{2026, 11, 13}, cst)
	if len(events) != 1 || events[0].Start.Hour() != 10 || events[0].Start.Minute() != 10 {
		t.Fatalf("课表转 ICS 事件异常：%+v", events)
	}

	examEv, ok := BuildExamIcsEvent(model.ExamRecord{
		CourseName: "大学物理",
		Time:       "2026-12-20 14:00-16:00",
		Location:   "东2-101",
		Property:   "正常考试",
	}, cst)
	if !ok || examEv.AlarmMinutes != 30 || examEv.Start.Hour() != 14 {
		t.Fatalf("考试转 ICS 事件异常：%+v %v", examEv, ok)
	}
}

func TestCourseColorPaletteStability(t *testing.T) {
	p1 := NewCourseColorPalette()
	p1.Register([]string{"线性代数", "高等数学", "大学物理"})

	p2 := NewCourseColorPalette()
	p2.Register([]string{"大学物理", "线性代数", "高等数学"})

	for _, name := range []string{"高等数学", "线性代数", "大学物理"} {
		if p1.HueOf(name) != p2.HueOf(name) {
			t.Fatalf("注册顺序不应影响 %s 的色相：%d != %d", name, p1.HueOf(name), p2.HueOf(name))
		}
	}
	if p1.HueOf("") != FallbackCourseHue {
		t.Fatalf("空键应返回兜底色相 220，实际 %d", p1.HueOf(""))
	}
	if CourseKeyOf(" 高 等 数 学 ", "01", "100", "cell1") != "高等数学" {
		t.Fatal("CourseKeyOf 应按课程名提取并去除空白")
	}
	muted := p1.CardPalette("高等数学", true)
	if !muted.Muted || muted.Hue != FallbackCourseHue {
		t.Fatalf("muted 配色异常：%+v", muted)
	}
}

func TestOverridesAnchorNormalizeAndCRUD(t *testing.T) {
	cs, bs := ResolveCustomTimeAnchor("14:00", "16:30")
	if cs != 3 || bs != 6 {
		t.Fatalf("14:00-16:30 应锚定第3大节第6小节，实际 cs=%d bs=%d", cs, bs)
	}
	csNoon, bsNoon := ResolveCustomTimeAnchor("12:40", "13:25")
	if csNoon != 3 || bsNoon != 5 {
		t.Fatalf("12:40-13:25 应锚定第3大节第5小节，实际 cs=%d bs=%d", csNoon, bsNoon)
	}

	custom := NormalizeCustomCourse(model.CustomCourseRecord{
		Category:   "lab",
		CourseName: "数字逻辑实验",
		Location:   "实验楼 B304",
		Week:       10,
		Day:        4,
		SlotType:   "base",
		SlotPeriod: 3,
		SlotSpan:   1,
	}, 1000)
	combineCell := CustomCourseToCell(custom, false)
	if combineCell.SectionIndex != 2 || combineCell.CustomTime != "10:10 - 10:55" {
		t.Fatalf("单小节实验课投影异常：%+v", combineCell)
	}

	match := BuildSourceMatchFromCell(model.TimetableCell{
		ID:           "2-100",
		CourseID:     "100",
		CourseName:   "高等数学",
		Day:          2,
		SectionIndex: 1,
	}, false)
	if IsDifferentRescheduleTarget(match, 2, 1, false, 10, 10) {
		t.Fatal("同周同位置应拦截")
	}
	if !IsDifferentRescheduleTarget(match, 2, 1, false, 10, 11) {
		t.Fatal("跨周同位置应允许")
	}

	var customs []model.CustomCourseRecord
	fresh := custom
	fresh.ID = ""
	fresh.CreatedAt = 0
	customs, added := UpsertCustomCourse(customs, fresh, 2000)
	if len(customs) != 1 || added.CreatedAt != 2000 {
		t.Fatalf("UpsertCustomCourse 新增异常：%+v", customs)
	}
	added.Location = "新教室"
	customs, updated := UpsertCustomCourse(customs, added, 3000)
	if len(customs) != 1 || updated.CreatedAt != 2000 || updated.UpdatedAt != 3000 || updated.Location != "新教室" {
		t.Fatalf("UpsertCustomCourse 更新应保留 CreatedAt：%+v", updated)
	}
	customs, removed := RemoveCustomCourse(customs, updated.ID)
	if !removed || len(customs) != 0 {
		t.Fatalf("RemoveCustomCourse 失败：%v %d", removed, len(customs))
	}

	var cancelled []model.CancelledCourseRecord
	cancelled, c1, ok1 := AddCancelledCourse(cancelled, model.CancelledCourseRecord{Week: 10, SourceMatch: match, Reason: "停课"}, 4000)
	cancelled, _, ok2 := AddCancelledCourse(cancelled, model.CancelledCourseRecord{Week: 10, SourceMatch: match, Reason: "重复"}, 5000)
	if !ok1 || ok2 || len(cancelled) != 1 {
		t.Fatalf("AddCancelledCourse 应去重：ok1=%v ok2=%v len=%d", ok1, ok2, len(cancelled))
	}
	cancelled, ok3 := RemoveCancelledCourse(cancelled, c1.ID)
	if !ok3 || len(cancelled) != 0 {
		t.Fatalf("RemoveCancelledCourse 失败：%v", ok3)
	}
}
