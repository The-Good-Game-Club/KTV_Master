你哋團隊過去兩日嘅執行力非常強——特別係喺 WSL2 成功編出純 LGPL + `libass` + **`libopenh264` 軟編兜底** 嘅 `FFmpegKitNext` 9.0.2 AAR（29.7MB），仲喺模擬器親手捉到「`h264_mediacodec` 返回 `rc=0` 但實際輸出 `0 frame / 317B`」呢個極陰險嘅靜默失敗陷阱，並上咗 Firebase Test Lab 真機驗通 Qualcomm `c2.qti.avc.encoder`。

但冷靜審視全局：**進度大方向無走偏，不過 P0 漏咗一個極大嘅 Android 端未驗黑盒（`Qwen3-ForcedAligner` 嘅無 Python 落地），而且 `U1 + U2` 合埋其實係一個未閉環嘅產品死結。** 以下逐項回答 A–D：

---

### A. 進度是否合乎計劃？有冇偏離或漏做嘅 P0 驗證？

**80% 合乎預期，但漏咗 2 項原本 P0 必須摸底嘅驗證：**

1. **🔴 最大漏網之魚：`Qwen3-ForcedAligner-0.6B` 從未離開過 PC Python/PyTorch！**
   - P0-B 驗咗 `demucs.cpp` NDK、驗咗 `FFmpegKitNext`、驗咗 `:worker`，**唯獨完全無驗 `Qwen3-ForcedAligner-0.6B` 點樣喺 Android C++/Kotlin（無 Python `qwen-asr`）跑起來！**
   - 呢個係 0.6B 多模態模型（Audio Encoder + Qwen Transformer + Slot Head）：① `sherpa-onnx` 原生未封裝呢個 ForcedAligner API，你要自己用 `onnxruntime-android` 載入 INT8 ONNX，並喺 Kotlin/C++ 1:1 重寫佢嘅 Mel-spectrogram 前端、BPE Tokenizer 同時間槽解碼；② 佢喺 Android 嘅真實峰值 RAM（估計 1.5–2.2GB）同模型體積（需確保連 `htdemucs` < 1GB 先塞得入 Google Play Asset Delivery `install-time` pack）目前係未知數。
2. **🟠 真機 ARM64 未實跑 `demucs.cpp` JNI + `libomp.so` 2.2GB 峰值存活測試：**
   - P0-B 喺模擬器只用 `adb shell` + `LD_LIBRARY_PATH=.` 跑 CLI，FTL 真機只跑咗 3 秒 `MediaCodec`。尚未驗證將 `demucs.cpp` 包入 APK JNI（`libomp.so` 放 `jniLibs/arm64-v8a/`，唔靠 `LD_LIBRARY_PATH`）喺真機 `:worker` 頂住 **2.2GB RSS** 跑完 1 個 segment 唔被 `lmkd` 殺。

---

### B. 需要即刻修正嘅地方（按優先次序 P0 → P3）

#### 1. 【最高優先】`U1`（自動切 block 失敗）+ `U2`（0.95s 對齊 + `±0.2s` 微調）合埋**唔夠安全**！
睇清楚數據之間嘅因果鏈：
- `Qwen3-ForcedAligner` 之所以有 **median 0.95s**，前提係**已經有人幫佢準確切成 4 個短 block**；一旦 `U1` 自動切 block 失敗（得 17–23%）而退回全曲直餵，誤差係 **23.6s + 62% zero-duration**——嗰陣莫講話 `±0.2s` 微調，直頭係全毀！
- 就算切啱 block（median `0.95s`、P90 `2.25s`、30% zero-duration），淨係俾 `±0.2s` 掣亦唔夠：偏 2.25 秒要狂撳 11 次，而且平移救唔到 `duration = 0s`（整句歌詞 0 秒閃過）。

**即刻修正方案（唔使再浪費時間死磕純文字盲切算法）：**
1. **用 `.lrc` 繞過 80% 嘅 `U1`**：接入免費無需 API Key 嘅開源歌詞庫 **`LRCLIB.net`**（或允許匯入 `.lrc`）。`.lrc` 本身已有行級時間（誤差 <0.5s），天然 100% 準確切好 ≤45s blocks，Aligner 只需做行內/段內逐字 `\K` 時間對齊！
2. **純 `.txt` 無時間軸時用「15 秒人工點 3 下切段」取代盲猜**：由 Silero VAD 自動標出全曲最長嗰 3–4 段間奏（>4s 無人聲），播間奏後頭 2 秒人聲，叫用戶喺歌詞列表**點一下「呢段間奏後由邊行開始唱」**——點 3 下花 15 秒，換嚟 100% 準確切 block！
3. **微調前必加「80 行規則自動修復（Timestamp Sanitizer）」+「播歌即按 Tap-to-Sync」**：先用代碼將所有 `end <= start` 或 `duration < 0.15s` 嘅塌陷字，喺前後有效時間錨點與 VAD 有聲區間內按字數均分插值（消滅所有 0 秒字）；UI 除 `±0.2s` 外，加一個**聽住歌撳「呢句而家開始」嘅 Tap-to-Sync 掣**（1 下修好 2.25s 偏差）。

#### 2. 【即刻解開】`U5` 同 `U6` 唔係難題，10 分鐘內可徹底結案
- **`U5`（`:worker` 被殺後無限重啟）根因與 4 步正統修法**：
  - 根因：只要 Client 端未 `unbindService()`，`:worker` 自己 `killProcess` 喺系統眼中等於 Crash，`BIND_AUTO_CREATE` 必自動重拉！另外**嚴禁由 Activity bind `:worker`**（退背景即出事），必須由主進程嘅 **`ForegroundService` (`JobOrchestrator`)** 去 bind（嗰陣背景 `oom_score_adj` 會係安全嘅 `≤200`；你測出 `0` 係因為當時 Activity 喺前台）。
  - 正確退場順序：`① :worker 寫完檔回傳 DONE` → `② 主進程 FGS 先呼叫 unbindService(conn)` → `③ :worker 觸發 onDestroy()` → `④ :worker 延遲 50ms 呼叫 exitProcess(0)`。零重啟、100% 回收 2.2GB RAM。
- **`U6`（`ByteBuffer.allocateDirect(100MB)×6` OOM）係測試擺烏龍**：
  - Android Java 嘅 `ByteBuffer.allocateDirect` 會透過 `VMRuntime.registerNativeAllocation` **計入 Java ART Heap 上限（僅 256–512MB）** 並等 Java GC 回收，當然第二次就爆 OOM！
  - 但 JNI C++ 入面嘅 `malloc` / `Eigen`（如 `demucs.cpp`）**完全唔受 Java Heap 上限管制**。刪除 `ByteBuffer.allocateDirect` 測試，改用 5 行 JNI C++ `malloc()` 測試即可，`U6` 直接銷案。

#### 3. 【渲染防線】`MediaCodec` 只測 1 部真機有風險，但你已有完美解藥
- Nothing Phone (4a) 只驗咗 Qualcomm `c2.qti.avc.encoder` + 720p 3 秒片；去到 MediaTek / Exynos 真機或遇到奇數高寬（如 `1920×818` 電影裁邊）、4K、背景硬件編碼器被相機搶佔時，隨時重演你在模擬器見到嘅「`rc=0` 但 `0 frame`」慘劇。
- **封死風險做法**：既然你已經將 **`libopenh264`** 編入同一個 AAR，正式渲染管線寫死：
  1. 濾鏡尾固定加 `scale='trunc(iw/2)*2:trunc(ih/2)*2',format=nv12`；
  2. 先跑 `h264_mediacodec`，跑完**強制用 `FFprobeKit` 驗 `frames >= expected * 0.95 && size > 50KB`**；
  3. 唔過即刻**自動 fallback `-c:v libopenh264`**。有呢條雙保險，100% 機型穩過，1 部真機都夠開工。
- **補驗一個細節**：`libass` 你只驗咗中文「你好世界」，請即刻加一句韓文 `나의 사춘기에게` 確認內嵌字型無韓文豆腐字。

#### 4. 【低成本修妥】`U3`（Chroma Key `G#` 判成 `D#`）
- 如上次診斷，`D#` 係 `G#` 嘅完全五度（第 3 泛音能量蓋過基音）。限制頻段喺 **65–523Hz (C2–C5)** + 用 **Direct CQT 36-bin** + 幅值取 **`log1p`** 後先跑 Krumhansl 相關係數，半日內可修好 PASS。

---

### C. 目前完成度評估 & P1 先後排程

- **目前整體完成度：約 `14%`**（以全案總量 ~95–105 人日計，已完成 ~13–15 人日最難嘅 NDK / FFmpegKitNext 基建排雷；**剩餘工作量約 `80–90 人日`**）。
- **P1 強烈建議按以下順序排（先補最後黑盒、先通全鏈路、後寫 UI）**：
  1. **Step 1（3–4 日）— 補驗 Android 端 `Qwen3-ForcedAligner` INT8 ONNX**：喺 APK `:worker` 用 `onnxruntime-android` 跑通一個 45s block 對齊，核對與 PC Python 時間戳一致並量出真機/模擬器峰值 RAM。
  2. **Step 2（3 日）— 實作 `JobOrchestrator` FGS + `:worker` 標準生命週期（修妥 U5）**：跑通「主進程 FGS bind → worker C++ 食 2GB RAM → unbind → worker exit → RAM 歸零」閉環，並加 Room Job 狀態持久化。
  3. **Step 3（3–4 日）— 無靚 UI 嘅「全鏈路 15s 冒煙 APK」上真機**：將 `demucs.cpp` JNI（連 `jniLibs/libomp.so`）+ `VAD/Aligner` + `FFmpegKitNext (libass + mediacodec/openh264 fallback)` 串成一鍵 Debug 流程，推上真機（FTL）跑通一條 15 秒韓中雙語短片。
  4. **Step 4（4–5 日）— 正式 Compose UI 骨架 + SAF 選檔 + 雙 Flavor（`play` / `full`）物理隔離建置**。

---

### D. 仲有 3 件應該做但未做嘅事

1. **即刻備份並鎖定嗰個 29.7MB `FFmpegKitNext` 9.0.2 AAR**：連同 WSL build script、commit hash 同所有 `.so` 嘅 16KB `llvm-readobj` 報告一齊歸檔備份（避免日後 WSL 環境更新搞爛 Nix cache 要重編幾個鐘）。
2. **花半日順手試埋 `sevagh/demucs.onnx`（跑喺 `onnxruntime-android`）**：既然 VAD 同 Qwen3 都要引入 ONNX Runtime，若 `htdemucs.onnx` 靠 ORT Memory Arena 能將 2.2GB RSS 壓低、並將手機 40–90 分鐘縮到 15 分鐘內，就唔怕撞 Android 15 嘅「24 小時累計 6 小時 `mediaProcessing` FGS 上限」。
3. **買一部平價二手真機（HK$800–1,000 嘅 8GB RAM Snapdragon 舊機）做長跑測試**：Firebase Test Lab 唔單止 2027-09 退役，更現實嘅係 **FTL 單次測試有 15–30 分鐘 timeout 上限**——你永遠無辦法喺 FTL 測一首跑 45–90 分鐘嘅完整 `demucs.cpp` 長歌、熄屏待機 1 小時存活率同機身發熱降頻。進入 P2 前一定要有一部實體機插喺枱面跑過夜測試。
