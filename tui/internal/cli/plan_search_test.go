package cli

import (
	"encoding/json"
	"github.com/Glassous/BetterHRBUST/core/model"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestCLIPlanNameSearchShowsCourseAndKeepsRequirement(t *testing.T) {
	dir := t.TempDir()
	data, err := json.Marshal(map[string]string{model.KeySessionFlag: "true", model.KeyPlan: `{"totalRequiredCredits":155,"groups":[{"id":"G","name":"专业必修","requiredCredits":6,"courses":[{"code":"CS207","name":"数据库原理"},{"code":"OS102","name":"操作系统"}]}]}`})
	if err != nil {
		t.Fatal(err)
	}
	if e := os.WriteFile(filepath.Join(dir, "storage.json"), data, 0600); e != nil {
		t.Fatal(e)
	}
	for _, arg := range []string{"数据库", "cs207"} {
		out, stderr, code := captureRun(t, ModeCLI, "plan", "--group", arg, "--data-dir", dir)
		if code != 0 || !strings.Contains(out, "数据库原理") || !strings.Contains(out, "CS207") || strings.Contains(out, "操作系统") || !strings.Contains(out, "155") {
			t.Fatalf("%d %s %s", code, out, stderr)
		}
	}
	out, _, code := captureRun(t, ModeCLI, "plan", "--group", "不存在", "--json", "--data-dir", dir)
	if code != 0 || !strings.Contains(out, `"groups": []`) || !strings.Contains(out, `"totalRequiredCredits": 155`) {
		t.Fatal(code, out)
	}
}
