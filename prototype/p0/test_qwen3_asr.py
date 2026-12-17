# -*- coding: utf-8 -*-
"""B: test Qwen3-ASR-0.6B (singing-capable) timestamps on a Lin Zhixuan block."""
import sys, os, re, time
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
import numpy as np, soundfile as sf, torch, torchaudio

WORK = r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0\songs\linzhixuan\work"
wav, sr = sf.read(os.path.join(WORK, "htdemucs", "vocals", "audio.wav"), dtype="float32", always_2d=True)
x16 = torchaudio.functional.resample(torch.from_numpy(wav.mean(axis=1)), sr, 16000).numpy().astype("float32")

BS, BE = 30.3, 68.4
seg = x16[int(BS * 16000):int(BE * 16000)]
print("block", BS, BE, len(seg) / 16000, "s", flush=True)

from qwen_asr import Qwen3ASRModel
t0 = time.time()
m = Qwen3ASRModel.from_pretrained(
    "Qwen/Qwen3-ASR-0.6B",
    dtype=torch.float32,
    device_map="cpu",
    forced_aligner="Qwen/Qwen3-ForcedAligner-0.6B",
    forced_aligner_kwargs=dict(dtype=torch.float32, device_map="cpu"),
    max_new_tokens=512,
)
print("loaded in %.1fs" % (time.time() - t0), flush=True)

t0 = time.time()
res = m.transcribe(audio=(seg, 16000), language="Chinese", return_time_stamps=True)
print("transcribe %.1fs" % (time.time() - t0), flush=True)
r = res[0]
print("TEXT:", r.text)
print("LANG:", getattr(r, "language", None))
ts = getattr(r, "time_stamps", None)
print("stamps type:", type(ts), "len", len(ts) if ts else 0)
if ts:
    for i, s in enumerate(ts[:12]):
        print("  ", s)
