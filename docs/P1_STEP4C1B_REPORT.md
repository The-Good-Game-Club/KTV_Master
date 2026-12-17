# P1 Step 4c-1b — LRCLIB 搜 LRC ＋ Silero VAD 純文字分段（2026-12-17）

## A. LRCLIB 搜尋（NewJobScreen）
- `lrclibSearch(q)`：`GET https://lrclib.net/api/search?q=`（URLEncoder），`User-Agent: KtvApp/0.1`，connect/read timeout 8 s → `org.json.JSONArray` → 只取 `syncedLyrics` 非空，最多 5 筆（trackName/artistName/duration/syncedLyrics）
- UI：歌詞欄下面多一行 `歌名 歌手（LRCLIB 搜尋）` 輸入 + `搜 LRC` 掣 → coroutine `Dispatchers.IO` → 顯示 `揀一首（N）：` + 每筆 `track — artist [m:ss]`（clickable）→ 點即 `lyrics = synced`（LRC 文本，會行 4c-1a 嘅 LRC 路徑）
- Manifest 加 `android.permission.INTERNET`

## B. Silero VAD 純文字分段（無 LRC、dur > 45 s）
- `SileroVad.java`：用 `silero_vad_16k_sequence.onnx`（1.25 MB；一次過餵 [n,576]：64 context + 512 window、h/c [1,1,128]）→ `speech_probs[n]`；同 v5 逐窗模型 Python 對照 max|d|=1.1e−6
- 模型放 `models/align/silero_vad_16k_sequence.onnx`（唔存在 → 回落舊單 block）
- `KtvPipeline.alignPlainBlocks`：
  - probs>0.5 → 32 ms 窗 speech runs；gap ≤200 ms 合併；<250 ms 丟棄 → segs
  - `firstVoiced-300ms` → `lastVoiced+500ms`；> maxBlock+3000 就喺 `[cur+max(5000, maxBlock−15000), cur+maxBlock+3000]`（預設 [30 s,48 s]）揀最闊靜音 gap 中點落刀，冇 gap → `cur+maxBlock` 硬切
  - 歌詞行按**每 block 有聲毫秒比例**分配（`round(cumVoiced/totalVoiced*nl)`，每 block ≥1 行、≤ nl−(剩餘 block 數)）；block 數 > 行數 → 返回 false 回落單 block
  - 抽出共用 `alignRanges(blocks, texts, times)`（LRC 帶 times=錨點；VAD 傳 null）
- doRun：`lrc.txt` → alignBlocks；else if `dur>45 && alignPlainBlocks(...)`；else 舊單 block

## C. 另兩個 AGY 小保險
- DP 錨點無解保護：mask 前先查 `[lo,hi]` 內有冇 finite 值（> −1e29），冇 → 放棄該錨點
- `parseLrcTime` 開頭 `!isDigit(tag.charAt(0)) return null`（meta tag 過濾）

## D. Emulator 實測
- **VAD 路徑**（j60 = j3 複製 + 72 s 合成 vocals [15.62s 人聲 +12 s 靜音]×、無 lrc、6 行歌詞、跳過 demucs）：
  `vad nb=2 segs=10 first=0 last=70880 li=[0, 2, 6]` → `block0 [0-32016] lines=2 words=9`；`block1 [32016-71380] lines=4 words=18`；`align ms=38,766 rows=27`；render openh264 374 frames 7,553,400 B → PIPE END / RENDERED
- **LRCLIB UI**：Home → 匯入影片 → 揀 input.mp4 → NewJob；輸入 `iu` → 搜 LRC → 5 hits（`SoulMate (feat. IU) — IU [3:39]`…）→ 點第一筆 → 歌詞欄 = `[00:16.86]젊음의 한복판에서…`；`開始` 會行 LRC 路徑

## E. 已知環境 flake
- Emulator（x86_64 WHPX）主進程 Compose JIT SIGSEGV（`LookaheadCapablePlaceable`、`ColorSpaceKt.connect`）重現 2 次，時機都係 worker 重載時；繞過：`am start-foreground-service -n com.ktv.app/.JobOrchestrator --es job <id>`（唔開 UI）。真機 FTL 未見。
