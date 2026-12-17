# -*- coding: utf-8 -*-
"""P0 tail A: auto-map plain-text lyrics to VAD blocks (no golden), then refine per block."""
import sys, os, re, time, statistics
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
import numpy as np, soundfile as sf, torch, torchaudio

WORK = r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0\songs\linzhixuan\work"
# golden (only for scoring, NOT used in the algorithm)
rows = []
for l in open(os.path.join(WORK, "karaoke_summary.txt"), encoding="utf-8"):
    m = re.match(r"\s*([\d.]+) -> \s*([\d.]+)\s+(.*)", l)
    if m:
        rows.append((float(m.group(1)), float(m.group(2)), m.group(3).split(" | ")[0].strip()))
lines = [r[2] for r in rows]

wav, sr = sf.read(os.path.join(WORK, "htdemucs", "vocals", "audio.wav"), dtype="float32", always_2d=True)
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
print("blocks:", len(blocks), "lines:", len(lines))

from qwen_asr import Qwen3ForcedAligner
m = Qwen3ForcedAligner.from_pretrained("Qwen/Qwen3-ForcedAligner-0.6B", dtype=torch.float32, device_map="cpu")


def group(items, n_lines):
    """group flat token items into n_lines by char-count."""
    out, k = [], 0
    for li in range(n_lines):
        tgt = len(re.sub(r"\s+", "", lines_target[li]))
        acc, grp = 0, []
        while k < len(items) and acc < tgt:
            t, s, e = items[k]; acc += len(re.sub(r"\s+", "", t)); grp.append((t, s, e)); k += 1
        out.append(grp)
    return out


# ---------- pass 1: rough full-song alignment ----------
t0 = time.time()
res = m.align(audio=(x16, 16000), text="\n".join(lines), language="Chinese")
rough = [(it.text, it.start_time, it.end_time) for it in res[0]]
print("pass1 %.1fs items %d" % (time.time() - t0, len(rough)))
lines_target = lines
gr = group(rough, len(lines))
rough_mid = [((g[0][1] + g[-1][2]) / 2) if g else 0 for g in gr]

# assign each line to a block by rough mid time
def block_of(t):
    best, bi = 1e9, 0
    for i, (bs, be) in enumerate(blocks):
        if bs <= t <= be:
            return i
        d = min(abs(t - bs), abs(t - be))
        if d < best: best, bi = d, i
    return bi

assign = [block_of(t) for t in rough_mid]
print("assignment counts per block:", {i: assign.count(i) for i in set(assign)})

# golden assignment (for scoring only)
gold_assign = []
for gs, ge, gt in rows:
    mid = (gs + ge) / 2
    gold_assign.append(block_of(mid))
same = sum(1 for a, b in zip(assign, gold_assign) if a == b)
print("assignment accuracy vs golden: %d/%d (%.0f%%)" % (same, len(lines), 100 * same / len(lines)))

# ---------- pass 2: refine per block with assigned lines ----------
errs = []
for bi, (bs, be) in enumerate(blocks):
    idx = [i for i, a in enumerate(assign) if a == bi]
    if not idx: continue
    seg = x16[int(bs * 16000):int(be * 16000)]
    text = "\n".join(lines[i] for i in idx)
    lines_target = [lines[i] for i in idx]
    r = m.align(audio=(seg, 16000), text=text, language="Chinese")
    items = [(t, s + bs, e + bs) for t, s, e in [(x.text, x.start_time, x.end_time) for x in r[0]]]
    g2 = group(items, len(idx))
    for gi, i in enumerate(idx):
        if g2[gi]:
            a_s = g2[gi][0][1]
            errs.append((i, abs(a_s - rows[i][0])))
ds = [e for _, e in errs]
print("refined lines:", len(ds))
print("median |err| %.2fs  P90 %.2fs  max %.2f" % (statistics.median(ds), sorted(ds)[int(0.9 * len(ds))], max(ds)))
print("worst 8:", sorted(errs, key=lambda x: -x[1])[:8])
