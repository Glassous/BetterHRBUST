"""在真实样本上做错误分析：逐位置混淆、错例清单、置信度分布。

训练结束后用它在 49 张真实样本上看错在哪，决定是补字体、调结构还是停手。
绝不用这个脚本的结论去反向调超参（49 张太小，会人工过拟合）。

用法：python -I analyze_real.py --model build/out-v2/captcha-cnn-v1.json --real <dataset_dir>
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).parent))
from train import ref_inference_int8  # noqa: E402


def softmax(z: np.ndarray) -> np.ndarray:
    z = z - z.max(axis=-1, keepdims=True)
    e = np.exp(z)
    return e / e.sum(axis=-1, keepdims=True)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--model", type=Path, required=True)
    ap.add_argument("--real", type=Path, required=True)
    a = ap.parse_args()

    model = json.loads(a.model.read_text(encoding="utf-8"))
    files = sorted(p for p in a.real.glob("*.jpg") if len(p.stem) == 4 and p.stem.isdigit())
    xs, ys = [], []
    for p in files:
        rgb = np.asarray(Image.open(p).convert("RGB"), dtype=np.float32)
        L = np.round(rgb @ np.array([0.299, 0.587, 0.114], dtype=np.float32))
        xs.append(((255.0 - L) / 255.0).reshape(-1))
        ys.append([int(c) for c in p.stem])
    X, y = np.stack(xs), np.array(ys)
    probs = softmax(ref_inference_int8(model, X))
    pred = probs.argmax(axis=-1)
    conf = probs.max(axis=-1)                     # (N, 4)

    whole = (pred == y).all(axis=1)
    print(f"whole: {int(whole.sum())}/{len(y)}  char: {(pred == y).mean():.3f}")
    print("per-position acc:", [round(float((pred[:, k] == y[:, k]).mean()), 3) for k in range(4)])

    # 逐位置混淆（真值 → 预测），只列错的
    for k in range(4):
        pairs = {}
        for i in range(len(y)):
            if pred[i, k] != y[i, k]:
                pairs.setdefault(str(y[i, k]), []).append(str(pred[i, k]))
        if pairs:
            print(f"pos{k} confusions: " + "  ".join(f"{t}→{''.join(p)}" for t, p in sorted(pairs.items())))

    # 置信度：对的 vs 错的
    ok = pred == y
    print(f"conf when right: mean={conf[ok].mean():.3f}  p10={np.percentile(conf[ok], 10):.3f}")
    if (~ok).any():
        print(f"conf when wrong: mean={conf[~ok].mean():.3f}  p90={np.percentile(conf[~ok], 90):.3f}")
    # 若用 min_conf 阈值过滤，能拦住多少错例、误伤多少对例
    for th in (0.6, 0.7, 0.8, 0.9):
        keep = conf.min(axis=1) >= th
        rejected_wrong = int(((~whole) & ~keep).sum())
        rejected_right = int((whole & ~keep).sum())
        print(f"  min_conf>={th}: keep {int(keep.sum())}/{len(y)}  rejects {rejected_wrong} wrong / {rejected_right} right images")

    print("--- wrong images ---")
    for i in range(len(y)):
        if not whole[i]:
            print(f"  {files[i].name}: true={''.join(map(str, y[i]))} pred={''.join(map(str, pred[i]))} conf=" + "/".join(f"{c:.2f}" for c in conf[i]))
    return 0


if __name__ == "__main__":
    sys.exit(main())
