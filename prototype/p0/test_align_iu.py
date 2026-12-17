# -*- coding: utf-8 -*-
"""P0-A3: test Qwen3-ForcedAligner on IU vocals (no #SILENCE) vs golden timing."""
import sys, os, re, json, time
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
import torch, soundfile as sf, numpy as np

CK = r"C:\Users\user\Desktop\KTV_Master_v2\checkpoints\IU - Give You My Heart (마음을 드려요)"
OUT = r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0"

# --- golden timing from summary ---
rows = []
for l in open(os.path.join(CK, "karaoke_summary.txt"), encoding="utf-8"):
    m = re.match(r"\s*([\d.]+) -> \s*([\d.]+)\s+(.*)", l)
    if m:
        text = m.group(3).strip()
        ko = text.split(" | ")[0].strip()
        rows.append((float(m.group(1)), float(m.group(2)), ko))
print("golden lines:", len(rows))

lyrics = "\n".join(r[2] for r in rows)

# --- audio ---
wav, sr = sf.read(os.path.join(CK, "vocals.wav"), dtype="float32", always_2d=True)
x = wav.mean(axis=1)
print("audio", len(x) / sr, "s sr", sr)

# resample to 16k
if sr != 16000:
    import torchaudio
    x = torchaudio.functional.resample(torch.from_numpy(x), sr, 16000).numpy()
    sr = 16000
print("resampled", len(x) / sr, "s")

from qwen_asr import Qwen3ForcedAligner

t0 = time.time()
model = Qwen3ForcedAligner.from_pretrained(
    "Qwen/Qwen3-ForcedAligner-0.6B",
    dtype=torch.float32,
    device_map="cpu",
)
print("model loaded in %.1fs" % (time.time() - t0))

t0 = time.time()
res = model.align(audio=(x, sr), text=lyrics, language="Korean")
print("align took %.1fs" % (time.time() - t0))

r = res[0]
items = [(it.text, it.start_time, it.end_time) for it in r]
print("aligner items:", len(items))
json.dump({"items": items, "golden": rows}, open(os.path.join(OUT, "iu_align_result.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
for it in items[:20]:
    print(" ", it)
