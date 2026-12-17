# -*- coding: utf-8 -*-
"""P0-A2+A3: Silero VAD → trimmed audio → Qwen3-ForcedAligner → map back → compare golden."""
import sys, os, re, json, time
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
import torch, numpy as np, soundfile as sf, torchaudio

name = sys.argv[1] if len(sys.argv) > 1 else "linzhixuan"
BASE = r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0\songs" + "\\" + name
WORK = os.path.join(BASE, "work")
OUT = r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0"

# golden
rows = []
for l in open(os.path.join(WORK, "karaoke_summary.txt"), encoding="utf-8"):
    m = re.match(r"\s*([\d.]+) -> \s*([\d.]+)\s+(.*)", l)
    if m:
        rows.append((float(m.group(1)), float(m.group(2)), m.group(3).split(" | ")[0].strip()))
print("golden lines:", len(rows), flush=True)

vocals = os.path.join(WORK, "htdemucs", "vocals", "audio.wav")
if not os.path.exists(vocals):
    vocals = os.path.join(WORK, "vocals.wav")
wav, sr = sf.read(vocals, dtype="float32", always_2d=True)
x = wav.mean(axis=1)
x16 = torchaudio.functional.resample(torch.from_numpy(x), sr, 16000).numpy().astype("float32")
print("vocals %.1fs" % (len(x16) / 16000), flush=True)

# --- Silero VAD ---
from silero_vad import load_silero_vad, get_speech_timestamps
vad = load_silero_vad()
t0 = time.time()
ts = get_speech_timestamps(torch.from_numpy(x16), vad, sampling_rate=16000,
                           min_silence_duration_ms=400, speech_pad_ms=150)
print("VAD segments: %d (%.2fs)" % (len(ts), time.time() - t0), flush=True)
segs = [(t["start"] / 16000, t["end"] / 16000) for t in ts]
print("first 8:", [(round(a, 2), round(b, 2)) for a, b in segs[:8]])
gaps = [(round(segs[i][1], 1), round(segs[i + 1][0], 1)) for i in range(len(segs) - 1) if segs[i + 1][0] - segs[i][1] >= 2.0]
print("gaps >= 2s:", gaps[:12])

# --- build trimmed audio + map ---
parts = []
for a, b in segs:
    i0, i1 = int(a * 16000), int(b * 16000)
    parts.append(x16[i0:i1])
trim = np.concatenate(parts)
print("trimmed %.1fs (from %.1fs)" % (len(trim) / 16000, len(x16) / 16000), flush=True)

# map trimmed time -> original time
starts = np.cumsum([0] + [len(p) for p in parts[:-1]])
def map_back(t):
    i = int(np.searchsorted(starts, int(t * 16000), side="right") - 1)
    i = min(max(i, 0), len(parts) - 1)
    return segs[i][0] + (t - starts[i] / 16000)

lyrics = "\n".join(r[2] for r in rows)

from qwen_asr import Qwen3ForcedAligner
m = Qwen3ForcedAligner.from_pretrained("Qwen/Qwen3-ForcedAligner-0.6B", dtype=torch.float32, device_map="cpu")
t0 = time.time()
res = m.align(audio=(trim, 16000), text=lyrics, language="Chinese")
print("align %.1fs" % (time.time() - t0), flush=True)
items = [(it.text, it.start_time, it.end_time) for it in res[0]]
zero = sum(1 for t, s, e in items if abs(e - s) < 1e-6)
print("items", len(items), "zero-duration", zero)

# line-level compare (map back)
def norm(s): return re.sub(r"\s+", "", s)
grp_all, i = [], 0
for gs, ge, gt in rows:
    tgt = norm(gt); acc = ""; grp = []
    while i < len(items) and len(acc) < len(tgt):
        t, s, e = items[i]; acc += norm(t); grp.append((t, map_back(s), map_back(e))); i += 1
    grp_all.append((gs, ge, gt, grp))

import statistics
ds, de, bad = [], [], []
for gs, ge, gt, grp in grp_all:
    if not grp: continue
    a_s, a_e = grp[0][1], max(x[2] for x in grp)
    ds.append(a_s - gs); de.append(a_e - ge)
    if abs(a_s - gs) > 0.5:
        bad.append((gt[:24], f"{gs:.2f}->{a_s:.2f}"))
print("lines matched %d/%d" % (len(ds), len(rows)))
print("median |dStart| %.2fs   P90 %.2fs   >0.5s: %d" % (
    statistics.median(map(abs, ds)), sorted(map(abs, ds))[int(0.9 * len(ds))], len(bad)))
for b in bad[:10]: print("   ", b)
json.dump({"rows": rows, "vad": segs, "items": items, "mapped": [(t, map_back(s), map_back(e)) for t, s, e in items]},
          open(os.path.join(OUT, f"vad_align_{name}.json"), "w", encoding="utf-8"), ensure_ascii=False)
