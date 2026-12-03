package llm

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"mime/multipart"
	"net/http"
	"net/textproto"
	"strings"
)

const (
	deepSeekASREndpoint = "https://api.deepseek.com/v1/tools/asr"
	maxASRBytes         = 8 * 1024 * 1024
)

// IsDeepSeekOfficial 判断 BaseURL 是否指向 DeepSeek 官方接口。
func IsDeepSeekOfficial(baseURL string) bool {
	return strings.Contains(strings.ToLower(strings.TrimSpace(baseURL)), "api.deepseek.com")
}

// TranscribeASR 调用 DeepSeek 语音转文字接口，将 WAV 音频转写为文本。
func (c *Client) TranscribeASR(ctx context.Context, wavBytes []byte) (string, error) {
	if c == nil {
		return "", errors.New("LLM 客户端未初始化")
	}
	if len(wavBytes) == 0 {
		return "", errors.New("音频数据为空")
	}
	if len(wavBytes) > maxASRBytes {
		return "", errors.New("语音文件超过 8MB 限制")
	}

	var body bytes.Buffer
	writer := multipart.NewWriter(&body)
	h := make(textproto.MIMEHeader)
	h.Set("Content-Disposition", `form-data; name="file"; filename="voice.wav"`)
	h.Set("Content-Type", "audio/wav")
	part, err := writer.CreatePart(h)
	if err != nil {
		return "", fmt.Errorf("构造语音上传表单失败: %w", err)
	}
	if _, err := part.Write(wavBytes); err != nil {
		return "", fmt.Errorf("写入语音数据失败: %w", err)
	}
	if err := writer.Close(); err != nil {
		return "", fmt.Errorf("封装语音表单失败: %w", err)
	}

	req, err := http.NewRequestWithContext(ctx, http.MethodPost, deepSeekASREndpoint, &body)
	if err != nil {
		return "", err
	}
	req.Header.Set("Content-Type", writer.FormDataContentType())
	if c.APIKey != "" {
		req.Header.Set("Authorization", "Bearer "+c.APIKey)
	}

	httpClient := c.HTTP
	if httpClient == nil {
		httpClient = &http.Client{}
	}
	resp, err := httpClient.Do(req)
	if err != nil {
		return "", fmt.Errorf("语音识别请求失败: %w", err)
	}
	defer resp.Body.Close()

	respBody, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if err != nil {
		return "", fmt.Errorf("读取语音识别响应失败: %w", err)
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return "", fmt.Errorf("语音识别服务返回错误 (%d): %s", resp.StatusCode, strings.TrimSpace(string(respBody)))
	}

	var payload struct {
		Text string `json:"text"`
	}
	if err := json.Unmarshal(respBody, &payload); err != nil {
		return "", fmt.Errorf("解析语音识别响应失败: %w", err)
	}
	return strings.TrimSpace(payload.Text), nil
}
