import wave, numpy as np, os, subprocess, json

d = os.path.expandvars(r"%LOCALAPPDATA%\Temp\ktv_sample")


def rd(p):
    w = wave.open(p)
    sr, n, ch, sw = w.getframerate(), w.getnframes(), w.getnchannels(), w.getsampwidth()
    x = np.frombuffer(w.readframes(n), dtype=np.int16).astype(np.float32) / 32768.0
    w.close()
    if ch > 1:
        x = x.reshape(-1, ch).mean(axis=1)
    return x, sr


def resample(x, sr, tsr):
    n = int(len(x) * tsr / sr)
    idx = np.linspace(0, len(x) - 1, n)
    return np.interp(idx, np.arange(len(x)), x).astype(np.float32)


SR = 44100
a1, s1 = rd(os.path.join(d, "line1.wav"))
a2, s2 = rd(os.path.join(d, "line2.wav"))
a1 = resample(a1, s1, SR); a2 = resample(a2, s2, SR)
d1, d2 = len(a1) / SR, len(a2) / SR
print("line dur", round(d1, 2), round(d2, 2), "src sr", s1, s2)

T = 10.0
tot = int(T * SR)
out = np.zeros(tot, np.float32)
t1 = 0.30
o1 = int(t1 * SR)
out[o1:o1 + len(a1)] += a1
t2 = round(t1 + d1 + 0.40, 2)
o2 = int(t2 * SR)
out[o2:o2 + len(a2)] += a2

# simple pad: C major triad, soft, slow tremolo, 0.10 amplitude, fade in/out
tt = np.arange(tot) / SR
pad = (np.sin(2 * np.pi * 261.63 * tt) + np.sin(2 * np.pi * 329.63 * tt) + np.sin(2 * np.pi * 392.0 * tt)) / 3.0
pad *= 0.10 * (0.75 + 0.25 * np.sin(2 * np.pi * 1.5 * tt))
env = np.ones(tot, np.float32)
f = int(0.4 * SR)
env[:f] = np.linspace(0, 1, f); env[-f:] = np.linspace(1, 0, f)
out = out * 0.9 + pad.astype(np.float32) * env

pcm = np.clip(out, -1, 1)
pcm16 = (pcm * 32767).astype(np.int16)
st = np.stack([pcm16, pcm16], axis=1).reshape(-1)
w = wave.open(os.path.join(d, "sample_audio.wav"), "wb")
w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR)
w.writeframes(st.tobytes()); w.close()

print("t1", t1, "t2", t2)
json.dump({"t1": t1, "t2": t2, "d1": d1, "d2": d2}, open(os.path.join(d, "timing.json"), "w"))
