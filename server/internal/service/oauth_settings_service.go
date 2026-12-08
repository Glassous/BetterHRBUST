package service

import (
	"context"
	"errors"
	"net/url"
	"strings"

	"github.com/Glassous/BetterHRBUST/server/internal/repository"
)

var ErrInvalidTrustedOrigin = errors.New("来源域名格式无效，仅支持 https:// 或本地 http://localhost / http://127.0.0.1")

// OAuthSettingsService 管理桌面端 OAuth 回调的可信来源域名列表。
type OAuthSettingsService struct {
	repo *repository.SettingsRepository
}

// NewOAuthSettingsService 构造服务。
func NewOAuthSettingsService(repo *repository.SettingsRepository) *OAuthSettingsService {
	return &OAuthSettingsService{repo: repo}
}

// GetTrustedOrigins 返回可信来源列表。
func (s *OAuthSettingsService) GetTrustedOrigins(ctx context.Context) ([]string, error) {
	return s.repo.GetTrustedOrigins(ctx)
}

// UpdateTrustedOrigins 校验、归一化并保存可信来源列表。
func (s *OAuthSettingsService) UpdateTrustedOrigins(ctx context.Context, rawOrigins []string) ([]string, error) {
	seen := make(map[string]struct{}, len(rawOrigins))
	normalized := make([]string, 0, len(rawOrigins))
	for _, raw := range rawOrigins {
		trimmed := strings.TrimSpace(raw)
		if trimmed == "" {
			continue
		}
		origin, err := normalizeTrustedOrigin(trimmed)
		if err != nil {
			return nil, err
		}
		if _, ok := seen[origin]; ok {
			continue
		}
		seen[origin] = struct{}{}
		normalized = append(normalized, origin)
	}
	if err := s.repo.SetTrustedOrigins(ctx, normalized); err != nil {
		return nil, err
	}
	return normalized, nil
}

func normalizeTrustedOrigin(raw string) (string, error) {
	u, err := url.Parse(raw)
	if err != nil || !u.IsAbs() || u.Host == "" {
		return "", ErrInvalidTrustedOrigin
	}
	scheme := strings.ToLower(u.Scheme)
	host := strings.ToLower(u.Hostname())
	switch scheme {
	case "https":
	case "http":
		if host != "localhost" && host != "127.0.0.1" {
			return "", ErrInvalidTrustedOrigin
		}
	default:
		return "", ErrInvalidTrustedOrigin
	}
	return scheme + "://" + strings.ToLower(u.Host), nil
}
