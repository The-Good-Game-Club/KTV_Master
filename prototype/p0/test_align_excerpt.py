# -*- coding: utf-8 -*-
"""Test Qwen3-ForcedAligner on a short excerpt (17-70s) of IU vocals."""
import sys, os, re, json, time
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
import torch, soundfile as sf, numpy as np

CK = r"C:\Users\user\Desktop\KTV_Master_v2\checkpoints\IU - Give You My Heart (마음을 드려요)"
OUT = r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0"

rows = []
for l in open(os.path.join(CK, "karaoke_summary.txt"), encoding="utf-8"):
    m = re.match(r"\s*([\d.]+) -> \s*([\d.]+)\s+(.*)", l)
    if m:
        rows.append((float(m.group(1)), float(m.group(2)), m.group(3).split(" | ")[0].strip()))

wav, sr = sf.read(os.path.join(CK, "vocals.wav"), dtype="float32", always_2d=True)
x = wav.mean(axis=1)
import torchaudio
x16 = torchaudio.functional.resample(torch.from_numpy(x), sr, 16000).numpy()
sr = 16000

# excerpt 15s-70s, lines whose golden start is in that range
A, B = 15.0, 72.0
seg = x16[int(A * sr):int(B * sr)]
lines = [r for r in rows if r[0] >= A and r[1] <= B + 5]
text = "\n".join(r[2] for r in lines)
print("excerpt %.0f-%.0f (%.0fs), lines=%d" % (A, B, B - A, len(lines)))

from qwen_asr import Qwen3ForcedAligner
model = Qwen3ForcedAligner.from_pretrained("Qwen/Qwen3-ForcedAligner-0.6B", dtype=torch.float32, device_map="cpu")
print("langs:", model.get_supported_languages())

t0 = time.time()
res = model.align(audio=(seg, sr), text=text, language="Korean")
print("align %.1fs" % (time.time() - t0))
items = [(it.text, it.start_time, it.end_time) for it in res[0]]
zero = sum(1 for t, s, e in items if abs(e - s) < 1e-6)
print("items", len(items), "zero-duration", zero)
for it in items[:30]:
    print("  ", it)
json.dump({"items": items, "golden": lines, "offset": A}, open(os.path.join(OUT, "iu_align_excerpt.json"), "w", encoding="utf-8"), ensure_ascii=False)
