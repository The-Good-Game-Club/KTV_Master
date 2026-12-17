# P1 Step 4b-2b — 字幕微調（原聲對嘴）＋ 16s 重燒（2026-12-16）

## 實作
- `KtvPipeline.buildAss` 另寫 `lines.tsv`（lineIdx, w0, w1, startMs, endMs, text）— UI 分組用
- `MainActivity.kt`：`Scr.Tune(jobId)`；Result 頁加 **字幕微調** 掣
- `TuneScreen`:
  - **MediaPlayer** 播 `work/mix44.wav`（原聲有人聲；唔用 ExoPlayer — audio-only 免依賴；DisposableEffect onDispose → stop/release）
  - 每 100 ms poll `currentPosition` → posMs
  - 行 list：顯示 `i: [start–end] text`；**規則標紅**（dur<400ms 或 字數/秒>10 → ⚠）；click 選行
  - `-0.2s` / `+0.2s`：該行（或 Ripple 勾選 → 由 sel 到最後）所有字 s,e += delta（clamp ≥0；若早過上一行尾，截短上一行最尾字 end）
  - `🎯 唱到即按`：delta = (posMs − 150) − lineStart
  - `儲存並重燒`：寫回 `align_out.tsv` + `lines.tsv` → startForegroundService(Orchestrator) → Progress（resume：skip demucs+align → buildAss → render）
- AGY 兩個防呆：MediaStore 存相簿加 **IS_PENDING 1→0**；Home 執行中 job（非 RENDERED/FAILED/NEW）**隱藏「刪除」**

## Emulator 實測（UI 驅動：uiautomator dump + input tap）
- j3 re-render → 生成 `lines.tsv`：`0  0  9  0  15440  나의 마음을 드려요 그대에게 받은 게 많아서`
- Tune 畫面：`字幕微調 j3`、`pos=0ms lines=1 sel=0`、▶ 播原聲 / 🎯 唱到即按 / -0.2s / +0.2s / Ripple / `0: [0–15440] …` / 儲存並重燒
- tap `+0.2s` → 行變 `[200–15640]` ✓（v=1）
- tap ▶ 播原聲 → pos=2740ms、掣變 `⏸ 暫停` ✓
- tap 🎯 唱到即按（pos≈11.1s）→ 行變 `[11105–26545]` ✓
- tap 儲存並重燒 → `align_out.tsv` 更新（`0 나의 11105 11185`…）→ state **RENDERED**；`render_mc_pad FAIL rc=1`（emulator）→ openh264 ok 374 frames 7,461,603 B → done

## 未做
- ExoPlayer 播 `out.mp4` 預覽（用 MediaPlayer 播 mix44 代替）
- 逐字 ±微調（現只行級 ±0.2s / tap-to-sync）
