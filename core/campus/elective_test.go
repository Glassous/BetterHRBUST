package campus

import "testing"

func TestParseElectiveEntryClosed(t *testing.T) {
	closedHTML := `<html><head><title>错误提示</title></head><body><div id="content_margin">现在不能选课！</div></body></html>`
	meta := ParseElectiveEntry(closedHTML, "http://jwzx.hrbust.edu.cn/academic/manager/electcourse/elective.do")
	if meta.State != ElectiveStateClosed {
		t.Fatalf("expected closed, got %q", meta.State)
	}
	if meta.Message != "现在不能选课！" {
		t.Fatalf("expected closed message, got %q", meta.Message)
	}
}

func TestParseElectiveEntryOpen(t *testing.T) {
	openHTML := `<!DOCTYPE html><html><head><title>选课</title></head><body>
<ul id="navbar">
  <li><a href="javascript:void(0)" name="courseprop" data-prop="2" title="2027春 任选">任选选课</a></li>
</ul>
<script>
var schoolCode = parseInt("1008.0");
var selectCourseTime = "5.0"
var year = "47";
var term = "1";
var student = {"userid":"100001","realname":"测试","username":"2023000001","classid":"28008","studentAreaId":"353"};
var batchMaxnum = parseInt("2.0");
var captchaCode = true;
var showSingleAddBtn = true;
var filterFreeGroupList = "";
filterFreeGroupList = filterFreeGroupList + "194160555,194160556,";
filterFreeGroupList = filterFreeGroupList + "194160557";
$.ajax({ url: "./electiveMgs.do" });
</script></body></html>`

	meta := ParseElectiveEntry(openHTML, "")
	if meta.State != ElectiveStateOpen {
		t.Fatalf("expected open, got %q (%s)", meta.State, meta.Message)
	}
	if meta.Year != "47" || meta.Term != "1" || meta.BatchMaxNum != 2 || !meta.CaptchaRequired {
		t.Fatalf("unexpected meta: %+v", meta)
	}
	if len(meta.OpenTabs) != 1 || meta.OpenTabs[0].Prop != 2 {
		t.Fatalf("unexpected tabs: %+v", meta.OpenTabs)
	}
	if len(meta.FilterFreeGroups) != 3 {
		t.Fatalf("expected 3 filter groups, got %+v", meta.FilterFreeGroups)
	}
}

func TestParseElectiveMessagesFiltersEmptySentinel(t *testing.T) {
	raw := `{
		"stime": "2026-12-26 08:00",
		"etime": "2026-12-28 08:00",
		"area": "0",
		"electiveCreditRuleMemo": "最多选2门",
		"limit": [{"eproperty":"正常考试","creditmax":"3.0","amountmax":"2","courseprop":"任选"}, {}],
		"selectcoursecontrol": [{"prop":"2","courseprop":"任选","remark":"按学分选课"}, {}],
		"finshcourse": {"fcredit":"1.5","fcount":"1"}
	}`
	msg, err := ParseElectiveMessages(raw)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if len(msg.Limits) != 1 || !msg.Limits[0].HasCreditMax || msg.Limits[0].AmountMax != 2 {
		t.Fatalf("unexpected limits: %+v", msg.Limits)
	}
	if len(msg.ControlNotes) != 1 {
		t.Fatalf("expected 1 control note, got %d", len(msg.ControlNotes))
	}
}

func TestParseElectiveJSONPAndFilter(t *testing.T) {
	freeJSONP := `jcallback([
		{"epid":"101","cid":"1","pcourseid":"C1","coursename":"好课A","cseq":"1","cgroupid":"194160555","credit":"1.5","prop":"2","aid":"353","aname":"西区"},
		{"epid":"102","cid":"2","pcourseid":"C2","coursename":"荣成课","cseq":"1","cgroupid":"181299216","credit":"1.5","prop":"2","aid":"353","aname":"西区"},
		{"epid":"103","cid":"3","pcourseid":"C3","coursename":"南区课","cseq":"1","cgroupid":"194160555","credit":"1.5","prop":"2","aid":"712","aname":"南区"},
		{"epid":"104","cid":"4","pcourseid":"C4","coursename":"黑名单课","cseq":"1","cgroupid":"194160555","credit":"1.5","prop":"2","aid":"353","aname":"西区"},
		{"epid":"105","cid":"5","pcourseid":"C5","coursename":"白名单外","cseq":"1","cgroupid":"194160555","credit":"1.5","prop":"2","aid":"353","aname":"西区"}
	]);`
	restJSONP := `jcallback([
		{"prop":"classid","list":[
			{"epid":"104","classid":"28008","status":"1"},
			{"epid":"105","classid":"99999","status":"0"}
		]}
	])`
	free, err := ParseElectiveCoursesJSONP(freeJSONP)
	if err != nil {
		t.Fatalf("free parse error: %v", err)
	}
	rest, err := ParseElectiveRestrictionsJSONP(restJSONP)
	if err != nil {
		t.Fatalf("rest parse error: %v", err)
	}
	ds := BuildElectiveDataset(nil, free, nil, nil, rest)
	meta := ElectiveMeta{
		StudentAreaID:    "353",
		FilterFreeGroups: []string{"194160555"},
		Student:          ElectiveStudentInfo{ClassID: "28008"},
	}
	filtered := FilterElectiveCourses(ds, meta, 2, "", map[string]bool{}, false)
	if len(filtered) != 1 || filtered[0].EPID != "101" {
		t.Fatalf("expected only epid=101, got %+v", filtered)
	}
}

func TestCheckCanDropCourse(t *testing.T) {
	status := ElectiveStatus{IsDel: "1", AdmIsDel: "0"}
	vis := ElectiveVisibleMap{FVisible: "0"}
	course := ElectiveFinishedCourse{Prop: 2, Commitor: "0"}
	if ok, reason := CheckCanDropCourse(status, vis, course); ok || reason == "" {
		t.Fatalf("expected locked drop when isdel=1")
	}
	status.IsDel = "0"
	if ok, reason := CheckCanDropCourse(status, vis, course); !ok {
		t.Fatalf("expected drop allowed, got %q", reason)
	}
}

func TestParseElectiveSubmitResultInnerStatus(t *testing.T) {
	fullFail, err := ParseElectiveSubmitResult(`{ "status":"0", "result": { "type":"2", "status":"1", "pcourseid":"000115MO99N0", "coursename":"测试课程", "epid":"235295232", "message":"课容量已满！" } }`)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if fullFail.Status != 1 {
		t.Fatalf("expected inner failure status=1, got %d", fullFail.Status)
	}
	okRes, err := ParseElectiveSubmitResult(`{ "status":"0", "result": { "type":"1", "status":"0", "pcourseid":"000115PO01W0", "coursename":"测试课程2", "epid":"235365951", "message":"选课成功" } }`)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if okRes.Status != 0 {
		t.Fatalf("expected status=0, got %d", okRes.Status)
	}
}

func TestParseElectiveSessionExpiredTitle(t *testing.T) {
	expired := `<html><head><title>登录信息失效，请重新登录！</title></head><body>登录信息失效，请重新登录！</body></html>`
	meta := ParseElectiveEntry(expired, "")
	if meta.State != ElectiveStateSessionExpired {
		t.Fatalf("expected session_expired, got %q", meta.State)
	}
}
