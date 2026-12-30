"""One public source snapshot per dataset, byte-identical copies for native apps.

Only public data tracked by this repository is handled here. No network or
student credentials are needed to verify the copies.
"""
import argparse
import json
import os
from pathlib import Path
import tempfile


ROOT = Path(__file__).resolve().parents[1]
ANDROID = Path("android/app/src/main/assets")
GO = Path("core/academic")
IOS = Path("ios/BetterHRBUST/Resources")
SNAPSHOT_COPIES = {
    "resources.json": (ANDROID, GO, IOS),
    "teaching-process.json": (ANDROID, GO, IOS),
    # Android's calendar counterpart is generated Kotlin, not a JSON resource.
    "school-calendar.json": (GO, IOS),
}


def snapshot_paths(root, name):
    return tuple(root / directory / name
                 for directory in (Path("shared"), *SNAPSHOT_COPIES[name]))


def publish_snapshot(root, name, content):
    """Write only changed copies; perform each replacement atomically.

    Stage all temporary files before replacing any target, so a write failure
    (e.g. a full disk) while staging leaves every previous copy intact.
    """
    raw = content.encode("utf-8") if isinstance(content, str) else content
    json.loads(raw)
    pending = []
    try:
        for target in snapshot_paths(root, name):
            if target.is_file() and target.read_bytes() == raw:
                continue
            target.parent.mkdir(parents=True, exist_ok=True)
            mode = (target.stat().st_mode & 0o777) if target.exists() else 0o644
            with tempfile.NamedTemporaryFile(dir=target.parent, prefix=f".{name}.", delete=False) as tmp:
                temporary = Path(tmp.name)
                pending.append((temporary, target))
                tmp.write(raw)
            temporary.chmod(mode)
        for temporary, target in pending:
            os.replace(temporary, target)
        return [target for _, target in pending]
    finally:
        for temporary, _ in pending:
            temporary.unlink(missing_ok=True)


def check_snapshots(root):
    errors = []
    for name in SNAPSHOT_COPIES:
        canonical, *copies = snapshot_paths(root, name)
        try:
            raw = canonical.read_bytes()
            json.loads(raw)
        except (OSError, ValueError) as error:
            errors.append(f"{canonical.relative_to(root)}: 无法读取有效 JSON ({error})")
            continue
        for copy in copies:
            if not copy.is_file() or copy.read_bytes() != raw:
                errors.append(f"{copy.relative_to(root)} 与 {canonical.relative_to(root)} 不一致")
    return errors


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="核对公开 JSON 快照与各端内嵌副本")
    parser.add_argument("--check", action="store_true", required=True, help="只读核验，不改写文件")
    parser.parse_args()
    errors = check_snapshots(ROOT)
    if errors:
        for error in errors:
            print(error)
        raise SystemExit(1)
    print("公开 JSON 快照：Web / Go / Android（资料及进程）/ iOS 副本一致")
