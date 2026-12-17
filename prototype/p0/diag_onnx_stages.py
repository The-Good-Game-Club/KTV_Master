# -*- coding: utf-8 -*-
"""Stage-wise comparison: PT vs ONNX(fp16) — locate divergence stage."""
import os, sys, json, time
import numpy as np, torch, soundfile as sf, torchaudio
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]

P0 = os.path.dirname(os.path.abspath(__file__))
BASE = os.path.join(P0, "songs", "linzhixuan", "work")
ODIR = os.path.join(P0, "models", "qwen3fa_onnx_fp16")
SUF = "fp16"

T0 = float(sys.argv[1]) if len(sys.argv)>1 else 30.0
T1 = float(sys.argv[2]) if len(sys.argv)>2 else 72.0
text = "\n".join(["再難再苦 把它熬成了灑脫", "學會寬容才懂 溫柔是遼闊", "眾聲喧譁 依然前行不反駁",
                  "選擇自己負責 我拒絕不像我", "當幾片黃葉墜落"])
wav, sr = sf.read(os.path.join(BASE, "htdemucs", "vocals", "audio.wav"), dtype="float32", always_2d=True)
x = wav.mean(axis=1)
x = torchaudio.functional.resample(torch.from_numpy(x), sr, 16000).numpy().astype("float32")
seg = np.ascontiguousarray(x[int(T0 * 16000):int(T1 * 16000)], dtype="float32")

from qwen_asr import Qwen3ForcedAligner
al = Qwen3ForcedAligner.from_pretrained("Qwen/Qwen3-ForcedAligner-0.6B", dtype=torch.float32, device_map="cpu")
word_list, aligner_text = al.aligner_processor.encode_timestamp(text, "Chinese")
inputs = al.processor(text=[aligner_text], audio=[seg], return_tensors="pt", padding=True)
ids = inputs["input_ids"][0].numpy()
ts_mask = ids == 151705
ath = al.model.thinker

with torch.inference_mode():
    pt_logits = ath(**inputs).logits[0].numpy()
    # stage A: audio features directly
    af_pt = ath.get_audio_features(inputs["input_features"], feature_attention_mask=inputs["feature_attention_mask"])
    print("PT audio features", tuple(af_pt.shape))
    # stage B: merged embeds
    ie = ath.get_input_embeddings()(inputs["input_ids"])[0].numpy()
    ie_pt = ie.copy()
    am = (ids == 151676)
    ie_pt[am] = af_pt.numpy()

import onnxruntime as ort
so = ort.SessionOptions(); so.intra_op_num_threads = 4
sae = ort.InferenceSession(os.path.join(ODIR, "audio_encoder_%s.onnx" % SUF), so)
set_ = ort.InferenceSession(os.path.join(ODIR, "embed_tokens_%s.onnx" % SUF), so)
sm = ort.InferenceSession(os.path.join(ODIR, "model_%s.onnx" % SUF), so)

fv = inputs["input_features"].numpy().astype("float32")
fam = inputs["feature_attention_mask"].numpy().astype("int64")
af_ox = sae.run(None, {"input_features": fv, "input_features_mask": fam})[0]
print("ONNX audio features", af_ox.shape)

def cmp(name, a, b):
    a = a.astype(np.float64); b = b.astype(np.float64)
    cos = float((a * b).sum() / (np.linalg.norm(a) * np.linalg.norm(b) + 1e-9))
    print("%-22s shape=%s mean|d|=%.5f max|d|=%.4f cos=%.6f" % (name, a.shape, np.abs(a-b).mean(), np.abs(a-b).max(), cos))

cmp("audio_features", af_pt.numpy(), af_ox)

emb_ox = set_.run(None, {"input_ids": inputs["input_ids"].numpy().astype("int64")})[0][0]
emb_ox2 = emb_ox.copy(); emb_ox2[am] = af_ox
cmp("merged embeds", ie_pt, emb_ox2)

S = emb_ox.shape[0]
amask = np.ones((1, S), dtype="int64")
pos = np.arange(S, dtype="int64")[None, :]

lo_from_pt = sm.run(None, {"inputs_embeds": ie_pt[None].astype("float32"), "attention_mask": amask, "position_ids": pos})[0][0]
lo_ox = sm.run(None, {"inputs_embeds": emb_ox2[None].astype("float32"), "attention_mask": amask, "position_ids": pos})[0][0]

cmp("logits PT-embeds", pt_logits, lo_from_pt)
cmp("logits ONNX-embeds", pt_logits, lo_ox)
print("top1 agree PT vs ONNX(PT embeds):", float((pt_logits[ts_mask].argmax(-1) == lo_from_pt[ts_mask].argmax(-1)).mean()))
print("top1 agree PT vs ONNX(OX embeds):", float((pt_logits[ts_mask].argmax(-1) == lo_ox[ts_mask].argmax(-1)).mean()))
