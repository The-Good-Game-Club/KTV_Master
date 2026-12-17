# -*- coding: utf-8 -*-
"""Verify: PT(audio>8s) == concat(ONNX audio_encoder per <=8s window) ?"""
import os, sys
import numpy as np, torch, soundfile as sf, torchaudio
sys.path = [p for p in sys.path if 'hermes' not in p.lower()]

P0 = os.path.dirname(os.path.abspath(__file__))
BASE = os.path.join(P0, "songs", "linzhixuan", "work")
ODIR = os.path.join(P0, "models", "qwen3fa_onnx_fp16")
SUF = "fp16"

wav, sr = sf.read(os.path.join(BASE, "htdemucs", "vocals", "audio.wav"), dtype="float32", always_2d=True)
x = wav.mean(axis=1)
x = torchaudio.functional.resample(torch.from_numpy(x), sr, 16000).numpy().astype("float32")

from qwen_asr import Qwen3ForcedAligner
import onnxruntime as ort
al = Qwen3ForcedAligner.from_pretrained("Qwen/Qwen3-ForcedAligner-0.6B", dtype=torch.float32, device_map="cpu")
ath = al.model.thinker
so = ort.SessionOptions(); so.intra_op_num_threads = 4
sae = ort.InferenceSession(os.path.join(ODIR, "audio_encoder_%s.onnx" % SUF), so)
text = "再難再苦 把它熬成了灑脫"
word_list, aligner_text = al.aligner_processor.encode_timestamp(text, "Chinese")

def cos(a, b):
    a = a.astype(np.float64); b = b.astype(np.float64)
    return float((a * b).sum() / (np.linalg.norm(a) * np.linalg.norm(b) + 1e-9))

for dur in [10.0, 16.0, 30.0, 42.0]:
    seg = np.ascontiguousarray(x[int(30 * 16000):int((30 + dur) * 16000)], dtype="float32")
    inputs = al.processor(text=[aligner_text], audio=[seg], return_tensors="pt", padding=True)
    with torch.inference_mode():
        af_pt = ath.get_audio_features(inputs["input_features"], feature_attention_mask=inputs["feature_attention_mask"]).numpy()
    fv = inputs["input_features"].numpy().astype("float32")   # [1,128,T]
    T = fv.shape[-1]
    parts = []
    pos = 0
    while pos < T:
        end = min(pos + 800, T)
        chunk = np.ascontiguousarray(fv[:, :, pos:end])
        mask = np.ones((1, end - pos), dtype="int64")
        parts.append(sae.run(None, {"input_features": chunk, "input_features_mask": mask})[0])
        pos = end
    af_win = np.concatenate(parts, axis=0)
    print("dur=%5.1f T=%5d pt=%d win=%d  cos=%.6f mean|d|=%.5f max|d|=%.4f" % (
        dur, T, af_pt.shape[0], af_win.shape[0], cos(af_pt, af_win),
        float(np.abs(af_pt.astype(np.float64) - af_win).mean()), float(np.abs(af_pt.astype(np.float64) - af_win).max())), flush=True)
