package campus

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net/url"
	"regexp"
	"strconv"
	"strings"
	"unicode/utf8"

	"golang.org/x/net/html"
)

const evaluationListPath = "eva/index/resultlist.jsdo"

// EvaluationTask 表示教学评价列表中的一条任务（待评或已评）。
type EvaluationTask struct {
	Key       string `json:"key"`
	Teacher   string `json:"teacher"`
	Course    string `json:"course"`
	Status    string `json:"status"`
	Pending   bool   `json:"pending"`
	Completed bool   `json:"completed"`
	URL       string `json:"url"`
	ResultURL string `json:"resultUrl"`
}

// EvaluationOption 表示问卷单选组中的一个选项。
type EvaluationOption struct {
	Value string `json:"value"`
	Label string `json:"label"`
}

// EvaluationGroup 表示问卷中的一道单选题。
type EvaluationGroup struct {
	Name     string             `json:"name"`
	Question string             `json:"question"`
	Options  []EvaluationOption `json:"options"`
}

// EvaluationComment 表示问卷中的一道文字评价框。
type EvaluationComment struct {
	Name      string `json:"name"`
	Question  string `json:"question"`
	MaxLength int    `json:"maxLength"`
}

// EvaluationForm 表示解析后的教学评价问卷（保留隐藏令牌等固定字段与提交编码）。
type EvaluationForm struct {
	URL      string              `json:"url"`
	Action   string              `json:"action"`
	Encoding string              `json:"encoding"`
	Groups   []EvaluationGroup   `json:"groups"`
	Comments []EvaluationComment `json:"comments"`
	Fields   []FormField         `json:"fields"`
}

// EvaluationSettings 表示用户为一组问卷选择的评分选项索引与文字评语。
type EvaluationSettings struct {
	Ratings  []int    `json:"ratings"`
	Comments []string `json:"comments"`
}

// EvaluationResultTable 表示已评课程的结果明细表。
type EvaluationResultTable struct {
	Headers []string   `json:"headers"`
	Rows    [][]string `json:"rows"`
}

var (
	evaResultStatPattern = regexp.MustCompile(`(?i)resultstat_user\.jsdo`)
	evaNumOnlyPattern    = regexp.MustCompile(`^\d+[.、]?$`)
	evaCrLfPattern       = regexp.MustCompile(`\r?\n`)
)

// EvaluationURL 按当前教务基准地址解析并校验教学评价模块 URL（防止外链跳转与协议降级/升级）。
func EvaluationURL(allowedBase, rawValue, page string) (string, error) {
	normBase, err := NormalizeBase(allowedBase)
	if err != nil {
		return "", err
	}
	allowed, err := url.Parse(normBase)
	if err != nil {
		return "", err
	}
	if strings.TrimSpace(page) == "" {
		page = evaluationListPath
	}
	pageRef, err := url.Parse(strings.TrimSpace(page))
	if err != nil {
		return "", err
	}
	source := allowed.ResolveReference(pageRef)
	base := &url.URL{
		Scheme:   allowed.Scheme,
		Host:     allowed.Host,
		Path:     source.Path,
		RawQuery: source.RawQuery,
	}
	valRef, err := url.Parse(strings.TrimSpace(rawValue))
	if err != nil {
		return "", fmt.Errorf("评价地址不属于学校教学评价模块")
	}
	resolved := base.ResolveReference(valRef)
	if !strings.EqualFold(resolved.Hostname(), allowed.Hostname()) ||
		resolved.User != nil ||
		(resolved.Scheme != "http" && resolved.Scheme != "https") ||
		!strings.HasPrefix(resolved.Path, "/academic/eva/") {
		return "", errors.New("评价地址不属于学校教学评价模块")
	}
	resolved.Scheme = allowed.Scheme
	resolved.Host = allowed.Host
	return resolved.String(), nil
}

// ParseEvaluationTasks 解析教学评价列表页（eva/index/resultlist.jsdo）。
func ParseEvaluationTasks(allowedBase, rawHTML, page string) ([]EvaluationTask, error) {
	if strings.TrimSpace(page) == "" {
		page = evaluationListPath
	}
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return nil, err
	}
	table := queryFirst(doc, "table.infolist_tab")
	if table == nil {
		return nil, errors.New("教学评价列表结构不符，请打开原版教务核对")
	}

	seen := map[string]int{}
	tasks := make([]EvaluationTask, 0)
	for _, row := range tableRows(table) {
		cells := rowCells(row)
		if len(cells) < 4 {
			continue
		}
		teacher := trimmedText(cells[0])
		course := trimmedText(cells[1])
		status := trimmedText(cells[2])
		if teacher == "" || course == "" {
			continue
		}
		identity := teacher + "|" + course
		occ := seen[identity]
		seen[identity] = occ + 1
		key := fmt.Sprintf("%s|%d", identity, occ)

		pending := containsAny(status, []string{"未评估", "未评价", "未完成"})
		completed := containsAny(status, []string{"已评估", "已评价", "已完成"})

		href := strings.TrimSpace(attrOf(queryFirst(cells[3], "a[href]"), "href"))
		taskURL := ""
		if pending && href != "" {
			resolved, err := EvaluationURL(allowedBase, href, page)
			if err != nil {
				return nil, err
			}
			taskURL = resolved
		}
		resultURL := ""
		if completed && evaResultStatPattern.MatchString(href) {
			resolved, err := EvaluationURL(allowedBase, href, page)
			if err != nil {
				return nil, err
			}
			resultURL = resolved
		}

		tasks = append(tasks, EvaluationTask{
			Key:       key,
			Teacher:   teacher,
			Course:    course,
			Status:    status,
			Pending:   pending,
			Completed: completed,
			URL:       taskURL,
			ResultURL: resultURL,
		})
	}
	return tasks, nil
}

// ParseEvaluationForm 解析教学评价问卷表单。对非 POST、非 urlencoded、含附件/验证码的问卷拒绝批量提交。
func ParseEvaluationForm(allowedBase, rawHTML, page, encoding string) (EvaluationForm, error) {
	if strings.TrimSpace(encoding) == "" {
		encoding = "gbk"
	}
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return EvaluationForm{}, err
	}

	form := findEvaluationFormNode(doc)
	if form == nil || !strings.EqualFold(strings.TrimSpace(attrOf(form, "method")), "post") {
		return EvaluationForm{}, errors.New("未取得可提交的评价问卷")
	}
	enctype := strings.TrimSpace(attrOf(form, "enctype"))
	if enctype != "" && !strings.EqualFold(enctype, "application/x-www-form-urlencoded") {
		return EvaluationForm{}, errors.New("该问卷的提交编码暂不支持批量，请在原版页面完成")
	}
	if hasUnsupportedEvalControl(form) {
		return EvaluationForm{}, errors.New("该问卷含附件或验证码，请在原版页面完成")
	}

	labelsByFor := collectForLabels(doc)
	groups := make([]EvaluationGroup, 0)
	groupIndex := map[string]int{}

	for _, input := range queryAll(form, "input") {
		if !strings.EqualFold(strings.TrimSpace(attrOf(input, "type")), "radio") {
			continue
		}
		name := attrOf(input, "name")
		if name == "" || isControlDisabled(input, form) {
			continue
		}
		idx, ok := groupIndex[name]
		if !ok {
			idx = len(groups)
			groupIndex[name] = idx
			groups = append(groups, EvaluationGroup{
				Name:     name,
				Question: evalQuestionFor(input, form, fmt.Sprintf("评价项目 %d", len(groups)+1)),
				Options:  []EvaluationOption{},
			})
		}
		label := resolveRadioLabel(input, form, labelsByFor)
		if label == "" {
			label = fmt.Sprintf("选项 %d", len(groups[idx].Options)+1)
		}
		val, _ := attrValue(input, "value")
		groups[idx].Options = append(groups[idx].Options, EvaluationOption{
			Value: val,
			Label: label,
		})
	}

	comments := make([]EvaluationComment, 0)
	for _, ta := range queryAll(form, "textarea[name]") {
		if isControlDisabled(ta, form) {
			continue
		}
		name := attrOf(ta, "name")
		if name == "" {
			continue
		}
		comments = append(comments, EvaluationComment{
			Name:      name,
			Question:  evalQuestionFor(ta, form, fmt.Sprintf("文字评价 %d", len(comments)+1)),
			MaxLength: parseMaxLength(ta),
		})
	}

	if len(groups) == 0 {
		return EvaluationForm{}, errors.New("问卷中没有可配置的评价选项")
	}

	excluded := map[string]bool{}
	for _, g := range groups {
		excluded[g.Name] = true
	}
	for _, c := range comments {
		excluded[c.Name] = true
	}

	fields := extractPreservedFormFields(form, excluded)
	formURL, err := EvaluationURL(allowedBase, page, page)
	if err != nil {
		return EvaluationForm{}, err
	}
	actionAttr := strings.TrimSpace(attrOf(form, "action"))
	if actionAttr == "" {
		actionAttr = page
	}
	actionURL, err := EvaluationURL(allowedBase, actionAttr, page)
	if err != nil {
		return EvaluationForm{}, err
	}

	return EvaluationForm{
		URL:      formURL,
		Action:   actionURL,
		Encoding: encoding,
		Groups:   groups,
		Comments: comments,
		Fields:   fields,
	}, nil
}

func findEvaluationFormNode(doc *html.Node) *html.Node {
	for _, form := range queryAll(doc, "form") {
		for _, inp := range queryAll(form, "input") {
			if strings.EqualFold(strings.TrimSpace(attrOf(inp, "type")), "radio") {
				return form
			}
		}
	}
	return nil
}

func hasUnsupportedEvalControl(form *html.Node) bool {
	for _, inp := range queryAll(form, "input") {
		typ := strings.ToLower(strings.TrimSpace(attrOf(inp, "type")))
		name := strings.ToLower(strings.TrimSpace(attrOf(inp, "name")))
		if typ == "file" || strings.Contains(name, "captcha") {
			return true
		}
	}
	return false
}

func isControlDisabled(node, form *html.Node) bool {
	if _, ok := attrValue(node, "disabled"); ok {
		return true
	}
	for p := node.Parent; p != nil && p != form; p = p.Parent {
		if p.Type == html.ElementNode && strings.EqualFold(p.Data, "fieldset") {
			if _, ok := attrValue(p, "disabled"); ok {
				return true
			}
		}
	}
	return false
}

func collectForLabels(doc *html.Node) map[string]string {
	out := map[string]string{}
	for _, label := range queryAll(doc, "label[for]") {
		target := attrOf(label, "for")
		if target == "" {
			continue
		}
		if _, exists := out[target]; !exists {
			out[target] = trimmedText(label)
		}
	}
	return out
}

func resolveRadioLabel(input, form *html.Node, labelsByFor map[string]string) string {
	if id := attrOf(input, "id"); id != "" {
		if text := strings.TrimSpace(labelsByFor[id]); text != "" {
			return text
		}
	}
	for p := input.Parent; p != nil && p != form; p = p.Parent {
		if p.Type == html.ElementNode && strings.EqualFold(p.Data, "label") {
			if text := trimmedText(p); text != "" {
				return text
			}
		}
	}
	var sb strings.Builder
	for next := input.NextSibling; next != nil; next = next.NextSibling {
		if next.Type == html.ElementNode && (strings.EqualFold(next.Data, "input") || queryFirst(next, "input") != nil) {
			break
		}
		sb.WriteString(nodeText(next))
	}
	return strings.TrimSpace(sb.String())
}

func evalQuestionFor(el, form *html.Node, fallback string) string {
	var tr *html.Node
	for p := el.Parent; p != nil && p != form; p = p.Parent {
		if p.Type == html.ElementNode && strings.EqualFold(p.Data, "tr") {
			tr = p
			break
		}
	}
	if tr == nil {
		return fallback
	}
	for _, cell := range queryAll(tr, "td, th") {
		if queryFirst(cell, "input, textarea, select") != nil {
			continue
		}
		text := trimmedText(cell)
		if text == "" || evaNumOnlyPattern.MatchString(text) {
			continue
		}
		return text
	}
	return fallback
}

func parseMaxLength(el *html.Node) int {
	raw, ok := attrValue(el, "maxlength")
	if !ok {
		return -1
	}
	n, err := strconv.Atoi(strings.TrimSpace(raw))
	if err != nil || n < 0 {
		return -1
	}
	return n
}

func extractPreservedFormFields(form *html.Node, excluded map[string]bool) []FormField {
	fields := make([]FormField, 0)
	var walk func(*html.Node)
	walk = func(n *html.Node) {
		if n.Type == html.ElementNode {
			tag := strings.ToLower(n.Data)
			if tag == "input" || tag == "select" || tag == "textarea" {
				name := attrOf(n, "name")
				if name != "" && !excluded[name] && !isControlDisabled(n, form) {
					switch tag {
					case "input":
						typ := strings.ToLower(strings.TrimSpace(attrOf(n, "type")))
						switch typ {
						case "submit", "button", "reset", "file", "image":
						case "radio", "checkbox":
							if _, checked := attrValue(n, "checked"); checked {
								fields = append(fields, FormField{Name: name, Value: attrOf(n, "value")})
							}
						default:
							fields = append(fields, FormField{Name: name, Value: attrOf(n, "value")})
						}
					case "textarea":
						fields = append(fields, FormField{Name: name, Value: nodeText(n)})
					case "select":
						options := queryAll(n, "option")
						selected := make([]string, 0)
						for _, opt := range options {
							if _, isSel := attrValue(opt, "selected"); isSel {
								val, ok := attrValue(opt, "value")
								if !ok {
									val = trimmedText(opt)
								}
								selected = append(selected, val)
							}
						}
						if len(selected) == 0 && len(options) > 0 {
							_, multiple := attrValue(n, "multiple")
							if !multiple {
								for _, opt := range options {
									if _, dis := attrValue(opt, "disabled"); !dis {
										val, ok := attrValue(opt, "value")
										if !ok {
											val = trimmedText(opt)
										}
										selected = append(selected, val)
										break
									}
								}
							}
						}
						for _, v := range selected {
							fields = append(fields, FormField{Name: name, Value: v})
						}
					}
				}
				return
			}
		}
		for c := n.FirstChild; c != nil; c = c.NextSibling {
			walk(c)
		}
	}
	walk(form)
	return fields
}

// EvaluationSignature 返回问卷结构签名（题干 + 选项标签 + 评语题干），忽略会刷新的隐藏令牌。
func EvaluationSignature(form EvaluationForm) string {
	type payload struct {
		Groups   [][]any  `json:"groups"`
		Comments []string `json:"comments"`
	}
	p := payload{
		Groups:   make([][]any, 0, len(form.Groups)),
		Comments: make([]string, 0, len(form.Comments)),
	}
	for _, g := range form.Groups {
		labels := make([]string, 0, len(g.Options))
		for _, opt := range g.Options {
			labels = append(labels, opt.Label)
		}
		p.Groups = append(p.Groups, []any{g.Question, labels})
	}
	for _, c := range form.Comments {
		p.Comments = append(p.Comments, c.Question)
	}
	raw, _ := json.Marshal(p)
	return string(raw)
}

// FindUniqueEvaluationTask 根据教师与课程唯一定位评价任务；遇到重名多条时拒绝盲目依赖行序。
func FindUniqueEvaluationTask(list []EvaluationTask, target EvaluationTask) (EvaluationTask, bool, error) {
	var matches []EvaluationTask
	for _, item := range list {
		if item.Teacher == target.Teacher && item.Course == target.Course {
			matches = append(matches, item)
		}
	}
	if len(matches) > 1 {
		return EvaluationTask{}, false, errors.New("同一教师和课程存在多条评价记录，无法可靠核对，已停止，请在原版逐项处理")
	}
	if len(matches) == 0 {
		return EvaluationTask{}, false, nil
	}
	return matches[0], true, nil
}

// QuickEvaluationSettings 按问卷标签预填评分和评语，供提交前核对。
func QuickEvaluationSettings(form EvaluationForm) (EvaluationSettings, error) {
	settings := EvaluationSettings{
		Ratings:  make([]int, len(form.Groups)),
		Comments: make([]string, len(form.Comments)),
	}
	findOption := func(group EvaluationGroup, label string) int {
		for i, option := range group.Options {
			if option.Label == label {
				return i
			}
		}
		return -1
	}
	goodUsed := false
	for i, group := range form.Groups {
		excellent := findOption(group, "优秀")
		if excellent < 0 {
			return EvaluationSettings{}, errors.New("此问卷的评分选项不支持一键预填，请手动配置")
		}
		settings.Ratings[i] = excellent
		// 参照 Hrbust-Auto-Eva 的评分组合，保留末项总评。
		if good := findOption(group, "良好"); !goodUsed && i < len(form.Groups)-1 && good >= 0 {
			settings.Ratings[i] = good
			goodUsed = true
		}
	}
	for i := range settings.Comments {
		settings.Comments[i] = "无"
	}
	if _, err := BuildEvaluationBody(form, settings); err != nil {
		return EvaluationSettings{}, err
	}
	return settings, nil
}

// BuildEvaluationBody 校验评价配置并生成对应表单编码（GBK 或 UTF-8）的请求体。
func BuildEvaluationBody(form EvaluationForm, settings EvaluationSettings) (string, error) {
	if len(settings.Ratings) != len(form.Groups) || len(settings.Comments) != len(form.Comments) {
		return "", errors.New("评价配置与问卷项目数量不一致")
	}
	fields := append([]FormField(nil), form.Fields...)
	for i, group := range form.Groups {
		idx := settings.Ratings[i]
		if idx < 0 || idx >= len(group.Options) {
			return "", errors.New("请为每个评价项目选择选项")
		}
		fields = append(fields, FormField{Name: group.Name, Value: group.Options[idx].Value})
	}
	for i, comment := range form.Comments {
		text := strings.TrimSpace(settings.Comments[i])
		if text == "" {
			return "", errors.New("请填写每项文字评价")
		}
		if comment.MaxLength >= 0 && utf8.RuneCountInString(text) > comment.MaxLength {
			return "", errors.New("文字评价超过原问卷长度限制")
		}
		normalized := evaCrLfPattern.ReplaceAllString(text, "\r\n")
		fields = append(fields, FormField{Name: comment.Name, Value: normalized})
	}
	if strings.HasPrefix(strings.ToLower(strings.TrimSpace(form.Encoding)), "gb") {
		encoded, err := EncodeFormGBK(fields)
		if err != nil {
			return "", errors.New("问卷使用 GBK，评语中含无法编码的字符，请修改后提交")
		}
		return encoded, nil
	}
	return EncodeFormUTF8(fields), nil
}

// ParseEvaluationResult 解析已评估课程的结果详情表（eva/stat/resultstat_user.jsdo）。
func ParseEvaluationResult(rawHTML string) (EvaluationResultTable, error) {
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return EvaluationResultTable{}, err
	}
	table := queryFirst(doc, "table.infolist_tab")
	if table == nil {
		table = queryFirst(doc, "table")
	}
	if table == nil {
		return EvaluationResultTable{}, errors.New("评教结果结构不符，请打开原版教务核对")
	}
	headers := make([]string, 0)
	for _, th := range queryAll(table, "th") {
		if text := collapseSpace(nodeText(th)); text != "" {
			headers = append(headers, text)
		}
	}
	rows := make([][]string, 0)
	for _, tr := range tableRows(table) {
		cells := rowCells(tr)
		if len(cells) == 0 {
			continue
		}
		values := make([]string, 0, len(cells))
		hasContent := false
		for _, td := range cells {
			v := collapseSpace(nodeText(td))
			if v != "" {
				hasContent = true
			}
			values = append(values, v)
		}
		if hasContent {
			rows = append(rows, values)
		}
	}
	return EvaluationResultTable{Headers: headers, Rows: rows}, nil
}

// EvaluationTasks 拉取当前学期教学评价任务列表。
func (s *Service) EvaluationTasks(ctx context.Context) ([]EvaluationTask, error) {
	endpoint := fmt.Sprintf("%s?_t=%d", evaluationListPath, s.now().UnixMilli())
	resp, err := s.getPage(ctx, endpoint)
	if err != nil {
		return nil, err
	}
	return ParseEvaluationTasks(s.BaseURL(), resp.HTML, resp.URL)
}

// EvaluationForm 拉取指定评价任务对应的在线问卷详情。
func (s *Service) EvaluationForm(ctx context.Context, taskURL string) (EvaluationForm, error) {
	target := appendCacheBuster(taskURL, s.now().UnixMilli())
	resp, err := s.getPage(ctx, target)
	if err != nil {
		return EvaluationForm{}, err
	}
	encoding := "gbk"
	if strings.Contains(strings.ToLower(resp.ContentType), "utf-8") {
		encoding = "utf-8"
	}
	return ParseEvaluationForm(s.BaseURL(), resp.HTML, taskURL, encoding)
}

// EvaluationResult 拉取已评课程的结果明细表。
func (s *Service) EvaluationResult(ctx context.Context, resultURL string) (EvaluationResultTable, error) {
	if strings.TrimSpace(resultURL) == "" {
		return EvaluationResultTable{}, errors.New("该课程没有可用的评教结果链接")
	}
	resp, err := s.getPage(ctx, resultURL)
	if err != nil {
		return EvaluationResultTable{}, err
	}
	return ParseEvaluationResult(resp.HTML)
}

// SubmitEvaluationBatch 按模板结构逐门校验并提交待评教学评价；每门重新抓取隐藏令牌且不重试提交。
func (s *Service) SubmitEvaluationBatch(
	ctx context.Context,
	tasks []EvaluationTask,
	template EvaluationForm,
	settings EvaluationSettings,
	onProgress func(task EvaluationTask, stage string),
	shouldStop ...func() bool,
) (int, error) {
	if err := s.requireSession(); err != nil {
		return 0, err
	}
	if _, err := BuildEvaluationBody(template, settings); err != nil {
		return 0, err
	}
	stopRequested := func() bool {
		return len(shouldStop) > 0 && shouldStop[0] != nil && shouldStop[0]()
	}
	signature := EvaluationSignature(template)
	completed := 0
	for _, task := range tasks {
		if stopRequested() {
			return completed, nil
		}
		if !task.Pending || task.URL == "" {
			continue
		}
		if err := ctx.Err(); err != nil {
			return completed, err
		}
		beforeList, err := s.EvaluationTasks(ctx)
		if err != nil {
			return completed, err
		}
		before, ok, err := FindUniqueEvaluationTask(beforeList, task)
		if err != nil {
			return completed, err
		}
		if ok && before.Completed {
			completed++
			if onProgress != nil {
				onProgress(task, "已完成")
			}
			continue
		}
		if !ok || !before.Pending || before.URL == "" {
			return completed, errors.New("评价列表发生变化，已停止，请刷新后核对")
		}
		form, err := s.EvaluationForm(ctx, before.URL)
		if err != nil {
			return completed, err
		}
		if EvaluationSignature(form) != signature {
			return completed, errors.New("该课程的问卷结构不同，已停止，请单独配置")
		}
		if err := ctx.Err(); err != nil {
			return completed, err
		}
		if onProgress != nil {
			onProgress(task, "正在提交")
		}

		body, err := BuildEvaluationBody(form, settings)
		if err != nil {
			return completed, err
		}
		charset := "GBK"
		if !strings.HasPrefix(strings.ToLower(strings.TrimSpace(form.Encoding)), "gb") {
			charset = "UTF-8"
		}
		contentType := "application/x-www-form-urlencoded; charset=" + charset

		reqCtx, cancel := contextWithTimeout(ctx, RequestTimeout)
		postResp, postErr := s.clientFor().PostEncoded(reqCtx, form.Action, body, contentType, form.URL)
		cancel()
		if postErr == nil && isLoginPage(postResp.HTML) {
			return completed, ErrSessionExpired
		}

		afterList, afterErr := s.EvaluationTasks(ctx)
		if afterErr != nil {
			if postErr != nil {
				return completed, postErr
			}
			return completed, afterErr
		}
		after, ok, findErr := FindUniqueEvaluationTask(afterList, task)
		if findErr != nil {
			return completed, findErr
		}
		if !ok || !after.Completed {
			if postErr != nil {
				return completed, postErr
			}
			return completed, errors.New("服务器未确认评价完成，已停止，请刷新列表核对，勿重复提交")
		}
		completed++
		if onProgress != nil {
			onProgress(task, "已完成")
		}
	}
	return completed, nil
}

func appendCacheBuster(rawURL string, tsMillis int64) string {
	u, err := url.Parse(strings.TrimSpace(rawURL))
	if err != nil {
		return rawURL
	}
	q := u.Query()
	q.Set("_t", strconv.FormatInt(tsMillis, 10))
	u.RawQuery = q.Encode()
	return u.String()
}
