// Command BetterHRBUSTTUI 是 BetterHRBUST 的终端界面入口（与 BetterHRBUSTCLI 共用同一套命令、查询与同步实现）。
package main

import "github.com/Glassous/BetterHRBUST/tui/internal/cli"

func main() {
	cli.Main(cli.ModeTUI)
}

func run(args []string) int {
	return cli.Run(cli.ModeTUI, args)
}
