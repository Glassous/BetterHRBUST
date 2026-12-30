package cli

import (
	"strings"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

func TestCLIGradeForecastUsesReadOnlyCache(t *testing.T) {
	dir := t.TempDir()
	writer := store.NewWriter(dir)
	pairs := map[string]string{
		model.KeyProfile: `{"studentNumber":"A"}`, model.KeySessionFlag: "true",
		model.KeyCurrentCourses: `[{"courseId":"Q","courseName":"软件质量","property":"必修","credit":2,"examWay":"平时20%+期末60%+实验20%"}]`,
		model.KeyScores:         `[{"courseId":"B","courseName":"算法","score":"70","property":"必修","credit":3,"passed":true}]`,
	}
	if _, err := writer.Apply(store.Patch{Set: pairs}); err != nil {
		t.Fatal(err)
	}
	run := func(args ...string) (string, int) {
		t.Helper()
		out, errOut, code := captureRun(t, ModeCLI, append([]string{"forecast", "--data-dir", dir}, args...)...)
		return out + errOut, code
	}
	out, code := run("--course", "Q", "--part", "平时=90", "--part", "实验=80", "--target", "80", "--unknown", "期末")
	if code != 0 || !strings.Contains(out, "期末 至少 77 分") {
		t.Fatal(out, code)
	}
	out, code = run("--course", "Q", "--part", "平时=90", "--part", "期末=77", "--part", "实验=80", "--json")
	for _, want := range []string{`"total": 80.2`, `"before": 2`, `"after": 2.408`} {
		if code != 0 || !strings.Contains(out, want) {
			t.Fatal(want, out, code)
		}
	}
	if _, code = run("--course", "Q", "--part", "不存在=80"); code == 0 {
		t.Fatal("unknown component accepted")
	}
	if _, code = run("--course", "Q", "--total", "80"); code == 0 {
		t.Fatal("complete assessment bypassed")
	}
	if got, _ := store.ReadSnapshot(dir).Get(model.KeyScores); got != pairs[model.KeyScores] {
		t.Fatal("score cache mutated")
	}
	if _, err := writer.Apply(store.Patch{Set: map[string]string{model.KeyScores: "null"}}); err != nil {
		t.Fatal(err)
	}
	out, code = run("--course", "Q", "--part", "平时=90", "--part", "期末=77", "--part", "实验=80", "--json")
	if code != 0 || !strings.Contains(out, `"scoresAvailable": false`) || !strings.Contains(out, `"after": null`) {
		t.Fatal(out, code)
	}
}
