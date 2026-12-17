import os
import numpy as np, soundfile as sf

tmp = os.path.expandvars(r"%LOCALAPPDATA%\Temp\ktv_parity")
for name in ["android_vocals.wav", os.path.join("demucs_out", "android_cmp_vocals.wav")]:
    x, sr = sf.read(os.path.join(tmp, name), always_2d=True)
    m = x.mean(axis=1)
    hop = int(0.1 * sr)
    n = len(m) // hop
    rms = np.sqrt((m[:n * hop].reshape(n, hop) ** 2).mean(axis=1) + 1e-12)
    db = 20 * np.log10(rms + 1e-9)
    thr = db.max() - 30
    on = db > thr
    segs = []
    i = 0
    while i < n:
        if on[i]:
            j = i
            while j + 1 < n and on[j + 1]:
                j += 1
            segs.append((round(i * 0.1, 1), round((j + 1) * 0.1, 1)))
            i = j + 1
        else:
            i += 1
    print(name, "thr", round(float(thr), 1), "voiced runs (s):", segs)
