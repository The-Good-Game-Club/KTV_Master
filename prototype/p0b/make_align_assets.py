# -*- coding: utf-8 -*-
"""Generate Android aligner test assets (block.wav, words.txt, mel_filters.bin, char2id.bin,
py_input_features.bin, py_input_ids.i64) + verify reconstructed input_ids."""
import os, sys, json, struct
import numpy as np, torch, soundfile as sf, torchaudio
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]

P0 = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "p0")
P0 = os.path.abspath(P0)
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "align_inputs")
os.makedirs(OUT, exist_ok=True)

T0, T1 = 30.0, 72.0
LINES = ["再難再苦 把它熬成了灑脫", "學會寬容才懂 溫柔是遼闊", "眾聲喧譁 依然前行不反駁",
         "選擇自己負責 我拒絕不像我", "當幾片黃葉墜落"]
text = "\n".join(LINES)

# ---- audio: 16k mono pcm16 wav ----
wav, sr = sf.read(os.path.join(P0, "songs", "linzhixuan", "work", "htdemucs", "vocals", "audio.wav"),
                  dtype="float32", always_2d=True)
x = wav.mean(axis=1)
if sr != 16000:
    x = torchaudio.functional.resample(torch.from_numpy(x), sr, 16000).numpy().astype("float32")
seg = np.ascontiguousarray(x[int(T0 * 16000):int(T1 * 16000)], dtype="float32")
sf.write(os.path.join(OUT, "block.wav"), seg, 16000, subtype="PCM_16")
open(os.path.join(OUT, "words.txt"), "w", encoding="utf-8").write(text)

# ---- processor: features + ids (reference) ----
from qwen_asr import Qwen3ForcedAligner
al = Qwen3ForcedAligner.from_pretrained("Qwen/Qwen3-ForcedAligner-0.6B", dtype=torch.float32, device_map="cpu")
word_list, aligner_text = al.aligner_processor.encode_timestamp(text, "Chinese")
inputs = al.processor(text=[aligner_text], audio=[seg], return_tensors="pt", padding=True)
fv = inputs["input_features"].numpy()[0].astype("float32")   # [128, T]
ids = inputs["input_ids"].numpy()[0].astype("int64")
print("features", fv.shape, "ids", ids.shape, "words", len(word_list))

fv.tofile(os.path.join(OUT, "py_input_features.bin"))
ids.tofile(os.path.join(OUT, "py_input_ids.i64"))

# ---- mel filters ----
fe = al.processor.feature_extractor
mf = np.asarray(fe.mel_filters, dtype="float32")
print("mel_filters", mf.shape)
mf.tofile(os.path.join(OUT, "mel_filters.bin"))

# ---- char2id (single-codepoint tokens, GPT2 byte-level decode) ----
from tokenizers import Tokenizer
tok = Tokenizer.from_file(os.path.join(P0, "models", "qwen3fa_onnx_q8", "tokenizer.json"))

def bytes_to_unicode():
    bs = list(range(ord("!"), ord("~") + 1)) + list(range(ord("¡"), ord("¬") + 1)) + list(range(ord("®"), ord("ÿ") + 1))
    cs = bs[:]
    n = 0
    for b in range(256):
        if b not in bs:
            bs.append(b); cs.append(256 + n); n += 1
    return dict(zip(bs, [chr(c) for c in cs]))

b2u = bytes_to_unicode()
u2b = {v: k for k, v in b2u.items()}
pairs = []
vocab_size = tok.get_vocab_size()
for i in range(vocab_size):
    t = tok.id_to_token(i)
    if not t or len(t) == 0:
        continue
    try:
        raw = bytes(u2b[ch] for ch in t)
        s = raw.decode("utf-8")
    except Exception:
        continue
    if len(s) == 1:
        pairs.append((ord(s), i))
print("char2id pairs", len(pairs), "vocab", vocab_size)
with open(os.path.join(OUT, "char2id.bin"), "wb") as f:
    f.write(struct.pack("<i", len(pairs)))
    for cp, tid in pairs:
        f.write(struct.pack("<ii", cp, tid))
c2i = dict(pairs)

# ---- reconstruct ids in Java-like way and compare ----
words_java = []
for ln in LINES:
    for seg2 in ln.split():
        for ch in seg2:
            if ch.isalpha() or ch.isdigit() or ch == "'":
                words_java.append(ch)
assert words_java == word_list, (len(words_java), len(word_list))
rec = [151669] + [151676] * int(ids.tolist().count(151676)) + [151670]
missing = []
for w in words_java:
    if len(w) == 1 and ord(w) in c2i:
        rec.append(c2i[ord(w)])
    else:
        missing.append(w)
    rec += [151705, 151705]
rec = np.array(rec, dtype="int64")
print("reconstructed len", len(rec), "py len", len(ids), "missing words", missing[:10])
print("ids equal:", bool(np.array_equal(rec, ids)))
if not np.array_equal(rec, ids):
    diff = np.where(rec != ids)[0]
    print("first diffs", diff[:10].tolist(), "rec", rec[diff[:5]].tolist(), "py", ids[diff[:5]].tolist())
print("saved to", OUT)
