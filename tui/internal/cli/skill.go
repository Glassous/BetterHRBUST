package cli

import (
	_ "embed"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strings"
)

//go:embed SKILL.md
var embeddedSkillMD string

const (
	skillDirName  = "betterhrbust"
	skillFileName = "SKILL.md"
)

// SkillText 返回内嵌的 SKILL.md 原文。
func SkillText() string {
	return embeddedSkillMD
}

func runSkill(out *Printer, opts Options) int {
	if strings.TrimSpace(opts.Save) == "" {
		if opts.JSON {
			printJSON(out, map[string]any{
				"command": "skill",
				"ok":      true,
				"content": embeddedSkillMD,
			})
		} else {
			out.Write(embeddedSkillMD)
		}
		return 0
	}

	target := resolveSkillTarget(opts.Save)
	if err := writeSkill(target); err != nil {
		if opts.JSON {
			printJSON(out, map[string]any{
				"command": "skill",
				"ok":      false,
				"error": map[string]string{
					"code":    "WRITE_FAILED",
					"message": err.Error(),
				},
			})
		} else {
			out.Line(fmt.Sprintf("保存失败：%s", err.Error()))
		}
		return 1
	}

	if opts.JSON {
		printJSON(out, map[string]any{
			"command": "skill",
			"ok":      true,
			"path":    target,
		})
	} else {
		out.Line(fmt.Sprintf("SKILL 已保存：%s", target))
		out.Line("放到 AI 工具的技能目录（如 .codebuddy/skills、.claude/skills 或 .agents/skills）即可被识别。")
	}
	return 0
}

// resolveSkillTarget 解析 `--save <路径>`：
//   - 以 `.md` 结尾（忽略大小写）→ 视为目标文件路径
//   - 其余（含目录）→ 视为技能根目录，写入 `<路径>/betterhrbust/SKILL.md`
func resolveSkillTarget(target string) string {
	if strings.EqualFold(filepath.Ext(target), ".md") {
		return target
	}
	return filepath.Join(target, skillDirName, skillFileName)
}

func writeSkill(path string) error {
	parent := filepath.Dir(path)
	if err := os.MkdirAll(parent, 0o755); err != nil {
		return fmt.Errorf("无法创建目录 %s：%w", parent, err)
	}
	// 只覆盖本工具写出的 SKILL，防止误把 `--save` 指向用户自己的文档时静默覆盖。
	existing, err := os.ReadFile(path)
	if err == nil {
		text := string(existing)
		if text != embeddedSkillMD && !strings.Contains(text, "name: betterhrbust") {
			return fmt.Errorf("%s 已存在且不是 BetterHRBUST 的 SKILL，请换一个路径或先手动备份", path)
		}
	} else if !errors.Is(err, os.ErrNotExist) {
		return fmt.Errorf("无法检查 %s：%w", path, err)
	}

	if err := os.WriteFile(path, []byte(embeddedSkillMD), 0o644); err != nil {
		return fmt.Errorf("无法写入 %s：%w", path, err)
	}
	return nil
}
