# P1 Step 4b-1 — Compose 4 頁 UI + SAF + 雙語歌詞（2026-12-16）

## 改動
- **MainActivity.kt（Kotlin + Compose Material3）**：4 screens
  - **Home**：title `KTV (play/full)`、`＋ 匯入影片` → `ActivityResultContracts.OpenDocument()`（mime `video/*`）→ 開 background thread copy content:// → `filesDir/jobs/<jobId>/source.mp4` → 去 NewJob；「最近工作」list（`filesDir/jobs` 最近 6 個，click → Result 或 Progress）
  - **NewJob**：歌詞 `OutlinedTextField`（每行一句，`歌詞 || 中文翻譯` 自動 split → `lyrics.txt` / `trans.txt`）、語言 `FilterChip`（Korean / Chinese / English）、`開始` → 寫 `lyrics.txt`/`trans.txt`/`lang.txt` → `startForegroundService(JobOrchestrator)` → Progress
  - **Progress**：每 500 ms 讀 `state.json`；顯示 階段中文 label（已匯入/抽出音軌/人聲伴奏分離/歌詞對齊/燒錄完成）、已用秒數、`STAGE: X`；RENDERED → Result；FAILED 停低
  - **Result**：`完成 ✓`、out.mp4 KB、`重新燒錄（跳過分離）`（再 call orchestrator → resume）、`返回主頁`
- `JobOrchestrator` / `WorkerService`：新增 `trans` extra（bundle + write trans.txt）；lyrics/lang/trans 改 null-safe 寫入（唔覆蓋 UI 已寫檔案）
- Gradle：Kotlin plugin + compose-compiler-gradle-plugin 2.0.21 + compose-bom 2024.10.01（material3, activity-compose）
- **Fix**：`Theme.Material.Light` 嘅 ActionBar 蓋住 Compose 按鈕（bounds 重疊但 tap 落 ActionBar）→ 改 `Theme.Material.Light.NoActionBar`

## Emulator UI 實測（adb input tap + uiautomator dump）
1. Home 顯示：`KTV (play)`、`＋ 匯入影片`、`最近工作`（j3 燒錄完成 / j2 燒錄完成 / j1 失敗 FAILED）
2. tap 匯入 → **DocumentsUI PickActivity**（Recent → Show roots → Downloads → `input.mp4`）→ 揀完 → app 回前景 →
   **NewJob** `新工作 j1797455000014`（歌詞欄、3 chips、開始/返回）
3. tap 歌詞欄 → `adb input text "hello world"` → tap English chip → tap 開始 →
   **Progress** `處理中… j1797455000014` / `階段：抽出音軌` / `已用：8s` / `STAGE: AUDIO_EXTRACTED`
4. 等：demucs exit 0（**472,251 ms** 今次較慢——期間 UI polling/dumps）→ align ms=42,910 rows=2 → ass 597 → render mc bad (emulator) → openh264 374 frames 7,455,753 B →
   **Result** `完成 ✓` / `job: j1797455000014` / `out.mp4: 7281 KB` / 2 buttons
5. tap `重新燒錄（跳過分離）` → log `resume: skip stage0/demucs` + `resume: skip align (existing rows=2)` → ASS→render 14.8 s → **全程 16.0 s** → 回 Result

## 未做（4b-2 / 4c）
- ExoPlayer 試聽、Tap-to-Sync / ±0.2s 字幕微調 UI
- 升降 Key（pitch shift 未實作）
- `||` trans 路徑只 code-level（UI 測試用 ASCII 無 `||`）
- flavor 隔離自動掃描（AAB 零 yt_dlp）、release/PAD ModelRepository
