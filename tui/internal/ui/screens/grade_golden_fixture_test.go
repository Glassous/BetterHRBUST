package screens_test

import (
	"encoding/json"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"strings"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/model"
)

// This snapshot is constructed from fictional records exclusively for published
// dashboard and score golden files. It does not load a student's cache or reuse
// the general parser/query fixture. The identifier is intentionally non-numeric.
func syntheticGradeGoldenSnapshot(t *testing.T) *model.Snapshot {
	t.Helper()
	encode := func(value any) string {
		t.Helper()
		data, err := json.Marshal(value)
		if err != nil {
			t.Fatal(err)
		}
		return string(data)
	}
	scores := []model.ScoreRecord{
		{CourseID: "SYN-A", CourseName: "合成推演课甲", Year: "2025", Term: "春", Score: "82", Credit: 3, Property: "必修", Passed: true},
		{CourseID: "SYN-B", CourseName: "合成构造课乙", Year: "2025", Term: "秋", Score: "35", Credit: 2, Property: "必修"},
		{CourseID: "SYN-C", CourseName: "合成选修课丙", Year: "2025", Term: "秋", Score: "96", Credit: 1.5, Property: "任选", CourseGroup: "E类", Passed: true},
		{CourseID: "SYN-D", CourseName: "合成待出分课丁", Year: "2026", Term: "秋", Score: "99", Credit: 2, Property: "必修", Pending: true},
		{CourseID: "SYN-E", CourseName: "合成零分课戊", Year: "2026", Term: "春", Score: "0", Credit: 1, Property: "必修"},
	}
	profile := model.Profile{StudentNumber: "SYNTHETIC-ID", InternalID: "SYNTHETIC-INTERNAL", RealName: "合成学生", College: "合成学院", Major: "合成专业", Grade: "合成年级", ClassName: "合成班级", StudentType: "本科", Status: "合成状态"}
	schedule := model.Timetable{Cells: []model.TimetableCell{
		{ID: "SYN-CELL-A", CourseID: "SYN-A", CourseName: "合成课程甲", CourseSeq: "SYN-SEQ", Day: 5, SectionIndex: 2, SectionLabel: "第3大节", Location: "合成教室甲", Teacher: "合成教师甲", Weeks: "1-20"},
	}, Unarranged: []model.UnarrangedCourse{}}
	exams := []model.ExamRecord{{CourseID: "SYN-A", CourseName: "合成考试甲", Time: "2026-11-15 14:00-16:00", Location: "合成考场甲", Property: "正常考试"}}
	return model.NewFromPairs("/synthetic-fixture", map[string]string{
		model.KeySessionFlag: "true", model.KeySavedNumber: "SYNTHETIC-ID", model.KeyProfile: encode(profile), model.KeyScores: encode(scores), model.KeyTimetableCombine: encode(schedule), model.KeyExams: encode(exams),
		model.KeySyncMeta: encode(model.SyncMeta{LastSyncDate: "2026-11-13"}),
	})
}

// The profile privacy test also uses non-identifying canaries. It verifies actual
// rendered mask behavior rather than reproducing any real-format personal values.
func TestProfileNeverShowsRawPII(t *testing.T) {
	entry, ok := findEntry(ui.ScreenProfile)
	if !ok {
		t.Fatal("注册表里没有学籍页")
	}
	profile := model.Profile{StudentNumber: "SYNTHETIC-ID", RealName: "合成隐私测试", IDCard: "CARD-SYNTHETIC-PRIVATE-XX", Phone: "PHONE-SYNTHETIC-PRIVATE-YY", Email: "MAIL-SYNTHETIC-PRIVATE-ZZ", Address: "ADDRESS-SYNTHETIC-PRIVATE-WW"}
	data, err := json.Marshal(profile)
	if err != nil {
		t.Fatal(err)
	}
	snapshot := model.NewFromPairs("/synthetic-privacy", map[string]string{model.KeySessionFlag: "true", model.KeySavedNumber: "SYNTHETIC-ID", model.KeyProfile: string(data)})
	view := renderScreenWithDeps(t, entry, 120, 40, testDepsForSnapshot(t, snapshot))
	for _, forbidden := range []string{profile.IDCard, profile.Phone, profile.Email, profile.Address} {
		if strings.Contains(view, forbidden) {
			t.Fatal("学籍页显示了未打码的合成隐私字段")
		}
	}
	if !strings.Contains(view, "CARD") || !strings.Contains(view, "*") {
		t.Fatal("打码后仍应保留前4位，且不能原样显示")
	}
}
