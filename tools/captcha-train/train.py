"""纯 numpy 训练 80×25 四位数字验证码识别器（tiny CNN，免分割）。

网络（训练期含 BatchNorm 与 Dropout；导出时 BN 精确折叠进前一层 Conv/FC 的 (W, b)，
层定义按声明式 schema 导出到 shared/captcha-cnn-v1.json，三端推理器零改动）：
    conv3x3(1->16) -> BN -> ReLU -> maxpool2x2   => 39x11x16  (valid: W 80->78->39, H 25->23->11)
    conv3x3(16->32) -> BN -> ReLU -> maxpool2x2  => 18x4x32   (valid: W 39->37->18, H 11->9->4)
    conv3x3(32->32) -> BN -> ReLU                => 16x2x32   (valid: W 18->16, H 4->2; 保留 4px 横向分辨率与上下分区)
    flatten(1024) -> fc(1024->96) -> BN -> ReLU -> dropout(0.15)
    4 个并行头 fc(96->10)，各对应一个字符槽位

总参数 ~116K，int8 对称量化 + base64 后 JSON 约 157KB（比 v2 的 311KB 缩小一半，且多一层卷积与 BN 泛化更强）。

预处理（三端必须位精确一致）：
    L = round(0.299 R + 0.587 G + 0.114 B)   ->   x = (255 - L) / 255     （墨迹为高值）

用法：
    python -I train.py --synth build/synth-v3 --real <dataset_dir> --out build/out-v3
    python -I train.py --eval-only --model ../../shared/captcha-cnn-v1.json --real <dataset_dir>
"""
from __future__ import annotations

import argparse
import base64
import json
import sys
import time
from pathlib import Path

import numpy as np
from PIL import Image

W, H = 80, 25
IN = W * H
# 层形状（valid 卷积 + 2x2 池化）：必须与 Net.__init__ 一致
CONV1_OUT, CONV1_K = 16, 3
CONV2_OUT, CONV2_K = 32, 3
CONV3_OUT, CONV3_K = 32, 3
FC_OUT = 96
# 空间尺寸：80x25 -> 78x23 -> 39x11 -> 37x9 -> 18x4 -> 16x2
_W1 = (W - CONV1_K + 1) // 2; _H1 = (H - CONV1_K + 1) // 2
_W2 = (_W1 - CONV2_K + 1) // 2; _H2 = (_H1 - CONV2_K + 1) // 2
_W3 = _W2 - CONV3_K + 1; _H3 = _H2 - CONV3_K + 1
FLAT = _W3 * _H3 * CONV3_OUT  # 16 * 2 * 32 = 1024

# ---------------------------------------------------------------------------
# 数据
# ---------------------------------------------------------------------------

def preprocess_file(p: Path) -> np.ndarray:
    rgb = np.asarray(Image.open(p).convert("RGB"), dtype=np.float32)
    L = np.round(rgb @ np.array([0.299, 0.587, 0.114], dtype=np.float32))
    x = (255.0 - L) / 255.0
    return x.astype(np.float32)


def load_dir(d: Path, limit: int | None = None, seed: int = 0) -> tuple[np.ndarray, np.ndarray]:
    """加载合成样本。必须先打乱再截断：文件名是 <标签>_<序号>，字典序前 N 张几乎全是 0xxx，
    直接切片会让 head0 从未见过 2-9（这个 bug 曾让真实集 pos0 崩到 14%）。"""
    from concurrent.futures import ThreadPoolExecutor

    files = sorted(p for p in d.glob("*.jpg") if _label_of(p))
    rng = np.random.default_rng(seed)
    rng.shuffle(files)
    if limit:
        files = files[:limit]
    ys = np.array([[int(c) for c in _label_of(p)] for p in files], dtype=np.int64)
    if len(files) >= 500:
        with ThreadPoolExecutor(max_workers=8) as ex:
            xs = list(ex.map(preprocess_file, files))
    else:
        xs = [preprocess_file(p) for p in files]
    return np.stack(xs), ys


def _label_of(p: Path) -> str | None:
    """从 <标签>_<序号>.jpg 或 <序号>_<标签>.jpg 取 4 位数字标签。"""
    stem = p.stem
    for part in stem.split("_"):
        if len(part) == 4 and part.isdigit():
            return part
    if len(stem) == 4 and stem.isdigit():
        return stem
    return None


def check_balance(y: np.ndarray, name: str, min_per_class: int = 1) -> None:
    """断言每个位置的 0-9 都有样本；训练/验证集划分后再各查一次。"""
    for k in range(4):
        counts = np.bincount(y[:, k], minlength=10)
        if (counts < min_per_class).any():
            raise SystemExit(f"{name} pos{k} 类别缺失（0-9 计数 {counts.tolist()}）——数据没打乱或截断过度")


def per_position_acc(pred: np.ndarray, y: np.ndarray) -> list[float]:
    return [float((pred[:, k] == y[:, k]).mean()) for k in range(4)]


# ---------------------------------------------------------------------------
# 在线增强（纯 numpy，在 (N, 25, 80) 上做）
# ---------------------------------------------------------------------------

def _shift(x: np.ndarray, dx: int, dy: int) -> np.ndarray:
    """平移，边缘按边界值延拓（避免右侧灰色渐变背景被白边截断形成假竖线）。
    dx>0 向右、dy>0 向下。out[:, y+dy, x+dx] = x[:, y, x]。"""
    if dx == 0 and dy == 0:
        return x.copy()
    py0, py1 = max(0, dy), max(0, -dy)
    px0, px1 = max(0, dx), max(0, -dx)
    padded = np.pad(x, ((0, 0), (py0, py1), (px0, px1)), mode="edge")
    H_, W_ = x.shape[1:]
    return padded[:, py1:py1 + H_, px1:px1 + W_].copy()


def augment(batch: np.ndarray, rng: np.random.Generator) -> np.ndarray:
    """batch: (N, 2000) 或 (N, 25, 80)。返回 (N, 2000) float32 增强副本。
    - 平移 dx∈[-2,2], dy∈[-1,1]（edge 延拓，模拟起点微偏）
    - 对比度/亮度：x*u+v（模拟背景与墨迹灰阶差异）
    - 轻度高斯噪声 σ=0.015（模拟 JPEG 块效应与跨平台渲染微差）
    不再使用 3×3 腐蚀/膨胀：对 9-12px 小字，3×3 腐蚀会直接擦掉细笔画。
    """
    N = len(batch)
    x = batch.reshape(N, H, W).astype(np.float32, copy=True)
    # 批量按 (dx, dy) 分组平移，避免逐样本 pad
    do_shift = rng.random(N) < 0.8
    dxs = rng.integers(-2, 3, size=N)
    dys = rng.integers(-1, 2, size=N)
    for dy in (-1, 0, 1):
        for dx in (-2, -1, 0, 1, 2):
            if dx == 0 and dy == 0:
                continue
            m = do_shift & (dxs == dx) & (dys == dy)
            if m.any():
                x[m] = _shift(x[m], dx, dy)
    # 向量化对比度/亮度与微噪
    u = rng.uniform(0.88, 1.12, size=(N, 1, 1)).astype(np.float32)
    v = rng.uniform(-0.04, 0.04, size=(N, 1, 1)).astype(np.float32)
    do_jit = (rng.random(N) < 0.6)[:, None, None]
    x = np.where(do_jit, x * u + v, x)
    do_noise = (rng.random(N) < 0.5)[:, None, None]
    if do_noise.any():
        noise = rng.normal(0.0, 0.015, size=x.shape).astype(np.float32)
        x = np.where(do_noise, x + noise, x)
    return np.clip(x, 0.0, 1.0).reshape(N, -1)


# ---------------------------------------------------------------------------
# 层：每层实现 forward(x) / backward(grad) / params() / grads()
# ---------------------------------------------------------------------------

class Param:
    def __init__(self, w: np.ndarray, decay: bool = True):
        self.w = w
        self.decay = decay
        self.g = np.zeros_like(w)
        self.m = np.zeros_like(w)
        self.v = np.zeros_like(w)


class BatchNorm:
    """支持 4D (N,C,H,W) 与 2D (N,C) 的 BatchNorm；导出时可精确折叠进前一层 Conv/FC。"""
    def __init__(self, c: int, eps: float = 1e-5, momentum: float = 0.1):
        self.c = c
        self.eps = eps
        self.momentum = momentum
        self.P = Param(np.ones(c, dtype=np.float32), decay=False)   # gamma
        self.B = Param(np.zeros(c, dtype=np.float32), decay=False)  # beta
        self.rm = np.zeros(c, dtype=np.float32)                     # running_mean
        self.rv = np.ones(c, dtype=np.float32)                      # running_var
        self.training = True
        self.cache = None

    def forward(self, x: np.ndarray) -> np.ndarray:
        is4d = (x.ndim == 4)
        if is4d:
            N, C, Hh, Ww = x.shape
            x2 = x.transpose(0, 2, 3, 1).reshape(-1, C)
        else:
            x2 = x
        if self.training:
            mu = x2.mean(axis=0)
            xc = x2 - mu
            var = (xc * xc).mean(axis=0)
            inv = 1.0 / np.sqrt(var + self.eps)
            xhat = xc * inv
            self.rm = (1.0 - self.momentum) * self.rm + self.momentum * mu
            self.rv = (1.0 - self.momentum) * self.rv + self.momentum * var
            self.cache = (x.shape, xhat, inv)
        else:
            inv = 1.0 / np.sqrt(self.rv + self.eps)
            xhat = (x2 - self.rm) * inv
        y2 = xhat * self.P.w + self.B.w
        if is4d:
            return y2.reshape(N, Hh, Ww, C).transpose(0, 3, 1, 2).astype(np.float32)
        return y2.astype(np.float32)

    def backward(self, g: np.ndarray) -> np.ndarray:
        xshape, xhat, inv = self.cache
        is4d = (len(xshape) == 4)
        if is4d:
            N, C, Hh, Ww = xshape
            g2 = g.transpose(0, 2, 3, 1).reshape(-1, C)
        else:
            g2 = g
        M = g2.shape[0]
        self.B.g += g2.sum(axis=0)
        self.P.g += (g2 * xhat).sum(axis=0)
        dxhat = g2 * self.P.w
        dx2 = (inv / M) * (M * dxhat - dxhat.sum(axis=0) - xhat * (dxhat * xhat).sum(axis=0))
        if is4d:
            return dx2.reshape(N, Hh, Ww, C).transpose(0, 3, 1, 2).astype(np.float32)
        return dx2.astype(np.float32)


class Dropout:
    def __init__(self, p: float, rng: np.random.Generator):
        self.p = p
        self.rng = rng
        self.training = True
        self.mask = None

    def forward(self, x: np.ndarray) -> np.ndarray:
        if not self.training or self.p <= 0:
            return x
        keep = 1.0 - self.p
        self.mask = (self.rng.random(x.shape) < keep).astype(np.float32) / keep
        return x * self.mask

    def backward(self, g: np.ndarray) -> np.ndarray:
        if not self.training or self.p <= 0:
            return g
        return g * self.mask


class Conv:
    """valid padding 的 3x3 卷积。x: (N, C_in, H, W) -> (N, C_out, H-2, W-2)"""
    def __init__(self, cin: int, cout: int, k: int, rng: np.random.Generator):
        self.cin, self.cout, self.k = cin, cout, k
        scale = np.sqrt(2.0 / (cin * k * k))
        self.P = Param((rng.standard_normal((cout, cin, k, k)) * scale).astype(np.float32))
        self.B = Param(np.zeros(cout, dtype=np.float32), decay=False)
        self.cache = None

    def _im2col(self, x: np.ndarray) -> np.ndarray:
        N, C, Hh, Ww = x.shape
        k = self.k
        oh, ow = Hh - k + 1, Ww - k + 1
        s = x.strides
        cols = np.lib.stride_tricks.as_strided(
            x, shape=(N, C, oh, ow, k, k),
            strides=(s[0], s[1], s[2], s[3], s[2], s[3]), writeable=False)
        # -> (N, oh, ow, C*k*k)
        return np.ascontiguousarray(cols.transpose(0, 2, 3, 1, 4, 5).reshape(N, oh, ow, C * k * k))

    def forward(self, x: np.ndarray) -> np.ndarray:
        N, C, Hh, Ww = x.shape
        oh, ow = Hh - self.k + 1, Ww - self.k + 1
        cols = self._im2col(x)                       # (N, oh, ow, C*k*k)
        wm = self.P.w.reshape(self.cout, -1)         # (cout, C*k*k)
        out = cols @ wm.T + self.B.w                 # (N, oh, ow, cout)
        self.cache = (x.shape, cols)
        return out.transpose(0, 3, 1, 2).astype(np.float32)  # (N, cout, oh, ow)

    def backward(self, g: np.ndarray) -> np.ndarray:
        xshape, cols = self.cache
        N, C, Hh, Ww = xshape
        k = self.k
        oh, ow = Hh - k + 1, Ww - k + 1
        g_t = g.transpose(0, 2, 3, 1)                # (N, oh, ow, cout)
        g2 = g_t.reshape(-1, self.cout)
        c2 = cols.reshape(-1, C * k * k)
        self.P.g += (g2.T @ c2).reshape(self.P.w.shape)
        self.B.g += g2.sum(axis=0)
        wm = self.P.w.reshape(self.cout, -1)
        dcols = (g2 @ wm).reshape(N, oh, ow, C, k, k)
        dx = np.zeros(xshape, dtype=np.float32)
        # col2im
        for i in range(k):
            for j in range(k):
                dx[:, :, i:i + oh, j:j + ow] += dcols[:, :, :, :, i, j].transpose(0, 3, 1, 2)
        return dx


class ReLU:
    def __init__(self):
        self.mask = None
    def forward(self, x):
        self.mask = x > 0
        return x * self.mask
    def backward(self, g):
        return g * self.mask


class MaxPool:
    """2x2 stride 2。奇数维度向下取整（丢弃最后一行/列）。
    forward: (N,C,H,W) -> 切成 2x2 块 -> (N,C,Ho,Wo,4) -> max
    backward: 把梯度放回每块里 argmax 那个位置，严格按 forward 的 reshape/transpose 逆序还原。"""
    def __init__(self):
        self.cache = None
    def forward(self, x):
        N, C, Hh, Ww = x.shape
        Ho, Wo = Hh // 2, Ww // 2
        blocks = x[:, :, :Ho * 2, :Wo * 2].reshape(N, C, Ho, 2, Wo, 2).transpose(0, 1, 2, 4, 3, 5)
        xT = blocks.reshape(N, C, Ho, Wo, 4)        # 最后一维是 (2i,2j) 展平顺序
        self.cache = (x.shape, xT)
        return xT.max(axis=-1)
    def backward(self, g):
        xshape, xT = self.cache
        N, C, Hh, Ww = xshape
        Ho, Wo = Hh // 2, Ww // 2
        idx = xT.argmax(axis=-1)                     # (N, C, Ho, Wo)
        dblocks = np.zeros((N, C, Ho, Wo, 4), dtype=np.float32)
        np.put_along_axis(dblocks, idx[..., None], g[..., None], axis=-1)
        # 逆序：(N,C,Ho,Wo,4) -> (N,C,Ho,2,Wo,2) -> transpose 回 (N,C,Ho,2,Wo,2) 的原顺序 -> (N,C,Ho*2,Wo*2)
        d = dblocks.reshape(N, C, Ho, Wo, 2, 2).transpose(0, 1, 2, 4, 3, 5).reshape(N, C, Ho * 2, Wo * 2)
        if Hh % 2 or Ww % 2:
            full = np.zeros(xshape, dtype=np.float32)
            full[:, :, :Ho * 2, :Wo * 2] = d
            d = full
        return d


class Flatten:
    def forward(self, x):
        self.shape = x.shape
        return x.reshape(x.shape[0], -1)
    def backward(self, g):
        return g.reshape(self.shape)


class FC:
    def __init__(self, cin: int, cout: int, rng: np.random.Generator):
        self.P = Param((rng.standard_normal((cin, cout)) * np.sqrt(2.0 / cin)).astype(np.float32))
        self.B = Param(np.zeros(cout, dtype=np.float32), decay=False)
        self.x = None
    def forward(self, x):
        self.x = x
        return x @ self.P.w + self.B.w
    def backward(self, g):
        self.P.g += self.x.T @ g
        self.B.g += g.sum(axis=0)
        return g @ self.P.w.T


class Heads:
    """K 个并行 fc 头共享同一输入：W (cin, K, cout)。"""
    def __init__(self, cin: int, k: int, cout: int, rng: np.random.Generator):
        self.k = k
        self.P = Param((rng.standard_normal((cin, k, cout)) * np.sqrt(2.0 / cin)).astype(np.float32))
        self.B = Param(np.zeros((k, cout), dtype=np.float32), decay=False)
        self.x = None
    def forward(self, x):
        self.x = x                                   # (N, cin)
        return np.einsum("nc,cko->nko", x, self.P.w) + self.B.w  # (N, K, cout)
    def backward(self, g):                           # g: (N, K, cout)
        self.P.g += np.einsum("nc,nko->cko", self.x, g)
        self.B.g += g.sum(axis=0)
        return np.einsum("nko,cko->nc", g, self.P.w)


# ---------------------------------------------------------------------------
# 网络
# ---------------------------------------------------------------------------

class Net:
    def __init__(self, seed: int = 0, dropout: float = 0.15):
        rng = np.random.default_rng(seed)
        self.conv1 = Conv(1, CONV1_OUT, CONV1_K, rng)
        self.bn1 = BatchNorm(CONV1_OUT)
        self.relu1 = ReLU()
        self.pool1 = MaxPool()
        self.conv2 = Conv(CONV1_OUT, CONV2_OUT, CONV2_K, rng)
        self.bn2 = BatchNorm(CONV2_OUT)
        self.relu2 = ReLU()
        self.pool2 = MaxPool()
        self.conv3 = Conv(CONV2_OUT, CONV3_OUT, CONV3_K, rng)
        self.bn3 = BatchNorm(CONV3_OUT)
        self.relu3 = ReLU()
        self.flat = Flatten()
        self.fc = FC(FLAT, FC_OUT, rng)
        self.bn4 = BatchNorm(FC_OUT)
        self.relu4 = ReLU()
        self.drop = Dropout(dropout, rng)
        self.heads = Heads(FC_OUT, 4, 10, rng)
        self.layers = [
            self.conv1, self.bn1, self.relu1, self.pool1,
            self.conv2, self.bn2, self.relu2, self.pool2,
            self.conv3, self.bn3, self.relu3,
            self.flat, self.fc, self.bn4, self.relu4, self.drop,
            self.heads,
        ]

    def set_training(self, mode: bool) -> None:
        for layer in self.layers:
            if hasattr(layer, "training"):
                layer.training = mode

    def params(self):
        return [
            self.conv1.P, self.conv1.B, self.bn1.P, self.bn1.B,
            self.conv2.P, self.conv2.B, self.bn2.P, self.bn2.B,
            self.conv3.P, self.conv3.B, self.bn3.P, self.bn3.B,
            self.fc.P, self.fc.B, self.bn4.P, self.bn4.B,
            self.heads.P, self.heads.B,
        ]

    def forward(self, x: np.ndarray) -> np.ndarray:
        """x: (N, 80*25) float32 -> logits (N, 4, 10)"""
        h = x.reshape(-1, 1, H, W)
        for layer in self.layers:
            h = layer.forward(h)
        return h

    def backward(self, g: np.ndarray) -> None:
        for layer in reversed(self.layers):
            g = layer.backward(g)

    def predict(self, x: np.ndarray, batch: int = 512) -> np.ndarray:
        self.set_training(False)
        out = []
        for i in range(0, len(x), batch):
            out.append(self.forward(x[i:i + batch]).argmax(axis=-1))
        self.set_training(True)
        return np.concatenate(out)


def softmax(logits: np.ndarray) -> np.ndarray:
    z = logits - logits.max(axis=-1, keepdims=True)
    e = np.exp(z)
    return e / e.sum(axis=-1, keepdims=True)


def loss_and_grad(logits: np.ndarray, y: np.ndarray) -> tuple[float, np.ndarray]:
    """y: (N, 4) int。返回交叉熵（4 头求和后对 N 取均值）和 dL/dlogits。"""
    p = softmax(logits)
    N = logits.shape[0]
    eps = 1e-12
    onehot = np.zeros((N, 4, 10), dtype=np.float32)
    np.put_along_axis(onehot, y[:, :, None], 1.0, axis=-1)
    loss = -np.sum(onehot * np.log(p + eps)) / N
    return loss, (p - onehot) / N


def adam_step(params, lr: float, t: int, b1=0.9, b2=0.999, eps=1e-8, wd=1e-4):
    for p in params:
        g = p.g + (wd * p.w if p.decay else 0.0)
        p.m = b1 * p.m + (1 - b1) * g
        p.v = b2 * p.v + (1 - b2) * g * g
        mhat = p.m / (1 - b1 ** t)
        vhat = p.v / (1 - b2 ** t)
        p.w -= lr * mhat / (np.sqrt(vhat) + eps)
        p.g[:] = 0


def fold_conv_bn(conv: Conv, bn: BatchNorm) -> tuple[np.ndarray, np.ndarray]:
    """将 BatchNorm 的推理变换精确折叠进 Conv 的 (W, b)。"""
    scale = bn.P.w / np.sqrt(bn.rv + bn.eps)
    w = conv.P.w * scale[:, None, None, None]
    b = (conv.B.w - bn.rm) * scale + bn.B.w
    return w.astype(np.float32), b.astype(np.float32)


def fold_fc_bn(fc: FC, bn: BatchNorm) -> tuple[np.ndarray, np.ndarray]:
    """将 BatchNorm 的推理变换精确折叠进 FC 的 (W, b)。"""
    scale = bn.P.w / np.sqrt(bn.rv + bn.eps)
    w = fc.P.w * scale[None, :]
    b = (fc.B.w - bn.rm) * scale + bn.B.w
    return w.astype(np.float32), b.astype(np.float32)


# ---------------------------------------------------------------------------
# 导出 / 量化
# ---------------------------------------------------------------------------

def quantize_int8(w: np.ndarray) -> tuple[np.ndarray, float]:
    """对称 per-tensor 量化：scale = max(|w|)/127，q = round(w/scale)。"""
    m = float(np.abs(w).max())
    scale = m / 127.0 if m > 0 else 1.0
    q = np.clip(np.round(w / scale), -127, 127).astype(np.int8)
    return q, scale


def b64(q: np.ndarray) -> str:
    return base64.b64encode(q.tobytes()).decode("ascii")


def export(net: Net, path: Path, meta: dict) -> dict:
    w1, b1 = fold_conv_bn(net.conv1, net.bn1)
    w2, b2 = fold_conv_bn(net.conv2, net.bn2)
    w3, b3 = fold_conv_bn(net.conv3, net.bn3)
    wf, bf = fold_fc_bn(net.fc, net.bn4)
    q1, s1 = quantize_int8(w1)
    q2, s2 = quantize_int8(w2)
    q3, s3 = quantize_int8(w3)
    qf, sf = quantize_int8(wf)
    qh, sh = quantize_int8(net.heads.P.w)
    model = {
        "version": 1,
        "input": {"width": W, "height": H, "gray": [0.299, 0.587, 0.114], "invert": True},
        "layers": [
            {"type": "conv", "in": 1, "out": CONV1_OUT, "k": CONV1_K, "pad": "valid", "w_b64": b64(q1), "scale": s1,
             "b": b1.tolist()},
            {"type": "pool", "k": 2},
            {"type": "conv", "in": CONV1_OUT, "out": CONV2_OUT, "k": CONV2_K, "pad": "valid", "w_b64": b64(q2), "scale": s2,
             "b": b2.tolist()},
            {"type": "pool", "k": 2},
            {"type": "conv", "in": CONV2_OUT, "out": CONV3_OUT, "k": CONV3_K, "pad": "valid", "w_b64": b64(q3), "scale": s3,
             "b": b3.tolist()},
            {"type": "fc", "in": FLAT, "out": FC_OUT, "w_b64": b64(qf), "scale": sf,
             "b": bf.tolist(), "relu": True},
            {"type": "heads", "in": FC_OUT, "out": 10, "count": 4, "w_b64": b64(qh), "scale": sh,
             # bias 在 schema 里统一是一维；Heads.B 是 (K, cout)，按头顺序展平
             "b": net.heads.B.w.reshape(-1).tolist()},
        ],
        "classes": "0123456789",
        "meta": meta,
    }
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(model, separators=(",", ":")), encoding="utf-8")
    return model


# ---------------------------------------------------------------------------
# int8 推理参考实现（用于验证量化后精度；三端推理器按此语义实现）
# ---------------------------------------------------------------------------

def ref_inference_int8(model: dict, x: np.ndarray) -> np.ndarray:
    """按导出 schema 解释执行。x: (N, 2500) float32 -> logits (N, 4, 10)。
    这是三端推理器的参考语义：conv 后固定跟 ReLU；fc 由 relu 标志决定。"""
    def deb64(s):
        return np.frombuffer(base64.b64decode(s), dtype=np.int8)
    h = x.reshape(-1, 1, H, W)
    for layer in model["layers"]:
        t = layer["type"]
        if t == "conv":
            k = layer["k"]; cin, cout = layer["in"], layer["out"]
            wq = deb64(layer["w_b64"]).reshape(cout, cin, k, k)
            w = wq.astype(np.float32) * layer["scale"]
            b = np.array(layer["b"], dtype=np.float32)
            # 复用 Conv 的 im2col 路径
            tmp = Conv.__new__(Conv); tmp.cin, tmp.cout, tmp.k = cin, cout, k
            tmp.P = Param(w); tmp.B = Param(b)
            h = np.maximum(tmp.forward(h), 0)   # conv 后固定 ReLU
        elif t == "pool":
            tmp = MaxPool(); h = tmp.forward(h)
        elif t == "fc":
            wq = deb64(layer["w_b64"]).reshape(layer["in"], layer["out"])
            h = h.reshape(h.shape[0], -1) @ (wq.astype(np.float32) * layer["scale"]) + np.array(layer["b"], dtype=np.float32)
            if layer.get("relu"):
                h = np.maximum(h, 0)
        elif t == "heads":
            wq = deb64(layer["w_b64"]).reshape(layer["in"], layer["count"], layer["out"])
            bh = np.array(layer["b"], dtype=np.float32).reshape(layer["count"], layer["out"])
            h = np.einsum("nc,cko->nko", h, wq.astype(np.float32) * layer["scale"]) + bh
    return h


# ---------------------------------------------------------------------------
# 主流程
# ---------------------------------------------------------------------------

def evaluate(pred: np.ndarray, y: np.ndarray) -> dict:
    whole = (pred == y).all(axis=1)
    char = (pred == y)
    return {"whole": int(whole.sum()), "n": len(y), "whole_acc": float(whole.mean()),
            "char_acc": float(char.mean()), "char_err": int((~char).sum())}


def _sync_torch_to_net(tm, net: Net) -> None:
    """将 PyTorch 模型权重与 BN 运行统计量同步到 numpy Net，复用同一套 BN 折叠与 int8 导出。"""
    for tc, tb, nc, nb in [
        (tm.conv1, tm.bn1, net.conv1, net.bn1),
        (tm.conv2, tm.bn2, net.conv2, net.bn2),
        (tm.conv3, tm.bn3, net.conv3, net.bn3),
    ]:
        nc.P.w[:] = tc.weight.detach().cpu().numpy()
        nc.B.w[:] = tc.bias.detach().cpu().numpy()
        nb.P.w[:] = tb.weight.detach().cpu().numpy()
        nb.B.w[:] = tb.bias.detach().cpu().numpy()
        nb.rm[:] = tb.running_mean.detach().cpu().numpy()
        nb.rv[:] = tb.running_var.detach().cpu().numpy()
    net.fc.P.w[:] = tm.fc.weight.detach().cpu().numpy().T
    net.fc.B.w[:] = tm.fc.bias.detach().cpu().numpy()
    net.bn4.P.w[:] = tm.bn4.weight.detach().cpu().numpy()
    net.bn4.B.w[:] = tm.bn4.bias.detach().cpu().numpy()
    net.bn4.rm[:] = tm.bn4.running_mean.detach().cpu().numpy()
    net.bn4.rv[:] = tm.bn4.running_var.detach().cpu().numpy()
    net.heads.P.w[:] = tm.heads.weight.detach().cpu().numpy().T.reshape(FC_OUT, 4, 10)
    net.heads.B.w[:] = tm.heads.bias.detach().cpu().numpy().reshape(4, 10)


def _train_torch(a, Xt: np.ndarray, yt: np.ndarray, Xv: np.ndarray, yv: np.ndarray,
                 Xr: np.ndarray | None, yr: np.ndarray | None) -> int:
    import torch
    import torch.nn as nn
    import torch.nn.functional as F

    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    torch.manual_seed(a.seed)
    if device.type == "cuda":
        torch.cuda.manual_seed_all(a.seed)
    print(f"backend=torch device={device}" + (f" ({torch.cuda.get_device_name(0)})" if device.type == "cuda" else ""), flush=True)

    class TorchNet(nn.Module):
        def __init__(self):
            super().__init__()
            self.conv1 = nn.Conv2d(1, CONV1_OUT, CONV1_K)
            self.bn1 = nn.BatchNorm2d(CONV1_OUT, eps=1e-5, momentum=0.1)
            self.conv2 = nn.Conv2d(CONV1_OUT, CONV2_OUT, CONV2_K)
            self.bn2 = nn.BatchNorm2d(CONV2_OUT, eps=1e-5, momentum=0.1)
            self.conv3 = nn.Conv2d(CONV2_OUT, CONV3_OUT, CONV3_K)
            self.bn3 = nn.BatchNorm2d(CONV3_OUT, eps=1e-5, momentum=0.1)
            self.fc = nn.Linear(FLAT, FC_OUT)
            self.bn4 = nn.BatchNorm1d(FC_OUT, eps=1e-5, momentum=0.1)
            self.drop = nn.Dropout(0.15)
            self.heads = nn.Linear(FC_OUT, 40)

        def forward(self, x):
            x = F.max_pool2d(F.relu(self.bn1(self.conv1(x))), 2)
            x = F.max_pool2d(F.relu(self.bn2(self.conv2(x))), 2)
            x = F.relu(self.bn3(self.conv3(x)))
            x = x.flatten(1)
            x = self.drop(F.relu(self.bn4(self.fc(x))))
            return self.heads(x).view(-1, 4, 10)

    def gpu_augment(xb: torch.Tensor) -> torch.Tensor:
        # xb: (N, 1, H, W) on GPU; replicate pad + random shift + contrast/bias + light noise
        N = xb.shape[0]
        pad = F.pad(xb, (2, 2, 1, 1), mode="replicate")
        out = xb.clone()
        do_shift = torch.rand(N, device=device) < 0.8
        dxs = torch.randint(-2, 3, (N,), device=device)
        dys = torch.randint(-1, 2, (N,), device=device)
        for dy in (-1, 0, 1):
            for dx in (-2, -1, 0, 1, 2):
                if dx == 0 and dy == 0:
                    continue
                m = do_shift & (dxs == dx) & (dys == dy)
                if m.any():
                    y0, x0 = 1 - dy, 2 - dx
                    out[m] = pad[m, :, y0:y0 + H, x0:x0 + W]
        do_jit = (torch.rand(N, 1, 1, 1, device=device) < 0.6)
        u = torch.empty(N, 1, 1, 1, device=device).uniform_(0.88, 1.12)
        v = torch.empty(N, 1, 1, 1, device=device).uniform_(-0.04, 0.04)
        out = torch.where(do_jit, out * u + v, out)
        do_noise = (torch.rand(N, 1, 1, 1, device=device) < 0.5)
        out = torch.where(do_noise, out + torch.randn_like(out) * 0.015, out)
        return out.clamp_(0.0, 1.0)

    tm = TorchNet().to(device)
    decay_params, no_decay_params = [], []
    for name, p in tm.named_parameters():
        if p.ndim >= 2:
            decay_params.append(p)
        else:
            no_decay_params.append(p)
    opt = torch.optim.AdamW([
        {"params": decay_params, "weight_decay": 1e-4},
        {"params": no_decay_params, "weight_decay": 0.0},
    ], lr=a.lr)

    Xt_t = torch.from_numpy(Xt.reshape(-1, 1, H, W)).to(device)
    yt_t = torch.from_numpy(yt).to(device)
    Xv_t = torch.from_numpy(Xv.reshape(-1, 1, H, W)).to(device)
    Xr_t = torch.from_numpy(Xr.reshape(-1, 1, H, W)).to(device) if Xr is not None else None

    steps_per_ep = (len(Xt) + a.batch - 1) // a.batch
    total_steps = a.epochs * steps_per_ep
    sched = torch.optim.lr_scheduler.CosineAnnealingLR(opt, T_max=total_steps, eta_min=a.lr * 0.05)

    net = Net(a.seed)
    t0 = time.time()
    ev = {"whole_acc": 0.0}
    for ep in range(a.epochs):
        tm.train()
        perm = torch.randperm(len(Xt), device=device)
        tot, nb, hits, cnt = 0.0, 0, 0, 0
        for i in range(0, len(Xt), a.batch):
            idx = perm[i:i + a.batch]
            xb = Xt_t[idx]
            yb = yt_t[idx]
            if not a.no_augment:
                xb = gpu_augment(xb)
            opt.zero_grad(set_to_none=True)
            logits = tm(xb)
            loss = sum(F.cross_entropy(logits[:, k, :], yb[:, k], label_smoothing=0.02) for k in range(4))
            loss.backward()
            opt.step()
            sched.step()
            tot += float(loss.item()); nb += 1
            hits += int((logits.argmax(-1) == yb).sum().item()); cnt += yb.numel()

        tm.eval()
        with torch.no_grad():
            pv = []
            for i in range(0, len(Xv), 1024):
                pv.append(tm(Xv_t[i:i + 1024]).argmax(-1).cpu().numpy())
            pv = np.concatenate(pv)
        ev = evaluate(pv, yv)
        line = (f"ep {ep + 1}/{a.epochs} loss={tot / nb:.4f} train_char={hits / max(1, cnt):.3f} "
                f"val_whole={ev['whole_acc']:.4f} val_char={ev['char_acc']:.3f}")
        if Xr_t is not None:
            with torch.no_grad():
                pr_ = tm(Xr_t).argmax(-1).cpu().numpy()
            er = evaluate(pr_, yr)
            pp = per_position_acc(pr_, yr)
            line += f" | real_whole={er['whole']}/{er['n']} real_char={er['char_acc']:.3f} pos=" + "/".join(f"{v:.2f}" for v in pp)
            _sync_torch_to_net(tm, net)
            export(net, a.out / f"ckpt-ep{ep + 1:02d}.json", {"epoch": ep + 1})
        print(line, f"[{time.time() - t0:.1f}s]", flush=True)

    _sync_torch_to_net(tm, net)
    # 导出前核对 PyTorch eval（关闭 TF32 后的严格 fp32）与 numpy Net(eval) 输出一致
    tm.eval()
    prev_tf32_mm = torch.backends.cuda.matmul.allow_tf32
    prev_tf32_cd = torch.backends.cudnn.allow_tf32
    torch.backends.cuda.matmul.allow_tf32 = False
    torch.backends.cudnn.allow_tf32 = False
    with torch.no_grad():
        sample_t = tm(Xv_t[:8]).cpu().numpy()
    torch.backends.cuda.matmul.allow_tf32 = prev_tf32_mm
    torch.backends.cudnn.allow_tf32 = prev_tf32_cd
    net.set_training(False)
    sample_n = net.forward(Xv[:8])
    max_diff = float(np.abs(sample_t - sample_n).max())
    if max_diff > 1e-3:
        raise SystemExit(f"torch/numpy 权重同步不一致：max_diff={max_diff}")

    meta = {"trained_at": time.strftime("%Y-%m-%dT%H:%M:%S"), "epochs": a.epochs, "batch": a.batch, "lr": a.lr,
            "train_n": int(len(Xt)), "synth_val_whole": ev["whole_acc"], "backend": "torch"}
    model = export(net, a.out / "captcha-cnn-v1.json", meta)
    sz = (a.out / "captcha-cnn-v1.json").stat().st_size
    print(f"exported {sz} bytes (torch/numpy sync max_diff={max_diff:.2e})")
    if Xr is not None:
        pred_q = ref_inference_int8(model, Xr).argmax(axis=-1)
        er = evaluate(pred_q, yr)
        print(f"int8 real_whole={er['whole']}/{er['n']} ({er['whole_acc']:.3f}) char_acc={er['char_acc']:.4f} "
              f"pos=" + "/".join(f"{v:.2f}" for v in per_position_acc(pred_q, yr)))
        pv_q = ref_inference_int8(model, Xv[:2000]).argmax(axis=-1)
        print(f"int8 synth_val_whole={evaluate(pv_q, yv[:2000])['whole_acc']:.4f}")
    return 0


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--synth", type=Path)
    ap.add_argument("--real", type=Path)
    ap.add_argument("--out", type=Path, default=Path("../../shared"))
    ap.add_argument("--epochs", type=int, default=8)
    ap.add_argument("--batch", type=int, default=128)
    ap.add_argument("--lr", type=float, default=1e-3)
    ap.add_argument("--seed", type=int, default=0)
    ap.add_argument("--eval-only", action="store_true")
    ap.add_argument("--model", type=Path)
    ap.add_argument("--quick", action="store_true", help="只用 4k 合成样本跑 1 轮，验证管线")
    ap.add_argument("--no-augment", action="store_true", help="关闭在线增强（对照实验用）")
    ap.add_argument("--backend", choices=("auto", "torch", "numpy"), default="auto",
                    help="训练后端：auto 优先 PyTorch CUDA，不可用时回退纯 numpy")
    a = ap.parse_args()

    if a.eval_only:
        model = json.loads(a.model.read_text(encoding="utf-8"))
        Xr, yr = load_dir(a.real)
        logits = ref_inference_int8(model, Xr)
        pred = logits.argmax(axis=-1)
        print("int8 real:", evaluate(pred, yr), "per_pos=", [round(v, 3) for v in per_position_acc(pred, yr)])
        return 0

    Xs, ys = load_dir(a.synth, limit=4000 if a.quick else None, seed=a.seed)
    n_val = max(1000, len(Xs) // 10)
    # load_dir 已打乱，这里切分才是随机划分
    Xv, yv, Xt, yt = Xs[:n_val], ys[:n_val], Xs[n_val:], ys[n_val:]
    check_balance(yt, "train"); check_balance(yv, "val")
    Xr = yr = None
    if a.real and a.real.exists():
        Xr, yr = load_dir(a.real, seed=a.seed)   # 真实集不做均衡断言：只有 49 张
    print(f"train={len(Xt)} val={len(Xv)} real={0 if Xr is None else len(Xr)}")
    print("train pos0 counts:", np.bincount(yt[:, 0], minlength=10).tolist())

    use_torch = False
    if a.backend in ("auto", "torch"):
        try:
            import torch
            if a.backend == "torch" or torch.cuda.is_available():
                use_torch = True
        except ImportError:
            if a.backend == "torch":
                raise SystemExit("指定了 --backend torch 但未安装 PyTorch")

    if use_torch:
        return _train_torch(a, Xt, yt, Xv, yv, Xr, yr)

    net = Net(a.seed)
    rng = np.random.default_rng(a.seed + 1)
    t = 0
    total_steps = a.epochs * ((len(Xt) + a.batch - 1) // a.batch)
    t0 = time.time()
    for ep in range(a.epochs):
        idx = rng.permutation(len(Xt))
        tot, nb = 0.0, 0
        train_char_hits, train_char_n = 0, 0
        for i in range(0, len(idx), a.batch):
            b = idx[i:i + a.batch]
            xb = augment(Xt[b], rng) if not a.no_augment else Xt[b]
            logits = net.forward(xb)
            loss, g = loss_and_grad(logits, yt[b])
            train_char_hits += int((logits.argmax(-1) == yt[b]).sum()); train_char_n += yt[b].size
            net.backward(g)
            t += 1
            # cosine lr：从 lr 衰减到 lr/20
            lr = a.lr * (0.05 + 0.95 * 0.5 * (1 + np.cos(np.pi * t / total_steps)))
            adam_step(net.params(), lr, t)
            tot += loss; nb += 1
        pv = net.predict(Xv)
        ev = evaluate(pv, yv)
        line = (f"ep {ep + 1}/{a.epochs} loss={tot / nb:.4f} train_char={train_char_hits / max(1, train_char_n):.3f} "
                f"val_whole={ev['whole_acc']:.4f} val_char={ev['char_acc']:.3f}")
        if Xr is not None:
            pr_ = net.predict(Xr)
            er = evaluate(pr_, yr)
            pp = per_position_acc(pr_, yr)
            line += f" | real_whole={er['whole']}/{er['n']} real_char={er['char_acc']:.3f} pos=" + "/".join(f"{v:.2f}" for v in pp)
            # 每轮存一份 checkpoint，便于事后做错误分析、比较不同轮次的域泛化；
            # 不是用真实集选最佳轮次（49 张太小，那会人工过拟合），最终部署仍取最后一轮
            export(net, a.out / f"ckpt-ep{ep + 1:02d}.json", {"epoch": ep + 1})
        print(line, f"[{time.time() - t0:.0f}s]", flush=True)

    # 最终导出 + 量化后验证
    meta = {"trained_at": time.strftime("%Y-%m-%dT%H:%M:%S"), "epochs": a.epochs, "batch": a.batch, "lr": a.lr,
            "train_n": int(len(Xt)), "synth_val_whole": ev["whole_acc"]}
    model = export(net, a.out / "captcha-cnn-v1.json", meta)
    sz = (a.out / "captcha-cnn-v1.json").stat().st_size
    print(f"exported {sz} bytes")
    if Xr is not None:
        pred_q = ref_inference_int8(model, Xr).argmax(axis=-1)
        er = evaluate(pred_q, yr)
        print(f"int8 real_whole={er['whole']}/{er['n']} ({er['whole_acc']:.3f}) char_acc={er['char_acc']:.4f} "
              f"pos=" + "/".join(f"{v:.2f}" for v in per_position_acc(pred_q, yr)))
        pv_q = ref_inference_int8(model, Xv[:2000]).argmax(axis=-1)
        print(f"int8 synth_val_whole={evaluate(pv_q, yv[:2000])['whole_acc']:.4f}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
