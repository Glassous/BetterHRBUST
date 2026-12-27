"""
将超级岛素材精准裁切为纯圆角透明 PNG（彻底去除背后的手机壁纸与非应用区域）。
"""
import os
import numpy as np
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
REPO = os.path.dirname(ROOT)
SRC_DIR = os.path.join(REPO, "poster", "public")
OUT_DIR = os.path.join(ROOT, "assets", "screens", "island")
os.makedirs(OUT_DIR, exist_ok=True)


def crop_dark_rounded_box(src_path, out_path, radius_ratio=0.5, pad=4, dark_thresh=75, min_row_frac=0.25):
    im = Image.open(src_path).convert("RGBA")
    arr = np.array(im)
    lum = 0.299 * arr[:, :, 0] + 0.587 * arr[:, :, 1] + 0.114 * arr[:, :, 2]
    # 找出深色超级岛卡片/胶囊主体区域
    dark = lum < dark_thresh
    row_frac = dark.mean(axis=1)
    ys = np.where(row_frac > min_row_frac)[0]
    y0, y1 = int(ys[0]), int(ys[-1])
    sub = dark[y0 : y1 + 1, :]
    col_frac = sub.mean(axis=0)
    xs = np.where(col_frac > 0.35)[0]
    x0, x1 = int(xs[0]), int(xs[-1])

    # 内缩少量像素确保边缘完全落在深色卡内，绝不沾染外部壁纸
    x0 += pad
    y0 += pad
    x1 -= pad
    y1 -= pad

    cropped = im.crop((x0, y0, x1 + 1, y1 + 1))
    w, h = cropped.size
    radius = int(min(w, h) * radius_ratio)
    mask = Image.new("L", (w, h), 0)
    draw = ImageDraw.Draw(mask)
    draw.rounded_rectangle((0, 0, w - 1, h - 1), radius=radius, fill=255)
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    out.paste(cropped, (0, 0), mask)
    out.save(out_path)
    print(f"[island] cropped clean {os.path.basename(out_path)} -> {w}x{h} (from bbox {x0},{y0}..{x1},{y1})")


crop_dark_rounded_box(
    os.path.join(SRC_DIR, "island-capsule.jpg"),
    os.path.join(OUT_DIR, "island-capsule-clean.png"),
    radius_ratio=0.49,
    pad=3,
    dark_thresh=45,
    min_row_frac=0.20,
)
crop_dark_rounded_box(
    os.path.join(SRC_DIR, "island-expanded.jpg"),
    os.path.join(OUT_DIR, "island-expanded-clean.png"),
    radius_ratio=0.22,
    pad=6,
    dark_thresh=92,
    min_row_frac=0.65,
)

# 清理带壁纸的原 jpg，避免误引用
for stale in ["island-capsule.jpg", "island-countdown.jpg", "island-expanded.jpg"]:
    p = os.path.join(OUT_DIR, stale)
    if os.path.exists(p):
        os.remove(p)
