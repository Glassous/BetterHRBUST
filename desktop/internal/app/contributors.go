package app

import (
	"context"
	"io"
	"net/http"
	"path/filepath"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/about"
	"github.com/egoist/mygo/ui"
)

const (
	// ContributorsCacheFile 是桌面端默认贡献者缓存文件名（位于数据目录）。
	ContributorsCacheFile = "contributors-cache.json"
	contributorsTimeout   = 20 * time.Second
	avatarTimeout         = 8 * time.Second
	maxAvatarBytes        = 2 << 20
)

// ContributorsState 保存许可声明弹窗 Contributors 区块的加载与头像状态。
type ContributorsState struct {
	Loading       bool
	Loaded        bool
	Result        about.ContributorsResult
	Error         string
	Avatars       map[string]*ui.Bitmap
	AvatarLoading map[string]bool
	AvatarFailed  map[string]bool
}

// ContributorsCachePath 返回贡献者本地缓存的落盘路径，可由测试注入覆盖。
func (s *State) ContributorsCachePath() string {
	if p := strings.TrimSpace(s.ContributorsCacheFile); p != "" {
		return p
	}
	if strings.TrimSpace(s.DataDir) == "" {
		return ""
	}
	return filepath.Join(s.DataDir, ContributorsCacheFile)
}

// LoadContributors 异步加载 GitHub 贡献者列表；force=false 时已成功加载则跳过。
// 抓取、分页、过滤 Bot、排序与缓存回退均由 core/about 共享实现完成。
func (s *State) LoadContributors(force bool) {
	if s.Contributors.Loading {
		return
	}
	if !force && (s.Contributors.Loaded || s.Contributors.Error != "") {
		return
	}
	if s.Contributors.Avatars == nil {
		s.Contributors.Avatars = make(map[string]*ui.Bitmap)
	}
	if s.Contributors.AvatarLoading == nil {
		s.Contributors.AvatarLoading = make(map[string]bool)
	}
	if s.Contributors.AvatarFailed == nil {
		s.Contributors.AvatarFailed = make(map[string]bool)
	}

	s.Contributors.Loading = true
	s.Contributors.Error = ""
	apiURL := strings.TrimSpace(s.ContributorsAPIURL)
	cachePath := s.ContributorsCachePath()
	ttl := s.ContributorsTTL
	httpClient := s.ContributorsHTTP
	run := s.runAsync
	if run == nil {
		run = func(work func()) { go work() }
	}

	run(func() {
		ctx, cancel := context.WithTimeout(context.Background(), contributorsTimeout)
		defer cancel()
		client := about.NewContributorClient(apiURL)
		if httpClient != nil {
			client.HTTP = httpClient
		}
		result, err := about.LoadContributors(ctx, client, cachePath, ttl)
		s.Dispatch(func() {
			s.Contributors.Loading = false
			if err != nil {
				s.Contributors.Error = err.Error()
				return
			}
			s.Contributors.Loaded = true
			s.Contributors.Error = ""
			s.Contributors.Result = result
		})
	})
}

// EnsureContributorAvatar 异步下载并解码贡献者头像（圆形显示由界面裁剪完成）。
func (s *State) EnsureContributorAvatar(rawURL string) {
	rawURL = strings.TrimSpace(rawURL)
	if rawURL == "" {
		return
	}
	if s.Contributors.Avatars == nil {
		s.Contributors.Avatars = make(map[string]*ui.Bitmap)
	}
	if s.Contributors.AvatarLoading == nil {
		s.Contributors.AvatarLoading = make(map[string]bool)
	}
	if s.Contributors.AvatarFailed == nil {
		s.Contributors.AvatarFailed = make(map[string]bool)
	}
	if _, ok := s.Contributors.Avatars[rawURL]; ok {
		return
	}
	if s.Contributors.AvatarLoading[rawURL] || s.Contributors.AvatarFailed[rawURL] {
		return
	}
	if s.DisableIO {
		// 离线/测试模式下不访问网络，直接显示首字母占位头像。
		s.Contributors.AvatarFailed[rawURL] = true
		return
	}
	s.Contributors.AvatarLoading[rawURL] = true
	client := s.ContributorsHTTP
	if client == nil {
		client = &http.Client{Timeout: avatarTimeout}
	}
	run := s.runAsync
	if run == nil {
		run = func(work func()) { go work() }
	}

	run(func() {
		ctx, cancel := context.WithTimeout(context.Background(), avatarTimeout)
		defer cancel()
		req, err := http.NewRequestWithContext(ctx, http.MethodGet, rawURL, nil)
		if err != nil {
			s.finishContributorAvatar(rawURL, nil)
			return
		}
		req.Header.Set("User-Agent", "BetterHRBUST/2.0")
		resp, err := client.Do(req)
		if err != nil {
			s.finishContributorAvatar(rawURL, nil)
			return
		}
		data, readErr := io.ReadAll(io.LimitReader(resp.Body, maxAvatarBytes))
		_ = resp.Body.Close()
		if readErr != nil || resp.StatusCode < 200 || resp.StatusCode >= 300 {
			s.finishContributorAvatar(rawURL, nil)
			return
		}
		bmp, decodeErr := ui.DecodeBitmap(data)
		if decodeErr != nil {
			bmp = nil
		}
		s.finishContributorAvatar(rawURL, bmp)
	})
}

func (s *State) finishContributorAvatar(rawURL string, bmp *ui.Bitmap) {
	s.Dispatch(func() {
		if s.Contributors.Avatars == nil {
			s.Contributors.Avatars = make(map[string]*ui.Bitmap)
		}
		if s.Contributors.AvatarLoading == nil {
			s.Contributors.AvatarLoading = make(map[string]bool)
		}
		if s.Contributors.AvatarFailed == nil {
			s.Contributors.AvatarFailed = make(map[string]bool)
		}
		s.Contributors.AvatarLoading[rawURL] = false
		if bmp != nil {
			s.Contributors.Avatars[rawURL] = bmp
			delete(s.Contributors.AvatarFailed, rawURL)
		} else {
			s.Contributors.AvatarFailed[rawURL] = true
		}
	})
}
