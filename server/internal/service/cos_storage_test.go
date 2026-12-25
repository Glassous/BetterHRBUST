package service

import (
	"bytes"
	"context"
	"encoding/xml"
	"errors"
	"fmt"
	"hash/crc64"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"strconv"
	"strings"
	"sync"
	"testing"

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
