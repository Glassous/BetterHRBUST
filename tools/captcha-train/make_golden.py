"""生成黄金向量 shared/parity/captcha-recognize.json。

取 N 张真实样本，记录：
  - label：文件名（真值）
  - gray：80×25 的 L = round(0.299R+0.587G+0.114B)，Uint8，展平成一维
  - input：(255-L)/255 不存（各端自己算，这正是要测的预处理规则）
  - expected：用当前 shared/captcha-cnn-v1.json 的 int8 参考推理得到的 4 位数字

三端测试各自：gray → 自己实现 (255-L)/255 → 自己实现的 forward → 与 expected 比对。
这样绕开了各端 JPEG 解码器的差异，只测「预处理规则 + 前向」是否一致。
同时校验 expected 与 label 是否一致，不一致的样本单独列出（给 README 记准确率用）。

用法：python -I make_golden.py --real <dataset_dir> --model ../../shared/captcha-cnn-v1.json --n 12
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


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--real", type=Path, required=True)
    ap.add_argument("--model", type=Path, required=True)
    ap.add_argument("--out", type=Path, default=Path("../../shared/parity/captcha-recognize.json"))
    ap.add_argument("--n", type=int, default=12)
    a = ap.parse_args()

    model = json.loads(a.model.read_text(encoding="utf-8"))
    samples = sorted(p for p in a.real.glob("*.jpg") if len(p.stem) == 4 and p.stem.isdigit())
    # 均匀抽样，避免只取字典序前几张
    idx = np.linspace(0, len(samples) - 1, a.n).round().astype(int)
    picked = [samples[i] for i in sorted(set(idx.tolist()))]

    vectors, correct, total = [], 0, 0
    for p in picked:
        rgb = np.asarray(Image.open(p).convert("RGB"), dtype=np.float32)
        L = np.round(rgb @ np.array([0.299, 0.587, 0.114], dtype=np.float32)).astype(np.uint8)
        x = ((255.0 - L.astype(np.float32)) / 255.0).reshape(1, -1)
        logits = ref_inference_int8(model, x)
        pred = "".join(str(int(v)) for v in logits.argmax(axis=-1)[0])
        total += 1
        correct += int(pred == p.stem)
        vectors.append({
            "file": p.name,
            "label": p.stem,
            "gray": L.reshape(-1).tolist(),
            "expected": pred,
        })

    out = {
        "model": a.model.name,
        "width": 80,
        "height": 25,
        "note": "gray = round(0.299R+0.587G+0.114B) as Uint8, row-major; input = (255-gray)/255. expected = int8 reference inference on this model.",
        "vectors": vectors,
    }
    a.out.parent.mkdir(parents=True, exist_ok=True)
    a.out.write_text(json.dumps(out, separators=(",", ":")), encoding="utf-8")
    print(f"wrote {len(vectors)} vectors -> {a.out}; expected matches label on {correct}/{total}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
