package campus

import (
	"context"
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"golang.org/x/text/encoding/simplifiedchinese"
)

func TestEvaluationURLValidation(t *testing.T) {
	u, err := EvaluationURL("", "form.jsdo?id=42", "eva/index/resultlist.jsdo")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if u != "http://jwzx.hrbust.edu.cn/academic/eva/index/form.jsdo?id=42" {
		t.Fatalf("got %q", u)
	}

	// 非法外域或跨模块链接拒绝
	for _, bad := range []string{
		"https://example.com/academic/eva/index/form.jsdo",
		"/academic/student/currcourse.jsdo",
		"http://user:pass@jwzx.hrbust.edu.cn/academic/eva/index/form.jsdo",
	} {
		if _, err := EvaluationURL("", bad, "eva/index/form.jsdo"); err == nil {
			t.Fatalf("expected error for %q", bad)
		}
	}

	// 自定义教务站点保持协议与端口
	custom, err := EvaluationURL("https://edu.example.edu.cn:8443/academic/", "http://jwzx.hrbust.edu.cn/academic/eva/index/form.jsdo", "eva/index/resultlist.jsdo")
	// host 不同仍应拒绝，而同 host 协议跟随
	if err == nil {
		t.Fatalf("expected error when switching external host: %s", custom)
	}
	sameCustom, err := EvaluationURL("https://edu.example.edu.cn:8443/academic/", "save.jsdo?x=1", "eva/index/form.jsdo")
	if err != nil || !strings.HasPrefix(sameCustom, "https://edu.example.edu.cn:8443/academic/eva/index/save.jsdo") {
		t.Fatalf("custom base failed: %q, err=%v", sameCustom, err)
	}
}

func TestParseEvaluationTasksAndFindUnique(t *testing.T) {
	html := `<table class="infolist_tab">
		<tr><th>教师</th><th>课程</th><th>状态</th><th>操作</th></tr>
		<tr><td>教师甲</td><td>课程甲</td><td>未评价</td><td><a href="form.jsdo?id=42">评价</a></td></tr>
		<tr><td>教师乙</td><td>课程乙</td><td>已评价</td><td><a href="../stat/resultstat_user.jsdo?id=99">查看结果</a></td></tr>
	</table>`

	tasks, err := ParseEvaluationTasks("", html, "")
	if err != nil {
		t.Fatalf("ParseEvaluationTasks failed: %v", err)
	}
	if len(tasks) != 2 {
		t.Fatalf("len = %d, want 2", len(tasks))
	}
	if !tasks[0].Pending || tasks[0].URL != "http://jwzx.hrbust.edu.cn/academic/eva/index/form.jsdo?id=42" {
		t.Fatalf("tasks[0] = %+v", tasks[0])
	}
	if !tasks[1].Completed || tasks[1].URL != "" || tasks[1].ResultURL != "http://jwzx.hrbust.edu.cn/academic/eva/stat/resultstat_user.jsdo?id=99" {
		t.Fatalf("tasks[1] = %+v", tasks[1])
	}

	// 同教师同课重复出现报错
	if _, _, err := FindUniqueEvaluationTask([]EvaluationTask{tasks[0], tasks[0]}, tasks[0]); err == nil {
		t.Fatalf("expected error on duplicate teacher+course")
	}
	if _, ok, err := FindUniqueEvaluationTask(nil, tasks[0]); err != nil || ok {
		t.Fatalf("expected missing task without error, got ok=%v err=%v", ok, err)
	}
}

func TestParseEvaluationFormAndBuildBody(t *testing.T) {
	questionHTML := `<form method="post" action="save.jsdo?token=a%2Bb%3D">
		<input name="token" type="hidden" value="fresh-token">
		<table>
			<tr><td>1.</td><td>教学态度</td><td>
				<label><input type="radio" name="rating" value="4">优秀</label>
				<label><input type="radio" name="rating" value="3">良好</label>
			</td></tr>
			<tr><td>改进建议</td><td><textarea name="comment" maxlength="20"></textarea></td></tr>
		</table>
	</form>`

	form, err := ParseEvaluationForm("", questionHTML, "eva/index/form.jsdo", "gbk")
	if err != nil {
		t.Fatalf("ParseEvaluationForm failed: %v", err)
	}
	if len(form.Groups) != 1 || form.Groups[0].Question != "教学态度" || len(form.Groups[0].Options) != 2 {
		t.Fatalf("groups = %+v", form.Groups)
	}
	if !strings.HasSuffix(form.Action, "save.jsdo?token=a%2Bb%3D") {
		t.Fatalf("action = %q", form.Action)
	}
	if len(form.Comments) != 1 || form.Comments[0].MaxLength != 20 {
		t.Fatalf("comments = %+v", form.Comments)
	}

	body, err := BuildEvaluationBody(form, EvaluationSettings{Ratings: []int{1}, Comments: []string{"教学建议"}})
	if err != nil {
		t.Fatalf("BuildEvaluationBody failed: %v", err)
	}
	if !strings.Contains(body, "token=fresh-token") || !strings.Contains(body, "rating=3") {
		t.Fatalf("unexpected body: %s", body)
	}
	if !strings.Contains(body, "comment=%BD%CC%D1%A7%BD%A8%D2%E9") {
		t.Fatalf("expected GBK encoded comment, got %s", body)
	}

	// 不支持表单与校验边界
	if _, err := ParseEvaluationForm("", `<form method="get"><input type="radio" name="a" value="1"></form>`, "eva/index/form.jsdo", "gbk"); err == nil {
		t.Fatalf("expected GET form rejection")
	}
	if _, err := ParseEvaluationForm("", `<form method="post" enctype="multipart/form-data"><input type="radio" name="a" value="1"></form>`, "eva/index/form.jsdo", "gbk"); err == nil {
		t.Fatalf("expected multipart rejection")
	}
	if _, err := ParseEvaluationForm("", `<form method="post"><input type="radio" name="a" value="1"><input name="captchaCode"></form>`, "eva/index/form.jsdo", "gbk"); err == nil {
		t.Fatalf("expected captcha form rejection")
	}
	if _, err := BuildEvaluationBody(form, EvaluationSettings{Ratings: []int{-1}, Comments: []string{"建议"}}); err == nil {
		t.Fatalf("expected invalid rating index error")
	}
	if _, err := BuildEvaluationBody(form, EvaluationSettings{Ratings: []int{0}, Comments: []string{" "}}); err == nil {
		t.Fatalf("expected blank comment error")
	}
	if _, err := BuildEvaluationBody(form, EvaluationSettings{Ratings: []int{0}, Comments: []string{strings.Repeat("长", 21)}}); err == nil {
		t.Fatalf("expected maxlength error")
	}
	if _, err := BuildEvaluationBody(form, EvaluationSettings{Ratings: []int{0}, Comments: []string{"建议😀"}}); err == nil {
		t.Fatalf("expected GBK unencodable rune error")
	}

	// 签名对令牌免疫，对题干敏感
	form2 := form
	form2.Fields = []FormField{{Name: "token", Value: "rotated"}}
	if EvaluationSignature(form) != EvaluationSignature(form2) {
		t.Fatalf("signature should ignore hidden field values")
	}
	form3 := form
	form3.Groups = []EvaluationGroup{{Name: "rating", Question: "教学方法", Options: form.Groups[0].Options}}
	if EvaluationSignature(form) == EvaluationSignature(form3) {
		t.Fatalf("signature should detect question change")
	}
}

func TestParseEvaluationResultAndBatchSubmit(t *testing.T) {
	resultHTML := `<table class="infolist_tab"><tr><th>总分</th><th>排名</th></tr><tr><td>96.5</td><td>1</td></tr></table>`
	res, err := ParseEvaluationResult(resultHTML)
	if err != nil || len(res.Headers) != 2 || len(res.Rows) != 1 || res.Rows[0][0] != "96.5" {
		t.Fatalf("ParseEvaluationResult = %+v, err=%v", res, err)
	}

	var done int32
	var gotBody string
	mux := http.NewServeMux()
	mux.HandleFunc("/academic/eva/index/resultlist.jsdo", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		if atomic.LoadInt32(&done) == 0 {
			_, _ = w.Write([]byte(`<table class="infolist_tab"><tr><td>张老师</td><td>高数</td><td>未评价</td><td><a href="form.jsdo?id=1">评</a></td></tr></table>`))
		} else {
			_, _ = w.Write([]byte(`<table class="infolist_tab"><tr><td>张老师</td><td>高数</td><td>已评价</td><td><a href="../stat/resultstat_user.jsdo?id=1">查</a></td></tr></table>`))
		}
	})
	mux.HandleFunc("/academic/eva/index/form.jsdo", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/html; charset=gbk")
		gbkHTML, _ := simplifiedchinese.GBK.NewEncoder().Bytes([]byte(`<form method="post" action="save.jsdo"><input type="hidden" name="token" value="tok99"><table><tr><td>态度</td><td><input id="r1" type="radio" name="r" value="5"><label for="r1">优秀</label></td></tr><tr><td>建议</td><td><textarea name="c"></textarea></td></tr></table></form>`))
		_, _ = w.Write(gbkHTML)
	})
	mux.HandleFunc("/academic/eva/index/save.jsdo", func(w http.ResponseWriter, r *http.Request) {
		raw, _ := io.ReadAll(r.Body)
		gotBody = string(raw)
		atomic.StoreInt32(&done, 1)
		_, _ = w.Write([]byte(`ok`))
	})

	srv := httptest.NewServer(mux)
	defer srv.Close()

	svc := NewService(t.TempDir(), time.Now)
	if err := svc.SetBaseURL(srv.URL); err != nil {
		t.Fatal(err)
	}
	u, _ := url.Parse(srv.URL)
	svc.session.SetCookies(u, []*http.Cookie{{Name: "JSESSIONID", Value: "ok", Path: "/academic"}})

	tasks, err := svc.EvaluationTasks(context.Background())
	if err != nil || len(tasks) != 1 || !tasks[0].Pending {
		t.Fatalf("tasks = %+v, err=%v", tasks, err)
	}
	tpl, err := svc.EvaluationForm(context.Background(), tasks[0].URL)
	if err != nil {
		t.Fatal(err)
	}
	var stages []string
	count, err := svc.SubmitEvaluationBatch(context.Background(), tasks, tpl, EvaluationSettings{
		Ratings:  []int{0},
		Comments: []string{"很好"},
	}, func(_ EvaluationTask, stage string) {
		stages = append(stages, stage)
	})
	if err != nil || count != 1 {
		t.Fatalf("batch count=%d err=%v", count, err)
	}
	if !strings.Contains(gotBody, "token=tok99") || !strings.Contains(gotBody, "r=5") || !strings.Contains(gotBody, "c=%BA%DC%BA%C3") {
		t.Fatalf("submitted body mismatch: %q", gotBody)
	}
	if len(stages) != 2 || stages[0] != "正在提交" || stages[1] != "已完成" {
		t.Fatalf("stages = %v", stages)
	}
}
