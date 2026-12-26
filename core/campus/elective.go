package campus

import (
	"context"
	"crypto/rand"
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"net/url"
	"regexp"
	"strconv"
	"strings"
	"unicode/utf8"

	"golang.org/x/net/html"
)

// ElectiveState 表示选课系统的当前窗口与会话状态。
type ElectiveState string

const (
	ElectiveStateOpen           ElectiveState = "open"
	ElectiveStateClosed         ElectiveState = "closed"
	ElectiveStateTimeout        ElectiveState = "timeout"
	ElectiveStateSessionExpired ElectiveState = "session_expired"
	ElectiveStateVPNExpired     ElectiveState = "vpn_expired"
)

const (
	electiveModulePath     = "accessModule.do"
	electiveModuleID       = "2050"
	electiveMainPath       = "manager/electcourse/elective.do"
	electiveEntryPath      = "student/selectcoursedb/jumppage.jsp"
	electiveStatusPath     = "manager/electcourse/electiveStatus.do"
	electiveMessagesPath   = "manager/electcourse/electiveMgs.do"
	electiveFinishedPath   = "manager/electcourse/findElectiveFinshCourse.do"
	electiveSelectedCID    = "manager/electcourse/findSelectedCidList.do"
	electiveGroupStatPath  = "manager/electcourse/findScheduleGroupStat.do"
	electivePropMsgPath    = "manager/electcourse/findPropCourseMgs.do"
	electiveCourseStatPath = "manager/electcourse/findCourseStatistics.do"
	electiveCapacityPath   = "manager/electcourse/findCoursecapabilityAmount.do"
	electivePreCatalogPath = "manager/electcourse/prefindcc.do"
	electiveCatalogPath    = "manager/electcourse/findcc.do"
	electiveCaptchaPath    = "manager/electcourse/getCaptcha.do"
	electiveCheckCapPath   = "manager/electcourse/checkCaptcha.do"
	electiveAddPath        = "manager/electcourse/electiveSelectCourseAdd.do"
	electiveDropPath       = "manager/electcourse/electiveRemovestusc.do"
)

// ElectiveTab 表示 elective.do 顶栏动态下发的选课属性标签页。
type ElectiveTab struct {
	Prop  int    `json:"prop"` // 0=必修, 1=限选, 2=任选
	Label string `json:"label"`
	Title string `json:"title"`
	SGID  string `json:"sgid,omitempty"`
}

// ElectiveStudentInfo 表示选课页面内嵌的学生属性快照（仅用于客户端限制判定）。
type ElectiveStudentInfo struct {
	UserID            string `json:"userid"`
	RealName          string `json:"realname"`
	Username          string `json:"username"`
	Gender            string `json:"gender"`
	PoliticalStatusID string `json:"politicalStatusId"`
	NationalityID     string `json:"nationalityId"`
	FolkID            string `json:"folkid"`
	ForeignLanguageID string `json:"foreignLanguageId"`
	EntranceTypeID    string `json:"entranceTypeId"`
	TrainingModeID    string `json:"trainingModeId"`
	StuSourceID       string `json:"stusourceId"`
	PostGraduateID    string `json:"postGraduateId"`
	LanguageLevelID   string `json:"languageLevelId"`
	CharacteristicID  string `json:"characteristicId"`
	EnrollTypeID      string `json:"enrollTypeId"`
	ClassTypeID       string `json:"classTypeId"`
	PubClassName      string `json:"pubclassName"`
	ClassID           string `json:"classid"`
	GradeID           string `json:"gradeid"`
	DepartmentID      string `json:"departmentId"`
	MajorID           string `json:"majorId"`
	DirectionID       string `json:"directionId"`
	StudentAreaID     string `json:"studentAreaId"`
}

// ElectiveMeta 描述 elective.do 外壳解析结果（含闭窗文案与页面控制开关）。
type ElectiveMeta struct {
	State                ElectiveState       `json:"state"`
	Message              string              `json:"message,omitempty"`
	Title                string              `json:"title,omitempty"`
	Year                 string              `json:"year,omitempty"`
	Term                 string              `json:"term,omitempty"`
	SchoolCode           int                 `json:"schoolCode,omitempty"`
	BatchMaxNum          int                 `json:"batchMaxNum"`
	TimeoutMinutes       float64             `json:"timeoutMinutes,omitempty"`
	CaptchaRequired      bool                `json:"captchaRequired"`
	ShowSingleAddBtn     bool                `json:"showSingleAddBtn"`
	ShowCourseGroupStat  bool                `json:"showCourseGroupStat"`
	ShowCourseDisplayMsg bool                `json:"showCourseDisplayMsg"`
	FilterFreeGroups     []string            `json:"filterFreeGroups,omitempty"`
	OpenTabs             []ElectiveTab       `json:"openTabs,omitempty"`
	Student              ElectiveStudentInfo `json:"student"`
	StudentAreaID        string              `json:"studentAreaId,omitempty"`
	CrossCampusAllowed   bool                `json:"crossCampusAllowed"`
	CanAdd               bool                `json:"canAdd"`
	CanDropGlobal        bool                `json:"canDropGlobal"`
	AdminCanDrop         bool                `json:"adminCanDrop"`
	HideFullRequired     bool                `json:"hideFullRequired"`
	HideFullFree         bool                `json:"hideFullFree"`
	EntryURL             string              `json:"entryUrl,omitempty"`
}

// ElectiveLimitRule 表示学分/门数上限规则（已剔除空 {} 哨兵）。
type ElectiveLimitRule struct {
	ExamProperty   string  `json:"eproperty"`
	CourseProperty string  `json:"courseprop"`
	CreditMax      float64 `json:"creditMax"`
	HasCreditMax   bool    `json:"hasCreditMax"`
	AmountMax      int     `json:"amountMax"`
	HasAmountMax   bool    `json:"hasAmountMax"`
}

// ElectiveControlNote 表示选课控制说明条目（已剔除空 {} 哨兵）。
type ElectiveControlNote struct {
	Prop           string `json:"prop"`
	CourseProperty string `json:"courseprop"`
	Remark         string `json:"remark"`
}

// ElectiveFinishedSummary 表示 electiveMgs.do 返回的已选学分与门数汇总。
type ElectiveFinishedSummary struct {
	MCredit       string `json:"mcredit"`
	RCredit       string `json:"rcredit"`
	FCredit       string `json:"fcredit"`
	MCount        string `json:"mcount"`
	RCount        string `json:"rcount"`
	FCount        string `json:"fcount"`
	MCreditEarned string `json:"mcreditEarned"`
	RCreditEarned string `json:"rcreditEarned"`
	FCreditEarned string `json:"fcreditEarned"`
	MCountEarned  string `json:"mcountEarned"`
	RCountEarned  string `json:"rcountEarned"`
	FCountEarned  string `json:"fcountEarned"`
}

// ElectiveMessages 表示 electiveMgs.do 解析结果。
type ElectiveMessages struct {
	Phase        string                  `json:"phase"`
	SwitchState  string                  `json:"switchs"`
	SwitchText   string                  `json:"switchTxt"`
	StartTime    string                  `json:"stime"`
	EndTime      string                  `json:"etime"`
	Area         string                  `json:"area"`
	RuleMemo     string                  `json:"electiveCreditRuleMemo"`
	Limits       []ElectiveLimitRule     `json:"limits"`
	ControlNotes []ElectiveControlNote   `json:"controlNotes"`
	Finished     ElectiveFinishedSummary `json:"finished"`
}

// ElectiveStatus 表示 electiveStatus.do 实时控制开关。
type ElectiveStatus struct {
	Status                     int    `json:"status"`
	Message                    string `json:"message,omitempty"`
	RedirectURL                string `json:"url,omitempty"`
	Phase                      string `json:"phase"`
	Switch                     string `json:"switch"`
	IsDel                      string `json:"isdel"`
	CanAdd                     string `json:"canAdd"`
	ShowOverflowCapability     string `json:"showOverflowCapability"`
	ShowOverflowCapabilityFree string `json:"showOverflowCapabilityFree"`
	Area                       string `json:"area"`
	AdmIsDel                   string `json:"adm_isdel"`
	StudentAreaID              string `json:"studentAreaId"`
}

// ElectiveArrangement 表示一门选课课程班的一条上课时间/地点记录。
type ElectiveArrangement struct {
	EPID        string `json:"epid"`
	CRGroupID   string `json:"crgroupid"`
	CRID        string `json:"crid"`
	SectionName string `json:"sectionname"`
	HourDist    string `json:"hname"`
	RoomName    string `json:"rname"`
	Weeks       string `json:"weeks"`
}

// ElectiveTeacher 表示 Schoolteaching.json 的任课教师记录。
type ElectiveTeacher struct {
	EPID     string `json:"epid"`
	Director string `json:"director"`
	UserID   string `json:"userid"`
	Username string `json:"username"`
	RealName string `json:"realname"`
}

// ElectiveCapacity 表示实时课容量与余量（findCoursecapabilityAmount.do）。
type ElectiveCapacity struct {
	EPID             string `json:"epid"`
	CourseCapability int    `json:"courseCapability"`
	Amount           int    `json:"amount"`
	RemainCapability int    `json:"remainCapability"`
}

// ElectiveCourse 表示一门可选课程班（已合并安排、教师与实时容量）。
type ElectiveCourse struct {
	EPID             string                `json:"epid"`
	CRGroupID        string                `json:"crgroupid"`
	CID              string                `json:"cid"`
	PCourseID        string                `json:"pcourseid"`
	CourseName       string                `json:"coursename"`
	CSeq             string                `json:"cseq"`
	Alias            string                `json:"alias"`
	ScheduleGroup    string                `json:"schedulegroupname"`
	CGroupID         string                `json:"cgroupid"`
	Credit           float64               `json:"credit"`
	Prop             int                   `json:"prop"`
	DepName          string                `json:"depname"`
	AreaID           string                `json:"aid"`
	AreaName         string                `json:"aname"`
	TeacherNames     string                `json:"teachernames"`
	Teachers         []string              `json:"teachers,omitempty"`
	Classes          string                `json:"classes"`
	ExamManner       string                `json:"exammanner"`
	CourseDemand     string                `json:"coursedemand"`
	ReferenceBook    string                `json:"referencebook"`
	Restriction      string                `json:"restriction"`
	Memo             string                `json:"memo"`
	Arrangements     []ElectiveArrangement `json:"arrangements,omitempty"`
	HasCapacity      bool                  `json:"hasCapacity"`
	CourseCapability int                   `json:"courseCapability"`
	Amount           int                   `json:"amount"`
	RemainCapability int                   `json:"remainCapability"`
	AlreadyTaken     bool                  `json:"alreadyTaken"`
	IsOnline         bool                  `json:"isOnline"`
}

// ElectiveRestrictRule 表示 ScStuCourseFreeRestrict.json 的一条限制规则。
type ElectiveRestrictRule struct {
	Prop  string             `json:"prop"`
	CIDs  []ElectiveKVRule   `json:"cids"`
	EPIDs []ElectiveKVRule   `json:"epids"`
	List  []ElectiveClassRef `json:"list"`
}

// ElectiveKVRule 表示按 cid/epid 的学生属性白名单约束。
type ElectiveKVRule struct {
	ID  string `json:"id"`
	Val string `json:"val"`
}

// ElectiveClassRef 表示 classid 级别的黑/白名单记录（status=0 仅限，status=1 排除）。
type ElectiveClassRef struct {
	EPID    string `json:"epid"`
	ClassID string `json:"classid"`
	Status  string `json:"status"`
}

// ElectiveFinishedCourse 表示已选课程列表中的一门课（findElectiveFinshCourse.do）。
type ElectiveFinishedCourse struct {
	ScoreID        string                `json:"scoreid"`
	EPID           string                `json:"epid"`
	CRGroupID      string                `json:"crgroupId"`
	CID            string                `json:"cid"`
	PCourseID      string                `json:"pcourseid"`
	CourseName     string                `json:"coursename"`
	CSeq           string                `json:"cseq"`
	Alias          string                `json:"alias"`
	Credit         string                `json:"credit"`
	Prop           int                   `json:"prop"`
	CourseProp     string                `json:"courseprop"`
	ExamManner     string                `json:"exammanner"`
	Commitor       string                `json:"commitor"`
	EPDel          string                `json:"epdel"`
	Teachers       []string              `json:"teachers,omitempty"`
	Arrangements   []ElectiveArrangement `json:"arrangements,omitempty"`
	CanDrop        bool                  `json:"canDrop"`
	DropLockReason string                `json:"dropLockReason,omitempty"`
}

// ElectiveVisibleMap 表示各属性是否允许退课。
type ElectiveVisibleMap struct {
	MVisible string `json:"mVisible"`
	RVisible string `json:"rVisible"`
	FVisible string `json:"fVisible"`
}

// ElectiveFinishedResult 表示已选课程接口返回。
type ElectiveFinishedResult struct {
	Status     int                      `json:"status"`
	Message    string                   `json:"message,omitempty"`
	Courses    []ElectiveFinishedCourse `json:"courses"`
	VisibleMap ElectiveVisibleMap       `json:"visibleMap"`
}

// ElectiveGroupStat 表示课组统计面板条目。
type ElectiveGroupStat struct {
	Name      string  `json:"name"`
	ReqCredit float64 `json:"reqCredit"`
	Credit    float64 `json:"credit"`
	ReqAmount int     `json:"reqAmount"`
	Count     int     `json:"count"`
}

// ElectiveGroupStatResult 表示课组统计面板返回值。
type ElectiveGroupStatResult struct {
	Status  int                 `json:"status"`
	Message string              `json:"message,omitempty"`
	List    []ElectiveGroupStat `json:"list"`
	Memo    string              `json:"memo"`
}

// ElectiveCourseStat 表示 findCourseStatistics.do 的通识修读情况。
type ElectiveCourseStat struct {
	CourseGroupID   int64   `json:"courseGroupId"`
	CourseGroupName string  `json:"courseGroupName"`
	Prop            int     `json:"prop"`
	ReqCredit       float64 `json:"reqCredit"`
	ReqAmount       int     `json:"reqAmount"`
	PassedCredit    float64 `json:"passedCredit"`
	PassedAmount    int     `json:"passedAmount"`
}

// ElectivePropMessages 表示 findPropCourseMgs.do 返回值。
type ElectivePropMessages struct {
	RuleCredits   []ElectiveLimitRule `json:"ruleCredits"`
	RuleAmounts   []ElectiveLimitRule `json:"ruleAmounts"`
	NotRuleCredit string              `json:"notRuleCredit"`
	NotRuleCount  string              `json:"notRuleCount"`
}

// ElectiveCatalogItem 表示全校开课查询（findcc.do）的单条记录。
type ElectiveCatalogItem struct {
	EPID       string `json:"epid"`
	CID        string `json:"cid"`
	CourseCode string `json:"courseCode"`
	Seq        string `json:"seq"`
	CourseName string `json:"courseName"`
	Credit     string `json:"credit"`
	Property   string `json:"property"`
	Department string `json:"department"`
	Campus     string `json:"campus"`
	Limit      string `json:"limit"`
	ExamManner string `json:"examManner"`
	Alias      string `json:"alias"`
	Capacity   string `json:"capacity"`
	Amount     string `json:"amount"`
}

// ElectiveCatalogResult 表示全校开课查询分页结果。
type ElectiveCatalogResult struct {
	Title       string                `json:"title"`
	Departments []NamedOption         `json:"departments"`
	Items       []ElectiveCatalogItem `json:"items"`
	Total       int                   `json:"total"`
	Page        int                   `json:"page"`
	TotalPages  int                   `json:"totalPages"`
}

// ElectiveSubmitItemResult 表示单门课程提交选课的结果。
type ElectiveSubmitItemResult struct {
	EPID       string `json:"epid,omitempty"`
	CourseName string `json:"coursename,omitempty"`
	Status     int    `json:"status"`
	Message    string `json:"message"`
}

// ElectiveSubmitResult 表示选课/退课提交接口的统一返回值。
type ElectiveSubmitResult struct {
	Status  int                        `json:"status"`
	Message string                     `json:"message"`
	Items   []ElectiveSubmitItemResult `json:"items,omitempty"`
}

// ElectiveOverview 表示选课页首屏所需的全部状态数据（开窗或闭窗均可安全返回）。
type ElectiveOverview struct {
	Meta         ElectiveMeta           `json:"meta"`
	Status       ElectiveStatus         `json:"status"`
	Messages     ElectiveMessages       `json:"messages"`
	Finished     ElectiveFinishedResult `json:"finished"`
	SelectedCIDs map[string]bool        `json:"selectedCids"`
	GroupStats   []ElectiveGroupStat    `json:"groupStats,omitempty"`
	GroupMemo    string                 `json:"groupMemo,omitempty"`
	CourseStats  []ElectiveCourseStat   `json:"courseStats,omitempty"`
	PropMessages *ElectivePropMessages  `json:"propMessages,omitempty"`
}

// ElectiveDataset 表示已缓存的选课静态 JSONP 数据集（便于只刷容量）。
type ElectiveDataset struct {
	StudentCourses []ElectiveCourse        `json:"studentCourses"`
	FreeCourses    []ElectiveCourse        `json:"freeCourses"`
	Arrangements   []ElectiveArrangement   `json:"arrangements"`
	Teachers       []ElectiveTeacher       `json:"teachers"`
	Restrictions   []ElectiveRestrictRule  `json:"restrictions"`
	ArrByEPID      map[string][]ElectiveArrangement
	ArrByCRGroup   map[string][]ElectiveArrangement
	TeachersByEPID map[string][]string
}

var (
	electiveTitleRe       = regexp.MustCompile(`(?is)<title[^>]*>([\s\S]*?)</title>`)
	electiveClosedTextRe  = regexp.MustCompile(`现在不能选课|不在选课时间|选课未开始|选课已结束|不能进行选课|非选课时间`)
	electiveTimeoutTextRe = regexp.MustCompile(`选课已超时|请重新登录|登录信息失效`)
	electiveVarStrRe      = func(name string) *regexp.Regexp {
		return regexp.MustCompile(`(?m)\bvar\s+` + regexp.QuoteMeta(name) + `\s*=\s*(?:parseInt\(\s*)?["']([^"']*)["']`)
	}
	electiveVarBoolRe = func(name string) *regexp.Regexp {
		return regexp.MustCompile(`(?m)\bvar\s+` + regexp.QuoteMeta(name) + `\s*=\s*(true|false)\b`)
	}
	electiveStudentJSONRe = regexp.MustCompile(`(?m)\bvar\s+student\s*=\s*(\{[^\n;]*\})\s*;`)
	electiveFilterGrpRe   = regexp.MustCompile(`filterFreeGroupList\s*\+\s*["']([^"']+)["']`)
	electiveJSONPRe       = regexp.MustCompile(`(?s)^\s*[a-zA-Z_$][\w$]*\s*\((.*)\)\s*;?\s*$`)
	electivePagingSumRe   = regexp.MustCompile(`共\s*<b>\s*(\d+)\s*</b>\s*条[，,]\s*<b>\s*(\d+)\s*</b>\s*/\s*<b>\s*(\d+)\s*</b>\s*页`)
	electiveCIDParamRe    = regexp.MustCompile(`(?i)[?&]cid=(\d+)`)
	electiveEPIDAttrRe    = regexp.MustCompile(`data-epid=["']?(\d+)`)
	electiveEPIDParamRe   = regexp.MustCompile(`(?i)[?&]epid=(\d+)`)
)

// decodeElectiveUTF8 优先将响应原始字节按 UTF-8 解码（tmpfile/*.json 无 charset 声明但实为 UTF-8）。
func decodeElectiveUTF8(resp *Response) string {
	if resp == nil {
		return ""
	}
	if len(resp.Body) > 0 && utf8.Valid(resp.Body) {
		return string(resp.Body)
	}
	return resp.HTML
}

// ParseElectiveEntry 解析 manager/electcourse/elective.do 响应，兼容开窗外壳、闭窗「现在不能选课！」与会话失效。
func ParseElectiveEntry(rawHTML, entryURL string) ElectiveMeta {
	meta := ElectiveMeta{
		State:            ElectiveStateOpen,
		BatchMaxNum:      1,
		CaptchaRequired:  true,
		ShowSingleAddBtn: true,
		EntryURL:         entryURL,
	}
	cleaned := strings.TrimSpace(rawHTML)
	if cleaned == "" {
		meta.State = ElectiveStateClosed
		meta.Message = "选课页面返回空内容，请稍后重试或前往教务原站确认"
		return meta
	}
	if isLoginPage(cleaned) {
		meta.State = ElectiveStateSessionExpired
		meta.Message = "教务会话已失效，请重新登录"
		return meta
	}
	title := ""
	if m := electiveTitleRe.FindStringSubmatch(cleaned); len(m) == 2 {
		title = collapseSpace(decodeEntities(m[1]))
	}
	meta.Title = title

	visible := extractVisibleBodyText(cleaned)
	if electiveTimeoutTextRe.MatchString(visible) && !strings.Contains(cleaned, "electiveMgs.do") {
		meta.State = ElectiveStateSessionExpired
		meta.Message = firstNonEmpty(visible, "选课会话已超时，请重新登录")
		return meta
	}
	if (title == "错误提示" || title == "提示信息" || electiveClosedTextRe.MatchString(visible)) &&
		!strings.Contains(cleaned, "electiveMgs.do") {
		meta.State = ElectiveStateClosed
		msg := extractURPErrorText(cleaned)
		if msg == "" {
			msg = visible
		}
		if msg == "" {
			msg = "现在不能选课！"
		}
		meta.Message = msg
		return meta
	}

	if v := matchFirst(electiveVarStrRe("year"), cleaned); v != "" {
		meta.Year = v
	}
	if v := matchFirst(electiveVarStrRe("term"), cleaned); v != "" {
		meta.Term = v
	}
	if v := matchFirst(electiveVarStrRe("schoolCode"), cleaned); v != "" {
		if f, err := strconv.ParseFloat(v, 64); err == nil {
			meta.SchoolCode = int(f)
		}
	}
	if v := matchFirst(electiveVarStrRe("batchMaxnum"), cleaned); v != "" {
		if f, err := strconv.ParseFloat(v, 64); err == nil && int(f) > 0 {
			meta.BatchMaxNum = int(f)
		}
	}
	if v := matchFirst(electiveVarStrRe("selectCourseTime"), cleaned); v != "" {
		if f, err := strconv.ParseFloat(v, 64); err == nil && f > 0 {
			meta.TimeoutMinutes = f
		}
	}
	if v := matchFirst(electiveVarBoolRe("captchaCode"), cleaned); v != "" {
		meta.CaptchaRequired = v == "true"
	}
	if v := matchFirst(electiveVarBoolRe("showSingleAddBtn"), cleaned); v != "" {
		meta.ShowSingleAddBtn = v == "true"
	}
	if v := matchFirst(electiveVarBoolRe("showCourseGroupStat"), cleaned); v != "" {
		meta.ShowCourseGroupStat = v == "true"
	}
	if v := matchFirst(electiveVarBoolRe("showCourseDisplayMgs"), cleaned); v != "" {
		meta.ShowCourseDisplayMsg = v == "true"
	}
	if v := matchFirst(electiveVarStrRe("area"), cleaned); v != "" {
		meta.CrossCampusAllowed = v == "1"
	}
	if v := matchFirst(electiveVarStrRe("canAdd"), cleaned); v != "" {
		meta.CanAdd = v == "0"
	}
	if v := matchFirst(electiveVarStrRe("isdel"), cleaned); v != "" {
		meta.CanDropGlobal = v == "0"
	}
	if v := matchFirst(electiveVarStrRe("adm_isdel"), cleaned); v != "" {
		meta.AdminCanDrop = v == "1"
	}

	if m := electiveStudentJSONRe.FindStringSubmatch(cleaned); len(m) == 2 {
		_ = json.Unmarshal([]byte(m[1]), &meta.Student)
		meta.StudentAreaID = meta.Student.StudentAreaID
	}

	// 解析 filterFreeGroupList
	groupSet := map[string]bool{}
	for _, gm := range electiveFilterGrpRe.FindAllStringSubmatch(cleaned, -1) {
		for _, part := range strings.Split(gm[1], ",") {
			id := strings.TrimSpace(part)
			if id != "" && !groupSet[id] {
				groupSet[id] = true
				meta.FilterFreeGroups = append(meta.FilterFreeGroups, id)
			}
		}
	}

	// 动态解析顶栏开放的选课 tab（必修=0 / 限选=1 / 任选=2）
	if doc, err := parseHTML(cleaned); err == nil {
		for _, a := range queryAll(doc, "#navbar a[name='courseprop']") {
			propStr := strings.TrimSpace(attrOf(a, "data-prop"))
			prop, err := strconv.Atoi(propStr)
			if err != nil {
				continue
			}
			label := collapseSpace(decodeEntities(nodeText(a)))
			tabTitle := collapseSpace(decodeEntities(attrOf(a, "title")))
			sgid := strings.TrimSpace(attrOf(a, "data-sgid"))
			meta.OpenTabs = append(meta.OpenTabs, ElectiveTab{
				Prop:  prop,
				Label: label,
				Title: tabTitle,
				SGID:  sgid,
			})
		}
	}

	return meta
}

func extractVisibleBodyText(rawHTML string) string {
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return collapseSpace(htmlTagStripRe.ReplaceAllString(rawHTML, " "))
	}
	body := queryFirst(doc, "body")
	if body == nil {
		return collapseSpace(nodeText(doc))
	}
	var sb strings.Builder
	var walk func(*html.Node)
	walk = func(n *html.Node) {
		if n.Type == html.ElementNode {
			tag := strings.ToLower(n.Data)
			if tag == "script" || tag == "style" || tag == "noscript" {
				return
			}
		}
		if n.Type == html.TextNode {
			sb.WriteString(n.Data)
			sb.WriteByte(' ')
		}
		for c := n.FirstChild; c != nil; c = c.NextSibling {
			walk(c)
		}
	}
	walk(body)
	return collapseSpace(decodeEntities(sb.String()))
}

func extractURPErrorText(rawHTML string) string {
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return ""
	}
	for _, sel := range []string{"#content_margin", "td.content", "p", "div"} {
		if n := queryFirst(doc, sel); n != nil {
			txt := collapseSpace(decodeEntities(nodeText(n)))
			if txt != "" && !strings.Contains(txt, "返回") && len(txt) <= 240 {
				return txt
			}
		}
	}
	return ""
}

func firstNonEmpty(values ...string) string {
	for _, v := range values {
		if t := strings.TrimSpace(v); t != "" {
			return t
		}
	}
	return ""
}

func matchFirst(re *regexp.Regexp, s string) string {
	m := re.FindStringSubmatch(s)
	if len(m) >= 2 {
		return strings.TrimSpace(m[1])
	}
	return ""
}

// ParseElectiveStatus 解析 electiveStatus.do JSON。
func ParseElectiveStatus(raw string) (ElectiveStatus, error) {
	var envelope struct {
		Status  flexIntString `json:"status"`
		Message string        `json:"message"`
		URL     string        `json:"url"`
		Datas   struct {
			Phase                      flexStr `json:"phase"`
			Switch                     flexStr `json:"switch"`
			IsDel                      flexStr `json:"isdel"`
			CanAdd                     flexStr `json:"canAdd"`
			ShowOverflowCapability     flexStr `json:"showOverflowCapability"`
			ShowOverflowCapabilityFree flexStr `json:"showOverflowCapabilityFree"`
			Area                       flexStr `json:"area"`
			AdmIsDel                   flexStr `json:"adm_isdel"`
			StudentAreaID              flexStr `json:"studentAreaId"`
		} `json:"datas"`
	}
	if err := json.Unmarshal([]byte(strings.TrimSpace(raw)), &envelope); err != nil {
		return ElectiveStatus{}, fmt.Errorf("解析选课状态失败：%w", err)
	}
	return ElectiveStatus{
		Status:                     envelope.Status.Int(),
		Message:                    strings.TrimSpace(envelope.Message),
		RedirectURL:                strings.TrimSpace(envelope.URL),
		Phase:                      string(envelope.Datas.Phase),
		Switch:                     string(envelope.Datas.Switch),
		IsDel:                      string(envelope.Datas.IsDel),
		CanAdd:                     string(envelope.Datas.CanAdd),
		ShowOverflowCapability:     string(envelope.Datas.ShowOverflowCapability),
		ShowOverflowCapabilityFree: string(envelope.Datas.ShowOverflowCapabilityFree),
		Area:                       string(envelope.Datas.Area),
		AdmIsDel:                   string(envelope.Datas.AdmIsDel),
		StudentAreaID:              string(envelope.Datas.StudentAreaID),
	}, nil
}

// ParseElectiveMessages 解析 electiveMgs.do JSON（自动过滤数组尾随空对象 {}）。
func ParseElectiveMessages(raw string) (ElectiveMessages, error) {
	var rawObj struct {
		Phase       flexStr           `json:"phase"`
		Switchs     flexStr           `json:"switchs"`
		SwitchTxt   flexStr           `json:"switchTxt"`
		Stime       flexStr           `json:"stime"`
		Etime       flexStr           `json:"etime"`
		Area        flexStr           `json:"area"`
		RuleMemo    flexStr           `json:"electiveCreditRuleMemo"`
		Limit       []json.RawMessage `json:"limit"`
		Control     []json.RawMessage `json:"selectcoursecontrol"`
		FinshCourse struct {
			MCredit       flexStr `json:"mcredit"`
			RCredit       flexStr `json:"rcredit"`
			FCredit       flexStr `json:"fcredit"`
			MCount        flexStr `json:"mcount"`
			RCount        flexStr `json:"rcount"`
			FCount        flexStr `json:"fcount"`
			MCreditEarned flexStr `json:"mcreditEarned"`
			RCreditEarned flexStr `json:"rcreditEarned"`
			FCreditEarned flexStr `json:"fcreditEarned"`
			MCountEarned  flexStr `json:"mcountEarned"`
			RCountEarned  flexStr `json:"rcountEarned"`
			FCountEarned  flexStr `json:"fcountEarned"`
		} `json:"finshcourse"`
	}
	if err := json.Unmarshal([]byte(strings.TrimSpace(raw)), &rawObj); err != nil {
		return ElectiveMessages{}, fmt.Errorf("解析选课提示信息失败：%w", err)
	}
	out := ElectiveMessages{
		Phase:       string(rawObj.Phase),
		SwitchState: string(rawObj.Switchs),
		SwitchText:  string(rawObj.SwitchTxt),
		StartTime:   string(rawObj.Stime),
		EndTime:     string(rawObj.Etime),
		Area:        string(rawObj.Area),
		RuleMemo:    string(rawObj.RuleMemo),
		Finished: ElectiveFinishedSummary{
			MCredit:       string(rawObj.FinshCourse.MCredit),
			RCredit:       string(rawObj.FinshCourse.RCredit),
			FCredit:       string(rawObj.FinshCourse.FCredit),
			MCount:        string(rawObj.FinshCourse.MCount),
			RCount:        string(rawObj.FinshCourse.RCount),
			FCount:        string(rawObj.FinshCourse.FCount),
			MCreditEarned: string(rawObj.FinshCourse.MCreditEarned),
			RCreditEarned: string(rawObj.FinshCourse.RCreditEarned),
			FCreditEarned: string(rawObj.FinshCourse.FCreditEarned),
			MCountEarned:  string(rawObj.FinshCourse.MCountEarned),
			RCountEarned:  string(rawObj.FinshCourse.RCountEarned),
			FCountEarned:  string(rawObj.FinshCourse.FCountEarned),
		},
	}
	for _, entry := range rawObj.Limit {
		var item struct {
			EProperty  flexStr `json:"eproperty"`
			CourseProp flexStr `json:"courseprop"`
			CreditMax  flexStr `json:"creditmax"`
			AmountMax  flexStr `json:"amountmax"`
		}
		if json.Unmarshal(entry, &item) != nil {
			continue
		}
		if item.EProperty == "" && item.CourseProp == "" && item.CreditMax == "" && item.AmountMax == "" {
			continue
		}
		rule := ElectiveLimitRule{
			ExamProperty:   string(item.EProperty),
			CourseProperty: string(item.CourseProp),
		}
		if item.CreditMax != "" {
			if f, err := strconv.ParseFloat(string(item.CreditMax), 64); err == nil {
				rule.CreditMax = f
				rule.HasCreditMax = true
			}
		}
		if item.AmountMax != "" {
			if f, err := strconv.ParseFloat(string(item.AmountMax), 64); err == nil {
				rule.AmountMax = int(f)
				rule.HasAmountMax = true
			}
		}
		out.Limits = append(out.Limits, rule)
	}
	for _, entry := range rawObj.Control {
		var item struct {
			Prop       flexStr `json:"prop"`
			CourseProp flexStr `json:"courseprop"`
			Remark     flexStr `json:"remark"`
		}
		if json.Unmarshal(entry, &item) != nil {
			continue
		}
		if item.Prop == "" && item.CourseProp == "" && item.Remark == "" {
			continue
		}
		out.ControlNotes = append(out.ControlNotes, ElectiveControlNote{
			Prop:           string(item.Prop),
			CourseProperty: string(item.CourseProp),
			Remark:         string(item.Remark),
		})
	}
	return out, nil
}

// ParseElectiveJSONP 剥离 jcallback(...) 包装层并返回纯净 JSON 字符串。
func ParseElectiveJSONP(raw string) ([]byte, error) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return []byte("[]"), nil
	}
	if strings.HasPrefix(trimmed, "[") || strings.HasPrefix(trimmed, "{") {
		return []byte(trimmed), nil
	}
	if m := electiveJSONPRe.FindStringSubmatch(trimmed); len(m) == 2 {
		return []byte(strings.TrimSpace(m[1])), nil
	}
	return nil, errors.New("选课 JSONP 数据格式不符")
}

// ParseElectiveCoursesJSONP 解析课程列表 JSONP（s<uid>.json 或 ScStuCourseFreeList.json）。
func ParseElectiveCoursesJSONP(raw string) ([]ElectiveCourse, error) {
	data, err := ParseElectiveJSONP(raw)
	if err != nil {
		return nil, err
	}
	var rawList []struct {
		EPID              flexStr `json:"epid"`
		CRGroupID         flexStr `json:"crgroupid"`
		CID               flexStr `json:"cid"`
		PCourseID         flexStr `json:"pcourseid"`
		CourseName        flexStr `json:"coursename"`
		CSeq              flexStr `json:"cseq"`
		Alias             flexStr `json:"alias"`
		ScheduleGroupName flexStr `json:"schedulegroupname"`
		CGroupID          flexStr `json:"cgroupid"`
		Credit            flexStr `json:"credit"`
		Prop              flexStr `json:"prop"`
		DepName           flexStr `json:"depname"`
		AID               flexStr `json:"aid"`
		AName             flexStr `json:"aname"`
		TeacherNames      flexStr `json:"teachernames"`
		Classes           flexStr `json:"classes"`
		ExamManner        flexStr `json:"exammanner"`
		CourseDemand      flexStr `json:"coursedemand"`
		ReferenceBook     flexStr `json:"referencebook"`
		Restriction       flexStr `json:"restriction"`
		Memo              flexStr `json:"memo"`
	}
	if err := json.Unmarshal(data, &rawList); err != nil {
		return nil, fmt.Errorf("解析可选课程列表失败：%w", err)
	}
	out := make([]ElectiveCourse, 0, len(rawList))
	for _, r := range rawList {
		if r.EPID == "" && r.CourseName == "" {
			continue
		}
		credit, _ := strconv.ParseFloat(strings.TrimSpace(string(r.Credit)), 64)
		prop, _ := strconv.Atoi(strings.TrimSpace(string(r.Prop)))
		name := string(r.CourseName)
		out = append(out, ElectiveCourse{
			EPID:          string(r.EPID),
			CRGroupID:     string(r.CRGroupID),
			CID:           string(r.CID),
			PCourseID:     string(r.PCourseID),
			CourseName:    name,
			CSeq:          string(r.CSeq),
			Alias:         string(r.Alias),
			ScheduleGroup: string(r.ScheduleGroupName),
			CGroupID:      string(r.CGroupID),
			Credit:        credit,
			Prop:          prop,
			DepName:       string(r.DepName),
			AreaID:        string(r.AID),
			AreaName:      string(r.AName),
			TeacherNames:  string(r.TeacherNames),
			Classes:       string(r.Classes),
			ExamManner:    string(r.ExamManner),
			CourseDemand:  string(r.CourseDemand),
			ReferenceBook: string(r.ReferenceBook),
			Restriction:   string(r.Restriction),
			Memo:          string(r.Memo),
			IsOnline:      strings.Contains(name, "网络") || strings.Contains(string(r.TeacherNames), "chaoxing.com"),
		})
	}
	return out, nil
}

// ParseElectiveArrangementsJSONP 解析 ScCourseArrangementList.json。
func ParseElectiveArrangementsJSONP(raw string) ([]ElectiveArrangement, error) {
	data, err := ParseElectiveJSONP(raw)
	if err != nil {
		return nil, err
	}
	var rawList []struct {
		EPID        flexStr `json:"epid"`
		CRGroupID   flexStr `json:"crgroupid"`
		CRID        flexStr `json:"crid"`
		SectionName flexStr `json:"sectionname"`
		HName       flexStr `json:"hname"`
		RName       flexStr `json:"rname"`
		Weeks       flexStr `json:"weeks"`
	}
	if err := json.Unmarshal(data, &rawList); err != nil {
		return nil, fmt.Errorf("解析课程安排失败：%w", err)
	}
	out := make([]ElectiveArrangement, 0, len(rawList))
	for _, r := range rawList {
		if r.EPID == "" && r.CRGroupID == "" {
			continue
		}
		out = append(out, ElectiveArrangement{
			EPID:        string(r.EPID),
			CRGroupID:   string(r.CRGroupID),
			CRID:        string(r.CRID),
			SectionName: strings.TrimSpace(string(r.SectionName)),
			HourDist:    strings.TrimSpace(string(r.HName)),
			RoomName:    strings.TrimSpace(string(r.RName)),
			Weeks:       strings.TrimSpace(string(r.Weeks)),
		})
	}
	return out, nil
}

// ParseElectiveTeachersJSONP 解析 Schoolteaching.json。
func ParseElectiveTeachersJSONP(raw string) ([]ElectiveTeacher, error) {
	data, err := ParseElectiveJSONP(raw)
	if err != nil {
		return nil, err
	}
	var rawList []struct {
		EPID     flexStr `json:"epid"`
		Director flexStr `json:"director"`
		UserID   flexStr `json:"userid"`
		Username flexStr `json:"username"`
		RealName flexStr `json:"realname"`
	}
	if err := json.Unmarshal(data, &rawList); err != nil {
		return nil, fmt.Errorf("解析任课教师失败：%w", err)
	}
	out := make([]ElectiveTeacher, 0, len(rawList))
	for _, r := range rawList {
		if r.EPID == "" || r.RealName == "" {
			continue
		}
		out = append(out, ElectiveTeacher{
			EPID:     string(r.EPID),
			Director: string(r.Director),
			UserID:   string(r.UserID),
			Username: string(r.Username),
			RealName: string(r.RealName),
		})
	}
	return out, nil
}

// ParseElectiveRestrictionsJSONP 解析 ScStuCourseFreeRestrict.json（自动过滤空 {} 哨兵）。
func ParseElectiveRestrictionsJSONP(raw string) ([]ElectiveRestrictRule, error) {
	data, err := ParseElectiveJSONP(raw)
	if err != nil {
		return nil, err
	}
	var rawList []struct {
		Prop  flexStr `json:"prop"`
		CIDs  []struct{ ID, Val flexStr } `json:"cids"`
		EPIDs []struct{ ID, Val flexStr } `json:"epids"`
		List  []struct {
			EPID    flexStr `json:"epid"`
			ClassID flexStr `json:"classid"`
			Status  flexStr `json:"status"`
		} `json:"list"`
	}
	if err := json.Unmarshal(data, &rawList); err != nil {
		return nil, fmt.Errorf("解析选课限制规则失败：%w", err)
	}
	out := make([]ElectiveRestrictRule, 0, len(rawList))
	for _, r := range rawList {
		if r.Prop == "" {
			continue
		}
		rule := ElectiveRestrictRule{Prop: string(r.Prop)}
		for _, c := range r.CIDs {
			if c.ID != "" {
				rule.CIDs = append(rule.CIDs, ElectiveKVRule{ID: string(c.ID), Val: string(c.Val)})
			}
		}
		for _, e := range r.EPIDs {
			if e.ID != "" {
				rule.EPIDs = append(rule.EPIDs, ElectiveKVRule{ID: string(e.ID), Val: string(e.Val)})
			}
		}
		for _, cls := range r.List {
			if cls.EPID != "" && cls.ClassID != "" {
				rule.List = append(rule.List, ElectiveClassRef{
					EPID:    string(cls.EPID),
					ClassID: string(cls.ClassID),
					Status:  string(cls.Status),
				})
			}
		}
		out = append(out, rule)
	}
	return out, nil
}

// ParseSelectedCIDCSV 解析 findSelectedCidList.do 返回的逗号分隔 CID 列表。
func ParseSelectedCIDCSV(raw string) map[string]bool {
	out := map[string]bool{}
	for _, part := range strings.Split(strings.TrimSpace(raw), ",") {
		id := strings.TrimSpace(part)
		if id != "" {
			out[id] = true
		}
	}
	return out
}

// ParseElectiveCapacities 解析 findCoursecapabilityAmount.do JSON 数组。
func ParseElectiveCapacities(raw string) ([]ElectiveCapacity, error) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return []ElectiveCapacity{}, nil
	}
	var rawList []struct {
		EPID             flexStr `json:"epid"`
		CourseCapability int     `json:"courseCapability"`
		Amount           int     `json:"amount"`
		RemainCapability int     `json:"remainCapability"`
	}
	if err := json.Unmarshal([]byte(trimmed), &rawList); err != nil {
		return nil, fmt.Errorf("解析实时课容量失败：%w", err)
	}
	out := make([]ElectiveCapacity, 0, len(rawList))
	for _, r := range rawList {
		if r.EPID == "" {
			continue
		}
		out = append(out, ElectiveCapacity{
			EPID:             string(r.EPID),
			CourseCapability: r.CourseCapability,
			Amount:           r.Amount,
			RemainCapability: r.RemainCapability,
		})
	}
	return out, nil
}

// ParseElectiveFinished 解析 findElectiveFinshCourse.do JSON 并计算每门课的可退状态与锁定原因。
func ParseElectiveFinished(raw string, status ElectiveStatus) (ElectiveFinishedResult, error) {
	var envelope struct {
		Status  flexIntString `json:"status"`
		Message string        `json:"message"`
		Datas   struct {
			ScheduleScoreList []struct {
				ScoreID    flexStr `json:"scoreid"`
				EPID       flexStr `json:"epid"`
				CRGroupID  flexStr `json:"crgroupId"`
				CID        flexStr `json:"cid"`
				PCourseID  flexStr `json:"pcourseid"`
				CourseName flexStr `json:"coursename"`
				CSeq       flexStr `json:"cseq"`
				Alias      flexStr `json:"alias"`
				Credit     flexStr `json:"credit"`
				Prop       flexStr `json:"prop"`
				CourseProp flexStr `json:"courseprop"`
				ExamManner flexStr `json:"exammanner"`
				Commitor   flexStr `json:"commitor"`
				EPDel      flexStr `json:"epdel"`
			} `json:"scheduleScoreList"`
			VisibleMap struct {
				MVisible flexStr `json:"mVisible"`
				RVisible flexStr `json:"rVisible"`
				FVisible flexStr `json:"fVisible"`
			} `json:"visibleMap"`
		} `json:"datas"`
	}
	if err := json.Unmarshal([]byte(strings.TrimSpace(raw)), &envelope); err != nil {
		return ElectiveFinishedResult{}, fmt.Errorf("解析已选课程失败：%w", err)
	}
	res := ElectiveFinishedResult{
		Status:  envelope.Status.Int(),
		Message: strings.TrimSpace(envelope.Message),
		VisibleMap: ElectiveVisibleMap{
			MVisible: string(envelope.Datas.VisibleMap.MVisible),
			RVisible: string(envelope.Datas.VisibleMap.RVisible),
			FVisible: string(envelope.Datas.VisibleMap.FVisible),
		},
		Courses: make([]ElectiveFinishedCourse, 0, len(envelope.Datas.ScheduleScoreList)),
	}
	for _, r := range envelope.Datas.ScheduleScoreList {
		if r.EPID == "" && r.CourseName == "" {
			continue
		}
		prop, _ := strconv.Atoi(strings.TrimSpace(string(r.Prop)))
		course := ElectiveFinishedCourse{
			ScoreID:    string(r.ScoreID),
			EPID:       string(r.EPID),
			CRGroupID:  string(r.CRGroupID),
			CID:        string(r.CID),
			PCourseID:  string(r.PCourseID),
			CourseName: string(r.CourseName),
			CSeq:       string(r.CSeq),
			Alias:      string(r.Alias),
			Credit:     string(r.Credit),
			Prop:       prop,
			CourseProp: string(r.CourseProp),
			ExamManner: string(r.ExamManner),
			Commitor:   string(r.Commitor),
			EPDel:      string(r.EPDel),
		}
		course.CanDrop, course.DropLockReason = CheckCanDropCourse(status, res.VisibleMap, course)
		res.Courses = append(res.Courses, course)
	}
	return res, nil
}

// CheckCanDropCourse 与原站 elective.js 的 checkDel 严格一致。
func CheckCanDropCourse(status ElectiveStatus, vis ElectiveVisibleMap, course ElectiveFinishedCourse) (bool, string) {
	if status.IsDel != "0" {
		return false, "当前阶段不允许退课"
	}
	if status.AdmIsDel != "1" && course.Commitor != "0" {
		return false, "非本人提交课程，不允许退课"
	}
	if course.EPDel == "1" {
		return false, "该课程班已禁止退课"
	}
	switch course.Prop {
	case 0:
		if vis.MVisible != "0" {
			return false, "必修课当前不允许退课"
		}
	case 1:
		if vis.RVisible != "0" {
			return false, "限选课当前不允许退课"
		}
	case 2:
		if vis.FVisible != "0" {
			return false, "任选课当前不允许退课"
		}
	default:
		return false, "未知课程属性"
	}
	return true, ""
}

// ParseElectiveGroupStats 解析 findScheduleGroupStat.do JSON。
func ParseElectiveGroupStats(raw string) (ElectiveGroupStatResult, error) {
	var envelope struct {
		Status  flexIntString `json:"status"`
		Message string        `json:"message"`
		Datas   struct {
			List []struct {
				Name      flexStr `json:"name"`
				ReqCredit flexStr `json:"reqcredit"`
				Credit    flexStr `json:"credit"`
				ReqAmount flexStr `json:"reqamount"`
				Count     flexStr `json:"count"`
			} `json:"stuCourseGroupStatList"`
			Memo flexStr `json:"memo"`
		} `json:"datas"`
	}
	if err := json.Unmarshal([]byte(strings.TrimSpace(raw)), &envelope); err != nil {
		return ElectiveGroupStatResult{}, fmt.Errorf("解析课组统计失败：%w", err)
	}
	out := ElectiveGroupStatResult{
		Status:  envelope.Status.Int(),
		Message: strings.TrimSpace(envelope.Message),
		Memo:    string(envelope.Datas.Memo),
		List:    make([]ElectiveGroupStat, 0, len(envelope.Datas.List)),
	}
	for _, item := range envelope.Datas.List {
		if item.Name == "" {
			continue
		}
		rc, _ := strconv.ParseFloat(string(item.ReqCredit), 64)
		c, _ := strconv.ParseFloat(string(item.Credit), 64)
		ra, _ := strconv.Atoi(string(item.ReqAmount))
		cnt, _ := strconv.Atoi(string(item.Count))
		out.List = append(out.List, ElectiveGroupStat{
			Name:      string(item.Name),
			ReqCredit: rc,
			Credit:    c,
			ReqAmount: ra,
			Count:     cnt,
		})
	}
	return out, nil
}

// ParseElectivePropMessages 解析 findPropCourseMgs.do JSON。
func ParseElectivePropMessages(raw string) (ElectivePropMessages, error) {
	var envelope struct {
		Status flexIntString `json:"status"`
		Datas  struct {
			CurRuleCredit []struct {
				EPropertyName flexStr `json:"epropertyname"`
				PropName      flexStr `json:"propname"`
				CreditMax     flexStr `json:"creditmax"`
			} `json:"currulecredit"`
			CurRuleAmount []struct {
				EPropertyName flexStr `json:"epropertyname"`
				PropName      flexStr `json:"propname"`
				AmountMax     flexStr `json:"amountmax"`
			} `json:"curruleamount"`
			NotRuleCredit struct {
				PropName flexStr `json:"propname"`
				Credit   flexStr `json:"credit"`
			} `json:"notrulecredit"`
			NotRuleCount struct {
				PropName flexStr `json:"propname"`
				Count    flexStr `json:"count"`
			} `json:"notrulecount"`
		} `json:"datas"`
	}
	if err := json.Unmarshal([]byte(strings.TrimSpace(raw)), &envelope); err != nil {
		return ElectivePropMessages{}, fmt.Errorf("解析选课规则提示失败：%w", err)
	}
	out := ElectivePropMessages{
		NotRuleCredit: string(envelope.Datas.NotRuleCredit.Credit),
		NotRuleCount:  string(envelope.Datas.NotRuleCount.Count),
	}
	for _, item := range envelope.Datas.CurRuleCredit {
		if item.EPropertyName == "" && item.PropName == "" {
			continue
		}
		f, _ := strconv.ParseFloat(string(item.CreditMax), 64)
		out.RuleCredits = append(out.RuleCredits, ElectiveLimitRule{
			ExamProperty:   string(item.EPropertyName),
			CourseProperty: string(item.PropName),
			CreditMax:      f,
			HasCreditMax:   item.CreditMax != "",
		})
	}
	for _, item := range envelope.Datas.CurRuleAmount {
		if item.EPropertyName == "" && item.PropName == "" {
			continue
		}
		f, _ := strconv.ParseFloat(string(item.AmountMax), 64)
		out.RuleAmounts = append(out.RuleAmounts, ElectiveLimitRule{
			ExamProperty:   string(item.EPropertyName),
			CourseProperty: string(item.PropName),
			AmountMax:      int(f),
			HasAmountMax:   item.AmountMax != "",
		})
	}
	return out, nil
}

// ParseElectiveCourseStats 解析 findCourseStatistics.do JSON 数组。
func ParseElectiveCourseStats(raw string) ([]ElectiveCourseStat, error) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return []ElectiveCourseStat{}, nil
	}
	var list []ElectiveCourseStat
	if err := json.Unmarshal([]byte(trimmed), &list); err != nil {
		return nil, fmt.Errorf("解析通识修读统计失败：%w", err)
	}
	return list, nil
}

// ParseElectiveCatalog 解析 prefindcc.do / findcc.do HTML 页面。
func ParseElectiveCatalog(rawHTML string) (ElectiveCatalogResult, error) {
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return ElectiveCatalogResult{}, err
	}
	out := ElectiveCatalogResult{Page: 1, TotalPages: 1}
	if em := queryFirst(doc, ".title em"); em != nil {
		out.Title = collapseSpace(decodeEntities(nodeText(em)))
	}
	for _, sel := range queryAll(doc, "select[name='depid'] option") {
		val := strings.TrimSpace(attrOf(sel, "value"))
		lbl := strings.TrimSpace(decodeEntities(nodeText(sel)))
		if val != "" && lbl != "" {
			out.Departments = append(out.Departments, NamedOption{ID: val, Name: lbl})
		}
	}
	if table := queryFirst(doc, "table.datalist"); table != nil {
		for _, tr := range tableRows(table) {
			tds := rowCells(tr)
			if len(tds) < 14 {
				continue
			}
			rowHTML := nodeInnerHTML(tr)
			epid := matchFirst(electiveEPIDAttrRe, rowHTML)
			if epid == "" {
				epid = matchFirst(electiveEPIDParamRe, rowHTML)
			}
			cid := matchFirst(electiveCIDParamRe, rowHTML)
			out.Items = append(out.Items, ElectiveCatalogItem{
				EPID:       epid,
				CID:        cid,
				CourseCode: trimmedText(tds[0]),
				Seq:        trimmedText(tds[1]),
				CourseName: trimmedText(tds[2]),
				Credit:     trimmedText(tds[3]),
				Property:   trimmedText(tds[4]),
				Department: trimmedText(tds[5]),
				Campus:     trimmedText(tds[6]),
				Limit:      trimmedText(tds[7]),
				ExamManner: trimmedText(tds[8]),
				Alias:      trimmedText(tds[10]),
				Capacity:   trimmedText(tds[12]),
				Amount:     trimmedText(tds[13]),
			})
		}
	}
	if m := electivePagingSumRe.FindStringSubmatch(rawHTML); len(m) == 4 {
		out.Total, _ = strconv.Atoi(m[1])
		out.Page, _ = strconv.Atoi(m[2])
		out.TotalPages, _ = strconv.Atoi(m[3])
	}
	return out, nil
}

// ParseElectiveSubmitResult 解析 electiveSelectCourseAdd.do 或 electiveRemovestusc.do 的响应 JSON。
func ParseElectiveSubmitResult(raw string) (ElectiveSubmitResult, error) {
	var envelope struct {
		Status     flexIntString `json:"status"`
		Message    string        `json:"message"`
		Result     *struct {
			Status     flexIntString `json:"status"`
			Message    string        `json:"message"`
			EPID       flexStr       `json:"epid"`
			CourseName flexStr       `json:"coursename"`
		} `json:"result"`
		ResultList []struct {
			Status     flexIntString `json:"status"`
			Message    string        `json:"message"`
			EPID       flexStr       `json:"epid"`
			CourseName flexStr       `json:"coursename"`
		} `json:"resultList"`
	}
	if err := json.Unmarshal([]byte(strings.TrimSpace(raw)), &envelope); err != nil {
		return ElectiveSubmitResult{}, fmt.Errorf("解析提交结果失败：%w", err)
	}
	out := ElectiveSubmitResult{
		Status:  envelope.Status.Int(),
		Message: strings.TrimSpace(envelope.Message),
	}
	if envelope.Result != nil {
		item := ElectiveSubmitItemResult{
			EPID:       string(envelope.Result.EPID),
			CourseName: string(envelope.Result.CourseName),
			Status:     envelope.Result.Status.Int(),
			Message:    strings.TrimSpace(envelope.Result.Message),
		}
		out.Items = append(out.Items, item)
		if out.Message == "" {
			out.Message = item.Message
		}
	}
	for _, r := range envelope.ResultList {
		msg := strings.TrimSpace(r.Message)
		if r.Status.Int() == -1 && msg == "" {
			msg = "选课失败"
		}
		out.Items = append(out.Items, ElectiveSubmitItemResult{
			EPID:       string(r.EPID),
			CourseName: string(r.CourseName),
			Status:     r.Status.Int(),
			Message:    msg,
		})
	}
	// 服务端在单门失败（如课容量已满）时外层 status 仍可能为字符串 "0"，必须以内层 result/resultList 为准
	if out.Status == 0 && len(out.Items) > 0 {
		for _, it := range out.Items {
			if it.Status != 0 {
				out.Status = it.Status
				break
			}
		}
	}
	return out, nil
}

// BuildElectiveDataset 组装并建立安排、教师索引。
func BuildElectiveDataset(
	studentCourses, freeCourses []ElectiveCourse,
	arrangements []ElectiveArrangement,
	teachers []ElectiveTeacher,
	restrictions []ElectiveRestrictRule,
) *ElectiveDataset {
	ds := &ElectiveDataset{
		StudentCourses: studentCourses,
		FreeCourses:    freeCourses,
		Arrangements:   arrangements,
		Teachers:       teachers,
		Restrictions:   restrictions,
		ArrByEPID:      map[string][]ElectiveArrangement{},
		ArrByCRGroup:   map[string][]ElectiveArrangement{},
		TeachersByEPID: map[string][]string{},
	}
	for _, a := range arrangements {
		if a.EPID != "" {
			ds.ArrByEPID[a.EPID] = append(ds.ArrByEPID[a.EPID], a)
		}
		if a.CRGroupID != "" && a.CRGroupID != a.EPID {
			ds.ArrByCRGroup[a.CRGroupID] = append(ds.ArrByCRGroup[a.CRGroupID], a)
		} else if a.CRGroupID != "" {
			ds.ArrByCRGroup[a.CRGroupID] = append(ds.ArrByCRGroup[a.CRGroupID], a)
		}
	}
	seenTeacher := map[string]map[string]bool{}
	for _, t := range teachers {
		if t.EPID == "" || t.RealName == "" {
			continue
		}
		if seenTeacher[t.EPID] == nil {
			seenTeacher[t.EPID] = map[string]bool{}
		}
		if !seenTeacher[t.EPID][t.RealName] {
			seenTeacher[t.EPID][t.RealName] = true
			ds.TeachersByEPID[t.EPID] = append(ds.TeachersByEPID[t.EPID], t.RealName)
		}
	}
	return ds
}

// FilterElectiveCourses 严格复刻原站 elective.js showFilter 规则，返回合并安排与教师后的候选列表。
func FilterElectiveCourses(
	ds *ElectiveDataset,
	meta ElectiveMeta,
	prop int,
	sgid string,
	selectedCIDs map[string]bool,
	includeTaken bool,
) []ElectiveCourse {
	if ds == nil {
		return nil
	}
	source := ds.StudentCourses
	if prop == 2 {
		source = ds.FreeCourses
	}
	allowedGroups := map[string]bool{}
	for _, g := range meta.FilterFreeGroups {
		allowedGroups[g] = true
	}
	classBlack := map[string]bool{}
	classWhite := map[string]bool{}
	classHasWhite := map[string]bool{}
	for _, r := range ds.Restrictions {
		if r.Prop != "classid" {
			continue
		}
		for _, item := range r.List {
			if item.Status == "0" {
				classHasWhite[item.EPID] = true
				if item.ClassID == meta.Student.ClassID {
					classWhite[item.EPID] = true
				}
			} else if item.Status == "1" && item.ClassID == meta.Student.ClassID {
				classBlack[item.EPID] = true
			}
		}
	}

	out := make([]ElectiveCourse, 0, len(source))
	for _, c := range source {
		if c.Prop != prop {
			continue
		}
		taken := selectedCIDs != nil && selectedCIDs[c.CID]
		if taken && !includeTaken {
			continue
		}
		if meta.StudentAreaID != "" && meta.StudentAreaID != c.AreaID {
			continue
		}
		if sgid != "" && c.CGroupID != "" && c.CGroupID != sgid {
			continue
		}
		if prop == 2 {
			if len(allowedGroups) > 0 && c.CGroupID != "" && !allowedGroups[c.CGroupID] {
				continue
			}
			if classBlack[c.EPID] {
				continue
			}
			if classHasWhite[c.EPID] && !classWhite[c.EPID] {
				continue
			}
			if !passesPropertyRestrictions(ds.Restrictions, meta.Student, c) {
				continue
			}
		}
		copyItem := c
		copyItem.AlreadyTaken = taken
		if prop == 0 || prop == 1 {
			if arr := ds.ArrByCRGroup[c.CRGroupID]; len(arr) > 0 {
				copyItem.Arrangements = arr
			}
		} else {
			if arr := ds.ArrByEPID[c.EPID]; len(arr) > 0 {
				copyItem.Arrangements = arr
			}
		}
		if ts := ds.TeachersByEPID[c.EPID]; len(ts) > 0 {
			copyItem.Teachers = ts
		}
		out = append(out, copyItem)
	}
	return out
}

func passesPropertyRestrictions(rules []ElectiveRestrictRule, stu ElectiveStudentInfo, c ElectiveCourse) bool {
	if stu.UserID == "" && stu.DepartmentID == "" && stu.MajorID == "" {
		return true
	}
	for _, r := range rules {
		stuVal, ok := studentPropValue(stu, r.Prop)
		if !ok {
			continue
		}
		if !checkKVMatch(stuVal, c.CID, r.CIDs) {
			return false
		}
		if !checkKVMatch(stuVal, c.EPID, r.EPIDs) {
			return false
		}
	}
	return true
}

func checkKVMatch(stuVal, targetID string, entries []ElectiveKVRule) bool {
	if len(entries) == 0 {
		return true
	}
	matchedRule := false
	for _, e := range entries {
		if e.ID == targetID {
			matchedRule = true
			if e.Val == stuVal {
				return true
			}
		}
	}
	return !matchedRule
}

func studentPropValue(stu ElectiveStudentInfo, prop string) (string, bool) {
	switch prop {
	case "gender":
		return stu.Gender, true
	case "politicalStatusId":
		return stu.PoliticalStatusID, true
	case "nationalityId":
		return stu.NationalityID, true
	case "folkid":
		return stu.FolkID, true
	case "foreignLanguageId":
		return stu.ForeignLanguageID, true
	case "entranceTypeId":
		return stu.EntranceTypeID, true
	case "classTypeId":
		return stu.ClassTypeID, true
	case "characteristicId":
		return stu.CharacteristicID, true
	case "enrollTypeId":
		return stu.EnrollTypeID, true
	case "languageLevelId":
		return stu.LanguageLevelID, true
	case "trainingModeId":
		return stu.TrainingModeID, true
	case "stusourceId":
		return stu.StuSourceID, true
	case "postGraduateId":
		return stu.PostGraduateID, true
	case "directionId":
		return stu.DirectionID, true
	case "pubclass.gradeid":
		return stu.GradeID, true
	case "pubclass.majorid":
		return stu.MajorID, true
	case "pubclass.major.departmentid":
		return stu.DepartmentID, true
	case "pubclass.areaid":
		return stu.StudentAreaID, true
	default:
		return "", false
	}
}

// ---------- Service 网络方法 ----------

func (s *Service) electiveRandomString() string {
	stamp := s.now().Format("20060102150405")
	const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
	buf := make([]byte, 6)
	_, _ = rand.Read(buf)
	for i := range buf {
		buf[i] = alphabet[int(buf[i])%len(alphabet)]
	}
	return stamp + string(buf)
}

func (s *Service) electiveAJAXHeaders() http.Header {
	h := http.Header{}
	h.Set("Referer", s.clientFor().ResolveURL(electiveMainPath))
	h.Set("Accept", "application/json, text/javascript, */*; q=0.01")
	h.Set("X-Requested-With", "XMLHttpRequest")
	return h
}

func (s *Service) electiveGetWithHeader(ctx context.Context, path string, header http.Header) (string, *Response, error) {
	if !s.session.HasCookies() {
		return "", nil, ErrNoSession
	}
	reqCtx, cancel := contextWithTimeout(ctx, RequestTimeout)
	defer cancel()
	resp, err := s.clientFor().doWithHeader(reqCtx, http.MethodGet, path, nil, header)
	if err != nil {
		return "", nil, err
	}
	text := decodeElectiveUTF8(resp)
	if isLoginPage(text) {
		return "", resp, ErrSessionExpired
	}
	return text, resp, nil
}

func (s *Service) electiveGet(ctx context.Context, path string) (string, *Response, error) {
	return s.electiveGetWithHeader(ctx, path, nil)
}

// ElectiveOverview 拉取选课页首屏状态（自动先走 accessModule.do?moduleId=2050 初始化选课会话，兼容闭窗与超时）。
func (s *Service) ElectiveOverview(ctx context.Context) (ElectiveOverview, error) {
	// 实测必须先经模块入口（302 至 jumppage.jsp）初始化选课会话令牌，否则 electiveStatus.do 会返回 -1「选课超时或者达到最大在线人数！」
	modPath := fmt.Sprintf("%s?moduleId=%s&groupId=&randomString=%s", electiveModulePath, electiveModuleID, s.electiveRandomString())
	if _, _, modErr := s.electiveGet(ctx, modPath); modErr != nil {
		if errors.Is(modErr, ErrVPNExpired) {
			return ElectiveOverview{Meta: ElectiveMeta{State: ElectiveStateVPNExpired, Message: modErr.Error()}}, modErr
		}
		if errors.Is(modErr, ErrSessionExpired) {
			return ElectiveOverview{Meta: ElectiveMeta{State: ElectiveStateSessionExpired, Message: modErr.Error()}}, modErr
		}
		// 非会话错误继续尝试直连 elective.do 以便给出更准确的提示
	}
	entryHeader := http.Header{}
	entryHeader.Set("Referer", s.clientFor().ResolveURL(electiveEntryPath))
	entryHeader.Set("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
	htmlText, resp, err := s.electiveGetWithHeader(ctx, electiveMainPath, entryHeader)
	if err != nil {
		if errors.Is(err, ErrVPNExpired) {
			return ElectiveOverview{Meta: ElectiveMeta{State: ElectiveStateVPNExpired, Message: err.Error()}}, err
		}
		if errors.Is(err, ErrSessionExpired) {
			return ElectiveOverview{Meta: ElectiveMeta{State: ElectiveStateSessionExpired, Message: err.Error()}}, err
		}
		return ElectiveOverview{}, err
	}
	entryURL := ""
	if resp != nil {
		entryURL = resp.URL
	}
	meta := ParseElectiveEntry(htmlText, entryURL)
	overview := ElectiveOverview{
		Meta:         meta,
		SelectedCIDs: map[string]bool{},
	}
	if meta.State != ElectiveStateOpen {
		return overview, nil
	}

	ajaxHdr := s.electiveAJAXHeaders()
	// 与原站初始化顺序一致：先 electiveMgs.do，再 electiveStatus.do
	if msgText, _, err := s.electiveGetWithHeader(ctx, electiveMessagesPath, ajaxHdr); err == nil {
		if m, pErr := ParseElectiveMessages(msgText); pErr == nil {
			overview.Messages = m
		}
	}
	if statusText, _, err := s.electiveGetWithHeader(ctx, electiveStatusPath, ajaxHdr); err == nil {
		if st, pErr := ParseElectiveStatus(statusText); pErr == nil {
			overview.Status = st
			if st.Status == -1 {
				msg := firstNonEmpty(st.Message, "当前选课通道未开放")
				if strings.Contains(msg, "超时") || strings.Contains(msg, "最大在线") {
					overview.Meta.State = ElectiveStateTimeout
				} else {
					overview.Meta.State = ElectiveStateClosed
				}
				overview.Meta.Message = msg
				return overview, nil
			}
			overview.Meta.CanAdd = st.CanAdd == "0"
			overview.Meta.CanDropGlobal = st.IsDel == "0"
			overview.Meta.AdminCanDrop = st.AdmIsDel == "1"
			overview.Meta.CrossCampusAllowed = st.Area == "1"
			if st.StudentAreaID != "" {
				overview.Meta.StudentAreaID = st.StudentAreaID
			}
			overview.Meta.HideFullRequired = strings.HasPrefix(st.ShowOverflowCapability, "1")
			overview.Meta.HideFullFree = strings.HasPrefix(st.ShowOverflowCapabilityFree, "1")
		}
	}
	if finText, _, err := s.electiveGetWithHeader(ctx, electiveFinishedPath, ajaxHdr); err == nil {
		if f, pErr := ParseElectiveFinished(finText, overview.Status); pErr == nil {
			overview.Finished = f
		}
	}
	propForCID := 2
	if len(overview.Meta.OpenTabs) > 0 {
		propForCID = overview.Meta.OpenTabs[0].Prop
	}
	if cidText, _, err := s.electiveGetWithHeader(ctx, fmt.Sprintf("%s?prop=%d", electiveSelectedCID, propForCID), ajaxHdr); err == nil {
		overview.SelectedCIDs = ParseSelectedCIDCSV(cidText)
	}
	if gsText, _, err := s.electiveGetWithHeader(ctx, fmt.Sprintf("%s?propSc=%d", electiveGroupStatPath, propForCID), ajaxHdr); err == nil {
		if gs, pErr := ParseElectiveGroupStats(gsText); pErr == nil && gs.Status == 0 {
			overview.GroupStats = gs.List
			overview.GroupMemo = gs.Memo
		}
	}
	if pmText, _, err := s.electiveGetWithHeader(ctx, fmt.Sprintf("%s?propSc=%d", electivePropMsgPath, propForCID), ajaxHdr); err == nil {
		if pm, pErr := ParseElectivePropMessages(pmText); pErr == nil {
			overview.PropMessages = &pm
		}
	}
	if overview.Meta.Student.UserID != "" {
		if csText, _, err := s.electiveGetWithHeader(ctx, fmt.Sprintf("%s?userid=%s", electiveCourseStatPath, url.QueryEscape(overview.Meta.Student.UserID)), ajaxHdr); err == nil {
			if cs, pErr := ParseElectiveCourseStats(csText); pErr == nil {
				overview.CourseStats = cs
			}
		}
	}
	return overview, nil
}

// ElectiveLoadDataset 拉取静态 JSONP 数据集（必修/限选、任选、安排、限制、教师）。
func (s *Service) ElectiveLoadDataset(ctx context.Context, meta ElectiveMeta) (*ElectiveDataset, error) {
	var stuCourses, freeCourses []ElectiveCourse
	var arrs []ElectiveArrangement
	var teachers []ElectiveTeacher
	var restricts []ElectiveRestrictRule

	if arrRaw, _, err := s.electiveGet(ctx, "tmpfile/ScCourseArrangementList.json"); err == nil {
		arrs, _ = ParseElectiveArrangementsJSONP(arrRaw)
	}
	if teachRaw, _, err := s.electiveGet(ctx, "tmpfile/Schoolteaching.json"); err == nil {
		teachers, _ = ParseElectiveTeachersJSONP(teachRaw)
	}
	if restRaw, _, err := s.electiveGet(ctx, "tmpfile/ScStuCourseFreeRestrict.json"); err == nil {
		restricts, _ = ParseElectiveRestrictionsJSONP(restRaw)
	}
	if meta.Student.UserID != "" {
		if sRaw, _, err := s.electiveGet(ctx, "tmpfile/s"+meta.Student.UserID+".json"); err == nil {
			stuCourses, _ = ParseElectiveCoursesJSONP(sRaw)
		}
	}
	if fRaw, _, err := s.electiveGet(ctx, "tmpfile/ScStuCourseFreeList.json"); err == nil {
		freeCourses, _ = ParseElectiveCoursesJSONP(fRaw)
	}
	return BuildElectiveDataset(stuCourses, freeCourses, arrs, teachers, restricts), nil
}

// ElectiveRefreshCapacity 批量查询实时课容量与余量（实测 186 条约 284ms）。
func (s *Service) ElectiveRefreshCapacity(ctx context.Context, epids []string) (map[string]ElectiveCapacity, error) {
	if !s.session.HasCookies() {
		return nil, ErrNoSession
	}
	result := map[string]ElectiveCapacity{}
	if len(epids) == 0 {
		return result, nil
	}
	// 单批最多 200 个 epid，避免表单体过大
	const chunkSize = 200
	for i := 0; i < len(epids); i += chunkSize {
		end := i + chunkSize
		if end > len(epids) {
			end = len(epids)
		}
		parts := make([]string, 0, end-i)
		for _, id := range epids[i:end] {
			if trimmed := strings.TrimSpace(id); trimmed != "" {
				parts = append(parts, "epid="+url.QueryEscape(trimmed))
			}
		}
		if len(parts) == 0 {
			continue
		}
		reqCtx, cancel := contextWithTimeout(ctx, RequestTimeout)
		resp, err := s.clientFor().PostEncoded(
			reqCtx,
			electiveCapacityPath,
			strings.Join(parts, "&"),
			"application/x-www-form-urlencoded; charset=UTF-8",
			electiveMainPath,
		)
		cancel()
		if err != nil {
			return result, err
		}
		text := decodeElectiveUTF8(resp)
		if isLoginPage(text) {
			return result, ErrSessionExpired
		}
		caps, err := ParseElectiveCapacities(text)
		if err != nil {
			return result, err
		}
		for _, c := range caps {
			result[c.EPID] = c
		}
	}
	return result, nil
}

// ElectiveCourseCatalog 查询全校开课列表（prefindcc.do / findcc.do，只读且闭窗期可尝试）。
func (s *Service) ElectiveCourseCatalog(ctx context.Context, depID, keyword string, page, perPage int) (ElectiveCatalogResult, error) {
	if !s.session.HasCookies() {
		return ElectiveCatalogResult{}, ErrNoSession
	}
	if strings.TrimSpace(depID) == "" && strings.TrimSpace(keyword) == "" {
		htmlText, _, err := s.electiveGet(ctx, electivePreCatalogPath)
		if err != nil {
			return ElectiveCatalogResult{}, err
		}
		return ParseElectiveCatalog(htmlText)
	}
	if depID == "" {
		depID = "1"
	}
	if page <= 0 {
		page = 1
	}
	if perPage <= 0 {
		perPage = 20
	}
	form := url.Values{}
	form.Set("depid", depID)
	form.Set("cname", strings.TrimSpace(keyword))
	form.Set("pagingNumberPer", strconv.Itoa(perPage))
	form.Set("pagingPage", strconv.Itoa(page))
	reqCtx, cancel := contextWithTimeout(ctx, RequestTimeout)
	defer cancel()
	resp, err := s.clientFor().PostForm(reqCtx, electiveCatalogPath, form)
	if err != nil {
		return ElectiveCatalogResult{}, err
	}
	text := decodeElectiveUTF8(resp)
	if isLoginPage(text) {
		return ElectiveCatalogResult{}, ErrSessionExpired
	}
	return ParseElectiveCatalog(text)
}

// ElectiveCaptcha 拉取提交选课专用的图形验证码字节。
func (s *Service) ElectiveCaptcha(ctx context.Context) ([]byte, string, error) {
	if !s.session.HasCookies() {
		return nil, "", ErrNoSession
	}
	reqCtx, cancel := contextWithTimeout(ctx, RequestTimeout)
	defer cancel()
	endpoint := fmt.Sprintf("%s?%d", electiveCaptchaPath, s.now().UnixMilli())
	resp, err := s.clientFor().Get(reqCtx, endpoint)
	if err != nil {
		return nil, "", err
	}
	if len(resp.Body) == 0 {
		return nil, "", errors.New("选课验证码返回为空")
	}
	ct := resp.ContentType
	if ct == "" {
		ct = "image/jpeg"
	}
	return resp.Body, ct, nil
}

// ElectiveCheckCaptcha 提交前前置校验选课验证码。
func (s *Service) ElectiveCheckCaptcha(ctx context.Context, code string) (bool, error) {
	if !s.session.HasCookies() {
		return false, ErrNoSession
	}
	trimmed := strings.TrimSpace(code)
	if trimmed == "" {
		return false, errors.New("请输入验证码")
	}
	reqCtx, cancel := contextWithTimeout(ctx, RequestTimeout)
	defer cancel()
	endpoint := fmt.Sprintf("%s?captchaCode=%s", electiveCheckCapPath, url.QueryEscape(trimmed))
	resp, err := s.clientFor().PostEncoded(reqCtx, endpoint, "", "application/x-www-form-urlencoded; charset=UTF-8", electiveMainPath)
	if err != nil {
		return false, err
	}
	text := strings.TrimSpace(decodeElectiveUTF8(resp))
	if isLoginPage(text) {
		return false, ErrSessionExpired
	}
	return strings.EqualFold(text, "true"), nil
}

// ElectiveAdd 单次提交选课请求（不重试、不做循环抢课）。
func (s *Service) ElectiveAdd(ctx context.Context, epids []string, captchaCode string, needCaptcha bool) (ElectiveSubmitResult, error) {
	if !s.session.HasCookies() {
		return ElectiveSubmitResult{}, ErrNoSession
	}
	clean := make([]string, 0, len(epids))
	for _, id := range epids {
		if t := strings.TrimSpace(id); t != "" {
			clean = append(clean, t)
		}
	}
	if len(clean) == 0 {
		return ElectiveSubmitResult{}, errors.New("未选择要提交的课程班")
	}
	if needCaptcha {
		ok, err := s.ElectiveCheckCaptcha(ctx, captchaCode)
		if err != nil {
			return ElectiveSubmitResult{}, err
		}
		if !ok {
			return ElectiveSubmitResult{Status: -1, Message: "验证码不正确，请刷新重试"}, nil
		}
	}
	endpoint := fmt.Sprintf("%s?epid=%s", electiveAddPath, url.QueryEscape(strings.Join(clean, ",")))
	text, _, err := s.electiveGetWithHeader(ctx, endpoint, s.electiveAJAXHeaders())
	if err != nil {
		return ElectiveSubmitResult{}, err
	}
	return ParseElectiveSubmitResult(text)
}

// ElectiveDrop 单次提交退课请求（不重试）。
func (s *Service) ElectiveDrop(ctx context.Context, epid, rollID string) (ElectiveSubmitResult, error) {
	if !s.session.HasCookies() {
		return ElectiveSubmitResult{}, ErrNoSession
	}
	if strings.TrimSpace(epid) == "" || strings.TrimSpace(rollID) == "" {
		return ElectiveSubmitResult{}, errors.New("缺少退课必需参数（epid / rollId）")
	}
	endpoint := fmt.Sprintf("%s?epid=%s&rollId=%s", electiveDropPath, url.QueryEscape(strings.TrimSpace(epid)), url.QueryEscape(strings.TrimSpace(rollID)))
	text, _, err := s.electiveGetWithHeader(ctx, endpoint, s.electiveAJAXHeaders())
	if err != nil {
		return ElectiveSubmitResult{}, err
	}
	return ParseElectiveSubmitResult(text)
}

// flexStr 兼容 JSON 中的字符串或数字。
type flexStr string

func (f *flexStr) UnmarshalJSON(b []byte) error {
	trimmed := strings.TrimSpace(string(b))
	if trimmed == "" || trimmed == "null" {
		*f = ""
		return nil
	}
	if strings.HasPrefix(trimmed, `"`) {
		var s string
		if err := json.Unmarshal(b, &s); err != nil {
			return err
		}
		*f = flexStr(strings.TrimSpace(s))
		return nil
	}
	*f = flexStr(trimmed)
	return nil
}

// flexIntString 兼容 JSON 中的 0 / "0" / -1 / "-1"。
type flexIntString int

func (f *flexIntString) UnmarshalJSON(b []byte) error {
	var s flexStr
	if err := s.UnmarshalJSON(b); err != nil {
		return err
	}
	if s == "" {
		*f = 0
		return nil
	}
	n, err := strconv.Atoi(string(s))
	if err != nil {
		fl, fErr := strconv.ParseFloat(string(s), 64)
		if fErr != nil {
			*f = 0
			return nil
		}
		n = int(fl)
	}
	*f = flexIntString(n)
	return nil
}

func (f flexIntString) Int() int { return int(f) }
