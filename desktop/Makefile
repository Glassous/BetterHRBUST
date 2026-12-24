# BetterHRBUST 纯 Go 原生桌面端 —— 构建、检查与本地预览
#
# 全部目标在 desktop/ 目录下执行。产物输出至 bin/ 或 dist/，不会污染仓库其他部分。

BINARY     := BetterHRBUST
VERSION    ?= $(shell git describe --tags --always --dirty 2>/dev/null || echo dev)
TARGET_OS  ?= $(shell go env GOOS)
TARGET_ARC ?= $(shell go env GOARCH)
LDFLAGS    := -s -w -X github.com/Glassous/BetterHRBUST/desktop/internal/version.Version=$(VERSION)
ifeq ($(TARGET_OS),windows)
	BIN_EXT := .exe
	LDFLAGS += -H windowsgui
else
	BIN_EXT :=
endif
GOFLAGS    := -trimpath
# 纯 Go 零 cgo 静态编译：Zero WebView，单文件零 CGO 依赖即可跨平台构建与运行。
export CGO_ENABLED := 0

.PHONY: all build bundle release-bundle release-matrix test check fmt vet demo clean help

all: check build

## build: 构建本机原生桌面二进制到 bin/
build:
	@mkdir -p bin
	GOOS=$(TARGET_OS) GOARCH=$(TARGET_ARC) go build $(GOFLAGS) -ldflags "$(LDFLAGS)" -o bin/$(BINARY)$(BIN_EXT) ./cmd/betterhrbust
	@echo "已生成 bin/$(BINARY)$(BIN_EXT)（版本 $(VERSION)）"

## bundle: 使用 mygo 打包本机应用（含 icon.png 与桌面清单）到 dist/
bundle:
	MYGO_LDFLAGS="-X github.com/Glassous/BetterHRBUST/desktop/internal/version.Version=$(VERSION)" \
		go tool mygo build -skip-installer -skip-dmg -version "$(VERSION)"

## release-bundle: 打包含 CLI 与 TUI 的本机发布产物到 release-out/（Linux / macOS）
release-bundle:
	@set -e; \
	pkg_ver="$$(echo "$(VERSION)" | sed -E 's/^native-v?//; s/^v//')"; \
	if ! echo "$$pkg_ver" | grep -qE '^[0-9]'; then pkg_ver="0.0.0-dev"; fi; \
	MYGO_LDFLAGS="-X github.com/Glassous/BetterHRBUST/desktop/internal/version.Version=$(VERSION)" \
		go tool mygo build -platform "$(TARGET_OS)/$(TARGET_ARC)" -sign "-" -skip-notarize -skip-dmg -version "$$pkg_ver"; \
	if [ "$(TARGET_OS)" = "linux" ]; then \
		mkdir -p "dist/linux-$(TARGET_ARC)" release-out; \
		(cd ../tui && GOOS=linux GOARCH="$(TARGET_ARC)" go build -trimpath -ldflags "-s -w -X github.com/Glassous/BetterHRBUST/tui/internal/version.Version=$(VERSION)" -o "../desktop/dist/linux-$(TARGET_ARC)/BetterHRBUSTCLI" ./cmd/betterhrbust-cli); \
		cp "dist/linux-$(TARGET_ARC)/BetterHRBUSTCLI" "dist/linux-$(TARGET_ARC)/BetterHRBUSTTUI"; \
		go run ./cmd/packlinux -stage "dist/linux-$(TARGET_ARC)" -cli "dist/linux-$(TARGET_ARC)/BetterHRBUSTCLI" -tui "dist/linux-$(TARGET_ARC)/BetterHRBUSTTUI" -install-script packaging/linux/install.sh -version "$$pkg_ver" -arch "$(TARGET_ARC)" -out release-out; \
		echo "Linux 整合产物位于 release-out/"; \
	elif [ "$(TARGET_OS)" = "darwin" ]; then \
		src="dist/darwin-$(TARGET_ARC)"; \
		mkdir -p "$$src" release-out; \
		(cd ../tui && GOOS=darwin GOARCH="$(TARGET_ARC)" go build -trimpath -ldflags "-s -w -X github.com/Glassous/BetterHRBUST/tui/internal/version.Version=$(VERSION)" -o "../desktop/$$src/BetterHRBUSTCLI" ./cmd/betterhrbust-cli); \
		(cd ../tui && GOOS=darwin GOARCH="$(TARGET_ARC)" go build -trimpath -ldflags "-s -w -X github.com/Glassous/BetterHRBUST/tui/internal/version.Version=$(VERSION)" -o "../desktop/$$src/BetterHRBUSTTUI" ./cmd/betterhrbust-tui); \
		./packaging/macos/build-pkg.sh "$$src/BetterHRBUST.app" "$$src/BetterHRBUSTCLI" "$$src/BetterHRBUSTTUI" "$(VERSION)" "$$pkg_ver" "$(TARGET_ARC)" release-out; \
		echo "macOS 整合产物位于 release-out/"; \
	else \
		echo "请使用 packaging/windows/build-installer.ps1 打包 Windows"; \
	fi

## release-matrix: 五目标纯 Go 交叉编译验证到 dist/matrix/
release-matrix:
	@mkdir -p dist/matrix
	@for target in windows/amd64 linux/amd64 linux/arm64 darwin/amd64 darwin/arm64; do \
		os=$${target%/*}; arch=$${target#*/}; \
		out=dist/matrix/$(BINARY)-$(VERSION)-$$os-$$arch; \
		flags="$(LDFLAGS)"; \
		if [ "$$os" = "windows" ]; then out=$$out.exe; flags="$$flags -H windowsgui"; fi; \
		echo "构建 $$os/$$arch → $$out"; \
		GOOS=$$os GOARCH=$$arch go build $(GOFLAGS) -ldflags "$$flags" \
			-o $$out ./cmd/betterhrbust || exit 1; \
	done
	@echo "五目标产物位于 dist/matrix/"

## test: 运行全部单元测试
test:
	go test -count=1 ./...

## check: gofmt + go vet + mygo vet + go test，与 CI 门禁一致
check: fmt vet test

## fmt: 检查格式（不通过时列出文件并失败，不自动改写）
fmt:
	@unformatted=$$(gofmt -l .); \
	if [ -n "$$unformatted" ]; then \
		echo "以下文件未格式化，请执行 gofmt -w . ："; \
		echo "$$unformatted"; \
		exit 1; \
	fi
	@echo "gofmt 通过"

## vet: 静态检查（含 Go vet 与 mygo ui vet）
vet:
	go vet ./...
	go tool mygo vet

## demo: 加载共享夹具 offline 启动桌面端预览（无需真实教务登录）
demo: build
	@demo_dir="$$(mktemp -d)"; \
	trap 'rm -rf "$$demo_dir"' EXIT; \
	cp ../shared/parity/fixtures/storage-full.json "$$demo_dir/storage.json"; \
	echo "夹具数据目录：$$demo_dir"; \
	echo "固定答案：GPA 2.40 · 加权 74.00 · 已获 3/5 学分 · 挂科 1 门 · 学位绩点 3.00 · 第 11 教学周"; \
	BETTERHRBUST_DATA_DIR="$$demo_dir" BETTERHRBUST_TUI_CONFIG="$$demo_dir/config.json" ./bin/$(BINARY)$(BIN_EXT)

## clean: 清理构建产物
clean:
	rm -rf bin dist .mygo

## help: 显示可用目标
help:
	@grep -E '^## ' $(MAKEFILE_LIST) | sed 's/^## /  /'
