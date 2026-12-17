import os, sys, glob, subprocess, json
import numpy as np, soundfile as sf

root = r"C:\Users\user\Desktop\KTV_Master_v2"
tmp = os.path.expandvars(r"%LOCALAPPDATA%\Temp\ktv_parity")
os.makedirs(tmp, exist_ok=True)
inp = os.path.join(root, "android_app", "app", "src", "androidTest", "assets", "input.mp4")

audio = os.path.join(tmp, "input.wav")
subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", inp, "-vn", "-ac", "2", "-ar", "44100", "-c:a", "pcm_s16le", audio], check=True)

out_d = os.path.join(tmp, "demucs_out")
os.makedirs(out_d, exist_ok=True)
voc = os.path.join(out_d, "android_cmp_vocals.wav")
if not os.path.exists(voc):
    import torch
    from demucs.pretrained import get_model
    from demucs.apply import apply_model
    m = get_model("htdemucs"); m.eval()
    x, sr0 = sf.read(audio, always_2d=True, dtype="float32")
    wav = torch.from_numpy(np.ascontiguousarray(x.T))
    ref = wav.mean(0)
    wavn = (wav - ref.mean()) / (ref.std() + 1e-8)
    with torch.no_grad():
        src = apply_model(m, wavn[None], device="cpu", shifts=1, split=True, overlap=0.25, progress=False, num_workers=0)[0]
    src = src * ref.std() + ref.mean()
    v = src[m.sources.index("vocals")].T.numpy()
    sf.write(voc, v, m.samplerate)
    print("demucs wrote", voc, v.shape, "sr", m.samplerate)
print("DESKTOP_VOC", voc)

av, sr = sf.read(os.path.join(tmp, "android_vocals.wav"), always_2d=True)
dv, sr2 = sf.read(voc, always_2d=True)
n = min(len(av), len(dv))
a = av[:n].mean(axis=1).astype(np.float64); d = dv[:n].mean(axis=1).astype(np.float64)
corr = float(np.corrcoef(a, d)[0, 1])
bg = float((a ** 2).sum()); eg = float(((a - d) ** 2).sum())
print("VOC_PARITY corr=%.5f SI_SDR=%.2f dB lenA=%.2fs lenD=%.2fs" % (corr, 10 * np.log10(bg / max(eg, 1e-12)), len(av) / sr, len(dv) / sr2))

lyrics = os.path.join(tmp, "lyrics_ko.txt")
lyrics_txt = "나의 마음을 드려요\n그대에게 받은 게 많은\n"
open(lyrics, "w", encoding="utf-8").write(lyrics_txt)
txt = open(lyrics, encoding="utf-8").read()
import stable_whisper
for name in ("turbo", "large-v3-turbo"):
    try:
        model = stable_whisper.load_model(name)
        break
    except Exception as e:
        print("load", name, "err", e)
        model = None
res = model.align(voc, txt, language="ko")
try:
    allw = res.all_words()
except Exception as e:
    print("all_words err", e)
    allw = []
    for seg in res.segments:
        for w in (seg.words or []):
            allw.append(w)
words = []
for w in allw:
    words.append([(w.word or "").strip(), int(round(w.start * 1000)), int(round(w.end * 1000))])
print("SEGMENTS", len(res.segments), "words", len(words))
print("DESKTOP_WORDS", json.dumps(words, ensure_ascii=False))

andw = []
for ln in open(os.path.join(tmp, "android_align_out.tsv"), encoding="utf-8"):
    p = ln.strip().split("\t")
    if len(p) >= 4:
        andw.append([p[1], int(p[2]), int(p[3])])
print("ANDROID_WORDS", json.dumps(andw, ensure_ascii=False))

if len(words) == len(andw):
    ds = [w[1] - a2[1] for w, a2 in zip(words, andw)]
    de = [w[2] - a2[2] for w, a2 in zip(words, andw)]
    print("DELTA_START_MS", ds)
    print("DELTA_END_MS", de)
    print("MEDIAN_ABS_START", float(np.median(np.abs(ds))), "MAX_ABS_START", max(abs(x) for x in ds))
else:
    print("LEN_MISMATCH desktop=%d android=%d" % (len(words), len(andw)))
