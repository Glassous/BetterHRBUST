package service

import (
	"context"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"strings"
	"time"

	cos "github.com/tencentyun/cos-go-sdk-v5"
)

const (
	// multipartThresholdBytes 小于 8 MB 直接走单次 Put；达到或超过阈值走分片并发 Upload。
	multipartThresholdBytes = 8 << 20
	// defaultCOSPartSizeMB SDK 的 MultiUploadOptions.PartSize 单位为 MB（内部乘 1024*1024）。
	defaultCOSPartSizeMB = 4
	defaultUploadThreads = 4
)

// ReleaseCOS 抽象版本附件在对象存储上的最小操作，便于测试替换。
type ReleaseCOS interface {
	// PutFile 将本地已校验文件上传到指定对象键（带 SHA-256 元数据）。
	PutFile(ctx context.Context, key string, file *os.File, size int64, sha256Hex, contentType string) error
	// HeadSize 返回对象的 Content-Length 与 x-cos-meta-sha256（若存在）。
	HeadSize(ctx context.Context, key string) (size int64, metaSHA256 string, err error)
	// Delete 删除对象（对象不存在时视为成功）。
	Delete(ctx context.Context, key string) error
	// PublicURL 返回对象的公开直链（优先使用自定义/CDN 域名）。
	PublicURL(key string) string
}

// TencentCOSOptions 腾讯云 COS 客户端构造参数。
type TencentCOSOptions struct {
	Region        string
	Bucket        string
	SecretID      string
	SecretKey     string
	PublicBaseURL string // CDN 或自定义下载域名；留空回退默认 bucket 域名
	// UploadEndpoint 可选上传/管理端点（如全球加速域名 https://<bucket>.cos.accelerate.myqcloud.com）。
	// 仅允许 https://（除非 AllowInsecureForTest 为 true）。
	UploadEndpoint       string
	UploadThreads        int // 单个大文件分片并发路数（1..8），默认 4
	PartSizeMB           int64
	MultipartThreshold   int64
	AllowInsecureForTest bool // 仅供单元测试连接 httptest.Server 使用
}

type tencentCOS struct {
	client             *cos.Client
	bucketURL          string
	uploadEndpoint     string
	publicBaseURL      string
	uploadThreads      int
	partSizeMB         int64
	multipartThreshold int64
}

// NewTencentCOS 构造腾讯云 COS 客户端；publicBaseURL 非空时优先作为下载域名（CDN 或自定义域名）。
func NewTencentCOS(region, bucket, secretID, secretKey, publicBaseURL string) (ReleaseCOS, error) {
	return NewTencentCOSWithOptions(TencentCOSOptions{
		Region:        region,
		Bucket:        bucket,
		SecretID:      secretID,
		SecretKey:     secretKey,
		PublicBaseURL: publicBaseURL,
	})
}

// NewTencentCOSWithOptions 构造支持读写分离、连接池与分片并发上传的腾讯云 COS 客户端。
func NewTencentCOSWithOptions(opts TencentCOSOptions) (ReleaseCOS, error) {
	bucketURL := fmt.Sprintf("https://%s.cos.%s.myqcloud.com", opts.Bucket, opts.Region)
	uploadEndpoint := strings.TrimRight(strings.TrimSpace(opts.UploadEndpoint), "/")
	if uploadEndpoint == "" {
		uploadEndpoint = bucketURL
	}
	parsed, err := url.Parse(uploadEndpoint)
	if err != nil || parsed.Host == "" {
		return nil, fmt.Errorf("无效的 COS 上传端点: %q", uploadEndpoint)
	}
	if !opts.AllowInsecureForTest && parsed.Scheme != "https" {
		return nil, fmt.Errorf("COS 上传端点仅允许 https://")
	}

	threads := opts.UploadThreads
	if threads < 1 || threads > 8 {
		threads = defaultUploadThreads
	}
	partSizeMB := opts.PartSizeMB
	if partSizeMB <= 0 {
		partSizeMB = defaultCOSPartSizeMB
	}
	threshold := opts.MultipartThreshold
	if threshold <= 0 {
		threshold = multipartThresholdBytes
	}

	baseTransport := &http.Transport{
		Proxy: http.ProxyFromEnvironment,
		DialContext: (&net.Dialer{
			Timeout:   10 * time.Second,
			KeepAlive: 30 * time.Second,
		}).DialContext,
		// 跨境丢包环境下关闭 HTTP/2 可避免单 TCP 连接的队头阻塞。
		ForceAttemptHTTP2:     false,
		MaxIdleConns:          32,
		MaxIdleConnsPerHost:   16,
		IdleConnTimeout:       90 * time.Second,
		TLSHandshakeTimeout:   10 * time.Second,
		ResponseHeaderTimeout: 30 * time.Second,
		ExpectContinueTimeout: 1 * time.Second,
	}
	transport := &cos.AuthorizationTransport{
		SecretID:  opts.SecretID,
		SecretKey: opts.SecretKey,
		Transport: baseTransport,
	}

	return &tencentCOS{
		client:             cos.NewClient(&cos.BaseURL{BucketURL: parsed}, &http.Client{Transport: transport}),
		bucketURL:          strings.TrimRight(bucketURL, "/"),
		uploadEndpoint:     strings.TrimRight(uploadEndpoint, "/"),
		publicBaseURL:      strings.TrimRight(strings.TrimSpace(opts.PublicBaseURL), "/"),
		uploadThreads:      threads,
		partSizeMB:         partSizeMB,
		multipartThreshold: threshold,
	}, nil
}

func (c *tencentCOS) PutFile(ctx context.Context, key string, file *os.File, size int64, sha256Hex, contentType string) error {
	if contentType == "" {
		contentType = "application/octet-stream"
	}
	meta := http.Header{}
	meta.Set("x-cos-meta-sha256", sha256Hex)
	headerOpt := &cos.ObjectPutHeaderOptions{
		ContentType:   contentType,
		ContentLength: size,
		XCosMetaXXX:   &meta,
	}

	if size < c.multipartThreshold || file.Name() == "" {
		if _, err := file.Seek(0, io.SeekStart); err != nil {
			return err
		}
		_, err := c.client.Object.Put(ctx, key, file, &cos.ObjectPutOptions{
			ObjectPutHeaderOptions: headerOpt,
		})
		return err
	}

	// 大文件走 SDK 分片并发 Upload：
	// - PartSize 单位为 MB（4 MB）
	// - ThreadPoolSize 控制单文件并发分片数
	// - CheckPoint 配合本地 tmpDir 保留实现断点续传
	// - DisableChecksum=false 保持 SDK 默认 CRC64 校验
	// - EnableCompleteWithHead 防止跨境抖动下 Complete 返回 404 NoSuchUpload 误判失败
	_, _, err := c.client.Object.Upload(ctx, key, file.Name(), &cos.MultiUploadOptions{
		PartSize:               c.partSizeMB,
		ThreadPoolSize:         c.uploadThreads,
		CheckPoint:             true,
		DisableChecksum:        false,
		EnableCompleteWithHead: true,
		OptIni: &cos.InitiateMultipartUploadOptions{
			ObjectPutHeaderOptions: &cos.ObjectPutHeaderOptions{
				ContentType: contentType,
				XCosMetaXXX: &meta,
			},
		},
	})
	return err
}

func (c *tencentCOS) HeadSize(ctx context.Context, key string) (int64, string, error) {
	resp, err := c.client.Object.Head(ctx, key, nil)
	if err != nil {
		return 0, "", err
	}
	return resp.ContentLength, resp.Header.Get("X-Cos-Meta-Sha256"), nil
}

func (c *tencentCOS) Delete(ctx context.Context, key string) error {
	_, err := c.client.Object.Delete(ctx, key)
	if err != nil && cos.IsNotFoundError(err) {
		return nil
	}
	return err
}

func (c *tencentCOS) PublicURL(key string) string {
	base := c.publicBaseURL
	if base == "" {
		base = c.bucketURL
	}
	return base + "/" + escapeCOSKey(key)
}

// escapeCOSKey 按段转义对象键，保留路径分隔符并避免中文/空格破坏 URL。
func escapeCOSKey(key string) string {
	parts := strings.Split(strings.TrimLeft(key, "/"), "/")
	for i, p := range parts {
		parts[i] = url.PathEscape(p)
	}
	return strings.Join(parts, "/")
}

// classifyCOSError 将 COS/网络错误归类为脱敏且可排障的短文案（不包含密钥、签名或 URL）。
func classifyCOSError(err error) string {
	if err == nil {
		return ""
	}
	if errors.Is(err, context.DeadlineExceeded) {
		return "COS Upload timeout (deadline exceeded)"
	}
	if errors.Is(err, context.Canceled) {
		return "COS Upload canceled"
	}
	var errResp *cos.ErrorResponse
	if errors.As(err, &errResp) && errResp.Response != nil {
		status := errResp.Response.StatusCode
		code := strings.TrimSpace(errResp.Code)
		if code != "" {
			return fmt.Sprintf("COS HTTP %d (%s)", status, code)
		}
		return fmt.Sprintf("COS HTTP %d", status)
	}
	var netErr net.Error
	if errors.As(err, &netErr) && netErr.Timeout() {
		return "COS Upload timeout (network)"
	}
	msg := strings.ToLower(err.Error())
	switch {
	case strings.Contains(msg, "tls handshake timeout"):
		return "COS TLS handshake timeout"
	case strings.Contains(msg, "connection reset"):
		return "COS TCP reset"
	case strings.Contains(msg, "broken pipe"):
		return "COS broken pipe"
	case strings.Contains(msg, "eof"):
		return "COS EOF"
	case strings.Contains(msg, "timeout") || strings.Contains(msg, "deadline exceeded"):
		return "COS Upload timeout"
	case strings.Contains(msg, "no such host"):
		return "COS DNS lookup failed"
	case strings.Contains(msg, "connection refused"):
		return "COS connection refused"
	default:
		return "COS Upload failed (network error)"
	}
}
