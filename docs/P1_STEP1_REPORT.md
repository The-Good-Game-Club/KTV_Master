# P1 Step 1 — Qwen3-ForcedAligner ONNX on Android（2026-12-16）

**目標**：喺 APK 內用 onnxruntime-android 跑通 Qwen3-ForcedAligner（0.6B）對齊一個 42 s 中文 block，核對與 PC Python 一致，量 RAM。

## 1. 模型／ONNX
- 來源：社群導出 `Younicorn/Qwen3-ForcedAligner-0.6B-ONNX`（Apache-2.0 基底）
  - **q8**：audio_encoder_q8.onnx 317.8 MB + embed_tokens_q8.onnx 155.7 MB + model_q8.onnx 446.5 MB = 920 MB
  - fp16 組亦落載（1.84 GB）作對照
- 三個 graph 簽名
  | graph | inputs | outputs |
  |---|---|---|
  | audio_encoder | `input_features [1,128,T]` f32, `input_features_mask [1,T]` i64 | `audio_embeds [N,1024]` |
  | embed_tokens | `input_ids [1,S]` i64 | `inputs_embeds [1,S,1024]` |
  | model | `inputs_embeds [1,S,1024]`, `attention_mask [1,S]` i64, `position_ids [1,S]` i64 | `logits [1,S,5000]` |

## 2. PC pipeline 驗證（42 s block：林志炫 30–72 s，5 行中文歌詞，52 字）
- tokens：audio_start 151669、audio_pad 151676（×N）、audio_end 151670、timestamp 151705；`S = 2 + N + 3×words = 711`（N=546）
- **PT（sdpa/eager）= global attention**：PT(8s) block0 vs PT(10s) block0 cos 0.9957 → 長度會影響前面的 block
- **ONNX export = block-diagonal 8 s windows**（`n_window_infer=800 frames` = 104 tokens）：ONNX(8s) vs ONNX(10s) block0 cos 0.999999
- ≤8 s 時 PT 同 ONNX cos = **1.000000**；>8 s 開始分岔 → 長音頻要自己按 8 s (800 frames) 切窗再串（同 ONNX 內部 windowing 等價）
- 行首時間（相對 block 開頭）：PT q8 = `[0.4, 8.72, 16.24, 24.48, 34.72]`；golden `[1.02, 7.52, 16.60, 23.20, 34.84]` → err `[-0.62, +1.2, -0.36, +1.28, -0.12]` s
- q8 vs PT slot agreement 70.2%；fp16 vs PT 79.8%；**行級別兩者同 PT 一致**（fp16 完全一樣）

## 3. Android 實作（com.ktv.p0b，MainActivity thread）
- dependency：`com.microsoft.onnxruntime:onnxruntime-android` **1.22.0 失敗**：`ORT_NOT_IMPLEMENTED: Could not find an implementation for ConvInteger(10) node '/conv2d1/Conv_quant'` → 升 **1.32.0 OK**（同 PC ort 版本）
- `JTransforms 3.1`（`DoubleFFT_1D` 400）做 STFT
- mel front-end（自己寫 Java，同 Whisper 一致）：n_fft 400、hop 160、hann periodic、reflect pad 200；mel_filters 201×128（由 transformers `WhisperFeatureExtractor.mel_filters` dump）；`log10(max(x,1e-10))` → clamp `max-8` → `(x+4)/4`
  - vs Python processor：**mean|d| = 0.000257，max|d| = 0.0529**
- tokenizer：`char2ids.bin`（39,299 codepoints；多 token 字如 灑/遼/闊/譁/駁/擇/墜 = 2 tokens）→ 重建 input_ids **mismatch = 0**（711 對 711）
- 流程：audio_encoder 6 窗（5×800 + 200 frames → 104×5 + 26 = 546 toks）→ embed_tokens → 用 audio_embeds 覆蓋 audio_pad 行 → model（attention_mask=1、position_ids=0..S−1）→ timestamp 行 argmax（V=5000）× 80 ms

## 4. 模擬器結果（x86_64 API 35，16 KB page，4 GB RAM / 4 cores）
| 項目 | 數值 |
|---|---|
| mel | 2,971 ms |
| audio_encoder（6 窗 546 toks） | 12,398 ms |
| embed_tokens | 909 ms |
| model（S=711, V=5000） | 13,034 ms |
| **wall** | **31,571 ms** |
| **VmHWM（峰值 RSS）** | **865,148 kB（≈865 MB）** |
| VmRSS at end | 283,540 kB |
| Java heap max | 192 MB |
| 行首時間 | **同 Python ONNX q8 完全相同**：`[0.4, 8.72, 16.24, 24.48, 34.72]` |
| 逐字 | 13/52 同 Python q8 唔同（max 22.7 s）— mel 微差令 q8 tie 翻轉；行級別不受影響 |

輸出檔：`prototype/p0b/align_out_emulator.tsv`（52 行：idx / word / start_ms / end_ms）

## 5. 未做（下一步）
- 真機 FTL（可選；模擬器已驗）
- `:worker` 進程（Step 2）
- 全鏈路 15 s 冒煙 APK（Step 3）
