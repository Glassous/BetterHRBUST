package campus

import (
	"context"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"regexp"
	"strings"
	"time"

	"golang.org/x/net/html"
)

// PortalColumn 是教务处门户栏目定义。
type PortalColumn struct {
	ID    string
	Title string
}

// PortalColumns 是教务处门户常用栏目列表（与 Android / Web 一致）。
var PortalColumns = []PortalColumn{
	{ID: "354", Title: "教务公告"},
	{ID: "355", Title: "教学新闻"},
	{ID: "353", Title: "热点新闻"},
	{ID: "3981", Title: "教学成果"},
	{ID: "4055", Title: "创新创业"},
}

// PortalArticleItem 是门户列表中的一篇文章摘要。
type PortalArticleItem struct {
	ID    string
	Title string
	Date  string
	URL   string
}

// PortalArticleDetail 是门户文章详情。
type PortalArticleDetail struct {
	ID      string
	Title   string
	Meta    string
	Content string
}

var articleIDRe = regexp.MustCompile(`articleId=(\d+)`)
var dateRe = regexp.MustCompile(`\d{4}-\d{2}-\d{2}`)

// HomepageBaseFromAcademic 根据教务在线地址推导出门户 /homepage/ 根地址。
func HomepageBaseFromAcademic(academicBase string) string {
	trimmed := strings.TrimSpace(academicBase)
	if trimmed == "" {
		return "http://jwzx.hrbust.edu.cn/homepage/"
	}
	u, err := url.Parse(trimmed)
	if err != nil || u.Scheme == "" || u.Host == "" {
		return "http://jwzx.hrbust.edu.cn/homepage/"
	}
	u.Path = "/homepage/"
	u.RawQuery = ""
	u.Fragment = ""
	return u.String()
}

// FetchPortalColumn 拉取门户栏目文章列表（无需登录）。
func FetchPortalColumn(ctx context.Context, academicBase, columnID string, page int) ([]PortalArticleItem, error) {
	if page < 1 {
		page = 1
	}
	base := HomepageBaseFromAcademic(academicBase)
	endpoint := fmt.Sprintf("%sinfoArticleList.do?sortColumn=publicationDate&pagingNumberPer=20&columnId=%s&sortDirection=-1&pagingPage=%d",
		base, url.QueryEscape(columnID), page)

	body, err := fetchPortalHTML(ctx, endpoint)
	if err != nil {
		return nil, err
	}
	return parsePortalList(body, base), nil
}

// FetchPortalArticle 拉取门户文章正文（无需登录）。
func FetchPortalArticle(ctx context.Context, academicBase, articleID string) (PortalArticleDetail, error) {
	base := HomepageBaseFromAcademic(academicBase)
	endpoint := fmt.Sprintf("%sinfoSingleArticle.do?articleId=%s", base, url.QueryEscape(articleID))

	body, err := fetchPortalHTML(ctx, endpoint)
	if err != nil {
		return PortalArticleDetail{}, err
	}
	return parsePortalArticle(articleID, body), nil
}

func fetchPortalHTML(ctx context.Context, endpoint string) (string, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, endpoint, nil)
	if err != nil {
		return "", err
	}
	req.Header.Set("User-Agent", "BetterHRBUST-TUI/1.6")
	client := &http.Client{Timeout: 15 * time.Second}
	resp, err := client.Do(req)
	if err != nil {
		return "", fmt.Errorf("连接教务处门户失败：%w", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return "", fmt.Errorf("教务处门户返回 HTTP %d", resp.StatusCode)
	}
	raw, err := io.ReadAll(io.LimitReader(resp.Body, 4*1024*1024))
	if err != nil {
		return "", err
	}
	return decodeBody(raw, resp.Header.Get("Content-Type")), nil
}

func parsePortalList(rawHTML, base string) []PortalArticleItem {
	doc, err := html.Parse(strings.NewReader(rawHTML))
	if err != nil {
		return nil
	}
	seen := map[string]bool{}
	items := make([]PortalArticleItem, 0, 20)
	var walk func(*html.Node)
	walk = func(n *html.Node) {
		if n.Type == html.ElementNode && n.Data == "a" {
			href := nodeAttr(n, "href")
			if m := articleIDRe.FindStringSubmatch(href); len(m) == 2 {
				id := m[1]
				title := strings.TrimSpace(collapseSpace(nodeText(n)))
				if title != "" && !seen[id] {
					seen[id] = true
					date := ""
					if n.Parent != nil {
						parentText := nodeText(n.Parent)
						date = dateRe.FindString(parentText)
					}
					items = append(items, PortalArticleItem{
						ID:    id,
						Title: title,
						Date:  date,
						URL:   base + "infoSingleArticle.do?articleId=" + id,
					})
				}
			}
		}
		for c := n.FirstChild; c != nil; c = c.NextSibling {
			walk(c)
		}
	}
	walk(doc)
	return items
}

func parsePortalArticle(id, rawHTML string) PortalArticleDetail {
	doc, err := html.Parse(strings.NewReader(rawHTML))
	if err != nil {
		return PortalArticleDetail{ID: id, Title: "文章 #" + id, Content: rawHTML}
	}
	detail := PortalArticleDetail{ID: id}
	var bodyNodes []*html.Node

	var walk func(*html.Node)
	walk = func(n *html.Node) {
		if n.Type == html.ElementNode {
			cls := nodeAttr(n, "class")
			if detail.Title == "" && (n.Data == "h1" || n.Data == "h2" || strings.Contains(cls, "title") || strings.Contains(cls, "articleTitle")) {
				t := strings.TrimSpace(collapseSpace(nodeText(n)))
				if len([]rune(t)) > 2 {
					detail.Title = t
				}
			}
			if strings.Contains(cls, "article") || strings.Contains(cls, "content") || strings.Contains(cls, "text") || n.Data == "p" {
				bodyNodes = append(bodyNodes, n)
			}
		}
		for c := n.FirstChild; c != nil; c = c.NextSibling {
			walk(c)
		}
	}
	walk(doc)

	seenLine := map[string]bool{}
	lines := make([]string, 0, 32)
	for _, n := range bodyNodes {
		if n.Data != "p" && n.Data != "div" {
			continue
		}
		t := strings.TrimSpace(collapseSpace(nodeText(n)))
		if t == "" || seenLine[t] || t == detail.Title {
			continue
		}
		seenLine[t] = true
		lines = append(lines, t)
	}
	if len(lines) == 0 {
		lines = append(lines, strings.TrimSpace(collapseSpace(nodeText(doc))))
	}
	if detail.Title == "" {
		detail.Title = "文章 #" + id
	}
	detail.Content = strings.Join(lines, "\n\n")
	return detail
}

func collapseSpace(s string) string {
	return strings.Join(strings.Fields(s), " ")
}

func nodeAttr(n *html.Node, key string) string {
	for _, a := range n.Attr {
		if a.Key == key {
			return a.Val
		}
	}
	return ""
}
