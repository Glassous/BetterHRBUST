// Command BetterHRBUSTCLI 是 BetterHRBUST 的终端命令行入口（与 BetterHRBUSTTUI 共用同一套查询、同步与交互界面实现）。
package main

import (
	"os"
	"path/filepath"
	"strings"

	"github.com/Glassous/BetterHRBUST/tui/internal/cli"
)

func main() {
	cli.Main(entryMode(os.Args[0]))
}

// 安装包中的两个文件名共用一个二进制。单独构建的 CLI 仍默认进入命令行。
func entryMode(path string) cli.EntryMode {
	switch strings.ToLower(filepath.Base(path)) {
	case "betterhrbusttui.exe", "betterhrbusttui", "betterhrbust-tui":
		return cli.ModeTUI
	}
	return cli.ModeCLI
}

func run(args []string) int {
	return cli.Run(cli.ModeCLI, args)
}
