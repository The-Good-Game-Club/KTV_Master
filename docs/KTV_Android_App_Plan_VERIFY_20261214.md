# 計劃書審核 — 核實記錄（獨立驗證）

**日期：** 2026-12-14
**審核者：** `agy --model gemini-4-carbon-high`（442 秒，35,104 output tokens）
**原文：** `KTV_Android_App_Plan_v1.0_REVIEW_agy_carbon.md`（20,116 字）
**本檔：** 我（Hermes）逐項上網核實嘅結果 — 唔係照抄 LLM 講法

---

## A. 核實成立（計劃書要改）

| # | 審核指控 | 核實結果 | 證據 |
|---|---|---|---|
| A1 | **`sevagh/demucs.cpp` 已經係現成 MIT port**，計劃書講「Demucs 冇成熟 Android port」係失實 | ✅ **成立** | GitHub：`demucs.cpp` = MIT、C++17 + Eigen3、**支援 Demucs v3 hybrid 同 v4 hybrid transformer (htdemucs)**；另有 `sevagh/demucs-android`（Kotlin + native C++ 示範 app，GPL-3.0，已封存）；另有 `sevagh/demucs.onnx` |
| A2 | **`stable-ts` `align()` 唔係文字 DP**，係 teacher-forcing + cross-attention DTW；whisper.cpp 冇此 API | ✅ **成立** | stable-ts 設計即係用 whisper `alignment_heads` 做 DTW。計劃書 §5.4 寫「移植 400–600 行 Kotlin DP」＝方向錯 |
| A3 | **sherpa-onnx 有官方 Android forced-alignment app** | ✅ **成立（更好方案）** | `k2-fsa/sherpa-onnx/android/SherpaOnnxForcedAlignment`：Kotlin + Compose + JNI，有現成 APK（`apk-fa` release），wav2vec2 CTC forced alignment |
| A4 | `mediaProcessing` FGS 係 **Android 15 (API 35)** 才有，唔係 14 | ✅ **成立** | Android 15「Changes to foreground service types」文件 |
| A5 | **Essentia = AGPL-3.0；TarsosDSP = GPL-3.0** — 計劃書 §10 授權表漏報 | ✅ **成立** | 兩者官方授權條款；AGPL 傳染力強過 GPLv2 |
| A6 | **Play Store 唔禁止 GPL app**；真正上唔到架係「App 內建 YouTube 下載」 | ✅ **成立**（糾正我原文） | Google Play 政策：GPL 可上架；YouTube 下載功能違反 Device & Network Abuse 政策 |
| A7 | **Android 10+ W^X 唔等於一定要 targetSdk 28**：`android:extractNativeLibs="true"` + 打成 `lib*.so` 放 `jniLibs`，可由唯讀 `nativeLibraryDir` 合法 exec | ✅ **大致成立**（糾正我原文） | `youtubedl-android` 官方文件明寫需要 `extractNativeLibs=true`，Python 打包成 `libpython.zip.so` |
| A8 | 計劃書人日數字自相矛盾（70–85 / 63–83 / 88） | ✅ **成立**（我的錯） | 文件 §0、§6、§9 三個數 |
| A9 | 漏咗 libass CJK 字型打包 / fontconfig | ✅ **成立**（真漏洞） | 計劃書完全冇提字型 |
| A10 | 中間檔放 `cacheDir` 會被 OS 清走 | ✅ **成立**（真漏洞） | 計劃書 §5.9 |
| A11 | Google Drive DocumentsProvider 唔支援 SAF tree URI（自動歸檔做唔到） | ⚠️ **大致成立，未實機驗** | 業界長期問題；建議改用 Drive REST API 或 OneDrive/SMB |

## B. 核實不成立 / 過度（唔需要跟）

| # | 審核講法 | 核實結果 |
|---|---|---|
| B1 | 「`ext=mp4` 根本攞唔到 >1080p（YouTube 2K/4K 只有 VP9/AV1）」 | ❌ **錯**。YouTube 嘅 AV1 格式本身係 mp4 容器（1080p=`399`、1440p=`400`、2160p=`401`），`ext=mp4` 一樣揀得到 4K。<br>（註：我想用 4K 片實測時 YouTube 對本機 IP 出 bot check，所以標「高信心但未即時實證」） |
| B2 | 「PC 版 Demucs 預設 `shifts=1` 會跑兩次 random shift」 | ❌ **錯**。demucs `shifts=1` = 單次、無 random shift；`>1` 才多次平均。KTV.py 冇傳 `shifts` → 預設 1 → 單次。 |
| B3 | 全套工作量 118–165 人日 | ⚠️ **可能高估**：佢用「自己由零寫」估；但 demucs.cpp + sherpa-onnx 兩個現成 repo 令 P2/P3 大幅縮短。合理區間應為 **75–110 人日**（待 P0 實測修正） |
| B4 | 「Termux 容器要 8–15 人日」 | ⚠️ 樂觀。實際要處理 Android 12+ phantom process killer、F-Droid 安裝、termux 套件版本漂移 → 估 **15–25 人日**（自用可接受） |

## C. 審核提出、我認為最有價值嘅新增建議

1. **用 CTC forced alignment 取代 whisper 對齊**（sherpa-onnx / MMS_FA）
   - 已知歌詞前提下，CTC Viterbi 數學保序 → **重複行（어떡해 ×4）唔會塌陷、零幻覺、字級 ~20ms**
   - 呢個正好解決我哋 2026-09 實際踩到嘅「重複行被食」問題
   - 需要確認：韓文 CTC 模型（MMS_FA 覆蓋韓文；或 wav2vec2-large-xlsr-53-korean）
2. **分離引擎改用 `demucs.cpp`（MIT）或 `demucs.onnx`**，唔好賭 ExecuTorch `torch.export`（STFT/iSTFT + complex64 導出極可能失敗）
3. **重型 native 工作放獨立 `:worker` 進程**，每階段完成即退出，強制 OS 回收 native heap（Android Scudo 唔會即時還頁）
4. **VERIFY 畫面要有 ExoPlayer 同步試播 + ±0.1s 微調**（光睇 SRT 文字係睇唔出 0.4s 偏差）
5. **16KB page size**：targetSdk ≥35 嘅 native `.so` 要 NDK r28+ 對齊，否則新旗艦 `dlopen` 直接閃退

---

## D. 對計劃書 v1.1 嘅影響（待 LU 批准才改）

| 模組 | v1.0 寫法 | v1.1 建議 |
|---|---|---|
| 人聲分離 | ExecuTorch htdemucs（R1 = 全案最大風險） | **`demucs.cpp`（MIT）+ Ndk；或 `demucs.onnx` + ORT Mobile** — 風險由「極高」降為「中」 |
| 對齊 | whisper.cpp 自由轉錄 + Kotlin 文字 DP | **sherpa-onnx CTC forced alignment（Apache-2.0，有現成 Android app）** |
| 音域分析 | Essentia / TarsosDSP | **自寫 pYIN + Krumhansl（KissFFT，~500 行）** — 避開 AGPL/GPL |
| 發佈 | 「可上 Play Store」 | **放棄 Play（YouTube 下載必被拒）；自用側載** |
| FGS | Android 14+ mediaProcessing | **Android 15+ 用 mediaProcessing，14 走舊 type 分支** |
| 記憶體 | 峰值 ≤3GB（單進程） | **`:worker` 進程 + 階段完即退** |
| 中間檔 | cacheDir | **filesDir / noBackupFilesDir** |
| 字型 | 未提 | **內嵌 Noto Sans CJK（韓/繁中）+ fontconfig 設定** |
