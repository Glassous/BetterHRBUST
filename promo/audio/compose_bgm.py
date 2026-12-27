"""
BetterHRBUST 竖屏宣传片原创 120 BPM 分段配乐合成器 (52.0s, 44100 Hz Stereo)
结构严格对齐 plan.json 的 8 幕镜头边界（26 小节 @ 120 BPM = 52.000s）。
风格：晴蓝极夜 · 现代轻快科技电子（暖电钢 + 马林巴拨弦 + 柔和底鼓/沙锤 + 氛围弦乐铺底）。
"""
import os
import json
import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, filtfilt

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PLAN = json.load(open(os.path.join(ROOT, "plan.json"), "r", encoding="utf-8"))
DUR = float(PLAN["format"]["duration"])
SR = int(PLAN["audio"]["sampleRate"])
BPM = float(PLAN["format"]["bpm"])
BEAT = 60.0 / BPM  # 0.5 s
N = int(round(DUR * SR))
TAU = 2.0 * np.pi
rng = np.random.default_rng(2026)

BUILD_DIR = os.path.join(ROOT, "build")
os.makedirs(BUILD_DIR, exist_ok=True)


def m2f(midi):
    return 440.0 * (2.0 ** ((midi - 69.0) / 12.0))


def span(dur):
    return np.arange(max(1, int(round(dur * SR)))) / SR


def lowpass(x, fc, order=2):
    if len(x) < 16:
        return x
    b, a = butter(order, min(0.95, fc / (0.5 * SR)), btype="low")
    return filtfilt(b, a, x)


def highpass(x, fc, order=2):
    if len(x) < 16:
        return x
    b, a = butter(order, max(0.002, fc / (0.5 * SR)), btype="high")
    return filtfilt(b, a, x)


mix = np.zeros((2, N), dtype=np.float64)


def put(sig, t0, gain=1.0, pan=0.5):
    i = int(round(t0 * SR))
    if i >= N:
        return
    start_s = 0
    if i < 0:
        start_s = -i
        i = 0
    n = min(len(sig) - start_s, N - i)
    if n <= 0:
        return
    seg = sig[start_s : start_s + n] * gain
    l_g = np.cos(pan * np.pi * 0.5)
    r_g = np.sin(pan * np.pi * 0.5)
    mix[0, i : i + n] += seg * l_g
    mix[1, i : i + n] += seg * r_g


def synth_epiano(midi, dur):
    """温暖清透的现代电钢音色（Rhodes 风格）"""
    t = span(dur)
    f = m2f(midi)
    env = (1.0 - np.exp(-t / 0.012)) * np.exp(-t / max(0.35, dur * 0.65))
    bell = np.sin(TAU * f * 3.0 * t) * np.exp(-t / 0.08) * 0.14
    body = np.sin(TAU * f * t) + 0.24 * np.sin(TAU * 2.0 * f * t) * np.exp(-t / 0.4)
    trem = 1.0 + 0.05 * np.sin(TAU * 4.5 * t)
    return (body + bell) * env * trem


def synth_marimba(midi, dur=0.45):
    """清脆轻快的马林巴/拨弦音色"""
    t = span(dur)
    f = m2f(midi)
    env = (1.0 - np.exp(-t / 0.004)) * np.exp(-t / 0.14)
    s = np.sin(TAU * f * t) + 0.22 * np.sin(TAU * 4.0 * f * t) * np.exp(-t / 0.03)
    return s * env


def synth_pad(notes, dur):
    """宽阔柔和的立体声科技氛围铺底"""
    t = span(dur)
    fade_in = np.minimum(1.0, t / 0.45)
    fade_out = np.minimum(1.0, np.maximum(0.0, (dur - t) / 0.55))
    env = fade_in * fade_out
    out = np.zeros_like(t)
    for m in notes:
        f = m2f(m)
        out += 0.5 * np.sin(TAU * f * t) + 0.25 * np.sin(TAU * f * 1.003 * t) + 0.25 * np.sin(TAU * f * 0.997 * t)
    out /= max(1, len(notes))
    return lowpass(out * env, 1800)


def synth_bass(midi, dur):
    t = span(dur)
    f = m2f(midi)
    env = (1.0 - np.exp(-t / 0.015)) * np.exp(-t / max(0.3, dur * 0.85))
    s = np.sin(TAU * f * t) + 0.35 * np.sin(TAU * 2.0 * f * t) * np.exp(-t / 0.25)
    return lowpass(s * env, 320)


def synth_kick():
    t = span(0.22)
    freq = 125.0 * np.exp(-t / 0.032) + 46.0
    phase = TAU * np.cumsum(freq) / SR
    click = np.sin(TAU * 1600 * t) * np.exp(-t / 0.005) * 0.12
    return (np.sin(phase) * np.exp(-t / 0.085) + click) * 0.72


def synth_hat(open_hat=False):
    d = 0.16 if open_hat else 0.055
    t = span(d)
    noise = rng.normal(0, 1, len(t))
    hp = highpass(noise, 7200)
    return hp * np.exp(-t / (0.06 if open_hat else 0.018)) * 0.16


def synth_rim():
    t = span(0.08)
    tone = np.sin(TAU * 920 * t) * np.exp(-t / 0.012)
    snap = highpass(rng.normal(0, 1, len(t)), 2400) * np.exp(-t / 0.018) * 0.35
    return (tone + snap) * 0.32


# 和弦进行：Dmaj7 -> Aadd9 -> Bm7 -> Gmaj7（明快、现代、有科技学院感）
CHORDS = [
    ([62, 66, 69, 73], 38),  # Dmaj7, D2
    ([57, 61, 64, 71], 45),  # Aadd9, A2
    ([59, 62, 66, 69], 47),  # Bm7,   B2
    ([55, 59, 62, 66], 43),  # Gmaj7, G2
]

# 亮眼主旋律片段（基于 D 大调五声音阶）
ARP_PATTERNS = [
    [74, 78, 81, 85, 81, 78, 76, 78],
    [73, 76, 81, 83, 81, 76, 74, 76],
    [74, 78, 81, 86, 81, 78, 74, 73],
    [71, 74, 78, 81, 78, 74, 76, 78],
]

kick_wav = synth_kick()
hat_closed = synth_hat(False)
hat_open = synth_hat(True)
rim_wav = synth_rim()

TOTAL_BARS = int(round(DUR / (4.0 * BEAT)))  # 26 bars at 120 BPM

for bar in range(TOTAL_BARS):
    t_bar = bar * 4.0 * BEAT
    # Repeat the two-bar progression over the unfold, preserving the original ending.
    section_bar = bar if bar < 18 else bar - 2
    chord, bass_midi = CHORDS[section_bar % 4]
    arp = ARP_PATTERNS[section_bar % 4]

    # 段落能量映射（对齐 8 幕节奏）
    if bar < 2:          # 0-4s Hook：轻悬念切入，第 1 秒起鼓
        energy = 0.55
        drums = bar >= 1
        use_arp = bar >= 1
        use_pad = True
    elif bar < 6:        # 4-12s Dashboard：轻快律动
        energy = 0.78
        drums = True
        use_arp = True
        use_pad = True
    elif bar < 9:        # 12-18s Super Island & Timetable：通透留白
        energy = 0.72
        drums = True
        use_arp = (bar % 2 == 0)
        use_pad = True
    elif bar < 12:       # 18-24s GPA & Algorithms：活跃清晰节拍
        energy = 0.85
        drums = True
        use_arp = True
        use_pad = True
    elif bar < 15:       # 24-30s AI Assistant：丝滑柔和科技感
        energy = 0.70
        drums = True
        use_arp = False
        use_pad = True
    elif bar < 18:       # 30-36s Tools Trio：紧凑推进
        energy = 0.84
        drums = True
        use_arp = True
        use_pad = False
    elif bar < 20:       # Duo handoff
        energy = 0.72
        drums = True
        use_arp = False
        use_pad = True
    elif bar < 23:       # 40-46s 6-Platform Matrix：全编制副歌高潮
        energy = 1.00
        drums = True
        use_arp = True
        use_pad = True
    else:                # 46-52s End Card：温暖收尾
        energy = 0.62 if section_bar < 23 else 0.42
        drums = section_bar == 21
        use_arp = section_bar == 21
        use_pad = True

    # 1. 氛围 Pad
    if use_pad:
        pad = synth_pad(chord, 4.0 * BEAT + 0.35)
        put(pad, t_bar, gain=0.22 * energy, pan=0.45)
        put(pad, t_bar + 0.015, gain=0.18 * energy, pan=0.58)

    # 2. 电钢和弦（第 1 拍与第 2.5 拍轻律动）
    for idx, m in enumerate(chord):
        p = 0.32 + 0.12 * idx
        put(synth_epiano(m, 1.8), t_bar + idx * 0.012, gain=0.14 * energy, pan=p)
        if section_bar < 22:
            put(synth_epiano(m, 1.1), t_bar + 2.5 * BEAT + idx * 0.01, gain=0.09 * energy, pan=1.0 - p)

    # 3. 低音 Bass
    if bar >= 1 and section_bar < 23:
        put(synth_bass(bass_midi, 1.9 * BEAT), t_bar, gain=0.34 * energy, pan=0.5)
        put(synth_bass(bass_midi, 1.4 * BEAT), t_bar + 2.5 * BEAT, gain=0.25 * energy, pan=0.5)
    elif section_bar == 23:
        put(synth_bass(38, 3.8 * BEAT), t_bar, gain=0.26, pan=0.5)

    # 4. 马林巴/晶莹拨弦琶音
    if use_arp:
        for step, note_m in enumerate(arp):
            t_step = t_bar + step * 0.5 * BEAT
            vel = 0.14 if step % 2 == 0 else 0.095
            pan = 0.25 if step % 2 == 0 else 0.75
            put(synth_marimba(note_m, 0.38), t_step, gain=vel * energy, pan=pan)
            if energy >= 0.95 and step in (0, 3, 6):
                put(synth_marimba(note_m + 12, 0.30), t_step, gain=0.06, pan=1.0 - pan)

    # 5. 节奏组（柔和四拍轻鼓 + 切分 Rim + 轻快 Hi-Hat）
    if drums:
        put(kick_wav, t_bar, gain=0.55 * energy, pan=0.5)
        put(kick_wav, t_bar + 2.0 * BEAT, gain=0.48 * energy, pan=0.5)
        if energy >= 0.82:
            put(kick_wav, t_bar + 3.5 * BEAT, gain=0.32 * energy, pan=0.5)
        put(rim_wav, t_bar + 1.0 * BEAT, gain=0.40 * energy, pan=0.46)
        put(rim_wav, t_bar + 3.0 * BEAT, gain=0.42 * energy, pan=0.54)
        for h in range(8):
            is_open = (h == 7 and energy >= 0.80)
            put(hat_open if is_open else hat_closed, t_bar + h * 0.5 * BEAT, gain=(0.45 if h % 2 else 0.30) * energy, pan=0.62 if h % 2 else 0.38)

# 结尾温暖解决和弦 Dmaj9（50.0s -> 52.0s 自然渐弱收尾）
for idx, m in enumerate([62, 66, 69, 73, 76]):
    put(synth_epiano(m, 2.2), DUR - 2.2 + idx * 0.035, gain=0.14, pan=0.25 + 0.12 * idx)

# 轻微立体声延迟空间感（柔和回声）
delay_samples = int(0.375 * SR)
wet = np.zeros_like(mix)
wet[0, delay_samples:] = mix[1, :-delay_samples] * 0.16
wet[1, delay_samples:] = mix[0, :-delay_samples] * 0.16
mix += wet

# 开头 30ms 顺滑起音 + 结尾 1.4s 柔和收束
fade_in_n = int(0.03 * SR)
fade_out_n = int(1.4 * SR)
mix[:, :fade_in_n] *= np.linspace(0.0, 1.0, fade_in_n)
mix[:, -fade_out_n:] *= np.linspace(1.0, 0.0, fade_out_n) ** 1.6

peak = float(np.max(np.abs(mix)))
assert np.isfinite(peak) and peak > 1e-3 and mix.shape == (2, N), f"Invalid BGM buffer: peak={peak}, shape={mix.shape}"
norm = mix / max(peak, 1e-6) * 0.82
out_path = os.path.join(BUILD_DIR, "bgm.wav")
wavfile.write(out_path, SR, (norm.T * 32767.0).astype(np.int16))
print(f"[audio] synthesized BGM -> {out_path} ({DUR}s, {N} samples, peak={peak:.3f})")
