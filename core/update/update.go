// Package update 实现版本更新检测：优先自建版本中转接口（COS 附件直链），失败回退 GitHub Release。
package update

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"regexp"
	"runtime"
	"strconv"
	"strings"
	"time"
)

const (
	// Repo 是 GitHub 仓库标识。
	Repo = "Glassous/BetterHRBUST"
	// ReleaseAPI 是 GitHub Latest Release REST 接口。
	ReleaseAPI = "https://api.github.com/repos/" + Repo + "/releases/latest"
	// DefaultMirrorAPI 是自建版本中转公开接口。
	DefaultMirrorAPI = "https://bthadmin.vodyanitsa.top/api/release/latest"
	// ReleasesPage 是 GitHub Releases 页面地址。
	ReleasesPage = "https://github.com/" + Repo + "/releases"

	maxReleaseBytes = 1 << 20
)

// ReleaseAsset 是 Release 附件（中转响应字段；直连 GitHub 时映射 browser_download_url）。
type ReleaseAsset struct {
	Name        string `json:"name"`
	Size        int64  `json:"size"`
	Digest      string `json:"digest"`
	DownloadURL string `json:"downloadUrl"`
	GitHubURL   string `json:"githubUrl"`
	COSURL      string `json:"cosUrl,omitempty"`
	Mirrored    bool   `json:"mirrored"`
}

// ReleaseInfo 表示解析后的最新版本信息。
type ReleaseInfo struct {
	Version     string `json:"version"`
	Title       string `json:"title"`
	Notes       string `json:"notes"`
	ReleaseURL  string `json:"releaseUrl"`
	PublishedAt string `json:"publishedAt"`
	// DownloadURL 为本平台附件直链（中转可用时为 COS 或 GitHub 直链），无匹配附件时为空。
	DownloadURL string         `json:"downloadUrl,omitempty"`
	Assets      []ReleaseAsset `json:"assets,omitempty"`
}

// DownloadTarget 返回浏览器下载目标地址：优先本平台附件直链，回退 Release 页面。
func (r *ReleaseInfo) DownloadTarget() string {
	if r == nil {
		return ReleasesPage
	}
	if u := strings.TrimSpace(r.DownloadURL); u != "" {
		return u
	}
	if u := strings.TrimSpace(r.ReleaseURL); u != "" {
		return u
	}
	return ReleasesPage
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
	// MirrorURL 自建版本中转接口；留空则跳过中转直连 GitHub。
	MirrorURL string
}

// NewClient 构造版本检测客户端；apiURL 留空使用默认中转 + 官方 ReleaseAPI。
// 显式传入自定义 apiURL（如单元测试本地服务）时默认不启用外部中转，避免测试请求外网。
func NewClient(apiURL string) *Client {
	target := strings.TrimSpace(apiURL)
	mirror := DefaultMirrorAPI
	if target != "" {
		mirror = ""
	} else {
		target = ReleaseAPI
	}
	return &Client{
		HTTP:      &http.Client{Timeout: 10 * time.Second},
		APIURL:    target,
		MirrorURL: mirror,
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

// FetchLatestRelease 优先请求自建中转接口，失败或超时自动回退 GitHub Release API；
// 无 Release（404）或 tag 无法提取版本号时返回 (nil, nil)。
func (c *Client) FetchLatestRelease(ctx context.Context) (*ReleaseInfo, error) {
	mirrorURL := ""
	if c != nil && strings.TrimSpace(c.MirrorURL) != "" {
		mirrorURL = strings.TrimSpace(c.MirrorURL)
	}
	if mirrorURL != "" {
		if rel, err := c.fetchFromMirror(ctx, mirrorURL); err == nil && rel != nil {
			return rel, nil
		}
		// 中转不可用、超时或返回无效数据：静默回退 GitHub 直连，行为与原有链路一致
	}
	return c.fetchFromGitHub(ctx)
}

func (c *Client) fetchFromMirror(ctx context.Context, mirrorURL string) (*ReleaseInfo, error) {
	mirrorCtx, cancel := context.WithTimeout(ctx, 6*time.Second)
	defer cancel()

	req, err := http.NewRequestWithContext(mirrorCtx, http.MethodGet, mirrorURL, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("Accept", "application/json")
	req.Header.Set("Cache-Control", "no-cache")
	req.Header.Set("User-Agent", c.userAgent())

	resp, err := c.httpClient().Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, fmt.Errorf("中转接口返回 %d", resp.StatusCode)
	}

	body, err := io.ReadAll(io.LimitReader(resp.Body, maxReleaseBytes))
	if err != nil {
		return nil, err
	}
	var env struct {
		Code int `json:"code"`
		Data *struct {
			TagName     string         `json:"tagName"`
			Version     string         `json:"version"`
			Name        string         `json:"name"`
			Notes       string         `json:"notes"`
			ReleaseURL  string         `json:"releaseUrl"`
			PublishedAt string         `json:"publishedAt"`
			Assets      []ReleaseAsset `json:"assets"`
		} `json:"data"`
	}
	if err := json.Unmarshal(body, &env); err != nil {
		return nil, err
	}
	if env.Code != 0 || env.Data == nil {
		return nil, errors.New("中转接口响应无有效版本数据")
	}
	d := env.Data
	rawVer := d.Version
	if strings.TrimSpace(rawVer) == "" {
		rawVer = d.TagName
	}
	version := NormalizeVersion(rawVer)
	if version == "" {
		return nil, errors.New("中转接口版本号无法解析")
	}
	title := strings.TrimSpace(d.Name)
	if title == "" {
		title = strings.TrimSpace(d.TagName)
	}
	releaseURL := strings.TrimSpace(d.ReleaseURL)
	if releaseURL == "" {
		releaseURL = c.pageURL()
	}
	return &ReleaseInfo{
		Version:     version,
		Title:       title,
		Notes:       strings.TrimSpace(d.Notes),
		ReleaseURL:  releaseURL,
		PublishedAt: strings.TrimSpace(d.PublishedAt),
		DownloadURL: SelectPlatformDownloadURL(d.Assets, runtime.GOOS, runtime.GOARCH),
		Assets:      d.Assets,
	}, nil
}

func (c *Client) fetchFromGitHub(ctx context.Context) (*ReleaseInfo, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, c.apiURL(), nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("Accept", "application/vnd.github+json")
	req.Header.Set("X-GitHub-Api-Version", "2022-11-28")
	req.Header.Set("Cache-Control", "no-store")
	req.Header.Set("User-Agent", c.userAgent())

	resp, err := c.httpClient().Do(req)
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
		Assets      []struct {
			Name               string `json:"name"`
			Size               int64  `json:"size"`
			Digest             string `json:"digest"`
			BrowserDownloadURL string `json:"browser_download_url"`
		} `json:"assets"`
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
		releaseURL = c.pageURL()
	}
	assets := make([]ReleaseAsset, 0, len(data.Assets))
	for _, a := range data.Assets {
		downloadURL := strings.TrimSpace(a.BrowserDownloadURL)
		assets = append(assets, ReleaseAsset{
			Name:        a.Name,
			Size:        a.Size,
			Digest:      a.Digest,
			DownloadURL: downloadURL,
			GitHubURL:   downloadURL,
		})
	}
	return &ReleaseInfo{
		Version:     version,
		Title:       title,
		Notes:       strings.TrimSpace(data.Body),
		ReleaseURL:  releaseURL,
		PublishedAt: strings.TrimSpace(data.PublishedAt),
		DownloadURL: SelectPlatformDownloadURL(assets, runtime.GOOS, runtime.GOARCH),
		Assets:      assets,
	}, nil
}

func (c *Client) apiURL() string {
	if c != nil && strings.TrimSpace(c.APIURL) != "" {
		return strings.TrimSpace(c.APIURL)
	}
	return ReleaseAPI
}

func (c *Client) pageURL() string {
	if c != nil && strings.TrimSpace(c.PageURL) != "" {
		return strings.TrimSpace(c.PageURL)
	}
	return ReleasesPage
}

func (c *Client) userAgent() string {
	if c != nil && strings.TrimSpace(c.UserAgent) != "" {
		return strings.TrimSpace(c.UserAgent)
	}
	return "BetterHRBUST/2.0"
}

func (c *Client) httpClient() *http.Client {
	if c != nil && c.HTTP != nil {
		return c.HTTP
	}
	return http.DefaultClient
}

// SelectPlatformDownloadURL 从附件清单按优先级挑选当前平台最合适的直链；无匹配时返回空串。
func SelectPlatformDownloadURL(assets []ReleaseAsset, goos, goarch string) string {
	var suffixes []string
	switch goos {
	case "android":
		suffixes = []string{"-android.apk", ".apk"}
	case "windows":
		if goarch == "arm64" {
			suffixes = []string{"-windows-arm64-setup.exe", "-windows-arm64-portable.zip", "-desktop-all.zip"}
		} else {
			suffixes = []string{"-windows-setup.exe", "-windows-portable.zip", "-desktop-all.zip"}
		}
	case "linux":
		if goarch == "arm64" {
			suffixes = []string{"-linux-arm64.deb", "-linux-aarch64.rpm", "-desktop-all.zip"}
		} else {
			suffixes = []string{"-linux-amd64.deb", "-linux-x86_64.rpm", "-desktop-all.zip"}
		}
	case "darwin":
		suffixes = []string{"-macos-arm64.pkg", "-macos-arm64.dmg", "-macos-arm64.app.zip", "-darwin-universal.dmg"}
	}

	for _, suffix := range suffixes {
		for _, a := range assets {
			if strings.HasSuffix(strings.ToLower(strings.TrimSpace(a.Name)), suffix) {
				if u := strings.TrimSpace(a.DownloadURL); u != "" {
					return u
				}
				if u := strings.TrimSpace(a.GitHubURL); u != "" {
					return u
				}
			}
		}
	}
	return ""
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
