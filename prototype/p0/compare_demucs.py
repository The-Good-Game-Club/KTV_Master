# -*- coding: utf-8 -*-
"""A1: compare demucs.cpp vocals vs PyTorch htdemucs vocals."""
import numpy as np, soundfile as sf, os, json

BASE = r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0\songs\linzhixuan"
cpp_v = os.path.join(BASE, "demucscpp", "target_3_vocals.wav")
torch_v = os.path.join(BASE, "work", "htdemucs", "vocals", "audio.wav")

a, sr1 = sf.read(cpp_v, dtype="float32", always_2d=True)
b, sr2 = sf.read(torch_v, dtype="float32", always_2d=True)
print("cpp", a.shape, sr1, " torch", b.shape, sr2)

n = min(len(a), len(b))
a, b = a[:n], b[:n]
res = {}
for ch in range(min(a.shape[1], b.shape[1])):
    x, y = a[:, ch], b[:, ch]
    corr = float(np.corrcoef(x, y)[0, 1])
    # scale-invariant SDR
    alpha = float(np.dot(x, y) / max(np.dot(y, y), 1e-12))
    err = x - alpha * y
    sdr = float(10 * np.log10(max(np.dot(x, x), 1e-12) / max(np.dot(err, err), 1e-12)))
    res[f"ch{ch}"] = {"corr": round(corr, 4), "si_sdr_db": round(sdr, 2), "gain": round(alpha, 3)}
    print(f"ch{ch}: corr={corr:.4f}  SI-SDR={sdr:.2f} dB  gain={alpha:.3f}")

# also compare pow / file sizes
print("size cpp %.1fMB torch %.1fMB" % (os.path.getsize(cpp_v)/1e6, os.path.getsize(torch_v)/1e6))
json.dump(res, open(r"C:\Users\user\Desktop\KTV_Master_v2\prototype\p0\a1_demucs_compare.json", "w"), indent=1)
