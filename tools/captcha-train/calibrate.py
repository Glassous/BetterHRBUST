"""从真实验证码样本反推 jcaptcha 合成器需要的标量参数。

只定三个量，不做字形拟合：
  1. 渐变两端灰度（左下 / 右上）——对背景像素做线性拟合
  2. 字符高度分布 —— Otsu 分离前后景后量墨迹团块的行范围
  3. JPEG 质量区间 —— 读 JFIF 量化表，与 libjpeg 标准表比对

用法：python -I calibrate.py <dataset_dir> [--json]
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

# 排除标注含 x 的样本（用户确认 x 表示标注不确定）
def clean_samples(root: Path) -> list[tuple[Path, str]]:
    out = []
    for p in sorted(root.glob("*.jpg")):
        label = p.stem
        if len(label) == 4 and label.isdigit():
            out.append((p, label))
    return out


def load_gray(p: Path) -> np.ndarray:
    im = Image.open(p).convert("RGB")
    return np.asarray(im, dtype=np.float32)


def otsu(gray: np.ndarray) -> int:
    hist = np.bincount(gray.astype(np.uint8).ravel(), minlength=256).astype(np.float64)
    total = gray.size
    sum_all = (np.arange(256) * hist).sum()
    w_b = 0.0
    sum_b = 0.0
    best_t, best_var = 127, -1.0
    for t in range(256):
        w_b += hist[t]
        if w_b == 0:
            continue
        w_f = total - w_b
        if w_f == 0:
            break
        sum_b += t * hist[t]
        m_b = sum_b / w_b
        m_f = (sum_all - sum_b) / w_f
        var = w_b * w_f * (m_b - m_f) ** 2
        if var > best_var:
            best_var, best_t = var, t
    return best_t


def fit_gradient(rgb: np.ndarray, fg_mask: np.ndarray) -> tuple[float, float, float]:
    """背景灰度 ≈ a + b·t，t 沿 jcaptcha 对角渐变方向 (0,H)->(W,0) 从 0 到 1。
    W=80 ≫ H=25，所以 t 主要由 x 决定，视觉上近乎水平渐变。
    返回 (左下端灰度, 右上端灰度, 残差标准差)。"""
    h, w = rgb.shape[:2]
    g = rgb @ np.array([0.299, 0.587, 0.114], dtype=np.float32)
    bg = ~fg_mask
    ys, xs = np.mgrid[0:h, 0:w]
    t = (xs / (w - 1) + (1 - ys / (h - 1))) / 2.0
    tv, gv = t[bg], g[bg]
    b, a = np.polyfit(tv, gv, 1)
    return float(a), float(a + b), float(np.std(gv - (a + b * tv)))


def ink_bbox(fg_mask: np.ndarray) -> tuple[int, int, int, int]:
    rows = np.where(fg_mask.any(axis=1))[0]
    cols = np.where(fg_mask.any(axis=0))[0]
    if len(rows) == 0:
        return (0, 0, 0, 0)
    return int(rows[0]), int(rows[-1]), int(cols[0]), int(cols[-1])


def column_runs(fg_mask: np.ndarray) -> list[tuple[int, int, int]]:
    """按列投影找墨迹团块，返回 (start_col, end_col, max_row_height)。"""
    col = fg_mask.any(axis=0)
    runs, start = [], None
    for i, v in enumerate(col):
        if v and start is None:
            start = i
        elif not v and start is not None:
            runs.append((start, i - 1))
            start = None
    if start is not None:
        runs.append((start, len(col) - 1))
    out = []
    for s, e in runs:
        sub = fg_mask[:, s : e + 1]
        rows = np.where(sub.any(axis=1))[0]
        out.append((s, e, int(rows[-1] - rows[0] + 1) if len(rows) else 0))
    return out


def jpeg_quality(p: Path) -> int | None:
    """从 JFIF 段读亮度量化表，与 libjpeg 标准表比对反推质量（0-100）。
    量化表在文件里按 zigzag 顺序存放，先反 zigzag 回线性顺序再与 libjpeg 标准表比对。
    libjpeg: q_table = clamp(round(std * scale)), scale = 5000/Q (Q<=50) else 200-2Q。"""
    data = p.read_bytes()
    i = 2
    while i < len(data) - 1:
        if data[i] != 0xFF:
            i += 1
            continue
        marker = data[i + 1]
        if marker in (0xC0, 0xC1, 0xC2):
            break
        seglen = int.from_bytes(data[i + 2 : i + 4], "big")
        if marker == 0xDB:
            pq = data[i + 4] >> 4
            off = i + 5
            if pq == 0:
                tbl_zz = np.array(list(data[off : off + 64]), dtype=np.float64)
            else:
                tbl_zz = np.array(
                    [int.from_bytes(data[off + 2 * k : off + 2 * k + 2], "big") for k in range(64)],
                    dtype=np.float64,
                )
            tbl = np.empty(64, dtype=np.float64)
            for lin, zz in enumerate(ZIGZAG_ORDER):
                tbl[lin] = tbl_zz[zz]
            std = np.array(STD_LUMA_LINEAR, dtype=np.float64)
            ratios = tbl / std
            scale = np.median(ratios) * 100
            q = 5000 / scale if scale >= 100 else (200 - scale) / 2
            return int(round(q))
        i += 2 + seglen
    return None


# JPEG 规范的 zigzag 扫描顺序：ZIGZAG_ORDER[线性索引] = zigzag 索引
ZIGZAG_ORDER = [
    0, 1, 8, 16, 9, 2, 3, 10, 17, 24, 32, 25, 18, 11, 4, 5,
    12, 19, 26, 33, 40, 48, 41, 34, 27, 20, 13, 6, 7, 14, 21, 28,
    35, 42, 49, 56, 57, 50, 43, 36, 29, 22, 15, 23, 30, 37, 44, 51,
    58, 59, 52, 45, 38, 31, 39, 46, 53, 60, 61, 54, 47, 55, 62, 63,
]
# libjpeg 标准亮度量化表（线性顺序）
STD_LUMA_LINEAR = [
    16, 11, 10, 16, 24, 40, 51, 61,
    12, 12, 14, 19, 26, 58, 60, 55,
    14, 13, 16, 24, 40, 57, 69, 56,
    14, 17, 22, 29, 51, 87, 80, 62,
    18, 22, 37, 56, 68, 109, 103, 77,
    24, 35, 55, 64, 81, 104, 113, 92,
    49, 64, 78, 87, 103, 121, 120, 101,
    72, 92, 95, 98, 112, 100, 103, 99,
]


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("dataset")
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args()
    root = Path(a.dataset)
    samples = clean_samples(root)
    if not samples:
        print("no clean samples", file=sys.stderr)
        return 1

    thresholds, grads, heights, widths, blobs_per_img, blob_heights, ink_density, qualities = [], [], [], [], [], [], [], []
    for p, _ in samples:
        rgb = load_gray(p)
        g = rgb @ np.array([0.299, 0.587, 0.114], dtype=np.float32)
        t = otsu(g)
        fg = g < t
        thresholds.append(t)
        grads.append(fit_gradient(rgb, fg))
        r0, r1, c0, c1 = ink_bbox(fg)
        heights.append(r1 - r0 + 1)
        widths.append(c1 - c0 + 1)
        runs = column_runs(fg)
        blobs_per_img.append(len(runs))
        for s, e, h in runs:
            if h >= 6:
                blob_heights.append(h)
        ink_density.append(float(fg.mean()))
        qualities.append(jpeg_quality(p))

    H = np.array(heights)
    BH = np.array(blob_heights)
    Gr = np.array(grads)
    report = {
        "n": len(samples),
        "otsu_threshold": {"mean": float(np.mean(thresholds)), "min": int(min(thresholds)), "max": int(max(thresholds))},
        "gradient_gray": {
            "bottom_left_mean": float(Gr[:, 0].mean()),
            "top_right_mean": float(Gr[:, 1].mean()),
            "residual_std_mean": float(Gr[:, 2].mean()),
            "bottom_left_min": float(Gr[:, 0].min()), "bottom_left_max": float(Gr[:, 0].max()),
            "top_right_min": float(Gr[:, 1].min()), "top_right_max": float(Gr[:, 1].max()),
        },
        "ink_bbox_height": {"mean": float(H.mean()), "p10": float(np.percentile(H, 10)), "p90": float(np.percentile(H, 90)), "min": int(H.min()), "max": int(H.max())},
        "blob_height": {"n": int(len(BH)), "mean": float(BH.mean()), "p10": float(np.percentile(BH, 10)), "p90": float(np.percentile(BH, 90)), "min": int(BH.min()), "max": int(BH.max())},
        "ink_bbox_width": {"mean": float(np.mean(widths)), "p10": float(np.percentile(widths, 10)), "p90": float(np.percentile(widths, 90))},
        "blobs_per_image": {str(k): int(v) for k, v in zip(*np.unique(blobs_per_img, return_counts=True))},
        "ink_density_mean": float(np.mean(ink_density)),
        "jpeg_quality": {"values": sorted(set(q for q in qualities if q is not None)), "estimated": int(np.median([q for q in qualities if q is not None])) if any(qualities) else None},
    }
    if a.json:
        print(json.dumps(report, indent=2, ensure_ascii=False))
    else:
        for k, v in report.items():
            print(f"{k}: {v}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
