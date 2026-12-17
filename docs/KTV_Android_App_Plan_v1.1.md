# KTV Android App 開發計劃書 v1.1（定案）

**版本：** v1.1 — 取代 v1.0（`KTV_Android_App_Plan_v1.0.md`）
**日期：** 2026-12-14
**依據：** v1.0 + 兩輪獨立審核（`agy gemini-4-carbon-high`，442s / 1457s）+ Hermes 逐項網上核實
**審核文件：** `KTV_Android_App_Plan_v1.0_REVIEW_agy_carbon.md`、`..._REVIEW2_agy_carbon.md`、`KTV_Android_App_Plan_VERIFY_20261214.md`

---

## 0. 一頁摘要（定案）

| 項目 | 定案 |
|---|---|
| **目的** | 一個 Android app，手機上**一鍵**完成 KTV 製作全流程；**速度唔係問題**；要**可行、穩定**；要**過 Google Play 審核** |
| **核心約束** | App 內建 YouTube 下載 ⟂ Google Play 審核 → **輸入改為用戶自備檔案（SAF／share intent）** |
| **架構** | 純原生 Kotlin + Jetpack Compose；所有重運算跑獨立 `:worker` 進程 |
| **人聲分離** | `sevagh/demucs.cpp`（MIT，C++17+Eigen3，htdemucs v4）＋ streaming I/O 改造 |
| **歌詞對齊** | `Qwen3-ForcedAligner-0.6B`（Apache-2.0，11 語種含韓／粵）＋ `Silero VAD`（MIT）自動切間奏 |
| **字幕** | 自寫 ASS（移植現有 Python 邏輯）＋ libass（FFmpegKitNext，LGPL build） |
| **變 Key** | `Signalsmith Stretch`（MIT，header-only） |
| **編碼** | MediaCodec 硬件 H.264/AAC（避開 x264 GPL） |
| **音域分析** | 自寫 pYIN + Krumhansl（KissFFT） |
| **打包** | Play Asset Delivery（install-time pack 放模型）＋ 內置 CC0 demo 供審核 |
| **人日** | **85–110** 人日（AGY 修正後）｜單人全職 4–5 個月，AI agent 輔助 12–15 週 |
| **最大風險** | **無人手 `#SILENCE` 之下嘅自動對齊精度**（長間奏、和聲、弱唱拖音） |

---

## 1. LU 定下的約束（本次設計的最高準則）

| # | 約束 | 對設計的影響 |
|---|---|---|
| C1 | 一個 Android app，手機上運行 | 純原生 APK/AAB，不做 server 依賴 |
| C2 | **一鍵自動化**完成全流程 | 用戶只需：揀檔案 →（可選）歌詞 → 一鍵 |
| C3 | **速度唔係問題** | 純 ARM CPU 可接受；不用 NPU/Vulkan 調優；選「低記憶體、慢」的實作（demucs.cpp 正合） |
| C4 | **可行** | 全部組件要有現成實作或成熟範式，不做研究型賭博（否決 ExecuTorch、否決 whisper 自由轉錄對齊） |
| C5 | **穩定** | 進程隔離、斷點續跑、資源上限、字型內嵌、16KB page |
| C6 | **過 Google Play 審核** | 無 YouTube 下載；物理隔離 flavor；Play 合規元件；審核 demo 素材 |

---

## 2. 與 v1.0 的差異（重大修正）

| # | v1.0 | v1.1 | 原因 |
|---|---|---|---|
| 1 | 「Demucs 冇成熟 Android port」＝最大風險 | **`demucs.cpp`（MIT）已存在** | 審核指出；我已核實（GitHub） |
| 2 | whisper.cpp + 移植 stable-ts 的 DP 到 Kotlin | **Qwen3-ForcedAligner-0.6B + Silero VAD** | stable-ts 係 cross-attention DTW 唔係文字 DP；whisper.cpp 冇 teacher-forced API |
| 3 | App 內建 YouTube 下載 | **只做檔案輸入（SAF / share）**；`full` flavor 側載另計 | Play 政策禁止 |
| 4 | ExecuTorch htdemucs | 已刪除 | torch.export 對 complex STFT/iSTFT 支援極差 |
| 5 | Essentia / TarsosDSP | 自寫 pYIN + Krumhansl | AGPL-3.0 / GPL-3.0 傳染 |
| 6 | rubberband | **Signalsmith Stretch（MIT）** | 避 GPL；音質優於 SoundTouch |
| 7 | x264 | **MediaCodec** | 避 GPL |
| 8 | 單進程 ≤3GB | **`:worker` 進程 + 每階段退出** | Android Scudo 唔即時還頁 |
| 9 | 中間檔 `cacheDir` | **`filesDir`** | OS 會清 cache |
| 10 | 無字型處理 | 內嵌 **Noto Sans CJK + fontconfig** | 否則韓中字幕出豆腐 |
| 11 | Android 14+ `mediaProcessing` | **Android 15+ 才有**；14 走舊 FGS type | API 事實 |
| 12 | 可上 Play | 只有**物理隔離的 play flavor** 可上 | 靜態掃描會搵到殘留程式碼 |
| 13 | 63–88 人日 | **85–110 人日** | 審核修正 |

---

## 3. 功能範圍

### 3.1 用戶流程（一鍵）

```
① 用戶由檔案管理器 / 其他 app 分享一個影片或音檔畀 KTV app
② App 讀取 metadata（時長、解析度、音軌）→ 自動用檔名/標籤推測歌名
③ （可選）App 用 LRCLIB 搜歌詞 → 用戶確認／貼上／修改（純文字，可含 || 雙語）
④ 用戶見到：歌名、歌手、歌詞、pitch（預設 0）、解析度 → 按【開始】
⑤ 全自動：音訊抽取 → VAD → 人聲分離 → 對齊 → ASS → 燒錄 → 音域分析 → 存檔
⑥ 預檢畫面（可選）：可試聽、可 ±0.2s 微調單句 → 【確認燒錄】或【重做】
⑦ 完成：存入 MediaStore（Movies/KTV）+ 顯示結果
```

**「一鍵」定義：** 由步驟 ⑤ 起全自動；②③ 只需最少確認（可設「記住歌詞來源」減少操作）。

### 3.2 功能需求

| ID | 需求 | 優先 |
|---|---|---|
| FR-01 | 由 SAF / share intent 接收影片或音檔 | P0 |
| FR-02 | 讀取 metadata（時長／解析度／音軌） | P0 |
| FR-03 | 解析度上限選擇（跟來源，不主動升頻） | P1 |
| FR-04 | 人聲分離（demucs.cpp，4-stem → vocals + accompaniment） | P0 |
| FR-05 | 歌詞：貼上／匯入 .txt／LRCLIB 搜尋 | P0 |
| FR-06 | 歌詞編輯器（支援 `||` 雙語、行號） | P0 |
| FR-07 | **自動**偵測無歌詞段（Silero VAD）；仍可手動改邊界 | P0 |
| FR-08 | 歌詞對齊（Qwen3-ForcedAligner + VAD 切段） | P0 |
| FR-09 | 對齊結果預檢（試聽＋同步字幕＋±0.2s 微調） | P0 |
| FR-10 | 變 Key（−12…+12，tempo 不變，Signalsmith Stretch） | P0 |
| FR-11 | ASS 字幕（走色 \K、●●● 倒數、雙行、8cs grace） | P0 |
| FR-12 | 燒錄輸出（MediaCodec + MediaMuxer，1080p/來源解析度） | P0 |
| FR-13 | 音域／調性分析（key + range）→ 併入檔名 | P1 |
| FR-14 | 檔名規則 `{Artist}_{Song}_{pitch}_{Range}.mp4` | P1 |
| FR-15 | Library（歷史、搜尋、匯出 HTML/CSV） | P1 |
| FR-16 | 背景執行、進度通知、可取消、斷點續跑 | P0 |
| FR-17 | 設定（預設解析度、模型、儲存位置、清除快取） | P1 |
| FR-18 | 模型下載／更新（Play Asset Delivery 或首次下載） | P0 |

### 3.3 明確不做

- iOS；雲端渲染；多用戶；任何形式的 YouTube／串流下載（Play 版）
- 即時跟唱評分；影片剪輯（trim）；超過 10 分鐘的超長片（可設上限並提示）

---

## 4. 架構

```
┌──────────────────────── 主進程 (UI) ────────────────────────┐
│ Compose: Home / Import / LyricsEditor / Verify / Library    │
│ ViewModel + StateFlow + Room                                │
└───────────────┬─────────────────────────────────────────────┘
                │ bindService (BIND_IMPORTANT) + AIDL/Message
┌───────────────▼──────────── :worker（獨立進程）─────────────┐
│  StageRunner: INPUT → VAD → SEPARATE → ALIGN → ASS → RENDER │
│  每階段完成寫 checkpoint → 退出進程釋放 native heap          │
└──┬──────────┬───────────┬──────────┬───────────┬───────────┘
   │          │           │          │           │
┌──▼───┐ ┌────▼────┐ ┌────▼─────┐ ┌──▼──────┐ ┌──▼────────┐
│demucs│ │Silero VAD│ │Qwen3-Forced│ │libass    │ │MediaCodec │
│.cpp  │ │(ONNX,2MB)│ │Aligner-0.6B│ │(FFmpeg-  │ │+ MediaMuxer│
│(MIT) │ │          │ │(ONNX INT8) │ │ kitNext) │ │           │
└──────┘ └──────────┘ └────────────┘ └──────────┘ └───────────┘
```

**關鍵設計**

| 設計 | 內容 |
|---|---|
| 進程隔離 | `:worker` 進程 `android:process=":worker"`；主進程 FGS + `BIND_IMPORTANT`；worker 亦可自起 FGS 接棒（長跑被殺防禦） |
| 斷點續跑 | 每個階段寫 `checkpoint.json` + 中間檔（`filesDir/jobs/<jobId>/`）；重啟後可由最近階段繼續 |
| 記憶體上限 | demucs.cpp 逐 segment 落碟（峰值 <700MB）；每階段完退出 worker 強制回收 |
| 儲存 | 中間檔 `filesDir`（唔用 `cacheDir`）；成品 `MediaStore.Video` |
| 熱管理 | `PowerManager.OnThermalStatusChangedListener`；過熱時降 thread／暫停並通知 |
| 字型 | assets 內含 Noto Sans CJK（韓/繁中/簡中）+ fontconfig 設定 |

---

## 5. 模組規格

### 5.1 輸入

- `ACTION_OPEN_DOCUMENT`（影片/音檔）+ `ACTION_SEND` share intent
- 取 metadata：`MediaMetadataRetriever`
- 支援：mp4 / mkv / webm / m4a / mp3 / wav / flac
- 校驗：時長 ≤ 10 分鐘、有音軌、解碼器可用

### 5.2 音訊抽取與 VAD

| 步驟 | 工具 | 備註 |
|---|---|---|
| 抽音軌 | MediaExtractor → PCM（16-bit, 44.1k 或原取樣率） | 注意 48k→44.1k 重取樣（正確插值，避免 8.8% 速度誤差） |
| VAD | **Silero VAD**（MIT，ONNX ~2MB） | 輸出 voiced segments |
| 切段 | 合併 <0.3s 空隙；剔除 >2.5s 無聲段；邊界 ±0.15s 緩衝 | 取代人手 `#SILENCE` |
| 產物 | `vad_segments.json` | 用戶可在 UI 改邊界 |

### 5.3 人聲分離（demucs.cpp）

- 來源：`sevagh/demucs.cpp`（MIT）→ 編譯為 Android arm64（NDK）
- 必要改造：**streaming I/O** — 逐 7.8s segment 推理後立即 overlap-add 寫入 WAV，峰值 RAM <700MB
- 輸出：`vocals.wav` + `accompaniment.wav`（44.1kHz stereo）
- 可選：2-stem 模式（只留 vocals 與其餘相加）
- 品質基準：與 PC PyTorch htdemucs 輸出相關係數 ≥ 0.99

### 5.4 歌詞對齊（Qwen3-ForcedAligner + VAD）

| 項目 | 內容 |
|---|---|
| 模型 | `Qwen/Qwen3-ForcedAligner-0.6B`（Apache-2.0，11 語種：中/英/粵/韓/日…） |
| 推理 | ONNX Runtime Mobile（INT8）；或先以 PyTorch CPU 驗證再轉 ONNX |
| 流程 | VAD segment → 對應歌詞行 → 逐段 forced-align → 合併時間軸 → 重新對齊到原行 |
| 已知風險 | GitHub issue #197：高語速時可能輸出 zero-duration span → 需後處理（最小字長 0.08s）＋驗證 |
| 必要性 | 已知歌詞下比 whisper 自由轉錄穩定：無幻覺、行數守恆 |

**回退方案：** 若 Qwen3 在歌聲上表現未達標 → 用多語種 wav2vec2 CTC（ONNX）+ 自寫 Viterbi（~200 行）。

### 5.5 字幕（ASS）

- 移植 KTV.py 的 `_write_ass_from_alignment` 邏輯（約 160 行）到 Kotlin：
  - `\K` 逐字走色；`●●●` 倒數（`\fs128`）；雙行 `\N`；最後一字 8cs 寬限；`display_start = max(prev_end, s-2.0)`
- 同時輸出 `karaoke.srt` + `karaoke_summary.txt` 供驗證
- 輸出採單反斜線（更標準；現 PC 版雙反斜線 libass 亦接受）
- 字型：`Microsoft JhengHei` 在 Android 不存在 → 用 **Noto Sans CJK**，樣式保持一致

### 5.6 渲染

| 功能 | 實作 |
|---|---|
| 燒字幕 | FFmpegKitNext（LGPL build）`subtitles=...:original_size=WxH` |
| 變 Key | **Signalsmith Stretch**（MIT）：對伴奏做 pitch shift，tempo 不變 |
| 影片編碼 | MediaCodec H.264（顯式 bitrate：1080p ≈ 6–8 Mbps，依解析度縮放） |
| 音頻 | AAC 256k |
| 封裝 | MediaMuxer（或 ffmpeg） |
| 回退 | MediaCodec 失敗 → `c2.android.avc.encoder` 軟編 |

### 5.7 音域分析

- 自寫：Krumhansl-Schmuckler 12-bin chroma（key）+ pYIN（range, C2–C6）
- 用 KissFFT/PocketFFT（MIT）
- 與 librosa 的對照：5 首基準歌 key 相同、range 頭尾音一致（容許 ±1 半音）

### 5.8 Library

- Room：song/artist/key/range/pitch/duration/file/created_at
- 匯出 HTML（自帶搜尋）+ CSV

---

## 6. Google Play 合規設計（重點）

| 項目 | 做法 |
|---|---|
| **下載功能** | Play flavor **完全唔存在**（Gradle `fullImplementation(...)` + `src/full/` 源碼集）—— 唔係用 flag 隱藏 |
| **applicationId** | `com.xxx.ktv`（Play）與 `com.xxx.ktv.full`（側載）兩個不同 id |
| **商店文案** | 定位「KTV 影片製作器（自備影片）」；**零提及 YouTube／下載** |
| **審核測試素材** | 內置 CC0／自錄 demo 短片 + 歌詞，審核員一鍵可驗證 |
| **模型體積** | Base AAB ≤200MB；模型（htdemucs ~165MB + aligner + 字型）用 **Play Asset Delivery install-time pack**（上限 1GB） |
| **targetSdk** | 36（2026-08 起要求）；native 庫需 NDK r28+、**16KB page 對齊** |
| **私隱** | 無帳號、無廣告；如只用 LRCLIB 搜詞 → 需聲明網絡訪問 |
| **Data safety** | 填報 honest：無收集、無分享（除非上傳歌詞搜尋） |
| **測試者要求** | 新個人開發者帳號：**12 位測試者 × 14 天** 封閉測試（日曆時間，需預早安排） |

---

## 7. 效能與穩定目標

**因為 C3「速度唔係問題」，目標由「快」改為「可接受 + 唔崩」：**

| 項目 | 目標 |
|---|---|
| 3:47 歌全套（SD 8 Gen 3） | ≤ 20 分鐘（可接受上限） |
| 6 分鐘長歌 | ≤ 35 分鐘 |
| 峰值記憶體（每個 worker 進程） | ≤ 1.2GB |
| 8GB RAM 機 | 全程不 OOM |
| 崩潰恢復 | 任何階段被殺後可由最近 checkpoint 續跑 |
| 熱 | 過熱時自動降速／暫停，不 crash |

---

## 8. Phase 0 驗證（先做，10–15 人日）

> **目的：在寫任何 UI 之前，用實測數據確認三個核心假設。**

### P0-A（PC 上做，唔需要手機）｜6–8 人日

| # | 驗證 | 方法 | 通過標準 |
|---|---|---|---|
| A1 | **demucs.cpp 輸出與 PyTorch htdemucs 一致** | Windows x64 編譯 → 跑 1 首歌 → 同 PC 現有 demucs 輸出比對 | 相關係數 ≥ 0.99；量 wall time、peak RAM |
| A2 | **Silero VAD 正確切走間奏** | BOL4 基準歌（有 humming 段） | VAD 邊界與人工 `#SILENCE` 相差 ≤ 0.5s |
| A3 | **Qwen3-ForcedAligner 對韓/中歌聲可行** | 5 首基準歌（**唔寫 #SILENCE**）→ 同 PC 既有 golden timing 比對 | 行數守恆（100%）、中位誤差 ≤ 0.3s、P90 ≤ 0.8s、無 zero-duration span |
| A4 | **pYIN + Krumhansl 重寫結果一致** | Python 版對照 5 首 | key 相同、range 頭尾音一致 |

### P0-B（Android 真機）｜4–7 人日

| # | 驗證 | 通過標準 |
|---|---|---|
| B1 | demucs.cpp arm64 真機跑一首 3:47 | 完成、peak RAM < 1.2GB、時間 ≤ 20 分鐘 |
| B2 | FFmpegKitNext（LGPL build）＋ libass 燒 ASS | 字幕正確（韓中 CJK 唔豆腐）、時間軸對 |
| B3 | MediaCodec 編碼 + MediaMuxer 封裝 | 1080p 輸出可播、bitrate 合理 |
| B4 | 16KB page 對齊檢查 | `zipalign -c -P 16` / NDK r28 編譯通過 |

### 決策規則

| 結果 | 行動 |
|---|---|
| A1–A4 全過 | 進入 P1（寫 app） |
| A3 不過（對齊精度） | 轉 wav2vec2 CTC + Viterbi；或加「每句手動微調」UI |
| A1 不過（demucs.cpp 品質） | 轉 sevagh/demucs.onnx（ONNX Runtime） |
| B1 太慢（> 40 分鐘） | 接受（速度唔係問題）或改 MDX 2-stem ONNX |

**注意：** B 部分需要一部 Android 手機（USB 調試）。

---

## 9. 路線圖（v1.1）

| Phase | 內容 | 人日 |
|---|---|---:|
| **P0** | 驗證（上節） | 10–15 |
| **P1** | 專案骨架、Compose、Room、`:worker` 進程、FGS、checkpoint 狀態機 | 12–15 |
| **P2** | 輸入 + 音訊抽取 + 重取樣 + VAD 整合 | 8–10 |
| **P3** | demucs.cpp 整合（arm64 + streaming + 進度） | 10–14 |
| **P4** | 對齊 + VAD 切段 + 手動微調 UI + ASS 生成 | 18–25 |
| **P5** | 渲染：libass + Signalsmith Stretch + MediaCodec | 12–15 |
| **P6** | 音域分析 + Library + 匯出 | 6–8 |
| **P7** | Play 合規：flavor 隔離、Asset Delivery、Data Safety、demo 素材、上架 | 10–12 |
| | **合計** | **86–114** |

---

## 10. 風險登記冊（v1.1）

| ID | 風險 | 影響 | 機率 | 緩解 / 後備 |
|---|---|---|---|---|
| R1 | **自動對齊精度不足**（無人手 #SILENCE） | 🔴 極高 | 中 | P0-A3 先驗；Silero VAD 切段；保留 ±0.2s 微調 UI；後備 wav2vec2 CTC |
| R2 | Qwen3-ForcedAligner 的 zero-duration span / 韓文歌唱表現差 | 🟠 中高 | 中 | P0-A3 實測；後處理最小字長；後備 CTC |
| R3 | demucs.cpp 真機速度過慢（首推 20–40 分鐘） | 🟡 低（速度唔係問題） | 中 | 接受；或改 demucs.onnx / MDX 2-stem |
| R4 | demucs.cpp 記憶體峰值（未改造前 ~1.5GB） | 🟠 中 | 中 | streaming I/O 改造（電報 §5.3） |
| R5 | Play 審核被拒（含下載殘留 / 文案） | 🔴 高 | 低 | 物理隔離 + 獨立 applicationId + 文案審查 |
| R6 | Play 新帳號 12 測試者 × 14 天 | 🟡 低（日曆） | 高 | 預早開帳號、找 12 位測試者 |
| R7 | FFmpegKitNext 建置鏈（Windows 主機） | 🟠 中 | 中 | WSL2/Docker 建置 |
| R8 | 16KB page 對齊 / targetSdk 36 | 🟠 中 | 中 | NDK r28+；CI 檢查 |
| R9 | 長跑被 OEM 殺後台 | 🟠 中 | 中 | FGS + BIND_IMPORTANT + 電池白名單引導 |
| R10 | 授權污染 | 🟡 低 | 低 | 全部 MIT/Apache/LGPL/ISC；CI 檢查依賴樹 |

---

## 11. 授權清單（定案）

| 元件 | 授權 | 分發影響 |
|---|---|---|
| demucs.cpp | MIT | ✅ |
| Qwen3-ForcedAligner-0.6B | Apache-2.0（**P0 核 LICENSE 檔**） | ✅ |
| Silero VAD | MIT | ✅ |
| Signalsmith Stretch | MIT | ✅ |
| libass | ISC | ✅ |
| FFmpeg（FFmpegKitNext，LGPL build，唔含 GPL 元件） | LGPL-2.1+ | 動態連結 + 提供源碼/替換途徑 |
| MediaCodec / MediaMuxer | Android 平台 | ✅ |
| KissFFT / PocketFFT | MIT / BSD | ✅ |
| Noto Sans CJK | SIL OFL 1.1 | ✅ |

**已排除：** x264（GPL）、rubberband（GPL）、Essentia（AGPL）、TarsosDSP（GPL）、whisper.cpp（唔再用）。

---

## 12. 驗收測試（5 首基準歌）

| # | 歌 | 覆蓋 |
|---|---|---|
| 1 | BOL4 — 나의 사춘기에게 (live) | intro、humming `#SILENCE`、重複行、韓中雙語 |
| 2 | IU — Give You My Heart | 韓中雙語、−2 key |
| 3 | 林志炫 — 故事還有呢 | 中文弱唱、長 intro |
| 4 | 純音樂（無人聲） | 無歌詞極端輸入 |
| 5 | 6 分鐘以上長歌 | 記憶體與穩定性 |

**判準：** 行數守恆；中位時間誤差 ≤0.3s；VAD 邊界 ±0.5s；分離相關係數 ≥0.99；輸出可播；檔名規則一致。

---

## 13. 待決（上架前）

| # | 問題 | 選項 |
|---|---|---|
| D1 | Play 開發者帳號用邊個 email / 公司？ | 需 LU 提供 |
| D2 | App 名稱／applicationId | 待定 |
| D3 | 12 位測試者名單（新帳號要求） | 待 LU 安排 |
| D4 | 測試用 Android 手機型號 | 需 LU 提供一部（P0-B） |
| D5 | 歌詞搜尋用 LRCLIB（開源免費）或其他？ | 建議 LRCLIB |

---

## 14. 參考文件

- v1.0：`KTV_Android_App_Plan_v1.0.md`
- 第一輪審核：`KTV_Android_App_Plan_v1.0_REVIEW_agy_carbon.md`
- 第二輪審核：`KTV_Android_App_Plan_v1.0_REVIEW2_agy_carbon.md`
- 核實記錄：`KTV_Android_App_Plan_VERIFY_20261214.md`
