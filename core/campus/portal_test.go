package campus

import (
	"context"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestPortalConstantsAndNativeEntries(t *testing.T) {
	if PortalMailbox != "jwccz@hrbust.edu.cn" {
		t.Fatalf("PortalMailbox = %q", PortalMailbox)
	}
	if len(PortalPages) != 5 || len(PortalUsefulArticles) != 5 || len(NativeEntries) != 4 || len(PortalDownloadGroups) != 11 {
		t.Fatalf("unexpected static portal lengths: pages=%d articles=%d entries=%d downloads=%d",
			len(PortalPages), len(PortalUsefulArticles), len(NativeEntries), len(PortalDownloadGroups))
	}
	if p := NativeEntryPath(2050); p != "/academic/accessModule.do?moduleId=2050" {
		t.Fatalf("NativeEntryPath = %q", p)
	}
	u, err := NativeEntryURL("https://mirror.example.edu/academic/login.do", 155)
	if err != nil || u != "https://mirror.example.edu/academic/accessModule.do?moduleId=155" {
		t.Fatalf("NativeEntryURL = %q, err=%v", u, err)
	}
}

func TestParsePortalListSearchAndSingleColumn(t *testing.T) {
	listHTML := `<ul>
		<li><a href="infoSingleArticle.do?articleId=416&amp;columnId=354;jsessionid=ABC">校历安排</a><span>2026-09-01</span></li>
		<li><a href="https://news.hrbust.edu.cn/info/1001/2001.htm">学校新闻</a><span>2026-09-02</span></li>
	</ul>
	<div>共 <b>42</b> 条 <b>1</b> / <b>3</b> 页 <img src="forward(on).gif"></div>`

	page := ParsePortalList(listHTML, "http://jwzx.hrbust.edu.cn/homepage/")
	if len(page.Items) != 2 {
		t.Fatalf("items len = %d, want 2", len(page.Items))
	}
	if page.Items[0].ID != "416" || page.Items[0].ColumnID != "354" || strings.Contains(page.Items[0].URL, "jsessionid") {
		t.Fatalf("item 0 = %+v", page.Items[0])
	}
	if !page.Items[1].External {
		t.Fatalf("item 1 should be external: %+v", page.Items[1])
	}
	if page.Pager == nil || page.Pager.Total != 42 || page.Pager.Page != 1 || page.Pager.PageCount != 3 || !page.NextOn {
		t.Fatalf("pager = %+v, nextOn=%v", page.Pager, page.NextOn)
	}

	searchHTML := `<table>
		<tr class="classicLook1">
			<td><a href="infoSingleArticle.do?articleId=3354&columnId=355">新作息时间表</a></td>
			<td>教学新闻</td>
			<td>2026-08-30</td>
		</tr>
	</table>`
	sItems := ParsePortalSearch(searchHTML, "http://jwzx.hrbust.edu.cn/homepage/")
	if len(sItems) != 1 || sItems[0].ID != "3354" || sItems[0].Column != "教学新闻" || sItems[0].Date != "2026-08-30" {
		t.Fatalf("search items = %+v", sItems)
	}

	// 单篇栏目（含纯图片的专业设置 342）
	majorsHTML := `<div id="article">
		<h2>专业设置</h2>
		<div id="articleInfo"><ul><li>发布日期：2026-03-01</li><li>浏览次数：99</li></ul></div>
		<hr>
		<p><img src="/homepage/downloadTheolFile.do?id=888"></p>
	</div>`
	art := ParsePortalColumnArticle("342", majorsHTML, "http://jwzx.hrbust.edu.cn/homepage/")
	if art == nil || art.Title != "专业设置" || len(art.Images) != 1 || art.Date != "2026-03-01" || art.Views != "99" {
		t.Fatalf("ParsePortalColumnArticle majors = %+v", art)
	}
}

func TestFetchPortalColumnPageAndSearch(t *testing.T) {
	mux := http.NewServeMux()
	mux.HandleFunc("/homepage/info.do", func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte(`<div id="article"><h2>工作职责</h2><div id="articleInfo">发布日期：2026-05-01</div><hr><p><strong>工作职责</strong></p><p>统筹全校本科教学运行。</p></div>`))
	})
	mux.HandleFunc("/homepage/findArticleList.do", func(w http.ResponseWriter, r *http.Request) {
		_ = r.ParseForm()
		if r.PostForm.Get("domainColumnId") != "354" || r.PostForm.Get("keyword") != "选课" {
			t.Fatalf("unexpected search form: %v", r.PostForm)
		}
		_, _ = w.Write([]byte(`<table><tr class="classicLook0"><td><a href="infoSingleArticle.do?articleId=5001">关于选课通知</a></td><td>教务公告</td><td>2026-09-05</td></tr></table>`))
	})
	srv := httptest.NewServer(mux)
	defer srv.Close()

	colPage, err := FetchPortalColumnPage(context.Background(), srv.URL+"/academic/", "340")
	if err != nil || colPage.Article == nil || !strings.Contains(colPage.Article.Content, "统筹全校本科教学运行") {
		t.Fatalf("FetchPortalColumnPage = %+v, err=%v", colPage, err)
	}
	results, err := SearchPortal(context.Background(), srv.URL+"/academic/", "选课", "354")
	if err != nil || len(results) != 1 || results[0].ID != "5001" {
		t.Fatalf("SearchPortal = %+v, err=%v", results, err)
	}
}
