# -*- coding: utf-8 -*-
"""Build compact tokenizer assets for Android + expected id vectors for 3 language cases."""
import os, sys, json
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
HERE = os.path.dirname(os.path.abspath(__file__))
P0 = os.path.abspath(os.path.join(HERE, "..", "p0"))
OUT = os.path.join(HERE, "align_inputs", "tok")
os.makedirs(OUT, exist_ok=True)

tj = json.load(open(os.path.join(P0, "models", "qwen3fa_onnx_q8", "tokenizer.json"), encoding="utf-8"))
m = tj["model"]
vocab = m["vocab"]
merges = m["merges"]
with open(os.path.join(OUT, "bpe_vocab.txt"), "w", encoding="utf-8") as f:
    for tok, i in sorted(vocab.items(), key=lambda x: x[1]):
        f.write("%s\t%d\n" % (tok, i))
with open(os.path.join(OUT, "bpe_merges.txt"), "w", encoding="utf-8") as f:
    for a, b in merges:
        f.write("%s %s\n" % (a, b))
# korean dict
import qwen_asr
kd = os.path.join(os.path.dirname(qwen_asr.__file__), "inference", "assets", "korean_dict_jieba.dict")
words = []
for ln in open(kd, encoding="utf-8"):
    w = ln.strip().split()
    if w: words.append(w[0])
with open(os.path.join(OUT, "korean_dict.txt"), "w", encoding="utf-8") as f:
    for w in words:
        f.write(w + "\n")
print("vocab", len(vocab), "merges", len(merges), "ko", len(words))

# ---- expected ids for test cases ----
from qwen_asr.inference.qwen3_forced_aligner import Qwen3ForceAlignProcessor
from tokenizers import Tokenizer
proc = Qwen3ForceAlignProcessor()
tok = Tokenizer.from_file(os.path.join(P0, "models", "qwen3fa_onnx_q8", "tokenizer.json"))

cases = [
    ("zh", "Chinese", "再難再苦 把它熬成了灑脫\n學會寬容才懂 溫柔是遼闊"),
    ("ko", "Korean", "마음을 드려요 나의 사춘기에게"),
    ("en", "English", "Give you my heart and soul"),
]
N = 52
res = {}
for key, lang, text in cases:
    wl, at = proc.encode_timestamp(text, lang)
    at2 = at.replace("<|audio_pad|>", "<|audio_pad|>" * N, 1)
    exp = tok.encode(at2).ids
    res[key] = {"lang": lang, "text": text, "words": wl, "expected": exp, "N": N}
    print(key, lang, "words", len(wl), wl[:8], "ids", len(exp))
json.dump(res, open(os.path.join(OUT, "tokenizer_cases.json"), "w", encoding="utf-8"), ensure_ascii=False)
print("saved", OUT)
