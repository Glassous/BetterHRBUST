package campus

import (
	"context"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"regexp"
	"strconv"
	"strings"
	"time"

	"golang.org/x/net/html"

	"github.com/Glassous/BetterHRBUST/core/atrust"
)

// PortalColumn 是教务处门户栏目定义。
type PortalColumn struct {
	ID    string `json:"id"`
	Title string `json:"title"`
	Per   int    `json:"per,omitempty"`
}

// PortalColumns 是教务处门户常用信息流栏目列表（与 Web / Android 一致）。
var PortalColumns = []PortalColumn{
	{ID: "354", Title: "教务公告", Per: 8},
	{ID: "355", Title: "教学新闻", Per: 6},
	{ID: "353", Title: "热点新闻", Per: 4},
	{ID: "3981", Title: "教学成果", Per: 4},
	{ID: "4055", Title: "创新创业", Per: 6},
}

// PortalDownloadGroup 是资料下载聚合栏目（columnId=344）下的子栏目定义。
type PortalDownloadGroup struct {
	ID    int                 `json:"id"`
	Name  string              `json:"name"`
	Items []PortalArticleItem `json:"items,omitempty"`
}

// PortalDownloadGroups 对齐 web/src/services/portal/columns.js DOWNLOAD_GROUPS。
var PortalDownloadGroups = []PortalDownloadGroup{
	{ID: 442, Name: "教学大纲模板"},
	{ID: 445, Name: "竞赛与期刊"},
	{ID: 3508, Name: "多媒体教室"},
	{ID: 3519, Name: "实验室"},
	{ID: 443, Name: "出国与四六级"},
	{ID: 3271, Name: "网络教学平台"},
	{ID: 444, Name: "学生证与缓考"},
	{ID: 2730, Name: "成果奖励"},
	{ID: 2334, Name: "毕业证明"},
	{ID: 2106, Name: "调课动画"},
	{ID: 354, Name: "考风通知"},
}

// PortalPage 是门户「机构与制度」单篇栏目定义（通过 info.do?columnId= 拉取）。
type PortalPage struct {
	Key      string `json:"key"`
	ColumnID int    `json:"columnId"`
	Name     string `json:"name"`
	Summary  string `json:"summary"`
}

// PortalPages 对齐 web/src/services/portal/columns.js PORTAL_PAGES。
var PortalPages = []PortalPage{
	{Key: "org", ColumnID: 339, Name: "组织机构", Summary: "教务处科室设置与人员分工"},
	{Key: "duties", ColumnID: 340, Name: "工作职责", Summary: "各科室职责范围"},
	{Key: "flows", ColumnID: 341, Name: "工作流程", Summary: "常用业务办理流程"},
	{Key: "majors", ColumnID: 342, Name: "专业设置", Summary: "本科专业与学院分布"},
	{Key: "docs", ColumnID: 343, Name: "管理文件", Summary: "教学管理规章制度"},
}

// PortalUsefulArticle 是门户固定常用文章入口。
type PortalUsefulArticle struct {
	ID    int    `json:"id"`
	Title string `json:"title"`
	Tag   string `json:"tag"`
}

// PortalUsefulArticles 对齐 web/src/services/portal/columns.js USEFUL_ARTICLES。
var PortalUsefulArticles = []PortalUsefulArticle{
	{ID: 416, Title: "校历及节假日安排", Tag: "校历"},
	{ID: 3354, Title: "新作息时间表", Tag: "作息"},
	{ID: 3451, Title: "教学工作要点（一）", Tag: "要点"},
	{ID: 3452, Title: "教学工作要点（二）", Tag: "要点"},
	{ID: 3453, Title: "教学工作要点（三）", Tag: "要点"},
}

// PortalMailbox 是教务处处长信箱（门户 346 栏目公开邮箱）。
const PortalMailbox = "jwccz@hrbust.edu.cn"

// NativeEntry 描述教务原生功能调度入口（只跳转，不直接提交）。
type NativeEntry struct {
	ModuleID    int    `json:"moduleId"`
	Name        string `json:"name"`
	Description string `json:"description"`
	Note        string `json:"note"`
	Icon        string `json:"icon"`
}

// NativeEntries 对齐 web/src/services/portal/columns.js NATIVE_ENTRIES。
var NativeEntries = []NativeEntry{
	{
		ModuleID:    2050,
		Name:        "学生选课",
		Description: "选课、退课与课节分组",
		Note:        "非选课期进入会提示「现在不能选课」",
		Icon:        "course",
	},
	{
		ModuleID:    2090,
		Name:        "等级考试报名",
		Description: "四六级等等级考试报名与取消",
		Note:        "报名条件与时间由考试通知决定",
		Icon:        "file-text",
	},
	{
		ModuleID:    2010,
		Name:        "重修重考报名",
		Description: "重修、重考、补考与缓考申请",
		Note:        "管理员同意后不可自行取消",
		Icon:        "refresh",
	},
	{
		ModuleID:    155,
		Name:        "修改密码",
		Description: "教务在线登录密码修改",
		Note:        "会真实修改账号密码，请谨慎操作",
		Icon:        "key",
	},
}

// NativeEntryPath 返回相对于站点的教务模块调度路径：`/academic/accessModule.do?moduleId=...`。
func NativeEntryPath(moduleID int) string {
	return fmt.Sprintf("/academic/accessModule.do?moduleId=%d", moduleID)
}

// NativeEntryURL 根据当前教务在线地址返回完整的模块调度 URL。
func NativeEntryURL(academicBase string, moduleID int) (string, error) {
	norm, err := NormalizeBase(academicBase)
	if err != nil {
		return "", err
	}
	return fmt.Sprintf("%saccessModule.do?moduleId=%d", norm, moduleID), nil
}

// PortalAttachment 表示门户文章/栏目正文中的附件链接。
type PortalAttachment struct {
	Name string `json:"name"`
	Href string `json:"href"`
}

// PortalPager 表示门户分页摘要。
type PortalPager struct {
	Total     int `json:"total"`
	Page      int `json:"page"`
	PageCount int `json:"pageCount"`
}

// PortalArticleItem 是门户列表或站内搜索中的一篇文章摘要。
type PortalArticleItem struct {
	ID       string `json:"articleId"`
	ColumnID string `json:"columnId,omitempty"`
	Column   string `json:"column,omitempty"`
	Title    string `json:"title"`
	Date     string `json:"date"`
	URL      string `json:"href"`
	External bool   `json:"external,omitempty"`
}

// PortalArticleDetail 是门户文章或单篇栏目正文详情。
type PortalArticleDetail struct {
	ID          string             `json:"id,omitempty"`
	Title       string             `json:"title"`
	Meta        string             `json:"meta,omitempty"`
	Date        string             `json:"date,omitempty"`
	Views       string             `json:"views,omitempty"`
	Content     string             `json:"text"`
	HTML        string             `json:"html,omitempty"`
	Images      []string           `json:"images,omitempty"`
	Attachments []PortalAttachment `json:"attachments,omitempty"`
	IsExternal  bool               `json:"isExternal,omitempty"`
	// Table 标记本地静态表格正文（如 "majors"），非空时不渲染 Content。
	Table string `json:"table,omitempty"`
}

// PortalColumnPage 表示列表接口或单篇栏目页（info.do）的完整解析结果。
type PortalColumnPage struct {
	ColumnID string               `json:"columnId"`
	Items    []PortalArticleItem  `json:"items"`
	Pager    *PortalPager         `json:"pager,omitempty"`
	NextOn   bool                 `json:"nextOn"`
	Article  *PortalArticleDetail `json:"article,omitempty"`
}

var (
	articleIDRe       = regexp.MustCompile(`articleId=(\d+)`)
	columnIDRe        = regexp.MustCompile(`columnId=(\d+)`)
	dateRe            = regexp.MustCompile(`\d{4}-\d{2}-\d{2}`)
	portalJSessRe     = regexp.MustCompile(`(?i);jsessionid=[^?&#]*`)
	portalNewsHostRe  = regexp.MustCompile(`(?i)^https?://news\.hrbust\.edu\.cn/`)
	portalPagerRe     = regexp.MustCompile(`(?is)共\s*<b>([\d,]+)</b>\s*条[\s\S]{0,60}?<b>(\d+)</b>\s*/\s*<b>(\d+)</b>\s*页`)
	portalNextOnRe    = regexp.MustCompile(`(?i)forward\(on\)\.gif`)
	portalTitleTagRe  = regexp.MustCompile(`(?is)<title>([\s\S]*?)</title>`)
	portalDateFieldRe = regexp.MustCompile(`发布日期[：:]\s*([\d-]+)`)
	portalViewsRe     = regexp.MustCompile(`浏览次数[：:]\s*(\d+)`)
	portalImgTagRe    = regexp.MustCompile(`(?i)<(img|table|iframe)\b`)
	portalFckIconRe   = regexp.MustCompile(`(?is)<img\b[^>]*src=["'][^"']*fckeditor[^"']*\.gif["'][^>]*>`)
)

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
	per := 20
	for _, col := range PortalColumns {
		if col.ID == columnID && col.Per > 0 {
			per = col.Per
			break
		}
	}
	endpoint := fmt.Sprintf("%sinfoArticleList.do?sortColumn=publicationDate&pagingNumberPer=%d&columnId=%s&sortDirection=-1&pagingPage=%d",
		base, per, url.QueryEscape(columnID), page)

	body, err := fetchPortalHTML(ctx, endpoint)
	if err != nil {
		return nil, err
	}
	parsed := ParsePortalList(body, base)
	if len(parsed.Items) > 0 {
		return parsed.Items, nil
	}
	// 如直属列表为空（如聚合下载/单篇栏目），回退到 info.do
	infoEndpoint := fmt.Sprintf("%sinfo.do?columnId=%s", base, url.QueryEscape(columnID))
	infoBody, infoErr := fetchPortalHTML(ctx, infoEndpoint)
	if infoErr != nil {
		return parsed.Items, nil
	}
	return ParsePortalList(infoBody, base).Items, nil
}

// FetchPortalDownloads 拉取资料下载聚合栏目（columnId=344）并按子栏目分组。
// 一次请求取回最多 80 条，避免为 11 个子栏目分别发请求。
func FetchPortalDownloads(ctx context.Context, academicBase string) ([]PortalDownloadGroup, error) {
	base := HomepageBaseFromAcademic(academicBase)
	endpoint := fmt.Sprintf("%sinfoArticleList.do?sortColumn=publicationDate&pagingNumberPer=80&columnId=344&sortDirection=-1&pagingPage=1", base)
	body, err := fetchPortalHTML(ctx, endpoint)
	if err != nil {
		return nil, err
	}
	parsed := ParsePortalList(body, base)
	grouped := make([]PortalDownloadGroup, len(PortalDownloadGroups))
	byID := make(map[int]int, len(PortalDownloadGroups))
	for i, group := range PortalDownloadGroups {
		grouped[i] = PortalDownloadGroup{ID: group.ID, Name: group.Name}
		byID[group.ID] = i
	}
	for _, item := range parsed.Items {
		columnID, err := strconv.Atoi(item.ColumnID)
		idx, ok := byID[columnID]
		if err != nil || !ok {
			// 聚合列表的部分链接不带 columnId，与 Web 一致归入最后一个子栏目。
			idx = len(grouped) - 1
		}
		if len(grouped[idx].Items) >= 6 {
			continue
		}
		grouped[idx].Items = append(grouped[idx].Items, item)
	}
	nonEmpty := grouped[:0]
	for _, group := range grouped {
		if len(group.Items) > 0 {
			nonEmpty = append(nonEmpty, group)
		}
	}
	return nonEmpty, nil
}

// FetchPortalColumnPage 拉取单篇栏目页（info.do?columnId=...），同时返回可能存在的文章列表与单页正文（机构与制度等）。
func FetchPortalColumnPage(ctx context.Context, academicBase, columnID string) (PortalColumnPage, error) {
	base := HomepageBaseFromAcademic(academicBase)
	endpoint := fmt.Sprintf("%sinfo.do?columnId=%s", base, url.QueryEscape(columnID))
	body, err := fetchPortalHTML(ctx, endpoint)
	if err != nil {
		return PortalColumnPage{}, err
	}
	page := ParsePortalList(body, base)
	page.ColumnID = columnID
	page.Article = ParsePortalColumnArticle(columnID, body, base)
	return page, nil
}

// FetchPortalArticle 拉取门户文章正文（无需登录）。
func FetchPortalArticle(ctx context.Context, academicBase, articleID string) (PortalArticleDetail, error) {
	base := HomepageBaseFromAcademic(academicBase)
	endpoint := fmt.Sprintf("%sinfoSingleArticle.do?articleId=%s", base, url.QueryEscape(articleID))

	body, err := fetchPortalHTML(ctx, endpoint)
	if err != nil {
		return PortalArticleDetail{}, err
	}
	return ParsePortalArticle(articleID, body, base), nil
}

// SearchPortal 提交门户站内搜索（POST findArticleList.do，无需登录）。
func SearchPortal(ctx context.Context, academicBase, keyword, columnID string) ([]PortalArticleItem, error) {
	text := strings.TrimSpace(keyword)
	if text == "" {
		return []PortalArticleItem{}, nil
	}
	if strings.TrimSpace(columnID) == "" {
		columnID = "354"
	}
	base := HomepageBaseFromAcademic(academicBase)
	form := url.Values{}
	form.Set("pubStatus", "")
	form.Set("domainColumnId", columnID)
	form.Set("includeSubColumn", "1")
	form.Set("keyword", text)

	body, err := postPortalForm(ctx, base+"findArticleList.do", form)
	if err != nil {
		return nil, err
	}
	return ParsePortalSearch(body, base), nil
}

type portalHTTPClientKey struct{}

// WithPortalHTTPClient 向 ctx 注入带 aTrust 网关会话的 HTTP 客户端，
// 使教务处公开门户（/homepage/*）在校外 aTrust WebProxy 模式下也可携带 sdp_user_token 访问。
func WithPortalHTTPClient(ctx context.Context, client *http.Client) context.Context {
	if client == nil {
		return ctx
	}
	return context.WithValue(ctx, portalHTTPClientKey{}, client)
}

func portalClientFromContext(ctx context.Context) *http.Client {
	if ctx == nil {
		return nil
	}
	client, _ := ctx.Value(portalHTTPClientKey{}).(*http.Client)
	return client
}

func fetchPortalHTML(ctx context.Context, endpoint string) (string, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, endpoint, nil)
	if err != nil {
		return "", err
	}
	return doPortalRequest(req)
}

func postPortalForm(ctx context.Context, endpoint string, form url.Values) (string, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, endpoint, strings.NewReader(form.Encode()))
	if err != nil {
		return "", err
	}
	req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
	return doPortalRequest(req)
}

func doPortalRequest(req *http.Request) (string, error) {
	req.Header.Set("User-Agent", "BetterHRBUST-TUI/1.6")
	client := portalClientFromContext(req.Context())
	portalHost := atrust.DefaultPortalHost
	if client != nil {
		if gw, ok := client.Jar.(*atrust.Session); ok && gw != nil {
			portalHost = gw.PortalHost()
		}
	} else {
		client = &http.Client{
			Timeout: 15 * time.Second,
			CheckRedirect: func(next *http.Request, via []*http.Request) error {
				if atrust.IsPortalLoginURLForHost(next.URL.String(), portalHost) {
					return http.ErrUseLastResponse
				}
				if len(via) > 0 && via[0].Method == http.MethodPost &&
					atrust.IsVerifyURLForHost(next.URL.String(), portalHost) {
					return http.ErrUseLastResponse
				}
				if len(via) >= 10 {
					return http.ErrUseLastResponse
				}
				return nil
			},
		}
	}
	resp, err := client.Do(req)
	if err != nil {
		return "", fmt.Errorf("连接教务处门户失败：%w", err)
	}
	defer resp.Body.Close()
	if resp.StatusCode >= 300 && resp.StatusCode < 400 {
		if loc := strings.TrimSpace(resp.Header.Get("Location")); loc != "" {
			resolvedLoc := loc
			if resp.Request != nil && resp.Request.URL != nil {
				if rel, parseErr := url.Parse(loc); parseErr == nil {
					resolvedLoc = resp.Request.URL.ResolveReference(rel).String()
				}
			}
			if atrust.IsPortalLoginURLForHost(resolvedLoc, portalHost) ||
				atrust.IsVerifyURLForHost(resolvedLoc, portalHost) {
				return "", ErrVPNExpired
			}
		}
		if resp.Request != nil && resp.Request.URL != nil &&
			atrust.IsVerifyURLForHost(resp.Request.URL.String(), portalHost) {
			return "", ErrVPNExpired
		}
	}
	if resp.Request != nil && resp.Request.URL != nil &&
		atrust.IsPortalLoginURLForHost(resp.Request.URL.String(), portalHost) {
		return "", ErrVPNExpired
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return "", fmt.Errorf("教务处门户返回 HTTP %d", resp.StatusCode)
	}
	raw, err := io.ReadAll(io.LimitReader(resp.Body, 4*1024*1024))
	if err != nil {
		return "", err
	}
	if gw, ok := client.Jar.(*atrust.Session); ok && gw != nil {
		_ = gw.Save("")
	}
	decoded := decodeBody(raw, resp.Header.Get("Content-Type"))
	if atrust.LooksLikePortalShell(decoded) {
		return "", ErrVPNExpired
	}
	return decoded, nil
}

// ParsePortalList 解析门户列表页（含分页统计与翻页状态）。
func ParsePortalList(rawHTML, base string) PortalColumnPage {
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return PortalColumnPage{Items: []PortalArticleItem{}}
	}
	seen := map[string]bool{}
	items := make([]PortalArticleItem, 0, 20)

	// 优先按 <li> 提取（与 TRS 列表与 web/src/services/portal/parser.js 对齐）
	for _, li := range queryAll(doc, "li") {
		a := queryFirst(li, "a[href]")
		if a == nil {
			continue
		}
		href := cleanPortalHref(attrOf(a, "href"))
		isArticle := articleIDRe.MatchString(href)
		isNews := portalNewsHostRe.MatchString(href)
		if !isArticle && !isNews {
			continue
		}
		date := dateRe.FindString(nodeText(li))
		if date == "" {
			continue
		}
		id := submatch1(articleIDRe, href)
		colID := submatch1(columnIDRe, href)
		title := collapseSpace(decodeEntities(nodeText(a)))
		if title == "" {
			continue
		}
		dedupeKey := id
		if dedupeKey == "" {
			dedupeKey = href
		}
		if seen[dedupeKey] {
			continue
		}
		seen[dedupeKey] = true
		items = append(items, PortalArticleItem{
			ID:       id,
			ColumnID: colID,
			Title:    title,
			Date:     date,
			URL:      resolvePortalHref(href, base, id),
			External: isNews,
		})
	}

	// 若未命中 <li> 列表，回退到任意 <a href="...articleId=...">（兼容简化页面/侧边块）
	if len(items) == 0 {
		for _, a := range queryAll(doc, "a[href]") {
			href := cleanPortalHref(attrOf(a, "href"))
			id := submatch1(articleIDRe, href)
			if id == "" || seen[id] {
				continue
			}
			title := collapseSpace(decodeEntities(nodeText(a)))
			if title == "" {
				continue
			}
			seen[id] = true
			date := ""
			if a.Parent != nil {
				date = dateRe.FindString(nodeText(a.Parent))
			}
			items = append(items, PortalArticleItem{
				ID:       id,
				ColumnID: submatch1(columnIDRe, href),
				Title:    title,
				Date:     date,
				URL:      resolvePortalHref(href, base, id),
			})
		}
	}

	var pager *PortalPager
	if m := portalPagerRe.FindStringSubmatch(rawHTML); len(m) == 4 {
		total, _ := strconv.Atoi(strings.ReplaceAll(m[1], ",", ""))
		page, _ := strconv.Atoi(m[2])
		pageCount, _ := strconv.Atoi(m[3])
		pager = &PortalPager{Total: total, Page: page, PageCount: pageCount}
	}
	return PortalColumnPage{
		Items:  items,
		Pager:  pager,
		NextOn: portalNextOnRe.MatchString(rawHTML),
	}
}

// ParsePortalSearch 解析门户站内搜索结果页（tr.classicLookN）。
func ParsePortalSearch(rawHTML, base string) []PortalArticleItem {
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return []PortalArticleItem{}
	}
	items := make([]PortalArticleItem, 0)
	for _, row := range queryAll(doc, "tr") {
		if !hasClassPrefix(row, "classicLook") {
			continue
		}
		var target *html.Node
		var href string
		for _, a := range queryAll(row, "a[href]") {
			cand := cleanPortalHref(attrOf(a, "href"))
			if articleIDRe.MatchString(cand) {
				target = a
				href = cand
				break
			}
		}
		if target == nil {
			continue
		}
		tdNodes := rowCells(row)
		cells := make([]string, len(tdNodes))
		for i, td := range tdNodes {
			cells[i] = collapseSpace(decodeEntities(nodeText(td)))
		}
		col := ""
		if len(cells) > 1 {
			col = cells[1]
		}
		date := ""
		for _, c := range cells {
			if len(c) == 10 && dateRe.MatchString(c) {
				date = c
				break
			}
		}
		id := submatch1(articleIDRe, href)
		items = append(items, PortalArticleItem{
			ID:       id,
			ColumnID: submatch1(columnIDRe, href),
			Column:   col,
			Title:    collapseSpace(decodeEntities(nodeText(target))),
			Date:     date,
			URL:      resolvePortalHref(href, base, id),
		})
	}
	return items
}

// ParsePortalArticle 解析门户文章详情页（优先提取 #thirdcontent 正文、附件与图片）。
func ParsePortalArticle(id, rawHTML, base string) PortalArticleDetail {
	detail := PortalArticleDetail{ID: id}
	if m := portalTitleTagRe.FindStringSubmatch(rawHTML); len(m) == 2 {
		detail.Title = toPortalText(m[1])
	}
	detail.Date = submatch1(portalDateFieldRe, rawHTML)
	detail.Views = submatch1(portalViewsRe, rawHTML)

	doc, err := parseHTML(rawHTML)
	if err != nil {
		detail.Content = rawHTML
		if detail.Title == "" {
			detail.Title = "文章 #" + id
		}
		return detail
	}

	third := queryFirst(doc, "#thirdcontent")
	if third != nil {
		stripPortalChromeNodes(third, detail.Title)
		detail.Attachments, detail.Images = collectPortalMedia(third, base)
		detail.HTML = cleanHTMLString(nodeInnerHTML(third))
		detail.Content = extractReadableBlocks(third, detail.Title)
		if detail.Content == "" && len(detail.Images) > 0 {
			detail.Content = "[图片内容]"
		}
		detail.Meta = formatPortalMeta(detail.Date, detail.Views)
		if detail.Title == "" {
			detail.Title = "文章 #" + id
		}
		return detail
	}

	// 回退解析（无 #thirdcontent 时兼容简单文章页）
	return parsePortalFallbackArticle(id, doc, detail, base)
}

// ParsePortalColumnArticle 解析单篇栏目页（info.do?columnId=...）里的 #article 正文（不含文章时返回 nil）。
func ParsePortalColumnArticle(columnID, rawHTML, base string) *PortalArticleDetail {
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return nil
	}
	article := queryFirst(doc, "#article")
	if article == nil {
		return nil
	}
	title := collapseSpace(decodeEntities(nodeText(queryFirst(article, "h2"))))
	infoNode := queryFirst(article, "#articleInfo")
	infoText := nodeText(infoNode)
	if infoText == "" {
		infoText = nodeText(article)
	}
	date := submatch1(portalDateFieldRe, infoText)
	views := submatch1(portalViewsRe, infoText)

	// 克隆前提取：跳过 h2、#articleInfo、hr 及首段重复标题
	removeDirectOrNested(article, func(n *html.Node) bool {
		return n.Type == html.ElementNode && (strings.EqualFold(n.Data, "h2") ||
			attrOf(n, "id") == "articleInfo" ||
			strings.EqualFold(n.Data, "hr"))
	})
	if title != "" {
		if firstP := queryFirst(article, "p"); firstP != nil && collapseSpace(decodeEntities(nodeText(firstP))) == title {
			detachNode(firstP)
		}
	}

	bodyHTML := cleanHTMLString(nodeInnerHTML(article))
	text := extractReadableBlocks(article, title)
	hasMedia := portalImgTagRe.MatchString(bodyHTML)
	if text == "" && !hasMedia {
		return nil
	}
	attachments, images := collectPortalMedia(article, base)
	if text == "" && len(images) > 0 {
		text = "[图片表格内容，请在图形界面或浏览器查看]"
	}
	return &PortalArticleDetail{
		ID:          columnID,
		Title:       title,
		Date:        date,
		Views:       views,
		Meta:        formatPortalMeta(date, views),
		Content:     text,
		HTML:        bodyHTML,
		Images:      images,
		Attachments: attachments,
	}
}

func parsePortalFallbackArticle(id string, doc *html.Node, detail PortalArticleDetail, base string) PortalArticleDetail {
	var bodyNodes []*html.Node
	var walk func(*html.Node)
	walk = func(n *html.Node) {
		if n.Type == html.ElementNode {
			cls := attrOf(n, "class")
			if detail.Title == "" && (n.Data == "h1" || n.Data == "h2" || strings.Contains(cls, "title") || strings.Contains(cls, "articleTitle")) {
				t := collapseSpace(decodeEntities(nodeText(n)))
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
	lines := make([]string, 0, 16)
	for _, n := range bodyNodes {
		if n.Data != "p" && n.Data != "div" {
			continue
		}
		t := collapseSpace(decodeEntities(nodeText(n)))
		if t == "" || seenLine[t] || t == detail.Title {
			continue
		}
		seenLine[t] = true
		lines = append(lines, t)
	}
	if len(lines) == 0 {
		lines = append(lines, collapseSpace(decodeEntities(nodeText(doc))))
	}
	if detail.Title == "" {
		detail.Title = "文章 #" + id
	}
	detail.Attachments, detail.Images = collectPortalMedia(doc, base)
	detail.Content = strings.Join(lines, "\n\n")
	detail.Meta = formatPortalMeta(detail.Date, detail.Views)
	return detail
}

func stripPortalChromeNodes(root *html.Node, title string) {
	removeDirectOrNested(root, func(n *html.Node) bool {
		if n.Type != html.ElementNode {
			return false
		}
		tag := strings.ToLower(n.Data)
		if tag == "script" || tag == "style" || tag == "noscript" {
			return true
		}
		if tag == "img" && strings.Contains(strings.ToLower(attrOf(n, "src")), "fckeditor") && strings.HasSuffix(strings.ToLower(attrOf(n, "src")), ".gif") {
			return true
		}
		if tag != "div" && tag != "p" && tag != "li" {
			return false
		}
		text := collapseSpace(decodeEntities(nodeText(n)))
		if text == "" || len([]rune(text)) > 300 {
			return false
		}
		if strings.Contains(text, "您当前的位置") {
			return true
		}
		if title != "" && text == title {
			return true
		}
		if strings.Contains(text, "发布日期") && len([]rune(text)) < 80 {
			return true
		}
		if strings.Contains(text, "浏览次数") && len([]rune(text)) < 80 {
			return true
		}
		return false
	})
}

func removeDirectOrNested(root *html.Node, pred func(*html.Node) bool) {
	var victims []*html.Node
	var walk func(*html.Node)
	walk = func(n *html.Node) {
		for c := n.FirstChild; c != nil; c = c.NextSibling {
			if pred(c) {
				victims = append(victims, c)
				continue
			}
			walk(c)
		}
	}
	walk(root)
	for _, v := range victims {
		detachNode(v)
	}
}

func detachNode(n *html.Node) {
	if n != nil && n.Parent != nil {
		n.Parent.RemoveChild(n)
	}
}

func collectPortalMedia(root *html.Node, base string) ([]PortalAttachment, []string) {
	var attachments []PortalAttachment
	var images []string
	seenImg := map[string]bool{}
	seenAtt := map[string]bool{}

	for _, a := range queryAll(root, "a[href]") {
		href := cleanPortalHref(attrOf(a, "href"))
		if isPortalAttachmentHref(href) {
			resolved := resolvePortalHref(href, base, "")
			if resolved != "" && !seenAtt[resolved] {
				seenAtt[resolved] = true
				name := collapseSpace(decodeEntities(nodeText(a)))
				if name == "" {
					name = "附件"
				}
				attachments = append(attachments, PortalAttachment{Name: name, Href: resolved})
			}
		}
	}
	for _, img := range queryAll(root, "img[src]") {
		src := cleanPortalHref(attrOf(img, "src"))
		if src == "" || strings.Contains(strings.ToLower(src), "fckeditor") {
			continue
		}
		resolved := resolvePortalHref(src, base, "")
		if resolved != "" && !seenImg[resolved] {
			seenImg[resolved] = true
			images = append(images, resolved)
		}
	}
	return attachments, images
}

func isPortalAttachmentHref(href string) bool {
	lower := strings.ToLower(href)
	if strings.Contains(lower, "downloadtheolfile") {
		return true
	}
	for _, ext := range []string{".pdf", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx", ".zip", ".rar"} {
		if strings.HasSuffix(lower, ext) || strings.Contains(lower, ext+"?") {
			return true
		}
	}
	return false
}

func extractReadableBlocks(root *html.Node, title string) string {
	var lines []string
	seen := map[string]bool{}
	for _, p := range queryAll(root, "p, tr, li, h3, h4") {
		t := collapseSpace(decodeEntities(nodeText(p)))
		if t == "" || seen[t] || (title != "" && t == title) {
			continue
		}
		seen[t] = true
		lines = append(lines, t)
	}
	if len(lines) == 0 {
		t := collapseSpace(decodeEntities(nodeText(root)))
		if t != "" && t != title {
			lines = append(lines, t)
		}
	}
	return strings.Join(lines, "\n\n")
}

func formatPortalMeta(date, views string) string {
	var parts []string
	if date != "" {
		parts = append(parts, "发布日期："+date)
	}
	if views != "" {
		parts = append(parts, "浏览次数："+views)
	}
	return strings.Join(parts, " · ")
}

func cleanHTMLString(raw string) string {
	cleaned := portalFckIconRe.ReplaceAllString(raw, "")
	return strings.TrimSpace(cleaned)
}

func cleanPortalHref(href string) string {
	decoded := decodeEntities(strings.TrimSpace(href))
	return strings.TrimSpace(portalJSessRe.ReplaceAllString(decoded, ""))
}

func resolvePortalHref(href, base, articleID string) string {
	raw := cleanPortalHref(href)
	if raw == "" || strings.HasPrefix(raw, "#") {
		if articleID != "" && base != "" {
			return base + "infoSingleArticle.do?articleId=" + articleID
		}
		return ""
	}
	lower := strings.ToLower(raw)
	if strings.HasPrefix(lower, "javascript:") || strings.HasPrefix(lower, "data:") || strings.HasPrefix(lower, "mailto:") {
		return ""
	}
	if strings.HasPrefix(lower, "http://") || strings.HasPrefix(lower, "https://") {
		return raw
	}
	baseURL, err := url.Parse(HomepageBaseFromAcademic(base))
	if err != nil {
		return raw
	}
	ref, err := url.Parse(raw)
	if err != nil {
		return raw
	}
	return baseURL.ResolveReference(ref).String()
}

func submatch1(re *regexp.Regexp, s string) string {
	if m := re.FindStringSubmatch(s); len(m) >= 2 {
		return strings.TrimSpace(m[1])
	}
	return ""
}

func hasClassPrefix(node *html.Node, prefix string) bool {
	for _, cls := range strings.Fields(attrOf(node, "class")) {
		if strings.HasPrefix(cls, prefix) {
			return true
		}
	}
	return false
}

func toPortalText(raw string) string {
	stripped := htmlTagStripRe.ReplaceAllString(raw, " ")
	return collapseSpace(decodeEntities(stripped))
}

func collapseSpace(s string) string {
	return strings.Join(strings.Fields(s), " ")
}

func nodeAttr(n *html.Node, key string) string {
	return attrOf(n, key)
}
