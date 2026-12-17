# P1 Step 4c-1a — `.lrc` LRC 分 block 對齊（2026-12-16）

## 改動
- **NewJob**：貼上文字若含 `[mm:ss.xx]` → 視為 LRC → 寫 `lrc.txt`（原文）＋ `lyrics.txt`（去時間戳，`"]"` 之後、`"||"` 之前）＋ trans.txt；否則舊行為（刪 lrc.txt）
- **KtvPipeline.alignBlocks**（`lrc.txt` 存在時取代單 block 對齊）：
  - parse `[mm:ss.xx] text` → times(ms)/texts
  - 分 block：`while (time[j+1] - time[i] <= blockMax) j++`；blockMax 預設 45000，可由 `blockmax.txt` 覆寫（測試用）
  - 每 block：`bStart = max(0, t0-300ms)`、`bEnd = next block start (or dur)`；slice `work/vocals16k.wav`（16k pcm16）→ pad 到整數秒 → 寫 `align/block.wav`、`words.txt`（該 block 行）、`lang.txt`、`dur.txt`（block 真時長）→ `OnnxAligner.run` → 結果時間 + bStart → 合併
  - 全域 monotonic 修正：`if (s < prevEnd) s = prevEnd; if (e < s) e = s`
  - helpers：`readWavSamples` / `writeWav16`（ByteBuffer LE）

## Emulator 實測（j3，lrc 2 行、`blockmax.txt=5` 強制 2 block）
- log：`align block 0 [0-8760] lines=1 words=4`；`align block 1 [8460-16000] lines=1 words=5`；`align ms=49942 rows=9`
- align_out：나의 0–80 … 드려요 8400–8560 ｜ 그대 **8560**–8620（clamp 後 = 前 end）… 많아서 14940–15420
- render：mc fail(emulator) → openh264 374 frames 7,607,114 B → RENDERED

## 未做（4c-1b）
- Silero VAD 接入（自動切走長前奏/間奏）
- 純文字（無 LRC）長歌分段（歌詞段落 ↔ VAD 長靜音）
- LRCLIB.net 自動搜 .lrc
