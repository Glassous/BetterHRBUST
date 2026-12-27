package service

import (
	"context"
	"crypto/hmac"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"sort"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/server/internal/model"
	"github.com/Glassous/BetterHRBUST/server/internal/repository"
)

// ---------- 测试替身 ----------

type memReleaseStore struct {
	mu       sync.Mutex
	releases map[string]*model.Release
	dlStats  map[string]model.ReleaseDownloadStat
	state    model.ReleaseSyncState
}

func newMemReleaseStore() *memReleaseStore {
	return &memReleaseStore{
		releases: map[string]*model.Release{},
		dlStats:  map[string]model.ReleaseDownloadStat{},
		state:    model.ReleaseSyncState{ID: model.ReleaseStateDocumentID},
	}
}

func cloneRelease(in *model.Release) *model.Release {
	if in == nil {
		return nil
	}
	cp := *in
	cp.Assets = append([]model.ReleaseAsset(nil), in.Assets...)
	return &cp
}

func (m *memReleaseStore) UpsertRelease(_ context.Context, doc *model.Release) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	m.releases[doc.ID] = cloneRelease(doc)
	return nil
}

func (m *memReleaseStore) GetRelease(_ context.Context, tag string) (*model.Release, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	doc, ok := m.releases[tag]
	if !ok {
		return nil, repository.ErrNotFound
	}
	return cloneRelease(doc), nil
}

func (m *memReleaseStore) ListReleasesByPublishedDesc(_ context.Context, limit int64) ([]model.Release, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	out := make([]model.Release, 0, len(m.releases))
	for _, d := range m.releases {
		out = append(out, *cloneRelease(d))
	}
	sort.Slice(out, func(i, j int) bool {
		if out[i].PublishedAt.Equal(out[j].PublishedAt) {
			return out[i].TagName > out[j].TagName
		}
		return out[i].PublishedAt.After(out[j].PublishedAt)
	})
	if limit > 0 && int64(len(out)) > limit {
		out = out[:limit]
	}
	return out, nil
}

func (m *memReleaseStore) DeleteRelease(_ context.Context, tag string) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	delete(m.releases, tag)
	return nil
}

func (m *memReleaseStore) GetSyncState(_ context.Context) (*model.ReleaseSyncState, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	cp := m.state
	return &cp, nil
}

func (m *memReleaseStore) SaveSyncState(_ context.Context, doc *model.ReleaseSyncState) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	m.state = *doc
	return nil
}

func (m *memReleaseStore) IncrementDownload(_ context.Context, tag, assetName, platform string, now time.Time) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	id := tag + "\x00" + assetName
	row := m.dlStats[id]
	row.ID = id
	row.TagName = tag
	row.AssetName = assetName
	row.Platform = platform
	row.Count++
	row.LastDownloadedAt = now
	row.UpdatedAt = now
	m.dlStats[id] = row
	return nil
}

func (m *memReleaseStore) ListDownloadStats(_ context.Context) ([]model.ReleaseDownloadStat, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	out := make([]model.ReleaseDownloadStat, 0, len(m.dlStats))
	for _, row := range m.dlStats {
		out = append(out, row)
	}
	return out, nil
}

type fakeCOSObject struct {
	data []byte
	meta string
}

type fakeCOS struct {
	mu                sync.Mutex
	objects           map[string]fakeCOSObject
	putCalls          []string
	delCalls          []string
	baseURL           string
	authMode          string
	downloadErr       error
	downloadURLFunc   func(key string) string
	headFault         bool // 模拟 HEAD 核对时大小不符
	failPutsRemaining int  // 前 N 次 PutFile 返回错误（模拟跨境瞬断）
}

func newFakeCOS() *fakeCOS {
	return &fakeCOS{objects: map[string]fakeCOSObject{}, baseURL: "https://cdn.example.com"}
}

func (f *fakeCOS) PutFile(_ context.Context, key string, file *os.File, size int64, sha256Hex, _ string) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	if f.failPutsRemaining > 0 {
		f.failPutsRemaining--
		return errors.New("read tcp: connection reset by peer")
	}
	data, err := io.ReadAll(file)
	if err != nil {
		return err
	}
	if int64(len(data)) != size {
		return fmt.Errorf("size mismatch")
	}
	f.objects[key] = fakeCOSObject{data: data, meta: sha256Hex}
	f.putCalls = append(f.putCalls, key)
	return nil
}

func (f *fakeCOS) HeadSize(_ context.Context, key string) (int64, string, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	obj, ok := f.objects[key]
	if !ok {
		return 0, "", errors.New("not found")
	}
	if f.headFault {
		return int64(len(obj.data)) + 1, obj.meta, nil
	}
	return int64(len(obj.data)), obj.meta, nil
}

func (f *fakeCOS) Delete(_ context.Context, key string) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	delete(f.objects, key)
	f.delCalls = append(f.delCalls, key)
	return nil
}

func (f *fakeCOS) PublicURL(key string) string {
	return f.baseURL + "/" + key
}

func (f *fakeCOS) DownloadURL(_ context.Context, key string) (string, error) {
	if f.downloadErr != nil {
		return "", f.downloadErr
	}
	if f.downloadURLFunc != nil {
		return f.downloadURLFunc(key), nil
	}
	return f.PublicURL(key), nil
}

func (f *fakeCOS) DownloadAuthMode() string {
	if f.authMode != "" {
		return f.authMode
	}
	return COSAuthModePublic
}

func (f *fakeCOS) putCount() int {
	f.mu.Lock()
	defer f.mu.Unlock()
	return len(f.putCalls)
}

// ---------- 测试辅助 ----------

func newTestService(cfg ReleaseServiceConfig, store ReleaseStore, c ReleaseCOS) *ReleaseService {
	s := NewReleaseService(cfg, store, c)
	s.ctx = context.Background()
	s.uploadRetrySleep = func(_ context.Context, _ time.Duration) error { return nil }
	return s
}

// drainTransfers 同步排空下载与上传优先级队列，使测试无需 sleep 即可断言结果。
func drainTransfers(s *ReleaseService) {
	for {
		s.mu.Lock()
		dt, hasDL := s.dlQueue.pop()
		s.mu.Unlock()
		if hasDL {
			s.processDownload(dt)
			continue
		}
		s.mu.Lock()
		ut, hasUL := s.ulQueue.pop()
		s.mu.Unlock()
		if hasUL {
			s.processUpload(ut)
			continue
		}
		return
	}
}

func signWebhook(secret string, body []byte) string {
	mac := hmac.New(sha256.New, []byte(secret))
	mac.Write(body)
	return "sha256=" + hex.EncodeToString(mac.Sum(nil))
}

type releaseFixture struct {
	tag         string
	publishedAt string
	files       map[string]string
	draft       bool
	prerelease  bool
}

func makeReleaseJSON(f releaseFixture, downloadBase string) map[string]any {
	assets := make([]map[string]any, 0, len(f.files))
	names := make([]string, 0, len(f.files))
	for name := range f.files {
		names = append(names, name)
	}
	sort.Strings(names)
	for _, name := range names {
		content := []byte(f.files[name])
		sum := sha256.Sum256(content)
		assets = append(assets, map[string]any{
			"name":                 name,
			"size":                 len(content),
			"digest":               "sha256:" + hex.EncodeToString(sum[:]),
			"browser_download_url": downloadBase + "/" + name,
			"content_type":         "application/octet-stream",
		})
	}
	return map[string]any{
		"tag_name":     f.tag,
		"name":         "BetterHRBUST " + f.tag,
		"body":         "更新说明 " + f.tag,
		"html_url":     "https://github.com/Glassous/BetterHRBUST/releases/tag/" + f.tag,
		"draft":        f.draft,
		"prerelease":   f.prerelease,
		"published_at": f.publishedAt,
		"assets":       assets,
	}
}

func webhookBody(t *testing.T, action string, fullName string, rel map[string]any) []byte {
	t.Helper()
	payload := map[string]any{
		"action":     action,
		"repository": map[string]any{"full_name": fullName},
		"release":    rel,
	}
	b, err := json.Marshal(payload)
	if err != nil {
		t.Fatalf("marshal webhook: %v", err)
	}
	return b
}

func sendSignedWebhook(t *testing.T, s *ReleaseService, secret, event string, body []byte) error {
	t.Helper()
	if err := s.VerifyWebhookSignature(body, signWebhook(secret, body)); err != nil {
		return err
	}
	return s.HandleWebhook(context.Background(), event, body)
}

// ---------- 用例 ----------

func TestWebhookSignatureAndRepoValidation(t *testing.T) {
	s := newTestService(ReleaseServiceConfig{WebhookSecret: "top-secret"}, newMemReleaseStore(), newFakeCOS())
	body := []byte(`{"repository":{"full_name":"Glassous/BetterHRBUST"},"action":"ping"}`)

	if err := s.VerifyWebhookSignature(body, signWebhook("top-secret", body)); err != nil {
		t.Fatalf("合法签名被拒绝: %v", err)
	}
	if err := s.VerifyWebhookSignature(body, signWebhook("wrong-secret", body)); !errors.Is(err, ErrInvalidSignature) {
		t.Fatalf("错误密钥应拒绝，得到 %v", err)
	}
	forged := append([]byte{}, body...)
	forged[len(forged)-2] = 'x'
	if err := s.VerifyWebhookSignature(forged, signWebhook("top-secret", body)); !errors.Is(err, ErrInvalidSignature) {
		t.Fatalf("篡改请求体应拒绝，得到 %v", err)
	}
	if err := s.VerifyWebhookSignature(body, "md5=abc"); !errors.Is(err, ErrInvalidSignature) {
		t.Fatalf("非 sha256 前缀应拒绝，得到 %v", err)
	}
	noSecret := newTestService(ReleaseServiceConfig{}, newMemReleaseStore(), nil)
	if err := noSecret.VerifyWebhookSignature(body, signWebhook("", body)); !errors.Is(err, ErrWebhookSecretMissing) {
		t.Fatalf("未配置密钥应返回 ErrWebhookSecretMissing，得到 %v", err)
	}

	otherRepo := []byte(`{"action":"published","repository":{"full_name":"attacker/evil"},"release":{"tag_name":"v9.9.9"}}`)
	if err := s.HandleWebhook(context.Background(), "release", otherRepo); !errors.Is(err, ErrRepoMismatch) {
		t.Fatalf("他仓库事件应返回 ErrRepoMismatch，得到 %v", err)
	}
}

func TestWebhookPublishesMetadataImmediatelyAndMirrorsIdempotently(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(404)
	}))
	defer srv.Close()
	// 用专门文件服务器提供附件内容
	files := map[string]string{
		"BetterHRBUST-2.2.0-android.apk":       "apk-binary-content",
		"BetterHRBUST-2.2.0-windows-setup.exe": "exe-binary-content",
	}
	fileSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		name := strings.TrimPrefix(r.URL.Path, "/")
		content, ok := files[name]
		if !ok {
			http.NotFound(w, r)
			return
		}
		_, _ = io.WriteString(w, content)
	}))
	defer fileSrv.Close()

	store := newMemReleaseStore()
	cosStore := newFakeCOS()
	s := newTestService(ReleaseServiceConfig{
		Repo:          "Glassous/BetterHRBUST",
		WebhookSecret: "wh-secret",
		COSPrefix:     "releases/",
	}, store, cosStore)

	rel := makeReleaseJSON(releaseFixture{
		tag:         "v2.2.0",
		publishedAt: "2026-12-24T08:00:00Z",
		files:       files,
	}, fileSrv.URL)
	body := webhookBody(t, "published", "Glassous/BetterHRBUST", rel)
	if err := sendSignedWebhook(t, s, "wh-secret", "release", body); err != nil {
		t.Fatalf("webhook 处理失败: %v", err)
	}

	// 附件尚未转存：版本信息已秒级可见，且下载地址为 GitHub 兜底
	pub, err := s.PublicLatest(context.Background())
	if err != nil {
		t.Fatalf("PublicLatest: %v", err)
	}
	if pub.TagName != "v2.2.0" || pub.Version != "2.2.0" {
		t.Fatalf("版本信息未立即更新: %+v", pub)
	}
	for _, a := range pub.Assets {
		if a.Mirrored || a.DownloadURL != a.GitHubURL || !strings.Contains(a.DownloadURL, fileSrv.URL) {
			t.Fatalf("未转存附件不应暴露 COS 链接: %+v", a)
		}
	}

	// 执行后台转存 -> 逐个切换为 COS 直链
	drainTransfers(s)
	pub, _ = s.PublicLatest(context.Background())
	for _, a := range pub.Assets {
		if !a.Mirrored || !strings.HasPrefix(a.DownloadURL, "https://cdn.example.com/releases/v2.2.0/") {
			t.Fatalf("转存完成后应返回 COS 直链: %+v", a)
		}
		if a.COSURL != "" {
			t.Fatalf("公开接口不应泄露 cosUrl: %+v", a)
		}
		wantKey := strings.TrimPrefix(a.DownloadURL, "https://cdn.example.com/")
		obj := cosStore.objects[wantKey]
		if string(obj.data) != files[a.Name] {
			t.Fatalf("COS 中内容与 GitHub 不一致: %s", a.Name)
		}
	}

	// 重复 webhook / 手动 / 轮询重复触发不应重复转存
	if err := sendSignedWebhook(t, s, "wh-secret", "release", body); err != nil {
		t.Fatal(err)
	}
	drainTransfers(s)
	if got := cosStore.putCount(); got != 2 {
		t.Fatalf("幂等失败：期望仅 2 次上传，实际 %d 次", got)
	}

	// 替换其中一个附件（digest 变化）：只重传该附件
	files["BetterHRBUST-2.2.0-android.apk"] = "apk-binary-content-v2"
	edited := makeReleaseJSON(releaseFixture{
		tag:         "v2.2.0",
		publishedAt: "2026-12-24T08:00:00Z",
		files:       files,
	}, fileSrv.URL)
	if err := sendSignedWebhook(t, s, "wh-secret", "release", webhookBody(t, "edited", "Glassous/BetterHRBUST", edited)); err != nil {
		t.Fatal(err)
	}
	drainTransfers(s)
	if got := cosStore.putCount(); got != 3 {
		t.Fatalf("digest 变化应只重传 1 个附件，实际上传总数 %d", got)
	}
}

func TestTransferRejectsChecksumAndHeadMismatch(t *testing.T) {
	fileSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		// 内容与声明的 digest 不一致（模拟 GitHub 资产被篡改或替换中）
		_, _ = io.WriteString(w, "corrupted-payload")
	}))
	defer fileSrv.Close()

	cosStore := newFakeCOS()
	s := newTestService(ReleaseServiceConfig{}, newMemReleaseStore(), cosStore)

	// 构造摘要对应 "expected-good-payload"，实际下载 "corrupted-payload"
	goodSum := sha256.Sum256([]byte("expected-good-payload"))
	gh := &githubReleaseJSON{
		TagName:     "v3.0.0",
		PublishedAt: "2026-12-24T08:00:00Z",
		Assets: []githubAssetJSON{{
			Name:               "BetterHRBUST-3.0.0-android.apk",
			Size:               int64(len("corrupted-payload")),
			Digest:             "sha256:" + hex.EncodeToString(goodSum[:]),
			BrowserDownloadURL: fileSrv.URL + "/a.apk",
		}},
	}
	incoming := s.convertRelease(gh)
	doc, err := s.applyRelease(context.Background(), incoming, TriggerWebhook)
	if err != nil {
		t.Fatal(err)
	}
	s.enqueueReleaseAssets(doc, false)
	drainTransfers(s)

	pub, _ := s.PublicLatest(context.Background())
	if pub.Assets[0].Mirrored || pub.Assets[0].DownloadURL != pub.Assets[0].GitHubURL {
		t.Fatalf("SHA-256 不符时不应提供 COS 链接: %+v", pub.Assets[0])
	}
	if cosStore.putCount() != 0 {
		t.Fatalf("SHA-256 不符不应上传到 COS，实际上传 %d 次", cosStore.putCount())
	}
	st := s.Status(context.Background())
	if st.CurrentAssets[0].Status != model.ReleaseAssetFailed || st.CurrentAssets[0].NextRetryAt == "" {
		t.Fatalf("失败后应记录 failed 与退避时间: %+v", st.CurrentAssets[0])
	}
	// 未到期退避不应立即重试
	s.enqueueReleaseAssets(doc, false)
	drainTransfers(s)
	if cosStore.putCount() != 0 {
		t.Fatal("退避期内不应重复下载")
	}

	// 场景 2：SHA-256 正确但 COS HEAD 大小核对失败 -> 删除 COS 对象且不标记 ready
	s2 := newTestService(ReleaseServiceConfig{}, newMemReleaseStore(), cosStore)
	cosStore.headFault = true
	gh2 := &githubReleaseJSON{
		TagName:     "v3.0.1",
		PublishedAt: "2026-12-24T09:00:00Z",
		Assets: []githubAssetJSON{{
			Name:               "BetterHRBUST-3.0.1-android.apk",
			Size:               int64(len("corrupted-payload")),
			Digest:             "",
			BrowserDownloadURL: fileSrv.URL + "/b.apk",
		}},
	}
	doc2, _ := s2.applyRelease(context.Background(), s2.convertRelease(gh2), TriggerManual)
	s2.enqueueReleaseAssets(doc2, true)
	drainTransfers(s2)
	pub2, _ := s2.PublicLatest(context.Background())
	if pub2.Assets[0].Mirrored {
		t.Fatal("HEAD 核对不通过不应标记 mirrored")
	}
	cosStore.mu.Lock()
	remain := len(cosStore.objects)
	cosStore.mu.Unlock()
	if remain != 0 {
		t.Fatalf("HEAD 核对失败应清理残缺 COS 对象，剩余 %d 个", remain)
	}
}

func TestDraftPrereleaseRollbackAndRetention(t *testing.T) {
	servedFiles := map[string]string{
		"a-v1.0.0.apk": "v1",
		"a-v1.1.0.apk": "v1.1",
		"a-v1.2.0.apk": "v1.2",
		"b.apk":        "b",
	}
	fileSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		name := strings.TrimPrefix(r.URL.Path, "/")
		content, ok := servedFiles[name]
		if !ok {
			http.NotFound(w, r)
			return
		}
		_, _ = io.WriteString(w, content)
	}))
	defer fileSrv.Close()

	cosStore := newFakeCOS()
	s := newTestService(ReleaseServiceConfig{KeepVersions: 2}, newMemReleaseStore(), cosStore)

	s.cfg.WebhookSecret = "secret"
	for _, spec := range []releaseFixture{
		{tag: "v1.0.0", publishedAt: "2026-12-01T08:00:00Z", files: map[string]string{"a-v1.0.0.apk": "v1"}},
		{tag: "v1.1.0", publishedAt: "2026-12-10T08:00:00Z", files: map[string]string{"a-v1.1.0.apk": "v1.1"}},
		{tag: "v1.2.0", publishedAt: "2026-12-20T08:00:00Z", files: map[string]string{"a-v1.2.0.apk": "v1.2"}},
	} {
		servedFiles[spec.filesKey()] = spec.firstContent()
		rel := makeReleaseJSON(spec, fileSrv.URL)
		if err := sendSignedWebhook(t, s, "secret", "release", webhookBody(t, "published", "Glassous/BetterHRBUST", rel)); err != nil {
			t.Fatal(err)
		}
		drainTransfers(s)
	}

	// draft / prerelease 直接忽略
	for _, f := range []releaseFixture{
		{tag: "v9.0.0-draft", publishedAt: "2026-12-22T08:00:00Z", draft: true, files: map[string]string{"d.apk": "d"}},
		{tag: "v9.0.0-rc1", publishedAt: "2026-12-22T08:00:00Z", prerelease: true, files: map[string]string{"rc.apk": "rc"}},
	} {
		if err := sendSignedWebhook(t, s, "secret", "release", webhookBody(t, "published", "Glassous/BetterHRBUST", makeReleaseJSON(f, fileSrv.URL))); err != nil {
			t.Fatal(err)
		}
	}
	if got := s.currentTag(context.Background()); got != "v1.2.0" {
		t.Fatalf("draft/prerelease 不应成为当前版本，得到 %s", got)
	}

	// 保留策略：默认保留最新两版，最老的 v1.0.0 的 COS 与元数据被清理
	if cosStore.putCount() != 3 {
		t.Fatalf("前三个版本应已完成 3 次上传，实际 %d", cosStore.putCount())
	}
	status := s.Status(context.Background())
	if len(status.RetainedTags) != 2 {
		t.Fatalf("期望保留 2 个版本，实际 %v", status.RetainedTags)
	}
	if _, err := s.store.GetRelease(context.Background(), "v1.0.0"); err == nil {
		t.Fatal("过期版本记录应已删除")
	}
	for key := range cosStore.objects {
		if strings.Contains(key, "v1.0.0") {
			t.Fatalf("过期版本 COS 对象应已清理: %s", key)
		}
	}

	// 删除当前版本 v1.2.0 -> 回退到 v1.1.0
	delBody := webhookBody(t, "deleted", "Glassous/BetterHRBUST", makeReleaseJSON(
		releaseFixture{tag: "v1.2.0", publishedAt: "2026-12-20T08:00:00Z", files: map[string]string{"a-v1.2.0.apk": "v1.2"}}, fileSrv.URL))
	if err := sendSignedWebhook(t, s, "secret", "release", delBody); err != nil {
		t.Fatal(err)
	}
	pub, err := s.PublicLatest(context.Background())
	if err != nil || pub.TagName != "v1.1.0" {
		t.Fatalf("删除当前版本后应回退到 v1.1.0，得到 %+v err=%v", pub, err)
	}
	for key := range cosStore.objects {
		if strings.Contains(key, "v1.2.0") {
			t.Fatalf("被删除版本的 COS 文件应被清理: %s", key)
		}
	}

	// 旧版本的 edited webhook 不应把 CurrentTag 切回旧版本
	olderEdit := makeReleaseJSON(releaseFixture{tag: "v1.1.0", publishedAt: "2026-12-10T08:00:00Z", files: map[string]string{"a-v1.1.0.apk": "v1.1"}}, fileSrv.URL)
	// 先把 v1.1.0 publishedAt 设为更早，模拟旧版本仅编辑说明
	olderEdit["published_at"] = "2026-12-10T08:00:00Z"
	sCurrent := newMemReleaseStore()
	s2 := newTestService(ReleaseServiceConfig{}, sCurrent, cosStore)
	_, _ = s2.applyRelease(context.Background(), mustConvert(t, s, olderEdit), TriggerWebhook)
	newer := mustConvert(t, s, makeReleaseJSON(releaseFixture{tag: "v1.2.0", publishedAt: "2026-12-20T08:00:00Z", files: map[string]string{"b.apk": "b"}}, fileSrv.URL))
	_, _ = s2.applyRelease(context.Background(), newer, TriggerWebhook)
	oldAgain := mustConvert(t, s, olderEdit)
	_, _ = s2.applyRelease(context.Background(), oldAgain, TriggerWebhook)
	if got := s2.currentTag(context.Background()); got != "v1.2.0" {
		t.Fatalf("旧版本 edited 不应回切当前版本，得到 %s", got)
	}
}

func mustConvert(t *testing.T, s *ReleaseService, m map[string]any) *model.Release {
	t.Helper()
	b, _ := json.Marshal(m)
	var gh githubReleaseJSON
	if err := json.Unmarshal(b, &gh); err != nil {
		t.Fatal(err)
	}
	rel := s.convertRelease(&gh)
	if rel == nil {
		t.Fatal("convertRelease returned nil")
	}
	return rel
}

func TestPollingETagAndStaleFallback(t *testing.T) {
	fileSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = io.WriteString(w, "apk-content")
	}))
	defer fileSrv.Close()

	var mode string
	lastETagSeen := ""
	const currentETag = `"etag-v2.2.0"`
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		lastETagSeen = r.Header.Get("If-None-Match")
		switch mode {
		case "fail":
			w.WriteHeader(http.StatusBadGateway)
			return
		case "304":
			if r.Header.Get("If-None-Match") != currentETag {
				t.Errorf("304 场景未携带正确 ETag: %s", r.Header.Get("If-None-Match"))
			}
			w.WriteHeader(http.StatusNotModified)
			return
		}
		rel := makeReleaseJSON(releaseFixture{
			tag:         "v2.2.0",
			publishedAt: "2026-12-24T08:00:00Z",
			files:       map[string]string{"BetterHRBUST-2.2.0-android.apk": "apk-content"},
		}, fileSrv.URL)
		w.Header().Set("ETag", currentETag)
		_ = json.NewEncoder(w).Encode(rel)
	}))
	defer srv.Close()

	s := newTestService(ReleaseServiceConfig{GitHubAPIBase: srv.URL, Repo: "Glassous/BetterHRBUST"}, newMemReleaseStore(), newFakeCOS())
	ctx := context.Background()

	// 首次轮询拉取成功并记录 ETag
	if err := s.SyncNow(ctx, TriggerStartup, false); err != nil {
		t.Fatalf("首次轮询失败: %v", err)
	}
	if lastETagSeen != "" {
		t.Fatalf("首次轮询不应发送 If-None-Match，实际 %q", lastETagSeen)
	}

	// 第二次带 ETag，GitHub 返回 304
	mode = "304"
	if err := s.SyncNow(ctx, TriggerPoll, false); err != nil {
		t.Fatalf("304 对账失败: %v", err)
	}
	if lastETagSeen != currentETag {
		t.Fatalf("轮询应携带 ETag，实际 %q", lastETagSeen)
	}
	pub, _ := s.PublicLatest(ctx)
	if pub.Stale {
		t.Fatal("304 后不应标记 stale")
	}

	// GitHub 拉取失败：保留缓存并标记 stale，不直接报错
	mode = "fail"
	err := s.SyncNow(ctx, TriggerPoll, false)
	if err == nil {
		t.Fatal("502 应返回内部错误供日志记录")
	}
	pub, pubErr := s.PublicLatest(ctx)
	if pubErr != nil || !pub.Stale || pub.TagName != "v2.2.0" {
		t.Fatalf("GitHub 故障时应返回 stale 缓存，得到 pub=%+v err=%v", pub, pubErr)
	}
}

func (f releaseFixture) filesKey() string {
	for k := range f.files {
		return k
	}
	return ""
}

func (f releaseFixture) firstContent() string {
	for _, v := range f.files {
		return v
	}
	return ""
}

func TestPriorityQueueOrder(t *testing.T) {
	q := newPriorityTaskQueue(32)
	q.push(assetTask{Tag: "v2.2.0", Name: "BetterHRBUST-2.2.0-desktop-all.zip", Size: 200 << 20, Priority: assetPriority("BetterHRBUST-2.2.0-desktop-all.zip")})
	q.push(assetTask{Tag: "v2.2.0", Name: "BetterHRBUST-2.2.0-linux-amd64.deb", Size: 30 << 20, Priority: assetPriority("BetterHRBUST-2.2.0-linux-amd64.deb")})
	q.push(assetTask{Tag: "v2.2.0", Name: "BetterHRBUST-2.2.0-windows-setup.exe", Size: 40 << 20, Priority: assetPriority("BetterHRBUST-2.2.0-windows-setup.exe")})
	q.push(assetTask{Tag: "v2.2.0", Name: "BetterHRBUST-2.2.0-android.apk", Size: 15 << 20, Priority: assetPriority("BetterHRBUST-2.2.0-android.apk")})
	q.push(assetTask{Tag: "v2.2.0", Name: "BetterHRBUST-2.2.0-ios-unsigned.ipa", Size: 10 << 20, Priority: assetPriority("BetterHRBUST-2.2.0-ios-unsigned.ipa")})

	var order []string
	for {
		item, ok := q.pop()
		if !ok {
			break
		}
		order = append(order, item.Name)
	}
	want := []string{
		"BetterHRBUST-2.2.0-ios-unsigned.ipa",
		"BetterHRBUST-2.2.0-android.apk",
		"BetterHRBUST-2.2.0-windows-setup.exe",
		"BetterHRBUST-2.2.0-linux-amd64.deb",
		"BetterHRBUST-2.2.0-desktop-all.zip",
	}
	if strings.Join(order, ",") != strings.Join(want, ",") {
		t.Fatalf("优先级出队顺序错误:\n got=%v\nwant=%v", order, want)
	}
}

func TestUploadLocalRetryReusesDownloadedFileAndRecordsMetrics(t *testing.T) {
	var dlCount int
	var mu sync.Mutex
	payload := "apk-content-for-retry-test"
	fileSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		mu.Lock()
		dlCount++
		mu.Unlock()
		_, _ = io.WriteString(w, payload)
	}))
	defer fileSrv.Close()

	cosStore := newFakeCOS()
	cosStore.failPutsRemaining = 2 // 前 2 次上传失败，第 3 次成功
	s := newTestService(ReleaseServiceConfig{COSPrefix: "releases/"}, newMemReleaseStore(), cosStore)
	defer s.Close()

	rel := makeReleaseJSON(releaseFixture{
		tag:         "v2.2.0",
		publishedAt: "2026-12-24T08:00:00Z",
		files:       map[string]string{"BetterHRBUST-2.2.0-android.apk": payload},
	}, fileSrv.URL)
	doc, err := s.applyRelease(context.Background(), mustConvert(t, s, rel), TriggerManual)
	if err != nil {
		t.Fatal(err)
	}
	s.enqueueReleaseAssets(doc, true)
	drainTransfers(s)

	mu.Lock()
	gotDL := dlCount
	mu.Unlock()
	if gotDL != 1 {
		t.Fatalf("上传局部重试应复用本地文件，期望 GitHub 下载 1 次，实际 %d 次", gotDL)
	}
	st := s.Status(context.Background())
	if !st.CurrentAssets[0].Mirrored || st.CurrentAssets[0].Status != model.ReleaseAssetReady {
		t.Fatalf("第 3 次重试成功后应标记 ready: %+v", st.CurrentAssets[0])
	}
}

func TestBackoffDelayCurve(t *testing.T) {
	wants := []time.Duration{
		15 * time.Second,
		30 * time.Second,
		1 * time.Minute,
		2 * time.Minute,
		5 * time.Minute,
		15 * time.Minute,
		15 * time.Minute,
	}
	for i, want := range wants {
		if got := backoffDelay(i + 1); got != want {
			t.Fatalf("backoffDelay(%d) = %v，期望 %v", i+1, got, want)
		}
	}
}

func TestDownloadRedirectAndPersistentStats(t *testing.T) {
	store := newMemReleaseStore()
	cosStore := newFakeCOS()
	s := newTestService(ReleaseServiceConfig{
		COSPrefix:       "releases/",
		DownloadBaseURL: "https://bthadmin.vodyanitsa.top",
	}, store, cosStore)
	ctx := context.Background()

	v210 := makeReleaseJSON(releaseFixture{
		tag:         "v2.1.0",
		publishedAt: "2026-12-01T08:00:00Z",
		files: map[string]string{
			"BetterHRBUST-2.1.0-android.apk":       "apk-210",
			"BetterHRBUST-2.1.0-desktop-all.zip":   "all-210",
			"BetterHRBUST-2.1.0-linux-amd64.deb":   "deb-210",
			"BetterHRBUST-2.1.0-windows-setup.exe": "win-210",
		},
	}, "https://github.com/Glassous/BetterHRBUST/releases/download/v2.1.0")
	if _, err := s.applyRelease(ctx, mustConvert(t, s, v210), TriggerWebhook); err != nil {
		t.Fatal(err)
	}

	v220 := makeReleaseJSON(releaseFixture{
		tag:         "v2.2.0",
		publishedAt: "2026-12-25T08:00:00Z",
		files: map[string]string{
			"BetterHRBUST-2.2.0-android.apk":      "apk-220",
			"BetterHRBUST-2.2.0-ios-unsigned.ipa": "ipa-220",
			"BetterHRBUST-2.2.0-macos-arm64.dmg":  "dmg-220",
		},
	}, "https://github.com/Glassous/BetterHRBUST/releases/download/v2.2.0")
	doc220, err := s.applyRelease(ctx, mustConvert(t, s, v220), TriggerWebhook)
	if err != nil {
		t.Fatal(err)
	}

	// 标记 v2.2.0 的 android.apk 已转存 COS
	doc220.Assets[0].Status = model.ReleaseAssetReady
	doc220.Assets[0].COSKey = "releases/v2.2.0/BetterHRBUST-2.2.0-android.apk"
	_ = store.UpsertRelease(ctx, doc220)

	// PublicLatest 的 downloadUrl 应指向统计跳转地址，且不再泄露 cosUrl
	pub, err := s.PublicLatest(ctx)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(pub.Assets[0].DownloadURL, "https://bthadmin.vodyanitsa.top/api/release/download/v2.2.0/") {
		t.Fatalf("downloadUrl 应指向跳转统计地址，得到 %q", pub.Assets[0].DownloadURL)
	}
	if pub.Assets[0].COSURL != "" {
		t.Fatalf("公开接口不应返回 cosUrl，得到 %q", pub.Assets[0].COSURL)
	}
	rawPub, _ := json.Marshal(pub)
	if strings.Contains(string(rawPub), "cosUrl") || strings.Contains(string(rawPub), "cdn.example.com") {
		t.Fatalf("公开响应 JSON 不应泄露 cosUrl 或 COS/CDN 域名: %s", string(rawPub))
	}

	// 下载跳转到正确目标并累加计数
	gotCOS, err := s.ResolveDownloadRedirect(ctx, "v2.2.0", "BetterHRBUST-2.2.0-android.apk", true)
	if err != nil || !strings.HasPrefix(gotCOS, "https://cdn.example.com/releases/v2.2.0/") {
		t.Fatalf("已转存附件应跳转 COS，得到 %q err=%v", gotCOS, err)
	}
	_, _ = s.ResolveDownloadRedirect(ctx, "v2.2.0", "BetterHRBUST-2.2.0-android.apk", true)
	_, _ = s.ResolveDownloadRedirect(ctx, "v2.2.0", "BetterHRBUST-2.2.0-android.apk", false) // 不计数
	gotGH, err := s.ResolveDownloadRedirect(ctx, "v2.2.0", "BetterHRBUST-2.2.0-ios-unsigned.ipa", true)
	if err != nil || !strings.HasPrefix(gotGH, "https://github.com/") {
		t.Fatalf("未转存附件应跳转 GitHub，得到 %q err=%v", gotGH, err)
	}
	_, _ = s.ResolveDownloadRedirect(ctx, "v2.2.0", "BetterHRBUST-2.2.0-macos-arm64.dmg", true)
	_, _ = s.ResolveDownloadRedirect(ctx, "v2.1.0", "BetterHRBUST-2.1.0-android.apk", true)
	_, _ = s.ResolveDownloadRedirect(ctx, "v2.1.0", "BetterHRBUST-2.1.0-desktop-all.zip", true)
	_, _ = s.ResolveDownloadRedirect(ctx, "v2.1.0", "BetterHRBUST-2.1.0-linux-amd64.deb", true)
	_, _ = s.ResolveDownloadRedirect(ctx, "v2.1.0", "BetterHRBUST-2.1.0-windows-setup.exe", true)

	// 模拟保留策略删除旧版本 v2.1.0：持久下载统计必须依然保留！
	if err := store.DeleteRelease(ctx, "v2.1.0"); err != nil {
		t.Fatal(err)
	}

	stats, err := s.DownloadStats(ctx)
	if err != nil {
		t.Fatal(err)
	}
	if stats.TotalDownloads != 8 {
		t.Fatalf("总下载量期望 8，实际 %d", stats.TotalDownloads)
	}
	byPlat := map[string]int64{}
	for _, g := range stats.ByPlatform {
		byPlat[g.Key] = g.Count
	}
	if byPlat[model.PlatformAndroid] != 3 || byPlat[model.PlatformIOS] != 1 || byPlat[model.PlatformWindows] != 1 ||
		byPlat[model.PlatformMacOS] != 1 || byPlat[model.PlatformLinux] != 1 || byPlat[model.PlatformBundle] != 1 {
		t.Fatalf("分系统总计异常: %+v", byPlat)
	}
	if len(stats.ByVersion) != 2 || stats.ByVersion[0].Key != "v2.2.0" || stats.ByVersion[0].Count != 4 ||
		stats.ByVersion[1].Key != "v2.1.0" || stats.ByVersion[1].Count != 4 {
		t.Fatalf("分版本总计（含已清理旧版）异常: %+v", stats.ByVersion)
	}
	st := s.Status(ctx)
	if st.DownloadStats == nil || st.DownloadStats.TotalDownloads != 8 {
		t.Fatalf("AdminStatus 应包含持久下载统计: %+v", st.DownloadStats)
	}
	if st.CurrentAssets[0].Downloads != 2 {
		t.Fatalf("当前版本 android.apk 独立计数应为 2，实际 %d", st.CurrentAssets[0].Downloads)
	}
}

func TestDesktopAllBundleNeverUsesCOS(t *testing.T) {
	store := newMemReleaseStore()
	cosStore := newFakeCOS()
	s := newTestService(ReleaseServiceConfig{
		COSPrefix:       "releases/",
		DownloadBaseURL: "https://bthadmin.vodyanitsa.top",
	}, store, cosStore)
	ctx := context.Background()

	rel := makeReleaseJSON(releaseFixture{
		tag:         "v2.3.0",
		publishedAt: "2026-12-27T08:00:00Z",
		files: map[string]string{
			"BetterHRBUST-2.3.0-android.apk":     "apk",
			"BetterHRBUST-2.3.0-desktop-all.zip": "all",
		},
	}, "https://github.com/Glassous/BetterHRBUST/releases/download/v2.3.0")
	doc, err := s.applyRelease(ctx, mustConvert(t, s, rel), TriggerWebhook)
	if err != nil {
		t.Fatal(err)
	}

	// 入队检查：desktop-all 不应被加入下载队列
	s.enqueueReleaseAssets(doc, true)
	if s.dlQueue.contains(assetKey("v2.3.0", "BetterHRBUST-2.3.0-desktop-all.zip")) {
		t.Fatal("desktop-all 不应入队转存 COS")
	}
	if !s.dlQueue.contains(assetKey("v2.3.0", "BetterHRBUST-2.3.0-android.apk")) {
		t.Fatal("android.apk 应正常入队转存 COS")
	}

	// 即使历史库记录里 desktop-all 已经是 ready + 有 COSKey，仍必须只走 GitHub Release
	for i := range doc.Assets {
		if strings.Contains(doc.Assets[i].Name, "desktop-all") {
			doc.Assets[i].Status = model.ReleaseAssetReady
			doc.Assets[i].COSKey = "releases/v2.3.0/" + doc.Assets[i].Name
		}
	}
	_ = store.UpsertRelease(ctx, doc)

	got, err := s.ResolveDownloadRedirect(ctx, "v2.3.0", "BetterHRBUST-2.3.0-desktop-all.zip", true)
	if err != nil || !strings.HasPrefix(got, "https://github.com/") {
		t.Fatalf("desktop-all 必须强制跳转到 GitHub，得到 %q err=%v", got, err)
	}

	pub, err := s.PublicLatest(ctx)
	if err != nil {
		t.Fatal(err)
	}
	for _, a := range pub.Assets {
		if strings.Contains(a.Name, "desktop-all") && a.Mirrored {
			t.Fatalf("desktop-all 不应标记 mirrored: %+v", a)
		}
	}

	st := s.Status(ctx)
	foundBundle := false
	for _, a := range st.CurrentAssets {
		if strings.Contains(a.Name, "desktop-all") {
			foundBundle = true
			if a.Status != "github_only" || a.Mirrored || !strings.HasPrefix(a.DownloadURL, "https://github.com/") {
				t.Fatalf("管理端应将 desktop-all 显示为 github_only: %+v", a)
			}
		}
	}
	if !foundBundle {
		t.Fatal("管理端列表缺少 desktop-all")
	}
}

func TestSeparateSmallAndLargeCOSCircuitBreakers(t *testing.T) {
	store := newMemReleaseStore()
	cosStore := newFakeCOS()
	now := time.Date(2026, 12, 27, 10, 0, 0, 0, time.UTC)
	s := newTestService(ReleaseServiceConfig{
		COSPrefix:       "releases/",
		DownloadBaseURL: "https://bthadmin.vodyanitsa.top",
		COSCircuit: COSCircuitConfig{
			LargeAssetThresholdMB: 20,
			Small:                 COSCircuitTierConfig{HourlyLimitMB: 8, DailyLimitMB: 20},
			Large:                 COSCircuitTierConfig{HourlyLimitMB: 50, DailyLimitMB: 100},
		},
	}, store, cosStore)
	s.now = func() time.Time { return now }
	ctx := context.Background()

	rel := makeReleaseJSON(releaseFixture{
		tag:         "v2.4.0",
		publishedAt: "2026-12-27T08:00:00Z",
		files: map[string]string{
			"BetterHRBUST-2.4.0-android.apk":       "apk",
			"BetterHRBUST-2.4.0-windows-setup.exe": "exe",
		},
	}, "https://github.com/Glassous/BetterHRBUST/releases/download/v2.4.0")
	doc, err := s.applyRelease(ctx, mustConvert(t, s, rel), TriggerWebhook)
	if err != nil {
		t.Fatal(err)
	}
	for i := range doc.Assets {
		doc.Assets[i].Status = model.ReleaseAssetReady
		doc.Assets[i].COSKey = "releases/v2.4.0/" + doc.Assets[i].Name
		if strings.HasSuffix(doc.Assets[i].Name, ".apk") {
			doc.Assets[i].Size = 4 << 20 // 4 MB -> 小包
		} else {
			doc.Assets[i].Size = 40 << 20 // 40 MB -> 大包
		}
	}
	_ = store.UpsertRelease(ctx, doc)

	// 小包放行 2 次（4MB + 4MB = 8MB 达到小时上限），第 3 次触发小包熔断回退 GitHub
	for i := 0; i < 2; i++ {
		got, err := s.ResolveDownloadRedirect(ctx, "v2.4.0", "BetterHRBUST-2.4.0-android.apk", true)
		if err != nil || !strings.HasPrefix(got, "https://cdn.example.com/") {
			t.Fatalf("小包第 %d 次应走 COS，得到 %q err=%v", i+1, got, err)
		}
	}
	gotSmallTripped, err := s.ResolveDownloadRedirect(ctx, "v2.4.0", "BetterHRBUST-2.4.0-android.apk", true)
	if err != nil || !strings.HasPrefix(gotSmallTripped, "https://github.com/") {
		t.Fatalf("小包第 3 次应熔断回退 GitHub，得到 %q err=%v", gotSmallTripped, err)
	}

	// 大包不受小包熔断影响，依然可以走 COS 1 次（40MB <= 50MB）
	gotLargeOK, err := s.ResolveDownloadRedirect(ctx, "v2.4.0", "BetterHRBUST-2.4.0-windows-setup.exe", true)
	if err != nil || !strings.HasPrefix(gotLargeOK, "https://cdn.example.com/") {
		t.Fatalf("大包不应受小包熔断影响，得到 %q err=%v", gotLargeOK, err)
	}
	// 大包第 2 次（40+40=80 > 50MB）触发大包熔断
	gotLargeTripped, err := s.ResolveDownloadRedirect(ctx, "v2.4.0", "BetterHRBUST-2.4.0-windows-setup.exe", true)
	if err != nil || !strings.HasPrefix(gotLargeTripped, "https://github.com/") {
		t.Fatalf("大包第 2 次应熔断回退 GitHub，得到 %q err=%v", gotLargeTripped, err)
	}

	st := s.Status(ctx)
	if st.COSCircuit == nil || !st.COSCircuit.Small.Open || !st.COSCircuit.Large.Open {
		t.Fatalf("熔断快照异常（小包与大包均已触发熔断）: %+v", st.COSCircuit)
	}

	// 推进到下一小时：小时窗口复位，小包与大包均自动恢复走 COS
	now = now.Add(time.Hour)
	if snap := s.Status(ctx).COSCircuit; snap.Small.Open || snap.Large.Open {
		t.Fatalf("跨小时后熔断状态应自动复位: %+v", snap)
	}
	gotSmallRecovered, err := s.ResolveDownloadRedirect(ctx, "v2.4.0", "BetterHRBUST-2.4.0-android.apk", true)
	if err != nil || !strings.HasPrefix(gotSmallRecovered, "https://cdn.example.com/") {
		t.Fatalf("跨小时后小包应恢复走 COS，得到 %q err=%v", gotSmallRecovered, err)
	}
}

func TestSignedModeDoesNotLeakIntoCacheablePublicLatest(t *testing.T) {
	store := newMemReleaseStore()
	cosStore := newFakeCOS()
	cosStore.authMode = COSAuthModePresign
	cosStore.downloadURLFunc = func(key string) string {
		return "https://bucket.cos.ap-guangzhou.myqcloud.com/" + key + "?q-signature=sig123"
	}
	s := newTestService(ReleaseServiceConfig{
		COSPrefix:       "releases/",
		DownloadBaseURL: "", // 模拟关闭跳转端点
	}, store, cosStore)
	ctx := context.Background()

	rel := makeReleaseJSON(releaseFixture{
		tag:         "v2.5.0",
		publishedAt: "2026-12-27T08:00:00Z",
		files:       map[string]string{"BetterHRBUST-2.5.0-android.apk": "apk"},
	}, "https://github.com/Glassous/BetterHRBUST/releases/download/v2.5.0")
	doc, err := s.applyRelease(ctx, mustConvert(t, s, rel), TriggerWebhook)
	if err != nil {
		t.Fatal(err)
	}
	doc.Assets[0].Status = model.ReleaseAssetReady
	doc.Assets[0].COSKey = "releases/v2.5.0/BetterHRBUST-2.5.0-android.apk"
	_ = store.UpsertRelease(ctx, doc)

	pub, err := s.PublicLatest(ctx)
	if err != nil {
		t.Fatal(err)
	}
	if strings.Contains(pub.Assets[0].DownloadURL, "q-signature") || !strings.HasPrefix(pub.Assets[0].DownloadURL, "https://github.com/") {
		t.Fatalf("关闭跳转端点且启用签名时 PublicLatest 不应返回签名 URL，得到 %q", pub.Assets[0].DownloadURL)
	}

	// 管理端仍应保留跳转或公开基础链接而不泄露签名
	got, err := s.ResolveDownloadRedirect(ctx, "v2.5.0", "BetterHRBUST-2.5.0-android.apk", true)
	if err != nil || !strings.Contains(got, "q-signature=sig123") {
		t.Fatalf("跳转端点应返回动态签名 URL，得到 %q err=%v", got, err)
	}
}
