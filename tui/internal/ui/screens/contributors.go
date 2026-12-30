package screens

import (
	"context"
	"errors"
	"path/filepath"
	"strings"
	"time"

	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/about"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
)

// contributorsCacheFileName 是贡献者列表的本地缓存文件名，与配置文件同目录。
const contributorsCacheFileName = "contributors-cache.json"

// contributorsLoadedMsg 是贡献者异步加载结果。
type contributorsLoadedMsg struct {
	requestID int
	result    about.ContributorsResult
	err       error
}

// viewerLine 是只读查看器中的一行。
type viewerLine struct {
	text        string
	contributor int // >= 0 表示对应 contributors 下标
	heading     bool
	subtle      bool
}

// contributorProfileURL 只接受合法的 GitHub login，并拼出主页地址。
//
// 拒绝空值、超长、首尾连字符以及除字母数字与连字符之外的字符，
// 避免把 API 返回的任意字符串直接拼进外链。
func contributorProfileURL(login string) (string, error) {
	login = strings.TrimSpace(login)
	if login == "" || len(login) > 39 {
		return "", errors.New("贡献者用户名不合法")
	}
	if login[0] == '-' || login[len(login)-1] == '-' {
		return "", errors.New("贡献者用户名不合法")
	}
	for _, r := range login {
		if (r >= 'a' && r <= 'z') || (r >= 'A' && r <= 'Z') ||
			(r >= '0' && r <= '9') || r == '-' {
			continue
		}
		return "", errors.New("贡献者用户名不合法")
	}
	return about.Contributor{Login: login}.ProfileURL(), nil
}

// contributorCachePath 返回贡献者缓存路径；未确定配置文件路径时跳过缓存。
func (s *Settings) contributorCachePath() string {
	configPath := strings.TrimSpace(s.deps.Config.Path)
	if configPath == "" {
		return ""
	}
	return filepath.Join(filepath.Dir(configPath), contributorsCacheFileName)
}

// resetContributors 清空贡献者状态并让在途请求失效。
func (s *Settings) resetContributors() {
	s.contribReqID++
	s.contribLoading = false
	s.contributors = nil
	s.contribFetchedAt = time.Time{}
	s.contribFromCache = false
	s.contribStale = false
	s.contribErr = nil
	s.contribCursor = 0
}

// startContributorsLoad 发起一次异步加载（先读缓存，再按需请求 GitHub）。
func (s *Settings) startContributorsLoad(reset bool) tea.Cmd {
	if reset {
		s.contributors = nil
		s.contribFetchedAt = time.Time{}
		s.contribFromCache = false
		s.contribStale = false
		s.contribCursor = 0
	}
	s.contribReqID++
	requestID := s.contribReqID
	s.contribLoading = true
	s.contribErr = nil

	apiURL := s.contributorsAPI
	cachePath := s.contributorCachePath()
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
		defer cancel()
		client := about.NewContributorClient(apiURL)
		result, err := about.LoadContributors(ctx, client, cachePath, about.ContributorsCacheTTL)
		return contributorsLoadedMsg{requestID: requestID, result: result, err: err}
	}
}

// applyContributorsLoaded 把异步结果写入页面状态。
func (s *Settings) applyContributorsLoaded(msg contributorsLoadedMsg) {
	if msg.requestID != s.contribReqID {
		return
	}
	s.contribLoading = false
	if msg.err != nil {
		s.contribErr = msg.err
		s.contributors = nil
		s.contribFetchedAt = time.Time{}
		s.contribFromCache = false
		s.contribStale = false
		s.contribCursor = 0
		return
	}
	s.contribErr = nil
	s.contributors = msg.result.Contributors
	s.contribFetchedAt = msg.result.FetchedAt
	s.contribFromCache = msg.result.FromCache
	s.contribStale = msg.result.Stale
	if len(s.contributors) == 0 {
		s.contribCursor = 0
	} else if s.contribCursor >= len(s.contributors) {
		s.contribCursor = len(s.contributors) - 1
	}
	if s.contribCursor < 0 {
		s.contribCursor = 0
	}
}

// retryContributors 重新发起加载。
func (s *Settings) retryContributors() tea.Cmd {
	if s.viewer != viewerNotices {
		return nil
	}
	return s.startContributorsLoad(false)
}

// moveContributorCursor 在贡献者列表中移动选中项，并滚动到可见位置。
func (s *Settings) moveContributorCursor(delta int) {
	if len(s.contributors) == 0 {
		return
	}
	cursor := s.contribCursor + delta
	if cursor < 0 {
		cursor = 0
	}
	if cursor >= len(s.contributors) {
		cursor = len(s.contributors) - 1
	}
	s.contribCursor = cursor
	s.revealContributor(cursor)
}

// revealContributor 滚动查看器，使选中贡献者行出现在可见区域。
func (s *Settings) revealContributor(index int) {
	lines := s.viewerContentLines()
	lineIndex := -1
	for i, line := range lines {
		if line.contributor == index {
			lineIndex = i
			break
		}
	}
	if lineIndex < 0 {
		return
	}
	page := s.viewerPageHeight()
	if lineIndex < s.viewerOffset {
		s.viewerOffset = lineIndex
	} else if lineIndex >= s.viewerOffset+page {
		s.viewerOffset = lineIndex - page + 1
	}
	maxOffset := maxInt(0, len(lines)-page)
	if s.viewerOffset > maxOffset {
		s.viewerOffset = maxOffset
	}
	if s.viewerOffset < 0 {
		s.viewerOffset = 0
	}
}

// openSelectedContributor 打开当前选中贡献者的 GitHub 主页。
func (s *Settings) openSelectedContributor() tea.Cmd {
	if s.contribCursor < 0 || s.contribCursor >= len(s.contributors) {
		return nil
	}
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	target, err := contributorProfileURL(s.contributors[s.contribCursor].Login)
	if err != nil {
		return func() tea.Msg {
			return ui.ToastMsg{Text: t("无法打开贡献者主页：", "Cannot open contributor profile: ") + err.Error(), Level: "fail"}
		}
	}
	opener := s.openExternal
	if opener == nil {
		opener = openPath
	}
	return func() tea.Msg {
		if err := opener(target); err != nil {
			return ui.ToastMsg{Text: t("打开主页失败：", "Failed to open profile: ") + err.Error(), Level: "fail"}
		}
		return nil
	}
}

// contributorViewerLines 构建查看器末尾的 Contributors 区块。
func (s *Settings) contributorViewerLines() []viewerLine {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	lines := []viewerLine{
		{text: "", contributor: -1},
		{text: t("Contributors 贡献者", "Contributors"), contributor: -1, heading: true},
	}
	if s.contribLoading {
		lines = append(lines, viewerLine{text: t("正在加载贡献者…", "Loading contributors…"), contributor: -1, subtle: true})
	}
	if s.contribStale {
		lines = append(lines, viewerLine{
			text:        t("缓存/可能过期：网络请求失败，已显示最近一次成功缓存（按 r 重试）", "Stale cache: network request failed, showing last cached list (press r to retry)"),
			contributor: -1,
			subtle:      true,
		})
	} else if s.contribFromCache && !s.contribLoading {
		lines = append(lines, viewerLine{
			text:        t("来自本地缓存（6 小时内有效）", "From local cache (valid for 6 hours)"),
			contributor: -1,
			subtle:      true,
		})
	}
	if s.contribErr != nil {
		message := strings.ReplaceAll(s.contribErr.Error(), "\n", " ")
		lines = append(lines, viewerLine{
			text:        t("暂时无法加载：", "Failed to load: ") + message + t("（按 r 重试）", " (press r to retry)"),
			contributor: -1,
			subtle:      true,
		})
	}
	if len(s.contributors) > 0 {
		lines = append(lines, viewerLine{
			text:        i18n.Textf(locale, "共 %d 位贡献者 · 选中后按 Enter 打开 GitHub 主页", "%d contributors · Press Enter to open GitHub profile", len(s.contributors)),
			contributor: -1,
			subtle:      true,
		})
		for index, person := range s.contributors {
			lines = append(lines, viewerLine{
				text:        i18n.Textf(locale, "%s · %d 次贡献", "%s · %d contributions", person.Login, person.Contributions),
				contributor: index,
			})
		}
	} else if !s.contribLoading && s.contribErr == nil {
		lines = append(lines, viewerLine{text: t("暂无贡献者数据", "No contributor data"), contributor: -1, subtle: true})
	}
	return lines
}

// viewerContentLines 返回当前查看器的全部可滚动行。
func (s *Settings) viewerContentLines() []viewerLine {
	lines := make([]viewerLine, 0, len(s.viewerLines)+16)
	for _, text := range s.viewerLines {
		lines = append(lines, viewerLine{text: text, contributor: -1})
	}
	if s.viewer == viewerNotices {
		lines = append(lines, s.contributorViewerLines()...)
	}
	return lines
}
