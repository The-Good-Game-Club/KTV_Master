# -*- coding: utf-8 -*-
"""Find at which audio length the ONNX audio_encoder matches PT audio tower."""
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

for dur in [1.0, 2.0, 4.0, 6.0, 8.0, 10.0, 15.0, 20.0, 30.0, 42.0]:
    seg = np.ascontiguousarray(x[int(30 * 16000):int((30 + dur) * 16000)], dtype="float32")
    inputs = al.processor(text=[aligner_text], audio=[seg], return_tensors="pt", padding=True)
    with torch.inference_mode():
        af_pt = ath.get_audio_features(inputs["input_features"], feature_attention_mask=inputs["feature_attention_mask"]).numpy()
    fv = inputs["input_features"].numpy().astype("float32")
    fam = inputs["feature_attention_mask"].numpy().astype("int64")
    af_ox = sae.run(None, {"input_features": fv, "input_features_mask": fam})[0]
    a = af_pt.astype(np.float64); b = af_ox.astype(np.float64)
    cos = float((a * b).sum() / (np.linalg.norm(a) * np.linalg.norm(b) + 1e-9))
    print("dur=%5.1f frames=%5d n_tok=%4d  pt=%s ox=%s  mean|d|=%.4f cos=%.6f" % (
        dur, fv.shape[-1], af_pt.shape[0], a.shape[0], b.shape[0],
        np.abs(a - b).mean(), cos), flush=True)
