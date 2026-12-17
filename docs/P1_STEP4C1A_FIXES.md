# P1 Step 4c-1a fixes（AGY review 後 4 項）（2026-12-17）

## 1. OnnxAligner 快取（`Holder`）
- 3 個 OrtSession（audio_encoder / embed_tokens / model）＋ AlignerTokenizer ＋ mel filters 只初始化一次（`getHolder(modelsDir)`），`alignBlocks` 用完 `closeCache()`
- 新增 5 參數 `run(alignDir, modelsDir, outFile, aLo, aHi)`：DP 偶數行（word start）逐字套窗口 mask `dp[k][t]=NEG if t<lo||t>hi`（k=0 亦套）
- 舊 3 參數 `run` 保留 = `run(..., null, null)`（單 block 舊路徑不變）

## 2. LRC 行錨點 + bEnd 截斷
- `bEnd = min(nextBlockStart, lastLineStart + 12_000, nextBlankTime, dur)`
- 每行首字：`slot=(t_line-bStart)/80` → `aLo=slot-15, aHi=slot+25`（−1.2 s ~ +2.0 s）；字數用 cached tokenizer `splitWords` 計
- 全域 monotonic clamp 保留

## 3. LRC parser
- `parseLrcTime`：`mm:ss`、`mm:ss.x`(×100)、`.xx`(×10)、`.xxx`(×1)
- 多標籤 `[t1][t2] text` → 展開
- meta `[ti:][ar:]` 等非時間標籤自動 skip；空白文字時間點 → `blankTimes` 界標
- 全部按時間排序

## 4. Emulator 實測（j3、lrc 2 行、blockmax=5）
- `align block 0 [0-8760] lines=1 words=4`；`block 1 [8460-16000] lines=1 words=5`；**align ms=43,981**（前 49,942）
- rows=9；`나의 0-80 … 드려요 8400–8560 ｜ 그대 8560–8620 … 많아서 14940–15420`（同前一致）
- 換 2 行 `lyrics.txt` → resume rebuild：`lines.tsv` = `0: 0–4 (0–8560) 나의 마음을 드려요` / `1: 4–9 (8560–15420) 그대에게 받은 게 많아서`
- render：mc fail(emulator) → openh264 374 frames 7.61 MB → RENDERED

## 5. 偶發事件
- 一次主進程 Compose `LookaheadCapablePlaceable.layout` JIT SIGSEGV（emulator x86_64，冷啟動 jank 後）；同日重試 2 次正常完成。未定性，暫記 flake；FTL 真機未見。
