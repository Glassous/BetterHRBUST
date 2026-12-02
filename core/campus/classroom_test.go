package campus

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func loadAndroidFixture(t *testing.T, name string) string {
	t.Helper()
	path := filepath.Join("..", "..", "android", "app", "src", "test", "resources", "fixtures", name)
	raw, err := os.ReadFile(path)
	if err != nil {
		t.Fatalf("读取测试夹具 %s 失败: %v", path, err)
	}
	return decodeBody(raw, "")
}

func TestParseClassroomQueryOptions_Fixture0042(t *testing.T) {
	html := loadAndroidFixture(t, "0042-classroom.query.html")
	opts := ParseClassroomQueryOptions(html)

	if len(opts.Areas) == 0 {
		t.Fatalf("areas 不应为空")
	}
	if len(opts.Buildings) == 0 {
		t.Fatalf("buildings 不应为空")
	}
	if len(opts.Weeks) != 26 {
		t.Fatalf("weeks = %d, want 26", len(opts.Weeks))
	}
	if opts.Weeks[0].ID != 1 {
		t.Fatalf("weeks[0].ID = %d, want 1", opts.Weeks[0].ID)
	}
	if len(opts.Days) != 7 {
		t.Fatalf("days = %d, want 7", len(opts.Days))
	}
	if opts.Days[0].ID != 1 || opts.Days[0].Name != "周一" {
		t.Fatalf("days[0] = %+v, want {ID:1 Name:周一}", opts.Days[0])
	}
}

func TestParseClassroomDaySchedule_Fixture0043(t *testing.T) {
	html := loadAndroidFixture(t, "0043-classroom.week.html")
	sched := ParseClassroomDaySchedule(html, 1)

	if sched.Semester != "2026秋" {
		t.Fatalf("Semester = %q, want 2026秋", sched.Semester)
	}
	if sched.BuildingName != "西区一号楼" {
		t.Fatalf("BuildingName = %q, want 西区一号楼", sched.BuildingName)
	}
	if sched.Week != 10 || sched.Day != 1 || sched.Date != "11-02" {
		t.Fatalf("meta = week=%d day=%d date=%q", sched.Week, sched.Day, sched.Date)
	}
	if len(sched.Rooms) != 6 {
		t.Fatalf("rooms = %d, want 6", len(sched.Rooms))
	}

	var found665, found4180 bool
	for _, r := range sched.Rooms {
		if r.ID == "665" {
			found665 = true
			if r.Name != "西1-0303" || r.Seats != 224 || r.RoomType != "多媒体教室" {
				t.Fatalf("room 665 = %+v", r)
			}
			if len(r.Occupancy) != 6 {
				t.Fatalf("room 665 occupancy len = %d, want 6", len(r.Occupancy))
			}
			for i, occ := range r.Occupancy {
				if occ.Start != i+1 || occ.Type != "course" || occ.Label != "课程" {
					t.Fatalf("occ[%d] = %+v", i, occ)
				}
				if strings.Contains(occ.Reason, "占用人") {
					t.Fatalf("reason 不应泄露占用人: %q", occ.Reason)
				}
			}
		}
		if r.ID == "4180" {
			found4180 = true
			if len(r.Occupancy) != 0 {
				t.Fatalf("room 4180 应空闲: %+v", r.Occupancy)
			}
		}
	}
	if !found665 || !found4180 {
		t.Fatalf("missing expected rooms: 665=%v 4180=%v", found665, found4180)
	}
}

func TestParseUrupError(t *testing.T) {
	cases := []struct {
		code string
		want string
	}{
		{"-2 2026-11-04 23:20:05 TA1", "查询条件不合法（周次、星期需为有效值）"},
		{"-1 2026-11-04 23:20:05 TA2", "教务会话无效，请重新登录后重试"},
		{"null", "教务未返回数据，请更换筛选条件重试"},
		{"For input string: \"\"", "查询参数为空或格式不正确"},
		{"-99", "教务拒绝了本次查询（返回码 -99）"},
		{"自定义错误提示", "自定义错误提示"},
		{"", "教务系统返回了提示信息页，未取到具体原因"},
	}
	for _, tc := range cases {
		html := `<html><head><title>提示信息</title></head><body><table class="error"><tr><td id="content_margin">` + tc.code + `</td></tr></table></body></html>`
		if !IsUrupErrorPage(html) {
			t.Fatalf("IsUrupErrorPage(%q) = false", tc.code)
		}
		ue := ParseUrupError(html)
		if ue == nil || ue.Message != tc.want {
			t.Fatalf("code=%q got=%+v want=%q", tc.code, ue, tc.want)
		}
	}

	normal := `<html><head><title>教室时间占用</title></head><body><em class="error"></em></body></html>`
	if IsUrupErrorPage(normal) || ParseUrupError(normal) != nil {
		t.Fatalf("普通表单占位符不应误判为 URP 错误页")
	}
}

func TestClassroomServiceCascadingAndWeek(t *testing.T) {
	queryHTML := loadAndroidFixture(t, "0042-classroom.query.html")
	dayHTML := loadAndroidFixture(t, "0043-classroom.week.html")

	mux := http.NewServeMux()
	mux.HandleFunc("/academic/teacher/teachresource/roomschedulequery.jsdo", func(w http.ResponseWriter, r *http.Request) {
		if c, err := r.Cookie("JSESSIONID"); err != nil || c.Value != "ok" {
			_, _ = w.Write([]byte(fakeLoginPage))
			return
		}
		if r.Method == http.MethodPost {
			_ = r.ParseForm()
			if r.PostForm.Get("aid") == "1" {
				_, _ = w.Write([]byte(`<form><select name="aid"><option value="1">西区</option></select><select name="buildingid"><option value="584">西区一号楼</option></select><select name="room"><option value="665">西1-0303</option></select><select name="whichweek"><option value="10">10</option></select><select name="week"><option value="1">周一</option></select></form>`))
				return
			}
		}
		_, _ = w.Write([]byte(queryHTML))
	})
	mux.HandleFunc("/academic/teacher/teachresource/roomschedule_week.jsdo", func(w http.ResponseWriter, r *http.Request) {
		_ = r.ParseForm()
		if r.PostForm.Get("whichweek") == "99" {
			_, _ = w.Write([]byte(`<html><head><title>提示信息</title></head><body><table><tr><td id="content_margin">-2 2026-11-04 23:20:05 TA1</td></tr></table></body></html>`))
			return
		}
		day := r.PostForm.Get("week")
		weekdayNames := map[string]string{"1": "周一", "2": "周二", "3": "周三", "4": "周四", "5": "周五", "6": "周六", "7": "周日"}
		replaced := strings.Replace(dayHTML, "周一(11-02)", weekdayNames[day]+"(11-0"+day+")", 1)
		_, _ = w.Write([]byte(replaced))
	})

	srv := httptest.NewServer(mux)
	defer srv.Close()

	dir := t.TempDir()
	svc := NewService(dir, func() time.Time { return time.Unix(1700000000, 0) })
	if err := svc.SetBaseURL(srv.URL); err != nil {
		t.Fatal(err)
	}

	// 未登录拦截
	if _, err := svc.ClassroomQueryOptions(context.Background()); !errors.Is(err, ErrNoSession) {
		t.Fatalf("expected ErrNoSession, got %v", err)
	}

	// 种下有效会话
	u, err := url.Parse(srv.URL)
	if err != nil {
		t.Fatal(err)
	}
	svc.session.SetCookies(u, []*http.Cookie{{Name: "JSESSIONID", Value: "ok", Path: "/academic"}})

	opts, err := svc.ClassroomQueryOptions(context.Background())
	if err != nil || len(opts.Weeks) != 26 {
		t.Fatalf("ClassroomQueryOptions failed: %v, len=%d", err, len(opts.Weeks))
	}

	buildings, err := svc.ClassroomBuildings(context.Background(), "1")
	if err != nil || len(buildings.Buildings) != 1 || buildings.Buildings[0].ID != "584" {
		t.Fatalf("ClassroomBuildings = %+v, err=%v", buildings, err)
	}

	rooms, err := svc.ClassroomRooms(context.Background(), "1", "584")
	if err != nil || len(rooms.Rooms) != 1 || rooms.Rooms[0].ID != "665" {
		t.Fatalf("ClassroomRooms = %+v, err=%v", rooms, err)
	}

	// URP 错误页拦截
	_, err = svc.ClassroomDaySchedule(context.Background(), "1", "584", 99, 1)
	var ue *UrupError
	if !errors.As(err, &ue) || ue.Code != "-2" {
		t.Fatalf("expected *UrupError(-2), got %v", err)
	}

	// 整周聚合
	weekSched, err := svc.ClassroomWeekSchedule(context.Background(), "1", "584", 10)
	if err != nil {
		t.Fatalf("ClassroomWeekSchedule failed: %v", err)
	}
	if len(weekSched.Days) != 7 || len(weekSched.Rooms) != 6 || len(weekSched.Summaries) != 6 {
		t.Fatalf("unexpected week counts: days=%d rooms=%d summaries=%d", len(weekSched.Days), len(weekSched.Rooms), len(weekSched.Summaries))
	}
	for _, s := range weekSched.Summaries {
		if s.ID == "665" && s.OccupiedCount != 42 {
			t.Fatalf("room 665 occupiedCount = %d, want 42 (6 sections * 7 days)", s.OccupiedCount)
		}
		if s.ID == "4180" && s.OccupiedCount != 0 {
			t.Fatalf("room 4180 occupiedCount = %d, want 0", s.OccupiedCount)
		}
	}
}

func TestEncodeFormGBK(t *testing.T) {
	encoded, err := EncodeFormGBK([]FormField{
		{Name: "comment", Value: "老师认真负责 A+B 100%*._-"},
		{Name: "tag", Value: "好!"},
	})
	if err != nil {
		t.Fatalf("EncodeFormGBK unexpected error: %v", err)
	}
	if !strings.Contains(encoded, "comment=%C0%CF%CA%A6%C8%CF%D5%E6%B8%BA%D4%F0+A%2BB+100%25*._-") {
		t.Fatalf("encoded GBK mismatch: %s", encoded)
	}
	if !strings.HasSuffix(encoded, "&tag=%BA%C3%21") {
		t.Fatalf("expected ! to be percent-encoded uppercase, got %s", encoded)
	}

	if _, err := EncodeFormGBK([]FormField{{Name: "comment", Value: "很棒 😀"}}); err == nil {
		t.Fatalf("expected error for non-GBK rune emoji")
	}
}
