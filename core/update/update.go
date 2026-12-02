// Package update 实现 GitHub Release 版本检测，对齐 web/src/services/update.js 与 Android UpdateRepository。
package update

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"regexp"
	"strconv"
	"strings"
	"time"
)

const (
	// Repo 是 GitHub 仓库标识。
	Repo = "Glassous/BetterHRBUST"
	// ReleaseAPI 是 GitHub Latest Release REST 接口。
	ReleaseAPI = "https://api.github.com/repos/" + Repo + "/releases/latest"
	// ReleasesPage 是 GitHub Releases 页面地址。
	ReleasesPage = "https://github.com/" + Repo + "/releases"

	maxReleaseBytes = 1 << 20
)

// ReleaseInfo 表示解析后的最新版本信息。
type ReleaseInfo struct {
	Version     string `json:"version"`
	Title       string `json:"title"`
	Notes       string `json:"notes"`
	ReleaseURL  string `json:"releaseUrl"`
	PublishedAt string `json:"publishedAt"`
}

// CheckResult 表示与当前版本号对比后的检测结果。
type CheckResult struct {
	HasUpdate bool         `json:"hasUpdate"`
	Current   string       `json:"current"`
	Release   *ReleaseInfo `json:"release,omitempty"`
}

// Client 是 GitHub Release 检测客户端。
type Client struct {
	HTTP      *http.Client
	APIURL    string
	PageURL   string
	UserAgent string
}

// NewClient 构造版本检测客户端；apiURL 留空使用官方 ReleaseAPI。
func NewClient(apiURL string) *Client {
	target := strings.TrimSpace(apiURL)
	if target == "" {
		target = ReleaseAPI
	}
	return &Client{
		HTTP:      &http.Client{Timeout: 10 * time.Second},
		APIURL:    target,
		PageURL:   ReleasesPage,
		UserAgent: "BetterHRBUST/2.0",
	}
}

var versionExtractRe = regexp.MustCompile(`\d+(?:\.\d+)*`)

// NormalizeVersion 剥离 v / desktop-v / android-v 等前缀，仅保留数字点分版本段。
func NormalizeVersion(raw string) string {
	return versionExtractRe.FindString(raw)
}

// CompareVersions 对比两个版本字符串（缺位按 0 补齐），a > b 返回 1，a < b 返回 -1，相等返回 0。
func CompareVersions(a, b string) int {
	left := splitVersion(NormalizeVersion(a))
	right := splitVersion(NormalizeVersion(b))
	n := len(left)
	if len(right) > n {
		n = len(right)
	}
	for i := 0; i < n; i++ {
		var l, r int
		if i < len(left) {
			l = left[i]
		}
		if i < len(right) {
			r = right[i]
		}
		if l > r {
			return 1
		}
		if l < r {
			return -1
		}
	}
	return 0
}

func splitVersion(norm string) []int {
	if norm == "" {
		return nil
	}
	segs := strings.Split(norm, ".")
	out := make([]int, len(segs))
	for i, s := range segs {
		v, err := strconv.Atoi(s)
		if err == nil {
			out[i] = v
		}
	}
	return out
}

// IsNewerVersion 判断 candidate 是否严格新于 current；任一侧无法解析时返回 false。
func IsNewerVersion(candidate, current string) bool {
	if NormalizeVersion(candidate) == "" || NormalizeVersion(current) == "" {
		return false
	}
	return CompareVersions(candidate, current) > 0
}

// FetchLatestRelease 拉取 GitHub 最新 Release；无 Release（404）或 tag 无法提取版本号时返回 (nil, nil)。
func (c *Client) FetchLatestRelease(ctx context.Context) (*ReleaseInfo, error) {
	apiURL := ReleaseAPI
	pageURL := ReleasesPage
	ua := "BetterHRBUST/2.0"
	httpClient := http.DefaultClient
	if c != nil {
		if strings.TrimSpace(c.APIURL) != "" {
			apiURL = c.APIURL
		}
		if strings.TrimSpace(c.PageURL) != "" {
			pageURL = c.PageURL
		}
		if strings.TrimSpace(c.UserAgent) != "" {
			ua = c.UserAgent
		}
		if c.HTTP != nil {
			httpClient = c.HTTP
		}
	}

	req, err := http.NewRequestWithContext(ctx, http.MethodGet, apiURL, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("Accept", "application/vnd.github+json")
	req.Header.Set("X-GitHub-Api-Version", "2022-11-28")
	req.Header.Set("Cache-Control", "no-store")
	req.Header.Set("User-Agent", ua)

	resp, err := httpClient.Do(req)
	if err != nil {
		return nil, fmt.Errorf("检查更新网络失败：%w", err)
	}
	defer resp.Body.Close()

	if resp.StatusCode == http.StatusNotFound {
		return nil, nil
	}
	if resp.StatusCode == http.StatusForbidden || resp.StatusCode == http.StatusTooManyRequests {
		return nil, errors.New("请求过于频繁，请稍后再试")
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, fmt.Errorf("GitHub API 返回 %d", resp.StatusCode)
	}

	body, err := io.ReadAll(io.LimitReader(resp.Body, maxReleaseBytes))
	if err != nil {
		return nil, err
	}
	var data struct {
		TagName     string `json:"tag_name"`
		Name        string `json:"name"`
		Body        string `json:"body"`
		HTMLURL     string `json:"html_url"`
		PublishedAt string `json:"published_at"`
	}
	if err := json.Unmarshal(body, &data); err != nil {
		return nil, fmt.Errorf("解析 Release 响应失败：%w", err)
	}
	rawVer := data.TagName
	if strings.TrimSpace(rawVer) == "" {
		rawVer = data.Name
	}
	version := NormalizeVersion(rawVer)
	if version == "" {
		return nil, nil
	}
	title := strings.TrimSpace(data.Name)
	if title == "" {
		title = strings.TrimSpace(data.TagName)
	}
	releaseURL := strings.TrimSpace(data.HTMLURL)
	if releaseURL == "" {
		releaseURL = pageURL
	}
	return &ReleaseInfo{
		Version:     version,
		Title:       title,
		Notes:       strings.TrimSpace(data.Body),
		ReleaseURL:  releaseURL,
		PublishedAt: strings.TrimSpace(data.PublishedAt),
	}, nil
}

// CheckUpdate 拉取最新 Release 并与 currentVersion 比对。
func (c *Client) CheckUpdate(ctx context.Context, currentVersion string) (CheckResult, error) {
	rel, err := c.FetchLatestRelease(ctx)
	if err != nil {
		return CheckResult{Current: currentVersion}, err
	}
	hasUpdate := rel != nil && IsNewerVersion(rel.Version, currentVersion)
	return CheckResult{
		HasUpdate: hasUpdate,
		Current:   currentVersion,
		Release:   rel,
	}, nil
}
