#!/bin/sh
# BetterHRBUST Linux 安装 / 卸载脚本
# 支持「当前用户 (~/.local)」或「全部用户 (/opt + /usr/local/bin)」，以及按需选择 BetterHRBUSTCLI / BetterHRBUSTTUI。
set -eu

SCOPE=""
WITH_CLI=""
WITH_TUI=""
UNINSTALL="0"
ASSUME_YES="0"
SCRIPT_DIR="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"

usage() {
  cat <<'EOF'
BetterHRBUST Linux 安装脚本

用法：
  sh install.sh [选项]

选项：
  --user            仅为当前用户安装到 ~/.local（默认，无需 sudo）
  --all-users       为所有用户安装到 /opt/betterhrbust 与 /usr/local/bin（需要 root/sudo）
  --with-cli        同时安装命令行工具 BetterHRBUSTCLI（默认开启）
  --without-cli     不安装 BetterHRBUSTCLI
  --with-tui        同时安装终端界面 BetterHRBUSTTUI（默认开启）
  --without-tui     不安装 BetterHRBUSTTUI
  --uninstall       卸载对应作用域的 BetterHRBUST 及命令行软链
  -y, --yes         非交互模式，不询问直接按选项或默认执行
  -h, --help        显示本帮助
EOF
}

while [ "$#" -gt 0 ]; do
  case "$1" in
    --user) SCOPE="user" ;;
    --all-users|--system) SCOPE="all" ;;
    --with-cli) WITH_CLI="1" ;;
    --without-cli) WITH_CLI="0" ;;
    --with-tui) WITH_TUI="1" ;;
    --without-tui) WITH_TUI="0" ;;
    --uninstall) UNINSTALL="1" ;;
    -y|--yes) ASSUME_YES="1" ;;
    -h|--help) usage; exit 0 ;;
    *)
      printf '未知参数：%s\n' "$1" >&2
      usage >&2
      exit 2
      ;;
  esac
  shift
done

prompt_yes_no() {
  prompt_label="$1"
  default_val="$2"
  if [ "$default_val" = "1" ]; then
    hint="Y/n"
  else
    hint="y/N"
  fi
  printf '%s [%s]: ' "$prompt_label" "$hint"
  IFS= read -r answer || answer=""
  case "$answer" in
    "") printf '%s\n' "$default_val" ;;
    [Yy]|[Yy][Ee][Ss]) printf '1\n' ;;
    [Nn]|[Nn][Oo]) printf '0\n' ;;
    *) printf '%s\n' "$default_val" ;;
  esac
}

if [ -t 0 ] && [ "$ASSUME_YES" = "0" ]; then
  if [ -z "$SCOPE" ]; then
    printf '请选择安装范围：\n'
    printf '  1) 给我安装（仅当前用户 ~/.local，推荐，无需 root）\n'
    printf '  2) 给全部用户安装（/opt/betterhrbust 与 /usr/local/bin，需要管理员权限）\n'
    printf '输入编号 [1]: '
    IFS= read -r choice || choice="1"
    case "$choice" in
      2) SCOPE="all" ;;
      *) SCOPE="user" ;;
    esac
  fi

  if [ "$UNINSTALL" = "0" ]; then
    if [ -z "$WITH_CLI" ]; then
      WITH_CLI="$(prompt_yes_no '安装命令行工具 BetterHRBUSTCLI？' 1)"
    fi
    if [ -z "$WITH_TUI" ]; then
      WITH_TUI="$(prompt_yes_no '安装终端界面 BetterHRBUSTTUI？' 1)"
    fi
  fi
fi

[ -n "$SCOPE" ] || SCOPE="user"
[ -n "$WITH_CLI" ] || WITH_CLI="1"
[ -n "$WITH_TUI" ] || WITH_TUI="1"

if [ "$SCOPE" = "all" ]; then
  if [ "$(id -u)" -ne 0 ]; then
    if command -v sudo >/dev/null 2>&1; then
      printf '全部用户安装需要管理员权限，正在调用 sudo...\n'
      args="--all-users"
      [ "$WITH_CLI" = "1" ] && args="$args --with-cli" || args="$args --without-cli"
      [ "$WITH_TUI" = "1" ] && args="$args --with-tui" || args="$args --without-tui"
      [ "$UNINSTALL" = "1" ] && args="$args --uninstall"
      [ "$ASSUME_YES" = "1" ] && args="$args --yes"
      # shellcheck disable=SC2086
      exec sudo sh "$0" $args
    else
      printf '错误：--all-users 需要 root 权限或 sudo。\n' >&2
      exit 1
    fi
  fi
  APP_DIR="/opt/betterhrbust"
  BIN_DIR="/usr/local/bin"
  SHARE_DIR="/usr/share"
else
  HOME_DIR="${HOME:?HOME 未设置}"
  XDG_DATA="${XDG_DATA_HOME:-$HOME_DIR/.local/share}"
  APP_DIR="$XDG_DATA/betterhrbust"
  BIN_DIR="$HOME_DIR/.local/bin"
  SHARE_DIR="$XDG_DATA"
fi

DESKTOP_FILE="$SHARE_DIR/applications/betterhrbust.desktop"
ICON_FILE="$SHARE_DIR/icons/hicolor/256x256/apps/betterhrbust.png"

remove_managed_link() {
  target_path="$1"
  if [ -L "$target_path" ]; then
    dest="$(readlink "$target_path" 2>/dev/null || true)"
    case "$dest" in
      "$APP_DIR"/*) rm -f "$target_path" ;;
    esac
  fi
}

if [ "$UNINSTALL" = "1" ]; then
  remove_managed_link "$BIN_DIR/betterhrbust"
  remove_managed_link "$BIN_DIR/BetterHRBUSTCLI"
  remove_managed_link "$BIN_DIR/betterhrbust-cli"
  remove_managed_link "$BIN_DIR/BetterHRBUSTTUI"
  remove_managed_link "$BIN_DIR/betterhrbust-tui"
  rm -f "$DESKTOP_FILE" "$ICON_FILE"
  rm -rf "$APP_DIR"
  command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database "$SHARE_DIR/applications" >/dev/null 2>&1 || true
  printf 'BetterHRBUST（%s 作用域）已卸载。\n' "$SCOPE"
  exit 0
fi

for required in betterhrbust betterhrbust.desktop betterhrbust.png; do
  if [ ! -f "$SCRIPT_DIR/$required" ]; then
    printf '错误：在 %s 中未找到 %s，请在解压后的发布目录内运行本脚本。\n' "$SCRIPT_DIR" "$required" >&2
    exit 1
  fi
done

if [ "$SCOPE" = "all" ]; then
  if command -v dpkg-query >/dev/null 2>&1 && dpkg-query -W -f='${Status}' better-hrbust 2>/dev/null | grep -q "install ok installed"; then
    printf '检测到旧版 Tauri DEB 包（better-hrbust），正在自动卸载（保留用户本地缓存）...\n'
    dpkg -r better-hrbust >/dev/null 2>&1 || true
  fi
  if command -v rpm >/dev/null 2>&1 && rpm -q better-hrbust >/dev/null 2>&1; then
    printf '检测到旧版 Tauri RPM 包（better-hrbust），正在自动卸载（保留用户本地缓存）...\n'
    rpm -e better-hrbust >/dev/null 2>&1 || true
  fi
fi
rm -f "$SHARE_DIR/applications/BetterHRBUST.desktop"

mkdir -p "$APP_DIR" "$BIN_DIR" "$(dirname "$DESKTOP_FILE")" "$(dirname "$ICON_FILE")"

cp "$SCRIPT_DIR/betterhrbust" "$APP_DIR/betterhrbust"
chmod 755 "$APP_DIR/betterhrbust"
ln -sf "$APP_DIR/betterhrbust" "$BIN_DIR/betterhrbust"

cp "$SCRIPT_DIR/betterhrbust.png" "$ICON_FILE"
chmod 644 "$ICON_FILE"

awk -v exec_path="$APP_DIR/betterhrbust" '
  /^Exec=/ { print "Exec=" exec_path; next }
  { print }
' "$SCRIPT_DIR/betterhrbust.desktop" > "$DESKTOP_FILE"
chmod 644 "$DESKTOP_FILE"

if [ "$WITH_CLI" = "1" ] && [ -f "$SCRIPT_DIR/BetterHRBUSTCLI" ]; then
  cp "$SCRIPT_DIR/BetterHRBUSTCLI" "$APP_DIR/BetterHRBUSTCLI"
  chmod 755 "$APP_DIR/BetterHRBUSTCLI"
  ln -sf "$APP_DIR/BetterHRBUSTCLI" "$BIN_DIR/BetterHRBUSTCLI"
  ln -sf "$APP_DIR/BetterHRBUSTCLI" "$BIN_DIR/betterhrbust-cli"
else
  rm -f "$APP_DIR/BetterHRBUSTCLI"
  remove_managed_link "$BIN_DIR/BetterHRBUSTCLI"
  remove_managed_link "$BIN_DIR/betterhrbust-cli"
fi

if [ "$WITH_TUI" = "1" ] && [ -f "$SCRIPT_DIR/BetterHRBUSTTUI" ]; then
  rm -f "$APP_DIR/BetterHRBUSTTUI"
  if [ "$WITH_CLI" = "1" ] && [ "$SCRIPT_DIR/BetterHRBUSTCLI" -ef "$SCRIPT_DIR/BetterHRBUSTTUI" ] &&
     ln "$APP_DIR/BetterHRBUSTCLI" "$APP_DIR/BetterHRBUSTTUI" 2>/dev/null; then
    :
  else
    cp "$SCRIPT_DIR/BetterHRBUSTTUI" "$APP_DIR/BetterHRBUSTTUI"
  fi
  chmod 755 "$APP_DIR/BetterHRBUSTTUI"
  ln -sf "$APP_DIR/BetterHRBUSTTUI" "$BIN_DIR/BetterHRBUSTTUI"
  ln -sf "$APP_DIR/BetterHRBUSTTUI" "$BIN_DIR/betterhrbust-tui"
else
  rm -f "$APP_DIR/BetterHRBUSTTUI"
  remove_managed_link "$BIN_DIR/BetterHRBUSTTUI"
  remove_managed_link "$BIN_DIR/betterhrbust-tui"
fi

command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database "$SHARE_DIR/applications" >/dev/null 2>&1 || true
command -v gtk-update-icon-cache >/dev/null 2>&1 && gtk-update-icon-cache -f -t "$SHARE_DIR/icons/hicolor" >/dev/null 2>&1 || true

printf 'BetterHRBUST 安装完成（作用域：%s，目录：%s）。\n' "$SCOPE" "$APP_DIR"
[ "$WITH_CLI" = "1" ] && printf '  - CLI：%s/BetterHRBUSTCLI（别名 betterhrbust-cli）\n' "$BIN_DIR"
[ "$WITH_TUI" = "1" ] && printf '  - TUI：%s/BetterHRBUSTTUI（别名 betterhrbust-tui）\n' "$BIN_DIR"

case ":${PATH:-}:" in
  *":$BIN_DIR:"*) ;;
  *)
    printf '提示：%s 当前不在 PATH 中，可在 shell 配置中加入：\n' "$BIN_DIR"
    printf '  export PATH="%s:$PATH"\n' "$BIN_DIR"
    ;;
esac
