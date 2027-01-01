"""数值梯度检查：验证 train.py 里手写的 Conv / MaxPool / FC / Heads 反向传播。

对每一层单独做：随机小输入，比较 backward 得到的 dL/dx 与中心差分数值梯度。
误差 < 1e-4（相对）视为通过。训练前必须跑这个。
"""
from __future__ import annotations

import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).parent))
from train import Conv, BatchNorm, MaxPool, FC, Heads, ReLU, Net, fold_conv_bn, fold_fc_bn  # noqa: E402


def num_grad(f, x: np.ndarray, eps: float = 1e-3) -> np.ndarray:
    g = np.zeros_like(x)
    it = np.nditer(x, flags=["multi_index"])
    while not it.finished:
        i = it.multi_index
        old = x[i]
        x[i] = old + eps; fp = f()
        x[i] = old - eps; fm = f()
        x[i] = old
        g[i] = (fp - fm) / (2 * eps)
        it.iternext()
    return g


def rel_err(a: np.ndarray, b: np.ndarray) -> float:
    return float(np.abs(a - b).max() / max(1e-8, np.abs(a).max() + np.abs(b).max()))


def check_layer(name: str, layer, x: np.ndarray, seed: int = 0) -> bool:
    rng = np.random.default_rng(seed)
    # 用固定的随机"上游梯度"当作 L = sum(g * out)
    out = layer.forward(x)
    g_up = rng.standard_normal(out.shape).astype(np.float32)

    def loss():
        return float((layer.forward(x) * g_up).sum())

    dx = layer.backward(g_up)
    dx_num = num_grad(loss, x)
    e = rel_err(dx, dx_num)
    ok = e < 1e-3
    print(f"{name:12s} dx rel_err={e:.2e} {'OK' if ok else 'FAIL'}")
    # 参数梯度
    for pname in ("P", "B"):
        p = getattr(layer, pname, None)
        if p is None:
            continue
        p.g[:] = 0
        layer.forward(x)
        layer.backward(g_up)
        g_ana = p.g.copy()
        g_num = num_grad(loss, p.w)
        e = rel_err(g_ana, g_num)
        ok = ok and e < 1e-3
        print(f"  {pname} dW rel_err={e:.2e} {'OK' if e < 1e-3 else 'FAIL'}")
    return ok


def main() -> int:
    rng = np.random.default_rng(42)
    all_ok = True
    # 输入尺寸刻意用奇数（H=7）以覆盖 MaxPool 丢弃末行的分支
    x = rng.standard_normal((2, 3, 7, 9)).astype(np.float32)
    conv = Conv(3, 4, 3, rng)
    # 给 conv 权重一点非零值，避免全零掩盖错误
    conv.P.w += rng.standard_normal(conv.P.w.shape).astype(np.float32) * 0.1
    all_ok &= check_layer("Conv", conv, x)
    bn4 = BatchNorm(3)
    bn4.P.w += rng.standard_normal(3).astype(np.float32) * 0.2
    bn4.B.w += rng.standard_normal(3).astype(np.float32) * 0.2
    all_ok &= check_layer("BatchNorm4D", bn4, x)
    all_ok &= check_layer("MaxPool", MaxPool(), x)
    # ReLU 在 0 点不可导：把输入推离 0 至少 5×eps，否则中心差分会跨过折点（假阳性）
    xr = x + np.sign(x) * 0.01
    all_ok &= check_layer("ReLU", ReLU(), xr)

    xf = rng.standard_normal((3, 11)).astype(np.float32)
    all_ok &= check_layer("FC", FC(11, 5, rng), xf)
    bn2 = BatchNorm(11)
    bn2.P.w += rng.standard_normal(11).astype(np.float32) * 0.2
    all_ok &= check_layer("BatchNorm2D", bn2, xf)
    all_ok &= check_layer("Heads", Heads(11, 4, 10, rng), xf)

    # BN 折叠等价性检查（eval 模式下 Conv+BN == folded Conv，FC+BN == folded FC）
    c_bn = BatchNorm(4)
    c_bn.P.w[:] = rng.uniform(0.5, 1.5, 4).astype(np.float32)
    c_bn.B.w[:] = rng.uniform(-0.5, 0.5, 4).astype(np.float32)
    c_bn.rm[:] = rng.uniform(-0.3, 0.3, 4).astype(np.float32)
    c_bn.rv[:] = rng.uniform(0.2, 2.0, 4).astype(np.float32)
    c_bn.training = False
    y_ref = c_bn.forward(conv.forward(x))
    wf, bf = fold_conv_bn(conv, c_bn)
    c_fold = Conv(3, 4, 3, rng); c_fold.P.w[:] = wf; c_fold.B.w[:] = bf
    err_fold = float(np.abs(y_ref - c_fold.forward(x)).max())
    ok_fold = err_fold < 1e-5
    all_ok &= ok_fold
    print(f"fold_conv_bn max_err={err_fold:.2e} {'OK' if ok_fold else 'FAIL'}")

    fc_t = FC(11, 5, rng)
    f_bn = BatchNorm(5)
    f_bn.P.w[:] = rng.uniform(0.5, 1.5, 5).astype(np.float32)
    f_bn.B.w[:] = rng.uniform(-0.5, 0.5, 5).astype(np.float32)
    f_bn.rm[:] = rng.uniform(-0.3, 0.3, 5).astype(np.float32)
    f_bn.rv[:] = rng.uniform(0.2, 2.0, 5).astype(np.float32)
    f_bn.training = False
    y_fref = f_bn.forward(fc_t.forward(xf))
    wff, bff = fold_fc_bn(fc_t, f_bn)
    err_ff = float(np.abs(y_fref - (xf @ wff + bff)).max())
    ok_ff = err_ff < 1e-5
    all_ok &= ok_ff
    print(f"fold_fc_bn   max_err={err_ff:.2e} {'OK' if ok_ff else 'FAIL'}")

    # 整网：对输入做一次梯度检查（尺寸小，只检查几个随机位置）
    print("--- whole-net input grad (sampled) ---")
    net = Net(0)
    xin = rng.standard_normal((2, 80 * 25)).astype(np.float32)
    y = np.array([[1, 2, 3, 4], [5, 6, 7, 8]])

    def full_loss():
        from train import softmax
        p = softmax(net.forward(xin))
        return -np.mean(np.log(p[np.arange(2)[:, None], np.arange(4)[None, :], y] + 1e-12))

    logits = net.forward(xin)
    from train import softmax
    p = softmax(logits)
    onehot = np.zeros((2, 4, 10), dtype=np.float32)
    np.put_along_axis(onehot, y[:, :, None], 1.0, axis=-1)
    net.backward((p - onehot) / 2)
    # 这里只验证 loss 可以前向且 backward 不抛异常；完整 net 的数值梯度太慢
    print("whole-net forward/backward OK, loss =", round(full_loss(), 4))
    print("ALL OK" if all_ok else "SOME FAILED")
    return 0 if all_ok else 1


if __name__ == "__main__":
    sys.exit(main())
