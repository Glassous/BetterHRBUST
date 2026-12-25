#!/usr/bin/env python3
"""Capture BetterHRBUST iOS screenshots and walkthrough videos from simulators.

Uses demo data with the marketing banner hidden (`-screenshot`). Videos stay in
the local output directory and are never copied into the landing asset library.
"""

from __future__ import annotations

import argparse
import json
import os
import shutil
import signal
import subprocess
import sys
import time
from dataclasses import dataclass
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
IOS_DIR = REPO_ROOT / "ios"
LANDING_SHOTS = REPO_ROOT / "landing" / "public" / "screenshots"
DEFAULT_OUT = IOS_DIR / "capture-output"
BUNDLE_ID = "com.glassous.betterhrbust.ios"
APP_NAME = "BetterHRBUST.app"
BANNER_TEXT = "当前为演示数据"

FORMS = ("iphone", "ipad", "ipad-landscape", "duo-open", "duo-closed")
DEVICE_HUB_APP = Path("/Applications/Xcode-27.2.app/Contents/Applications/DeviceHub.app")
SCREENS = (
    ("login", None),
    ("dashboard", 1),
    ("timetable", 2),
    ("academic", 3),
    ("mine", 4),
)
THEMES = ("light", "dark")

LANDING_MAP = {
    ("iphone", "login"): "ios-login",
    ("iphone", "dashboard"): "ios-dashboard",
    ("iphone", "timetable"): "ios-timetable",
    ("iphone", "academic"): "ios-academic",
    ("iphone", "mine"): "ios-mine",
    ("ipad", "login"): "ios-ipad-login",
    ("ipad", "dashboard"): "ios-ipad-dashboard",
    ("ipad", "timetable"): "ios-ipad-timetable",
    ("ipad-landscape", "login"): "ios-ipad-landscape-login",
    ("ipad-landscape", "dashboard"): "ios-ipad-landscape-dashboard",
    ("ipad-landscape", "timetable"): "ios-ipad-landscape-timetable",
    ("duo-open", "login"): "ios-duo-open-login",
    ("duo-open", "dashboard"): "ios-duo-open-dashboard",
    ("duo-open", "timetable"): "ios-duo-open-timetable",
    ("duo-closed", "dashboard"): "ios-duo-closed-dashboard",
    ("duo-closed", "timetable"): "ios-duo-closed-timetable",
}


@dataclass(frozen=True)
class DeviceTarget:
    form: str
    name: str
    udid: str
    display: str | None = None
    mask_ignored: bool = False


def run(cmd: list[str], *, check: bool = True, capture: bool = True) -> subprocess.CompletedProcess[str]:
    return subprocess.run(cmd, check=check, text=True, capture_output=capture)


def which(name: str) -> str | None:
    return shutil.which(name)


def require_tools(*, need_axe: bool, need_ffmpeg: bool) -> None:
    missing = [name for name in ("xcrun", "xcodebuild") if which(name) is None]
    if need_axe and which("axe") is None:
        missing.append("axe")
    if need_ffmpeg and which("ffmpeg") is None:
        missing.append("ffmpeg")
    if missing:
        raise SystemExit(f"缺少工具: {', '.join(missing)}")


def simctl(*args: str, check: bool = True) -> subprocess.CompletedProcess[str]:
    return run(["xcrun", "simctl", *args], check=check)


def list_devices() -> list[dict]:
    payload = json.loads(simctl("list", "devices", "-j").stdout)
    devices = []
    for runtime, items in payload.get("devices", {}).items():
        for item in items:
            if item.get("isAvailable", True):
                devices.append({**item, "runtime": runtime})
    return devices


def find_device(names: tuple[str, ...]) -> dict:
    devices = list_devices()
    for name in names:
        matches = [d for d in devices if d.get("name") == name]
        booted = [d for d in matches if d.get("state") == "Booted"]
        if booted:
            return booted[0]
        if matches:
            return matches[0]
    available = ", ".join(sorted({d.get("name", "") for d in devices}))
    raise SystemExit(f"找不到模拟器 {names}。当前可用: {available}")


def boot(udid: str) -> None:
    state = next((d.get("state") for d in list_devices() if d.get("udid") == udid), None)
    if state != "Booted":
        simctl("boot", udid, check=False)
        simctl("bootstatus", udid, "-b")


def axe(*args: str, check: bool = True) -> subprocess.CompletedProcess[str]:
    return run(["axe", *args], check=check)


def duo_displays(udid: str) -> str:
    return axe("displays", "--udid", udid).stdout


def display_is_landscape(udid: str) -> bool:
    info = axe("displays", "--udid", udid).stdout
    active_line = next((line for line in info.splitlines() if line.strip().startswith("Active")), "")
    if "×" not in active_line:
        return False
    size = active_line.split("Active", 1)[1]
    dims = size.split("pt", 1)[0]
    parts = [p.strip() for p in dims.replace("inner", "").replace("outer", "").split("×")]
    try:
        width, height = float(parts[0].split()[-1]), float(parts[1].split()[0])
        return width > height
    except (IndexError, ValueError):
        return False


def open_device_hub() -> None:
    app = DEVICE_HUB_APP if DEVICE_HUB_APP.exists() else None
    if app is None:
        matches = sorted(Path("/Applications").glob("Xcode-*.app/Contents/Applications/DeviceHub.app"))
        if matches:
            app = matches[-1]
    if app is None:
        raise SystemExit("找不到 Device Hub，无法旋转 iPad 模拟器")
    subprocess.run(["open", str(app)], check=False)
    time.sleep(1.2)


def click_device_hub_rotate_left(device_name: str) -> None:
    escaped = device_name.replace("\\", "\\\\").replace('"', '\\"')
    script = f"""
tell application "DeviceHub" to activate
delay 0.3
tell application "System Events"
  tell process "DeviceHub"
    set frontmost to true
    set targetName to "{escaped}"
    try
      repeat with mi in menu items of menu 1 of menu bar item "Window" of menu bar 1
        try
          if name of mi starts with targetName then
            click mi
            exit repeat
          end if
        end try
      end repeat
    end try
    delay 0.4
    set elems to entire contents of window 1
    repeat with e in elems
      try
        if help of e is "Rotate Left" then
          click e
          return "ok"
        end if
      end try
    end repeat
    return "missing"
  end tell
end tell
"""
    proc = subprocess.run(["osascript", "-e", script], check=False, text=True, capture_output=True)
    if proc.returncode != 0 or "ok" not in (proc.stdout or ""):
        raise SystemExit(f"无法点击 Device Hub 的旋转按钮: {(proc.stderr or proc.stdout).strip()}")


def set_ipad_orientation(udid: str, landscape: bool, device_name: str) -> None:
    if display_is_landscape(udid) == landscape:
        return
    open_device_hub()
    for _ in range(4):
        click_device_hub_rotate_left(device_name)
        time.sleep(1.2)
        if display_is_landscape(udid) == landscape:
            return
    raise SystemExit(f"无法把 iPad 调整到{'横屏' if landscape else '竖屏'}")


def set_duo_posture(udid: str, opened: bool) -> None:
    axe("hinge", "set", "open" if opened else "closed", "--udid", udid)
    time.sleep(1.2)
    info = duo_displays(udid)
    want_landscape = opened
    for _ in range(3):
        active_line = next((line for line in info.splitlines() if line.strip().startswith("Active")), "")
        landscape = False
        if "×" in active_line:
            size = active_line.split("Active", 1)[1]
            dims = size.split("pt", 1)[0]
            parts = [p.strip() for p in dims.replace("inner", "").replace("outer", "").split("×")]
            try:
                width, height = float(parts[0].split()[-1]), float(parts[1].split()[0])
                landscape = width > height
            except (IndexError, ValueError):
                landscape = False
        if landscape == want_landscape:
            return
        axe("rotate", "left", "--udid", udid)
        time.sleep(1.0)
        info = duo_displays(udid)
    print(info)
    raise SystemExit(f"无法把 iPhone Duo 调整到{'展开横屏' if opened else '合上竖屏'}")


def resolve_targets(forms: list[str]) -> list[DeviceTarget]:
    iphone = find_device(("iPhone 27.2", "iPhone 17 Pro", "iPhone 16 Pro"))
    ipad = find_device(("iPad 27.2", "iPad Pro 13-inch (M5)", "iPad Pro 13-inch (M4)"))
    duo = find_device(("iPhone Duo",))
    catalog = {
        "iphone": DeviceTarget("iphone", iphone["name"], iphone["udid"]),
        "ipad": DeviceTarget("ipad", ipad["name"], ipad["udid"]),
        "ipad-landscape": DeviceTarget("ipad-landscape", ipad["name"], ipad["udid"]),
        "duo-open": DeviceTarget("duo-open", duo["name"], duo["udid"], display="3"),
        "duo-closed": DeviceTarget("duo-closed", duo["name"], duo["udid"], display="1", mask_ignored=True),
    }
    return [catalog[form] for form in forms]


def prepare_target(target: DeviceTarget) -> None:
    boot(target.udid)
    if target.form == "ipad":
        set_ipad_orientation(target.udid, landscape=False, device_name=target.name)
    elif target.form == "ipad-landscape":
        set_ipad_orientation(target.udid, landscape=True, device_name=target.name)
    elif target.form == "duo-open":
        set_duo_posture(target.udid, opened=True)
    elif target.form == "duo-closed":
        set_duo_posture(target.udid, opened=False)


def built_app_path(derived: Path) -> Path:
    return derived / "Build" / "Products" / "Debug-iphonesimulator" / APP_NAME


def build_app(derived: Path) -> Path:
    if which("xcodegen"):
        subprocess.run(["xcodegen", "generate"], cwd=IOS_DIR, check=True)
    cmd = [
        "xcodebuild",
        "-project",
        str(IOS_DIR / "BetterHRBUST.xcodeproj"),
        "-scheme",
        "BetterHRBUST",
        "-destination",
        "generic/platform=iOS Simulator",
        "-configuration",
        "Debug",
        "-derivedDataPath",
        str(derived),
        "CODE_SIGNING_ALLOWED=NO",
        "build",
    ]
    print(" ".join(cmd))
    proc = subprocess.run(cmd, cwd=IOS_DIR)
    if proc.returncode != 0:
        raise SystemExit("xcodebuild 失败")
    app = built_app_path(derived)
    if not app.exists():
        raise SystemExit(f"未找到构建产物 {app}")
    return app


def install_app(udid: str, app: Path) -> None:
    simctl("install", udid, str(app))


def set_appearance(udid: str, theme: str) -> None:
    simctl("ui", udid, "appearance", theme)


def wait_for_ui(udid: str, needles: tuple[str, ...], timeout: float = 12.0) -> None:
    deadline = time.time() + timeout
    last = ""
    while time.time() < deadline:
        last = describe_ui(udid)
        if any(needle in last for needle in needles):
            time.sleep(0.8)
            return
        time.sleep(0.4)
    raise SystemExit(f"等待界面超时: {needles}")


def launch(target: DeviceTarget, *args: str) -> None:
    simctl("terminate", target.udid, BUNDLE_ID, check=False)
    time.sleep(0.6)
    simctl("launch", target.udid, BUNDLE_ID, *args)
    wait_for_ui(target.udid, ("使用演示数据进入", "登录", "概览", "课表", "学业", "我的", "圣诞节"))


def screenshot(target: DeviceTarget, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    cmd = ["xcrun", "simctl", "io", target.udid, "screenshot"]
    if target.display:
        cmd.append(f"--display={target.display}")
    if target.mask_ignored:
        cmd.append("--mask=ignored")
    cmd.append(str(path))
    simctl_io = run(cmd)
    if simctl_io.returncode != 0:
        raise SystemExit(simctl_io.stderr or f"截图失败: {path}")
    print(f"captured {path}")


def describe_ui(udid: str) -> str:
    return axe("describe-ui", "--udid", udid).stdout


def assert_no_banner(target: DeviceTarget, context: str) -> None:
    ui = describe_ui(target.udid)
    if BANNER_TEXT in ui or "demo-banner" in ui:
        raise SystemExit(f"{target.form} {context} 仍显示演示数据横幅")


def walk_frames(node, label: str, hits: list[dict]) -> None:
    if isinstance(node, dict):
        if node.get("AXLabel") == label and node.get("frame"):
            hits.append(node["frame"])
        for value in node.values():
            walk_frames(value, label, hits)
    elif isinstance(node, list):
        for item in node:
            walk_frames(item, label, hits)


def tap_label(udid: str, label: str) -> None:
    tapped = axe("tap", "--label", label, "--udid", udid, check=False)
    if tapped.returncode == 0:
        return
    raw = describe_ui(udid)
    data = json.loads(raw[raw.find("[") :])
    hits: list[dict] = []
    walk_frames(data, label, hits)
    if not hits:
        raise SystemExit(f"找不到可点击控件: {label}")
    frame = sorted(hits, key=lambda item: (item.get("x", 0), item.get("y", 0)))[-1]
    x = frame["x"] + frame["width"] / 2
    y = frame["y"] + frame["height"] / 2
    axe("tap", "-x", f"{x:.1f}", "-y", f"{y:.1f}", "--udid", udid)


def capture_screenshots(targets: list[DeviceTarget], out_dir: Path, landing: bool) -> list[Path]:
    written: list[Path] = []
    for target in targets:
        prepare_target(target)
        for theme in THEMES:
            set_appearance(target.udid, theme)
            for screen, tab in SCREENS:
                args = ["-screenshot"]
                if screen == "login":
                    args.append("-login")
                else:
                    args.extend(["-skipGuide", "-tab", str(tab)])
                launch(target, *args)
                if screen != "login":
                    assert_no_banner(target, f"{screen}-{theme}")
                filename = f"{target.form}-{screen}-{theme}.png"
                path = out_dir / filename
                screenshot(target, path)
                written.append(path)
                if landing:
                    stem = LANDING_MAP.get((target.form, screen))
                    if stem:
                        dest = LANDING_SHOTS / f"{stem}-{theme}.png"
                        dest.parent.mkdir(parents=True, exist_ok=True)
                        shutil.copy2(path, dest)
                        print(f"landing {dest.name}")
    return written


def wait_recording(log_path: Path, proc: subprocess.Popen) -> None:
    for _ in range(40):
        if log_path.exists() and "Recording started" in log_path.read_text(errors="ignore"):
            return
        if proc.poll() is not None:
            break
        time.sleep(0.25)
    raise SystemExit(f"录屏未能开始: {log_path.read_text(errors='ignore') if log_path.exists() else 'no log'}")


def convert_mp4(src: Path, dest: Path) -> None:
    dest.parent.mkdir(parents=True, exist_ok=True)
    run(
        [
            "ffmpeg",
            "-y",
            "-i",
            str(src),
            "-c:v",
            "libx264",
            "-pix_fmt",
            "yuv420p",
            "-movflags",
            "+faststart",
            "-crf",
            "20",
            str(dest),
        ]
    )
    print(f"video {dest}")


def record_walkthrough(target: DeviceTarget, out_dir: Path) -> Path:
    prepare_target(target)
    set_appearance(target.udid, "light")
    launch(target, "-login", "-screenshot")
    raw = out_dir / f"{target.form}_walkthrough.mov"
    log = out_dir / f"{target.form}_record.log"
    mp4 = out_dir / f"{target.form}_walkthrough.mp4"
    if raw.exists():
        raw.unlink()
    cmd = ["xcrun", "simctl", "io", target.udid, "recordVideo", "--codec=h264", "--force"]
    if target.display:
        cmd.append(f"--display={target.display}")
    if target.mask_ignored:
        cmd.append("--mask=ignored")
    cmd.append(str(raw))
    log_file = log.open("w")
    proc = subprocess.Popen(cmd, stdout=log_file, stderr=subprocess.STDOUT)
    try:
        wait_recording(log, proc)
        time.sleep(2.0)
        tap_label(target.udid, "使用演示数据进入")
        time.sleep(3.2)
        assert_no_banner(target, "walkthrough-dashboard")
        for label, pause in (("课表", 3.0), ("学业", 2.8), ("我的", 2.8), ("AI", 2.8)):
            tap_label(target.udid, label)
            time.sleep(pause)
        close = axe("tap", "--label", "关闭", "--udid", target.udid, check=False)
        if close.returncode != 0:
            tap_label(target.udid, "概览")
        time.sleep(2.0)
        set_appearance(target.udid, "dark")
        time.sleep(1.6)
        tap_label(target.udid, "课表")
        time.sleep(2.8)
        tap_label(target.udid, "概览")
        time.sleep(2.2)
        assert_no_banner(target, "walkthrough-dark-dashboard")
    finally:
        proc.send_signal(signal.SIGINT)
        try:
            proc.wait(timeout=20)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.wait()
        log_file.close()
    convert_mp4(raw, mp4)
    return mp4


def parse_forms(value: str) -> list[str]:
    if value == "all":
        return list(FORMS)
    forms = [item.strip() for item in value.split(",") if item.strip()]
    unknown = [item for item in forms if item not in FORMS]
    if unknown:
        raise argparse.ArgumentTypeError(f"未知形态: {', '.join(unknown)}")
    return forms


def main() -> None:
    parser = argparse.ArgumentParser(description="采集 iPhone / iPad / iPhone Duo 的截图和录屏")
    parser.add_argument("mode", choices=("screenshots", "videos", "all"))
    parser.add_argument("--forms", type=parse_forms, default=list(FORMS), help="iphone,ipad,ipad-landscape,duo-open,duo-closed 或 all")
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT, help="本地输出目录，默认 ios/capture-output")
    parser.add_argument("--videos-out", type=Path, help="录屏输出目录，默认 <out>/videos")
    parser.add_argument("--landing", action="store_true", help="把精选截图复制到 landing/public/screenshots")
    parser.add_argument("--build", action="store_true", help="先编译并安装到目标模拟器")
    parser.add_argument("--app", type=Path, help="已构建的 BetterHRBUST.app 路径")
    parser.add_argument("--derived-data", type=Path, default=IOS_DIR / "DerivedData")
    args = parser.parse_args()

    require_tools(need_axe=True, need_ffmpeg=args.mode in ("videos", "all"))
    forms = args.forms if isinstance(args.forms, list) else parse_forms(args.forms)
    targets = resolve_targets(forms)
    shots_dir = args.out / "screenshots"
    videos_dir = args.videos_out or (args.out / "videos")
    shots_dir.mkdir(parents=True, exist_ok=True)
    videos_dir.mkdir(parents=True, exist_ok=True)

    app = args.app
    if args.build:
        app = build_app(args.derived_data)
    if app:
        installed = set()
        for target in targets:
            boot(target.udid)
            if target.udid not in installed:
                install_app(target.udid, app)
                installed.add(target.udid)

    if args.mode in ("screenshots", "all"):
        capture_screenshots(targets, shots_dir, landing=args.landing)
    if args.mode in ("videos", "all"):
        for target in targets:
            record_walkthrough(target, videos_dir)

    leftover_videos = list(LANDING_SHOTS.glob("*.mp4")) + list(LANDING_SHOTS.glob("*.mov"))
    if leftover_videos:
        raise SystemExit(f"landing 素材库出现视频文件: {leftover_videos}")
    print("done")


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as exc:
        sys.stderr.write(exc.stderr or str(exc))
        raise SystemExit(exc.returncode)
