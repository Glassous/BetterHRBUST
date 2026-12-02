package academic

import (
	"bytes"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"sort"
	"strings"
	"testing"
	"time"
)

func findSharedFile(t *testing.T, name string) string {
	t.Helper()
	current, err := os.Getwd()
	if err != nil {
		t.Fatalf("获取当前目录失败：%v", err)
	}
	for depth := 0; depth < 8; depth++ {
		candidate := filepath.Join(current, "shared", name)
		if _, statErr := os.Stat(candidate); statErr == nil {
			return candidate
		}
		parent := filepath.Dir(current)
		if parent == current {
			break
		}
		current = parent
	}
	t.Fatalf("未能定位 shared/%s", name)
	return ""
}

// TestEmbeddedTeachingProcessMatchesShared 逐字节校验内嵌教学进程表与 shared/teaching-process.json 一致。
func TestEmbeddedTeachingProcessMatchesShared(t *testing.T) {
	sharedPath := findSharedFile(t, "teaching-process.json")
	want, err := os.ReadFile(sharedPath)
	if err != nil {
		t.Fatalf("读取 %s 失败：%v", sharedPath, err)
	}
	if !bytes.Equal(want, teachingProcessJSON) {
		t.Fatalf("内嵌教学进程快照与 %s 不一致：请把 shared/teaching-process.json 复制到 core/academic/teaching-process.json", sharedPath)
	}
}

// TestEmbeddedResourcesMatchesShared 逐字节校验内嵌公开资料目录与 shared/resources.json 一致。
func TestEmbeddedResourcesMatchesShared(t *testing.T) {
	sharedPath := findSharedFile(t, "resources.json")
	want, err := os.ReadFile(sharedPath)
	if err != nil {
		t.Fatalf("读取 %s 失败：%v", sharedPath, err)
	}
	if !bytes.Equal(want, resourcesJSON) {
		t.Fatalf("内嵌资料目录与 %s 不一致：请把 shared/resources.json 复制到 core/academic/resources.json", sharedPath)
	}
}

func TestTeachingProcessSnapshotInvariants(t *testing.T) {
	data, err := LoadTeachingProcess()
	if err != nil {
		t.Fatalf("解析内嵌教学进程失败：%v", err)
	}
	if data.SchemaVersion != 1 || len(data.Semesters) == 0 || len(data.Patterns) == 0 {
		t.Fatalf("教学进程元数据或学期为空：%+v", data)
	}
	if data.Source != "http://jwzx.hrbust.edu.cn/homepage/downloads/jincheng.htm" {
		t.Fatalf("source 异常：%s", data.Source)
	}

	seenSemID := map[string]bool{}
	for idx, sem := range data.Semesters {
		if seenSemID[sem.ID] {
			t.Fatalf("学期 ID 重复：%s", sem.ID)
		}
		seenSemID[sem.ID] = true
		if idx > 0 {
			prev := data.Semesters[idx-1]
			if sem.AcademicYear > prev.AcademicYear || (sem.AcademicYear == prev.AcademicYear && sem.Term > prev.Term) {
				t.Fatalf("学期未按倒序排列：%s before %s", prev.ID, sem.ID)
			}
		}
		for wi, week := range sem.Weeks {
			if week.W != wi+1 {
				t.Fatalf("%s 周序号错位：%d != %d", sem.Label, week.W, wi+1)
			}
			mon, err1 := time.Parse("2006-01-02", week.Mon)
			sun, err2 := time.Parse("2006-01-02", week.Sun)
			if err1 != nil || err2 != nil || sun.Sub(mon) != 6*24*time.Hour {
				t.Fatalf("%s 第 %d 周起止日期异常：%s ~ %s", sem.Label, week.W, week.Mon, week.Sun)
			}
		}
		for _, campus := range sem.Campuses {
			if len(campus.Classes) == 0 {
				t.Fatalf("%s %s 班级为空", sem.Label, campus.Name)
			}
			seenClass := map[string]bool{}
			for _, cls := range campus.Classes {
				if cls.Name == "" || cls.PatternIndex < 0 || cls.PatternIndex >= len(data.Patterns) {
					t.Fatalf("%s %s 班级条目异常：%+v", sem.Label, campus.Name, cls)
				}
				if seenClass[cls.Name] {
					t.Fatalf("%s %s 班级重复：%s", sem.Label, campus.Name, cls.Name)
				}
				seenClass[cls.Name] = true
				decoded := DecodeProcessPattern(data.Patterns[cls.PatternIndex])
				if len(decoded) != len(sem.Weeks) {
					t.Fatalf("%s 图案长度 %d != 周数 %d", cls.Name, len(decoded), len(sem.Weeks))
				}
			}
		}
	}

	unknownSet := map[string]bool{}
	for _, p := range data.Patterns {
		if !strings.HasPrefix(p, "|") || strings.ContainsRune(p, '\x00') {
			t.Fatalf("非法 pattern：%q", p)
		}
		for _, cell := range DecodeProcessPattern(p) {
			for _, u := range ParseProcessCell(cell).Unknown {
				unknownSet[u] = true
			}
		}
	}
	var gotUnknown []string
	for k := range unknownSet {
		gotUnknown = append(gotUnknown, k)
	}
	sort.Strings(gotUnknown)
	wantUnknown := append([]string(nil), UndocumentedProcessGlyphs...)
	sort.Strings(wantUnknown)
	if len(gotUnknown) != len(wantUnknown) {
		t.Fatalf("未收录符号超出白名单：got=%v want=%v", gotUnknown, wantUnknown)
	}
	for i := range gotUnknown {
		if gotUnknown[i] != wantUnknown[i] {
			t.Fatalf("未收录符号超出白名单：got=%v want=%v", gotUnknown, wantUnknown)
		}
	}
}

func TestResourcesSnapshotInvariantsAndSearch(t *testing.T) {
	catalog, err := LoadResources()
	if err != nil {
		t.Fatalf("解析内嵌资料目录失败：%v", err)
	}
	if len(catalog.Categories) != 9 {
		t.Fatalf("分类数应为 9，实际 %d", len(catalog.Categories))
	}
	totalCount := 0
	for _, cat := range catalog.Categories {
		totalCount += cat.Count
	}
	if len(catalog.Items) != totalCount {
		t.Fatalf("条目总数 %d 与分类统计之和 %d 不符", len(catalog.Items), totalCount)
	}
	dateRe := regexp.MustCompile(`^\d{4}-\d{2}-\d{2}$`)
	seen := map[string]bool{}
	for _, item := range catalog.Items {
		key := item.Category + "|" + item.ID
		if seen[key] {
			t.Fatalf("资料标识重复：%s", key)
		}
		seen[key] = true
		if item.Title == "" || item.Category == "" || !dateRe.MatchString(item.Date) {
			t.Fatalf("资料字段不完整：%+v", item)
		}
		urls := []string{item.URL}
		for _, att := range item.Attachments {
			urls = append(urls, att.URL)
		}
		for _, raw := range urls {
			u, err := url.Parse(raw)
			if err != nil || (u.Scheme != "http" && u.Scheme != "https") || !strings.HasSuffix(u.Hostname(), ".hrbust.edu.cn") {
				t.Fatalf("资料链接异常：%s", raw)
			}
		}
	}

	hits, err := SearchResources("", "四六级")
	if err != nil || len(hits) == 0 {
		t.Fatalf("搜索「四六级」应命中结果：%v", err)
	}
	catHits, err := SearchResources("学籍管理", "学生证")
	if err != nil || len(catHits) == 0 {
		t.Fatalf("分类搜索「学籍管理 / 学生证」应命中结果：%v", err)
	}
	for _, item := range catHits {
		if item.Category != "学籍管理" {
			t.Fatalf("分类过滤失效：%+v", item)
		}
	}
}
