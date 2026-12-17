### 1. 你同意呢個方向嗎？

**部分同意（架構方向 85% 同意，但 `sherpa-onnx` 對齊選型、「一鍵自動化」流程閉環、以及雙 flavor 隔離做法有 3 個會出事嘅位必須即改）。**

**同意嘅理由：**
- **砍斷「內建下載 ⟂ Google Play」死結**非常果斷，係唯一能合法過審嘅路。
- **「速度唔係問題」直接釋放咗最大工程包袱**：唔使再搞 NPU/QNN/Vulkan 算子調優，純 ARM CPU 跑 15–25 分鐘一首都可接受，令 `demucs.cpp` 同純 CPU 推理瞬間由「唔夠快」變成「完全可用」。
- **獨立 `:worker` 子進程 + `filesDir` + 16KB page size + 全 LGPL/MIT/Apache 授權鏈**，已經補齊咗原 [PLAN.md](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md) 最致命嘅 OOM 與授權污染漏洞。

**不同意／質疑嘅位：**
1. 你揀嘅 `sherpa-onnx` 官方 `SherpaOnnxForcedAlignment` **跑唔到韓文歌，對唱歌亦好差**（詳見第 2、4 點）。
2. 改用 SAF 揀本地片之後，原計劃書嘅「自動抓歌詞 + 手動標 `#SILENCE` + 兩階段確認」同申請人想要嘅**「一鍵自動化」**互相打架，流程未閉環。
3. 雙 flavor 寫「`play` 隱藏下載功能」字眼極危險——**「隱藏」喺 Google Play 必死，必須係「物理剝離」**。

---

### 2. 仲有冇致命遺漏或爛尾風險？

有 **5 個** 唔處理好仍然會令項目爛尾或被 Google Play 拒審／封號嘅風險：

| # | 致命遺漏／風險 | 具體死因 | 解法 |
|---|---|---|---|
| **1** | **`sherpa-onnx` `SherpaOnnxForcedAlignment` 模型唔支援韓文兼怕歌聲** | `k2-fsa/sherpa-onnx` 嘅 `fa-models` / `apk-fa` 底層係 **Kaldi GMM-HMM (`final.alimdl`) MFA 朗讀語音模型 + 靜態發音詞典 (`lexicon.txt`)**，官方預訓練模型**只有英文同普通話拼音，完全冇韓文**（你 [PLAN.md §8.1](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L453-L454) 頭兩首基準歌 BOL4、IU 都係韓文！），而且 K-pop 韓英／中英夾雜一遇詞典無嘅字就 OOV 報錯，朗讀 GMM 模型遇上歌唱長母音與顫音亦極易崩潰。 | 換走 Kaldi MFA 模組，改用 ONNX Runtime 跑真正支援中/韓/英歌聲嘅神經網絡對齊模型（見第 4 點）。 |
| **2** | **「一鍵自動化」失去 `#SILENCE` 後，前奏／間奏／哼唱必拉崩字幕** | 原流程靠人手寫 `#SILENCE` 切開前奏同 BOL4 嘅 humming 段（[PLAN.md §1.2 F4](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md#L44)）。改為「一鍵全自動」後無人手切 block，任何強制對齊（Viterbi）面對 30 秒間奏或背景和聲 `ooh~ aah~`，都會將前後一粒字硬拉長 20–30 秒走色。同時本地 SAF 影片檔名通常係 `VID_20261214.mp4`，無歌名 metadata 去自動搜詞，直連網易雲私有 API 亦會喺 Google 海外審核員 IP 被封鎖兼踩版權紅線。 | ① 「一鍵」輸入定義為**「揀片 + 貼歌詞（或選配開源 LRCLIB 搜詞）→ 一鍵出片」**；② 分離出 `vocals.wav` 後，**必須加一層 `Silero VAD`（MIT，2MB ONNX）自動切走 >2.5s 無人聲間奏**，再逐段餵入對齊器。 |
| **3** | **雙 flavor「隱藏」變封號（Static Scanner + 引流禁令）** | 若 `play` flavor 只用 `BuildConfig` 隱藏下載 UI，但 APK/AAB 內仍殘留 `youtubedl-android` class、字串或 `.so`，Google Play 靜態掃描會直接判為 Malicious Downloader **封開發者帳號**。另外，`play` 版 App 內、商店頁、甚至私隱政策／官網連結頁**絕對唔可以提或連去 `full` 側載版 APK**（違反 Circumvention 規避政策）。 | Gradle 必須用 `fullImplementation(...)` + `src/full/` 物理隔離（確保 `playRelease.aab` 零相關 byte），兩個 flavor 用**不同 `applicationId`**，且對外完全唔好由 Play 引流去 Full 版。 |
| **4** | **長跑 25 分鐘下，`:worker` 子進程被凍墓或殺死** | 「速度唔係問題」代表單首可能跑 15–30 分鐘，用戶一定會熄屏。如果只有主進程開 `ForegroundService`，而 `:worker` 只係普通子進程，`:worker` 嘅 `oom_score_adj` 仍係背景級（700+），熄屏幾分鐘就會被 Android Cached App Freezer 凍結或被 `lmkd` 優先殺死；另外背景跑 `MediaCodec` 硬編時若前台開相機/睇片，硬件 codec 可能被系統搶佔拋 `CodecException`。 | 主進程 FGS `bindService` 去 `:worker` 時必須加 **`Context.BIND_IMPORTANT`**（或由當前 `:worker` 自己 `startForeground` 接棒通知）；`MediaCodec` 失敗時 fallback Android 內置軟編 `c2.android.avc.encoder`。 |
| **5** | **模型體積撞 Google Play 200MB 上限 + 審核素材侵權** | `htdemucs`（~165MB）+ 對齊模型 + NotoSansCJK 字型（~25MB）+ Native `.so` 超過 Play Store Base AAB **200MB** 上限；且商店截圖或審核測試一旦出現 IU / 林志炫等有版權 MV 或歌詞即拒審。 | ① 用 **Google Play Asset Delivery (`install-time` pack，免費託管高達 1GB 模型隨安裝下發)**，唔使自建 CDN；② 內置一首 CC0 / 自錄無版權 Demo 短片+歌詞供 Play 審核員一鍵驗收。 |

---

### 3. 人日估算修正

**要修正（大幅下調）。** 上次估 `118–165 人日`，係因為原計劃要硬啃 ExecuTorch `htdemucs` 導出 + QNN NPU、手改 `whisper.cpp` 追 `≤ 8 分鐘` 效能目標。喺**「速度唔係問題（純 CPU 可接受）＋ 換成現成 C++/ONNX 組件」**新前提下，你估嘅 **`78–100 人日` 已經相當接近現實**，我修正後嘅合理數字係 **`85–110 人日`**：

| 階段 | 你估 | 我修正 | 差異原因 |
|---|---:|---:|---|
| P0 技術驗證 | 10–15 | **10–14** | 重點驗：① `demucs.cpp` 長歌減 RAM 改造、② 韓/中/英歌聲 ONNX 對齊 + VAD 間奏切段、③ `FFmpegKitNext` `libass` + `h264_mediacodec` 顯式 bitrate 畫質。 |
| P1 骨架 + 多進程 FGS | 12 | **12–15** | 加咗跨進程 `:worker` `BIND_IMPORTANT` IPC 守護、崩潰斷點續跑與 OEM 省電白名單引導。 |
| P2 分離 + 變 Key | 12–18 | **10–14** | `demucs.cpp` 現成 C++17 比想像快搞掂，主要工夫係改 streaming 寫碟降峰值 RAM（見第 4 點）。 |
| P3 對齊 + VAD + 字幕 | 15–20 | **18–25** | **呢度你略低估**：換走唔支援韓文嘅 Kaldi MFA 後，要處理中/韓/英 tokenization + 自動 VAD 切間奏防拉字 + 簡易播放微調兜底。 |
| P4 燒錄渲染 | 12 | **12–15** | 需處理 `h264_mediacodec` 無 CRF 下動態計 bitrate、`NV12` 格式對齊及背景硬件資源被搶時嘅軟編 fallback。 |
| P5 分析 + Library + 雙 flavor | 12–15 | **13–15** | ~500 行 pYIN/Krumhansl + Room + 物理隔離 `full` flavor（`youtubedl-android`）。 |
| P6 Google Play 上架合規 | 5–8 | **10–12** | **5–8 日唔夠**：要搞 Play Asset Delivery (`install-time` 大模型分包)、Data Safety、CC0 Demo 審核包，以及至少 1–2 輪 Play Console 審核往復。 |
| **合計** | **78–100** | **85–110** | 單人全職約 **4–5 個月**（有 AI agent 輔助寫 UI/IPC boilerplate 可壓至 **12–15 週**）。 |

---

### 4. 我會改邊幾個技術選型？

我會改動你清單入面 **3 個組件**，全部令風險更低、音質更好、而且無授權手尾：

| 原修訂選型 | 建議改成 | 為咩要改（具體工程理由） |
|---|---|---|
| **歌詞對齊**：`sherpa-onnx` `SherpaOnnxForcedAlignment`（Kaldi MFA） | **`ONNX Runtime Mobile` + `Qwen3-ForcedAligner-0.6B`（INT8 ONNX，Apache-2.0）+ `Silero VAD`（MIT）**<br>*(輕量備選：`HubertFA` Singing Aligner 或多語種 `wav2vec2` CTC ONNX + 150 行 Viterbi)* | 1. 如前述，`sherpa-onnx` 內置 `fa-models` 係朗讀 GMM-HMM 且**無韓文模型**。<br>2. `Qwen3-ForcedAligner-0.6B` 係 **Apache-2.0** 商用合規非自回歸對齊專用模型，原生支援**中、粵、韓、日、英** 11 語種，且訓練涵蓋**歌聲與 BGM 干擾**；既然速度唔係問題，CPU 跑幾十秒完全可接受。（⚠️ 注意避開 Meta `MMS_FA`，其權重為 `CC-BY-NC 4.0` 非商用授權，Play Store 日後若加內購／廣告即違規）。<br>3. 前置 `Silero VAD` 自動切開無人聲間奏，取代人手 `#SILENCE`。 |
| **變 Key**：`SoundTouch`（LGPL v2.1） | **`Signalsmith Stretch`（MIT，C++11 header-only）** | 1. **音質差距極大**：`SoundTouch` 用時域 WSOLA，只適合人聲語速調整；拿去升降**整首立體聲伴奏（鼓 + 和弦 + Bass）**超過 ±2 半音會有明顯顫音、鼓點雙重殘影同相位發虛，同 PC 版 `rubberband` 差幾條街。`Signalsmith Stretch` 係現代頻域多向相位演算法，伴奏變 Key 音質直逼 `rubberband`。<br>2. **授權更乾淨**：純 **MIT** 單頭檔直接編入 C++ worker，連 LGPL 喺閉源簽名 APK 內嘅動態替換合規麻煩都徹底歸零。 |
| **人聲分離**：原版 `sevagh/demucs.cpp` 直跑 | **`demucs.cpp`（小改外層 I/O 為 2-stem 累加／逐 segment 落碟）** | 原版 `demucs.cpp` CLI 會一次過喺 RAM 開齊輸入 `2×N` 同 4 軌輸出 `4×2×N` 嘅 `Eigen::MatrixXf`（6 分鐘長歌光係波形矩陣已佔 ~635MB，加埋 7.8s 推理激活峰值約 1.4–1.6GB）。只需改幾十行 C++，每個 7.8s segment 跑完只保留 `vocals` 同 `other+drums+bass`（或直接 overlap-add flush 落 WAV），峰值 RAM 即刻壓到 **< 700MB**，低階機長跑 30 分鐘都絕對唔會 OOM。 |

---

### 5. 總體評分與最大單一風險

- **修訂方向評分：4 / 5（高機率成功）** *(注：前提係換走唔支援韓文嘅 `sherpa-onnx` MFA 模型並做足雙 flavor 物理隔離；若唔換模型只有 **2.5 / 5**)*。對比原版 [PLAN.md](file:///C:/Users/user/AppData/Local/Temp/ktv_plan_review/PLAN.md)（我只會俾 **1.5 / 5**），呢次修訂已經由「學術幻想」變成「可交付嘅工程方案」。
- **最大嘅單一風險**：**「無人工 `#SILENCE` 介入下，韓／中／英歌聲嘅一鍵全自動對齊精度」**。人聲分離、變 Key、燒字幕同上 Play Store 全部已經係確定性工程問題；唯一會影響產品成敗嘅，係遇到長間奏哼唱、和聲殘留或弱唱拖音時，自動 VAD + Forced Aligner 會唔會拉歪字幕。**強烈建議 P0 第一件事就係拿嗰 5 首基準歌（唔寫 `#SILENCE`）實測 `Silero VAD + 新對齊模型`，並喺 App 保留一個極簡「試聽 + 全曲/單句 ±0.2s 微調」按鈕做安全網。**
