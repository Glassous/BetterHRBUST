"""
BetterHRBUST 宣传片独立动作音效合成器（10 种高质感 UI / 转场音效 WAV）
"""
import os
import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, filtfilt

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SFX_DIR = os.path.join(ROOT, "build", "sfx")
os.makedirs(SFX_DIR, exist_ok=True)
SR = 44100
TAU = 2.0 * np.pi
rng = np.random.default_rng(77)


def span(d):
    return np.arange(max(1, int(round(d * SR)))) / SR


def bandpass(x, f1, f2):
    b, a = butter(2, [max(0.002, f1 / (0.5 * SR)), min(0.95, f2 / (0.5 * SR))], btype="band")
    return filtfilt(b, a, x)


def lowpass(x, fc):
    b, a = butter(2, min(0.95, fc / (0.5 * SR)), btype="low")
    return filtfilt(b, a, x)


def save_sfx(name, mono_or_stereo):
    arr = np.asarray(mono_or_stereo, dtype=np.float64)
    if arr.ndim == 1:
        arr = np.vstack([arr, arr])
    peak = float(np.max(np.abs(arr)))
    assert np.isfinite(peak) and peak > 1e-4, f"Bad SFX {name}"
    arr = arr / peak * 0.88
    p = os.path.join(SFX_DIR, f"{name}.wav")
    wavfile.write(p, SR, (arr.T * 32767.0).astype(np.int16))
    return p


def make_whoosh(dur, f_lo, f_hi, sharp=1.0):
    t = span(dur)
    env = np.sin(np.pi * (t / dur)) ** (1.6 * sharp)
    noise = rng.normal(0, 1, len(t))
    sw = bandpass(noise, f_lo, f_hi) * env
    sub = np.sin(TAU * np.cumsum(np.linspace(f_lo * 0.4, f_hi * 0.12, len(t))) / SR) * env * 0.35
    return lowpass(sw + sub, f_hi * 1.1)


# 1. 光刃竖切擦除
t = span(0.48)
blade = make_whoosh(0.48, 420, 4200, 1.1)
shing = np.sin(TAU * (1200 + 2400 * np.exp(-t / 0.14)) * t) * np.exp(-t / 0.16) * 0.28
save_sfx("whoosh_blade", blade + shing)

# 2. 柔和转场推近
save_sfx("whoosh_soft", make_whoosh(0.38, 220, 1900, 0.9))

# 3. 胶囊色彩漫延转场
t = span(0.46)
wm = make_whoosh(0.46, 300, 2600, 0.9)
rise = np.sin(TAU * np.cumsum(np.linspace(380, 880, len(t))) / SR) * np.sin(np.pi * t / 0.46) * 0.25
save_sfx("whoosh_morph", wm + rise)

# 4. 竖向高速甩镜
save_sfx("whip_up", make_whoosh(0.30, 520, 5600, 1.35))

# 5. 镜头拉远生态矩阵
save_sfx("whoosh_zoom", make_whoosh(0.58, 180, 2800, 0.85))

# 6. 清脆卡片弹出 pop
t = span(0.16)
f = 520 * np.exp(-t / 0.025) + 290
pop = np.sin(TAU * np.cumsum(f) / SR) * (1 - np.exp(-t / 0.003)) * np.exp(-t / 0.032)
save_sfx("pop", pop)

# 7. 细密刻度点亮 tick
t = span(0.09)
tick = np.sin(TAU * 1760 * t) * np.exp(-t / 0.014) + 0.4 * np.sin(TAU * 3520 * t) * np.exp(-t / 0.008)
save_sfx("tick", tick)

# 8. 超级岛标志性「叮咚」提醒音（双音清透钟声 A5 -> D6）
t = span(0.75)
n1 = (np.sin(TAU * 880 * t) + 0.3 * np.sin(TAU * 1760 * t)) * (1 - np.exp(-t / 0.004)) * np.exp(-t / 0.18)
t2 = np.maximum(0.0, t - 0.125)
m2 = (t >= 0.125).astype(float)
n2 = m2 * (np.sin(TAU * 1174.66 * t2) + 0.28 * np.sin(TAU * 2349.32 * t2)) * (1 - np.exp(-t2 / 0.004)) * np.exp(-t2 / 0.34)
save_sfx("island_chime", n1 * 0.75 + n2)

# 9. 点击展开虹膜转场
t = span(0.42)
click = np.sin(TAU * 1400 * t) * np.exp(-t / 0.009) * 0.7
bloom = np.sin(TAU * np.cumsum(np.linspace(440, 1175, len(t))) / SR) * np.exp(-t / 0.16) * 0.45
save_sfx("click_iris", click + bloom + make_whoosh(0.42, 400, 3200, 1.0) * 0.5)

# 10. AI 确认微光提示音（柔和三和弦琶音）
t = span(0.68)
shimmer = np.zeros_like(t)
for idx, freq in enumerate([587.33, 739.99, 880.0, 1174.66]):
    dt = np.maximum(0.0, t - idx * 0.045)
    mask = (t >= idx * 0.045).astype(float)
    shimmer += mask * np.sin(TAU * freq * dt) * (1 - np.exp(-dt / 0.005)) * np.exp(-dt / 0.26)
save_sfx("ai_shimmer", shimmer)

# 11. 卡片翻转声
t = span(0.20)
flip = bandpass(rng.normal(0, 1, len(t)), 1200, 5200) * np.sin(np.pi * t / 0.20) ** 2
flip += np.sin(TAU * 680 * t) * np.exp(-t / 0.028) * 0.35
save_sfx("card_flip", flip)

# 12. 聚能绽放吉祥物
t = span(0.70)
swoop = make_whoosh(0.70, 220, 3800, 0.9) * 0.65
chord_b = sum(
    np.sin(TAU * fr * np.maximum(0.0, t - 0.18)) * (t >= 0.18) * np.exp(-np.maximum(0.0, t - 0.18) / 0.32)
    for fr in [293.66, 440.0, 587.33, 739.99]
) * 0.35
save_sfx("converge_bloom", swoop + chord_b)

# 13. 落版温暖和弦铃音
t = span(1.35)
bell = sum(
    (np.sin(TAU * fr * t) + 0.2 * np.sin(TAU * fr * 2.0 * t) * np.exp(-t / 0.18))
    * (1 - np.exp(-t / 0.006)) * np.exp(-t / 0.58)
    for fr in [587.33, 739.99, 880.0, 1108.73]
)
save_sfx("end_bell", bell)

print(f"[audio] generated 13 crisp SFX WAVs in {SFX_DIR}")
