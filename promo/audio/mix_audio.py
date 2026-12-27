"""
BetterHRBUST 宣传片自动闪避混音管线 (Ducking Mixer + 质量验证报告)
- 读取 plan.json 中全部音效 Cue，自动在关键音效落点平滑压低 BGM（默认 -2 dB ~ -6.5 dB）
- 若存在 promo/audio/custom-bgm.wav，优先作为 BGM 替换源
- 输出精确对齐 52.0s * 44100 Hz 的母带 promo/assets/audio/mix.wav 与 promo/build/audio-mix.json
"""
import os
import json
import numpy as np
from scipy.io import wavfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PLAN = json.load(open(os.path.join(ROOT, "plan.json"), "r", encoding="utf-8"))
DUR = float(PLAN["format"]["duration"])
SR = int(PLAN["audio"]["sampleRate"])
N = int(round(DUR * SR))

BUILD_DIR = os.path.join(ROOT, "build")
OUT_AUDIO_DIR = os.path.join(ROOT, "assets", "audio")
os.makedirs(OUT_AUDIO_DIR, exist_ok=True)


def load_stereo(path):
    sr, data = wavfile.read(path)
    if sr != SR:
        raise ValueError(f"Sample rate mismatch for {path}: {sr} != {SR}")
    arr = data.astype(np.float64)
    if data.dtype == np.int16:
        arr /= 32767.0
    elif data.dtype == np.int32:
        arr /= 2147483647.0
    if arr.ndim == 1:
        arr = np.column_stack([arr, arr])
    return arr.T  # shape (2, samples)


custom_bgm = os.path.join(ROOT, "audio", "custom-bgm.wav")
bgm_src = custom_bgm if os.path.exists(custom_bgm) else os.path.join(BUILD_DIR, "bgm.wav")
bgm_raw = load_stereo(bgm_src)

bgm = np.zeros((2, N), dtype=np.float64)
copy_n = min(N, bgm_raw.shape[1])
bgm[:, :copy_n] = bgm_raw[:, :copy_n]

# 构造平滑闪避包络（Ducking Envelope）
duck_env = np.ones(N, dtype=np.float64)
sfx_bus = np.zeros((2, N), dtype=np.float64)
cue_report = []

for cue in PLAN["audio"]["cues"]:
    t0 = float(cue["time"])
    name = cue["sfx"]
    gain = float(cue.get("gain", 0.75))
    duck_db = float(cue.get("duckDb", -3.0))
    sfx_path = os.path.join(BUILD_DIR, "sfx", f"{name}.wav")
    if not os.path.exists(sfx_path):
        raise FileNotFoundError(f"Missing SFX file: {sfx_path}")
    sig = load_stereo(sfx_path)
    start_i = max(0, int(round(t0 * SR)))
    seg_n = min(sig.shape[1], N - start_i)
    if seg_n > 0:
        sfx_bus[:, start_i : start_i + seg_n] += sig[:, :seg_n] * gain

    # 平滑压低 BGM：提前 25ms 启动，覆盖 SFX 主体，260ms 顺滑回升
    target_gain = 10.0 ** (duck_db / 20.0)
    att = int(0.025 * SR)
    hold = min(int(0.28 * SR), seg_n)
    rel = int(0.26 * SR)
    a0 = max(0, start_i - att)
    a1 = min(N, start_i)
    h1 = min(N, start_i + hold)
    r1 = min(N, h1 + rel)

    if a1 > a0:
        curve = np.linspace(1.0, target_gain, a1 - a0)
        duck_env[a0:a1] = np.minimum(duck_env[a0:a1], curve)
    if h1 > a1:
        duck_env[a1:h1] = np.minimum(duck_env[a1:h1], target_gain)
    if r1 > h1:
        curve = np.linspace(target_gain, 1.0, r1 - h1)
        duck_env[h1:r1] = np.minimum(duck_env[h1:r1], curve)

    cue_report.append({
        "time": t0,
        "sfx": name,
        "gain": gain,
        "duckDb": duck_db,
        "peak": round(float(np.max(np.abs(sig)) * gain), 4),
        "note": cue.get("note", "")
    })

bgm_gain = float(PLAN["audio"].get("bgmGain", 0.72))
master = bgm * bgm_gain * duck_env[np.newaxis, :] + sfx_bus * 0.85

# 软限幅防削波 + 归一化到 -1.0 dBFS (0.891)
peak = float(np.max(np.abs(master)))
assert np.isfinite(peak) and peak > 1e-3 and master.shape == (2, N), f"Master audio invalid: peak={peak}"
if peak > 0.89:
    master = np.tanh(master / peak * 1.15) / np.tanh(1.15) * 0.89

final_peak = float(np.max(np.abs(master)))
rms = float(np.sqrt(np.mean(master ** 2)))
rms_db = 20.0 * np.log10(max(rms, 1e-9))
peak_db = 20.0 * np.log10(max(final_peak, 1e-9))

out_wav = os.path.join(OUT_AUDIO_DIR, "mix.wav")
wavfile.write(out_wav, SR, (master.T * 32767.0).astype(np.int16))

report = {
    "output": out_wav,
    "bgmSource": bgm_src,
    "sampleRate": SR,
    "durationSeconds": DUR,
    "samples": N,
    "peakLinear": round(final_peak, 4),
    "peakDbfs": round(peak_db, 2),
    "rmsDbfs": round(rms_db, 2),
    "cueCount": len(cue_report),
    "cues": cue_report
}
report_path = os.path.join(BUILD_DIR, "audio-mix.json")
with open(report_path, "w", encoding="utf-8") as f:
    json.dump(report, f, ensure_ascii=False, indent=2)

print(f"[audio] mixed master -> {out_wav} | samples={N} | peak={peak_db:.2f} dBFS | rms={rms_db:.2f} dBFS | cues={len(cue_report)}")
