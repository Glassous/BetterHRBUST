package about

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"time"
)

const (
	// ContributorsAPI 是仓库 Contributors REST 接口。
	ContributorsAPI = "https://api.github.com/repos/Glassous/BetterHRBUST/contributors"
	// ContributorsPerPage 是单页抓取数量（GitHub 上限 100）。
	ContributorsPerPage = 100
	// ContributorsCacheTTL 是本地缓存有效期（需求要求至少 1 小时）。
	ContributorsCacheTTL = 6 * time.Hour
	// ContributorsMaxPages 防止异常响应导致无限翻页。
	ContributorsMaxPages = 10

	maxContributorsPageBytes = 1 << 20
)

// Contributor 表示一位 GitHub 贡献者（仅使用公开信息）。
type Contributor struct {
	Login         string `json:"login"`
	AvatarURL     string `json:"avatar_url"`
	Contributions int    `json:"contributions"`
	Type          string `json:"type"`
}

// ProfileURL 返回贡献者的 GitHub 主页。
func (c Contributor) ProfileURL() string {
	login := strings.TrimSpace(c.Login)
	if login == "" {
		return "https://github.com/"
	}
	return "https://github.com/" + login
}

// SmallAvatarURL 返回 96px 缩小头像地址，节省流量。
func (c Contributor) SmallAvatarURL() string {
	url := strings.TrimSpace(c.AvatarURL)
	if url == "" {
		return fmt.Sprintf("https://github.com/%s.png?size=96", c.Login)
	}
	separator := "?"
	if strings.Contains(url, "?") {
		separator = "&"
	}
	return url + separator + "s=96"
}

// IsBot 判断账号是否为机器人（type == Bot 或用户名以 [bot] 结尾）。
func (c Contributor) IsBot() bool {
	if strings.EqualFold(strings.TrimSpace(c.Type), "Bot") {
		return true
	}
	return strings.HasSuffix(strings.TrimSpace(c.Login), "[bot]")
}

// NormalizeContributors 过滤机器人并按贡献数从多到少排序，不过滤仓库所有者。
func NormalizeContributors(raw []Contributor) []Contributor {
	filtered := make([]Contributor, 0, len(raw))
	seen := make(map[string]struct{}, len(raw))
	for _, item := range raw {
		login := strings.TrimSpace(item.Login)
		if login == "" || item.IsBot() {
			continue
		}
		key := strings.ToLower(login)
		if _, ok := seen[key]; ok {
			continue
		}
		seen[key] = struct{}{}
		item.Login = login
		item.AvatarURL = strings.TrimSpace(item.AvatarURL)
		filtered = append(filtered, item)
	}
	sort.SliceStable(filtered, func(i, j int) bool {
		if filtered[i].Contributions != filtered[j].Contributions {
			return filtered[i].Contributions > filtered[j].Contributions
		}
		return strings.ToLower(filtered[i].Login) < strings.ToLower(filtered[j].Login)
	})
	return filtered
}

// ContributorsResult 是抓取/缓存后的贡献者结果。
type ContributorsResult struct {
	Contributors []Contributor `json:"contributors"`
	FetchedAt    time.Time     `json:"fetched_at"`
	// FromCache 表示数据来自本地缓存（有效缓存或网络失败回退）。
	FromCache bool `json:"-"`
	// Stale 表示网络请求失败、返回的是过期缓存。
	Stale bool `json:"-"`
}

// ContributorsCache 是落盘的贡献者缓存结构。
type ContributorsCache struct {
	FetchedAt    time.Time     `json:"fetched_at"`
	Contributors []Contributor `json:"contributors"`
}

// ContributorClient 负责抓取 GitHub Contributors（支持分页）。
type ContributorClient struct {
	HTTP      *http.Client
	APIURL    string
	UserAgent string
}

// NewContributorClient 构造贡献者抓取客户端；apiURL 留空使用官方接口。
func NewContributorClient(apiURL string) *ContributorClient {
	target := strings.TrimSpace(apiURL)
	if target == "" {
		target = ContributorsAPI
	}
	return &ContributorClient{
		HTTP:      &http.Client{Timeout: 10 * time.Second},
		APIURL:    target,
		UserAgent: "BetterHRBUST/2.0",
	}
}

// Fetch 拉取全部贡献者（自动翻页），过滤机器人并降序排序。
func (c *ContributorClient) Fetch(ctx context.Context) ([]Contributor, error) {
	client := c.HTTP
	if client == nil {
		client = &http.Client{Timeout: 10 * time.Second}
	}
	apiURL := strings.TrimSpace(c.APIURL)
	if apiURL == "" {
		apiURL = ContributorsAPI
	}
	ua := strings.TrimSpace(c.UserAgent)
	if ua == "" {
		ua = "BetterHRBUST/2.0"
	}

	all := make([]Contributor, 0, ContributorsPerPage)
	for page := 1; page <= ContributorsMaxPages; page++ {
		pageURL := fmt.Sprintf("%s?per_page=%d&page=%d", apiURL, ContributorsPerPage, page)
		req, err := http.NewRequestWithContext(ctx, http.MethodGet, pageURL, nil)
		if err != nil {
			return nil, err
		}
		req.Header.Set("Accept", "application/vnd.github+json")
		req.Header.Set("X-GitHub-Api-Version", "2022-11-28")
		req.Header.Set("Cache-Control", "no-store")
		req.Header.Set("User-Agent", ua)

		resp, err := client.Do(req)
		if err != nil {
			return nil, fmt.Errorf("无法连接 GitHub：%w", err)
		}
		body, readErr := io.ReadAll(io.LimitReader(resp.Body, maxContributorsPageBytes))
		_ = resp.Body.Close()
		if resp.StatusCode == http.StatusForbidden || resp.StatusCode == http.StatusTooManyRequests {
			return nil, errors.New("GitHub 请求被限流，请稍后再试")
		}
		if resp.StatusCode < 200 || resp.StatusCode >= 300 {
			return nil, fmt.Errorf("GitHub API 返回 %d", resp.StatusCode)
		}
		if readErr != nil {
			return nil, fmt.Errorf("读取贡献者列表失败：%w", readErr)
		}

		var batch []Contributor
		if err := json.Unmarshal(body, &batch); err != nil {
			return nil, fmt.Errorf("解析贡献者列表失败：%w", err)
		}
		all = append(all, batch...)
		if len(batch) < ContributorsPerPage {
			break
		}
	}
	return NormalizeContributors(all), nil
}

// ReadContributorCache 读取本地缓存；文件不存在或损坏时返回 ok=false。
func ReadContributorCache(path string) (ContributorsCache, bool) {
	if strings.TrimSpace(path) == "" {
		return ContributorsCache{}, false
	}
	data, err := os.ReadFile(path)
	if err != nil {
		return ContributorsCache{}, false
	}
	var cache ContributorsCache
	if err := json.Unmarshal(data, &cache); err != nil {
		return ContributorsCache{}, false
	}
	if cache.FetchedAt.IsZero() || cache.Contributors == nil {
		return ContributorsCache{}, false
	}
	cache.Contributors = NormalizeContributors(cache.Contributors)
	return cache, true
}

// WriteContributorCache 原子写入缓存文件（临时文件 + rename）。
func WriteContributorCache(path string, result ContributorsResult) error {
	if strings.TrimSpace(path) == "" {
		return nil
	}
	dir := filepath.Dir(path)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return err
	}
	payload, err := json.MarshalIndent(ContributorsCache{
		FetchedAt:    result.FetchedAt,
		Contributors: result.Contributors,
	}, "", "  ")
	if err != nil {
		return err
	}
	tmp := path + ".tmp"
	if err := os.WriteFile(tmp, payload, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, path)
}

// LoadContributors 优先读取未过期缓存；否则抓取并更新缓存；
// 抓取失败时回退到任意最近一次成功缓存，只有完全没有缓存时才返回错误。
func LoadContributors(ctx context.Context, client *ContributorClient, cachePath string, ttl time.Duration) (ContributorsResult, error) {
	if ttl <= 0 {
		ttl = ContributorsCacheTTL
	}
	now := time.Now()
	cached, hasCache := ReadContributorCache(cachePath)
	if hasCache && !cached.FetchedAt.IsZero() && now.Sub(cached.FetchedAt) < ttl {
		return ContributorsResult{
			Contributors: cached.Contributors,
			FetchedAt:    cached.FetchedAt,
			FromCache:    true,
		}, nil
	}
	if client == nil {
		client = NewContributorClient("")
	}
	fresh, err := client.Fetch(ctx)
	if err != nil {
		if hasCache {
			return ContributorsResult{
				Contributors: cached.Contributors,
				FetchedAt:    cached.FetchedAt,
				FromCache:    true,
				Stale:        true,
			}, nil
		}
		return ContributorsResult{}, err
	}
	result := ContributorsResult{Contributors: fresh, FetchedAt: now}
	_ = WriteContributorCache(cachePath, result)
	return result, nil
}
