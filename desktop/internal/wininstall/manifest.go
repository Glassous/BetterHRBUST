package wininstall

import (
	"errors"
	"os"
	"path/filepath"
	"slices"
	"strings"
)

// Scope 是安装范围：当前用户或全部用户。
type Scope string

const (
	// ScopeUser 安装到 %LOCALAPPDATA%\Programs，并写入 HKCU。
	ScopeUser Scope = "user"
	// ScopeAll 安装到 %ProgramFiles%，并写入 HKLM。
	ScopeAll Scope = "all"
)

// Normalize 将任意输入归一到合法的安装范围。
func (s Scope) Normalize() Scope {
	if s == ScopeAll {
		return ScopeAll
	}
	return ScopeUser
}

// PathScope 返回 CLI/TUI 的 path 子命令使用的 --scope 值。
func (s Scope) PathScope() string {
	if s.Normalize() == ScopeAll {
		return "machine"
	}
	return "user"
}

// InstallManifest 记录安装程序实际写入的文件、快捷方式与 PATH 作用域，
// 供卸载程序按注册内容执行严格定向清理。
type InstallManifest struct {
	Files       []string
	Shortcuts   []string
	PathScope   Scope
	HasManifest bool
}

// ManifestFiles 返回本次安装勾选组件对应的相对文件清单（位于安装目录内）。
func ManifestFiles(cli, tui bool) []string {
	files := []string{AppName + ".exe"}
	if cli {
		files = append(files, AppName+"CLI.exe")
	}
	if tui {
		files = append(files, AppName+"TUI.exe")
	}
	files = append(files, "Uninstall.exe")
	return files
}

// ValidateInstallDir 校验安装路径是否合法，拒绝空路径、相对路径、磁盘根目录与非法字符。
func ValidateInstallDir(dir string) error {
	dir = strings.TrimSpace(dir)
	if dir == "" {
		return errors.New("请选择安装位置")
	}
	if !isAbsPath(dir) {
		return errors.New("安装位置必须是绝对路径")
	}
	clean := cleanWinPath(dir)
	if isRootPath(clean) {
		return errors.New("不能直接安装到磁盘根目录")
	}
	// 盘符后的路径段不允许包含 Windows 非法文件名字符。
	rest := stripVolumePrefix(clean)
	if strings.ContainsAny(rest, `<>"|?*`) {
		return errors.New(`安装位置不能包含 < > " | ? * 字符`)
	}
	return nil
}

// NormalizeInstallDir 校验并规范化安装位置：若目标目录已有其他内容且末级目录不是 BetterHRBUST，
// 且不等于已有安装目录，则自动追加一层 BetterHRBUST 子目录，避免与应用外文件混放。
func NormalizeInstallDir(raw, existingDir string) (string, error) {
	dir := cleanWinPath(strings.TrimSpace(raw))
	if err := ValidateInstallDir(dir); err != nil {
		return "", err
	}
	if existingDir != "" && samePathNormalized(dir, existingDir) {
		return dir, nil
	}
	if entries, err := os.ReadDir(dir); err == nil && len(entries) > 0 && !strings.EqualFold(filepath.Base(dir), AppName) {
		dir = filepath.Join(dir, AppName)
	}
	return dir, nil
}

// RemoveRegisteredPrograms 按已注册清单严格定向删除安装目录内的普通文件。
// 若未记录清单（兼容旧版安装），则回退至固定白名单 RemovePrograms。
// Uninstall.exe 由退出后的自删除脚本定向清理，不在此处删除。
func RemoveRegisteredPrograms(dir string, manifest InstallManifest) error {
	if !manifest.HasManifest {
		return RemovePrograms(dir)
	}
	base := filepath.Clean(dir)
	seen := make(map[string]struct{}, len(manifest.Files))
	for _, rel := range manifest.Files {
		full, skip, err := resolveManifestFile(base, rel)
		if err != nil {
			return err
		}
		if skip {
			continue
		}
		key := strings.ToLower(full)
		if _, dup := seen[key]; dup {
			continue
		}
		seen[key] = struct{}{}

		st, err := os.Lstat(full)
		if errors.Is(err, os.ErrNotExist) {
			continue
		}
		if err != nil {
			return err
		}
		if !st.Mode().IsRegular() {
			return errors.New("安装文件类型异常：" + full)
		}
		if err := os.Remove(full); err != nil && !errors.Is(err, os.ErrNotExist) {
			return err
		}
	}
	return nil
}

// resolveManifestFile 校验清单条目必须位于 base 目录内且不是目录逃逸或自删除目标。
func resolveManifestFile(base, rel string) (full string, skip bool, err error) {
	rel = strings.TrimSpace(rel)
	if rel == "" {
		return "", true, nil
	}
	if isAbsPath(rel) || strings.HasPrefix(rel, `\`) || strings.HasPrefix(rel, `/`) {
		return "", false, errors.New("卸载清单包含非法的绝对路径：" + rel)
	}
	normRel := strings.ReplaceAll(rel, `\`, string(filepath.Separator))
	normRel = strings.ReplaceAll(normRel, `/`, string(filepath.Separator))
	cleanRel := filepath.Clean(normRel)
	if cleanRel == "." || cleanRel == ".." || strings.HasPrefix(cleanRel, ".."+string(filepath.Separator)) {
		return "", false, errors.New("卸载清单包含越界路径：" + rel)
	}
	if strings.EqualFold(cleanRel, "Uninstall.exe") {
		return "", true, nil
	}
	full = filepath.Join(base, cleanRel)
	relCheck, err := filepath.Rel(base, full)
	if err != nil || relCheck == "." || relCheck == ".." || strings.HasPrefix(relCheck, ".."+string(filepath.Separator)) {
		return "", false, errors.New("卸载清单路径超出安装目录：" + rel)
	}
	return full, false, nil
}

// removeShortcutFile 仅在 path 为普通 .lnk 文件时执行定向删除，拒绝目录与非快捷方式文件。
func removeShortcutFile(path string) {
	path = strings.TrimSpace(path)
	if path == "" || !strings.EqualFold(filepath.Ext(path), ".lnk") {
		return
	}
	st, err := os.Lstat(path)
	if err != nil || !st.Mode().IsRegular() {
		return
	}
	_ = os.Remove(path)
}

// mergeUniquePaths 大小写不敏感地合并路径列表，保留原有顺序。
func mergeUniquePaths(groups ...[]string) []string {
	var out []string
	for _, g := range groups {
		for _, item := range g {
			item = strings.TrimSpace(item)
			if item == "" {
				continue
			}
			clean := cleanWinPath(item)
			if slices.ContainsFunc(out, func(existing string) bool {
				return strings.EqualFold(existing, clean)
			}) {
				continue
			}
			out = append(out, clean)
		}
	}
	return out
}

// isSafePurgeDir 判断自定义数据目录是否允许递归删除：
// 拒绝空路径、相对路径、磁盘根目录、系统/用户敏感目录及其任意祖先目录。
func isSafePurgeDir(dir string, protected []string) bool {
	dir = strings.TrimSpace(dir)
	if dir == "" || !isAbsPath(dir) {
		return false
	}
	clean := cleanWinPath(dir)
	if isRootPath(clean) {
		return false
	}
	for _, p := range protected {
		p = strings.TrimSpace(p)
		if p == "" {
			continue
		}
		cp := cleanWinPath(p)
		if samePathNormalized(clean, cp) || isAncestorPath(clean, cp) {
			return false
		}
	}
	return true
}

func isAbsPath(p string) bool {
	if filepath.IsAbs(p) {
		return true
	}
	// 跨平台单测（Linux 下校验 Windows 盘符路径，如 C:\foo 或 \\server\share\dir）。
	if len(p) >= 3 && isASCIIAlpha(p[0]) && p[1] == ':' && (p[2] == '\\' || p[2] == '/') {
		return true
	}
	if strings.HasPrefix(p, `\\`) {
		return true
	}
	return false
}

func isASCIIAlpha(b byte) bool {
	return (b >= 'a' && b <= 'z') || (b >= 'A' && b <= 'Z')
}

func stripVolumePrefix(p string) string {
	if len(p) >= 2 && isASCIIAlpha(p[0]) && p[1] == ':' {
		return p[2:]
	}
	if v := filepath.VolumeName(p); v != "" {
		return strings.TrimPrefix(p, v)
	}
	return p
}

func cleanWinPath(p string) string {
	cleaned := filepath.Clean(p)
	// 在非 Windows 平台上测试 Windows 路径时规整反斜杠尾部。
	if len(cleaned) > 3 && isASCIIAlpha(cleaned[0]) && cleaned[1] == ':' {
		cleaned = strings.TrimRight(cleaned, `\/`)
	}
	return cleaned
}

func isRootPath(clean string) bool {
	if clean == "/" || clean == `\` || clean == "." {
		return true
	}
	if len(clean) == 2 && isASCIIAlpha(clean[0]) && clean[1] == ':' {
		return true
	}
	if len(clean) == 3 && isASCIIAlpha(clean[0]) && clean[1] == ':' && (clean[2] == '\\' || clean[2] == '/') {
		return true
	}
	if vol := filepath.VolumeName(clean); vol != "" {
		rest := strings.TrimPrefix(clean, vol)
		if rest == "" || rest == `\` || rest == `/` {
			return true
		}
	}
	// UNC 根路径（\\server 或 \\server\share）
	if strings.HasPrefix(clean, `\\`) {
		parts := strings.Split(strings.Trim(clean, `\`), `\`)
		if len(parts) <= 2 {
			return true
		}
	}
	return false
}

func samePathNormalized(a, b string) bool {
	if a == "" || b == "" {
		return false
	}
	na := strings.ToLower(strings.TrimRight(strings.ReplaceAll(cleanWinPath(a), `/`, `\`), `\`))
	nb := strings.ToLower(strings.TrimRight(strings.ReplaceAll(cleanWinPath(b), `/`, `\`), `\`))
	return na == nb
}

// isAncestorPath 判断 candidate 是否是 target 的祖先目录（不含相等）。
func isAncestorPath(candidate, target string) bool {
	nc := strings.ToLower(strings.TrimRight(strings.ReplaceAll(cleanWinPath(candidate), `/`, `\`), `\`))
	nt := strings.ToLower(strings.TrimRight(strings.ReplaceAll(cleanWinPath(target), `/`, `\`), `\`))
	if nc == "" || nt == "" || len(nc) >= len(nt) {
		return false
	}
	return strings.HasPrefix(nt, nc+`\`)
}
