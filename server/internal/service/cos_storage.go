package service

import (
	"context"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"strings"

	cos "github.com/tencentyun/cos-go-sdk-v5"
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

type tencentCOS struct {
	client        *cos.Client
	bucketURL     string
	publicBaseURL string
}

// NewTencentCOS 构造腾讯云 COS 客户端；publicBaseURL 非空时优先作为下载域名（CDN 或自定义域名）。
func NewTencentCOS(region, bucket, secretID, secretKey, publicBaseURL string) (ReleaseCOS, error) {
	bucketURL := fmt.Sprintf("https://%s.cos.%s.myqcloud.com", bucket, region)
	parsed, err := url.Parse(bucketURL)
	if err != nil {
		return nil, err
	}
	transport := &cos.AuthorizationTransport{
		SecretID:  secretID,
		SecretKey: secretKey,
		Transport: http.DefaultTransport,
	}
	return &tencentCOS{
		client:        cos.NewClient(&cos.BaseURL{BucketURL: parsed}, &http.Client{Transport: transport}),
		bucketURL:     strings.TrimRight(bucketURL, "/"),
		publicBaseURL: strings.TrimRight(strings.TrimSpace(publicBaseURL), "/"),
	}, nil
}

func (c *tencentCOS) PutFile(ctx context.Context, key string, file *os.File, size int64, sha256Hex, contentType string) error {
	if _, err := file.Seek(0, io.SeekStart); err != nil {
		return err
	}
	if contentType == "" {
		contentType = "application/octet-stream"
	}
	meta := http.Header{}
	meta.Set("x-cos-meta-sha256", sha256Hex)
	_, err := c.client.Object.Put(ctx, key, file, &cos.ObjectPutOptions{
		ObjectPutHeaderOptions: &cos.ObjectPutHeaderOptions{
			ContentType:   contentType,
			ContentLength: size,
			XCosMetaXXX:   &meta,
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
