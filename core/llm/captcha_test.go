package llm

import (
	"encoding/json"
	"strings"
	"testing"
)

func TestExtractCaptchaCode(t *testing.T) {
	if MaxCaptchaAttempts != 5 {
		t.Fatalf("MaxCaptchaAttempts = %d, want 5", MaxCaptchaAttempts)
	}
	cases := []struct {
		in   string
		want string
	}{
		{"0987", "0987"},
		{"`1234`", "1234"},
		{"验证码：4567。", "4567"},
		{"aB3d", ""},
		{"123", ""},
		{"无法识别", ""},
	}
	for _, tc := range cases {
		if got := ExtractCaptchaCode(tc.in); got != tc.want {
			t.Fatalf("ExtractCaptchaCode(%q) = %q, want %q", tc.in, got, tc.want)
		}
	}
}

func TestMessageMarshalJSONMultimodal(t *testing.T) {
	textMsg := Message{Role: RoleUser, Content: "hello"}
	rawText, err := json.Marshal(textMsg)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(rawText), `"content":"hello"`) {
		t.Fatalf("unexpected text marshal: %s", string(rawText))
	}

	imgMsg := Message{
		Role: RoleUser,
		Parts: []ContentPart{
			{Type: "text", Text: "ocr"},
			{Type: "image_url", ImageURL: &ImageURL{URL: "data:image/png;base64,AAA"}},
		},
	}
	rawImg, err := json.Marshal(imgMsg)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(rawImg), `"type":"image_url"`) || !strings.Contains(string(rawImg), `"data:image/png;base64,AAA"`) {
		t.Fatalf("unexpected multimodal marshal: %s", string(rawImg))
	}
}
