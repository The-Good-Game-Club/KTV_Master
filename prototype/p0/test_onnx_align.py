# -*- coding: utf-8 -*-
"""P1-1: Qwen3-ForcedAligner ONNX pipeline vs PyTorch reference (same 42s block).
usage: python test_onnx_align.py [onnx_dir] [suffix] [out_json]
"""
import os, sys, json, time
import numpy as np, torch, soundfile as sf, torchaudio
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]

P0 = sys.argv[0] and os.path.dirname(os.path.abspath(__file__))
BASE = os.path.join(P0, "songs", "linzhixuan", "work")
ONNX_DIR = sys.argv[1] if len(sys.argv) > 1 else os.path.join(P0, "models", "qwen3fa_onnx_q8")
SUF = sys.argv[2] if len(sys.argv) > 2 else "q8"
OUT = sys.argv[3] if len(sys.argv) > 3 else os.path.join(P0, "onnx_align_result.json")

T0, T1 = 30.0, 72.0
lines = [
    (31.02, 37.52, "再難再苦 把它熬成了灑脫"),
    (37.52, 46.60, "學會寬容才懂 溫柔是遼闊"),
    (46.60, 53.20, "眾聲喧譁 依然前行不反駁"),
    (53.20, 64.84, "選擇自己負責 我拒絕不像我"),
    (64.84, 71.60, "當幾片黃葉墜落"),
]
text = "\n".join(l[2] for l in lines)

wav, sr = sf.read(os.path.join(BASE, "htdemucs", "vocals", "audio.wav"), dtype="float32", always_2d=True)
x = wav.mean(axis=1)
if sr != 16000:
    x = torchaudio.functional.resample(torch.from_numpy(x), sr, 16000).numpy().astype("float32")
seg = np.ascontiguousarray(x[int(T0 * 16000):int(T1 * 16000)], dtype="float32")
print("seg", len(seg) / 16000.0, "s  suf", SUF, flush=True)

from qwen_asr import Qwen3ForcedAligner

t0 = time.time()
al = Qwen3ForcedAligner.from_pretrained("Qwen/Qwen3-ForcedAligner-0.6B", dtype=torch.float32, device_map="cpu")
print("torch model loaded %.1fs" % (time.time() - t0), flush=True)

word_list, aligner_text = al.aligner_processor.encode_timestamp(text, "Chinese")
print("words", len(word_list), "text len", len(aligner_text))
inputs = al.processor(text=[aligner_text], audio=[seg], return_tensors="pt", padding=True)
print("input_ids", tuple(inputs["input_ids"].shape), "features", tuple(inputs["input_features"].shape),
      "fam", tuple(inputs["feature_attention_mask"].shape))

# ---- PyTorch reference ----
t0 = time.time()
with torch.inference_mode():
    logits_pt = al.model.thinker(**inputs).logits
print("torch forward %.1fs" % (time.time() - t0), tuple(logits_pt.shape), flush=True)
ids = inputs["input_ids"][0].numpy()
ts_mask = ids == 151705
pt_logits_np = logits_pt[0].numpy()
pt_slots = pt_logits_np.argmax(-1)[ts_mask]
pt_items = al.aligner_processor.parse_timestamp(word_list, (pt_slots * 80).astype(float))

# ---- ONNX pipeline ----
import onnxruntime as ort
so = ort.SessionOptions()
so.intra_op_num_threads = 4
t0 = time.time()
sess_ae = ort.InferenceSession(os.path.join(ONNX_DIR, "audio_encoder_%s.onnx" % SUF), so, providers=["CPUExecutionProvider"])
sess_et = ort.InferenceSession(os.path.join(ONNX_DIR, "embed_tokens_%s.onnx" % SUF), so, providers=["CPUExecutionProvider"])
sess_m = ort.InferenceSession(os.path.join(ONNX_DIR, "model_%s.onnx" % SUF), so, providers=["CPUExecutionProvider"])
print("onnx sessions %.1fs" % (time.time() - t0), flush=True)

fv = inputs["input_features"].numpy().astype("float32")
fam = inputs["feature_attention_mask"].numpy().astype("int64")

t0 = time.time()
audio_embeds = sess_ae.run(None, {"input_features": fv, "input_features_mask": fam})[0]
print("ONNX audio_encoder %.1fs" % (time.time() - t0), audio_embeds.shape, flush=True)

t0 = time.time()
emb = sess_et.run(None, {"input_ids": inputs["input_ids"].numpy().astype("int64")})[0]
print("ONNX embed_tokens %.1fs" % (time.time() - t0), emb.shape, flush=True)

audio_mask = (ids == 151676)
n_audio = int(audio_mask.sum())
assert n_audio == audio_embeds.shape[0], (n_audio, audio_embeds.shape)
emb[0][audio_mask] = audio_embeds
S = emb.shape[1]
am = np.ones((1, S), dtype="int64")
pos = np.arange(S, dtype="int64")[None, :]

t0 = time.time()
logits_ox = sess_m.run(None, {"inputs_embeds": emb.astype("float32"), "attention_mask": am, "position_ids": pos})[0]
print("ONNX model %.1fs" % (time.time() - t0), logits_ox.shape, flush=True)

ox_slots = logits_ox[0].argmax(-1)[ts_mask]
ox_items = al.aligner_processor.parse_timestamp(word_list, (ox_slots * 80).astype(float))

# ---- compare ----
agree = float(np.mean(pt_slots == ox_slots))
d = np.abs(pt_slots.astype(int) - ox_slots.astype(int)) * 80.0
# logits-level comparison (at timestamp positions)
lp = pt_logits_np[ts_mask]; lo = logits_ox[0][ts_mask]
print("logits: mean|d|=%.4f max|d|=%.3f  top1-agree=%.4f" % (
    float(np.abs(lp - lo).mean()), float(np.abs(lp - lo).max()), agree))
print("slot exact-agree %.4f  median|d|=%.1fms  p90=%.1fms max=%.1fms" % (
    agree, float(np.median(d)), float(np.percentile(d, 90)), float(d.max())))

json.dump({
    "T0": T0, "T1": T1, "words": word_list, "suffix": SUF,
    "pt": pt_items, "onnx": ox_items,
    "slot_agree": agree, "slot_diff_ms": d.tolist(),
    "logits_mean_abs_diff": float(np.abs(lp - lo).mean()),
    "logits_max_abs_diff": float(np.abs(lp - lo).max()),
}, open(OUT, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
print("saved", OUT)
