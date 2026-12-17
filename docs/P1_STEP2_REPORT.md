# P1 Step 2 — FGS JobOrchestrator + :worker 生命週期（2026-12-16）

**目的**：修 U5（之前 Activity bind :worker → killProcess 後無限重啟），並量 JNI 原生 RAM 峰值。

## 結構
- `JobOrchestrator`（main process，`foregroundServiceType="dataSync"`，`FOREGROUND_SERVICE_DATA_SYNC` 權限）
  - onStartCommand → startForeground → `bindService(WorkerService, BIND_AUTO_CREATE)`
  - onServiceConnected → Messenger `MSG_START{mb,sleep,replyTo}`
  - 收 `MSG_DONE` → `unbindService` → `stopForeground` → `stopSelf`
- `WorkerService`（`android:process=":worker"`）
  - onBind 回 Messenger；MSG_START → thread：`NativeMem.alloc` → sleep → `NativeMem.free` → reply MSG_DONE → `stopSelf()`
  - **onUnbind** → return false；**onDestroy** → 延遲 50 ms → `Process.killProcess(myPid()); System.exit(0)`
- `NativeMem`（JNI `libxmem.so`，x86_64 + arm64-v8a，NDK r28）：
  - `alloc(bytes)` = `malloc` + **每 4096 bytes 寫 1 byte touch**（防 lazy page allocation 假陽性）＋最後 1 byte
  - `free()`、`rssKb()`（讀 /proc/self/status VmRSS）
- MainActivity：`am start --ei orch_mb 1500 --ei orch_sleep 20` → `startForegroundService(JobOrchestrator)`

## 實測（emulator x86_64 API 35，4 GB / 4 cores）
### Run A — 1500 MB
| 時序 | log |
|---|---|
| onBind | pid 9062 oom=0 rss 106,500 kB |
| START | pid 9062 **oom=100** rss 110,340 kB |
| ALLOCATED | mb=1500 **ms=1323 rssKb=1,647,244** |
| FREED | rssKb=112,100 |
| MSG_DONE → unbindService → onUnbind | oom=0 |
| onDestroy → exitProcess | oom=905 rssKb=110,812 |

- **MemAvailable**：before 2,629,948 → **during 1,079,232** → after **2,629,624** → after+8 s 2,629,408
- during `ps`：main 9043 RSS 155,732 kB；**worker 9062 RSS 1,648,012 kB**
- after：`pidof :worker` 空；+8 s 仍 `worker-gone`（**無重啟 loop**；main pid 仍在係因為 activity/task 尚在，唔關 worker 事）

### Run B — 2000 MB
- ALLOCATED mb=2000 **ms=4715 rssKb=2,161,456** → FREED rssKb=114,272 → unbind → onDestroy → exitProcess
- worker-gone ✓

## 未做
- **Room job 狀態持久化** — 未加 Room dependency；計劃用 SharedPreferences/JSON 簡單 state（RUNNING/DONE + job id）代替（少一個 dependency）
