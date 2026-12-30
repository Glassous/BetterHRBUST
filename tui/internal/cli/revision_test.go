package cli

import (
	"encoding/json"
	"strings"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

func TestCLIRevisionCommandEditsAndQueries(t *testing.T) {
	dir := t.TempDir()
	writer := store.NewWriter(dir)
	future := time.Now().AddDate(0, 0, 3).Format("2006-01-02")
	exams, _ := json.Marshal([]map[string]string{{"courseId": "Q", "courseName": "软件质量", "time": future + " 15:30-17:10"}})
	_, err := writer.Apply(store.Patch{Set: map[string]string{
		model.KeyProfile: `{"studentNumber":"A"}`, model.KeySessionFlag: "true",
		model.KeyExams: string(exams), model.KeyCurrentCourses: `[{"courseId":"Q","courseName":"软件质量","credit":2,"examWay":"平时20%+期末60%+实验20%"}]`,
	}})
	if err != nil {
		t.Fatal(err)
	}
	run := func(args ...string) (string, int) {
		t.Helper()
		out, stderr, code := captureRun(t, ModeCLI, append([]string{"revision", "--data-dir", dir}, args...)...)
		if code != 0 && stderr == "" && !strings.Contains(out, "\"ok\": false") {
			t.Fatal(out, stderr, code)
		}
		return out, code
	}
	out, code := run("--json")
	if code != 0 || !strings.Contains(out, "\"budget\": 180") || !strings.Contains(out, "平时20%+期末60%+实验20%") {
		t.Fatal(out, code)
	}
	if _, code = run("--budget", "90"); code != 0 {
		t.Fatal(code)
	}
	if _, code = run("--course", "Q", "--task-action", "add", "--task-title", "补做黑盒"); code != 0 {
		t.Fatal(code)
	}
	if _, code = run("--course", "Q", "--task-action", "edit", "--task-id", "custom-1", "--task-title", "白盒题", "--minutes", "45"); code != 0 {
		t.Fatal(code)
	}
	if _, code = run("--course", "Q", "--task-action", "complete", "--task-id", "outline", "--minutes", "15", "--expected-done", "0"); code != 0 {
		t.Fatal(code)
	}
	if _, code = run("--course", "Q", "--task-action", "complete", "--task-id", "outline", "--minutes", "15", "--expected-done", "0"); code == 0 {
		t.Fatal("stale action accepted")
	}
	out, code = run()
	if code != 0 || !strings.Contains(out, "每日预算 90 分钟") || !strings.Contains(out, "白盒题") || !strings.Contains(out, "15/60 分钟") {
		t.Fatal(out, code)
	}
	plan, err := writer.LoadRevisionPlan("A")
	if err != nil || plan.Budget != 90 {
		t.Fatal(plan, err)
	}
	for _, r := range plan.Exams {
		if r.Tasks[0].Done != 15 || r.Tasks[3].Minutes != 45 {
			t.Fatal(r)
		}
	}
	if _, _, code = captureRun(t, ModeCLI, "scores", "--budget", "90", "--data-dir", dir); code == 0 {
		t.Fatal("incorrect command accepted revision mutation")
	}
}
