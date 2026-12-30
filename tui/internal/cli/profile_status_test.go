package cli

import (
	"strings"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

func TestProfileCommandDisplaysVerifiedStatusOnly(t *testing.T) {
	dir := t.TempDir()
	for _, tc := range []struct{ raw, want, forbid string }{
		{`{"studentNumber":"synthetic","status":"在籍（注册）"}`, "未记录", "在籍（注册）"},
		{`{"studentNumber":"synthetic","status":"休学","statusKnown":true}`, "休学", "在籍（注册）"},
	} {
		if _, err := store.NewWriter(dir).Apply(store.Patch{Set: map[string]string{
			model.KeySessionFlag: "true", model.KeyProfile: tc.raw, model.KeyScores: `[{"courseId":"SYNTHETIC-COURSE","courseName":"合成课程","score":"100","credit":1}]`}}); err != nil {
			t.Fatal(err)
		}
		out, stderr, code := captureRun(t, ModeCLI, "profile", "--data-dir", dir)
		if code != 0 || !strings.Contains(out, tc.want) || strings.Contains(out, tc.forbid) {
			t.Fatalf("profile code=%d out=%s stderr=%s", code, out, stderr)
		}
	}
}
