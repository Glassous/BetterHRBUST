package cli

import (
	"encoding/json"
	"github.com/Glassous/BetterHRBUST/core/model"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestPlanCommandDoesNotReportPlaceholderEarnedValues(t *testing.T) {
	dir := t.TempDir()
	data, err := json.Marshal(map[string]string{model.KeySessionFlag: "true", model.KeyProfile: `{"major":"信息与计算科学"}`, model.KeyPlan: `{"groups":[{"id":"G","name":"专业选修","requiredCredits":3,"requiredCourses":2,"courses":[{"code":"A","name":"数据库原理","credit":3},{"code":"B","name":"数据库原理","credit":1}]}]}`, model.KeyScores: `[{"courseId":"A","courseName":"数据库原理","credit":3,"score":"80","passed":true,"property":"限选"}]`})
	if err != nil {
		t.Fatal(err)
	}
	if err = os.WriteFile(filepath.Join(dir, "storage.json"), data, 0600); err != nil {
		t.Fatal(err)
	}
	body, stderr, code := captureRun(t, ModeCLI, "plan", "--data-dir", dir)
	if code != 0 || !strings.Contains(body, "按已出成绩还差 1 门") || !strings.Contains(body, "3 学分 · 2 门") {
		t.Fatalf("%v: %s / %s", code, body, stderr)
	}
	raw, _, code := captureRun(t, ModeCLI, "plan", "--json", "--data-dir", dir)
	if code != 0 || !strings.Contains(raw, `"groupGaps"`) || !strings.Contains(raw, `"countGap": 1`) {
		t.Fatal(raw)
	}
}
