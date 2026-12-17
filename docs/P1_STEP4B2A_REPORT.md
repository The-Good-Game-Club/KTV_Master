# P1 Step 4b-2a — AGY 3 尾巴 + Result 出口（2026-12-16）

1. **取消任務殺 demucs 孫進程**
   - `KtvPipeline.curDemucs`（volatile Process）在 `pb.start()` 後 set、`waitFor` 後清
   - `WorkerService.onDestroy()`：`curDemucs.destroyForcibly()`（java.lang.Process）先在 exitProcess 前
   - `JobOrchestrator.onDestroy()`：bound→unbindService + releaseWakeLock
   - ProgressScreen 加 **取消** 掣 → `ctx.stopService(Orchestrator)` → go Home
   - 實測（emulator）：job jc1 → demucs pid 14766 跑緊（RSS 517MB）→ tap 取消 → 5 s 後 `ps` 只剩 main（無 :worker、無 libdemucs）；log `read interrupted by close()` → `PIPE END` → `got MSG_DONE`
2. **Home 每個 job「刪除」**：Row{job Text weight(1f) clickable + Text("刪除") clickable → deleteRecursively + refresh}
   - 實測 dump 見「刪除」x2（j1797455000014、j3）
3. **Progress 輪詢 500ms → 1000ms**
4. **Result 出口**：
   - `儲存至相簿`：MediaStore.Video insert（DISPLAY_NAME ktv_<job>.mp4、RELATIVE_PATH Movies/KTV）→ IO 寫入 → 顯示「已存至 Movies/KTV」
     - 實測：tap → 訊息出現；`/sdcard/Movies/KTV/ktv_j3.mp4` 7,603,451 B ✅
   - `分享影片`：FileProvider（authority `${applicationId}.fileprovider`、`res/xml/file_paths.xml` `<files-path path="jobs/"/>`）→ ACTION_SEND video/mp4 + FLAG_GRANT_READ_URI_PERMISSION + createChooser

## 額外（環境坑）
- emulator `/data` 滿 → `adb install -r` 報 `INSTALL_FAILED_INSUFFICIENT_STORAGE`（`lastUpdateTime` 唔變 → 以為已 update 其實冇！）→ 清掉 external models 副本（983MB）、`/data/local/tmp` font、j1/j2 job 後 1.6GB 可用 → install 成功
- 教訓：每次 adb install 之後要 verify `dumpsys package … lastUpdateTime` / UI 有冇新元素，唔好信 log 一句省略
