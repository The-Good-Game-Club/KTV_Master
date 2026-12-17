# -*- coding: utf-8 -*-
"""Compare MMS_FA (pinyin CTC) line starts with golden."""
import sys, os, re, statistics
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
import numpy as np, soundfile as sf, torch, torchaudio
from pypinyin import lazy_pinyin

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

blocks = [(30.3, 43.0), (46.1, 68.4), (72.4, 76.4), (80.3, 84.2), (86.4, 88.3), (98.2, 99.2), (102.7, 103.3), (110.1, 112.1), (117.9, 120.2), (144.4, 176.0)]

ds = []
for bs, be in blocks:
    lines = [r for r in rows if bs <= (r[0] + r[1]) / 2 <= be]
    if not lines: continue
    seg = x16[int(bs * 16000):int(be * 16000)]
    ws = lazy_pinyin(" ".join(l[2] for l in lines), errors=lambda x: x.split())
    tokens = tokenizer(ws)
    with torch.inference_mode():
        emission, _ = model(seg[None])
    spans = aligner(emission[0], tokens)
    # line start: first syllable of each line
    wi = 0
    for gs, ge, gt in lines:
        n_syl = len(lazy_pinyin(gt))
        if wi < len(spans):
            st = bs + spans[wi][0].start * 0.02
            race = st - gs
            ds.append(race)
            print("%-24s golden %7.2f  mms %7.2f  %+6.2f" % (gt[:22], gs, st, race))
        wi += n_syl

print("\nN=%d  median |err| %.2fs  P90 %.2fs  max %.2f" % (
    len(ds), statistics.median(map(abs, ds)), sorted(map(abs, ds))[int(0.9 * len(ds))], max(map(abs, ds))))
