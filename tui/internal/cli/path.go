package cli

import (
	"fmt"
	"os"
	"path/filepath"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/store"
)

// PathAction 表示 `path` 子命令的具体动作。
type PathAction string

const (
	PathPrint     PathAction = "print"
	PathInstall   PathAction = "install"
	PathUninstall PathAction = "uninstall"
)

// PathScope 表示 PATH 维护的作用域（自动判断 / 当前用户 / 本机全部用户）。
type PathScope string

const (
	ScopeAuto    PathScope = "auto"
	ScopeUser    PathScope = "user"
	ScopeMachine PathScope = "machine"
)

// PathOutcome 记录一次 PATH 维护操作的结果。
type PathOutcome struct {
	Changed bool
	Path    string
	Scope   PathScope
}

func normalizePathSegment(segment string) string {
	trimmed := strings.TrimSpace(segment)
	trimmed = strings.Trim(trimmed, `"`)
	trimmed = strings.TrimSpace(trimmed)
	trimmed = strings.TrimRight(trimmed, `\/`)
	return strings.ToLower(trimmed)
}

// MergePath 在分号分隔的 PATH 中追加 dir；若已存在或为空则 unchanged。
func MergePath(existing, dir string) (string, bool) {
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

// RemovePath 从分号分隔的 PATH 中移除所有匹配 dir 的段；不存在则 unchanged。
func RemovePath(existing, dir string) (string, bool) {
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

func runPath(out *Printer, opts Options) int {
	action := opts.PathAction
	if action == "" {
		action = PathPrint
	}
	scope := opts.PathScope
	if scope == "" {
		scope = ScopeAuto
	}

	dir := strings.TrimSpace(opts.Dir)
	if dir == "" {
		exe, err := os.Executable()
		if err != nil {
			if opts.JSON {
				printJSON(out, map[string]any{
					"command": "path",
					"ok":      false,
					"error": map[string]string{
						"code":    "PATH_FAILED",
						"message": "无法确定安装目录：请用 --dir 指定",
					},
				})
			} else {
				out.Line("无法确定安装目录：请用 --dir 指定")
			}
			return store.ExitError
		}
		dir = filepath.Dir(exe)
	}

	var (
		outcome PathOutcome
		err     error
	)
	switch action {
	case PathPrint:
		var current string
		var resolved PathScope
		current, resolved, err = currentPathForScope(scope)
		outcome = PathOutcome{Changed: false, Path: current, Scope: resolved}
	case PathInstall:
		outcome, err = installPathForScope(dir, scope)
	case PathUninstall:
		outcome, err = uninstallPathForScope(dir, scope)
	}

	if err != nil {
		if opts.JSON {
			printJSON(out, map[string]any{
				"command": "path",
				"ok":      false,
				"error": map[string]string{
					"code":    "PATH_FAILED",
					"message": err.Error(),
				},
			})
		} else {
			out.Line(fmt.Sprintf("PATH 操作失败：%s", err.Error()))
		}
		return store.ExitError
	}

	if opts.JSON {
		printJSON(out, map[string]any{
			"command": "path",
			"ok":      true,
			"data": map[string]any{
				"action":  string(action),
				"scope":   string(outcome.Scope),
				"dir":     dir,
				"changed": outcome.Changed,
				"path":    outcome.Path,
			},
		})
		return store.ExitOK
	}

	scopeLabel := pathScopeLabel(outcome.Scope)
	switch action {
	case PathPrint:
		out.Line(outcome.Path)
	case PathInstall:
		if outcome.Changed {
			out.Line(fmt.Sprintf("已把 %s 加入%s PATH（新开的终端生效）", dir, scopeLabel))
		} else {
			out.Line(fmt.Sprintf("%s 已在%s PATH 中，无需重复添加", dir, scopeLabel))
		}
	case PathUninstall:
		if outcome.Changed {
			out.Line(fmt.Sprintf("已从%s PATH 移除 %s", scopeLabel, dir))
		} else {
			out.Line(fmt.Sprintf("%s PATH 中没有 %s", scopeLabel, dir))
		}
	}
	return store.ExitOK
}

func pathScopeLabel(scope PathScope) string {
	switch scope {
	case ScopeMachine:
		return "系统"
	case ScopeUser:
		return "用户"
	default:
		return "当前"
	}
}
