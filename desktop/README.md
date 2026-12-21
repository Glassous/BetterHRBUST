# BetterHRBUST 桌面端（mygo + MD3E）

纯 Go 原生桌面客户端，覆盖 **Windows / macOS / Linux**。界面由 [mygo](https://github.com/egoist/mygo) 绘制；教务请求走 Go；本地数据与 TUI/CLI 共用 `storage.json`。

## 前置条件

- Go（版本见 `desktop/go.mod`）
- `CGO_ENABLED=0`（默认 Makefile / CI 已设置）
- macOS 还需 Xcode Command Line Tools（`codesign` / `pkgbuild` / `hdiutil`）；首次可运行 `go tool mygo doctor`

## 开发构建与运行

在 `desktop/` 目录：

```bash
# 检查（gofmt + go vet + mygo vet + 单元测试）
make check

# 本机二进制（不打 .app）
make build
./bin/BetterHRBUST

# mygo 打包当前平台（macOS 得到 BetterHRBUST.app）
make bundle
open dist/darwin-arm64/BetterHRBUST.app   # Apple Silicon 示例路径

# 离线夹具预览（无需真实教务登录）
make demo
```

环境变量：

| 变量 | 作用 |
| --- | --- |
| `BETTERHRBUST_DATA_DIR` | 覆盖数据目录（默认 macOS 为 `~/Library/Application Support/edu.hrbust.betterhrbust`） |
| `BETTERHRBUST_TUI_CONFIG` | 覆盖 TUI/桌面共享配置路径 |
| `MYGO_LDFLAGS` | 追加给 mygo 的 `-ldflags`（版本注入等） |

## macOS 发布打包

生成带 CLI/TUI Helpers 的 `.app.zip` / `.dmg` / `.pkg`：

```bash
cd desktop
make release-bundle VERSION=2.1.1
# 产物在 release-out/：
#   BetterHRBUST-<ver>-macos-arm64.app.zip
#   BetterHRBUST-<ver>-macos-arm64.dmg
#   BetterHRBUST-<ver>-macos-arm64.pkg
```

等价手工步骤：

```bash
export MYGO_LDFLAGS="-X github.com/Glassous/BetterHRBUST/desktop/internal/version.Version=2.1.1"
go tool mygo build -platform darwin/arm64 -sign "-" -skip-notarize -skip-dmg -version 2.1.1

# 构建同架构 CLI / TUI
(cd ../tui && GOOS=darwin GOARCH=arm64 go build -trimpath -ldflags "-s -w -X github.com/Glassous/BetterHRBUST/tui/internal/version.Version=2.1.1" -o ../desktop/dist/darwin-arm64/BetterHRBUSTCLI ./cmd/betterhrbust-cli)
(cd ../tui && GOOS=darwin GOARCH=arm64 go build -trimpath -ldflags "-s -w -X github.com/Glassous/BetterHRBUST/tui/internal/version.Version=2.1.1" -o ../desktop/dist/darwin-arm64/BetterHRBUSTTUI ./cmd/betterhrbust-tui)

./packaging/macos/build-pkg.sh \
  dist/darwin-arm64/BetterHRBUST.app \
  dist/darwin-arm64/BetterHRBUSTCLI \
  dist/darwin-arm64/BetterHRBUSTTUI \
  2.1.1 2.1.1 arm64 release-out
```

`.pkg` 支持「仅为我安装 / 为全部用户安装」，并可勾选把 CLI、TUI 链入 PATH。

### 签名与公证

- CI 与本地默认使用 **ad-hoc** 签名（`-sign "-"`），可在本机构建机运行。
- 分发给其他 Mac 时，请在 `mygo.json` 的 `macos.signingIdentity`（或 `go tool mygo build -sign "..."`）填入 **Developer ID Application**，并按需开启 `macos.notarize`；未公证包首次打开可能被 Gatekeeper 拦截，可用：

```bash
xattr -dr com.apple.quarantine /Applications/BetterHRBUST.app
```

### URL Scheme

`mygo.json` 声明了 `urlSchemes: ["betterhrbust"]`，打包进 `Info.plist` 的 `CFBundleURLTypes`。浏览器唤起 `betterhrbust://…` 时由 `App.OnOpenURL` 进入 OAuth / 深链流程。

## Windows / Linux（勿回归）

```powershell
# Windows 安装包 + 便携包
powershell -File .\packaging\windows\build-installer.ps1 `
  -AppVersion 2.1.1 -PackageVersion 2.1.1 -Arch amd64
```

```bash
# Linux deb / rpm（也可 make release-bundle）
MYGO_LDFLAGS="-X github.com/Glassous/BetterHRBUST/desktop/internal/version.Version=2.1.1" \
  go tool mygo build -platform linux/amd64 -version 2.1.1
```

Linux 保持 `linux.webview: false`，外链走系统浏览器；Windows / macOS 优先应用内 WebView。

## CI

`.github/workflows/build-desktop-native.yml` 在 push / PR / `workflow_dispatch` 时构建 Windows、Linux 与 macOS arm64，并汇总为 `BetterHRBUST-<版本>-desktop-all.zip` Actions 产物。
