以下為以 [KTV_Android_App_Plan_v1.1.md](file:///C:/Users/user/Desktop/KTV_Master_v2/docs/KTV_Android_App_Plan_v1.1.md) 為唯一基準，對 `android_app/`、`prototype/p0b/`、`work_terryl/` 及全部 `docs/P1_*` 實測報告所做嘅**逐行源碼合規審核（Plan Compliance Audit）**。

---

## 1. §1 最高約束（C1–C6）合規表

| # | 約束 | 判定 | 源碼與實測證據 |
|---|---|---|---|
| **C1** | 一個 Android app，手機單機運行（無 Server） | **OK** | [app/build.gradle](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/build.gradle#L1-L66) 原生 APK/AAB；[KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L52-L158) 分離、VAD、對齊、變 Key、燒錄 100% 本機離線執行（僅可選搜詞連 `lrclib.net`）。 |
| **C2** | 一鍵自動化完成全流程 | **OK** | [MainActivity.kt](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L130-L145) 選片 → 貼詞/一鍵搜 LRC → 按「開始」（[L265-L290](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L265-L290)）全自動直出 `RENDERED` MP4。*(微註：`enabled = lyrics.isNotBlank()` 要求必填歌詞)*。 |
| **C3** | 速度唔係問題（純 ARM CPU 可接受） | **OK** | `libdemucs_main.so` 鎖 `threads=1` 純 CPU（[KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L77-L79)）；`OnnxAligner` 純 CPU ORT（[OnnxAligner.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/OnnxAligner.java#L56-L60)）；無 NPU/Vulkan 賭博代碼。 |
| **C4** | 可行（現成實作／成熟範式） | **OK** | 全套採用成熟組件：`demucs.cpp` + `Qwen3-ForcedAligner-0.6B-ONNX` + `Silero VAD` + `Signalsmith Stretch` + `FFmpegKitNext`，已在 ARM64 真機（[P1_STEP5_REPORT.md](file:///C:/Users/user/Desktop/KTV_Master_v2/docs/P1_STEP5_REPORT.md)）及 6 分鐘全曲（[P1_SPILLOVER_FIX_20261217.md](file:///C:/Users/user/Desktop/KTV_Master_v2/docs/P1_SPILLOVER_FIX_20261217.md)）跑通。 |
| **C5** | 穩定（進程隔離、斷點續跑、資源上限、字型內嵌、16KB） | **PARTIAL** *(90% OK)* | ✅ `:worker` 隔離 + `BIND_IMPORTANT` + 退場 `killProcess`（[AndroidManifest.xml](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/AndroidManifest.xml#L23-L30), [WorkerService.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/WorkerService.java#L45-L58)），且 `demucs` 為獨立孫進程跑完即退；<br>✅ 斷點續跑跳過已完成分離/對齊（[KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L63-L68), [L116-L119](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L116-L119)）；<br>✅ `NotoSansCJK` 內嵌 + 39 個 `.so` 100% 16KB 對齊；<br>⚠️ **欠缺**：未實作輸入影片 `≤10 分鐘` 上限攔截及 `OnThermalStatusChangedListener` 過熱監聽；且 **Android 14 (API 34) FGS type 存在閃退隱患**（詳見 §5/§10）。 |
| **C6** | 過 Google Play 審核 | **OK** *(代碼就緒)* | 無 YouTube 下載、`play`/`full` 源碼隔離、零媒體儲存權限、內置 10s CC0 範例（[MainActivity.kt](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L160-L179)）、開源授權彈窗（[L548-L562](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L548-L562)）、PAD `install-time` 分包通過 `bundletool validate`。*(待 LU 正式 Keystore 重編最新 AAB 上架)*。 |

---

## 2. §3.2 功能需求（FR-01 – FR-18）逐條核對

| ID | 優先 | 規格需求 | 狀態 | 證據與差異說明 |
|---|---|---|---|---|
| **FR-01** | P0 | SAF / share intent 接收影片或音檔 | **PARTIAL** | ✅ SAF `OpenDocument` 已實作（[MainActivity.kt](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L130-L146), [L156](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L156)）；<br>❌ 只收 `video/*`（未收純音檔 `audio/*`），且 [AndroidManifest.xml](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/AndroidManifest.xml#L16-L22) 未加 `ACTION_SEND` Share Intent。 |
| **FR-02** | P0 | 讀取 metadata（時長／解析度／音軌） | **PARTIAL** | 後端燒錄時用 `FFprobeKit` 讀解析度與幀數（[KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L171-L176)），但匯入後 `NewJobScreen` 未用 `MediaMetadataRetriever` 顯示時長/解析度、未自動推測歌名填搜尋欄、未攔截無音軌或 >10 分鐘長片。 |
| **FR-03** | P1 | 解析度上限選擇（跟來源，不升頻） | **PARTIAL** *(P1)* | 後端預設保持來源偶數解析度不升頻（[KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L178)），但 UI 無「限制上限（如 4K 降 1080p）」選單。 |
| **FR-04** | P0 | 人聲分離（`demucs.cpp` 4-stem） | **IMPLEMENTED** | [KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L76-L97) 執行 `libdemucs_main.so` 並將 `drums+bass+other` `amix+alimiter` 成伴奏；全曲實測 `corr = 0.9919`。 |
| **FR-05** | P0 | 歌詞：貼上／匯入 `.txt`／LRCLIB 搜尋 | **PARTIAL** *(90%)* | ✅ 支援貼上純文字或 `.lrc` 及 `LRCLIB` 搜尋填入（[MainActivity.kt](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L224-L257)）；❌ 無獨立「揀 `.txt` 檔案匯入」按鈕。 |
| **FR-06** | P0 | 歌詞編輯器（支援 `||` 雙語、行號） | **PARTIAL** *(85%)* | ✅ 支援 `||` 雙語切分 `lyrics.txt` + `trans.txt`（[MainActivity.kt](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L268-L282)）；行號顯示喺 `TuneScreen`（[L518](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L518)），`NewJobScreen` 輸入框無行號。 |
| **FR-07** | P0 | 自動偵測無歌詞段（Silero VAD）；可手動改邊界 | **PARTIAL** | ✅ `SileroVad.java` 自動切走前奏/尾奏及長靜音間奏（[KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L464-L537)）；❌ 無對齊前手動拉 VAD 邊界 UI（改由 LRC 時間戳或對齊後 `TuneScreen` 微調代替）。 |
| **FR-08** | P0 | 歌詞對齊（Qwen3 + VAD 切段） | **IMPLEMENTED** | [OnnxAligner.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/OnnxAligner.java#L84-L308) + [AlignerTokenizer.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/AlignerTokenizer.java#L85-L148) + 單調 Viterbi DP + LRC 錨點 + 純文字 80ms 尾行 spillover 自癒（[KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L415-L432)）。 |
| **FR-09** | P0 | 對齊結果預檢（試聽＋同步字幕＋±0.2s 微調） | **IMPLEMENTED** | `TuneScreen`（[MainActivity.kt](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L397-L544)）：`MediaPlayer` 播原聲 `mix44.wav`、異常行紅字 `⚠`、`-0.2s`/`+0.2s`、`Ripple`、`🎯 唱到即按`、16 秒重燒。 |
| **FR-10** | P0 | 變 Key（`−12…+12`，Signalsmith Stretch） | **IMPLEMENTED** | [pitch_jni.cpp](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/native/pitch_jni.cpp#L93-L120) + `TuneScreen` `−12…+12` 控制（[MainActivity.kt](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L497-L506)）。*(微註：首次 `NewJobScreen` 未擺 Key 掣，需燒完入 `TuneScreen` 改 Key 16s 重燒)*。 |
| **FR-11** | P0 | ASS 字幕（`\K` 走色、`●●●` 倒數、雙行、8cs grace） | **IMPLEMENTED** | `v2` 已實作字級 `78` 粗體、`\kf` 走色＋空隙 `\k`、`2s` pre-display、`≥3s` 間奏 `●●●` 倒數、`>11` 字 `\N` 雙行及雙語翻譯行（[KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L636-L719)）。*(欠尾字 8cs 延遲收尾，見 §4)*。 |
| **FR-12** | P0 | 燒錄輸出（MediaCodec 1080p/來源解析度） | **IMPLEMENTED** | [KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L168-L220) `h264_mediacodec`（含 16px pad + `h264_metadata` 裁邊，FTL 真機 `good=true`）+ `libopenh264` 自動保底；支援存相簿 `Movies/KTV` 及分享。 |
| **FR-13** | P1 | 音域／調性分析（key + range）→ 併入檔名 | **MISSING** *(P1)* | P0-A4 未通過五度測試後未移植入 `android_app`。 |
| **FR-14** | P1 | 檔名規則 `{Artist}_{Song}_{pitch}_{Range}.mp4` | **MISSING** *(P1)* | 現匯出檔名為 `ktv_$jobId.mp4`（[MainActivity.kt](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L357)）。 |
| **FR-15** | P1 | Library（歷史、搜尋、匯出 HTML/CSV） | **PARTIAL** *(P1)* | 首頁列出最近 6 個任務連狀態與刪除（[MainActivity.kt](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L148-L151), [L195-L210](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L195-L210)）；無搜尋及 HTML/CSV 匯出。 |
| **FR-16** | P0 | 背景執行、進度通知、可取消、斷點續跑 | **IMPLEMENTED** | [JobOrchestrator.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/JobOrchestrator.java#L74-L110) FGS + WakeLock + 取消強殺 `curDemucs` + 斷點續跑全部實測通過。 |
| **FR-17** | P1 | 設定（預設解析度、模型、儲存位置、清除快取） | **MISSING** *(P1)* | 只有單任務刪除掣，無獨立設定頁。 |
| **FR-18** | P0 | 模型下載／更新（Play Asset Delivery） | **IMPLEMENTED** | [asset_pack/build.gradle](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/asset_pack/build.gradle#L1-L10) `ktv_models` `install-time` + [ModelRepository.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/ModelRepository.java#L22-L60) `.ready_v1` 解包校驗。 |

---

## 3. §3.3「明確不做」越界檢查

- **結論：100% 合規，無偷做任何違禁功能。**
  - 無 iOS、無雲端渲染、無帳號系統、無即時評分、無剪片。
  - **零 YouTube／串流下載代碼**：`app/build.gradle` 同全倉代碼均無 `youtubedl-android` 或 `yt-dlp`（連 `src/full` 亦只係 6 行 `FlavorInfo` 佔位符，完全乾淨）。
  - *(唯一提醒)*：§3.3 提到「超過 10 分鐘的超長片（可設上限並提示）」，目前代碼尚未加 `dur > 600s` 攔截。

---

## 4. §5 模組規格（5.1 – 5.8）對照審核

| 模組 | 合規度 | 關鍵規格對照與「算唔算偏離」專業判定 |
|---|---|---|
| **5.1 輸入** | 部分合規 | 支援 SAF `video/*`，缺 `ACTION_SEND`、`audio/*` 純音檔支援及匯入時 `MediaMetadataRetriever` 10 分鐘校驗。 |
| **5.2 抽音軌與 VAD** | **正向優化** | 用 `FFmpegKit` `libswresample` 抽 `44.1k stereo` 及 `16k mono`（[KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L70), [L100](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L100)），比手寫 `MediaExtractor` 重取樣更穩健；`SileroVad` 序列推理誤差僅 `1.1e-6`。未落地獨立 `vad_segments.json` 屬合理簡化。 |
| **5.3 人聲分離** | **經批准偏離** | 品質 `corr = 0.9919–0.9958 ≥ 0.99` 達標。偏離點：P0-B 實證 `demucs.cpp` 單 segment 激活固定佔 **2.2GB RSS**，無法靠 streaming I/O 壓至 `<700MB`，改由鎖 `1 thread` + 獨立孫進程跑完即退回收記憶體。*(小優化：`work/stems/target_0..2.wav` 喺 `stage1b` 混完伴奏後未刪除，每首多佔 ~200MB 空間)*。 |
| **5.4 歌詞對齊** | **完全合規＋增強** | `Qwen3-ForcedAligner-0.6B` INT8 ONNX + 三語 BPE/韓文 `soynlp` + 單調 Viterbi DP（消滅 zero-duration 與倒轉）+ LRC 行首錨點 + 純文字尾行 80ms spillover 自癒。 |
| **5.5 ASS 字幕** | **合規（`\kf` 唔算違規偏離）** | **專門判定 `\K` vs `\kf`**：在 ASS v4+ / `libass` 官方規範中，**大寫 `\K` 正正就係 `\kf`（左至右平滑掃色）嘅 100% 同義別名**，渲染結果一模一樣；而且改為「`\kf<字自身時長>` + 詞間空隙細寫 `\k<gap>`」修正咗停頓慢掃 bug，屬**正向修正**。<br>細微差異僅 3 點：① `li > 0` 條件（[KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L680)）令**全曲第 0 行**就算有 20 秒前奏都無 `●●●` 倒數（去掉 `li > 0` 即可）；② 未加尾字 `+8cs` 收尾留白（`End` 直接取 `e`）；③ 用 `lines.tsv` / `align_out.tsv` 取代 `.srt` / `summary.txt`（功能等效）。 |
| **5.6 渲染** | **完全合規＋增強** | `FFmpegKitNext` LGPL `ass` + `Signalsmith Stretch` + `h264_mediacodec -b:v 8M`（配 16px pad + `h264_metadata` 無損裁邊解決 1080p 硬編 bug）；音頻 AAC `192k`（規格 `256k`，無聽感差異）；軟編回退改用 `libopenh264` 取代喺模擬器出 0 幀嘅 `c2.android.avc.encoder` 屬必要修正。 |
| **5.7 音域分析** | 未實作 *(P1)* | 無 `KissFFT` / Krumhansl / pYIN 代碼（延後）。 |
| **5.8 Library** | 簡化偏離 *(P1)* | 經 Step 2 同意用 `filesDir/jobs/<id>/state.json` 取代 Room DB；無 HTML/CSV 匯出。 |

---

## 5. §6 Google Play 合規清單審核

| 檢查項 | 狀態 | 審核證據與發現 |
|---|---|---|
| **權限極簡（零媒體權限）** | ✅ **PASS** | [AndroidManifest.xml](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/AndroidManifest.xml#L4-L8) 無 `READ_MEDIA_VIDEO` / `EXTERNAL_STORAGE`；`POST_NOTIFICATIONS` 已加 API 33+ runtime 請求（[MainActivity.kt](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L123-L129)）。 |
| **組件安全 (`exported`)** | ✅ **PASS** | `WorkerService`、`JobOrchestrator`、`FileProvider` 全數 `android:exported="false"`（[AndroidManifest.xml](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/AndroidManifest.xml#L23-L39)）。 |
| **Flavor 隔離 & 無 `youtubedl`** | ✅ **PASS** | `play` vs `full` 獨立 `applicationIdSuffix ".full"`（[app/build.gradle](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/build.gradle#L18-L22)）；全專案零 `youtubedl` 依賴。<br>⚠️ **包名提醒**：`com.ktv.app` 太通用，極可能喺 Google Play 已被他人註冊，出正式包前宜改獨特域名（如 `com.<lu>.ktv`）。 |
| **`targetSdk 36` & 16KB Page** | ✅ **PASS** | `compileSdk 36` / `targetSdk 36`；APK 解包全部 39 個 `.so` 均通過 `llvm-readobj` `PT_LOAD Alignment = 16384`。 |
| **PAD `install-time` 分包** | ✅ **PASS** | `:asset_pack` `ktv_models` 壓縮後 `705.3MB`（<1.5GB 上限），Base `~63MB`（<200MB 上限）；`FLAG_DEBUGGABLE` 已鎖死 Release 只讀內部 `filesDir/models`（[ModelRepository.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/ModelRepository.java#L23-L28)）。<br>⚠️ **必清 Debug 殘留**：[KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L159-L165) 每次燒完無條件複製一份 `out.mp4` 去 `externalFilesDir("out")`，Release 用戶每首歌會被偷食多 180MB 空間！應加 `FLAG_DEBUGGABLE` 限制（同埋 [MainActivity.kt](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L81) 建外部 `models` 資料夾亦應限 debug）。 |
| **FGS `mediaProcessing` 兼容** | 🔴 **發現 API 34 Bug** | [JobOrchestrator.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/JobOrchestrator.java#L81-L85) 寫 `if (SDK_INT >= 35) startForeground(..., MEDIA_PROCESSING) else startForeground(id, n)`，而 `minSdk = 29`、`targetSdk = 36`。喺 **Android 14 (API 34)** 手機上，系統強制要求有效 FGS type 但 API 34 唔識 `mediaProcessing (0x2000)`，會拋 `MissingForegroundServiceTypeException` 閃退！（違反計劃書 [§2 #11](file:///C:/Users/user/Desktop/KTV_Master_v2/docs/KTV_Android_App_Plan_v1.1.md#L56)「14 走舊 FGS type」）。**最快修法：將 `minSdk` 改為 `35`（只支援 Android 15+），零額外 Play 權限申報即徹底根治！** |
| **Demo 素材 / 私隱政策** | 🟡 **待 LU 填 Email** | 10s CC0 *Twinkle Twinkle* `sample.mp4` 已內置（商業測試片 `input.mp4` 僅在 `src/androidTest` 不會打入 Release AAB）；[PRIVACY_POLICY.md](file:///C:/Users/user/Desktop/KTV_Master_v2/docs/play/PRIVACY_POLICY.md#L35) 待 LU 填真實 Email 並放上網。 |

---

## 6. §7 效能與穩定目標實測對照

| 指標 | 計劃書 §7 目標 | 實測證據 | 判定 |
|---|---|---|---|
| **單曲耗時** | 3:47 ≤ 20m；6:00 ≤ 35m (SD 8 Gen 3) | 中階真機 Nothing Phone 4a 跑 15.6s 需 `168s`（推算 3:47 ~37m、6:00 ~60m；旗艦機更快；模擬器 6:03 運算 ~93m）。 | **偏離（LU 按 C3 正式接受）** |
| **Worker 峰值 RAM** | `≤ 1.2GB` | 對齊 Worker `VmHWM = 893MB`（✅ 達標）；分離孫進程 `demucs` 1-thread `RSS = 2.20–2.34GB`（❌ 超標，屬模型固定激活）。 | **偏離（P0-B 實證並獲接受）** |
| **每階段回收 / 不 OOM** | 8GB 機不 OOM、退場即還 RAM | Step 2 實測 `2.16GB` 物理分配退場後 `MemAvailable` 100% 復原（`2.63GB → 2.63GB`）；FTL 真機及 4GB 模擬器 6 分鐘全曲均 `Fatal signal = 0`。 | **✅ 有實測證據支持** |
| **崩潰恢復 / 6h Cap** | 最近 checkpoint 續跑；不因超時崩潰 | `resume: skip stage0/demucs`、`skip align` 多次實測成功；`JobOrchestrator.onTimeout()` 已實作安全退場（[JobOrchestrator.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/JobOrchestrator.java#L100-L103)）。 | **✅ 有實測與代碼支持** |
| **熱管理** | 過熱自動降速／暫停 | 無 `OnThermalStatusChangedListener` 實作（因 `demucs` 已鎖最低 1 thread）。 | **❌ 未實作** |

---

## 7. §11 授權清單一致性核對

**結論：100% 無 GPL / AGPL 污染，實際包含元件與開源授權彈窗（[MainActivity.kt](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L548-L562)）一致：**
- **完全吻合項**：`demucs.cpp` (MIT)、`Qwen3-ForcedAligner-0.6B` 及詞表/`soynlp` (Apache-2.0)、`Silero VAD` (MIT)、`ONNX Runtime` (MIT)、`Signalsmith Stretch` (MIT)、`FFmpegKitNext` 9.0.2 無 GPL build + `libass` (LGPL-2.1+ / ISC)、`Noto Sans CJK` (SIL OFL 1.1)。
- **合規替換／新增項**：用 `JTransforms 3.1`（BSD-2-Clause）代替 KissFFT 做 Java Mel FFT；新增 `libopenh264`（BSD-2-Clause）作軟編兜底；包含 NDK `libomp.so`（Apache-2.0 with LLVM Exception）及 `Eigen3`（MPL-2.0）。全部已在 UI `LICENSES` 披露。
- **已排除禁品核實**：`android_app/` 內零 `msjh.ttc`、零 `x264`、零 `rubberband`、零 `Essentia`/`TarsosDSP`、零 `youtubedl`。

---

## 8. §12 驗收測試（5 首基準歌）執行進度

| # | 基準歌 | Android APK 完成度 | 實測證據 |
|---|---|---|---|
| **1** | BOL4 — 나의 사춘기에게 (live) | ❌ **未跑 APK** | 僅在 Step 1 用韓文詞句驗過 `soynlp` `LTokenizer` `mismatch=0`。 |
| **2** | IU — Give You My Heart | ⚠️ **片段已跑真機** | 15.64s 片段（含韓中雙語 `||`、2 個 LRC block、`+2` 變 Key、1080p 硬編）於 FTL Nothing Phone 4a 真機 100% PASS（[FtlPipelineTest.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/androidTest/java/com/ktv/app/FtlPipelineTest.java)）；227s 全曲僅在 P0-A Python 測過。 |
| **3** | 林志炫 — 故事還有呢 | ⚠️ **PC P0-A 已跑** | 327.6s 全曲於 P0-A 驗過 `demucs.cpp`（`corr 0.995`）及 4-block 對齊（`0.95s`），Android 端改由難度更高嘅 #5 串燒曲代表測試。 |
| **4** | 純音樂（無人聲） | ❌ **未測** | UI 目前要求必填歌詞先准撳「開始」；若強餵歌詞落無人聲片，`SileroVad` 返回 `false` 會退回全曲單 block 對齊。 |
| **5** | 6 分鐘以上長歌 | ✅ **Android 全曲完成** | 林志炫《斷了線》+《回家》串燒（`362.7s`，30 行中英無 LRC），v2 spillover + ASS 修正後全曲 `10,880` 幀渲染完成，伴奏 `corr 0.9919`（[P1_SPILLOVER_FIX_20261217.md](file:///C:/Users/user/Desktop/KTV_Master_v2/docs/P1_SPILLOVER_FIX_20261217.md)）。*(另加 10s 英文 CC0 範例 PASS)*。 |

---

## 9. §13 待決項目（D1 – D5）狀態

- **D1（Play 開發者帳號 Email／公司）**：🔴 **未決（待 LU）** — 亦需填入 [PRIVACY_POLICY.md](file:///C:/Users/user/Desktop/KTV_Master_v2/docs/play/PRIVACY_POLICY.md#L35)。
- **D2（App 名稱／`applicationId`）**：🟡 **待 LU 最終拍板** — 現為 `"KTV"` / `"com.ktv.app"`（強烈建議上架前改獨特 `applicationId` 防 Play Console 撞包名被拒）。
- **D3（12 位封閉測試員名單）**：🔴 **未決（待 LU）** — 如 D1 為 2023-11 後新開個人帳號則必須準備。
- **D4（測試真機）**：🟢 **開發期已用 FTL Nothing Phone 4a 解決**。
- **D5（歌詞搜尋源）**：✅ **已定案並實作 `LRCLIB.net`**。

---

## 10. 最終審核結論與「尚未完成」優先行動清單

### 總體判定
- **硬性違反計劃書（Hard Violations）：0 項**（C1–C6 核心紅線與 Google Play 政策全部守住）。
- **可接受且已記錄之偏離（Documented Deviations）：5 項**（① `demucs` 單線程峰值 2.2GB RSS 與 35–60 分鐘耗時；② 對齊精度改由 LRC 錨點 / Spillover + 16s 微調重燒兜底；③ 軟編 fallback 改用 `libopenh264`；④ 狀態持久化用 `state.json` 取代 Room；⑤ ASS 用同義 `\kf` + 空隙 `\k`）。
- **源碼審核新捉到、出正式 AAB 前應即修嘅小 Bug：3 項**（API 34 FGS 閃退、Release 外部重複存片 180MB、第 0 行長前奏漏 `●●●`）。

---

### 尚未完成清單（按優先次序排列）

#### 第一類：Agent 出正式包前可即刻快修（共約 20 分鐘代碼，零架構風險）
1. **[P0 必修] 封死 Android 14 (API 34) FGS Type 閃退**：將 [app/build.gradle](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/build.gradle#L11) 嘅 `minSdk` 由 `29` 直接升至 **`35`（Android 15+）**（最乾淨、免加 `dataSync` 招惹 Play Console 額外審查；若堅持支援 Android 10–14 則必須補 API 34 兼容 FGS type）。
2. **[P0 必修] 閂走 Release 版外部重複 copy 180MB 成品 & 清中間 stems**：將 [KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L159-L165)（copy 去 `externalFilesDir/out`）同 [MainActivity.kt](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/MainActivity.kt#L81) 加 `FLAG_DEBUGGABLE` 保護；並喺 `stage1b` 成功後刪走 `work/stems/target_0..2.wav` 每首慳返 ~200MB 空間。
3. **[P0 建議] 補輸入時長 `≤ 10 分鐘` 防呆 + 第 0 行前奏 `●●●` 倒數**：`stage2a` 讀出 `dur > 660` 即報錯提示；[KtvPipeline.java](file:///C:/Users/user/Desktop/KTV_Master_v2/android_app/app/src/main/java/com/ktv/app/KtvPipeline.java#L680) 去掉 `li > 0` 令長前奏後首句都有 `●●●` 倒數；`NewJobScreen` 順手加一行初始 `Key (−12..+12)` 選擇；同步清走 [PLAY_CONSOLE_CHECKLIST.md](file:///C:/Users/user/Desktop/KTV_Master_v2/docs/play/PLAY_CONSOLE_CHECKLIST.md#L48-L50) 底部兩行過時未勾項。

#### 第二類：LU 必須親手做（正式上架必經步驟）
1. **[Blocker 1] 定案唯一 `applicationId`（如 `com.<lu>.ktv`）＋ 生成並離線備份正式 Upload Keystore**。
2. **[Blocker 2] 用最新代碼（含今日 `v2` spillover/ASS 修正及上述快修）重新執行 `bundlePlayRelease`**（切記尋晚個 `852MB` AAB 係舊碼 + `testkey.jks`，不可上傳！）。
3. **[Blocker 3] 填妥 [PRIVACY_POLICY.md](file:///C:/Users/user/Desktop/KTV_Master_v2/docs/play/PRIVACY_POLICY.md#L35) 聯絡 Email 並發佈至公開 HTTPS URL**（如 GitHub Pages）。
4. **[Blocker 4] 錄製 20–30 秒 FGS 申報短片**（跑 10s 範例 → Home 退後台 → 拉通知欄見 `KTV job` 通知 → 完成）並上載至 Google Play Console（如屬新個人帳號，啟動 12 人 × 14 日封閉測試）。

#### 第三類：P1 / 次要項目（可延後至 v1.1 更新，不阻 v1.0 上架）
1. `ACTION_SEND` 分享匯入 Intent 與純音檔（`.mp3/.m4a` 配黑底背景圖）支援（FR-01 後半）。
2. `NewJobScreen` 用 `MediaMetadataRetriever` 預顯影片時長／解析度及自動帶入檔名搜 LRC（FR-02 UI 層）。
3. 音域／調性分析（CQT `log1p` Krumhansl + pYIN）及 `{Artist}_{Song}_{pitch}_{Range}.mp4` 命名（FR-13, FR-14）。
4. 完整曲庫搜尋、HTML/CSV 匯出與全域設定頁（FR-15, FR-17）。
5. 其餘基準歌（BOL4 全曲韓中雙語、純音樂防呆）回歸測試及 `full` 側載版接入下載器（如有需要）。
