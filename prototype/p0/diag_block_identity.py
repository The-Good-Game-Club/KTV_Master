# -*- coding: utf-8 -*-
"""Block identity tests: is block0 invariant to total length in PT? in ONNX?"""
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

def run(dur):
    seg = np.ascontiguousarray(x[int(30 * 16000):int((30 + dur) * 16000)], dtype="float32")
    inputs = al.processor(text=[aligner_text], audio=[seg], return_tensors="pt", padding=True)
    with torch.inference_mode():
        pt = ath.get_audio_features(inputs["input_features"], feature_attention_mask=inputs["feature_attention_mask"]).numpy()
    fv = inputs["input_features"].numpy().astype("float32")
    ox = sae.run(None, {"input_features": fv, "input_features_mask": np.ones((1, fv.shape[-1]), dtype="int64")})[0]
    return pt, ox

pt8, ox8 = run(8.0)
pt10, ox10 = run(10.0)
pt30, ox30 = run(30.0)
print("PT(8)[:104] vs PT(10)[:104]  cos=%.6f" % cos(pt8[:104], pt10[:104]))
print("PT(8)[:104] vs PT(30)[:104]  cos=%.6f" % cos(pt8[:104], pt30[:104]))
print("ONNX(8)[:104] vs ONNX(10)[:104] cos=%.6f" % cos(ox8[:104], ox10[:104]))
print("ONNX(8)[:104] vs ONNX(30)[:104] cos=%.6f" % cos(ox8[:104], ox30[:104]))
print("PT(10)[104:] vs ONNX(10)[104:] cos=%.6f" % cos(pt10[104:], ox10[104:]))
print("PT(8)[:104] vs ONNX(8)[:104] cos=%.6f" % cos(pt8[:104], ox8[:104]))
print("PT(10)[:104] vs ONNX(8)[:104] cos=%.6f" % cos(pt10[:104], ox8[:104]))
print("PT(10)[104:] vs ONNX(10)[:26] cos=%.6f" % cos(pt10[104:], ox10[:26]))
