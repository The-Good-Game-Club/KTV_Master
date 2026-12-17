import numpy as np, struct, os

def load(p):
    b = open(p, "rb").read()
    assert b[:4] == b"RIFF" and b[8:12] == b"WAVE"
    pos = 12
    fmt = bits = ch = sr = 0
    data = None
    while pos + 8 <= len(b):
        cid = b[pos:pos + 4]
        ln = struct.unpack_from("<I", b, pos + 4)[0]
        if cid == b"fmt ":
            fmt, ch, sr, _, _, bits = struct.unpack_from("<HHIIHH", b, pos + 8)
        elif cid == b"data":
            data = b[pos + 8:pos + 8 + ln]
            break
        pos += 8 + ln + (ln & 1)
    if fmt == 3:
        x = np.frombuffer(data, dtype=np.float32)
    else:
        x = np.frombuffer(data, dtype=np.int16).astype(np.float32) / 32768.0
    x = x.reshape(-1, ch).mean(axis=1)
    return x, sr

a, sr = load(os.path.expandvars(r"%LOCALAPPDATA%\Temp\acc_j3.wav"))
b, sr2 = load(os.path.expandvars(r"%LOCALAPPDATA%\Temp\acc_key2.wav"))
print("len", len(a) / sr, len(b) / sr2, "sr", sr, sr2)

def peak(x, sr):
    seg = x[int(2 * sr):int(2 * sr) + sr * 4] * np.hanning(sr * 4)
    sp = np.abs(np.fft.rfft(seg)); f = np.fft.rfftfreq(len(seg), 1 / sr)
    mask = (f > 80) & (f < 2000)
    i = np.argmax(sp[mask]); return f[mask][i]

pa, pb = peak(a, sr), peak(b, sr2)
print("peak Hz", round(float(pa), 1), round(float(pb), 1), "ratio", round(float(pb / pa), 4),
      "expect", round(2 ** (2 / 12), 4), "semitones", round(float(12 * np.log2(pb / pa)), 2))
