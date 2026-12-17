# -*- coding: utf-8 -*-
"""P0-A3b: block-wise alignment (original time axis) vs golden."""
import sys, os, re, json, time, statistics
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
import torch, numpy as np, soundfile as sf, torchaudio

name = sys.argv[1] if len(sys.argv) > 1 else "linzhixuan"
BASE = os.path.join(r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0\songs", name)
WORK = os.path.join(BASE, "work")

rows = []
for l in open(os.path.join(WORK, "karaoke_summary.txt"), encoding="utf-8"):
    m = re.match(r"\s*([\d.]+) -> \s*([\d.]+)\s+(.*)", l)
    if m:
        rows.append((float(m.group(1)), float(m.group(2)), m.group(3).split(" | ")[0].strip()))

vocals = os.path.join(WORK, "htdemucs", "vocals", "audio.wav")
wav, sr = sf.read(vocals, dtype="float32", always_2d=True)
x16 = torchaudio.functional.resample(torch.from_numpy(wav.mean(axis=1)), sr, 16000).numpy().astype("float32")

from silero_vad import load_silero_vad, get_speech_timestamps
vad = load_silero_vad()
ts = get_speech_timestamps(torch.from_numpy(x16), vad, sampling_rate=16000,
                           min_silence_duration_ms=400, speech_pad_ms=150)
segs = [(t["start"] / 16000, t["end"] / 16000) for t in ts]

blocks = []
for a, b in segs:
    if blocks and a - blocks[-1][1] <= 2.0:
        blocks[-1][1] = b
    else:
        blocks.append([a, b])
print("blocks:", len(blocks), [(round(a, 1), round(b, 1)) for a, b in blocks[:10]])

from qwen_asr import Qwen3ForcedAligner
m = Qwen3ForcedAligner.from_pretrained("Qwen/Qwen3-ForcedAligner-0.6B", dtype=torch.float32, device_map="cpu")

ds, per_block, nlines = [], [], 0
for (bs, be) in blocks[:6]:
    lines = [r for r in rows if bs <= (r[0] + r[1]) / 2 <= be]
    if not lines:
        continue
    seg = x16[int(bs * 16000):int(be * 16000)]
    text = "\n".join(l[2] for l in lines)
    t0 = time.time()
    res = m.align(audio=(seg, 16000), text=text, language="Chinese")
    items = [(it.text, it.start_time + bs, it.end_time + bs) for it in res[0]]

    def norm(s):
        return re.sub(r"\s+", "", s)

    i, outs = 0, []
    for (g_s, g_e, g_t) in lines:
        tgt = norm(g_t); acc = ""; grp = []
        while i < len(items) and len(acc) < len(tgt):
            t, s, e = items[i]; acc += norm(t); grp.append((t, s, e)); i += 1
        if grp:
            outs.append((g_s, grp[0][1], max(x[2] for x in grp)))
    errs = [abs(a - g) for g, a, _ in outs]
    ds += [a - g for g, a, _ in outs]
    nlines += len(outs)
    per_block.append((round(bs, 1), round(be, 1), len(lines), round(statistics.median(errs), 2) if errs else None, round(time.time() - t0, 1)))
    print("block %.1f-%.1f lines=%d median_err=%.2fs align=%.1fs" % (bs, be, len(lines), statistics.median(errs) if errs else -1, time.time() - t0), flush=True)

print("TOTAL lines", nlines)
if ds:
    print("median |dStart| %.2fs  P90 %.2fs  max %.2f" % (
        statistics.median(map(abs, ds)), sorted(map(abs, ds))[int(0.9 * len(ds))], max(map(abs, ds))))
print("per block:", per_block)
