# P1 Step 2 — AGY 3 patches（2026-12-16）

1. **FGS type**: `dataSync` → `mediaProcessing`
   - Manifest: `FOREGROUND_SERVICE_MEDIA_PROCESSING` 權限；service `android:foregroundServiceType="mediaProcessing"`
   - `startForeground(id, n)` on API <35；API ≥35 傳 `FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING`
   - 新增 `onTimeout(startId, fgsType)` → state TIMEOUT + finishUp
2. **BIND_IMPORTANT + PARTIAL_WAKE_LOCK**
   - `bindService(intent, conn, BIND_AUTO_CREATE | BIND_IMPORTANT)`
   - `PowerManager.PARTIAL_WAKE_LOCK` reclaim 90 分鐘 timeout；finishUp / disconnected 時 release
   - ⚠️ 需要 `<uses-permission android:name="android.permission.WAKE_LOCK"/>`（漏咗 → `SecurityException` crash；已補）
3. **onServiceDisconnected** → writeState("FAILED_DISCONNECTED") + `unbindService` + release wakelock + stopForeground + stopSelf（防 lmkd 殺 worker 後 BIND_AUTO_CREATE 無限重拉）
4. **Job state**：`filesDir/jobs/state.json`（tmp 寫入 + delete+rename，主進程唯一 writer）；唔用 SharedPreferences
   - content: `{"state":"RUNNING|DONE|FAILED_DISCONNECTED|TIMEOUT","mb":...,"sleep":...,"ts":...}`

## 重測（emulator x86_64 API35）
- `onStartCommand mb=500 sleep=6` → bind → `MSG_START` → `ALLOCATED ms=1814 rssKb=623,256` → `FREED 112,232` → `MSG_DONE` → `unbindService done` → `wakeLock released` → `onUnbind` → `onDestroy` → `exitProcess`
- `run-as com.ktv.p0b cat files/jobs/state.json` → `{"state":"DONE","mb":500,"sleep":6,"ts":1797437132272}`
- `pidof com.ktv.p0b:worker` → empty（worker-gone）
