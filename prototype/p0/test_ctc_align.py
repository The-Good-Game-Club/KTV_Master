# -*- coding: utf-8 -*-
"""P0-A3c: torchaudio MMS_FA (wav2vec2 CTC) forced alignment on the same blocks."""
import sys, os, re, statistics, time
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
import numpy as np, soundfile as sf, torch, torchaudio

WORK = r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0\songs\linzhixuan\work"
rows = []
for l in open(os.path.join(WORK, "karaoke_summary.txt"), encoding="utf-8"):
    m = re.match(r"\s*([\d.]+) -> \s*([\d.]+)\s+(.*)", l)
    if m:
        rows.append((float(m.group(1)), float(m.group(2)), m.group(3).split(" | ")[0].strip()))

wav, sr = sf.read(os.path.join(WORK, "htdemucs", "vocals", "audio.wav"), dtype="float32", always_2d=True)
x16 = torchaudio.functional.resample(torch.from_numpy(wav.mean(axis=1)), sr, 16000)

bundle = torchaudio.pipelines.MMS_FA
model = bundle.get_model(with_star=False).eval()
tokenizer = bundle.get_tokenizer()
aligner = bundle.get_aligner()

def align_block(bs, be):
    seg = x16[int(bs * 16000):int(be * 16000)]
    lines = [r for r in rows if bs <= (r[0] + r[1]) / 2 <= be]
    from pypinyin import lazy_pinyin
    # romanize: Chinese -> pinyin (no tone)
    ws = lazy_pinyin(" ".join(l[2] for l in lines), errors=lambda x: x.split())
    tokens = tokenizer(ws)
    t0 = time.time()
    with torch.inference_mode():
        emission, _ = model(seg[None])
    spans = aligner(emission[0], tokens)
    dt = time.time() - t0
    # map: each word may have several tokens; need boundary per line
    # rebuild per-char offsets by walking words
    per_word = []
    for wi, w in enumerate(ws):
        sp = spans[wi] if wi < len(spans) else []
        if sp:
            per_word.append((w, sp[0].start, sp[-1].end, len(sp)))
    return lines, per_word, dt

for bs, be in [(30.3, 43.0), (46.1, 68.4)]:
    lines, pw, dt = align_block(bs, be)
    print(f"=== block {bs}-{be}: {len(lines)} lines, {len(pw)} words, {dt:.1f}s")
    for w, s, e, nt in pw:
        if s is not None:
            print("  %-10s %7.2f %7.2f  (%d tok)" % (w, bs + s * 0.02, bs + e * 0.02, nt))
