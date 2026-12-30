package campus

import (
	"context"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

func TestLoginKeepsOnlyCurrentAccountCacheAfterLogout(t *testing.T) {
	const target = "2023000001" // fixed fakeCampus fixture
	const other = "2023000002"
	for _, tc := range []struct {
		name, owner  string
		keep, logout bool
	}{
		{"same account relogin", target, true, true},
		{"different account after logout", other, false, true},
		{"different account while signed in", other, false, false},
		{"legacy unknown owner", "", false, true},
	} {
		t.Run(tc.name, func(t *testing.T) {
			srv := fakeCampus(t, contextHTML)
			defer srv.Close()
			dir := t.TempDir()
			service := NewService(dir, time.Now)
			if err := service.SetBaseURL(srv.URL); err != nil {
				t.Fatal(err)
			}
			writer := store.NewWriter(dir)
			write := func(p Patch) (WriteReport, error) {
				got, err := writer.Apply(store.Patch{Set: p.Set, Delete: p.Delete})
				return WriteReport{Written: got.Written, StoragePath: got.Path}, err
			}
			service.SetWriter(write)
			seed := map[string]string{
				KeyScores:                     `[{"courseName":"previous-owned-cache","score":"88"}]`,
				KeyCurrentCourses:             `[{"courseName":"previous-courses"}]`,
				model.KeyCacheEvaluationTasks: `{"savedAt":1,"value":["previous-private-cache"]}`,
				model.KeyTheme:                "dark",
			}
			if tc.owner != "" {
				seed[KeyProfile] = encodeJSON(Profile{StudentNumber: tc.owner})
			}
			if _, err := write(Patch{Set: seed}); err != nil {
				t.Fatal(err)
			}
			service.session.SetStudentNumber(tc.owner)
			if err := service.session.Save(); err != nil {
				t.Fatal(err)
			}
			if tc.logout {
				if err := service.Logout(context.Background()); err != nil {
					t.Fatal(err)
				}
				if service.session.StudentNumber() != "" {
					t.Fatal("logout did not reproduce cleared session owner")
				}
				if !store.ReadSnapshot(dir).HasKey(KeyScores) {
					t.Fatal("logout lost offline cache")
				}
			}
			if _, err := service.Login(context.Background(), LoginRequest{Username: target, Password: "pw", Captcha: "1234"}); err != nil {
				t.Fatal(err)
			}
			snap := store.ReadSnapshot(dir)
			if snap.Profile().StudentNumber != target || snap.HasKey(KeyScores) != tc.keep || snap.HasKey(model.KeyCacheEvaluationTasks) != tc.keep {
				t.Fatal("account ownership mismatch or same-account offline data lost")
			}
			courses := snap.CurrentCourses()
			if len(courses) != 1 || courses[0].CourseName == "previous-courses" {
				t.Fatal("fresh context replaced by Delete on same key")
			}
			if theme, _ := snap.Get(model.KeyTheme); theme != "dark" {
				t.Fatal("visual preferences must survive account switch")
			}
		})
	}
}
