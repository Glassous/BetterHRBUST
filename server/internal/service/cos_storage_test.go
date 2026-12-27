package service

import (
	"bytes"
	"context"
	"crypto/md5"
	"encoding/hex"
	"encoding/xml"
	"errors"
	"fmt"
	"hash/crc64"
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"strconv"
	"strings"
	"sync"
	"testing"
	"time"

	cos "github.com/tencentyun/cos-go-sdk-v5"
)

func TestNewTencentCOSEnforcesHTTPS(t *testing.T) {
	_, err := NewTencentCOSWithOptions(TencentCOSOptions{
		Region:         "ap-guangzhou",
		Bucket:         "demo-123",
		SecretID:       "id",
		SecretKey:      "key",
		UploadEndpoint: "http://demo-123.cos.accelerate.myqcloud.com",
	})
	if err == nil {
		t.Fatal("COS_UPLOAD_ENDPOINT 使用 http:// 应被拒绝")
	}
}

func TestTencentCOSSeparatesUploadAndPublicURLAndSupportsMultipart(t *testing.T) {
	var (
		mu             sync.Mutex
		putCount       int
		initCount      int
		partCount      int
		completeCount  int
		sawMetaSHA     string
		sawContentType string
		uploadedParts  = map[string][]byte{}
		crcTable       = crc64.MakeTable(crc64.ECMA)
	)

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		mu.Lock()
		defer mu.Unlock()
		switch r.Method {
		case http.MethodPut:
			if r.URL.Query().Has("partNumber") && r.URL.Query().Has("uploadId") {
				partCount++
				b, _ := io.ReadAll(r.Body)
				uploadedParts[r.URL.Query().Get("partNumber")] = b
				sum := crc64.Checksum(b, crcTable)
				w.Header().Set("x-cos-hash-crc64ecma", strconv.FormatUint(sum, 10))
				w.Header().Set("ETag", fmt.Sprintf(`"etag-%s"`, r.URL.Query().Get("partNumber")))
				w.WriteHeader(http.StatusOK)
				return
			}
			putCount++
			sawMetaSHA = r.Header.Get("x-cos-meta-sha256")
			sawContentType = r.Header.Get("Content-Type")
			b, _ := io.ReadAll(r.Body)
			sum := crc64.Checksum(b, crcTable)
			w.Header().Set("x-cos-hash-crc64ecma", strconv.FormatUint(sum, 10))
			w.Header().Set("ETag", `"single-put"`)
			w.WriteHeader(http.StatusOK)
		case http.MethodPost:
			if r.URL.Query().Has("uploads") {
				initCount++
				sawMetaSHA = r.Header.Get("x-cos-meta-sha256")
				sawContentType = r.Header.Get("Content-Type")
				w.Header().Set("Content-Type", "application/xml")
				_ = xml.NewEncoder(w).Encode(cos.InitiateMultipartUploadResult{
					Bucket:   "demo-123",
					Key:      strings.TrimPrefix(r.URL.Path, "/"),
					UploadID: "upload-1",
				})
				return
			}
			if r.URL.Query().Has("uploadId") {
				completeCount++
				var all []byte
				for i := 1; i <= partCount; i++ {
					all = append(all, uploadedParts[strconv.Itoa(i)]...)
				}
				sum := crc64.Checksum(all, crcTable)
				w.Header().Set("x-cos-hash-crc64ecma", strconv.FormatUint(sum, 10))
				w.Header().Set("Content-Type", "application/xml")
				_ = xml.NewEncoder(w).Encode(cos.CompleteMultipartUploadResult{
					Location: "https://example/ok",
					Bucket:   "demo-123",
					Key:      strings.TrimPrefix(r.URL.Path, "/"),
					ETag:     `"complete-etag"`,
				})
				return
			}
			w.WriteHeader(http.StatusBadRequest)
		case http.MethodHead:
			w.Header().Set("Content-Length", "10")
			w.Header().Set("X-Cos-Meta-Sha256", "deadbeef")
			w.WriteHeader(http.StatusOK)
		default:
			w.WriteHeader(http.StatusOK)
		}
	}))
	defer srv.Close()

	client, err := NewTencentCOSWithOptions(TencentCOSOptions{
		Region:               "ap-guangzhou",
		Bucket:               "demo-123",
		SecretID:             "test-secret-id",
		SecretKey:            "test-secret-key",
		PublicBaseURL:        "https://cdn.kamisato.top",
		UploadEndpoint:       srv.URL,
		UploadThreads:        2,
		PartSizeMB:           1,
		MultipartThreshold:   1024, // 测试中降低阈值触发分片上传
		AllowInsecureForTest: true,
	})
	if err != nil {
		t.Fatalf("NewTencentCOSWithOptions: %v", err)
	}

	if got := client.PublicURL("releases/v2.2.0/app file.apk"); got != "https://cdn.kamisato.top/releases/v2.2.0/app%20file.apk" {
		t.Fatalf("PublicURL 应走 CDN 域名，得到 %q", got)
	}

	tmpDir := t.TempDir()

	// 1. 小文件走单次 Put
	smallPath := tmpDir + "/small.bin"
	if err := os.WriteFile(smallPath, bytes.Repeat([]byte("a"), 128), 0600); err != nil {
		t.Fatal(err)
	}
	sf, _ := os.Open(smallPath)
	if err := client.PutFile(context.Background(), "releases/v1/small.bin", sf, 128, "sha-small", "application/octet-stream"); err != nil {
		t.Fatalf("small PutFile: %v", err)
	}
	_ = sf.Close()
	if putCount != 1 || initCount != 0 || sawMetaSHA != "sha-small" || sawContentType != "application/octet-stream" {
		t.Fatalf("小文件上传行为异常: put=%d init=%d meta=%q ct=%q", putCount, initCount, sawMetaSHA, sawContentType)
	}

	// 2. 超过阈值走分片并发 Upload（1.2 MB / 1 MB = 2 个分片）
	bigSize := int64(1200 * 1024)
	bigPath := tmpDir + "/big.bin"
	if err := os.WriteFile(bigPath, bytes.Repeat([]byte("b"), int(bigSize)), 0600); err != nil {
		t.Fatal(err)
	}
	bf, _ := os.Open(bigPath)
	if err := client.PutFile(context.Background(), "releases/v1/big.bin", bf, bigSize, "sha-big", "application/zip"); err != nil {
		t.Fatalf("big PutFile (multipart): %v", err)
	}
	_ = bf.Close()

	mu.Lock()
	defer mu.Unlock()
	if initCount != 1 || partCount != 2 || completeCount != 1 {
		t.Fatalf("大文件应触发分片上传: init=%d parts=%d complete=%d", initCount, partCount, completeCount)
	}
	if sawMetaSHA != "sha-big" || sawContentType != "application/zip" {
		t.Fatalf("分片上传应保留元数据头: meta=%q ct=%q", sawMetaSHA, sawContentType)
	}
}

func TestClassifyCOSError(t *testing.T) {
	if got := classifyCOSError(context.DeadlineExceeded); got != "COS Upload timeout (deadline exceeded)" {
		t.Fatalf("unexpected deadline message: %q", got)
	}
	if got := classifyCOSError(errors.New("read tcp 1.2.3.4:443: connection reset by peer")); got != "COS TCP reset" {
		t.Fatalf("unexpected reset message: %q", got)
	}
	errResp := &cos.ErrorResponse{
		Response: &http.Response{StatusCode: http.StatusForbidden},
		Code:     "AccessDenied",
	}
	if got := classifyCOSError(errResp); got != "COS HTTP 403 (AccessDenied)" {
		t.Fatalf("unexpected 403 message: %q", got)
	}
}

func TestTencentCOSDownloadAuthModes(t *testing.T) {
	fixedNow := time.Unix(1700000000, 0).UTC()

	// 1. auto + CDN 域名 + 无密钥 -> 保持 public（无需动控制台，不绕过 CDN）
	pubClient, err := NewTencentCOSWithOptions(TencentCOSOptions{
		Region:        "ap-guangzhou",
		Bucket:        "demo-123",
		SecretID:      "id",
		SecretKey:     "key",
		PublicBaseURL: "https://cdn.example.com",
		Now:           func() time.Time { return fixedNow },
	})
	if err != nil {
		t.Fatal(err)
	}
	if pubClient.DownloadAuthMode() != COSAuthModePublic {
		t.Fatalf("期望 public，实际 %q", pubClient.DownloadAuthMode())
	}
	gotPub, err := pubClient.DownloadURL(context.Background(), "releases/v1/app.apk")
	if err != nil || gotPub != "https://cdn.example.com/releases/v1/app.apk" {
		t.Fatalf("public DownloadURL 异常: %q err=%v", gotPub, err)
	}

	// 2. auto + CDN 域名 + 有密钥 -> cdn_typea（校验 MD5 公式与生成时间 ts）
	typeAClient, err := NewTencentCOSWithOptions(TencentCOSOptions{
		Region:        "ap-guangzhou",
		Bucket:        "demo-123",
		SecretID:      "id",
		SecretKey:     "key",
		PublicBaseURL: "https://cdn.example.com",
		CDNAuthKey:    "myCDNKey123",
		Now:           func() time.Time { return fixedNow },
	})
	if err != nil {
		t.Fatal(err)
	}
	if typeAClient.DownloadAuthMode() != COSAuthModeCDNTypeA {
		t.Fatalf("期望 cdn_typea，实际 %q", typeAClient.DownloadAuthMode())
	}
	gotTypeA, err := typeAClient.DownloadURL(context.Background(), "releases/v1/app file.apk")
	if err != nil {
		t.Fatal(err)
	}
	parsedTypeA, err := url.Parse(gotTypeA)
	if err != nil {
		t.Fatal(err)
	}
	parts := strings.Split(parsedTypeA.Query().Get("sign"), "-")
	if len(parts) != 4 || parts[0] != "1700000000" || parts[2] != "0" {
		t.Fatalf("TypeA sign 格式错误: %q", parsedTypeA.RawQuery)
	}
	wantSum := md5.Sum([]byte(parsedTypeA.EscapedPath() + "-" + parts[0] + "-" + parts[1] + "-0-myCDNKey123"))
	if parts[3] != hex.EncodeToString(wantSum[:]) {
		t.Fatalf("TypeA md5 不匹配: got=%s want=%s", parts[3], hex.EncodeToString(wantSum[:]))
	}

	// 3. auto + 无 CDN 域名 -> presign（必须指向默认桶域名，不走 uploadEndpoint）
	presignClient, err := NewTencentCOSWithOptions(TencentCOSOptions{
		Region:         "ap-guangzhou",
		Bucket:         "demo-123",
		SecretID:       "id",
		SecretKey:      "key",
		UploadEndpoint: "https://demo-123.cos.accelerate.myqcloud.com",
		DownloadURLTTL: 15 * time.Minute,
	})
	if err != nil {
		t.Fatal(err)
	}
	if presignClient.DownloadAuthMode() != COSAuthModePresign {
		t.Fatalf("期望 presign，实际 %q", presignClient.DownloadAuthMode())
	}
	gotPresign, err := presignClient.DownloadURL(context.Background(), "releases/v1/app.apk")
	if err != nil {
		t.Fatal(err)
	}
	parsedPresign, err := url.Parse(gotPresign)
	if err != nil {
		t.Fatal(err)
	}
	if parsedPresign.Host != "demo-123.cos.ap-guangzhou.myqcloud.com" {
		t.Fatalf("presign 必须指向默认桶域名而非 uploadEndpoint，实际 %q", parsedPresign.Host)
	}
	if parsedPresign.Query().Get("q-signature") == "" {
		t.Fatalf("presign URL 缺少 q-signature: %q", gotPresign)
	}
}
