package llm

import (
	"bytes"
	"context"
	"encoding/base64"
	"errors"
	"regexp"
	"strings"
)

const MaxCaptchaAttempts = 5

const captchaSystemPrompt = "你是一个验证码识别助手。图片中的验证码一定是 4 位纯数字（0-9），绝对没有字母、汉字或其他符号。请只输出这 4 位数字本身，不要输出任何标点、空格、解释或 Markdown。"

var (
	captchaStripRe = regexp.MustCompile("[`*\\s\\-_.,，。:：'\"“”‘’]+")
	captchaExactRe = regexp.MustCompile(`^\d{4}$`)
	captchaFindRe  = regexp.MustCompile(`\d{4}`)
)

// ExtractCaptchaCode 从模型返回文本中提取 4 位纯数字验证码。
func ExtractCaptchaCode(raw string) string {
	cleaned := captchaStripRe.ReplaceAllString(raw, "")
	if captchaExactRe.MatchString(cleaned) {
		return cleaned
	}
	return captchaFindRe.FindString(cleaned)
}

func sniffImageMime(data []byte) string {
	switch {
	case len(data) >= 8 && bytes.HasPrefix(data, []byte("\x89PNG\r\n\x1a\n")):
		return "image/png"
	case len(data) >= 6 && (bytes.HasPrefix(data, []byte("GIF87a")) || bytes.HasPrefix(data, []byte("GIF89a"))):
		return "image/gif"
	default:
		return "image/jpeg"
	}
}

// SolveCaptcha 调用支持视觉的 OpenAI 兼容模型识别单张验证码图片。
func SolveCaptcha(ctx context.Context, client *Client, imageBytes []byte) (string, error) {
	if client == nil {
		return "", errors.New("AI 客户端未初始化")
	}
	if len(imageBytes) == 0 {
		return "", errors.New("验证码图片为空")
	}
	mime := sniffImageMime(imageBytes)
	dataURL := "data:" + mime + ";base64," + base64.StdEncoding.EncodeToString(imageBytes)

	// 单轮无工具调用，temperature 使用默认 0（不下发）
	c := *client
	c.Temperature = 0

	messages := []Message{
		{Role: RoleSystem, Content: captchaSystemPrompt},
		{
			Role: RoleUser,
			Parts: []ContentPart{
				{Type: "text", Text: "请识别图中的 4 位纯数字验证码（仅包含 0-9，没有字母和符号），只返回 4 位数字。"},
				{Type: "image_url", ImageURL: &ImageURL{URL: dataURL}},
			},
		},
	}

	reply, _, err := c.ChatStream(ctx, messages, nil, nil)
	if err != nil {
		return "", err
	}
	code := ExtractCaptchaCode(strings.TrimSpace(reply.Content))
	if code == "" {
		return "", errors.New("AI 未返回有效的 4 位验证码")
	}
	return code, nil
}
