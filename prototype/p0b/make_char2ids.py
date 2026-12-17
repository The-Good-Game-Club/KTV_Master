# -*- coding: utf-8 -*-
"""char2ids.bin: per-codepoint token-id list (CJK + Hangul + kana + ASCII), built with the real tokenizer.
Format: int32 n; per entry: int32 cp, int32 count, int32 ids[count].
Then verify Java-style reconstruction == py processor input_ids."""
import os, sys, struct
import numpy as np
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
HERE = os.path.dirname(os.path.abspath(__file__))
P0 = os.path.abspath(os.path.join(HERE, "..", "p0"))
OUT = os.path.join(HERE, "align_inputs")
from tokenizers import Tokenizer
tok = Tokenizer.from_file(os.path.join(P0, "models", "qwen3fa_onnx_q8", "tokenizer.json"))

ranges = [(0x20, 0x7E), (0x3400, 0x4DBF), (0x4E00, 0x9FFF), (0x3040, 0x30FF), (0xAC00, 0xD7A3), (0x1100, 0x11FF)]
entries = []
for lo, hi in ranges:
    for cp in range(lo, hi + 1):
        ch = chr(cp)
        ids = tok.encode(ch, add_special_tokens=False).ids
        if ids:
            entries.append((cp, ids))
print("entries", len(entries), "multi-token", sum(1 for cp, ids in entries if len(ids) > 1))
with open(os.path.join(OUT, "char2ids.bin"), "wb") as f:
    f.write(struct.pack("<i", len(entries)))
    for cp, ids in entries:
        f.write(struct.pack("<ii", cp, len(ids)))
        for i in ids:
            f.write(struct.pack("<i", i))
m = {cp: ids for cp, ids in entries}
print("size", os.path.getsize(os.path.join(OUT, "char2ids.bin")))

# reconstruct & compare
ids_py = np.fromfile(os.path.join(OUT, "py_input_ids.i64"), dtype="<i8").tolist()
n_audio = ids_py.count(151676)
text = open(os.path.join(OUT, "words.txt"), encoding="utf-8").read()
words = [ch for ch in text if not ch.isspace()]
rec = [151669] + [151676] * n_audio + [151670]
miss = []
for w in words:
    if ord(w) not in m:
        miss.append(w); continue
    rec += m[ord(w)] + [151705, 151705]
print("rec len", len(rec), "py len", len(ids_py), "equal", rec == ids_py, "miss", miss[:5])
if rec != ids_py:
    for k in range(min(len(rec), len(ids_py))):
        if rec[k] != ids_py[k]:
            print("first diff at", k, rec[k], ids_py[k]); break
