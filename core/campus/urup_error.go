package campus

import (
	"context"
	"fmt"
	"net/url"
	"regexp"
	"strings"

	"golang.org/x/net/html"
)

// UrupError 表示教务系统在 HTTP 200 下返回的「提示信息」错误页。
type UrupError struct {
	Code    string `json:"code"`
	Message string `json:"message"`
}

func (e *UrupError) Error() string {
	if e == nil {
		return ""
	}
	return e.Message
}

var (
	urupTitlePattern     = regexp.MustCompile(`(?is)<title>\s*提示信息\s*</title>`)
	urupTimestampPattern = regexp.MustCompile(`\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}`)
	urupNodePattern      = regexp.MustCompile(`\bTA\d+\b`)
	urupNumericPattern   = regexp.MustCompile(`^-?\d+$`)
	urupInputErrPattern  = regexp.MustCompile(`(?i)^For input string`)
)

// IsUrupErrorPage 判断 HTML 是否为 URP 教务系统的「提示信息」错误页。
func IsUrupErrorPage(rawHTML string) bool {
	return urupTitlePattern.MatchString(rawHTML)
}

// ParseUrupError 解析 URP「提示信息」错误页内容；非错误页返回 nil。
//
// 与 web/src/services/academic/parser.js 的 parseUrupError 对齐。
func ParseUrupError(rawHTML string) *UrupError {
	if !IsUrupErrorPage(rawHTML) {
		return nil
	}
	doc, err := parseHTML(rawHTML)
	if err != nil {
		return &UrupError{Message: describeUrupErrorCode("")}
	}
	cell := queryFirst(doc, "#content_margin")
	raw := collapseSpace(nodeText(cell))
	cleaned := urupTimestampPattern.ReplaceAllString(raw, "")
	cleaned = urupNodePattern.ReplaceAllString(cleaned, "")
	code := strings.TrimSpace(collapseSpace(cleaned))
	return &UrupError{
		Code:    code,
		Message: describeUrupErrorCode(code),
	}
}

func describeUrupErrorCode(code string) string {
	text := strings.TrimSpace(code)
	switch {
	case text == "":
		return "教务系统返回了提示信息页，未取到具体原因"
	case urupInputErrPattern.MatchString(text):
		return "查询参数为空或格式不正确"
	case text == "null":
		return "教务未返回数据，请更换筛选条件重试"
	case text == "-1":
		return "教务会话无效，请重新登录后重试"
	case text == "-2":
		return "查询条件不合法（周次、星期需为有效值）"
	case urupNumericPattern.MatchString(text):
		return fmt.Sprintf("教务拒绝了本次查询（返回码 %s）", text)
	default:
		return text
	}
}

func checkUrupError(rawHTML string) error {
	if ue := ParseUrupError(rawHTML); ue != nil {
		return ue
	}
	return nil
}

func parseHTML(rawHTML string) (*html.Node, error) {
	return html.Parse(strings.NewReader(stripHTMLComments(rawHTML)))
}

func (s *Service) requireSession() error {
	if s == nil || s.session == nil || !s.session.HasCookies() {
		return ErrNoSession
	}
	return nil
}

func (s *Service) getPage(ctx context.Context, path string) (*Response, error) {
	if err := s.requireSession(); err != nil {
		return nil, err
	}
	reqCtx, cancel := contextWithTimeout(ctx, RequestTimeout)
	defer cancel()
	resp, err := s.clientFor().Get(reqCtx, path)
	if err != nil {
		return nil, err
	}
	if isLoginPage(resp.HTML) {
		return nil, ErrSessionExpired
	}
	return resp, nil
}

func (s *Service) postFormPage(ctx context.Context, path string, form url.Values) (*Response, error) {
	if err := s.requireSession(); err != nil {
		return nil, err
	}
	reqCtx, cancel := contextWithTimeout(ctx, RequestTimeout)
	defer cancel()
	resp, err := s.clientFor().PostForm(reqCtx, path, form)
	if err != nil {
		return nil, err
	}
	if isLoginPage(resp.HTML) {
		return nil, ErrSessionExpired
	}
	return resp, nil
}

func (s *Service) postFormGBKPage(
	ctx context.Context,
	path string,
	fields []FormField,
	referer string,
) (*Response, error) {
	if err := s.requireSession(); err != nil {
		return nil, err
	}
	reqCtx, cancel := contextWithTimeout(ctx, RequestTimeout)
	defer cancel()
	resp, err := s.clientFor().PostFormGBK(reqCtx, path, fields, referer)
	if err != nil {
		return nil, err
	}
	if isLoginPage(resp.HTML) {
		return nil, ErrSessionExpired
	}
	return resp, nil
}
