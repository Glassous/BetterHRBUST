package campus

import (
	"context"
	"errors"
	"fmt"
	"regexp"
	"strings"

	"golang.org/x/net/html"
)

const (
	// CourseKeywordName 按课程名检索。
	CourseKeywordName = "coursename"
	// CourseKeywordID 按课程号检索。
	CourseKeywordID = "pcourseid"

	courseListPath  = "manager/querycourse/course_list.jsdo"
	courseSearchRef = "manager/querycourse/index.jsdo"
	skillTestPath   = "student/queryscore/skilltestscore.jsdo"
)

// CourseSearchItem 表示课程库检索返回的单条课程记录。
type CourseSearchItem struct {
	CID        string `json:"cid"`
	Code       string `json:"code"`
	Name       string `json:"name"`
	Credit     string `json:"credit"`
	Hours      string `json:"hours"`
	Department string `json:"department"`
	Exam       string `json:"exam"`
	Teacher    string `json:"teacher"`
}

// CourseSearchResult 表示课程库检索结果与可能附带的教务提示。
type CourseSearchResult struct {
	Items  []CourseSearchItem `json:"items"`
	Notice string             `json:"notice,omitempty"`
}

// SkillTestScores 表示等级考试成绩（四六级、计算机等）表格结果。
type SkillTestScores struct {
	Headers []string   `json:"headers"`
	Rows    [][]string `json:"rows"`
}

var (
	courseDetailCIDRe = regexp.MustCompile(`(?i)course_detail\.jsdo\?cid=(\d+)`)
	courseNoticeRe    = regexp.MustCompile(`(?is)提示信息[\s\S]{0,200}?<td[^>]*>([\s\S]*?)</td>`)
	htmlTagStripRe    = regexp.MustCompile(`<[^>]+>`)

	colCodeRe    = regexp.MustCompile(`课程号|课程代码`)
	colNameRe    = regexp.MustCompile(`课程名`)
	colCreditRe  = regexp.MustCompile(`学分`)
	colHoursRe   = regexp.MustCompile(`总学时|学时`)
	colDeptRe    = regexp.MustCompile(`院系|系所|部门|开课`)
	colExamRe    = regexp.MustCompile(`考核|考试方式`)
	colTeacherRe = regexp.MustCompile(`任课|教师`)
)

// ParseCourseList 解析课程库列表页面（manager/querycourse/course_list.jsdo），按表头定位列并跳过 PagingTag 翻页行。
func ParseCourseList(rawHTML string) []CourseSearchItem {
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return []CourseSearchItem{}
	}

	for _, table := range queryAll(doc, "table") {
		rows := tableRows(table)
		headerIdx := -1
		var headers []string
		for i, row := range rows {
			ths := childElementsByTag(row, "th")
			if len(ths) == 0 {
				continue
			}
			headerIdx = i
			headers = make([]string, 0, len(ths))
			for _, th := range ths {
				headers = append(headers, collapseSpace(decodeEntities(nodeText(th))))
			}
			break
		}
		if headerIdx < 0 || len(headers) == 0 {
			continue
		}

		cols := locateCourseColumns(headers)
		items := make([]CourseSearchItem, 0)
		for _, row := range rows[headerIdx+1:] {
			if isPagingRow(row) {
				continue
			}
			tdNodes := rowCells(row)
			if len(tdNodes) < 4 {
				continue
			}
			cells := make([]string, len(tdNodes))
			for i, td := range tdNodes {
				cells[i] = collapseSpace(decodeEntities(nodeText(td)))
			}
			code := safeCell(cells, cols.code)
			name := safeCell(cells, cols.name)
			if code == "" && name == "" {
				continue
			}
			cid := ""
			if m := courseDetailCIDRe.FindStringSubmatch(nodeInnerHTML(row)); len(m) == 2 {
				cid = m[1]
			}
			items = append(items, CourseSearchItem{
				CID:        cid,
				Code:       code,
				Name:       name,
				Credit:     safeCell(cells, cols.credit),
				Hours:      safeCell(cells, cols.hours),
				Department: safeCell(cells, cols.department),
				Exam:       safeCell(cells, cols.exam),
				Teacher:    safeCell(cells, cols.teacher),
			})
		}
		if len(items) > 0 {
			return items
		}
	}
	return []CourseSearchItem{}
}

// ParseCourseSearchResult 同时解析课程列表与页面「提示信息」单元格。
func ParseCourseSearchResult(rawHTML string) CourseSearchResult {
	items := ParseCourseList(rawHTML)
	notice := ""
	if m := courseNoticeRe.FindStringSubmatch(stripHTMLComments(rawHTML)); len(m) == 2 {
		stripped := htmlTagStripRe.ReplaceAllString(m[1], " ")
		notice = collapseSpace(decodeEntities(stripped))
	}
	return CourseSearchResult{
		Items:  items,
		Notice: notice,
	}
}

type courseColumns struct {
	code       int
	name       int
	credit     int
	hours      int
	department int
	exam       int
	teacher    int
}

func locateCourseColumns(headers []string) courseColumns {
	find := func(re *regexp.Regexp, fallback int) int {
		for idx, h := range headers {
			if re.MatchString(h) {
				return idx
			}
		}
		return fallback
	}
	return courseColumns{
		code:       find(colCodeRe, 0),
		name:       find(colNameRe, 1),
		credit:     find(colCreditRe, 2),
		hours:      find(colHoursRe, 3),
		department: find(colDeptRe, 4),
		exam:       find(colExamRe, -1),
		teacher:    find(colTeacherRe, -1),
	}
}

func isPagingRow(row *html.Node) bool {
	for _, a := range row.Attr {
		if strings.Contains(strings.ToLower(a.Val), "pagingtag") ||
			strings.Contains(strings.ToLower(a.Key), "pagingtag") {
			return true
		}
	}
	return false
}

func safeCell(cells []string, idx int) string {
	if idx < 0 || idx >= len(cells) {
		return ""
	}
	return cells[idx]
}

// SearchCourses 提交课程库检索（GBK 表单 POST manager/querycourse/course_list.jsdo）。
func (s *Service) SearchCourses(
	ctx context.Context,
	keyword string,
	keywordType string,
) (CourseSearchResult, error) {
	text := strings.TrimSpace(keyword)
	if text == "" {
		return CourseSearchResult{}, errors.New("请输入课程名或课程号")
	}
	kwType := CourseKeywordName
	kwName := "课程名"
	if strings.TrimSpace(keywordType) == CourseKeywordID {
		kwType = CourseKeywordID
		kwName = "课程号"
	}

	fields := []FormField{
		{Name: "depid", Value: "1"},
		{Name: "depname", Value: "哈尔滨理工大学"},
		{Name: "trgroup", Value: "-2"},
		{Name: "trgroupname", Value: "全部"},
		{Name: "keyword", Value: kwType},
		{Name: "keywordname", Value: kwName},
		{Name: "keyvalue", Value: text},
		{Name: "roomsort", Value: "-2"},
		{Name: "roomsortname", Value: "全部"},
		{Name: "emanner", Value: "-2"},
		{Name: "emannername", Value: "全部"},
		{Name: "emode", Value: "-2"},
		{Name: "emodename", Value: "全部"},
		{Name: "status", Value: "-2"},
		{Name: "statusname", Value: "全部"},
		{Name: "orderby", Value: "0"},
		{Name: "orderseq", Value: "0"},
	}
	resp, err := s.postFormGBKPage(ctx, courseListPath, fields, courseSearchRef)
	if err != nil {
		return CourseSearchResult{}, err
	}
	return ParseCourseSearchResult(resp.HTML), nil
}

// ParseSkillTestScores 解析第一张同时带有表头（>=2 列）和数据行的等级考试成绩表。
func ParseSkillTestScores(rawHTML string) SkillTestScores {
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return SkillTestScores{Headers: []string{}, Rows: [][]string{}}
	}
	for _, table := range queryAll(doc, "table") {
		rows := tableRows(table)
		headers := make([]string, 0)
		for _, row := range rows {
			for _, th := range childElementsByTag(row, "th") {
				if text := collapseSpace(decodeEntities(nodeText(th))); text != "" {
					headers = append(headers, text)
				}
			}
		}
		if len(headers) < 2 {
			continue
		}
		dataRows := make([][]string, 0)
		for _, row := range rows {
			tdNodes := rowCells(row)
			if len(tdNodes) < 2 {
				continue
			}
			cells := make([]string, len(tdNodes))
			nonEmpty := false
			for i, td := range tdNodes {
				v := collapseSpace(decodeEntities(nodeText(td)))
				if v != "" {
					nonEmpty = true
				}
				cells[i] = v
			}
			if nonEmpty {
				dataRows = append(dataRows, cells)
			}
		}
		if len(dataRows) > 0 {
			return SkillTestScores{Headers: headers, Rows: dataRows}
		}
	}
	return SkillTestScores{Headers: []string{}, Rows: [][]string{}}
}

// SkillTestScores 拉取等级考试成绩（GET student/queryscore/skilltestscore.jsdo）。
func (s *Service) SkillTestScores(ctx context.Context) (SkillTestScores, error) {
	endpoint := fmt.Sprintf("%s?_t=%d", skillTestPath, s.now().UnixMilli())
	resp, err := s.getPage(ctx, endpoint)
	if err != nil {
		return SkillTestScores{}, err
	}
	return ParseSkillTestScores(resp.HTML), nil
}
