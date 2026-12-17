# P1 Step 1 — AGY follow-up fixes（2026-12-16）

## F1. 單調 Viterbi DP（取代獨立 argmax）
- 有效槽 M = ceil(42 s / 0.08) + 1 = **526**（slot 527..4999 mask 走）
- 約束：start_w ≥ end_{w−1}（偶數 row）；end_w ≥ start_w + 1（奇數 row）
- 結果：`argmaxDiff=18`、argmax 原本 **1 個 zero-duration、2 個倒轉** → DP 後 **zero-duration 0、倒轉 0**
- 「依」：argmax `0–24800 ms`（跳槽）→ DP **`19200–19520 ms`**
- 行首時間不变：`[0.4, 8.72, 16.24, 24.48, 34.72]`（同 Python ONNX q8 一致）

## F2. Tokenizer（BPE + 韓文 LTokenizer）替換 char2ids
- `AlignerTokenizer.java`（純 Java）：
  - GPT-2 byte-level BPE：讀 `bpe_vocab.txt`（151,643）＋ `bpe_merges.txt`（151,387 ranks）
  - 韓文：soynlp `LTokenizer` port — eojeol 上 DP `score = dict hit ? 1 : 0`，**tie 取最長前綴**（soynlp key 係 `(score, len(left))`）；輸出後 clean
  - 中文/英文：space-split → clean → CJK 逐字 / 其他連續累積（同 `tokenize_space_lang`）
- 字典：`korean_dict.txt`（21,009 字，來自 qwen_asr `korean_dict_jieba.dict`）
- **同桌 javac 測試（3 語）**：
  | case | lang | words | ids | expected | mismatch |
  |---|---|---|---|---|---|
  | zh | Chinese | 22 | 123 | 123 | **0** |
  | ko | Korean | 6 | 78 | 78 | **0** |
  | en | English | 6 | 73 | 73 | **0** |
- 中途捉到 bug：LTokenizer tie-break 用錯 right 長度 → 改 (score, len(left)) 後 ko PASS

## F3. 模擬器重跑（tokenizer 版）
- `tokenizer ms=597 lang=Chinese`、`ids S=711`、**`ids vs py: mismatch=0`**
- 輸出同上一版 DP 結果 byte-identical（`diff -q` SAME）
- wall 44.9 s（tokenizer load +13 s；之前 31.6 s），VmHWM **893 MB**（+28 MB）、heap 79/192 MB

## F4. arm64-v8a ORT 16KB 對齊
- 由 app-debug.apk 抽 `lib/arm64-v8a/libonnxruntime.so`（36.3 MB）
- `llvm-readobj -l` → **3 × `Alignment: 16384`** ✅

## 註（AGY 提醒）
- 模型總體積 q8 920 MB + htdemucs 84 MB + font 23 MB + VAD 2 MB ≈ 1,029 MB，貼住 Play Asset Delivery install-time 1 GiB 上限（1,073,741,824 B）
- 若要瘦身：`embed_tokens.onnx` 155.7 MB → INT4/FP8 查表（估 −80 MB）
