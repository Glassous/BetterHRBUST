package campus

import (
	"context"
	"encoding/json"
	"fmt"
	"github.com/Glassous/BetterHRBUST/core/store"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"reflect"
	"strconv"
	"strings"
	"sync/atomic"
	"testing"
)

func examHistoryPage(total, current, pages int, ids ...string) string {
	var rows strings.Builder
	for _, id := range ids {
		fmt.Fprintf(&rows, "<tr><td>%s</td><td>课程%s</td><td>2027-01-05 10:10</td><td>A310</td><td>正常考试</td></tr>", id, id)
	}
	if total == 0 {
		rows.WriteString("<tr><td colspan='5'>暂无考试记录</td></tr>")
	}
	return fmt.Sprintf(`<html><head><title>考试安排</title></head><body><table class="datalist">
<tr><th>课程号</th><th>课程名称</th><th>考试时间</th><th>考试地点</th><th>考试性质</th></tr>%s
<tr><td class="classicLookPagingTag" colspan="5"><table><tr><td class="classicLookSummary">共 <b>%d</b> 条，<b>%d</b>/<b>%d</b> 页</td></tr></table></td></tr>
</table></body></html>`, rows.String(), total, current, pages)
}

func TestExamHistorySyncOnlyPublishesCompletePages(t *testing.T) {
	old := `[{"courseId":"old","courseName":"已缓存的旧考试","time":"2026-04-05 09:00","location":"A310","property":"正常考试"}]`
	cases := []struct {
		name, first, second       string
		firstStatus, secondStatus int
		want                      []string
		calls                     int
	}{
		{"complete two pages", examHistoryPage(2, 1, 2, "A"), examHistoryPage(2, 2, 2, "B"), 200, 200, []string{"A", "B"}, 2},
		{"second page fails", examHistoryPage(2, 1, 2, "A"), "maintenance", 200, 503, nil, 2},
		{"second page repeats", examHistoryPage(2, 1, 2, "A"), examHistoryPage(2, 1, 2, "A"), 200, 200, nil, 2},
		{"overlap despite correct page numbers", examHistoryPage(2, 1, 2, "A"), examHistoryPage(2, 2, 2, "A"), 200, 200, nil, 2},
		{"total changes", examHistoryPage(2, 1, 2, "A"), examHistoryPage(3, 2, 2, "B"), 200, 200, nil, 2},
		{"declared count disagrees", examHistoryPage(3, 1, 2, "A"), examHistoryPage(3, 2, 2, "B"), 200, 200, nil, 2},
		{"server error looks like a list", examHistoryPage(1, 1, 1, "A"), "", 503, 200, nil, 1},
		{"unknown HTML", "<html><title>提示信息</title><div id='content_margin'>服务器繁忙</div></html>", "", 200, 200, nil, 1},
		{"uncountable list", examsHTML, "", 200, 200, nil, 1},
		{"malformed exam row", strings.Replace(examHistoryPage(1, 1, 1, "A"), "<td>A310</td><td>正常考试</td>", "", 1), "", 200, 200, nil, 1},
		{"conflicting metadata", examHistoryPage(1, 1, 1, "A") + `<span class="Summary">共2条, 1 / 2页</span>`, "", 200, 200, nil, 1},
		{"too many pages", examHistoryPage(300, 1, 101, "A"), "", 200, 200, nil, 1},
		{"wrong initial page", examHistoryPage(2, 2, 2, "B"), "", 200, 200, nil, 1},
		{"zero summary with records", examHistoryPage(0, 1, 1, "A"), "", 200, 200, nil, 1},
		{"truly empty", examHistoryPage(0, 1, 1), "", 200, 200, []string{}, 1},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			handler := fakeCampusHandler(t, contextHTML)
			var calls, recentCalls atomic.Int32
			server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				switch r.URL.Path {
				case "/academic/manager/examstu/studentQueryAllExam.do":
					calls.Add(1)
					page, _ := strconv.Atoi(r.URL.Query().Get("pagingPageVLID"))
					status, body := tc.firstStatus, tc.first
					if page == 2 {
						status, body = tc.secondStatus, tc.second
					}
					w.Header().Set("Content-Type", "text/html; charset=utf-8")
					w.WriteHeader(status)
					fmt.Fprint(w, body)
				case "/academic/student/exam/index.jsdo":
					recentCalls.Add(1)
					fmt.Fprint(w, examHistoryPage(1, 1, 1, "RECENT"))
				default:
					handler.ServeHTTP(w, r)
				}
			}))
			defer server.Close()
			dir := t.TempDir()
			svc := NewService(dir, nil)
			svc.client = NewClientAt(svc.session, server.URL+"/academic/")
			writer := store.NewWriter(dir)
			if _, err := writer.Apply(store.Patch{Set: map[string]string{KeyExams: old, "fixture-other": "must stay"}}); err != nil {
				t.Fatal(err)
			}
			svc.SetWriter(func(patch Patch) (WriteReport, error) {
				report, err := writer.Apply(store.Patch{Set: patch.Set, Delete: patch.Delete})
				return WriteReport{Written: report.Written, StoragePath: report.Path, BridgePort: report.BridgePort, BridgeError: report.BridgeError}, err
			})
			if _, err := svc.Login(context.Background(), LoginRequest{Username: "2023000001", Password: "pw", Captcha: "1234"}); err != nil {
				t.Fatal(err)
			}
			result, err := svc.Sync(context.Background(), SyncOptions{Account: "2023000001"})
			if err != nil {
				t.Fatalf("other sync modules should continue: %v", err)
			}
			content, err := os.ReadFile(filepath.Join(dir, store.StorageFileName))
			if err != nil {
				t.Fatal(err)
			}
			var saved map[string]string
			if err := json.Unmarshal(content, &saved); err != nil {
				t.Fatal(err)
			}
			if saved["fixture-other"] != "must stay" || saved[KeyScores] == "" {
				t.Fatal("sync must preserve unrelated keys and still refresh successful modules")
			}
			if tc.want == nil {
				if got := saved[KeyExams]; got != old {
					t.Errorf("incomplete result replaced old history: %s", got)
				}
				if list := strings.Join(result.Failures, ";"); !strings.Contains(list, "考试：") {
					t.Errorf("missing explicit exam failure: %v", result.Failures)
				}
			} else {
				var exams []ExamEntry
				if err := json.Unmarshal([]byte(saved[KeyExams]), &exams); err != nil {
					t.Fatal(err)
				}
				ids := []string{}
				for _, exam := range exams {
					ids = append(ids, exam.CourseID)
				}
				if !reflect.DeepEqual(ids, tc.want) {
					t.Errorf("history = %v; want %v", ids, tc.want)
				}
			}
			if calls.Load() != int32(tc.calls) || recentCalls.Load() != 0 {
				t.Errorf("full=%d, recent=%d; want %d full, no destructive recent fallback", calls.Load(), recentCalls.Load(), tc.calls)
			}
		})
	}
}

func TestExamHistoryPublicFixture(t *testing.T) {
	source, err := os.ReadFile("../../android/app/src/test/resources/fixtures/0038-exam.all.html")
	if err != nil {
		t.Fatal(err)
	}
	page := parseExamHistoryPage(string(source))
	if !page.Valid || page.Scope == nil || *page.Scope != (examPagination{31, 1, 4}) || len(page.Exams) != 10 {
		t.Fatalf("published fixture: valid=%v, pagination=%v, records=%d", page.Valid, page.Scope, len(page.Exams))
	}
}
func TestExamHistoryRecognizesUnscheduledRows(t *testing.T) {
	html := strings.ReplaceAll(examHistoryPage(1, 1, 1, "A"), "2027-01-05 10:10", "")
	html = strings.ReplaceAll(html, "A310", "")
	html = strings.ReplaceAll(html, "课程号", "课程代码")
	html = strings.ReplaceAll(html, "考试地点", "考场")
	page := parseExamHistoryPage(html)
	if !page.Valid || len(page.Exams) != 1 || page.Exams[0].Time != "" || page.Exams[0].Location != "" {
		t.Fatal("an exam with unassigned time/room is still a record")
	}
}
