// Command BetterHRBUSTCLI 是 BetterHRBUST 的终端命令行入口（与 BetterHRBUSTTUI 共用同一套查询、同步与交互界面实现）。
package main

import "github.com/Glassous/BetterHRBUST/tui/internal/cli"

func main() {
	cli.Main(cli.ModeCLI)
}

func run(args []string) int {
	return cli.Run(cli.ModeCLI, args)
}
