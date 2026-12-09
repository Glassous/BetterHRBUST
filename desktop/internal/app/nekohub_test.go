package app

import "testing"

func TestIsNekoHubDownloadURL(t *testing.T) {
	tests := []struct {
		name string
		raw  string
		want bool
	}{
		{
			name: "s3 presigned attachment",
			raw:  "https://oss.example.com/bucket/123.pdf?X-Amz-Algorithm=AWS4-HMAC-SHA256&response-content-disposition=attachment%3B%20filename%2A%3DUTF-8%27%27%25E5%25A4%258D%25E5%258F%2598%25E5%2587%25BD%25E6%2595%25B0.pdf",
			want: true,
		},
		{
			name: "blob url",
			raw:  "blob:https://hrbustnekohub.vodyanitsa.top/550e8400-e29b-41d4-a716-446655440000",
			want: true,
		},
		{
			name: "inline preview",
			raw:  "https://oss.example.com/bucket/123.pdf?response-content-disposition=inline%3B%20filename%3Da.pdf",
			want: false,
		},
		{
			name: "external webpage",
			raw:  "https://github.com/Glassous/BetterHRBUST",
			want: false,
		},
		{
			name: "empty",
			raw:  "   ",
			want: false,
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := isNekoHubDownloadURL(tc.raw); got != tc.want {
				t.Fatalf("isNekoHubDownloadURL(%q) = %v, want %v", tc.raw, got, tc.want)
			}
		})
	}
}
