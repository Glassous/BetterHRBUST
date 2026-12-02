package campus

import (
	"context"
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"testing"
	"time"
)

func TestParseCourseListAndResult(t *testing.T) {
	html := `<table>
		<tr><th>课程号</th><th>课程名称</th><th>学分</th><th>总学时</th><th>开课院系</th><th>考核方式</th></tr>
		<tr class="PagingTag"><td colspan="6">共 1 页 第 1 页</td></tr>
		<tr>
			<td>071001</td>
			<td><a href="course_detail.jsdo?cid=12345">高等数学&amp;解析</a></td>
			<td>5.5</td>
			<td>88</td>
			<td>理学院</td>
			<td>考试</td>
		</tr>
	</table>`

	res := ParseCourseSearchResult(html)
	if len(res.Items) != 1 {
		t.Fatalf("items len = %d, want 1", len(res.Items))
	}
	got := res.Items[0]
	if got.CID != "12345" || got.Code != "071001" || got.Name != "高等数学&解析" || got.Credit != "5.5" || got.Hours != "88" || got.Department != "理学院" || got.Exam != "考试" {
		t.Fatalf("unexpected course item: %+v", got)
	}

	// 表头列重排仍可准确映射
	reordered := `<table>
		<tr><th>开课院系</th><th>课程名</th><th>任课教师</th><th>学分</th><th>课程代码</th><th>总学时</th></tr>
		<tr><td>计算机</td><td>操作系统</td><td>王老师</td><td>4.0</td><td>081002</td><td>64</td></tr>
	</table>`
	items := ParseCourseList(reordered)
	if len(items) != 1 || items[0].Code != "081002" || items[0].Teacher != "王老师" || items[0].Department != "计算机" {
		t.Fatalf("reordered mapping failed: %+v", items)
	}

	// 提示信息提取
	withNotice := `<table><tr><td>提示信息</td></tr><tr><td>请输入更精确的关键词</td></tr></table>`
	if r := ParseCourseSearchResult(withNotice); r.Notice != "请输入更精确的关键词" || len(r.Items) != 0 {
		t.Fatalf("notice parse failed: %+v", r)
	}
}

func TestParseSkillTestScores(t *testing.T) {
	html := `<table><tr><td>忽略无表头外层表</td></tr></table>
	<table>
		<tr><th>考试科目</th><th>准考证号</th><th>考试时间</th><th>成绩</th></tr>
		<tr><td>大学英语四级</td><td>2301010101</td><td>2025-12</td><td>568</td></tr>
		<tr><td>大学英语六级</td><td>2301010102</td><td>2026-06</td><td>521</td></tr>
	</table>`

	scores := ParseSkillTestScores(html)
	if len(scores.Headers) != 4 || len(scores.Rows) != 2 {
		t.Fatalf("unexpected skill test scores: %+v", scores)
	}
	if scores.Rows[0][0] != "大学英语四级" || scores.Rows[0][3] != "568" {
		t.Fatalf("row[0] = %v", scores.Rows[0])
	}
}

func TestCourseSearchAndSkillTestService(t *testing.T) {
	var gotBody, gotReferer string
	mux := http.NewServeMux()
	mux.HandleFunc("/academic/manager/querycourse/course_list.jsdo", func(w http.ResponseWriter, r *http.Request) {
		raw, _ := io.ReadAll(r.Body)
		gotBody = string(raw)
		gotReferer = r.Header.Get("Referer")
		_, _ = w.Write([]byte(`<table><tr><th>课程号</th><th>课程名</th><th>学分</th><th>总学时</th></tr><tr><td>0801</td><td>编译原理</td><td>3.5</td><td>56</td></tr></table>`))
	})
	mux.HandleFunc("/academic/student/queryscore/skilltestscore.jsdo", func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte(`<table><tr><th>等级考试</th><th>成绩</th></tr><tr><td>NCRE 二级</td><td>合格</td></tr></table>`))
	})

	srv := httptest.NewServer(mux)
	defer srv.Close()

	svc := NewService(t.TempDir(), time.Now)
	if err := svc.SetBaseURL(srv.URL); err != nil {
		t.Fatal(err)
	}
	u, _ := url.Parse(srv.URL)
	svc.session.SetCookies(u, []*http.Cookie{{Name: "JSESSIONID", Value: "ok", Path: "/academic"}})

	if _, err := svc.SearchCourses(context.Background(), "  ", CourseKeywordName); err == nil {
		t.Fatalf("expected empty keyword validation error")
	}

	searchRes, err := svc.SearchCourses(context.Background(), "编译", CourseKeywordName)
	if err != nil || len(searchRes.Items) != 1 || searchRes.Items[0].Name != "编译原理" {
		t.Fatalf("SearchCourses = %+v, err=%v", searchRes, err)
	}
	if !strings.Contains(gotBody, "keyvalue=%B1%E0%D2%EB") || !strings.Contains(gotBody, "depname=%B9%FE%B6%FB%B1%F5%C0%ED%B9%A4%B4%F3%D1%A7") {
		t.Fatalf("expected GBK encoded body, got %s", gotBody)
	}
	if !strings.HasSuffix(gotReferer, "/academic/manager/querycourse/index.jsdo") {
		t.Fatalf("referer = %q", gotReferer)
	}

	skillRes, err := svc.SkillTestScores(context.Background())
	if err != nil || len(skillRes.Rows) != 1 || skillRes.Rows[0][1] != "合格" {
		t.Fatalf("SkillTestScores = %+v, err=%v", skillRes, err)
	}
}
