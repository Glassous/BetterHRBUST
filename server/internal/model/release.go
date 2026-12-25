package model

import "time"

// 集合名与固定文档 ID：仅保存公开 Release 元数据与 COS 转存状态，不含任何学生信息。
const (
	ReleaseCollection      = "release_releases"
	ReleaseStateCollection = "release_sync_state"
	ReleaseStateDocumentID = "singleton"

	ReleaseAssetPending      = "pending"
	ReleaseAssetReady        = "ready"
	ReleaseAssetFailed       = "failed"
	ReleaseAssetTransferring = "transferring" // 仅用于接口展示（运行期内存态），不落库

	// 附件转存细分阶段：仅存于运行期内存并在管理端接口返回，不落库（避免重启残留卡死态）。
	ReleasePhaseQueued      = "queued"
	ReleasePhaseDownloading = "downloading"
	ReleasePhaseVerifying   = "verifying"
	ReleasePhaseUploading   = "uploading"
	ReleasePhaseChecking    = "checking"
)

// ReleaseAsset 是 Release 单个附件的元数据与转存状态。
type ReleaseAsset struct {
	Name            string     `bson:"name"`
	Size            int64      `bson:"size"`
	Digest          string     `bson:"digest"`    // GitHub 原始 digest，如 sha256:...
	SHA256          string     `bson:"sha256"`    // 实际校验通过的 SHA-256（hex）
	GitHubURL       string     `bson:"githubUrl"` // browser_download_url，兜底直链
	APIURL          string     `bson:"apiUrl"`    // GitHub Asset API 地址（私有/鉴权场景备用）
	ContentType     string     `bson:"contentType"`
	COSKey          string     `bson:"cosKey"`
	Status          string     `bson:"status"` // pending / ready / failed（transferring 由运行期 inflight 计算）
	Attempts        int        `bson:"attempts"`
	LastError       string     `bson:"lastError"`
	DownloadMs      int64      `bson:"downloadMs,omitempty"`
	UploadMs        int64      `bson:"uploadMs,omitempty"`
	UploadSpeedKBps int64      `bson:"uploadSpeedKBps,omitempty"`
	NextRetryAt     *time.Time `bson:"nextRetryAt,omitempty"`
	UpdatedAt       time.Time  `bson:"updatedAt"`
}

// Release 是一版已同步的 GitHub Release（draft / prerelease 不入库）。
type Release struct {
	ID          string         `bson:"_id"` // 等于 TagName
	TagName     string         `bson:"tagName"`
	Version     string         `bson:"version"`
	Name        string         `bson:"name"`
	Notes       string         `bson:"notes"`
	HTMLURL     string         `bson:"htmlUrl"`
	PublishedAt time.Time      `bson:"publishedAt"`
	Assets      []ReleaseAsset `bson:"assets"`
	CreatedAt   time.Time      `bson:"createdAt"`
	UpdatedAt   time.Time      `bson:"updatedAt"`
}

// ReleaseSyncState 是版本同步的全局单例状态。
type ReleaseSyncState struct {
	ID            string     `bson:"_id"`
	CurrentTag    string     `bson:"currentTag"`
	ETag          string     `bson:"etag"`
	LastTrigger   string     `bson:"lastTrigger"` // startup / webhook / poll / manual
	LastCheckAt   *time.Time `bson:"lastCheckAt,omitempty"`
	LastSuccessAt *time.Time `bson:"lastSuccessAt,omitempty"`
	LastError     string     `bson:"lastError"`
	Stale         bool       `bson:"stale"`
	UpdatedAt     time.Time  `bson:"updatedAt"`
}
