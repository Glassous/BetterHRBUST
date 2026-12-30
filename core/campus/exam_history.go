package campus

import (
	"context"
	"errors"
	"fmt"
	"net/url"
	"regexp"
	"strconv"
	"strings"
)

type examPagination struct{ Total, Current, Pages int }
type examHistoryPageResult struct {
	Exams []ExamEntry
	Scope *examPagination
	Valid bool
}

var examPaginationPattern = regexp.MustCompile(`共\s*(\d+)\s*条[，,]?\s*(\d+)\s*/\s*(\d+)\s*页`)
var examEmptyPlaceholder = regexp.MustCompile(`^(?:暂无(?:考试(?:安排|记录)?|数据|记录)?|没有(?:考试(?:安排|记录)?|数据|记录)|无(?:考试(?:安排|记录)?|数据|记录)|未查询到(?:考试(?:安排|记录)?|数据|记录))[！!。]?$`)

func parseExamHistoryPage(source string) examHistoryPageResult {
	if isLoginPage(source) || IsUrupErrorPage(source) {
		return examHistoryPageResult{}
	}
	root := parseDocument(stripHTMLComments(source))
	var scope *examPagination
	for _, node := range queryAll(root, ".classicLookSummary, .Summary") {
		text := strings.Join(strings.Fields(nodeText(node)), " ")
		match := examPaginationPattern.FindStringSubmatch(text)
		if match == nil {
			continue
		}
		total, e1 := strconv.Atoi(match[1])
		current, e2 := strconv.Atoi(match[2])
		pages, e3 := strconv.Atoi(match[3])
		next := examPagination{total, current, pages}
		if e1 != nil || e2 != nil || e3 != nil || (scope != nil && *scope != next) {
			return examHistoryPageResult{}
		}
		scope = &next
	}
	for _, table := range queryAll(root, "table") {
		rows := tableRows(table)
		for headerIndex, headerRow := range rows {
			headers := childElementsByTag(headerRow, "th")
			column := func(names ...string) int {
				for index, header := range headers {
					text := strings.TrimSpace(nodeText(header))
					for _, name := range names {
						if strings.Contains(text, name) {
							return index
						}
					}
				}
				return -1
			}
			code, name, start, loc, prop := column("课程号", "课程代码"), column("课程名"), column("考试时间"), column("考试地点", "考场"), column("考试性质")
			if code < 0 || name < 0 || start < 0 || loc < 0 {
				continue
			}
			last := max(code, name, start, loc, prop)
			exams := []ExamEntry{}
			for _, row := range rows[headerIndex+1:] {
				if strings.Contains(attrOf(row, "class"), "PagingTag") {
					continue
				}
				cells := rowCells(row)
				if len(cells) == 0 {
					continue
				}
				paging := false
				for _, cell := range cells {
					class := attrOf(cell, "class")
					if strings.Contains(class, "PagingTag") || strings.Contains(class, "Summary") {
						paging = true
						break
					}
				}
				if paging || strings.TrimSpace(nodeText(row)) == "" {
					continue
				}
				if len(cells) <= last {
					if len(cells) == 1 && examEmptyPlaceholder.MatchString(strings.TrimSpace(nodeText(cells[0]))) {
						continue
					}
					return examHistoryPageResult{}
				}
				id, course := trimCell(cells, code), trimCell(cells, name)
				if id == "" && course == "" {
					return examHistoryPageResult{}
				}
				property := trimCell(cells, prop)
				if property == "" {
					property = "正常考试"
				}
				exams = append(exams, ExamEntry{id, course, trimCell(cells, start), trimCell(cells, loc), property})
			}
			return examHistoryPageResult{exams, scope, true}
		}
	}
	// Some empty history views only show an exam title and the page summary.
	if scope != nil && scope.Total == 0 && strings.Contains(nodeText(queryFirst(root, "title")), "考试安排") {
		return examHistoryPageResult{[]ExamEntry{}, scope, true}
	}
	return examHistoryPageResult{}
}

// fetchExams only hands off a verified complete history to the shared cache.
// The recent-exams endpoint covers a different scope and cannot replace it.
func (s *Service) fetchExams(ctx context.Context) ([]ExamEntry, error) {
	client := s.clientFor()
	read := func(page int) (examHistoryPageResult, error) {
		query := url.Values{"pagingNumberPerVLID": {"100"}, "pagingPageVLID": {strconv.Itoa(page)}}
		source, err := studentPage(ctx, client, "manager/examstu/studentQueryAllExam.do?"+query.Encode())
		if err != nil {
			return examHistoryPageResult{}, err
		}
		result := parseExamHistoryPage(source)
		if !result.Valid || result.Scope == nil {
			return examHistoryPageResult{}, errors.New("考试记录或分页信息无法识别")
		}
		return result, nil
	}
	first, err := read(1)
	if err != nil {
		return nil, fmt.Errorf("全部考试第 1 页读取失败，已保留原有缓存：%w", err)
	}
	scope := *first.Scope
	if scope.Total == 0 && len(first.Exams) == 0 && ((scope.Current == 1 && scope.Pages == 1) || (scope.Current == 0 && scope.Pages == 0)) {
		return first.Exams, nil
	}
	if scope.Current != 1 || scope.Pages < 1 || scope.Pages > 100 || scope.Total < 1 || scope.Total > 10_000 ||
		scope.Pages > scope.Total || len(first.Exams) == 0 || len(first.Exams) > scope.Total {
		return nil, errors.New("全部考试分页信息与记录不一致，已保留原有缓存")
	}
	history := first.Exams
	seen := make(map[ExamEntry]struct{}, scope.Total)
	for _, exam := range history {
		seen[exam] = struct{}{}
	}
	for number := 2; number <= scope.Pages; number++ {
		page, err := read(number)
		if err != nil {
			return nil, fmt.Errorf("全部考试第 %d 页读取失败，已保留原有缓存：%w", number, err)
		}
		if page.Scope.Current != number || page.Scope.Total != scope.Total ||
			page.Scope.Pages != scope.Pages || len(page.Exams) == 0 || len(history)+len(page.Exams) > scope.Total {
			return nil, errors.New("全部考试分页在读取过程中发生变化，已保留原有缓存")
		}
		for _, exam := range page.Exams {
			if _, exists := seen[exam]; exists {
				return nil, errors.New("全部考试返回重复或重叠分页，已保留原有缓存")
			}
		}
		for _, exam := range page.Exams {
			seen[exam] = struct{}{}
		}
		history = append(history, page.Exams...)
	}
	if len(history) != scope.Total {
		return nil, errors.New("全部考试记录数与声明总数不一致，已保留原有缓存")
	}
	return history, nil
}
