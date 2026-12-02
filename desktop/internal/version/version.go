// Package version 提供原生桌面端的版本号。
//
// 版本号在链接期通过 -ldflags 注入（见 Makefile 与原生桌面构建工作流）：
//
//	go build -ldflags "-X github.com/Glassous/BetterHRBUST/desktop/internal/version.Version=0.2.0"
//
// 未注入时回退为 "dev"；若通过 `go tool mygo build` 打包且 mygo 元信息提供了版本号，
// app 层会自动衔接读取 mygo.App.Version()。
package version

// Version 是语义化版本号；正式构建由构建脚本覆盖。
var Version = "dev"

// String 返回可直接展示的版本串。
func String() string {
	return Version
}
