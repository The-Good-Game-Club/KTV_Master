我已經完整讀完 [PLAN.md](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L1-L622)。直講結論：**呢份計劃書表面結構好工整，但底層存在兩個致命嘅音訊 ML 架構誤解、多處 Android 系統 API 與授權事實錯誤，而且工程量至少低估咗一倍。** 如果唔改技術選型直接開工，項目有極高機率喺 P0 或 P2 爛尾。

以下按要求分四節嚴格審核：

---

## 1. 可行性評分表

### 1.1 分階段評估（P0 – P5）

> 先指算術混亂：計劃書喺 [§0](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L18) 寫 `70–85 人日`、[§6](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L426) 寫 `63–83 人日`、[§9 WBS](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L508) 寫 `88 人日`（仲話已含 ±20% buffer），三個總數自己都對唔上。更重要係，宣稱「用 CP agent 並行壓到 8–10 週」忽略咗本案 60% 時間耗喺 **NDK 交叉編譯、算子 lowering、真機熱降頻/OOM 調試及音訊 parity 調參**——AI agent 幫你寫到 Kotlin boilerplate，但代替唔到真機物理瓶頸。

| Phase | 現實程度 | 計劃人日 | 合理預估人日 | 預估差距理由 | 最可能卡死嘅位 |
|---|---|---:|---:|---|---|
| **P0 Spike** ([§6](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L360-L371)) | **幻想** | 5–8 | **15–22** | 5–8 日要做齊 5 個重型跨平台 Spike（ExecuTorch export、ONNX+QNN、whisper.cpp NDK、FFmpegKitNext Nix 自編 AAR、proot Debian PyTorch），平均每個得 1–1.5 日，連 WSL2/Nix/NDK 工具鏈都未裝完。 | **S1** `htdemucs` 喺 `torch.stft` / `complex64` 直接 export 失敗；**S4** Windows 主機跑唔郁 `FFmpegKitNext` Nix build 鏈。 |
| **P1 骨架** ([§6](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L373-L380)) | **樂觀** | 10 | **14–18** | Compose + Room 骨架唔難，但低估咗 YouTube 2K/4K DASH 影音分離下載 + 合併、反爬蟲 403/PO Token 處理，以及 Android 14–16 FGS 狀態持久化。 | YouTube 2K/4K 幾乎只有 **VP9/AV1**，用 [§5.1](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L251) `ext=mp4` 條件根本攞唔到 >1080p 畫質；無 Cookie 下 `web_embedded` 仍頻繁觸發 bot check。 |
| **P2 歌詞+對齊** ([§6](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L382-L389)) | **幻想** | 15 | **30–45** | **全書最大技術盲區**：完全誤解 `stable-ts` `align()` 原理（見下題 1b），以為係外層 400–600 行 Kotlin 文字 DP；同一個 15 日仲要寫音訊解碼 RMS 波形手勢選區器（`#SILENCE`）、雙語拖拽編輯器、NetEase API、OpenCC。 | 歌聲自由轉錄出現嚴重漏句／重複副歌塌陷（如 `어떡해 ×4`），外層 Kotlin DP 無聲學時間錨點，5 首基準歌完全過唔到 `≤ 0.3s` 驗收。 |
| **P3 分離+渲染** ([§6](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L391-L398)) | **樂觀偏幻想** | 15–20 | **28–38** | 低估咗 ① Native 引擎串聯嘅 RAM 峰值管理、② Android `libass` CJK 字型打包與 `fontconfig` 初始化、③ `libass` CPU 軟件濾鏡同 `MediaCodec` 硬件編碼器喺不同 SoC 嘅色彩空間/stride/碼率對接。 | 分離完 Native allocator 未歸還實體頁就開 FFmpeg 燒片，觸發 LMKD `SIGKILL`；以及 Android 缺 Windows 字型導致韓中 ASS 變方格（tofu）或爆行。 |
| **P4 分析+Library** ([§6](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L400-L406)) | **樂觀** | 10 | **16–22** | 換用不同 pitch 算法（Essentia/TarsosDSP vs `librosa.pyin`）卻要求「音域頭尾音完全一致」極難；且 SAF 雲端同步方案對 Google Drive 根本行唔通（見 §2/§3）。 | 假音／氣音處單幀 octave error 令音域頭尾音與 PC 差幾個半音，連帶令 `{Range}` 檔名驗收失敗；SAF 寫大檔入雲端 provider 失敗。 |
| **P5 打磨+驗證** ([§6](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L408-L414)) | **樂觀** | 8–10 | **15–20** | 3 款 SoC（含 8GB RAM 嘅 SD 778G）跑 6 分鐘長歌 + 4K + 5 首基準歌 parity 回歸，單跑一輪測試都要幾個鐘，還要處理熱降頻與中國品牌 ROM 殺後台。 | **Snapdragon 778G (8GB RAM)** OOM 被殺或單首跑超過 25 分鐘；多個 NDK 庫合流時 `libc++_shared.so` / OpenMP 符號衝突。 |
| **總計** | **嚴重低估** | **63–88** | **118–165** | 單人全職實際需 **6–8 個月**；即使有 AI agent 輔助，日曆時間亦需 **16–22 週**。 | — |

---

### 1.2 五大關鍵技術點成功率評估

| 技術點 | 成功率 | 工程判斷與具體理由 |
|---|---:|---|
| **a) ExecuTorch (`torch.export` + XNNPACK/QNN) 導出並跑 `htdemucs`（7.8s segment + 0.25 overlap）** | **< 10%**（按附錄 S1 直出 + QNN）<br>**30–35%**（大改源碼拆 STFT + 純 XNNPACK CPU） | 1. **[§13 S1](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L565-L568) 嗰 4 行 `SegmentWrapper` 100% 直接報錯崩潰**：`htdemucs` 係時域+頻域雙分支架構，`forward()` 內含 `torch.stft`、`torch.istft`、`torch.complex64` 複數張量及動態 padding / `Fraction` 運算。`torch.export` + XNNPACK/QNN **唔支援 `complex64` 與 `istft` 原生 lowering**。要導出必須手改 `htdemucs` 源碼，將 STFT/iSTFT 切出模型外（喺 Android C++ 自寫完全對齊 PyTorch center-pad / Hann window 嘅 STFT/iSTFT）或改寫為固定權重實數 `Conv1d`（CaC 模式）。<br>2. **QNN（Snapdragon NPU）基本無望**：QNN HTP 對 Cross-Transformer + GroupNorm + 大 kernel `ConvTranspose` 支援度差，INT8 量化會破壞相位相消產生嚴重音樂雜訊，FP16 會大量 fallback 回 CPU 造成反效果。<br>3. **拼接漏細節**：Demucs `apply_model` 並非單純 0.25 overlap 平均，而係帶 **triangular transition weight window** + center trim（且 PC 預設 `shifts=1` 會跑兩次 random shift）。漏做 triangular window 每 5.85s 接縫會有啪啪聲，相關係數亦過唔到 `0.99`。 |
| **b) 將 `stable-ts` 的 forced-alignment DP 移植到 Kotlin** | **10–15%**（按計劃書 Kotlin 外層移植）<br>**55–65%**（若改寫 `whisper.cpp` C++ 底層，但工時 ×3） | 1. **根本搞錯咗 `stable-ts` `align()` 嘅工作原理**：[§5.4](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L296-L299) 以為係「先用 `whisper.cpp` 轉錄出文字，再喺 Kotlin 寫 400–600 行 DP 對齊真歌詞」。**大錯特錯！** `stable-ts` 的 `model.align(audio, text)` 係將已知歌詞編成 Whisper BPE tokens，喺 Decoder 做 **Teacher Forcing**（強迫每步餵入真歌詞 token），直接 hook 抽取 Transformer 指定 alignment heads 嘅 **Cross-Attention 權重矩陣** 跑 token-to-frame DTW + VAD 靜音壓制。<br>2. **`whisper.cpp` 無此 API**：`whisper.h` 嘅 `dtw_token_timestamps` 只能對**模型自由轉錄估出嚟嘅 token** 算時間戳，**冇 teacher-forced 餵入完整已知歌詞並導出 cross-attention 矩陣嘅 API**。<br>3. **歌聲自由轉錄必死**：KTV 歌聲（拖長音、韓文連音、混響、BOL4 重複句 `어떡해 ×4`、林志炫弱唱段）喺自由轉錄下必出現漏句或幻覺；一旦 `whisper.cpp` 漏轉錄某句，外層 Kotlin 文字 DP 根本冇聲學 frame 時間可用，只能線性硬猜，絕對達唔到 `≤ 0.3s` 同 `\K` 逐字走色精度。 |
| **c) 用 `FFmpegKitNext` 自建含 `libass` + `rubberband` 的 AAR** | **75–80%** | 1. **技術上最可行嘅一項**：`arthenica/ffmpeg-kit-next` 嘅 Nix build scripts 原生已提供 `--enable-libass` 及 `--enable-rubberband` 選項。<br>2. **三大隱藏代價**：① 申請人用 Windows PC，而 `FFmpegKitNext` 依賴 Nix + Linux/macOS NDK 交叉編譯環境（必須起 WSL2/Docker 並配置 NDK r28+ 16KB page alignment）；② Android 無桌面字型庫，必須自帶韓中 CJK 字型檔並配置 `fontconfig` / `fontsdir`，否則 `libass` 渲染韓中雙語必出亂碼豆腐字或字距跑位；③ 編入 `librubberband` 會觸發 **GPLv2+** 傳染（除非買商業授權或改用 LGPL 嘅 `SoundTouch`）。 |
| **d) `whisper.cpp` 跑 `ggml-turbo`（q5）在手機上的速度與韓文準確度** | **40–45%**（指同時滿足 S3 `≤ 60s` + 韓文歌聲逐字可用） | 1. **算力誤判**：`whisper-large-v3-turbo`（809M）只係將 Decoder 由 32 層減到 4 層，**Audio Encoder 依然係完整 32 層 `large-v3`（佔 >600M 參數）**！官方 `examples/whisper.android` 預設係**純 ARM CPU NEON** build，喺 SD 8 Gen 3 純 CPU 跑 3:47 分段音訊 + DTW（尤其排喺 Demucs 滿載發熱降頻之後）實測需 **110–200s+**，根本過唔到 [S3](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L368) `≤ 60s`（SD 778G 更要 5–8 分鐘）。必須自行喺 NDK 打通 **`GGML_VULKAN=1` GPU 加速** 先有機會壓入 45–75s，計劃書隻字未提 Vulkan。<br>2. **韓文歌聲準確度**：`turbo` `q5_0` 對韓文「講嘢」極準，但對韓文「唱歌」（連音變音如 `나의→나에`、長母音拉音、氣音哭腔）比 32 層 decoder 更容易喺間奏／尾音 loop 或吞字。 |
| **e) Essentia / TarsosDSP 取代 `librosa` 做 key + vocal range** | **70%**（出參考值）<br>**20–25%**（過 F11/§8.1 parity + 授權合規） | 1. **踩中 AGPL/GPL 授權地雷**：**Essentia 係 AGPL-3.0**、**TarsosDSP 係 GPL-3.0**（見 §3.3），計劃書卻當無問題推薦。<br>2. **頭尾音極易不一致**：PC 版 `librosa.pyin` 用多候選概率 + HMM Viterbi 全局平滑；TarsosDSP 只有基礎 `YIN`，Essentia 用 `PitchYinFFT`。歌聲只要有 0.1 秒氣音或泛音被多判/少判為 voiced（octave jump），整首歌嘅 `min/max note`（頭尾音）就會改變，直接令 [§8.1](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L467-L468)「range 頭尾音相同」及「檔名完全一致」雙雙 fail。<br>3. **方向錯咗**：`analyze_song.py` 只有 191 行，直接配 MIT 授權嘅 PocketFFT/KissFFT 用 Kotlin/C++ 1:1 照搬 `librosa` 嘅 pYIN + Krumhansl 12-bin chroma 只需 ~500 行代碼，根本唔應該引入重型 AGPL/GPL 庫。 |

---

## 2. 漏洞清單（計劃書漏咗乜）

| 嚴重度 | 類別 | 計劃書遺漏／設計缺陷 | 後果 |
|---|---|---|---|
| **Critical** | **記憶體管理** | [§0](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L19) 最低要求 **8GB RAM**，[§3.2](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L152) 卻定「峰值 ≤ 3GB」；且將 4 個 Native 大怪獸（CPython、ExecuTorch/ONNX、`whisper.cpp`、`FFmpeg`）塞喺同一進程。Android Bionic Scudo allocator `free()` 後唔會即時歸還 dirty pages 俾 OS，8GB 手機扣去系統常駐後單一背景 App 超過 **1.8–2.2GB** 即被 `lmkd` 強殺。完全漏咗**獨立 `:worker` 子進程（階段跑完即 `exitProcess(0)` 強制 100% 回收 Native RAM）**架構。 | 8GB 機型（如 SD 778G）跑到一半必被系統無預警 `SIGKILL`，連 `try-catch` 都接唔到。 |
| **Critical** | **架構（影音渲染與取樣率）** | ① [§5.6](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L321-L325) 混寫 `FFmpegKitNext + libass` 同 `MediaCodec`：若經 FFmpeg `-c:v h264_mediacodec`，佢**唔支援 CRF 恆定畫質**，唔按解析度顯式計 bitrate 畫質會爛成馬賽克，且跨 SoC 有 `NV12` stride 相容坑；② 完全漏咗音訊重取樣管線（YouTube `m4a/opus` 常為 `48kHz`，Demucs 要 `44.1kHz stereo`，Whisper 要 `16kHz mono`）；③ 漏咗 APK 內嵌韓中雙語開源字型檔。 | 燒出嚟嘅影片低碼率模糊、音畫不同步（48k 當 44.1k 慢 8.8%）、或韓中字幕變方格。 |
| **Critical** | **熱管理** | 手機無風扇（持續散熱僅 4–6W），連續滿載 8 分鐘喺第 2–3 分鐘必觸發 `THERMAL_STATUS_SEVERE`。完全無 `PowerManager.OnThermalStatusChangedListener` 監控、無動態降 thread 策略、無過熱自動冷卻暫停，亦無邊充邊跑高溫保護。 | 後半段 Whisper 同 FFmpeg 速度跌一半以上，甚至被 OEM 溫控直接殺服務。 |
| **High** | **狀態機 / 崩潰恢復** | ① [§5.9](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L342) 竟然將 `video.mp4`、`vocals.wav` 等中間檔放喺 **`app cache`（`cacheDir`）**！用戶跑完第一階段對齊停喺 `VERIFY` 隔日先按「燒錄」，OS 隨時已清走 `cacheDir`；② 3–5 分鐘分離階段無 per-segment checkpoint；③ 用戶喺 `VERIFY` 改詞/`#SILENCE` 後嘅狀態機回退重跑邏輯完全缺失。 | 按「燒錄」時報 `FileNotFoundException`，前面幾分鐘白跑；中途被殺要由頭再跑。 |
| **High** | **儲存 / 檔案權限** | ① **暫存容量計錯數**：[§3.2](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L153) 寫每首暫存 `≤ 1.5GB`，但 6 分鐘 4K 原片（~600MB）+ 多條立體聲 WAV（~400MB）+ 變 Key WAV + 燒錄中 4K MP4（~700MB）單首峰值已達 **2–2.5GB**，開佇列排 3 首（FR-16）即爆碟；② **SAF 雲端大誤區**：Google Drive Android `DocumentsProvider` **根本唔支援 `ACTION_OPEN_DOCUMENT_TREE`**，用戶無法透過 SAF 揀 Google Drive 資料夾自動歸檔！ | 4K 長歌寫爆儲存空間崩潰；承諾取代 iCloud 嘅 Google Drive 自動同步功能直接做唔出。 |
| **High** | **發佈路徑與模型更新機制** | `htdemucs` + `ggml-turbo-q5` + CJK 字型合共 **700MB–1.5GB**。計劃書完全無講：**模型擺邊度託管？邊個比 CDN 流量費？** 首次啟動下載斷線續傳、SHA-256 校驗、模型版本升級遷移點做？若塞入 APK（>1GB），側載安裝需雙倍剩餘空間極易失敗；而 `yt-dlp` 熱更新按鈕涉動態載入代碼（DCL）及 GitHub API rate limit（60 次/hr）。 | 用戶裝完空殼 App 下載模型失敗卡死喺首頁；或 GitHub IP 限流更新唔到 `yt-dlp`。 |
| **High** | **法務** | ① 實作 `web_embedded` 繞過 YouTube 403 限流並分發 APK，有明確 YouTube ToS / DMCA 1201 下架風險（即使唔上 Play，放 GitHub Public Repo 亦可能收 takedown）；② 未授權直連網易雲 API 抓詞有地區 IP 封鎖與侵權風險，且無開源備援（如 LRCLIB）；③ 漏審 Essentia (AGPLv3) 與 TarsosDSP (GPLv3)。 | 公開分發即踩版權與開源協議雙重紅線；海外 IP 搜唔到網易雲歌詞。 |
| **Medium** | **UX 流程** | **手機預檢（VERIFY）無同步音訊試播 + 微調 UI**：[§5.4](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L300) 只俾用戶睇乾巴巴嘅 SRT 文字同 summary，唔配 `ExoPlayer` 同步播歌疊加字幕預覽，人類點睇得出慢咗 0.4 秒？發現歪咗亦無直覺嘅 Tap-to-sync / `±0.1s` 微調掣（只在 R5 當備案提一句）；另外 6 吋直向螢幕唔做 pinch-to-zoom + 播放頭定位，根本拉唔準 `#SILENCE` 波形區段。 | 用戶要等燒完整條 MP4 播先知某句對歪咗，焗住返轉頭用手機鍵盤手改 SRT 時間碼，體驗極差。 |
| **Medium** | **背景執行與 OEM 殺後台** | ① Android 15+ `mediaProcessing` FGS 觸發 6 小時配額上限時，系統呼叫 `Service.onTimeout()` 後幾秒內唔停即拋 `RemoteServiceException` crash（佇列排多首 4K 長歌或任務卡死就會撞牆）；② 完全忽略 Xiaomi / Samsung / vivo / OPPO 原廠省電精靈（熄屏高負載 3–5 分鐘照殺 FGS），漏咗電池優化白名單引導。 | 熄屏擺袋跑歌，5 分鐘後打開發現進程已被廠商系統靜默殺死。 |
| **Medium** | **錯誤處理** | 未攔截 YouTube 直播流（Live）或 3 小時合輯長片（一拉即爆 RAM 爆碟）、年齡限制／會員片／地區封鎖（無 Cookie 匯入機制）、下載中途 Wi-Fi 斷開切去 5G 偷跑幾百 MB 流動數據（無 Wi-Fi-only 開關）。 | 隨手分享一條長片或斷 Wi-Fi 即釀成災難。 |
| **Medium** | **測試策略** | ① 分離品質靠「LU 主觀盲聽」（[§8.1](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L465)），缺乏客觀 **SDR / SI-SDR** 自動化門檻；② 無 ASS 渲染 frame-diff 視覺回歸測試；③ 無離線測試 fixture（若 CI 真連 YouTube 必因 datacenter IP 被 403 全掛）。 | 每次改碼都要人手聽 5 首歌睇 5 條片，無法自動化回歸。 |
| **Low** | **國際化與檔名規則** | YouTube 歌手/歌名常含 `/`、`:`、`?`、`*`、`|`、Emoji 或韓日混排字元，直接拼 `{Artist}_{Song}_{pitch}_{Range}.mp4` 寫入 Android `MediaStore` / FUSE 會報錯或被系統自動改為 `_`，導致與 PC 版檔名字串不一致。 | 特殊字元歌名存檔失敗或 parity 測試無故 fail。 |

---

## 3. 事實錯誤核對

### 3.1 各 Library 現況錯誤

| 計劃書說法 | 位置 | 事實核對結果 |
|---|---|---|
| `youtubedl-android`「內嵌 **Python 3.14** runtime」 | [§5.1](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L249) | ❌ **錯誤**。`youtubedl-android` `0.18.x`（2025 年底起已由社群維護支援 16KB page size）打包嘅係 **Python 3.12**（舊版為 3.8/3.11），並非 Python 3.14。 |
| 「Demucs 冇成熟 Android port（**整個項目唯一冇現成方案嘅模組**）」 | [§0](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L16), [§14](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L618) | ❌ **失實**。開源界早已有 MIT 授權嘅 **`sevagh/demucs.cpp`**（純 C++17 + Eigen3，完整實作 Demucs v4 `htdemucs` 4-stem 分離，且作者已有 Android NDK `arm64-v8a` 實作 `demucs-android`）。雖然純 CPU 速度偏慢，但絕非「無現成 port」。 |
| ExecuTorch Android AAR（Maven）直接配 **XNNPACK + QNN（Snapdragon NPU）** | [§5.2](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L266) | ⚠️ **半錯／誤導**。Maven Central 上嘅官方 `org.pytorch:executorch-android` AAR **只內置 XNNPACK（CPU）同基礎核心**，**唔包含 Qualcomm QNN backend**。要用 QNN 必須自行申請下載 Qualcomm QNN SDK 並從源碼交叉編譯 ExecuTorch QNN delegate。 |
| `whisper.cpp` 官方 Android JNI 範例 + Kotlin 移植 `stable-ts` `align()` | [§5.4](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L296-L298) | ❌ **錯誤**。① `whisper.cpp` C API 只有自回歸轉錄 + `--dtw`，**無 teacher-forced ground-truth alignment API**；② 官方 `examples/whisper.android` JNI 只暴露極簡文字轉錄，既無 Vulkan GPU 配置，亦無導出 cross-attention 權重矩陣俾 Kotlin 跑 DTW。 |
| `FFmpegKitNext` 為原作者官方延續版、source-only 需自編 | [§2.3](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L103), [§13 S4](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L595) | ✅ **呢點正確**（原版 `arthenica/ffmpeg-kit` 於 2025-01 退役下架，原作者其後推出 `arthenica/ffmpeg-kit-next` 改為 Nix 建置 source-only），但計劃書漏咗佢無法喺原生 Windows 直接編譯。 |

### 3.2 Android API、權限與 Google Play 政策錯誤

1. **`mediaProcessing` Foreground Service 版本寫錯**：[§3.2](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L154) 與 [§5.10](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L350) 兩次寫「`mediaProcessing` foreground service（**Android 14+ 上限 6 小時**）」。
   - **事實**：Android 14（API 34）**根本冇 `mediaProcessing` 呢個 FGS type**！`FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING` 同「24 小時內累計 6 小時背景上限 + `Service.onTimeout()`」係 **Android 15（API 35）** 先引入嘅。`minSdk 29` 跑喺 Android 14 上必須做舊 FGS type 分支兼容。
2. **對 Android 10+ `exec` / W^X 限制理解錯誤，且與自身方案自相矛盾**：[§4.3](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L236) 稱「Android 10+ 唔可以執行二進制，Termux 靠 `targetSdk 28` 繞過」，轉頭喺 [§5.1](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L249) 卻採用 `youtubedl-android`。
   - **事實**：Android 10+ W^X 禁止嘅係執行**可寫入 `app_data_file` 目錄**下嘅檔案；但只要設 `android:extractNativeLibs="true"`，將二進制包成 `lib*.so` 放入 APK `jniLibs/`，安裝後位於唯讀嘅 `nativeLibraryDir`（SELinux `apk_data_file`），**就算 `targetSdk 35/36` 一樣可以合法 `execve` 啟動子進程**——`youtubedl-android` 正係用呢招喺高 `targetSdk` 跑 CPython 同 FFmpeg！
3. **Play Store 可上架結論嚴重錯誤兼前後矛盾**：[§4.1](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L183) 標示方案 B/C「**可上 Play Store：✅ 可以**」，[§12 D1](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L548) 仲問 LU「要唔要上 Play Store（決定能否用 x264/rubberband）」。
   - **事實**：① 只要 App 內置 **YouTube 下載功能（FR-01 / `youtubedl-android`）** + **網絡熱更新 `yt-dlp`（違反 Dynamic Code Loading 政策）**，**100% 會被 Google Play 秒拒甚至封開發者帳號**，換唔換掉 x264/rubberband 都絕無可能上架！② 順帶糾正一個法務常識：**Google Play 政策本身並唔禁止 GPL 開源 App 上架**（Apple App Store 先因為 App Store DRM 條款與 GPL 衝突而禁 GPL）；只要你肯將整個 App 按 GPL 開源，用 x264 上 Play Store 並無違反 Google 政策，真正令你上唔到 Play Store 嘅係 **YouTube 下載**！
4. **完全漏提 2026 Google Play `targetSdk 36` 與 16KB Page Size 硬性要求**：
   - **事實**：自 2026 年 8 月 31 日起 Google Play 新上架 App 必須 `targetSdk >= 36`（Android 16），且 `targetSdk >= 35` 含 native `.so` 嘅 App 必須使用 NDK r28+ 編譯支援 **16KB memory page size**（2027 年 2 月強制封殺不兼容更新；而且喺已開啟 16KB page 嘅 Android 15/16 旗艦真機上，未對齊 16KB 嘅自編 `.so` 直接 `dlopen` 失敗閃退！）。
5. **SAF Tree URI 支援度搞錯**：如 §2 所述，Google Drive Android `DocumentsProvider` 唔支援 SAF Tree URI 選資料夾（[§5.9](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L344) 寫錯）。

### 3.3 授權（LGPL vs GPL / AGPL）錯誤

- **[§10 授權表](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L516-L525) 漏報兩個最強傳染源**：[§5.7](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L330) 推薦嘅 **Essentia 為 AGPL-3.0**（另有付費商業授權）、**TarsosDSP 為 GPL-3.0**。一旦打包分發，傳染力比 GPLv2 嘅 x264/rubberband 更嚴苛。
- **混淆「同進程 JNI 鏈接」與「獨立進程 CLI 執行」**：`FFmpegKitNext` 係喺 App 進程內透過 JNI `dlopen` 鏈接 `.so`，若開啟 GPL 元件（`x264`/`rubberband`）確實直接傳染整個 App；但 `youtubedl-android` 附帶嘅 `ffmpeg` 包亦常為 GPL build（若分發仍需履行 GPL 源碼提供義務）。此外 `librubberband` 並非「用了就只能開源」，官方（Breakfast Quay）提供買斷制商業閉源授權。
- **低估 Android APK 內 LGPLv2.1 合規條件**：即使只用純 LGPL 嘅 FFmpeg + SoundTouch，若閉源分發簽名 APK，按 LGPLv2.1 §6 仍須提供庫源碼及允許用戶替換修改版 LGPL `.so` 後重新打包簽名運行嘅途徑，並非「完全無需理會」。

### 3.4 效能假設錯誤（ARM CPU vs x86 桌面 CPU）

- **無視功耗牆與 SIMD 差距嘅幻想目標**：桌面 i5-10400（65W 持續功耗、主動風扇散熱、256-bit AVX2 + MKL/OpenBLAS、42GB/s 雙通道記憶體、**全程零降頻**）跑 `Demucs 147s + Whisper 124s`；計劃書 [§8.2](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L472-L479) 卻要求手機 SD 8 Gen 3 喺 `Whisper + 對齊` 做到 **≤ 90s**（S3 更寫 **≤ 60s**，比 65W 桌面 CPU 快一倍！），全套 **≤ 8 分鐘**。
- **事實**：手機 ARM NEON 為 **128-bit**，且無風扇手機持續散熱牆僅 **4–6W**。頭 45 秒短跑 Geekbench 單核確實贏 i5-10400，但跑完 3 分鐘滿載 Demucs 後機身過熱，大核頻率腰斬 35%–55%。**若只靠純 ARM CPU（XNNPACK / whisper.cpp CPU）**，SD 8 Gen 3 含熱降頻全套實測通常需 **10–15 分鐘**（SD 778G 需 **20–35 分鐘**）；只有打通 **GPU（Vulkan FP16）** 先有機會壓入 8 分鐘內。
- **明確標註「不確定」事項**：由於 workspace 未附帶申請人嘅 `KTV.py` 源碼，我**不確定**現時 PC 版 Demucs `147s` 係用預設 `shifts=1`（跑 2 次平均）定已改為 `shifts=0`；亦**不確定** PC 版 `stable-whisper` `124s` 係只跑單次 `model.align()` 定係「先 `transcribe()` 再 `align()`」。若 PC 版原本開咗 `shifts=1`，手機改 `shifts=0` 可省一半分離時間（代價係輕微分離音質下降）；若 PC 版已係 `shifts=0`，手機純 CPU 追平 PC 就更加冇可能。

---

## 4. 替代建議（5 條路線橫向對比）

既然包含 YouTube 下載功能**注定 100% 上唔到 Google Play Store**，就唔好再被「為上架 Play Store 而綁手綁腳」嘅假命題誤導，直接按「自用 vs 分發」與「單機 vs 協同」揀工程回報最高嘅路：

| 方案 | 優點 | 缺點 | 預估工作量 | 風險 |
|---|---|---|---:|---|
| **1. 純原生（本計劃原案）**<br>Compose + ExecuTorch Demucs + `whisper.cpp` + Kotlin 自寫對齊 + FFmpegKitNext + Essentia | UI 原生流暢；若全部硬骨頭啃落嚟，包體積較細 | **踩中兩大死穴**（ExecuTorch complex STFT 導出 + `whisper.cpp` 無 teacher-forced 對齊）；維護 4 套 NDK 鏈極痛苦；Essentia 有 AGPL 污染 | **120–165 人日** | 🔴 **極高**（極易喺 P0/P2 卡死或對齊精度崩潰） |
| **2. 容器方案**<br>Termux (F-Droid) + proot/native Python 跑現有 `KTV.py` + 本地 FastAPI 手機版 WebUI（配輕量 Share Intent 殼） | **100% Feature Parity（零算法誤差）**；`demucs`、`stable-whisper`、`librosa`、`rubberband`、`libass` 原碼直跑；一樣支援 YouTube App 分享觸發 | 初次部署要裝 Termux + 跑腳本拉 4–5GB 環境（唔適合派俾小白朋友）；只能跑 ARM CPU（SD 8 Gen 3 約 10–15 分鐘/首，發熱大） | **8–15 人日** | 🟢 **低**（個人自用性價比極高，但不易對外分發） |
| **3. 混合方案（原生 UI + 內嵌 Python 跑 Demucs）**<br>Compose UI + Chaquopy / 內嵌 CPython | Python 業務邏輯（ASS 生成、抓詞、檔案處理）可直接複用 `KTV.py` | **最大陷阱：PyTorch 無官方 Android Bionic libc `arm64-v8a` wheel！** Linux `aarch64` PyTorch wheel 係 glibc 版，無法喺 Chaquopy 或 `youtubedl-android` 內置 Python 直接 `pip install torch`（自編 Bionic `libtorch` 難過登天）；若 Python 改調 `onnxruntime` 則可行但仍跑唔到原版 PyTorch `htdemucs`/`stable-ts` | **90–130 人日**（自編 Torch）<br>**65–85 人日**（Python+ONNX） | 🟠 **中高**（極易開工後先發現 Android Python 裝唔到 `torch`） |
| **4. 端雲 / PC 協同（瘦客戶端）**<br>原生 Android App（分享連結/改詞/波形 `#SILENCE`/試聽微調/本地曲庫）+ Tailscale 連屋企 PC 跑分離與對齊 | **體驗最好、手機零發熱唔食電、不受 8GB RAM 限制、100% PC 最高音質與對齊精度**；幫屋企部 i5-10400 插張二手 RTX 3060，全套由 6.5 分鐘縮至 **~45 秒**，喺街用 5G 一樣照做歌，成品自動推返手機離線唱 | 違反「無需 PC、完全離線製歌」限制（搭飛機或屋企 PC 關機時不能做**新**歌，但已入庫歌曲可完全離線播） | **15–25 人日** | 🟢 **極低**（工程 ROI 最高） |
| **5. 架構師推薦嘅「去 PyTorch 化」純單機原生方案**（詳見下方拆解） | **真正可單機離線落地嘅獨立 APK**；避開 ExecuTorch 同 Whisper 歌聲漏句死穴；無 AGPL 污染；8GB RAM 機型穩定唔 OOM | 仍需中等 NDK/ONNX 整合工作；分離改用 MDX-Net ONNX（2-stem 直出伴奏）或 `demucs.cpp` | **75–95 人日** | 🟡 **中低**（全部採用已有移動端成熟實作嘅算子） |

### 方案 5（「去 PyTorch 化」純單機方案）關鍵修正點：
如果**「單一 APK、完全離線單機、不裝 Termux、不靠 PC」**係死命令，請將本計劃書嘅技術棧替換如下：
1. **人聲分離**：放棄 ExecuTorch `torch.export` `htdemucs`！主選 **`ONNX Runtime Mobile`（開 XNNPACK / Vulkan / QNN）跑 UVR 專用直出伴奏模型（如 `UVR-MDX-NET-Inst_HQ` ONNX）**——注意計劃書 [§5.2](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L271) 以為 MDX 只能 `原聲 − vocals` 有殘留係過時認知，UVR 有專門訓練直出 Instrumental 嘅 ONNX 模型，伴奏乾淨度極高且喺手機快 `htdemucs` 2–3 倍；若堅持要 `htdemucs` 4-stem，直接用 NDK 編譯現成 MIT 授權嘅 **`sevagh/demucs.cpp`**。
2. **強制對齊（最核心改動）**：放棄「`whisper.cpp` 自由轉錄 + Kotlin 文字 DP」！喺**已知正確歌詞**嘅前提下，唔應該用生成式 Seq2Seq Whisper 去猜歌詞，而應該改用 **CTC Forced Alignment 專用聲學模型**（例如 Meta **`MMS_FA` 300M 多語種 forced aligner** 或 **`sherpa-onnx` / ONNX `wav2vec2` CTC Viterbi alignment**）。CTC Viterbi 直接對已知歌詞字元/音素算每幀 emission 概率矩陣：**數學上嚴格保序、100% 行數守恆（重複唱 10 次 `어떡해` 都唔會塌陷）、零幻覺、字級時間戳精準至 ~20ms**，而且模型只有 ~300MB、推理比 `whisper-turbo` 快 3–5 倍！
3. **音域分析**：踢走 AGPL 嘅 Essentia 同 GPL 嘅 TarsosDSP，直接用 ~500 行 Kotlin/C++（配 MIT `KissFFT`/`PocketFFT`）1:1 移植 `analyze_song.py` 嘅 pYIN + Krumhansl chroma，保證與 PC 數學一致且零授權污染。
4. **進程隔離防 OOM + 預檢微調 UX**：所有重型 Native 任務跑喺獨立 `android:process=":worker"` 子進程，每完成一個大階段（分離完落 WAV → 對齊完落 JSON → 燒錄完落 MP4）就重啟/退出 worker 進程強制 OS 回收 100% Native Heap；並喺 `VERIFY` 畫面加 **`ExoPlayer` 伴奏+字幕即時同步預覽 + `±0.1s` / Tap-to-sync 微調掣**，用 3 日 UI 工時兜底最後 5% 弱唱對齊誤差。

### 最後一句推薦

**如果呢個 App 只係你自己（或兩三個熟人）用，揀「方案 4（Tailscale 連屋企 PC 跑現成 Python + 3 週寫個原生 Android 點歌/改詞/曲庫 App）」；如果一定要做到「不靠 PC 純手機單機 APK 分發」，請立即砍掉 ExecuTorch `htdemucs` 同 `whisper.cpp` 自由轉錄對齊，改按「方案 5（MDX-Net ONNX / `demucs.cpp` + CTC Forced Alignment + 獨立子進程回收 RAM）」重寫 Phase 0 Spike。**
