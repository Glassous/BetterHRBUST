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
	"net/url"
	"os"
	"path"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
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
	ErrAssetNotFound        = errors.New("未找到对应附件")
)

// ReleaseStore 抽象版本元数据、同步游标与持久下载统计的持久化，生产为 MongoDB，测试为内存实现。
type ReleaseStore interface {
	UpsertRelease(ctx context.Context, doc *model.Release) error
	GetRelease(ctx context.Context, tag string) (*model.Release, error)
	ListReleasesByPublishedDesc(ctx context.Context, limit int64) ([]model.Release, error)
	DeleteRelease(ctx context.Context, tag string) error
	GetSyncState(ctx context.Context) (*model.ReleaseSyncState, error)
	SaveSyncState(ctx context.Context, doc *model.ReleaseSyncState) error
	IncrementDownload(ctx context.Context, tag, assetName, platform string, now time.Time) error
	ListDownloadStats(ctx context.Context) ([]model.ReleaseDownloadStat, error)
}

// ReleaseServiceConfig 版本同步与 COS 转存运行参数。
type ReleaseServiceConfig struct {
	Repo            string
	GitHubToken     string
	WebhookSecret   string
	PollInterval    time.Duration
	KeepVersions    int
	COSPrefix       string
	DownloadWorkers int              // 默认 4
	UploadWorkers   int              // 默认 2
	DownloadBaseURL string           // 可选，非空时 PublicAsset.DownloadURL 走 /api/release/download/<tag>/<name> 统计并 302 跳转
	COSCircuit      COSCircuitConfig // 可选：小包/大包分级预估下行流量熔断配置
	GitHubAPIBase   string           // 默认 https://api.github.com，测试可指向 httptest.Server
	GitHubPageBase  string           // 默认 https://github.com/<repo>
}

const (
	defaultDownloadWorkers  = 4
	defaultUploadWorkers    = 2
	maxLocalUploadRetries   = 3
	maxCachedFileAttempts   = 5
	minDownloadTimeout      = 2 * time.Minute
	maxDownloadTimeout      = 15 * time.Minute
	maxUploadAttemptTimeout = 15 * time.Minute
	headCheckTimeout        = 30 * time.Second
)

type cachedAssetFile struct {
	tmpDir     string
	path       string
	size       int64
	sha256Hex  string
	digest     string
	downloadMs int64
}

// ReleaseService 实现「GitHub Release 中转 + 附件转存 COS」。
//
// 设计要点：
//   - 元数据同步与附件传输解耦：webhook 到达即写库更新版本信息，附件由「下载池 + 上传池」
//     按优先级（P0..P3，小文件优先）流水线并发转存，每完成一个附件即可单独切换为 COS 直链；
//   - 转存幂等键为 tag + 文件名 + digest + size：已 ready 且指纹未变的附件直接复用，不重复上传；
//   - 下载到临时文件校验大小与 SHA-256；上传 COS 失败时保留临时文件（含分片 checkpoint）做局部重试，
//     避免因跨境瞬断反复重下 GitHub；HEAD 核对通过才标记 ready；
//   - DB 只持久化 pending / ready / failed，transferring 与细分 phase 由内存态派生，重启不会留下卡死状态。
type ReleaseService struct {
	cfg        ReleaseServiceConfig
	store      ReleaseStore
	cos        ReleaseCOS
	cosBreaker *COSCircuitBreaker
	apiHTTP    *http.Client
	dlHTTP     *http.Client

	sem chan struct{} // 容量 1，串行化元数据对账任务

	mu          sync.Mutex // 串行化 store 内的读-改-写以及队列 / inflight / phase / 缓存访问
	dlInflight  map[string]bool
	ulInflight  map[string]bool
	phases      map[string]string
	cachedFiles map[string]cachedAssetFile
	dlQueue     *priorityTaskQueue
	ulQueue     *priorityTaskQueue
	startOnce   sync.Once
	ctx         context.Context
	cancel      context.CancelFunc
	wg          sync.WaitGroup
	now         func() time.Time
	// uploadRetrySleep 供单元测试覆写局部重试等待，避免测试 sleep。
	uploadRetrySleep func(ctx context.Context, d time.Duration) error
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
	if cfg.DownloadWorkers < 1 || cfg.DownloadWorkers > 8 {
		cfg.DownloadWorkers = defaultDownloadWorkers
	}
	if cfg.UploadWorkers < 1 || cfg.UploadWorkers > 6 {
		cfg.UploadWorkers = defaultUploadWorkers
	}
	if cfg.GitHubAPIBase == "" {
		cfg.GitHubAPIBase = "https://api.github.com"
	}
	cfg.GitHubAPIBase = strings.TrimRight(cfg.GitHubAPIBase, "/")
	if cfg.GitHubPageBase == "" {
		cfg.GitHubPageBase = "https://github.com/" + cfg.Repo
	}
	cfg.GitHubPageBase = strings.TrimRight(cfg.GitHubPageBase, "/")

	return &ReleaseService{
		cfg:         cfg,
		store:       store,
		cos:         cosClient,
		cosBreaker:  NewCOSCircuitBreaker(cfg.COSCircuit),
		apiHTTP:     &http.Client{Timeout: 20 * time.Second},
		dlHTTP:      &http.Client{Timeout: 0},
		sem:         make(chan struct{}, 1),
		dlInflight:  make(map[string]bool),
		ulInflight:  make(map[string]bool),
		phases:      make(map[string]string),
		cachedFiles: make(map[string]cachedAssetFile),
		dlQueue:     newPriorityTaskQueue(1024),
		ulQueue:     newPriorityTaskQueue(1024),
		now:         func() time.Time { return time.Now().UTC() },
		uploadRetrySleep: func(ctx context.Context, d time.Duration) error {
			timer := time.NewTimer(d)
			defer timer.Stop()
			select {
			case <-ctx.Done():
				return ctx.Err()
			case <-timer.C:
				return nil
			}
		},
	}
}

// Start 启动下载池、上传池、启动即对账、定时轮询与失败退避补偿。
func (s *ReleaseService) Start(parent context.Context) {
	s.startOnce.Do(func() {
		s.ctx, s.cancel = context.WithCancel(parent)
		for i := 0; i < s.cfg.DownloadWorkers; i++ {
			s.wg.Add(1)
			go s.downloadWorkerLoop()
		}
		for i := 0; i < s.cfg.UploadWorkers; i++ {
			s.wg.Add(1)
			go s.uploadWorkerLoop()
		}
		s.wg.Add(1)
		go s.retrySweepLoop()
		s.wg.Add(1)
		go s.pollLoop()
	})
}

// Close 停止后台任务并等待退出，同时清理残留的本地缓存临时目录。
func (s *ReleaseService) Close() {
	if s.cancel != nil {
		s.cancel()
		s.wg.Wait()
	}
	s.mu.Lock()
	dirs := make([]string, 0, len(s.cachedFiles))
	for k, f := range s.cachedFiles {
		dirs = append(dirs, f.tmpDir)
		delete(s.cachedFiles, k)
	}
	s.mu.Unlock()
	for _, d := range dirs {
		if d != "" {
			_ = os.RemoveAll(d)
		}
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

// shouldMirrorAssetToCOS 判定附件是否允许转存/分发到腾讯云 COS。
// desktop-all 整合超大包固定不走 COS，仅走 GitHub Release。
func shouldMirrorAssetToCOS(name string) bool {
	return ClassifyAssetPlatform(name) != model.PlatformBundle
}

func (s *ReleaseService) enqueueReleaseAssets(doc *model.Release, force bool) {
	if doc == nil || s.cos == nil {
		return
	}
	now := s.now()
	for _, a := range doc.Assets {
		if !shouldMirrorAssetToCOS(a.Name) {
			continue
		}
		if a.Status == model.ReleaseAssetReady {
			continue
		}
		if !force && a.NextRetryAt != nil && a.NextRetryAt.After(now) {
			continue
		}
		s.enqueueAsset(assetTask{
			Tag:      doc.TagName,
			Name:     a.Name,
			Size:     a.Size,
			Priority: assetPriority(a.Name),
			Force:    force,
		})
	}
}

func (s *ReleaseService) enqueueAsset(t assetTask) {
	if s.cos == nil || !shouldMirrorAssetToCOS(t.Name) {
		return
	}
	key := assetKey(t.Tag, t.Name)
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.dlInflight[key] || s.ulInflight[key] || s.dlQueue.contains(key) || s.ulQueue.contains(key) {
		return
	}
	// 已有通过校验的本地缓存文件时直接进上传队列，跳过重复下载 GitHub。
	if _, hasCache := s.cachedFiles[key]; hasCache {
		if s.ulQueue.push(t) {
			s.phases[key] = model.ReleasePhaseQueued
		}
		return
	}
	if s.dlQueue.push(t) {
		s.phases[key] = model.ReleasePhaseQueued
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

func (s *ReleaseService) downloadWorkerLoop() {
	defer s.wg.Done()
	for {
		s.mu.Lock()
		t, ok := s.dlQueue.pop()
		s.mu.Unlock()
		if ok {
			s.processDownload(t)
			continue
		}
		select {
		case <-s.ctx.Done():
			return
		case <-s.dlQueue.notify:
		}
	}
}

func (s *ReleaseService) uploadWorkerLoop() {
	defer s.wg.Done()
	for {
		s.mu.Lock()
		t, ok := s.ulQueue.pop()
		s.mu.Unlock()
		if ok {
			s.processUpload(t)
			continue
		}
		select {
		case <-s.ctx.Done():
			return
		case <-s.ulQueue.notify:
		}
	}
}

func (s *ReleaseService) setPhase(key, phase string) {
	s.mu.Lock()
	if phase == "" {
		delete(s.phases, key)
	} else {
		s.phases[key] = phase
	}
	s.mu.Unlock()
}

func (s *ReleaseService) dropCachedFile(key string) {
	s.mu.Lock()
	cf, ok := s.cachedFiles[key]
	if ok {
		delete(s.cachedFiles, key)
	}
	s.mu.Unlock()
	if ok && cf.tmpDir != "" {
		_ = os.RemoveAll(cf.tmpDir)
	}
}

func (s *ReleaseService) processDownload(t assetTask) {
	key := assetKey(t.Tag, t.Name)

	s.mu.Lock()
	if s.ctx.Err() != nil {
		delete(s.phases, key)
		s.mu.Unlock()
		return
	}
	s.dlInflight[key] = true
	s.phases[key] = model.ReleasePhaseDownloading
	s.mu.Unlock()
	defer func() {
		s.mu.Lock()
		delete(s.dlInflight, key)
		if !s.ulQueue.contains(key) && !s.ulInflight[key] {
			delete(s.phases, key)
		}
		s.mu.Unlock()
	}()

	if s.cos == nil {
		return
	}

	doc, err := s.store.GetRelease(s.ctx, t.Tag)
	if err != nil || doc == nil {
		return
	}
	asset := findAsset(doc, t.Name)
	if asset == nil || asset.Status == model.ReleaseAssetReady {
		s.dropCachedFile(key)
		return
	}
	if !t.Force && asset.NextRetryAt != nil && asset.NextRetryAt.After(s.now()) {
		return
	}
	expectedDigest := asset.Digest
	expectedSize := asset.Size

	// 复用已校验且指纹未变的本地临时文件
	s.mu.Lock()
	existingCache, hasCache := s.cachedFiles[key]
	s.mu.Unlock()
	if hasCache {
		if existingCache.digest == expectedDigest && (expectedSize <= 0 || existingCache.size == expectedSize) {
			if _, statErr := os.Stat(existingCache.path); statErr == nil {
				s.mu.Lock()
				if s.ulQueue.push(t) {
					s.phases[key] = model.ReleasePhaseQueued
				}
				s.mu.Unlock()
				return
			}
		}
		s.dropCachedFile(key)
	}

	dlStart := s.now()
	ctx, cancel := context.WithTimeout(s.ctx, downloadTimeout(expectedSize))
	defer cancel()

	tmpDir, err := os.MkdirTemp("", "betterhrbust-release-*")
	if err != nil {
		s.markAssetFailed(s.ctx, t.Tag, t.Name, expectedDigest, errors.New("创建临时目录失败"), 0, 0, 0)
		return
	}
	cleanupTmp := true
	defer func() {
		if cleanupTmp {
			_ = os.RemoveAll(tmpDir)
		}
	}()

	tmpPath := filepath.Join(tmpDir, "asset.bin")
	tmpFile, err := os.Create(tmpPath)
	if err != nil {
		s.markAssetFailed(s.ctx, t.Tag, t.Name, expectedDigest, errors.New("创建临时文件失败"), 0, 0, 0)
		return
	}

	downloadURL := asset.GitHubURL
	if downloadURL == "" {
		downloadURL = asset.APIURL
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, downloadURL, nil)
	if err != nil {
		_ = tmpFile.Close()
		s.markAssetFailed(s.ctx, t.Tag, t.Name, expectedDigest, errors.New("下载地址无效"), 0, 0, 0)
		return
	}
	req.Header.Set("User-Agent", "BetterHRBUST-Release-Sync")
	if asset.APIURL != "" && downloadURL == asset.APIURL && s.cfg.GitHubToken != "" {
		req.Header.Set("Authorization", "Bearer "+s.cfg.GitHubToken)
	}

	resp, err := s.dlHTTP.Do(req)
	if err != nil {
		_ = tmpFile.Close()
		s.markAssetFailed(s.ctx, t.Tag, t.Name, expectedDigest, classifyDownloadError(err), 0, 0, 0)
		return
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		_ = tmpFile.Close()
		s.markAssetFailed(s.ctx, t.Tag, t.Name, expectedDigest, fmt.Errorf("从 GitHub 下载附件失败（HTTP %d）", resp.StatusCode), 0, 0, 0)
		return
	}

	hasher := sha256.New()
	written, err := io.Copy(io.MultiWriter(tmpFile, hasher), io.LimitReader(resp.Body, maxAssetDownloadBytes))
	closeErr := tmpFile.Close()
	if err != nil || closeErr != nil {
		s.markAssetFailed(s.ctx, t.Tag, t.Name, expectedDigest, errors.New("下载附件中断，临时文件已清理"), 0, 0, 0)
		return
	}

	s.setPhase(key, model.ReleasePhaseVerifying)
	if expectedSize > 0 && written != expectedSize {
		s.markAssetFailed(s.ctx, t.Tag, t.Name, expectedDigest, fmt.Errorf("附件大小不一致（期望 %d，实际 %d）", expectedSize, written), 0, 0, 0)
		return
	}
	shaHex := hex.EncodeToString(hasher.Sum(nil))
	if expectedSHA := strings.ToLower(strings.TrimPrefix(strings.TrimSpace(expectedDigest), "sha256:")); expectedSHA != "" && expectedSHA != shaHex {
		s.markAssetFailed(s.ctx, t.Tag, t.Name, expectedDigest, errors.New("附件 SHA-256 校验不一致，已丢弃"), 0, 0, 0)
		return
	}

	downloadMs := s.now().Sub(dlStart).Milliseconds()
	if downloadMs < 0 {
		downloadMs = 0
	}

	cleanupTmp = false
	s.mu.Lock()
	if prev, ok := s.cachedFiles[key]; ok && prev.tmpDir != "" {
		_ = os.RemoveAll(prev.tmpDir)
	}
	s.cachedFiles[key] = cachedAssetFile{
		tmpDir:     tmpDir,
		path:       tmpPath,
		size:       written,
		sha256Hex:  shaHex,
		digest:     expectedDigest,
		downloadMs: downloadMs,
	}
	t.Size = written
	if s.ulQueue.push(t) {
		s.phases[key] = model.ReleasePhaseQueued
	}
	s.mu.Unlock()
}

func (s *ReleaseService) processUpload(t assetTask) {
	key := assetKey(t.Tag, t.Name)

	s.mu.Lock()
	if s.ctx.Err() != nil {
		delete(s.phases, key)
		s.mu.Unlock()
		return
	}
	cf, hasCache := s.cachedFiles[key]
	if !hasCache {
		delete(s.phases, key)
		s.mu.Unlock()
		return
	}
	s.ulInflight[key] = true
	s.phases[key] = model.ReleasePhaseUploading
	s.mu.Unlock()
	defer func() {
		s.mu.Lock()
		delete(s.ulInflight, key)
		delete(s.phases, key)
		s.mu.Unlock()
	}()

	if s.cos == nil {
		s.dropCachedFile(key)
		return
	}

	doc, err := s.store.GetRelease(s.ctx, t.Tag)
	if err != nil || doc == nil {
		s.dropCachedFile(key)
		return
	}
	asset := findAsset(doc, t.Name)
	if asset == nil || asset.Status == model.ReleaseAssetReady {
		s.dropCachedFile(key)
		return
	}
	// 上传前再次确认期间没有发生 digest/size 变化，避免把旧内容覆盖到新版本键上
	if asset.Digest != cf.digest || (asset.Size > 0 && asset.Size != cf.size) {
		s.dropCachedFile(key)
		s.enqueueAsset(assetTask{
			Tag:      t.Tag,
			Name:     t.Name,
			Size:     asset.Size,
			Priority: assetPriority(asset.Name),
		})
		return
	}

	expectedDigest := asset.Digest
	expectedSize := asset.Size
	cosKey := asset.COSKey
	if cosKey == "" {
		cosKey = s.cfg.COSPrefix + safeKeySegment(doc.TagName) + "/" + safeFilename(asset.Name)
	}

	// 上传阶段局部重试 3 次（2s / 5s / 10s），复用本地临时文件与分片 checkpoint，不重新下载 GitHub。
	ulStart := s.now()
	var uploadErr error
	for attempt := 0; attempt < maxLocalUploadRetries; attempt++ {
		if attempt > 0 {
			if sleepErr := s.uploadRetrySleep(s.ctx, uploadRetryDelay(attempt)); sleepErr != nil {
				uploadErr = sleepErr
				break
			}
		}
		file, openErr := os.Open(cf.path)
		if openErr != nil {
			s.dropCachedFile(key)
			s.markAssetFailed(s.ctx, t.Tag, t.Name, expectedDigest, errors.New("读取本地缓存临时文件失败"), cf.downloadMs, 0, 0)
			return
		}
		ulCtx, ulCancel := context.WithTimeout(s.ctx, maxUploadAttemptTimeout)
		uploadErr = s.cos.PutFile(ulCtx, cosKey, file, cf.size, cf.sha256Hex, asset.ContentType)
		ulCancel()
		_ = file.Close()
		if uploadErr == nil {
			break
		}
		if s.ctx.Err() != nil {
			return
		}
	}
	uploadMs := s.now().Sub(ulStart).Milliseconds()
	if uploadMs < 0 {
		uploadMs = 0
	}
	if uploadErr != nil {
		classified := classifyCOSError(uploadErr)
		attemptsAfter := s.markAssetFailed(s.ctx, t.Tag, t.Name, expectedDigest, errors.New(classified), cf.downloadMs, uploadMs, 0)
		// 超过缓存复用次数上限时清理临时文件，防止磁盘占用无限增长
		if attemptsAfter >= maxCachedFileAttempts {
			s.dropCachedFile(key)
		}
		return
	}

	s.setPhase(key, model.ReleasePhaseChecking)
	headCtx, headCancel := context.WithTimeout(s.ctx, headCheckTimeout)
	headSize, metaSHA, headErr := s.cos.HeadSize(headCtx, cosKey)
	headCancel()
	if headErr != nil || headSize != cf.size || (metaSHA != "" && !strings.EqualFold(metaSHA, cf.sha256Hex)) {
		_ = s.cos.Delete(s.ctx, cosKey) // 核对不通过时移除残缺对象，绝不对外暴露
		reason := "COS HEAD 核对未通过"
		if headErr != nil {
			reason = "COS HEAD 核对失败: " + classifyCOSError(headErr)
		} else if headSize != cf.size {
			reason = fmt.Sprintf("COS HEAD 大小不一致（期望 %d，实际 %d）", cf.size, headSize)
		}
		attemptsAfter := s.markAssetFailed(s.ctx, t.Tag, t.Name, expectedDigest, errors.New(reason), cf.downloadMs, uploadMs, 0)
		if attemptsAfter >= maxCachedFileAttempts {
			s.dropCachedFile(key)
		}
		return
	}

	speedKBps := calcSpeedKBps(cf.size, uploadMs)

	// 落库标记 ready 前最后核对一次指纹；一致才允许对外切换 COS 直链
	s.mu.Lock()
	finalDoc, getErr := s.store.GetRelease(s.ctx, t.Tag)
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
			a.SHA256 = cf.sha256Hex
			a.COSKey = cosKey
			a.LastError = ""
			a.NextRetryAt = nil
			a.DownloadMs = cf.downloadMs
			a.UploadMs = uploadMs
			a.UploadSpeedKBps = speedKBps
			a.UpdatedAt = s.now()
			finalDoc.UpdatedAt = s.now()
			_ = s.store.UpsertRelease(s.ctx, finalDoc)
			updated = true
			break
		}
	}
	s.mu.Unlock()
	s.dropCachedFile(key)
	if !updated {
		s.enqueueAsset(assetTask{
			Tag:      t.Tag,
			Name:     t.Name,
			Size:     expectedSize,
			Priority: assetPriority(t.Name),
			Force:    true,
		})
	}
}

// ResolveDownloadRedirect 根据 tag 与附件名解析最优下载目标（COS 优先，GitHub 兜底）；
// shouldCount 为 true 时原子累加持久化下载统计（写入失败仅打日志，不阻塞用户下载）。
func (s *ReleaseService) ResolveDownloadRedirect(ctx context.Context, tag, assetName string, shouldCount bool) (string, error) {
	cleanTag := strings.TrimSpace(tag)
	cleanName := safeFilename(assetName)
	if cleanTag == "" || cleanName == "" {
		return "", ErrAssetNotFound
	}
	doc, err := s.store.GetRelease(ctx, cleanTag)
	if err != nil || doc == nil {
		return "", ErrNoRelease
	}
	asset := findAsset(doc, cleanName)
	if asset == nil {
		return "", ErrAssetNotFound
	}

	target := asset.GitHubURL
	if target == "" {
		target = asset.APIURL
	}
	if asset.Status == model.ReleaseAssetReady && asset.COSKey != "" && s.cos != nil && shouldMirrorAssetToCOS(asset.Name) {
		if s.cosBreaker == nil || s.cosBreaker.Allow(asset.Size, shouldCount, s.now()) {
			signedURL, signErr := s.cos.DownloadURL(ctx, asset.COSKey)
			if signErr != nil {
				log.Printf("[release] 生成 COS 下载链接失败 (%s/%s)，已回退 GitHub: %v", doc.TagName, asset.Name, signErr)
			} else if isSafeHTTPURL(signedURL) {
				target = signedURL
			}
		}
	}
	if !isSafeHTTPURL(target) {
		return "", ErrAssetNotFound
	}

	if shouldCount {
		platform := ClassifyAssetPlatform(asset.Name)
		if incErr := s.store.IncrementDownload(ctx, doc.TagName, asset.Name, platform, s.now()); incErr != nil {
			log.Printf("[release] 累加下载计数失败 (%s/%s): %v", doc.TagName, asset.Name, incErr)
		}
	}
	return target, nil
}

// ClassifyAssetPlatform 根据附件文件名归类平台（整合包 desktop-all 单独归类为 bundle）。
func ClassifyAssetPlatform(name string) string {
	lower := strings.ToLower(strings.TrimSpace(name))
	switch {
	case strings.Contains(lower, "desktop-all"):
		return model.PlatformBundle
	case strings.HasSuffix(lower, ".apk") || strings.Contains(lower, "android"):
		return model.PlatformAndroid
	case strings.HasSuffix(lower, ".ipa") || strings.Contains(lower, "ios"):
		return model.PlatformIOS
	case strings.Contains(lower, "windows") || strings.HasSuffix(lower, ".exe") || strings.HasSuffix(lower, ".msi"):
		return model.PlatformWindows
	case strings.Contains(lower, "macos") || strings.Contains(lower, "darwin") || strings.HasSuffix(lower, ".dmg") || strings.HasSuffix(lower, ".pkg"):
		return model.PlatformMacOS
	case strings.Contains(lower, "linux") || strings.HasSuffix(lower, ".deb") || strings.HasSuffix(lower, ".rpm") || strings.HasSuffix(lower, ".appimage"):
		return model.PlatformLinux
	default:
		return model.PlatformOther
	}
}

func (s *ReleaseService) trackedDownloadURL(tag, name string) string {
	base := strings.TrimRight(strings.TrimSpace(s.cfg.DownloadBaseURL), "/")
	if base == "" {
		return ""
	}
	return base + "/api/release/download/" + url.PathEscape(tag) + "/" + url.PathEscape(name)
}

// DownloadStatAsset 单个版本单个附件的持久下载统计。
type DownloadStatAsset struct {
	TagName          string `json:"tagName"`
	AssetName        string `json:"assetName"`
	Platform         string `json:"platform"`
	Count            int64  `json:"count"`
	LastDownloadedAt string `json:"lastDownloadedAt,omitempty"`
}

// DownloadStatGroup 按平台或按版本聚合的下载总量。
type DownloadStatGroup struct {
	Key   string `json:"key"`
	Count int64  `json:"count"`
}

// DownloadStatsSummary 汇总全部持久下载统计：总计、分系统、分版本、分文件。
type DownloadStatsSummary struct {
	TotalDownloads int64               `json:"totalDownloads"`
	ByPlatform     []DownloadStatGroup `json:"byPlatform"`
	ByVersion      []DownloadStatGroup `json:"byVersion"`
	Assets         []DownloadStatAsset `json:"assets"`
}

var knownPlatformOrder = []string{
	model.PlatformAndroid,
	model.PlatformIOS,
	model.PlatformWindows,
	model.PlatformMacOS,
	model.PlatformLinux,
	model.PlatformBundle,
}

// DownloadStats 汇总全部历史（含已清理旧版本）的持久下载统计。
func (s *ReleaseService) DownloadStats(ctx context.Context) (*DownloadStatsSummary, error) {
	rows, err := s.store.ListDownloadStats(ctx)
	if err != nil {
		return nil, err
	}
	platformTotals := make(map[string]int64, len(knownPlatformOrder)+1)
	for _, p := range knownPlatformOrder {
		platformTotals[p] = 0
	}
	versionTotals := make(map[string]int64)
	assets := make([]DownloadStatAsset, 0, len(rows))
	var total int64

	for _, row := range rows {
		platform := row.Platform
		if platform == "" {
			platform = ClassifyAssetPlatform(row.AssetName)
		}
		total += row.Count
		platformTotals[platform] += row.Count
		versionTotals[row.TagName] += row.Count
		item := DownloadStatAsset{
			TagName:   row.TagName,
			AssetName: row.AssetName,
			Platform:  platform,
			Count:     row.Count,
		}
		if !row.LastDownloadedAt.IsZero() {
			item.LastDownloadedAt = row.LastDownloadedAt.UTC().Format(time.RFC3339)
		}
		assets = append(assets, item)
	}

	byPlatform := make([]DownloadStatGroup, 0, len(knownPlatformOrder)+1)
	for _, p := range knownPlatformOrder {
		byPlatform = append(byPlatform, DownloadStatGroup{Key: p, Count: platformTotals[p]})
	}
	if platformTotals[model.PlatformOther] > 0 {
		byPlatform = append(byPlatform, DownloadStatGroup{Key: model.PlatformOther, Count: platformTotals[model.PlatformOther]})
	}

	byVersion := make([]DownloadStatGroup, 0, len(versionTotals))
	for tag, count := range versionTotals {
		byVersion = append(byVersion, DownloadStatGroup{Key: tag, Count: count})
	}
	sort.Slice(byVersion, func(i, j int) bool {
		return compareTagDesc(byVersion[i].Key, byVersion[j].Key)
	})

	sort.Slice(assets, func(i, j int) bool {
		if assets[i].TagName != assets[j].TagName {
			return compareTagDesc(assets[i].TagName, assets[j].TagName)
		}
		if assets[i].Count != assets[j].Count {
			return assets[i].Count > assets[j].Count
		}
		return assets[i].AssetName < assets[j].AssetName
	})

	return &DownloadStatsSummary{
		TotalDownloads: total,
		ByPlatform:     byPlatform,
		ByVersion:      byVersion,
		Assets:         assets,
	}, nil
}

func compareTagDesc(a, b string) bool {
	na := parseVersionNums(a)
	nb := parseVersionNums(b)
	for i := 0; i < len(na) && i < len(nb); i++ {
		if na[i] != nb[i] {
			return na[i] > nb[i]
		}
	}
	if len(na) != len(nb) {
		return len(na) > len(nb)
	}
	return a > b
}

func parseVersionNums(tag string) []int {
	v := extractVersion(tag)
	if v == "" {
		return nil
	}
	parts := strings.Split(v, ".")
	nums := make([]int, 0, len(parts))
	for _, p := range parts {
		n, err := strconv.Atoi(p)
		if err != nil {
			break
		}
		nums = append(nums, n)
	}
	return nums
}

const maxAssetDownloadBytes = 4 << 30 // 单附件保护上限 4GB

func (s *ReleaseService) markAssetFailed(ctx context.Context, tag, name, expectedDigest string, cause error, downloadMs, uploadMs, speedKBps int64) int {
	s.mu.Lock()
	defer s.mu.Unlock()

	doc, err := s.store.GetRelease(ctx, tag)
	if err != nil || doc == nil {
		return 0
	}
	now := s.now()
	attempts := 0
	for i := range doc.Assets {
		a := &doc.Assets[i]
		if a.Name != name {
			continue
		}
		if a.Status == model.ReleaseAssetReady && a.Digest == expectedDigest {
			return a.Attempts // 期间已被其他流程标记完成，不覆盖 ready
		}
		if a.Digest != expectedDigest {
			return 0 // 附件已换代，交由新任务处理
		}
		a.Attempts++
		attempts = a.Attempts
		a.Status = model.ReleaseAssetFailed
		a.LastError = cause.Error()
		if downloadMs > 0 {
			a.DownloadMs = downloadMs
		}
		if uploadMs > 0 {
			a.UploadMs = uploadMs
		}
		if speedKBps > 0 {
			a.UploadSpeedKBps = speedKBps
		}
		next := now.Add(backoffDelay(a.Attempts))
		a.NextRetryAt = &next
		a.UpdatedAt = now
		break
	}
	_ = s.store.UpsertRelease(ctx, doc)
	return attempts
}

func backoffDelay(attempts int) time.Duration {
	schedule := []time.Duration{
		15 * time.Second,
		30 * time.Second,
		1 * time.Minute,
		2 * time.Minute,
		5 * time.Minute,
		15 * time.Minute,
	}
	if attempts < 1 {
		attempts = 1
	}
	idx := attempts - 1
	if idx >= len(schedule) {
		return schedule[len(schedule)-1]
	}
	return schedule[idx]
}

func uploadRetryDelay(retryIndex int) time.Duration {
	switch retryIndex {
	case 1:
		return 2 * time.Second
	case 2:
		return 5 * time.Second
	default:
		return 10 * time.Second
	}
}

func downloadTimeout(size int64) time.Duration {
	if size <= 0 {
		return minDownloadTimeout
	}
	// 按保守 512 KB/s 估算 + 1 分钟缓冲，区间 [2m, 15m]
	est := time.Duration(size/(512*1024))*time.Second + time.Minute
	if est < minDownloadTimeout {
		return minDownloadTimeout
	}
	if est > maxDownloadTimeout {
		return maxDownloadTimeout
	}
	return est
}

func calcSpeedKBps(bytes, durationMs int64) int64 {
	if bytes <= 0 || durationMs <= 0 {
		return 0
	}
	return (bytes * 1000) / (durationMs * 1024)
}

func classifyDownloadError(err error) error {
	if errors.Is(err, context.DeadlineExceeded) {
		return errors.New("从 GitHub 下载附件超时")
	}
	msg := strings.ToLower(err.Error())
	switch {
	case strings.Contains(msg, "connection reset"):
		return errors.New("从 GitHub 下载附件失败（TCP reset）")
	case strings.Contains(msg, "eof"):
		return errors.New("从 GitHub 下载附件失败（EOF）")
	case strings.Contains(msg, "timeout"):
		return errors.New("从 GitHub 下载附件失败（超时）")
	default:
		return errors.New("从 GitHub 下载附件失败（网络错误）")
	}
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
		tracked := s.trackedDownloadURL(doc.TagName, a.Name)
		if a.Status == model.ReleaseAssetReady && a.COSKey != "" && s.cos != nil && shouldMirrorAssetToCOS(a.Name) {
			item.Mirrored = true
			// 公开接口不返回 cosUrl，防止绕过限流与熔断直抓桶/CDN 地址。
			// 仅在关闭跳转端点且鉴权模式为 public 时直接返回公开 COS 地址，避免在可缓存 JSON 中泄露签名 URL。
			if tracked == "" && s.cos.DownloadAuthMode() == COSAuthModePublic {
				item.DownloadURL = s.cos.PublicURL(a.COSKey)
			}
		}
		if tracked != "" {
			item.DownloadURL = tracked
		}
		out.Assets = append(out.Assets, item)
	}
	return out, nil
}

// AdminAsset 是 admin 后台查看的附件转存状态。
type AdminAsset struct {
	Name            string `json:"name"`
	Platform        string `json:"platform"`
	Size            int64  `json:"size"`
	Digest          string `json:"digest"`
	SHA256          string `json:"sha256,omitempty"`
	Status          string `json:"status"`
	Phase           string `json:"phase,omitempty"`
	Mirrored        bool   `json:"mirrored"`
	Downloads       int64  `json:"downloads"`
	DownloadURL     string `json:"downloadUrl"`
	GitHubURL       string `json:"githubUrl"`
	COSURL          string `json:"cosUrl,omitempty"`
	Attempts        int    `json:"attempts"`
	LastError       string `json:"lastError"`
	DownloadMs      int64  `json:"downloadMs,omitempty"`
	UploadMs        int64  `json:"uploadMs,omitempty"`
	UploadSpeedKBps int64  `json:"uploadSpeedKBps,omitempty"`
	NextRetryAt     string `json:"nextRetryAt,omitempty"`
	UpdatedAt       string `json:"updatedAt"`
}

// AdminStatus 汇总 admin 后台所需的同步状态与下载统计，绝不包含 COS 密钥或 webhook secret。
type AdminStatus struct {
	Current             *PublicRelease        `json:"current"`
	CurrentAssets       []AdminAsset          `json:"currentAssets"`
	RetainedTags        []string              `json:"retainedTags"`
	DownloadStats       *DownloadStatsSummary `json:"downloadStats,omitempty"`
	LastTrigger         string                `json:"lastTrigger"`
	LastCheckAt         string                `json:"lastCheckAt"`
	LastSuccessAt       string                `json:"lastSuccessAt"`
	LastError           string                `json:"lastError"`
	Stale               bool                  `json:"stale"`
	Syncing             bool                  `json:"syncing"`
	COSConfigured       bool                  `json:"cosConfigured"`
	COSDownloadAuthMode string                `json:"cosDownloadAuthMode,omitempty"`
	COSCircuit          *COSCircuitSnapshot   `json:"cosCircuit,omitempty"`
	WebhookConfigured   bool                  `json:"webhookConfigured"`
	PollIntervalMinutes int                   `json:"pollIntervalMinutes"`
	KeepVersions        int                   `json:"keepVersions"`
}

// Status 返回 admin 状态视图。
func (s *ReleaseService) Status(ctx context.Context) *AdminStatus {
	st, _ := s.store.GetSyncState(ctx)
	doc := s.getCurrentDoc(ctx)
	dlStats, _ := s.DownloadStats(ctx)
	currentDownloads := map[string]int64{}
	if dlStats != nil {
		for _, item := range dlStats.Assets {
			currentDownloads[assetKey(item.TagName, item.AssetName)] = item.Count
		}
	}

	cosAuthMode := ""
	if s.cos != nil {
		cosAuthMode = s.cos.DownloadAuthMode()
	}
	out := &AdminStatus{
		CurrentAssets:       []AdminAsset{},
		RetainedTags:        []string{},
		DownloadStats:       dlStats,
		LastTrigger:         "",
		LastError:           "",
		COSConfigured:       s.cos != nil,
		COSDownloadAuthMode: cosAuthMode,
		COSCircuit:          s.cosBreaker.Snapshot(s.now()),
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
	out.Syncing = len(s.dlInflight) > 0 || len(s.ulInflight) > 0 || s.dlQueue.len() > 0 || s.ulQueue.len() > 0 || len(s.sem) > 0
	inflightCopy := make(map[string]bool, len(s.dlInflight)+len(s.ulInflight))
	for k, v := range s.dlInflight {
		if v {
			inflightCopy[k] = true
		}
	}
	for k, v := range s.ulInflight {
		if v {
			inflightCopy[k] = true
		}
	}
	phaseCopy := make(map[string]string, len(s.phases))
	for k, v := range s.phases {
		phaseCopy[k] = v
	}
	s.mu.Unlock()

	if doc != nil {
		pub, _ := s.PublicLatest(ctx)
		out.Current = pub
		for _, a := range doc.Assets {
			key := assetKey(doc.TagName, a.Name)
			item := AdminAsset{
				Name:            a.Name,
				Platform:        ClassifyAssetPlatform(a.Name),
				Size:            a.Size,
				Digest:          a.Digest,
				SHA256:          a.SHA256,
				Status:          a.Status,
				Phase:           phaseCopy[key],
				Downloads:       currentDownloads[key],
				Attempts:        a.Attempts,
				LastError:       a.LastError,
				DownloadMs:      a.DownloadMs,
				UploadMs:        a.UploadMs,
				UploadSpeedKBps: a.UploadSpeedKBps,
				GitHubURL:       a.GitHubURL,
				DownloadURL:     a.GitHubURL,
				UpdatedAt:       a.UpdatedAt.UTC().Format(time.RFC3339),
			}
			if a.NextRetryAt != nil {
				item.NextRetryAt = a.NextRetryAt.UTC().Format(time.RFC3339)
			}
			if inflightCopy[key] {
				item.Status = model.ReleaseAssetTransferring
			}
			if !shouldMirrorAssetToCOS(a.Name) {
				item.Status = "github_only"
				item.Phase = ""
				item.Mirrored = false
				item.COSURL = ""
				item.DownloadURL = a.GitHubURL
			} else if a.Status == model.ReleaseAssetReady && a.COSKey != "" && s.cos != nil {
				item.COSURL = s.cos.PublicURL(a.COSKey)
				item.DownloadURL = item.COSURL
				if s.cos.DownloadAuthMode() != COSAuthModePublic {
					if tracked := s.trackedDownloadURL(doc.TagName, a.Name); tracked != "" {
						item.DownloadURL = tracked
					}
				}
				item.Mirrored = true
				item.Phase = model.ReleaseAssetReady
			}
			if item.Status == "" {
				item.Status = model.ReleaseAssetPending
			}
			if item.Phase == "" && item.Status == model.ReleaseAssetFailed {
				item.Phase = model.ReleaseAssetFailed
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
