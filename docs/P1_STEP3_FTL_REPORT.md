# P1 Step 3 — FTL arm64 真機全鏈路（2026-12-16）

## 方法
- FTL `--type instrumentation`（robo 只跑 ~90 s 太短），`SmokeTest`: 啟動 MainActivity → 等 `stage3 done=true`（或見 `FAILED` 即 fail）→ 要求 out.mp4 > 100 KB。
- Materials **打包入 APK assets**（`assets/ktv/`，987 MB → APK 884 MB；FTL `--other-files` 推嘅檔係 shell-owned → app EACCES，唔可用）。
- `MainActivity`: 見 `assets/ktv/pipe/auto.txt` 或 internal auto → `startForegroundService(JobOrchestrator mode=pipe)`；`WorkerService.doPipe`: internal root = `filesDir/ktvtest`，首次 copy assets（**5.9 s**）。
- 設備：**Frogger (Nothing Phone (4a)) · Android 36 · arm64-v8a**；matrix `matrix-233d9b0b7l014` → test_result: 1 test, 0 failures, **169.9 s**。

## 真機結果（logcat）
| stage | 結果 |
|---|---|
| assets copy | **5,904 ms** |
| stage0 44.1k stereo | 68 ms |
| stage1 demucs (threads=1, arm64) | **exit 0 — 149,017 ms** |
| stage1b accomp | 65 ms |
| stage2a + pad (15.62→16 s) | 27 ms |
| stage2b OnnxAligner (q8) | **5,147 ms**, rows=9 |
| stage2c ASS | 759 B |
| stage3 batch h264_mediacodec 1080p | **FAIL rc=1**（video 0 KiB, frame=0） |
| stage3b libopenh264 4M | **ok, 374 frames, 7,644,033 B** → done=true |
| out.mp4 | **7.64 MB, 374 frames** |

## 發現：FFmpeg h264_mediacodec 1080p 唔 work（16-alignment + auto crop bsf）
- logcat: `[h264_metadata] No NAL unit found in packet.` → `video encoding failed` → `Output file is empty`
- 源碼 `mediacodecenc.c`：`s->height = FFALIGN(avctx->height, 16)`；1080→1088 → `crop_bottom=8` → `mediacodec_init_bsf` 自動加 `h264_metadata=crop_right=0:crop_bottom=8`；本機呢條 bsf path 失敗。
- **CodecProbeTest（真機 FTL probe）**：
  | variant | ok | frames |
  |---|---|---|
  | 1920×1080 plain | ❌ | 0 |
  | 1080 + nv12 / scale+nv12 / audio / yuv420p | ❌ | 0 |
  | **1920×1088 plain** | ✅ | 91 |
  | **1920×1072 plain** | ✅ | 91 |
  | **1920×1088 + nv12** | ✅ | 91 |
  | **1280×720 plain** | ✅ | 91 |
  ⇒ 只有 16 對齊尺寸 work；1080 必經 crop bsf → fail。
- 影響：現時 pipeline 1080p 會 fail → **自動 fallback openh264（成功）**；720p/16 對齊 → mediacodec 可用。
- 可行 workaround（未試）：mediacodec 輸出 1920×1088 → `-c copy -bsf:v h264_metadata=crop_bottom=8` remux 成 1080 顯示。
