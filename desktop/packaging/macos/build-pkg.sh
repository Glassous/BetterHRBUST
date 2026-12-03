#!/usr/bin/env bash
# macOS 发布整合脚本：
#   1. 将 BetterHRBUSTCLI / BetterHRBUSTTUI 嵌入 BetterHRBUST.app/Contents/Helpers/ 并重新 ad-hoc 签名
#   2. 生成整合后的 .app.zip 与 .dmg
#   3. 通过 pkgbuild + productbuild 生成带安装范围（「当前用户 / 全部用户」）及 CLI/TUI 可选组件的 .pkg 安装包
set -euo pipefail

APP_BUNDLE="${1:?用法: build-pkg.sh <BetterHRBUST.app> <CLI_BIN> <TUI_BIN> <APP_VERSION> <PKG_VERSION> <ARCH> <OUT_DIR>}"
CLI_BIN="${2:?缺少 CLI_BIN}"
TUI_BIN="${3:?缺少 TUI_BIN}"
APP_VERSION="${4:?缺少 APP_VERSION}"
PKG_VERSION="${5:?缺少 PKG_VERSION}"
ARCH="${6:?缺少 ARCH (arm64|amd64)}"
OUT_DIR="${7:?缺少 OUT_DIR}"
SIGN_IDENTITY="${SIGN_IDENTITY:--}"

SCRIPT_DIR="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
HELPERS_DIR="${APP_BUNDLE}/Contents/Helpers"

mkdir -p "$HELPERS_DIR" "$OUT_DIR"
cp "$CLI_BIN" "${HELPERS_DIR}/BetterHRBUSTCLI"
cp "$TUI_BIN" "${HELPERS_DIR}/BetterHRBUSTTUI"
chmod 755 "${HELPERS_DIR}/BetterHRBUSTCLI" "${HELPERS_DIR}/BetterHRBUSTTUI"

# 先签内嵌命令行二进制，再整体重签 .app bundle
codesign --force --sign "$SIGN_IDENTITY" "${HELPERS_DIR}/BetterHRBUSTCLI"
codesign --force --sign "$SIGN_IDENTITY" "${HELPERS_DIR}/BetterHRBUSTTUI"
codesign --force --deep --sign "$SIGN_IDENTITY" "$APP_BUNDLE"

APP_ZIP="${OUT_DIR}/BetterHRBUST-${PKG_VERSION}-native-darwin-${ARCH}.app.zip"
ditto -c -k --sequesterRsrc --keepParent "$APP_BUNDLE" "$APP_ZIP"

# 创建含 BetterHRBUST.app 与 Applications 快捷方式的 DMG（失败仅警告，保持与免公证流水线一致）
DMG_OUT="${OUT_DIR}/BetterHRBUST-${PKG_VERSION}-native-darwin-${ARCH}.dmg"
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

DMG_STAGE="${WORK_DIR}/dmg-stage"
mkdir -p "$DMG_STAGE"
cp -R "$APP_BUNDLE" "${DMG_STAGE}/BetterHRBUST.app"
ln -s /Applications "${DMG_STAGE}/Applications"
if ! hdiutil create -volname "BetterHRBUST" -srcfolder "$DMG_STAGE" -ov -format UDZO "$DMG_OUT"; then
  echo "::warning::DMG 生成失败，跳过 ${DMG_OUT}"
  rm -f "$DMG_OUT"
fi

# 构建 Component .pkg（desktop.pkg + cli.pkg + tui.pkg）
HOST_ARCH="arm64"
if [ "$ARCH" = "amd64" ]; then
  HOST_ARCH="x86_64"
fi

PKG_WORK="${WORK_DIR}/pkg"
mkdir -p "${PKG_WORK}/cli-scripts" "${PKG_WORK}/tui-scripts"

# 生成禁止重定位的 ComponentPlist，防止 Installer 误升级系统任意位置的旧 .app
DESKTOP_STAGE="${PKG_WORK}/desktop-root"
mkdir -p "$DESKTOP_STAGE"
cp -R "$APP_BUNDLE" "${DESKTOP_STAGE}/BetterHRBUST.app"

COMP_PLIST="${PKG_WORK}/component.plist"
pkgbuild --analyze --root "$DESKTOP_STAGE" "$COMP_PLIST" >/dev/null
/usr/libexec/PlistBuddy -c "Set :0:BundleIsRelocatable false" "$COMP_PLIST" 2>/dev/null || true

pkgbuild \
  --root "$DESKTOP_STAGE" \
  --component-plist "$COMP_PLIST" \
  --identifier "edu.hrbust.betterhrbust.desktop.pkg" \
  --version "$PKG_VERSION" \
  --install-location "/Applications" \
  "${PKG_WORK}/desktop.pkg"

write_helper_postinstall() {
  script_path="$1"
  bin_name="$2"
  alias_name="$3"
  cat > "$script_path" <<EOF
#!/bin/sh
set -eu
if [ -x "/Applications/BetterHRBUST.app/Contents/Helpers/${bin_name}" ] && { [ "\$(id -u)" -eq 0 ] || [ -w "/usr/local/bin" ]; }; then
  mkdir -p /usr/local/bin
  ln -sf "/Applications/BetterHRBUST.app/Contents/Helpers/${bin_name}" "/usr/local/bin/${bin_name}"
  ln -sf "/Applications/BetterHRBUST.app/Contents/Helpers/${bin_name}" "/usr/local/bin/${alias_name}"
elif [ -n "\${HOME:-}" ] && [ -x "\$HOME/Applications/BetterHRBUST.app/Contents/Helpers/${bin_name}" ]; then
  mkdir -p "\$HOME/.local/bin"
  ln -sf "\$HOME/Applications/BetterHRBUST.app/Contents/Helpers/${bin_name}" "\$HOME/.local/bin/${bin_name}"
  ln -sf "\$HOME/Applications/BetterHRBUST.app/Contents/Helpers/${bin_name}" "\$HOME/.local/bin/${alias_name}"
fi
EOF
  chmod 755 "$script_path"
}

write_helper_postinstall "${PKG_WORK}/cli-scripts/postinstall" "BetterHRBUSTCLI" "betterhrbust-cli"
write_helper_postinstall "${PKG_WORK}/tui-scripts/postinstall" "BetterHRBUSTTUI" "betterhrbust-tui"

pkgbuild \
  --nopayload \
  --scripts "${PKG_WORK}/cli-scripts" \
  --identifier "edu.hrbust.betterhrbust.cli.pkg" \
  --version "$PKG_VERSION" \
  "${PKG_WORK}/cli.pkg"

pkgbuild \
  --nopayload \
  --scripts "${PKG_WORK}/tui-scripts" \
  --identifier "edu.hrbust.betterhrbust.tui.pkg" \
  --version "$PKG_VERSION" \
  "${PKG_WORK}/tui.pkg"

DIST_XML="${PKG_WORK}/distribution.xml"
sed \
  -e "s/__HOST_ARCH__/${HOST_ARCH}/g" \
  -e "s/__VERSION__/${PKG_VERSION}/g" \
  "${SCRIPT_DIR}/distribution.xml" > "$DIST_XML"

PKG_OUT="${OUT_DIR}/BetterHRBUST-${PKG_VERSION}-native-darwin-${ARCH}.pkg"
productbuild \
  --distribution "$DIST_XML" \
  --package-path "$PKG_WORK" \
  "$PKG_OUT"

codesign -dv --verbose=2 "$APP_BUNDLE" 2>&1 || true
