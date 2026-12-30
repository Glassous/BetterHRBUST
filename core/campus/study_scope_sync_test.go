package campus

import (
	"context"
	"fmt"
	"github.com/Glassous/BetterHRBUST/core/model"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

func TestStudyScopeRequiresBothCompleteTimetables(t *testing.T) {
	handler := fakeCampusHandler(t, strings.ReplaceAll(contextHTML, "year=2025", "year=46"))
	var incomplete atomic.Bool
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/academic/manager/coursearrange/showTimetable.do" {
			handler.ServeHTTP(w, r)
			return
		}
		rows := 6
		if r.URL.Query().Get("sectionType") == "BASE" {
			rows = 12
			if incomplete.Load() {
				rows = 11
			}
		}
		var b strings.Builder
		b.WriteString("<table id='timetable'>")
		for row := 1; row <= rows; row++ {
			b.WriteString("<tr class='infolist_hr_common'><th>节次</th>")
			for day := 1; day <= 7; day++ {
				fmt.Fprintf(&b, "<td id='%d-%d'>%s</td>", day, row, "&nbsp;")
			}
			b.WriteString("</tr>")
		}
		b.WriteString("</table>")
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		fmt.Fprint(w, b.String())
	}))
	defer server.Close()
	now := time.Date(2026, 11, 15, 10, 0, 0, 0, time.FixedZone("HRBUST", 8*3600))
	service := NewService(t.TempDir(), func() time.Time { return now })
	service.client = NewClientAt(service.session, server.URL+"/academic/")
	r := newPatchRecorder()
	service.SetWriter(r.apply)
	if _, err := service.Login(context.Background(), LoginRequest{Username: "2023000001", Password: "pw", Captcha: "1234"}); err != nil {
		t.Fatal(err)
	}
	s := model.NewFromPairs("fixture", r.data)
	if s.VerifiedStudyScopeAt("2026-11-15") != "" {
		t.Fatal("login alone marked timetable complete")
	}
	if _, err := service.Sync(context.Background(), SyncOptions{Account: "2023000001"}); err != nil {
		t.Fatal(err)
	}
	s = model.NewFromPairs("fixture", r.data)
	if s.VerifiedStudyScopeAt("2026-11-15") == "" {
		t.Fatal("both complete empty grids not verified")
	}
	incomplete.Store(true)
	if _, err := service.Sync(context.Background(), SyncOptions{Account: "2023000001"}); err != nil {
		t.Fatal(err)
	}
	s = model.NewFromPairs("fixture", r.data)
	if s.VerifiedStudyScopeAt("2026-11-15") != "" {
		t.Fatal("partial grid retained full-schedule verification")
	}
}
