package wininstall

import "strings"

func isManagedProcessName(name string) bool {
	return strings.EqualFold(name, AppName+".exe") ||
		strings.EqualFold(name, AppName+"CLI.exe") ||
		strings.EqualFold(name, AppName+"TUI.exe")
}

func normalizePathSegment(segment string) string {
	trimmed := strings.TrimSpace(segment)
	trimmed = strings.Trim(trimmed, `"`)
	trimmed = strings.TrimSpace(trimmed)
	trimmed = strings.TrimRight(trimmed, `\/`)
	return strings.ToLower(trimmed)
}

// mergePath 在分号分隔的 PATH 中追加 dir；若已存在或为空则返回 unchanged。
func mergePath(existing, dir string) (string, bool) {
	target := normalizePathSegment(dir)
	if target == "" {
		return "", false
	}
	for _, seg := range strings.Split(existing, ";") {
		if normalizePathSegment(seg) == target {
			return "", false
		}
	}
	trimmed := strings.TrimRight(existing, ";")
	if trimmed == "" {
		return dir, true
	}
	return trimmed + ";" + dir, true
}

// removePath 从分号分隔的 PATH 中移除所有匹配 dir 的段；不存在则返回 unchanged。
func removePath(existing, dir string) (string, bool) {
	target := normalizePathSegment(dir)
	if target == "" {
		return "", false
	}
	segments := strings.Split(existing, ";")
	kept := make([]string, 0, len(segments))
	for _, seg := range segments {
		if normalizePathSegment(seg) != target {
			kept = append(kept, seg)
		}
	}
	if len(kept) == len(segments) {
		return "", false
	}
	return strings.Join(kept, ";"), true
}
