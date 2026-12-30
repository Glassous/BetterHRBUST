// Package i18n provides unified locale detection, normalization, and dictionary
// lookup shared by core, desktop, and TUI.
//
// Supported locales: zh-CN (default fallback) and en.
// Preference values: "system" (default when empty/unset), "zh-CN", "en".
package i18n

import (
	"embed"
	"encoding/json"
	"fmt"
	"os"
	"strings"
	"sync"
)

// Canonical locale codes and preference constants.
const (
	PrefSystem = "system"
	ZhCN       = "zh-CN"
	En         = "en"
)

// Option describes a selectable language entry for full dropdown/list UIs.
type Option struct {
	Code        string
	NativeLabel string
}

// Options returns the complete ordered list of language choices.
func Options() []Option {
	return []Option{
		{Code: PrefSystem, NativeLabel: "System Default / 跟随系统"},
		{Code: ZhCN, NativeLabel: "简体中文"},
		{Code: En, NativeLabel: "English"},
	}
}

// OptionsForLocale returns language choices with "System Default" rendered in
// the active UI locale only (no bilingual slash concatenation).
func OptionsForLocale(locale string) []Option {
	systemLabel := "跟随系统"
	if ResolveTag(locale) == En {
		systemLabel = "System Default"
	}
	return []Option{
		{Code: PrefSystem, NativeLabel: systemLabel},
		{Code: ZhCN, NativeLabel: "简体中文"},
		{Code: En, NativeLabel: "English"},
	}
}

//go:embed locales/*.json
var localeFS embed.FS

var (
	loadOnce sync.Once
	catalogs map[string]map[string]string
)

func loadCatalogs() {
	loadOnce.Do(func() {
		catalogs = make(map[string]map[string]string, 2)
		for _, code := range []string{ZhCN, En} {
			raw, err := localeFS.ReadFile("locales/" + code + ".json")
			if err != nil {
				catalogs[code] = map[string]string{}
				continue
			}
			var tree map[string]any
			if err := json.Unmarshal(raw, &tree); err != nil {
				catalogs[code] = map[string]string{}
				continue
			}
			flat := make(map[string]string)
			flattenMap(tree, "", flat)
			catalogs[code] = flat
		}
	})
}

func flattenMap(src map[string]any, prefix string, out map[string]string) {
	for k, v := range src {
		key := k
		if prefix != "" {
			key = prefix + "." + k
		}
		switch typed := v.(type) {
		case map[string]any:
			flattenMap(typed, key, out)
		case string:
			out[key] = typed
		default:
			out[key] = fmt.Sprint(typed)
		}
	}
}

// NormalizePreference maps arbitrary config input to a valid preference code.
// Empty or unknown values resolve to PrefSystem for backward compatibility.
func NormalizePreference(pref string) string {
	switch strings.ToLower(strings.ReplaceAll(strings.TrimSpace(pref), "_", "-")) {
	case "zh", "zh-cn", "zh-hans", "zh-hans-cn", "zh-sg":
		return ZhCN
	case "en", "en-us", "en-gb", "en-au", "en-ca":
		return En
	default:
		if strings.HasPrefix(strings.ToLower(strings.TrimSpace(pref)), "en") {
			return En
		}
		if strings.HasPrefix(strings.ToLower(strings.TrimSpace(pref)), "zh") {
			return ZhCN
		}
		return PrefSystem
	}
}

// ResolveTag resolves a single OS/browser locale tag to a supported locale.
// Matches en* -> en, zh* -> zh-CN, everything else -> zh-CN.
func ResolveTag(tag string) string {
	norm := strings.ToLower(strings.ReplaceAll(strings.TrimSpace(tag), "_", "-"))
	if strings.HasPrefix(norm, "en") {
		return En
	}
	if strings.HasPrefix(norm, "zh") {
		return ZhCN
	}
	return ZhCN
}

// ResolveLocale resolves a user preference combined with system locale tags.
func ResolveLocale(pref string, systemTags ...string) string {
	normPref := NormalizePreference(pref)
	if normPref == ZhCN || normPref == En {
		return normPref
	}
	for _, tag := range systemTags {
		trimmed := strings.TrimSpace(tag)
		if trimmed == "" || strings.EqualFold(trimmed, "C") || strings.EqualFold(trimmed, "POSIX") {
			continue
		}
		// Strip encoding/modifier suffixes like ".UTF-8" or "@euro".
		if idx := strings.IndexAny(trimmed, ".@:"); idx >= 0 {
			trimmed = trimmed[:idx]
		}
		norm := strings.ToLower(strings.ReplaceAll(trimmed, "_", "-"))
		if strings.HasPrefix(norm, "en") {
			return En
		}
		if strings.HasPrefix(norm, "zh") {
			return ZhCN
		}
		// Unsupported explicit locale -> fallback to zh-CN.
		return ZhCN
	}
	return ZhCN
}

// DetectSystemLocale inspects environment variables and OS UI locale settings.
func DetectSystemLocale() string {
	var tags []string
	for _, env := range []string{"LC_ALL", "LC_MESSAGES", "LANGUAGE", "LANG"} {
		if val := strings.TrimSpace(os.Getenv(env)); val != "" {
			// LANGUAGE can be colon-separated list.
			for _, part := range strings.Split(val, ":") {
				if p := strings.TrimSpace(part); p != "" {
					tags = append(tags, p)
				}
			}
		}
	}
	if osTag := detectOSLocale(); osTag != "" {
		tags = append(tags, osTag)
	}
	return ResolveLocale(PrefSystem, tags...)
}

// EffectiveLocale resolves the active locale from a saved preference string.
func EffectiveLocale(pref string) string {
	normPref := NormalizePreference(pref)
	if normPref == ZhCN || normPref == En {
		return normPref
	}
	return DetectSystemLocale()
}

// T looks up a localized message by key and replaces {name} placeholders.
// Falls back to zh-CN, then the key itself.
func T(locale, key string, args ...string) string {
	loadCatalogs()
	resolved := ResolveTag(locale)
	msg, ok := catalogs[resolved][key]
	if !ok {
		msg, ok = catalogs[ZhCN][key]
		if !ok {
			msg = key
		}
	}
	for i := 0; i+1 < len(args); i += 2 {
		msg = strings.ReplaceAll(msg, "{"+args[i]+"}", args[i+1])
	}
	return msg
}
