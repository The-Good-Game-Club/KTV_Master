# -*- coding: utf-8 -*-
"""Block-wise diff: which window diverges (PT vs ONNX)."""
import os, sys
import numpy as np, torch, soundfile as sf, torchaudio
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]
P0 = os.path.dirname(os.path.abspath(__file__))
BASE = os.path.join(P0, "songs", "linzhixuan", "work")
ODIR = os.path.join(P0, "models", "qwen3fa_onnx_fp16"); SUF = "fp16"

wav, sr = sf.read(os.path.join(BASE, "htdemucs", "vocals", "audio.wav"), dtype="float32", always_2d=True)
x = wav.mean(axis=1)
x = torchaudio.functional.resample(torch.from_numpy(x), sr, 16000).numpy().astype("float32")

from qwen_asr import Qwen3ForcedAligner
import onnxruntime as ort
al = Qwen3ForcedAligner.from_pretrained("Qwen/Qwen3-ForcedAligner-0.6B", dtype=torch.float32, device_map="cpu")
ath = al.model.thinker
so = ort.SessionOptions(); so.intra_op_num_threads = 4
sae = ort.InferenceSession(os.path.join(ODIR, "audio_encoder_%s.onnx" % SUF), so)
_, aligner_text = al.aligner_processor.encode_timestamp("再難再苦 把它熬成了灑脫", "Chinese")

def cos(a, b):
    a = a.astype(np.float64); b = b.astype(np.float64)
    return float((a * b).sum() / (np.linalg.norm(a) * np.linalg.norm(b) + 1e-9))

for dur in [10.0, 16.0]:
    seg = np.ascontiguousarray(x[int(30 * 16000):int((30 + dur) * 16000)], dtype="float32")
    inputs = al.processor(text=[aligner_text], audio=[seg], return_tensors="pt", padding=True)
    with torch.inference_mode():
        af_pt = ath.get_audio_features(inputs["input_features"], feature_attention_mask=inputs["feature_attention_mask"]).numpy()
    fv = inputs["input_features"].numpy().astype("float32")
    af_ox = sae.run(None, {"input_features": fv, "input_features_mask": np.ones((1, fv.shape[-1]), dtype="int64")})[0]
    n = af_pt.shape[0]
    blocks = []; pos = 0
    while pos < n:
        end = min(pos + 104, n); blocks.append((pos, end)); pos = end
    print("dur", dur, "n", n, "blocks", blocks)
    for (a, b) in blocks:
        print("  block %3d:%3d  cos=%.6f mean|d|=%.5f" % (a, b, cos(af_pt[a:b], af_ox[a:b]),
              float(np.abs(af_pt[a:b].astype(np.float64) - af_ox[a:b]).mean())))
    # cross: PT block0 vs ONNX block1?
    if len(blocks) > 1:
        a0, b0 = blocks[0]; a1, b1 = blocks[1]
        print("  PT[block1] vs ONNX[block0][:len] cos =", cos(af_pt[a1:b1], af_ox[a0:a0 + (b1 - a1)]))
