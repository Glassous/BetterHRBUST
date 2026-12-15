package screens

import (
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/about"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

func newContributorsSettings(t *testing.T, apiURL, configPath string) *Settings {
	t.Helper()
	cfg := config.Default()
	cfg.UI.Theme = config.ThemeANSI16
	cfg.UI.ASCII = true
	cfg.Path = configPath
	deps := ui.Deps{
		Config: cfg,
		Themes: ui.NewThemeState(theme.New(theme.ANSI16, theme.TierASCII)),
	}
	screen, ok := NewSettings(deps).(*Settings)
	if !ok {
		t.Fatalf("NewSettings 应返回 *Settings")
	}
	screen.SetSize(100, 36)
	screen.contributorsAPI = apiURL
	return screen
}

func openNoticesForTest(t *testing.T, s *Settings) tea.Cmd {
	t.Helper()
	for index, row := range s.rows {
		if row.label == "开源清单" {
			s.win.Cursor = index
			_, cmd := s.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
			if cmd == nil {
				t.Fatal("打开开源清单应立即返回贡献者加载命令")
			}
			return cmd
		}
	}
	t.Fatal("未找到“开源清单”设置项")
	return nil
}

func applyLoadedMsg(t *testing.T, s *Settings, cmd tea.Cmd) {
	t.Helper()
	if cmd == nil {
		t.Fatal("期望异步加载命令，实际为 nil")
	}
	msg := cmd()
	if msg == nil {
		t.Fatal("异步加载命令未返回消息")
	}
	if _, ok := msg.(contributorsLoadedMsg); !ok {
		t.Fatalf("期望 contributorsLoadedMsg，实际 %T", msg)
	}
	s.Update(msg)
}

func TestContributorProfileURLValidation(t *testing.T) {
	valid := map[string]string{
		"alice":        "https://github.com/alice",
		"Alice-1":      "https://github.com/Alice-1",
		"a":            "https://github.com/a",
		"user123-test": "https://github.com/user123-test",
	}
	for login, want := range valid {
		got, err := contributorProfileURL(login)
		if err != nil {
			t.Fatalf("合法 login %q 不应报错：%v", login, err)
		}
		if got != want {
			t.Fatalf("login %q 主页地址应为 %q，实际 %q", login, want, got)
		}
	}
	for _, login := range []string{
		"", " ", "-alice", "alice-", "alice/bob", "alice?x=1",
		"javascript:alert(1)", "a b", strings.Repeat("a", 40),
	} {
		if got, err := contributorProfileURL(login); err == nil {
			t.Fatalf("非法 login %q 不应生成地址，实际 %q", login, got)
		}
	}
}

func TestSettingsNoticesFetchesContributorsWithPagination(t *testing.T) {
	var pageOneRequests, pageTwoRequests atomic.Int32
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if got := r.URL.Query().Get("per_page"); got != "100" {
			t.Errorf("per_page 应为 100，实际 %q", got)
		}
		switch r.URL.Query().Get("page") {
		case "1":
			pageOneRequests.Add(1)
			batch := make([]about.Contributor, 0, 100)
			for i := 0; i < 100; i++ {
				item := about.Contributor{
					Login:         fmt.Sprintf("user%03d", i),
					Contributions: i,
					Type:          "User",
				}
				if i == 1 {
					item.Type = "Bot"
				}
				batch = append(batch, item)
			}
			_ = json.NewEncoder(w).Encode(batch)
		case "2":
			pageTwoRequests.Add(1)
			_ = json.NewEncoder(w).Encode([]about.Contributor{
				{Login: "owner", Contributions: 500, Type: "User"},
				{Login: "helper[bot]", Contributions: 1000, Type: "User"},
			})
		default:
			t.Errorf("意外页码 %q", r.URL.Query().Get("page"))
		}
	}))
	defer srv.Close()

	cfgPath := filepath.Join(t.TempDir(), "config.json")
	screen := newContributorsSettings(t, srv.URL, cfgPath)
	cmd := openNoticesForTest(t, screen)

	// 加载中：依赖列表照常渲染，贡献者区域显示占位。
	loadingView := screen.View()
	if !strings.Contains(loadingView, "第三方开源清单") || !strings.Contains(loadingView, "Bubble Tea") {
		t.Fatalf("加载时应先展示依赖列表：\n%s", loadingView)
	}
	screen.Update(tea.KeyPressMsg{Code: 'G', Text: "G"})
	if view := screen.View(); !strings.Contains(view, "正在加载贡献者…") {
		t.Fatalf("加载中应显示占位文案：\n%s", view)
	}

	applyLoadedMsg(t, screen, cmd)

	if pageOneRequests.Load() != 1 || pageTwoRequests.Load() != 1 {
		t.Fatalf("应抓取两页，实际 page1=%d page2=%d", pageOneRequests.Load(), pageTwoRequests.Load())
	}
	if len(screen.contributors) != 100 {
		t.Fatalf("过滤机器人后应有 100 位贡献者，实际 %d", len(screen.contributors))
	}
	if screen.contributors[0].Login != "owner" || screen.contributors[0].Contributions != 500 {
		t.Fatalf("贡献者应按贡献数降序且不过滤仓库所有者：%+v", screen.contributors[0])
	}
	for _, person := range screen.contributors {
		if person.IsBot() || person.Login == "user001" || person.Login == "helper[bot]" {
			t.Fatalf("机器人不应出现在列表：%+v", person)
		}
	}
	screen.Update(tea.KeyPressMsg{Code: 'G', Text: "G"})
	if view := screen.View(); !strings.Contains(view, "user000 · 0 次贡献") {
		t.Fatalf("列表末尾应展示最低贡献者：\n%s", view)
	}
}

func TestSettingsNoticesSelectsAndOpensContributor(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_ = json.NewEncoder(w).Encode([]about.Contributor{
			{Login: "carol", Contributions: 5, Type: "User"},
			{Login: "bob", Contributions: 12, Type: "User"},
			{Login: "alice", Contributions: 30, Type: "User"},
		})
	}))
	defer srv.Close()

	cfgPath := filepath.Join(t.TempDir(), "config.json")
	screen := newContributorsSettings(t, srv.URL, cfgPath)
	cmd := openNoticesForTest(t, screen)
	applyLoadedMsg(t, screen, cmd)

	var opened string
	screen.openExternal = func(target string) error {
		opened = target
		return nil
	}

	screen.Update(tea.KeyPressMsg{Code: 'G', Text: "G"})
	view := screen.View()
	for _, want := range []string{
		"Contributors 贡献者",
		"alice · 30 次贡献",
		"bob · 12 次贡献",
		"carol · 5 次贡献",
	} {
		if !strings.Contains(view, want) {
			t.Fatalf("查看器缺少 %q：\n%s", want, view)
		}
	}

	if screen.contribCursor != 0 {
		t.Fatalf("初始应选中第一位贡献者，实际 %d", screen.contribCursor)
	}
	screen.Update(tea.KeyPressMsg{Code: 'l', Text: "l"})
	if screen.contribCursor != 1 {
		t.Fatalf("按右方向应选中第二位贡献者，实际 %d", screen.contribCursor)
	}

	_, openCmd := screen.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
	if openCmd == nil {
		t.Fatal("按 Enter 应返回打开链接命令")
	}
	openCmd()
	if opened != "https://github.com/bob" {
		t.Fatalf("应打开 bob 的 GitHub 主页，实际 %q", opened)
	}

	// esc/q 仍然返回设置页。
	screen.Update(tea.KeyPressMsg{Code: 'q', Text: "q"})
	if screen.viewer != viewerNone {
		t.Fatal("按 q 应关闭查看器返回设置页")
	}
}

func TestSettingsNoticesFailureNoCacheAndRetry(t *testing.T) {
	var healthy atomic.Bool
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if !healthy.Load() {
			http.Error(w, "boom", http.StatusInternalServerError)
			return
		}
		_ = json.NewEncoder(w).Encode([]about.Contributor{
			{Login: "alice", Contributions: 7, Type: "User"},
		})
	}))
	defer srv.Close()

	cfgPath := filepath.Join(t.TempDir(), "config.json")
	screen := newContributorsSettings(t, srv.URL, cfgPath)
	cmd := openNoticesForTest(t, screen)
	applyLoadedMsg(t, screen, cmd)
	if screen.contribErr == nil {
		t.Fatal("无缓存且请求失败时应记录错误")
	}

	screen.Update(tea.KeyPressMsg{Code: 'G', Text: "G"})
	view := screen.View()
	if !strings.Contains(view, "暂时无法加载") || !strings.Contains(view, "按 r 重试") {
		t.Fatalf("失败且无缓存时应提示暂时无法加载并提供重试：\n%s", view)
	}
	if !strings.Contains(view, "Contributors 贡献者") {
		t.Fatalf("失败时仍应保留 Contributors 区块标题：\n%s", view)
	}

	healthy.Store(true)
	_, retryCmd := screen.Update(tea.KeyPressMsg{Code: 'r', Text: "r"})
	if retryCmd == nil {
		t.Fatal("按 r 应返回重试加载命令")
	}
	retryMsg := retryCmd()
	if retryMsg == nil {
		t.Fatal("重试命令未返回消息")
	}
	screen.Update(retryMsg)
	if screen.contribErr != nil {
		t.Fatalf("重试成功后不应保留错误：%v", screen.contribErr)
	}
	screen.Update(tea.KeyPressMsg{Code: 'G', Text: "G"})
	if view := screen.View(); !strings.Contains(view, "alice · 7 次贡献") {
		t.Fatalf("重试成功后应展示贡献者：\n%s", view)
	}
}

func TestSettingsNoticesFailureFallsBackToStaleCache(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		http.Error(w, "boom", http.StatusInternalServerError)
	}))
	defer srv.Close()

	cfgPath := filepath.Join(t.TempDir(), "config.json")
	cachePath := filepath.Join(filepath.Dir(cfgPath), contributorsCacheFileName)
	if err := about.WriteContributorCache(cachePath, about.ContributorsResult{
		FetchedAt: time.Now().Add(-48 * time.Hour),
		Contributors: []about.Contributor{
			{Login: "cached", Contributions: 42, Type: "User"},
		},
	}); err != nil {
		t.Fatalf("写入缓存失败：%v", err)
	}

	screen := newContributorsSettings(t, srv.URL, cfgPath)
	cmd := openNoticesForTest(t, screen)
	applyLoadedMsg(t, screen, cmd)

	if screen.contribErr != nil {
		t.Fatalf("有缓存时网络失败不应报错：%v", screen.contribErr)
	}
	if !screen.contribStale || !screen.contribFromCache {
		t.Fatalf("应标记为过期缓存回退：stale=%v cache=%v", screen.contribStale, screen.contribFromCache)
	}
	screen.Update(tea.KeyPressMsg{Code: 'G', Text: "G"})
	view := screen.View()
	if !strings.Contains(view, "缓存/可能过期") {
		t.Fatalf("过期缓存应明确标注：\n%s", view)
	}
	if !strings.Contains(view, "cached · 42 次贡献") {
		t.Fatalf("应展示缓存中的贡献者：\n%s", view)
	}
}

func TestSettingsNoticesUsesFreshCacheWithoutRequest(t *testing.T) {
	var requests atomic.Int32
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		requests.Add(1)
		_ = json.NewEncoder(w).Encode([]about.Contributor{
			{Login: "network", Contributions: 1, Type: "User"},
		})
	}))
	defer srv.Close()

	cfgPath := filepath.Join(t.TempDir(), "config.json")
	cachePath := filepath.Join(filepath.Dir(cfgPath), contributorsCacheFileName)
	if err := about.WriteContributorCache(cachePath, about.ContributorsResult{
		FetchedAt: time.Now().Add(-30 * time.Minute),
		Contributors: []about.Contributor{
			{Login: "cached", Contributions: 9, Type: "User"},
		},
	}); err != nil {
		t.Fatalf("写入缓存失败：%v", err)
	}

	screen := newContributorsSettings(t, srv.URL, cfgPath)
	cmd := openNoticesForTest(t, screen)
	applyLoadedMsg(t, screen, cmd)

	if requests.Load() != 0 {
		t.Fatalf("有效缓存期内不应请求 GitHub，实际请求 %d 次", requests.Load())
	}
	if len(screen.contributors) != 1 || screen.contributors[0].Login != "cached" {
		t.Fatalf("应使用缓存数据：%+v", screen.contributors)
	}
	screen.Update(tea.KeyPressMsg{Code: 'G', Text: "G"})
	view := screen.View()
	if !strings.Contains(view, "来自本地缓存") || !strings.Contains(view, "cached · 9 次贡献") {
		t.Fatalf("应展示缓存来源与缓存贡献者：\n%s", view)
	}
}

func TestSettingsNoticesWorksWithoutConfigPathAndStaysWithinWidth(t *testing.T) {
	response := []about.Contributor{
		{Login: strings.Repeat("a", 39), Contributions: 123456, Type: "User"},
	}
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_ = json.NewEncoder(w).Encode(response)
	}))
	defer srv.Close()

	// Path 为空时跳过缓存但仍能工作。
	screen := newContributorsSettings(t, srv.URL, "")
	screen.SetSize(72, 20)
	cmd := openNoticesForTest(t, screen)
	applyLoadedMsg(t, screen, cmd)

	// 有意构造超长错误文本，验证渲染被截断到可用宽度内。
	screen.contribErr = fmt.Errorf("%s", strings.Repeat("很长的错误信息", 30))
	screen.Update(tea.KeyPressMsg{Code: 'G', Text: "G"})
	view := screen.View()
	if !strings.Contains(view, "Contributors 贡献者") {
		t.Fatalf("窄屏下应仍显示 Contributors 标题：\n%s", view)
	}
	for index, line := range strings.Split(view, "\n") {
		if got := components.Width(line); got > 72 {
			t.Fatalf("第 %d 行宽度 %d 超过 72：%q", index+1, got, line)
		}
	}
}
