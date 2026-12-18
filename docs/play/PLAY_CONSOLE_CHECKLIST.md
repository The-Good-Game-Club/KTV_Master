# Step 6 — Google Play Readiness Checklist（2026-12-17）

## 已完成（code）
- [x] **權限極簡**：`aapt2 dump permissions app-play-debug.apk` = INTERNET, FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PROCESSING, POST_NOTIFICATIONS, WAKE_LOCK（＋libs 帶入 DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION / ACCESS_NETWORK_STATE）。**冇** READ_MEDIA_VIDEO / READ_EXTERNAL_STORAGE / WRITE_EXTERNAL_STORAGE → 豁免 Photo & Video 權限審查
- [x] **16KB**：39 個 .so（含 libpitch.so）全部 PT_LOAD = 16384（4c-2）
- [x] **NotoSansCJK**（OFL）替 msjh；ASS fontname = "Noto Sans CJK TC"
- [x] **冇 youtubedl/yt_dlp**（Play flavor 只用 SAF；full flavor 未接）
- [x] **資產初始化保護**：`ModelRepository.root()` — assets/models 存在時 copy → 成功寫 `filesDir/models/.ready_v1` + 核對 demucs.bin + align/model_q8.onnx 存在先回傳；下次只認 `.ready_v1`；只有喺 WorkerService 背景 thread 呼叫（唔喺 UI thread）
- [x] **10 秒 CC0 範例**：`assets/sample.mp4`（179 KB，1280×720 10 s，自行合成：Windows SAPI 讀公版 Twinkle Twinkle 兩句＋C 大調 pad）；Home 加「🎬 10 秒範例試玩」→ 建 job `s<ts>`：寫 source.mp4、lyrics/lrc([00:00.30]/[00:03.79])/trans/lang=English → 直接 startForegroundService(JobOrchestrator) → Progress；emulator 實測 job `s1797469333036` RENDERED
- [x] Privacy Policy 文本：`docs/play/PRIVACY_POLICY.md`（需 LU 加 contact email + 放公開 URL）
- [x] FTL 真機 PASS（Step 5）：hw MediaCodec 1080p good=true、pitch、2-block、0 crash
- [x] **Play Asset Delivery install-time asset pack**：`android_app/asset_pack/build.gradle`（`com.android.asset-pack`；packName `ktv_models`；deliveryType install-time）；`app/build.gradle` `-PwithAssetPack` → `assetPacks = [":asset_pack"]`；`prototype/p0b/build_aab.sh`（copy app＋asset_pack；models → `asset_pack/src/main/assets/models` 在 WSL 本地）
- [x] **AAB（debug-signed 驗證用）**：`android_app/aab_build/app-play-debug.aab` 853,761,446 B；`ktv_models/manifest` 有 `split ktv_models`＋`dist:module asset-pack`＋`delivery install-time`＋`fusing include=true`
- [x] **bundletool 1.18.1 validate PASS**（asset pack ktv_models 10 files 列出）；`build-apks --local-testing --device-spec arm64-v8a/API36` → `asset-slices/ktv_models-master.apk` 1,029,519,541 B（store）＋ base splits：base-master 26.5 MB、base-arm64_v8a 36.2 MB、base-en 43 KB、base-xxhdpi 9 KB（per-device ~63 MB）
- [x] **大小**：`ktv_models` compressed **705.3 MB**（install-time 限 1.5 GB 之內）；base compressed 108.8 MB

### AGY 5 點收尾（2026-12-17）
- [x] #1 **POST_NOTIFICATIONS runtime 請求**：HomeScreen `rememberLauncherForActivityResult(RequestPermission)` + `LaunchedEffect`（API≥33 且未授權 → launch）
- [x] #2 **Release 唔讀 external models**：`FLAG_DEBUGGABLE` gate（release 只讀 `filesDir/models`）；copy 前 `StatFs` `availableBytes < 1500 MB` → log warn + return null
- [x] #3 **臨時測試 key + bundlePlayRelease 演練**：WSL `keytool` → `/root/testkey.jks`；`build_aab_release.sh`（`-PtestStore` signingConfig）→ `app-play-release.aab` **852,022,297 B**；`bundletool build-apks --local-testing --device-spec x86_64/API35 --ks` → `install-apks` 落 emulator（`pm path` 見 `split_ktv_models.apk`）→ `am start-foreground-service JobOrchestrator --es job pad1` → logcat `copying models from assets ...` → `assets models copied ms=6827` → `files/models/.ready_v1` 存在（1 B）→ `stage0 ok` → demucs 開始 ✅
- [ ] #4 保留 x86_64 ABI（冇剔，AAB 已含 arm64+x86_64；Play 自動按 ABI 派發）
- [ ] #5 Play Console 規則提醒：2023-11 後新開個人帳號需 12 名封閉測試員連續 14 日 → LU 自己安排

### 起飛前檢查（AGY 最後 3 點）
- [x] Manifest：`WorkerService` exported=false、`JobOrchestrator` exported=false、FileProvider exported=false（只 MainActivity launcher=true）
- [x] **App 內「ⓘ 開源授權」AlertDialog**（Home 底下）：Qwen3-ForcedAligner Apache-2.0、demucs.cpp / ONNX Runtime / Silero VAD / Signalsmith Stretch MIT、JTransforms & libopenh264 BSD-2、FFmpegKitNext LGPL-2.1（附源碼連結）、Noto Sans CJK OFL、AndroidX/Kotlin Apache-2.0
- [x] 上架注意：**唔好上傳 testkey.jks 包**（第一次上傳會綁死 Upload Key 指紋）；商店文案／截圖**唔好出現 YouTube、IU、BOL4 等歌手名**，用 Twinkle Twinkle 範例做截圖
### 2026-12-17 全曲實測（林志炫《斷了線》+《回家》362.7 s）發現並修好嘅 bug（Android app）
- `alignRanges` int overflow：`bStart*sr` > 2^31（bStart > ~134 s）→ srcPos 負數 crash；改 `(long) bStart * sr / 1000`（任何 >2.2 分鐘嘅歌都會中）
- `buildAss` 冇 karaoke tag（全行白字、冇逐字變色）→ 加逐字 `\kf<cs>`（用 align_out 逐字時間，詞內每字均分、dur 到下一字 start）
- `\kf` 單位 bug：`(nxt-cs)*100` 應係 `/10`（ms→厘秒）→ 曾出 `\kf48000`；已修
- 對照：桌面(13 分) vs Android emulator(2h11m)；影像 1080p30 10880 frames 一樣；伴奏 corr 0.9904 / SI-SDR 17.1 dB；Android 純文字 VAD 路徑行長時間唔均（0.6–26.5 s）
- 詳見 `docs/P1_FULLSONG_PARITY_20261217.md`

- debug APK 最後 build：141,108,462 B（2026-12-17 10:43，含上述修正）

## Data Safety（Play Console 答案）
- Does your app collect or share any of the required user data types? **No**
  - （歌詞搜尋只發 query keyword 去 lrclib.net，不附裝置/身分識別）
- Data is encrypted in transit? N/A（不收集）
- Users can request data deletion? N/A；app 內可刪 job（Home 每 job 有「刪除」）
- 類別：App activity / Files and docs / Audio — 全部「Not collected」

## FGS 申報（FOREGROUND_SERVICE_MEDIA_PROCESSING）
- 需上傳一段 20–30 秒螢幕錄影：揀「🎬 10 秒範例試玩」→ 進度頁 → 按 Home 退背景 → 拉通知欄見「KTV job」通知（FGS mediaProcessing）→ 回 app 見完成
- 通知 channel：`ktv_orch`（"KTV jobs", IMPORTANCE_LOW）；FGS type 經 `startForeground(id, n, FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)`（API 35+）

## 未完成（要 build / 要 LU）
- [ ] **Signing（LU）**：create upload keystore（LU 自己保管，唔好經 chat）→ 用**最新 code** 重跑 `build_aab_release.sh`（⚠️ 2026-12-17 earlier `app-play-release.aab` 係修好 3 個 bug 之前編嘅：`alignRanges` int overflow／`buildAss \kf`／單位 → 必須重編）
- [ ] **Release manifest 掃描**：`bundletool dump manifest --bundle app-play-release.aab` 再確認權限＋零 youtubedl 字串
- [ ] **Play Console 上載**：Privacy URL（填 contact email）、Data Safety 表、FGS 20–30 秒錄影
- [x] **純文字 VAD 邊界 spillover 自癒**（2026-12-17 15:00）：`alignRanges` plain-text path，block 尾行 ≥50% 字 ≤80 ms → 退畀下一 block 重跑（max 2 行）；big1 實測 spill block2→line14、block3→line18/17，align_out 297 行、line14 138.75–148.51、line15 148.99–162.83（docs/P1_SPILLOVER_FIX_20261217.md）
- [x] **buildAss 視覺追平**（2026-12-17 15:05）：fontsize 56→78、Bold=-1、Outline 3、2 s pre-display、gap≥3 s ●●●（67/67/66 cs）、`\kf`=字自身時間＋空隙 `\k`、>11 字用原文空格位 `\N` 換行、phrase spacing；libass 抽 4 幀驗過（未重燒完整片）
- [ ] **仍待**：用最新 code 重燒完整 Android 版（resume skip demucs，~8 分鐘）＋ 重編 release AAB
- [ ] ProgressScreen 加提示「高音質人聲分離需時約 30–60 分鐘，可返回背景」
- [x] PAD install-time asset pack＋AAB build（已做，見上；bundletool validate PASS）

## 已知資料
- FTL APK（embed models）900,494,333 B；正常 debug APK 141,095,342 B
- 模型總量 981.8 MB：align 883 MB（incl. vad 1.25 MB）＋ demucs.bin 80 MB ＋ fonts 19 MB

## 2026-12-18 更新
- **D2 已決：applicationId = `com.ggcktv.app`**（full flavor = `com.ggcktv.app.full`）；namespace 仍 `com.ktv.app`（class 名／component = `com.ggcktv.app/com.ktv.app.MainActivity`）
- FR-01/02/05 已補：ACTION_SEND share intent（clipData→EXTRA_STREAM，Android 16 規則）＋onNewIntent、NewJob 顯示檔名/時長/解像度＋自動預填搜尋、匯入 .txt 歌詞
- 最新 debug APK 141,011,878 B（12-18 13:19）；emulator 舊 `com.ktv.app` 已 uninstall（空間不足），新 package 未 push models（做 runtime 測試前要 push files/models）
- FR-15 Library 已做（`Scr.Library`／`LibraryScreen`：全部 jobs＋搜尋 jobId/檔名＋匯出 CSV/HTML 經 FileProvider `exports/` 分享）；APK 141,047,774 B（12-18 14:19）；emulator 實測 4/4 rows、CSV 200B、HTML 847B；git bc97ff9
- FR-17 精簡設定頁已做（`Scr.Settings`／`SettingsScreen`：Jobs/Exports/Models/可用空間統計＋清除 exports＋刪除已完成 jobs）；APK 141,071,742 B（12-18 14:24）；emulator 實測 清除 exports 2 檔 → 0 B；git e7cab33
- FR-01 音檔輸入已做：SAF `audio/*`、SEND `audio/*`、render 遇 w/h=0 行 lavfi color 黑底 1280×720（backup `black.png` asset）；APK 141,077,940 B（12-18 15:16）；emulator 合成 job aot1 實測 `render audio-only ok=true frames=468 bytes=451534`、ffprobe h264 1280×720 30fps 15.6s + aac、frame@5s 黑色底＋黃字「回家 回家 我需要你」＋●●●；git 9637b73；新 package 已補 push models（982 MB，餘 2.0 GB）
- FR-13 音域／調性＋FR-14 檔名已做：`AudioAnalysis.java`（JTransforms FFT autocorr YIN f0 65–1050Hz + KS chroma 24 key；rms≥0.01／cmnd≤0.45／note≥max(0.12 s,0.5% voiced)）；`analysis.txt` 寫 jobDir；儲存檔名 `{stem}_{pitch}_{range}.mp4`；APK 141,083,756 B（12-18 15:37）；emulator aot2（15.62 s BOL4 片段）Java key=G#m、range=F#3–D#4、analysis 954 ms，對照本機 librosa 0.11 pyin/chroma_stft 同為 G#m / F#3–D#4（完全一致）；MediaStore 實測 `test_song_0_F#3-D#4.mp4` 451,534 B；⚠️ 只驗 15.6 s 片段，全曲 parity 未驗；git 7b7c18b
- thermal listener 已做：`WorkerService.onCreate` 註冊 `PowerManager.OnThermalStatusChangedListener`（API 30+，onDestroy 移除）；`KtvPipeline.onThermalStatus` 在 status≥SEVERE(3) 對 demucs 子進程（`/proc/*/cmdline` 搵 pid，因 Android `Process.pid()` 不可用 → 第一版 build fail）發 SIGSTOP，回落後發 SIGCONT；APK 141,085,992 B（12-18 15:46）；emulator 實測 log `thermal listener registered status0=0`、`cmd thermalservice override-status 3` → `thermal status=3`、reset 後 `IsStatusOverride: false`；⚠️ SIGSTOP/CONT 路徑未在真跑 demucs 時驗；git 72c4a4b
- FR-07 部分完成：plain-text VAD path 每次寫 `vad_blocks.txt`（每行 `startMs endMs`）；若該檔存在且合法（單調）→ 直接採用為 ranges（log `vad override blocks=N`），否則自動 VAD 切塊；APK 141,086,916 B（12-18 15:51，15:56 裝上）；emulator 合成 78.1 s 測試：自動 `vad nb=2 segs=16 first=0 last=78080` → vad_blocks `0 36736 / 36736 78580`、li `[0,11,30]`；改檔做 `0 30000 / 30000 78100` 重跑 → `vad override blocks=2`、li `[0,8,30]`（保留手動值）；⚠️ 未有 Tune 畫面 UI 改邊界（現時要編輯檔）；git 2e176d0
- FR-07 UI 完成：TuneScreen 加「VAD 邊界（每下 ±0.5s）」＋「套用 VAD 邊界＋重新對齊」；`doRun` 見 `realign.txt` → skip align 快取但跳過 demucs 重跑 align；APK 141,100,104 B（12-18 16:01）；emulator UI 實測 切點 0 30.0→30.5s、套用後 log `realign flag: re-running align (skip demucs)` → `vad override blocks=2` → `vad nb=2 … li=[0,8,30]`、檔案 `0 30500 / 30500 78100`；git 2c56622
