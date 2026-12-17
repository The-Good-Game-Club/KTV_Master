# -*- coding: utf-8 -*-
"""A4: pure numpy Krumhansl key + simple YIN range vs librosa (IU vocals)."""
import sys, os
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
import numpy as np, soundfile as sf, librosa

CK = r"C:\Users\user\Desktop\KTV_Master_v2\checkpoints\IU - Give You My Heart (마음을 드려요)\vocals.wav"
y, sr = sf.read(CK, dtype="float32", always_2d=True)
y = y.mean(axis=1)
print("audio", len(y) / sr, sr)

# ---- librosa reference ----
y22 = librosa.resample(y, orig_sr=sr, target_sr=22050)
chroma = librosa.feature.chroma_cqt(y=y22, sr=22050)
f0, voiced, _ = librosa.pyin(y22, fmin=librosa.note_to_hz('C2'), fmax=librosa.note_to_hz('C6'), sr=22050)
v = f0[voiced & ~np.isnan(f0)]
print("librosa range: %.1f – %.1f Hz  (%s – %s)" % (v.min(), v.max(), librosa.hz_to_note(v.min()), librosa.hz_to_note(v.max())))
print("librosa semitones: %.1f" % (librosa.hz_to_midi(v.max()) - librosa.hz_to_midi(v.min())))

# ---- numpy chroma ----
n_fft, hop = 4096, 1024
S = np.abs(np.fft.rfft(np.lib.stride_tricks.sliding_window_view(y22, n_fft)[::hop] * np.hanning(n_fft), axis=1))
freqs = np.fft.rfftfreq(n_fft, 1 / 22050)
mask = (freqs > 65) & (freqs < 2000)
pc = (np.round(12 * np.log2(freqs[mask] / 440.0) + 69)).astype(int) % 12
chroma2 = np.zeros(12)
for k in range(12):
    chroma2[k] = S[:, mask][:, pc == k].sum()
chroma2 /= chroma2.sum()

maj = np.array([6.35,2.23,3.48,2.33,4.38,4.09,2.52,5.19,2.39,3.66,2.29,2.88])
mnr = np.array([6.33,2.68,3.52,5.38,2.60,3.53,2.54,4.75,3.98,2.69,3.34,3.17])
best, score = None, -9
for i in range(12):
    for name, prof in (("maj", maj), ("min", mnr)):
        c = np.corrcoef(np.roll(prof, i), chroma2)[0, 1]
        if c > score:
            score, best = c, (i, name)
names = ['C','C#','D','D#','E','F','F#','G','G#','A','A#','B']
print("numpy chroma key: %s %s (r=%.3f)" % (names[best[0]], best[1], score))

# ---- simple YIN ----
def yin_f0(x, sr, fmin=65, fmax=1046, hop=512, win=2048, thr=0.15):
    out = []
    for i in range(0, len(x) - win - win, hop):
        fr = x[i:i + win * 2]
        # difference function
        max_tau = int(sr / fmin)
        min_tau = int(sr / fmax)
        d = np.zeros(max_tau)
        for tau in range(1, max_tau):
            diff = fr[:win] - fr[tau:tau + win]
            d[tau] = np.dot(diff, diff)
        cmnd = np.ones(max_tau)
        acc = 0
        for tau in range(1, max_tau):
            acc += d[tau]
            cmnd[tau] = d[tau] * tau / acc if acc > 0 else 1
        cand = np.where(cmnd[min_tau:] < thr)[0]
        if len(cand):
            tau = cand[0] + min_tau
            out.append(sr / tau)
    return np.array(out)

f0s = yin_f0(y22, 22050)
if len(f0s):
    print("numpy YIN: %.1f – %.1f Hz (%s – %s)  semitones %.1f" % (
        f0s.min(), f0s.max(), librosa.hz_to_note(f0s.min()), librosa.hz_to_note(f0s.max()),
        librosa.hz_to_midi(f0s.max()) - librosa.hz_to_midi(f0s.min())))
