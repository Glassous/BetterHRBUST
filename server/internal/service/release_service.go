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
	"log"
	"net/http"
	"os"
	"path"
	"path/filepath"
	"regexp"
	"strings"
	"sync"
	"time"

	"github.com/Glassous/BetterHRBUST/server/internal/model"
)

// 触发来源。
const (
	TriggerStartup = "startup"
	TriggerWebhook = "webhook"
	TriggerPoll    = "poll"
	TriggerManual  = "manual"
)

var (
	ErrWebhookSecretMissing = errors.New("webhook 密钥未配置")
	ErrInvalidSignature     = errors.New("webhook 签名校验失败")
	ErrRepoMismatch         = errors.New("非本仓库的 webhook 事件")
	ErrNoRelease            = errors.New("暂无已同步的 Release")
)

// ReleaseStore 抽象版本元数据与同步游标的持久化，生产为 MongoDB，测试为内存实现。
type ReleaseStore interface {
	UpsertRelease(ctx context.Context, doc *model.Release) error
	GetRelease(ctx context.Context, tag string) (*model.Release, error)
	ListReleasesByPublishedDesc(ctx context.Context, limit int64) ([]model.Release, error)
	DeleteRelease(ctx context.Context, tag string) error
	GetSyncState(ctx context.Context) (*model.ReleaseSyncState, error)
	SaveSyncState(ctx context.Context, doc *model.ReleaseSyncState) error
}

// ReleaseServiceConfig 版本同步与 COS 转存运行参数。
type ReleaseServiceConfig struct {
	Repo           string
	GitHubToken    string
	WebhookSecret  string
	PollInterval   time.Duration
	KeepVersions   int
	COSPrefix      string
	GitHubAPIBase  string // 默认 https://api.github.com，测试可指向 httptest.Server
	GitHubPageBase string // 默认 https://github.com/<repo>
}

type assetTask struct {
	Tag   string
	Name  string
	Force bool
}

// ReleaseService 实现「GitHub Release 中转 + 附件转存 COS」。
//
// 设计要点：
//   - 元数据同步与附件传输解耦：webhook 到达即写库更新版本信息，附件由后台 worker 并发转存，
//     每完成一个附件即可单独对外切换为 COS 直链，不必等全部附件完成；
//   - 转存幂等键为 tag + 文件名 + digest + size：已 ready 且指纹未变的附件直接复用，不重复上传；
//   - 下载到临时文件校验大小与 SHA-256，上传 COS 后 HEAD 核对大小与元数据哈希，全部通过才标记 ready；
//     任一环节失败都清理临时文件并继续提供 GitHub 直链，并按指数退避自动重试；
//   - DB 只持久化 pending / ready / failed，transferring 由内存 inflight 派生，重启不会留下卡死状态。
type ReleaseService struct {
	cfg     ReleaseServiceConfig
	store   ReleaseStore
	cos     ReleaseCOS
	apiHTTP *http.Client
	dlHTTP  *http.Client

	sem chan struct{} // 容量 1，串行化元数据对账任务

	mu        sync.Mutex // 串行化 store 内的读-改-写以及 inflight / queued 访问
	inflight  map[string]bool
	queued    map[string]bool
	queue     chan assetTask
	startOnce sync.Once
	ctx       context.Context
	cancel    context.CancelFunc
	wg        sync.WaitGroup
	now       func() time.Time
}

// NewReleaseService 构造版本中转服务；cosClient 为 nil 时不执行转存，仅提供版本中转与 GitHub 直链。
func NewReleaseService(cfg ReleaseServiceConfig, store ReleaseStore, cosClient ReleaseCOS) *ReleaseService {
	if cfg.Repo == "" {
		cfg.Repo = "Glassous/BetterHRBUST"
	}
	if cfg.PollInterval <= 0 {
		cfg.PollInterval = 12 * time.Minute
	}
	if cfg.KeepVersions < 1 {
		cfg.KeepVersions = 2
	}
	if cfg.COSPrefix == "" {
		cfg.COSPrefix = "releases/"
	}
	cfg.COSPrefix = strings.Trim(cfg.COSPrefix, "/") + "/"
	if cfg.GitHubAPIBase == "" {
		cfg.GitHubAPIBase = "https://api.github.com"
	}
	cfg.GitHubAPIBase = strings.TrimRight(cfg.GitHubAPIBase, "/")
	if cfg.GitHubPageBase == "" {
		cfg.GitHubPageBase = "https://github.com/" + cfg.Repo
	}
	cfg.GitHubPageBase = strings.TrimRight(cfg.GitHubPageBase, "/")

	return &ReleaseService{
		cfg:      cfg,
		store:    store,
		cos:      cosClient,
		apiHTTP:  &http.Client{Timeout: 20 * time.Second},
		dlHTTP:   &http.Client{Timeout: 0},
		sem:      make(chan struct{}, 1),
		inflight: make(map[string]bool),
		queued:   make(map[string]bool),
		queue:    make(chan assetTask, 1024),
		now:      func() time.Time { return time.Now().UTC() },
	}
}

// Start 启动后台 worker、启动即对账、定时轮询与失败退避补偿。
func (s *ReleaseService) Start(parent context.Context) {
	s.startOnce.Do(func() {
		s.ctx, s.cancel = context.WithCancel(parent)
		const workerCount = 3
		for i := 0; i < workerCount; i++ {
			s.wg.Add(1)
			go s.workerLoop()
		}
		s.wg.Add(1)
		go s.retrySweepLoop()
		s.wg.Add(1)
		go s.pollLoop()
	})
}

// Close 停止后台任务并等待退出。
func (s *ReleaseService) Close() {
	if s.cancel != nil {
		s.cancel()
		s.wg.Wait()
	}
}

// WebhookConfigured 表示是否配置了 webhook 密钥。
func (s *ReleaseService) WebhookConfigured() bool {
	return strings.TrimSpace(s.cfg.WebhookSecret) != ""
}

// VerifyWebhookSignature 校验 GitHub X-Hub-Signature-256（HMAC-SHA256）。
func (s *ReleaseService) VerifyWebhookSignature(body []byte, signatureHeader string) error {
	if !s.WebhookConfigured() {
		return ErrWebhookSecretMissing
	}
	sigHex, ok := strings.CutPrefix(strings.TrimSpace(signatureHeader), "sha256=")
	if !ok {
		return ErrInvalidSignature
	}
	sig, err := hex.DecodeString(sigHex)
	if err != nil {
		return ErrInvalidSignature
	}
	mac := hmac.New(sha256.New, []byte(s.cfg.WebhookSecret))
	mac.Write(body)
	if !hmac.Equal(mac.Sum(nil), sig) {
		return ErrInvalidSignature
	}
	return nil
}

type githubAssetJSON struct {
	Name               string `json:"name"`
	Size               int64  `json:"size"`
	Digest             string `json:"digest"`
	BrowserDownloadURL string `json:"browser_download_url"`
	URL                string `json:"url"`
	ContentType        string `json:"content_type"`
}

type githubReleaseJSON struct {
	TagName     string            `json:"tag_name"`
	Name        string            `json:"name"`
	Body        string            `json:"body"`
	HTMLURL     string            `json:"html_url"`
	Draft       bool              `json:"draft"`
	Prerelease  bool              `json:"prerelease"`
	PublishedAt string            `json:"published_at"`
	CreatedAt   string            `json:"created_at"`
	Assets      []githubAssetJSON `json:"assets"`
}

type webhookReleasePayload struct {
	Action     string `json:"action"`
	Repository struct {
		FullName string `json:"full_name"`
	} `json:"repository"`
	Release *githubReleaseJSON `json:"release"`
}

// HandleWebhook 处理已完成签名校验的事件。
// published / edited 立即更新版本元数据并异步转存附件；deleted / unpublished 回退到上一可用版本。
func (s *ReleaseService) HandleWebhook(ctx context.Context, event string, body []byte) error {
	if event == "ping" {
		var ping webhookReleasePayload
		if err := json.Unmarshal(body, &ping); err != nil {
			return ErrRepoMismatch
		}
		if ping.Repository.FullName != "" && !strings.EqualFold(ping.Repository.FullName, s.cfg.Repo) {
			return ErrRepoMismatch
		}
		return nil
	}
	if event != "release" {
		return nil // 非 release 事件忽略并返回 2xx，避免 GitHub 反复重投
	}

	var payload webhookReleasePayload
	if err := json.Unmarshal(body, &payload); err != nil {
		return errors.New("webhook JSON 解析失败")
	}
	if !strings.EqualFold(strings.TrimSpace(payload.Repository.FullName), s.cfg.Repo) {
		return ErrRepoMismatch
	}
	if payload.Release == nil || strings.TrimSpace(payload.Release.TagName) == "" {
		return nil
	}

	tag := strings.TrimSpace(payload.Release.TagName)
	switch payload.Action {
	case "published", "released", "edited", "prereleased":
		incoming := s.convertRelease(payload.Release)
		if incoming == nil {
			// 转为 draft / prerelease：若它正是当前对外版本则回退
			if s.currentTag(ctx) == tag {
				if err := s.deleteAndRollback(ctx, tag); err != nil {
					log.Printf("[release] 回退草稿/预发布失败: %v", err)
				}
			}
			s.TriggerSync(TriggerWebhook, true)
			return nil
		}
		doc, err := s.applyRelease(ctx, incoming, TriggerWebhook)
		if err != nil {
			return err
		}
		s.cleanupOldVersions(ctx)
		s.enqueueReleaseAssets(doc, false)
		return nil
	case "deleted", "unpublished":
		if err := s.deleteAndRollback(ctx, tag); err != nil {
			return err
		}
		// 异步向 GitHub 对账最新 release：若上一可用版本曾被保留策略清理，可从 GitHub 恢复
		s.TriggerSync(TriggerWebhook, true)
		return nil
	default:
		return nil
	}
}

// TriggerSync 异步触发一次 GitHub 对账（手动检查 / webhook 补偿）；已有对账在跑时返回 false。
func (s *ReleaseService) TriggerSync(trigger string, force bool) bool {
	select {
	case s.sem <- struct{}{}:
	default:
		return false
	}
	ctx := s.ctx
	if ctx == nil {
		ctx = context.Background()
	}
	go func() {
		defer func() { <-s.sem }()
		if err := s.syncLatest(ctx, trigger, force); err != nil && !errors.Is(err, context.Canceled) {
			log.Printf("[release] 后台同步失败（%s）: %v", trigger, err)
		}
	}()
	return true
}

// SyncNow 同步执行一次对账（供启动对账与定时轮询调用）。
func (s *ReleaseService) SyncNow(ctx context.Context, trigger string, force bool) error {
	select {
	case s.sem <- struct{}{}:
	case <-ctx.Done():
		return ctx.Err()
	}
	defer func() { <-s.sem }()
	return s.syncLatest(ctx, trigger, force)
}

// syncLatest 带 ETag 对账 GitHub releases/latest；304 时仅更新检查状态并补偿未完成的附件。
func (s *ReleaseService) syncLatest(ctx context.Context, trigger string, force bool) error {
	st, err := s.store.GetSyncState(ctx)
	if err != nil {
		return err
	}
	etag := st.ETag
	if force || !s.hasCurrentRelease(ctx, st.CurrentTag) {
		etag = ""
	}

	notModified, newETag, incoming, fetchErr := s.fetchLatestFromGitHub(ctx, etag)
	now := s.now()

	s.mu.Lock()
	latestSt, stErr := s.store.GetSyncState(ctx)
	if stErr != nil {
		s.mu.Unlock()
		return stErr
	}
	latestSt.LastTrigger = trigger
	latestSt.LastCheckAt = &now

	if fetchErr != nil {
		latestSt.Stale = true
		latestSt.LastError = fetchErr.Error()
		saveErr := s.store.SaveSyncState(ctx, latestSt)
		s.mu.Unlock()
		if doc := s.getCurrentDoc(ctx); doc != nil {
			s.enqueueReleaseAssets(doc, false)
		}
		return errors.Join(fetchErr, saveErr)
	}

	latestSt.Stale = false
	latestSt.LastError = ""
	latestSt.LastSuccessAt = &now
	if newETag != "" {
		latestSt.ETag = newETag
	} else if notModified {
		// 304 保留原 ETag
		latestSt.ETag = st.ETag
	}
	if err := s.store.SaveSyncState(ctx, latestSt); err != nil {
		s.mu.Unlock()
		return err
	}
	s.mu.Unlock()

	if notModified {
		if doc := s.getCurrentDoc(ctx); doc != nil {
			s.enqueueReleaseAssets(doc, false)
		}
		return nil
	}
	if incoming == nil {
		// GitHub 当前 latest 为 draft / prerelease，保持原可用缓存不动
		return nil
	}

	doc, err := s.applyRelease(ctx, incoming, trigger)
	if err != nil {
		return err
	}
	s.cleanupOldVersions(ctx)
	s.enqueueReleaseAssets(doc, force)
	return nil
}

// fetchLatestFromGitHub 返回 (notModified, etag, release, err)。
func (s *ReleaseService) fetchLatestFromGitHub(ctx context.Context, etag string) (bool, string, *model.Release, error) {
	url := s.cfg.GitHubAPIBase + "/repos/" + s.cfg.Repo + "/releases/latest"
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, url, nil)
	if err != nil {
		return false, "", nil, err
	}
	req.Header.Set("Accept", "application/vnd.github+json")
	req.Header.Set("X-GitHub-Api-Version", "2022-11-28")
	req.Header.Set("User-Agent", "BetterHRBUST-Release-Sync")
	if s.cfg.GitHubToken != "" {
		req.Header.Set("Authorization", "Bearer "+s.cfg.GitHubToken)
	}
	if etag != "" {
		req.Header.Set("If-None-Match", etag)
	}

	resp, err := s.apiHTTP.Do(req)
	if err != nil {
		return false, "", nil, errors.New("GitHub API 网络请求失败")
	}
	defer resp.Body.Close()

	if resp.StatusCode == http.StatusNotModified {
		return true, "", nil, nil
	}
	if resp.StatusCode != http.StatusOK {
		return false, "", nil, fmt.Errorf("GitHub API 返回 HTTP %d", resp.StatusCode)
	}

	body, err := io.ReadAll(io.LimitReader(resp.Body, 4<<20))
	if err != nil {
		return false, "", nil, errors.New("读取 GitHub 响应失败")
	}
	var gh githubReleaseJSON
	if err := json.Unmarshal(body, &gh); err != nil {
		return false, "", nil, errors.New("GitHub 响应解析失败")
	}
	return false, strings.TrimSpace(resp.Header.Get("ETag")), s.convertRelease(&gh), nil
}

func (s *ReleaseService) convertRelease(gh *githubReleaseJSON) *model.Release {
	if gh == nil || gh.Draft || gh.Prerelease {
		return nil
	}
	tag := strings.TrimSpace(gh.TagName)
	if tag == "" {
		return nil
	}
	publishedAt := parseGitHubTime(gh.PublishedAt)
	if publishedAt.IsZero() {
		publishedAt = parseGitHubTime(gh.CreatedAt)
	}
	if publishedAt.IsZero() {
		publishedAt = s.now()
	}
	version := extractVersion(tag)
	if version == "" {
		version = extractVersion(gh.Name)
	}
	htmlURL := strings.TrimSpace(gh.HTMLURL)
	if htmlURL == "" {
		htmlURL = s.cfg.GitHubPageBase + "/releases/tag/" + tag
	}
	title := strings.TrimSpace(gh.Name)
	if title == "" {
		title = tag
	}

	assets := make([]model.ReleaseAsset, 0, len(gh.Assets))
	for _, a := range gh.Assets {
		name := safeFilename(a.Name)
		if name == "" {
			continue
		}
		githubURL := strings.TrimSpace(a.BrowserDownloadURL)
		if !isSafeHTTPURL(githubURL) {
			githubURL = ""
		}
		apiURL := strings.TrimSpace(a.URL)
		if !isSafeHTTPURL(apiURL) {
			apiURL = ""
		}
		if githubURL == "" && apiURL == "" {
			continue
		}
		assets = append(assets, model.ReleaseAsset{
			Name:        name,
			Size:        a.Size,
			Digest:      strings.TrimSpace(a.Digest),
			GitHubURL:   githubURL,
			APIURL:      apiURL,
			ContentType: strings.TrimSpace(a.ContentType),
			Status:      model.ReleaseAssetPending,
		})
	}
	return &model.Release{
		ID:          tag,
		TagName:     tag,
		Version:     version,
		Name:        title,
		Notes:       gh.Body,
		HTMLURL:     htmlURL,
		PublishedAt: publishedAt,
		Assets:      assets,
	}
}

// applyRelease 合并并写入 Release；已 ready 且 digest/size 未变的附件保持 ready 不重传，
// digest 变化的附件单独重置为 pending。仅当该版本不比当前版本旧时切换 CurrentTag（防止旧版 edited 回切）。
func (s *ReleaseService) applyRelease(ctx context.Context, incoming *model.Release, trigger string) (*model.Release, error) {
	s.mu.Lock()
	defer s.mu.Unlock()

	now := s.now()
	st, err := s.store.GetSyncState(ctx)
	if err != nil {
		return nil, err
	}

	existing, _ := s.store.GetRelease(ctx, incoming.ID)
	existingByName := map[string]model.ReleaseAsset{}
	if existing != nil {
		for _, a := range existing.Assets {
			existingByName[a.Name] = a
		}
	}

	merged := *incoming
	merged.Assets = make([]model.ReleaseAsset, 0, len(incoming.Assets))
	for _, a := range incoming.Assets {
		cosKey := s.cfg.COSPrefix + safeKeySegment(incoming.TagName) + "/" + safeFilename(a.Name)
		if old, ok := existingByName[a.Name]; ok {
			if old.Digest == a.Digest && old.Size == a.Size {
				a.Attempts = old.Attempts
				a.NextRetryAt = old.NextRetryAt
				if old.Status == model.ReleaseAssetReady && old.COSKey == cosKey {
					a.Status = model.ReleaseAssetReady
					a.COSKey = old.COSKey
					a.SHA256 = old.SHA256
					a.UpdatedAt = old.UpdatedAt
					merged.Assets = append(merged.Assets, a)
					continue
				}
				if old.Status == model.ReleaseAssetFailed {
					a.Status = model.ReleaseAssetFailed
					a.LastError = old.LastError
				}
			}
		}
		a.COSKey = cosKey
		if a.Status == "" {
			a.Status = model.ReleaseAssetPending
		}
		a.UpdatedAt = now
		merged.Assets = append(merged.Assets, a)
	}
	if existing != nil {
		merged.CreatedAt = existing.CreatedAt
	}
	if merged.CreatedAt.IsZero() {
		merged.CreatedAt = now
	}
	merged.UpdatedAt = now

	if err := s.store.UpsertRelease(ctx, &merged); err != nil {
		return nil, err
	}

	switchCurrent := st.CurrentTag == "" || st.CurrentTag == merged.TagName
	if !switchCurrent {
		if curDoc, curErr := s.store.GetRelease(ctx, st.CurrentTag); curErr == nil && curDoc != nil {
			switchCurrent = !merged.PublishedAt.Before(curDoc.PublishedAt)
		} else {
			switchCurrent = true
		}
	}
	if switchCurrent {
		st.CurrentTag = merged.TagName
	}
	st.LastTrigger = trigger
	st.LastCheckAt = &now
	st.LastSuccessAt = &now
	st.Stale = false
	st.LastError = ""
	if err := s.store.SaveSyncState(ctx, st); err != nil {
		return nil, err
	}
	return &merged, nil
}

func (s *ReleaseService) deleteAndRollback(ctx context.Context, tag string) error {
	s.mu.Lock()
	defer s.mu.Unlock()

	st, err := s.store.GetSyncState(ctx)
	if err != nil {
		return err
	}
	doc, _ := s.store.GetRelease(ctx, tag)
	if doc != nil && s.cos != nil {
		for _, a := range doc.Assets {
			if a.COSKey != "" {
				if delErr := s.cos.Delete(ctx, a.COSKey); delErr != nil {
					log.Printf("[release] 清理已删除版本的 COS 对象失败 (%s): %v", a.COSKey, delErr)
				}
			}
		}
	}
	if err := s.store.DeleteRelease(ctx, tag); err != nil {
		return err
	}
	if st.CurrentTag == tag {
		st.CurrentTag = ""
		if list, listErr := s.store.ListReleasesByPublishedDesc(ctx, 5); listErr == nil {
			for _, candidate := range list {
				if candidate.TagName != tag {
					st.CurrentTag = candidate.TagName
					break
				}
			}
		}
	}
	st.LastTrigger = TriggerWebhook
	return s.store.SaveSyncState(ctx, st)
}

func (s *ReleaseService) cleanupOldVersions(ctx context.Context) {
	if s.store == nil {
		return
	}
	s.mu.Lock()
	defer s.mu.Unlock()

	st, err := s.store.GetSyncState(ctx)
	if err != nil {
		return
	}
	keep := s.cfg.KeepVersions
	if keep < 1 {
		keep = 2
	}
	list, err := s.store.ListReleasesByPublishedDesc(ctx, int64(keep+20))
	if err != nil {
		return
	}
	retained := 0
	for _, doc := range list {
		isCurrent := doc.TagName == st.CurrentTag
		if isCurrent || retained < keep {
			retained++
			continue
		}
		if s.cos != nil {
			for _, a := range doc.Assets {
				if a.COSKey != "" {
					if delErr := s.cos.Delete(ctx, a.COSKey); delErr != nil {
						log.Printf("[release] 清理旧版本 COS 附件失败 (%s): %v", a.COSKey, delErr)
					}
				}
			}
		}
		if delErr := s.store.DeleteRelease(ctx, doc.TagName); delErr != nil {
			log.Printf("[release] 删除过期版本记录失败 (%s): %v", doc.TagName, delErr)
		}
	}
}

func (s *ReleaseService) enqueueReleaseAssets(doc *model.Release, force bool) {
	if doc == nil || s.cos == nil {
		return
	}
	now := s.now()
	for _, a := range doc.Assets {
		if a.Status == model.ReleaseAssetReady {
			continue
		}
		if !force && a.NextRetryAt != nil && a.NextRetryAt.After(now) {
			continue
		}
		s.enqueueAsset(assetTask{Tag: doc.TagName, Name: a.Name, Force: force})
	}
}

func (s *ReleaseService) enqueueAsset(t assetTask) {
	if s.cos == nil {
		return
	}
	key := assetKey(t.Tag, t.Name)
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.inflight[key] || s.queued[key] {
		return
	}
	select {
	case s.queue <- t:
		s.queued[key] = true
	default:
		// 队列满时由下一轮轮询 / 补偿任务兜底
	}
}

func (s *ReleaseService) pollLoop() {
	defer s.wg.Done()
	ctx := s.ctx
	// 服务启动先对账一次，不阻塞 HTTP 监听
	if err := s.SyncNow(ctx, TriggerStartup, false); err != nil && !errors.Is(err, context.Canceled) {
		log.Printf("[release] 启动首次对账未成功（将继续使用缓存并稍后重试）: %v", err)
	}

	ticker := time.NewTicker(s.cfg.PollInterval)
	defer ticker.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			if err := s.SyncNow(ctx, TriggerPoll, false); err != nil && !errors.Is(err, context.Canceled) {
				log.Printf("[release] 定时轮询未成功: %v", err)
			}
		}
	}
}

func (s *ReleaseService) retrySweepLoop() {
	defer s.wg.Done()
	ticker := time.NewTicker(30 * time.Second)
	defer ticker.Stop()
	for {
		select {
		case <-s.ctx.Done():
			return
		case <-ticker.C:
			if doc := s.getCurrentDoc(s.ctx); doc != nil {
				s.enqueueReleaseAssets(doc, false)
			}
		}
	}
}

func (s *ReleaseService) workerLoop() {
	defer s.wg.Done()
	for {
		select {
		case <-s.ctx.Done():
			return
		case t := <-s.queue:
			s.processAsset(t)
		}
	}
}

func (s *ReleaseService) processAsset(t assetTask) {
	key := assetKey(t.Tag, t.Name)

	s.mu.Lock()
	delete(s.queued, key)
	if s.ctx.Err() != nil {
		s.mu.Unlock()
		return
	}
	s.inflight[key] = true
	s.mu.Unlock()
	defer func() {
		s.mu.Lock()
		delete(s.inflight, key)
		s.mu.Unlock()
	}()

	if s.cos == nil {
		return
	}
	ctx, cancel := context.WithTimeout(s.ctx, 20*time.Minute)
	defer cancel()

	doc, err := s.store.GetRelease(ctx, t.Tag)
	if err != nil || doc == nil {
		return
	}
	asset := findAsset(doc, t.Name)
	if asset == nil || asset.Status == model.ReleaseAssetReady {
		return
	}
	if !t.Force && asset.NextRetryAt != nil && asset.NextRetryAt.After(s.now()) {
		return
	}
	expectedDigest := asset.Digest
	expectedSize := asset.Size
	cosKey := asset.COSKey
	if cosKey == "" {
		cosKey = s.cfg.COSPrefix + safeKeySegment(doc.TagName) + "/" + safeFilename(asset.Name)
	}

	tmpDir, err := os.MkdirTemp("", "betterhrbust-release-*")
	if err != nil {
		s.markAssetFailed(ctx, t.Tag, t.Name, expectedDigest, errors.New("创建临时目录失败"))
		return
	}
	defer os.RemoveAll(tmpDir)
	tmpFile, err := os.Create(filepath.Join(tmpDir, "asset.bin"))
	if err != nil {
		s.markAssetFailed(ctx, t.Tag, t.Name, expectedDigest, errors.New("创建临时文件失败"))
		return
	}
	defer tmpFile.Close()

	downloadURL := asset.GitHubURL
	if downloadURL == "" {
		downloadURL = asset.APIURL
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, downloadURL, nil)
	if err != nil {
		s.markAssetFailed(ctx, t.Tag, t.Name, expectedDigest, errors.New("下载地址无效"))
		return
	}
	req.Header.Set("User-Agent", "BetterHRBUST-Release-Sync")
	if asset.APIURL != "" && downloadURL == asset.APIURL && s.cfg.GitHubToken != "" {
		req.Header.Set("Authorization", "Bearer "+s.cfg.GitHubToken)
	}

	resp, err := s.dlHTTP.Do(req)
	if err != nil {
		s.markAssetFailed(ctx, t.Tag, t.Name, expectedDigest, errors.New("从 GitHub 下载附件失败（网络错误）"))
		return
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		s.markAssetFailed(ctx, t.Tag, t.Name, expectedDigest, fmt.Errorf("从 GitHub 下载附件失败（HTTP %d）", resp.StatusCode))
		return
	}

	hasher := sha256.New()
	written, err := io.Copy(io.MultiWriter(tmpFile, hasher), io.LimitReader(resp.Body, maxAssetDownloadBytes))
	if err != nil {
		s.markAssetFailed(ctx, t.Tag, t.Name, expectedDigest, errors.New("下载附件中断，临时文件已清理"))
		return
	}
	if expectedSize > 0 && written != expectedSize {
		s.markAssetFailed(ctx, t.Tag, t.Name, expectedDigest, fmt.Errorf("附件大小不一致（期望 %d，实际 %d）", expectedSize, written))
		return
	}
	shaHex := hex.EncodeToString(hasher.Sum(nil))
	if expectedSHA := strings.ToLower(strings.TrimPrefix(strings.TrimSpace(expectedDigest), "sha256:")); expectedSHA != "" && expectedSHA != shaHex {
		s.markAssetFailed(ctx, t.Tag, t.Name, expectedDigest, errors.New("附件 SHA-256 校验不一致，已丢弃"))
		return
	}

	// 上传前再次确认期间没有发生 digest 变化，避免把旧内容覆盖到新版本键上
	freshDoc, freshErr := s.store.GetRelease(ctx, t.Tag)
	if freshErr != nil || freshDoc == nil {
		return
	}
	if freshAsset := findAsset(freshDoc, t.Name); freshAsset == nil || freshAsset.Digest != expectedDigest || freshAsset.Size != expectedSize {
		s.enqueueAsset(assetTask{Tag: t.Tag, Name: t.Name})
		return
	}

	if _, err := tmpFile.Seek(0, io.SeekStart); err != nil {
		s.markAssetFailed(ctx, t.Tag, t.Name, expectedDigest, errors.New("读取临时文件失败"))
		return
	}
	if err := s.cos.PutFile(ctx, cosKey, tmpFile, written, shaHex, asset.ContentType); err != nil {
		s.markAssetFailed(ctx, t.Tag, t.Name, expectedDigest, errors.New("上传腾讯云 COS 失败"))
		return
	}
	headSize, metaSHA, err := s.cos.HeadSize(ctx, cosKey)
	if err != nil || headSize != written || (metaSHA != "" && !strings.EqualFold(metaSHA, shaHex)) {
		_ = s.cos.Delete(ctx, cosKey) // 核对不通过时移除残缺对象，绝不对外暴露
		s.markAssetFailed(ctx, t.Tag, t.Name, expectedDigest, errors.New("COS HEAD 核对未通过"))
		return
	}

	// 落库标记 ready 前最后核对一次指纹；一致才允许对外切换 COS 直链
	s.mu.Lock()
	finalDoc, getErr := s.store.GetRelease(ctx, t.Tag)
	updated := false
	if getErr == nil && finalDoc != nil {
		for i := range finalDoc.Assets {
			a := &finalDoc.Assets[i]
			if a.Name != t.Name {
				continue
			}
			if a.Digest != expectedDigest || a.Size != expectedSize {
				break // 期间附件已换代，不能标记为 ready
			}
			a.Status = model.ReleaseAssetReady
			a.SHA256 = shaHex
			a.COSKey = cosKey
			a.LastError = ""
			a.NextRetryAt = nil
			a.UpdatedAt = s.now()
			finalDoc.UpdatedAt = s.now()
			_ = s.store.UpsertRelease(ctx, finalDoc)
			updated = true
			break
		}
	}
	s.mu.Unlock()
	if !updated {
		s.enqueueAsset(assetTask{Tag: t.Tag, Name: t.Name, Force: true})
	}
}

const maxAssetDownloadBytes = 4 << 30 // 单附件保护上限 4GB

func (s *ReleaseService) markAssetFailed(ctx context.Context, tag, name, expectedDigest string, cause error) {
	s.mu.Lock()
	defer s.mu.Unlock()

	doc, err := s.store.GetRelease(ctx, tag)
	if err != nil || doc == nil {
		return
	}
	now := s.now()
	for i := range doc.Assets {
		a := &doc.Assets[i]
		if a.Name != name {
			continue
		}
		if a.Status == model.ReleaseAssetReady && a.Digest == expectedDigest {
			return // 期间已被其他流程标记完成，不覆盖 ready
		}
		if a.Digest != expectedDigest {
			return // 附件已换代，交由新任务处理
		}
		a.Attempts++
		a.Status = model.ReleaseAssetFailed
		a.LastError = cause.Error()
		next := now.Add(backoffDelay(a.Attempts))
		a.NextRetryAt = &next
		a.UpdatedAt = now
		break
	}
	_ = s.store.UpsertRelease(ctx, doc)
}

func backoffDelay(attempts int) time.Duration {
	if attempts < 1 {
		attempts = 1
	}
	d := time.Minute
	for i := 1; i < attempts && d < 30*time.Minute; i++ {
		d *= 2
	}
	if d > 30*time.Minute {
		return 30 * time.Minute
	}
	return d
}

func (s *ReleaseService) currentTag(ctx context.Context) string {
	st, err := s.store.GetSyncState(ctx)
	if err != nil {
		return ""
	}
	return st.CurrentTag
}

func (s *ReleaseService) hasCurrentRelease(ctx context.Context, tag string) bool {
	if tag == "" {
		return false
	}
	doc, err := s.store.GetRelease(ctx, tag)
	return err == nil && doc != nil
}

func (s *ReleaseService) getCurrentDoc(ctx context.Context) *model.Release {
	st, err := s.store.GetSyncState(ctx)
	if err != nil {
		return nil
	}
	if st.CurrentTag != "" {
		if doc, getErr := s.store.GetRelease(ctx, st.CurrentTag); getErr == nil && doc != nil {
			return doc
		}
	}
	if list, listErr := s.store.ListReleasesByPublishedDesc(ctx, 1); listErr == nil && len(list) > 0 {
		return &list[0]
	}
	return nil
}

// PublicAsset 是对外公开的附件信息（不含任何内部地址或密钥）。
type PublicAsset struct {
	Name        string `json:"name"`
	Size        int64  `json:"size"`
	Digest      string `json:"digest"`
	DownloadURL string `json:"downloadUrl"`
	GitHubURL   string `json:"githubUrl"`
	COSURL      string `json:"cosUrl,omitempty"`
	Mirrored    bool   `json:"mirrored"`
}

// PublicRelease 是对外公开的版本信息。
type PublicRelease struct {
	TagName     string        `json:"tagName"`
	Version     string        `json:"version"`
	Name        string        `json:"name"`
	Notes       string        `json:"notes"`
	ReleaseURL  string        `json:"releaseUrl"`
	PublishedAt string        `json:"publishedAt"`
	Stale       bool          `json:"stale"`
	UpdatedAt   string        `json:"updatedAt"`
	Assets      []PublicAsset `json:"assets"`
}

// PublicLatest 返回当前缓存的最新可用版本；COS 未就绪的附件自动回退 GitHub 直链。
func (s *ReleaseService) PublicLatest(ctx context.Context) (*PublicRelease, error) {
	doc := s.getCurrentDoc(ctx)
	if doc == nil {
		return nil, ErrNoRelease
	}
	st, _ := s.store.GetSyncState(ctx)
	out := &PublicRelease{
		TagName:     doc.TagName,
		Version:     doc.Version,
		Name:        doc.Name,
		Notes:       doc.Notes,
		ReleaseURL:  doc.HTMLURL,
		PublishedAt: doc.PublishedAt.UTC().Format(time.RFC3339),
		Stale:       st != nil && st.Stale,
		UpdatedAt:   doc.UpdatedAt.UTC().Format(time.RFC3339),
		Assets:      make([]PublicAsset, 0, len(doc.Assets)),
	}
	for _, a := range doc.Assets {
		item := PublicAsset{
			Name:        a.Name,
			Size:        a.Size,
			Digest:      a.Digest,
			GitHubURL:   a.GitHubURL,
			DownloadURL: a.GitHubURL,
		}
		if item.GitHubURL == "" {
			item.GitHubURL = a.APIURL
			item.DownloadURL = a.APIURL
		}
		if a.Status == model.ReleaseAssetReady && a.COSKey != "" && s.cos != nil {
			item.COSURL = s.cos.PublicURL(a.COSKey)
			item.DownloadURL = item.COSURL
			item.Mirrored = true
		}
		out.Assets = append(out.Assets, item)
	}
	return out, nil
}

// AdminAsset 是 admin 后台查看的附件转存状态。
type AdminAsset struct {
	Name        string `json:"name"`
	Size        int64  `json:"size"`
	Digest      string `json:"digest"`
	SHA256      string `json:"sha256,omitempty"`
	Status      string `json:"status"`
	Mirrored    bool   `json:"mirrored"`
	DownloadURL string `json:"downloadUrl"`
	GitHubURL   string `json:"githubUrl"`
	COSURL      string `json:"cosUrl,omitempty"`
	Attempts    int    `json:"attempts"`
	LastError   string `json:"lastError"`
	NextRetryAt string `json:"nextRetryAt,omitempty"`
	UpdatedAt   string `json:"updatedAt"`
}

// AdminStatus 汇总 admin 后台所需的同步状态，绝不包含 COS 密钥或 webhook secret。
type AdminStatus struct {
	Current             *PublicRelease `json:"current"`
	CurrentAssets       []AdminAsset   `json:"currentAssets"`
	RetainedTags        []string       `json:"retainedTags"`
	LastTrigger         string         `json:"lastTrigger"`
	LastCheckAt         string         `json:"lastCheckAt"`
	LastSuccessAt       string         `json:"lastSuccessAt"`
	LastError           string         `json:"lastError"`
	Stale               bool           `json:"stale"`
	Syncing             bool           `json:"syncing"`
	COSConfigured       bool           `json:"cosConfigured"`
	WebhookConfigured   bool           `json:"webhookConfigured"`
	PollIntervalMinutes int            `json:"pollIntervalMinutes"`
	KeepVersions        int            `json:"keepVersions"`
}

// Status 返回 admin 状态视图。
func (s *ReleaseService) Status(ctx context.Context) *AdminStatus {
	st, _ := s.store.GetSyncState(ctx)
	doc := s.getCurrentDoc(ctx)
	out := &AdminStatus{
		CurrentAssets:       []AdminAsset{},
		RetainedTags:        []string{},
		LastTrigger:         "",
		LastError:           "",
		COSConfigured:       s.cos != nil,
		WebhookConfigured:   s.WebhookConfigured(),
		PollIntervalMinutes: int(s.cfg.PollInterval / time.Minute),
		KeepVersions:        s.cfg.KeepVersions,
	}
	if st != nil {
		out.LastTrigger = st.LastTrigger
		out.LastError = st.LastError
		out.Stale = st.Stale
		if st.LastCheckAt != nil {
			out.LastCheckAt = st.LastCheckAt.UTC().Format(time.RFC3339)
		}
		if st.LastSuccessAt != nil {
			out.LastSuccessAt = st.LastSuccessAt.UTC().Format(time.RFC3339)
		}
	}

	s.mu.Lock()
	out.Syncing = len(s.inflight) > 0 || len(s.queued) > 0 || len(s.sem) > 0
	inflightCopy := make(map[string]bool, len(s.inflight))
	for k, v := range s.inflight {
		inflightCopy[k] = v
	}
	s.mu.Unlock()

	if doc != nil {
		pub, _ := s.PublicLatest(ctx)
		out.Current = pub
		for _, a := range doc.Assets {
			item := AdminAsset{
				Name:        a.Name,
				Size:        a.Size,
				Digest:      a.Digest,
				SHA256:      a.SHA256,
				Status:      a.Status,
				Attempts:    a.Attempts,
				LastError:   a.LastError,
				GitHubURL:   a.GitHubURL,
				DownloadURL: a.GitHubURL,
				UpdatedAt:   a.UpdatedAt.UTC().Format(time.RFC3339),
			}
			if a.NextRetryAt != nil {
				item.NextRetryAt = a.NextRetryAt.UTC().Format(time.RFC3339)
			}
			if inflightCopy[assetKey(doc.TagName, a.Name)] {
				item.Status = model.ReleaseAssetTransferring
			}
			if a.Status == model.ReleaseAssetReady && a.COSKey != "" && s.cos != nil {
				item.COSURL = s.cos.PublicURL(a.COSKey)
				item.DownloadURL = item.COSURL
				item.Mirrored = true
			}
			if item.Status == "" {
				item.Status = model.ReleaseAssetPending
			}
			out.CurrentAssets = append(out.CurrentAssets, item)
		}
	}
	if list, err := s.store.ListReleasesByPublishedDesc(ctx, 20); err == nil {
		for _, item := range list {
			out.RetainedTags = append(out.RetainedTags, item.TagName)
		}
	}
	return out
}

var versionRe = regexp.MustCompile(`\d+(?:\.\d+)*`)

func extractVersion(raw string) string {
	return versionRe.FindString(raw)
}

func parseGitHubTime(raw string) time.Time {
	raw = strings.TrimSpace(raw)
	if raw == "" {
		return time.Time{}
	}
	if t, err := time.Parse(time.RFC3339, raw); err == nil {
		return t.UTC()
	}
	return time.Time{}
}

func assetKey(tag, name string) string {
	return tag + "\x00" + name
}

func findAsset(doc *model.Release, name string) *model.ReleaseAsset {
	for i := range doc.Assets {
		if doc.Assets[i].Name == name {
			return &doc.Assets[i]
		}
	}
	return nil
}

// safeKeySegment 清洗用于 COS 对象键路径段的字符串，杜绝目录穿越与分隔符注入。
func safeKeySegment(raw string) string {
	raw = strings.TrimSpace(raw)
	var b strings.Builder
	for _, r := range raw {
		if (r >= 'a' && r <= 'z') || (r >= 'A' && r <= 'Z') || (r >= '0' && r <= '9') || r == '.' || r == '-' || r == '_' {
			b.WriteRune(r)
		} else {
			b.WriteByte('_')
		}
	}
	out := b.String()
	for strings.Contains(out, "..") {
		out = strings.ReplaceAll(out, "..", ".")
	}
	out = strings.Trim(out, ".")
	if out == "" {
		return "release"
	}
	if len(out) > 128 {
		out = out[:128]
	}
	return out
}

func safeFilename(name string) string {
	name = strings.ReplaceAll(name, "\\", "/")
	name = path.Base(strings.TrimSpace(name))
	name = strings.Map(func(r rune) rune {
		if r == 0 || r < 32 || r == '/' {
			return -1
		}
		return r
	}, name)
	if name == "" || name == "." || name == ".." {
		return ""
	}
	if len(name) > 200 {
		name = name[:200]
	}
	return name
}

func isSafeHTTPURL(raw string) bool {
	return strings.HasPrefix(raw, "https://") || strings.HasPrefix(raw, "http://")
}
