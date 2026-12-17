# -*- coding: utf-8 -*-
"""Independent check: which start is closer to the vocal onset — golden (stable-ts) or Qwen3?"""
import sys, os, re, statistics
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
import numpy as np, soundfile as sf, torch, torchaudio

WORK = r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0\songs\linzhixuan\work"
rows = []
for l in open(os.path.join(WORK, "karaoke_summary.txt"), encoding="utf-8"):
    m = re.match(r"\s*([\d.]+) -> \s*([\d.]+)\s+(.*)", l)
    if m:
        rows.append((float(m.group(1)), float(m.group(2)), m.group(3).split(" | ")[0].strip()))

wav, sr = sf.read(os.path.join(WORK, "htdemucs", "vocals", "audio.wav"), dtype="float32", always_2d=True)
mono = wav.mean(axis=1)
x16 = torchaudio.functional.resample(torch.from_numpy(mono), sr, 16000).numpy().astype("float32")

# RMS envelope 10 ms hop, 30 ms win
hop, win = 160, 480
n = (len(x16) - win) // hop
rms = np.sqrt(np.array([np.mean(x16[i * hop:i * hop + win] ** 2) for i in range(n)]) + 1e-12)
times = np.arange(n) * hop / 16000
thr = np.percentile(rms, 90) * 0.15

def onset_near(t, before=1.2, after=0.8):
    i0 = int((t - before) * 100)
    i1 = int((t + after) * 100)
    i0, i1 = max(i0, 1), min(i1, n - 1)
    for i in range(i0, i1):
        if rms[i] > thr and rms[i - 1] <= thr:
            return times[i]
    return None

print("thr=%.5f" % thr)
print("%-28s %8s %8s %8s" % ("line", "golden", "onset", "gold-onset"))
for gs, ge, gt in rows[:12]:
    o = onset_near(gs)
    if o is not None:
        print("%-28s %8.2f %8.2f %+8.2f" % (gt[:24], gs, o, o - gs))
