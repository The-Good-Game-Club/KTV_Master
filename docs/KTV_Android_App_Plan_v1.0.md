# KTV Android App 開發計劃書

**版本：** v1.0
**日期：** 2026-12-11
**狀態：** 草案 — 待 LU 審閱及批准
**目標：** 開發一個 Android app，完全實現現時 Windows `KTV_Master_v2` 的全部功能與工作流程

---

## 0. 一頁摘要

| 項目 | 結論 |
|---|---|
| **建議架構** | 原生 App（Kotlin + Jetpack Compose）+ **可插拔人聲分離引擎** |
| **為何唔用容器（Termux/proot）做最終形態** | 安裝 4–6GB、Android 10+ `exec` 限制、無法上 Play Store；但可保留作 **parity 對照基準** |
| **最大風險** | **Demucs 冇成熟 Android port**（整個項目唯一冇現成方案嘅模組） |
| **時程估算** | 一人全職 **15–18 週**；用 CP agent 並行可壓到 **8–10 週**（含 review 與真機測試） |
| **工程量** | 約 **70–85 人日** |
| **最低裝置要求** | Snapdragon 8 Gen 2 / Dimensity 9200 或以上、8GB RAM、Android 13+、6GB 可用空間 |
| **需要 LU 決定** | 5 項（見 §12），最重要：**上唔上 Play Store**（決定授權策略與 targetSdk） |

---

## 1. 專案目標與成功標準

### 1.1 目標

在 Android 手機上，**離線**完成現時 PC 版的完整 KTV 流程：

```
YouTube 連結 → 下載 → 人聲分離 → 歌詞 → 強制對齊 → 字幕生成 → 燒錄 → 音域分析 → 入庫
```

無需 PC、無需網絡（下載階段除外）。

### 1.2 功能對等（Feature Parity）定義

App 必須在以下每一項達到與 PC 版相同或等效的行為：

| # | 功能 | 現時 PC 行為 | 驗收標準 |
|---|---|---|---|
| F1 | YouTube 下載 | yt-dlp，可選 1080p/2K/4K，含 1MB 限流 fallback | 同一 URL 得同一解析度影片 + 音軌 |
| F2 | 人聲分離 | Demucs `htdemucs`，4 stems，vocals + accompaniment | 分離品質主觀不低於 PC（AB 盲聽） |
| F3 | 歌詞輸入 | 手動 `lyrics_input.txt`，支援 `||` 雙語對照 | 可在 app 內編輯／貼上／自動搜尋 |
| F4 | `#SILENCE` | inline 指令切 block，和聲/間奏零字幕 | 語義、時間格式、fail 行為一致 |
| F5 | 強制對齊 | stable-whisper turbo，per-block，重對齊到原行 | 逐行時間與 PC 相差 ≤ 0.3s（5 首基準歌） |
| F6 | 字幕樣式 | ASS，`\K` 走色、`●●●` 倒數、雙行、8cs 收尾寬限 | 視覺等效（同字體、同大小、同色） |
| F7 | 預檢產物 | `karaoke.srt` + `karaoke_summary.txt` | 兩者都存在且可檢視 |
| F8 | 兩階段 checkpoint | `--align-only` → 驗證 → `--burn-only` | App 內「先對齊、後燒錄」流程 |
| F9 | 變 Key | rubberband，tempo 鎖 100% | 同一 N 半音輸出，音高正確、速度不變 |
| F10 | 解析度 | 1080p / 2K / 4K | 一致 |
| F11 | 音域／調性分析 | librosa：Krumhansl key + pYIN range | key ±1 半音內；range 頭尾音一致 |
| F12 | 檔名規則 | `{Artist}_{Song}_{pitch}_{Range}.mp4` | 完全一致 |
| F13 | 入庫（Music Bank） | 寫 `generate_bank.py` + 生成 canvas/HTML | App 內 library + 可匯出 HTML/CSV |
| F14 | 自動歸檔 | 複製到 iCloud `🎤🎤🎤\` | 複製到使用者選定雲端／本機資料夾 |

### 1.3 非目標（Non-goals）

- ❌ iOS 版本
- ❌ 雲端渲染（所有運算必須在裝置上完成）
- ❌ 多用戶 / 帳號系統
- ❌ 自動上架 YouTube 或任何內容發佈
- ❌ 影片剪輯（trim 片頭）— 列為 Phase 3 可選
- ❌ 即時 Karaoke（跟唱打分）— 不同產品

---

## 2. 現狀系統盤點

### 2.1 代碼結構

| 檔案 | 行數 | 職責 |
|---|---:|---|
| `KTV.py` | 1,616 | 主管線：下載、分離、對齊、字幕、燒錄、分析、入庫 |
| `KTV_GUI.py` | 264 | tkinter GUI（URL / mode / model / pitch / resolution / 輸出資料夾 / 歌詞 / log） |
| `analyze_song.py` | 191 | 調性（Krumhansl-Schmuckler）+ 音域（pYIN, C2–C6） |
| `run_ktv_clean.py` | 24 | 啟動器（剝離 Hermes venv 路徑） |
| `generate_bank.py` / `_html.py` | — | Music Bank canvas / HTML 生成 |

### 2.2 執行流程與實測耗時

基準：3:47 歌、i5-10400（6C/12T）、16GB、無可用 GPU

| # | 階段 | 實測 | 速度 | 佔比 |
|---|---|---:|---|---:|
| 1 | yt-dlp 下載 1080p + m4a | ~50s | 網絡限定 | 13% |
| 2 | **Demucs htdemucs 分離** | **147s** | **1.49x realtime** | 38% |
| 3 | **whisper turbo + 強制對齊** | **124s** | **1.46x realtime** | 32% |
| 4 | librosa key + range | 41s | — | 10% |
| 5 | x264 1080p 燒字幕 | 59s | 3.9x | 15% |
| | **合計** | **~6.5 分鐘** | | |

**記憶體實測：** Demucs 峰值 RSS **1.5GB**（分段處理，與歌曲長度基本無關）。

### 2.3 外部依賴

| 依賴 | 用途 | Android 替代方案 | 成熟度 |
|---|---|---|---|
| `yt-dlp` | 下載 | `youtubedl-android`（內嵌 Python runtime；0.18.x，社群維護 — 上工前先驗 release 狀態） | ✅ 高 |
| `torch` + `demucs` | 人聲分離 | ExecuTorch / ONNX（無官方 port） | ⚠️ **低** |
| `stable-ts` + `openai-whisper` | 強制對齊 | `whisper.cpp`（官方 Android JNI 範例）+ 自寫 DP | ⚠️ 中 |
| `librosa` | key / range 分析 | Essentia（PitchYinFFT）或 TarsosDSP + 自寫 chroma | ⚠️ 中 |
| `ffmpeg` (libass, x264, rubberband) | 燒字幕 / 變 Key | `FFmpegKitNext`（2026-07 原作者的官方延續版） | ✅ 高 |
| `soundfile` | WAV I/O | 原生 AudioTrack / wav 讀寫 | ✅ 高 |
| `pypinyin` | （備用）中文拼音 | 只在雙語顯示用，可省 | ✅ |
| `duckduckgo-search` / `youtube-transcript-api` | 歌詞自動抓取（Track B） | HTTP client + NetEase API | ✅ 高 |

### 2.4 輸出與資料流

```
輸入：YouTube URL + 歌詞（可選）+ pitch（可選）+ 解析度（可選）
      ↓
中間產物：video.mp4 / vocals.wav / accompaniment.wav / karaoke.ass / karaoke.srt / karaoke_summary.txt
      ↓
輸出：{Artist}_{Song}_{pitch}_{Range}.mp4
      ↓
歸檔：iCloud 🎤🎤🎤\ + Music Bank（canvas + HTML）
```

---

## 3. 需求規格

### 3.1 功能需求

| ID | 需求 | 優先級 |
|---|---|---|
| FR-01 | 從 YouTube app 分享連結直接開啟 KTV app（share intent） | P0 |
| FR-02 | 貼上 URL、抓取標題／時長／縮圖 | P0 |
| FR-03 | 解析度選擇（1080p / 1440p / 2160p） | P0 |
| FR-04 | 人聲分離（可切換引擎） | P0 |
| FR-05 | 歌詞：手動貼上／編輯／自動搜尋（NetEase） | P0 |
| FR-06 | 歌詞雙語 `||` 對照編輯器 | P0 |
| FR-07 | `#SILENCE` 視覺化編輯（波形上標記區段） | P1 |
| FR-08 | 對齊 → 顯示 SRT / timing summary 供檢查 | P0 |
| FR-09 | 確認後才燒錄（兩階段） | P0 |
| FR-10 | 變 Key（−12…+12 半音，tempo 不變） | P0 |
| FR-11 | 字幕樣式預覽 | P1 |
| FR-12 | 音域／調性分析並顯示 | P1 |
| FR-13 | 輸出：儲存到相簿／分享／自訂資料夾 | P0 |
| FR-14 | Library：歷史紀錄、搜尋、篩選、匯出 | P1 |
| FR-15 | 背景執行 + 進度通知 + 可取消 | P0 |
| FR-16 | 佇列（多首排隊） | P2 |
| FR-17 | 雲端同步（Google Drive / OneDrive / WebDAV / SMB） | P2 |
| FR-18 | 設定：預設解析度、預設模型、預設資料夾 | P1 |

### 3.2 非功能需求

| 類別 | 要求 |
|---|---|
| **效能** | 3:47 歌在 Snapdragon 8 Gen 3 上 **≤ 8 分鐘**完成全套（與 PC 相若或更快） |
| **記憶體** | 峰值 ≤ 3GB（避免 LMKD 殺進程） |
| **儲存** | 每首歌暫存 ≤ 1.5GB；峰值安裝 ≤ 2GB（模型另計 600MB–1.5GB） |
| **背景執行** | `mediaProcessing` foreground service（Android 14+ 上限 6 小時） |
| **離線** | 除下載與歌詞搜尋外，全程可離線 |
| **相容性** | minSdk 29（Android 10）；主測 Android 13–16 |
| **電量** | 單首歌可接受 5–10% 電量消耗；有省電提示 |

### 3.3 使用者流程對照

| 步驟 | 現時（PC） | Android |
|---|---|---|
| 1 | 喺 Telegram 講「KTV <link>」 | YouTube app → 分享 → KTV app |
| 2 | Hermes 搵歌詞寫入 txt | App 自動搜尋 → 揀版本 → 編輯 |
| 3 | 落 CLI 指令 | App 內表單 |
| 4 | 等 ~6.5 分鐘 | 前景通知顯示階段與進度 |
| 5 | 檢查 SRT | App 內時間軸檢視 |
| 6 | burn-only | 一按「燒錄」 |
| 7 | 手動 cp 去 iCloud | 自動存相簿 + 可選雲端 |
| 8 | 手動改 Music Bank | Library 自動記錄 |

---

## 4. 架構選型

### 4.1 三個方案比較

| 評估項 | **A. 容器（Termux/proot）** | **B. 全原生** | **C. 混合（建議）** |
|---|---|---|---|
| 功能對等速度 | ⭐⭐⭐⭐⭐ 幾乎零改寫 | ⭐⭐ 全部重寫 | ⭐⭐⭐⭐ |
| 安裝大小 | ❌ 4–6GB | ✅ ~250MB | ✅ ~400MB |
| 效能 | ⭐⭐ proot 開銷 + 只能 CPU | ⭐⭐⭐⭐⭐ NPU/硬件編碼 | ⭐⭐⭐⭐ |
| 可上 Play Store | ❌ 不可（需 targetSdk 28 保留 exec） | ✅ 可以 | ✅ 可以 |
| 穩定性 | ⭐⭐ Android 版本差異大 | ⭐⭐⭐⭐ | ⭐⭐⭐⭐ |
| 工程量 | ⭐⭐⭐⭐⭐ 最少 | ⭐⭐ 最多 | ⭐⭐⭐ |
| 風險 | 中（storage/exec/熱） | 高（Demucs） | 中（集中在 Demucs） |

### 4.2 建議架構：原生 App + 可插拔分離引擎

```
┌─────────────────────────────────────────────────────┐
│  UI (Jetpack Compose)                               │
│  Home / NewJob / LyricsEditor / Verify / Library    │
└──────────────────────┬──────────────────────────────┘
                       │ ViewModel + StateFlow
┌──────────────────────▼──────────────────────────────┐
│  JobOrchestrator (Foreground Service, mediaProcessing)│
│  階段機：DOWNLOAD → SEPARATE → ALIGN → VERIFY →     │
│          RENDER → ANALYZE → ARCHIVE                 │
└──┬────────┬──────────┬──────────┬──────────┬────────┘
   │        │          │          │          │
┌──▼──┐ ┌──▼────┐ ┌───▼────┐ ┌───▼───┐ ┌───▼─────┐
│Down-│ │Separa-│ │Align   │ │Subti- │ │Render   │
│load │ │tor    │ │(whisper│ │tle    │ │(ffmpeg +│
│     │ │(插件) │ │ .cpp)  │ │(ASS)  │ │MediaCodec)│
└─────┘ └───────┘ └────────┘ └───────┘ └─────────┘
   │        │          │          │          │
   └────────┴──────────┴──────────┴──────────┘
                       │
              ┌────────▼─────────┐
              │ Storage / Room   │
              │ MediaStore / SAF │
              └──────────────────┘
```

**分離引擎（Separator）設計為 interface：**

```kotlin
interface StemSeparator {
    val id: String                       // "demucs_executorch" | "mdx_onnx" | "off"
    val displayName: String
    suspend fun separate(input: File, out: File, onProgress: (Float) -> Unit): Stems
}
```

三個實作，P0 驗證後決定預設：

| 實作 | 品質 | 速度 | 風險 | 備註 |
|---|---|---|---|---|
| `DemucsExecuTorch` | ★★★★★（同 PC 一致） | 未知 | **高**（要驗證 export） | 首選，若 export 成功 |
| `MdxOnnx` | ★★★★ | 中 | 中 | UVR 生態成熟，ONNX 現成 |
| `NoSeparate` | ★（原聲） | 快 | 低 | 只做字幕，唔做人聲消除 |

### 4.3 為何唔建議「容器」做最終形態

1. **Android 10+ `exec` 限制（W^X）**：app 唔可以執行自己 data 目錄內嘅二進制。Termux 靠 `targetSdk 28` 繞過 → **無法上 Play Store**
2. **體積**：torch + Debian rootfs + 模型 = 4–6GB
3. **proot 開銷**：syscall 攔截，CPU-bound 任務慢 5–20%
4. **無 NPU**：只能純 CPU，白白浪費旗艦機算力

> **但容器仍然有價值：** 作為 **parity 對照基準**（golden reference）。開發期間用 proot 跑 PC 版 Python，輸出同原生版逐項比對，確保功能一致。

---

## 5. 模組設計

### 5.1 下載模組

- **方案：** `youtubedl-android`（內嵌 Python 3.14 runtime，2026 仍活躍）
- **要點：**
  - 沿用 PC 版格式選擇邏輯：`bestvideo[height<=N][ext=mp4]+bestaudio[ext=m4a]`
  - 必須實作 **`web_embedded` player client fallback**（2026-09 實測：默認 client 每個 URL 只放行 ~1MB，之後 403）
  - 下載到 app 私有 cache，完成後校驗時長（±1s）
- **風險：** YouTube 頻繁改版 → 需要定期更新 yt-dlp（可設計「更新 yt-dlp」按鈕）
- **法律：** 側載自用無問題；上架 Play 會違反政策

### 5.2 人聲分離模組 ⚠️ 最高風險

**現況：** Demucs `htdemucs`，4 stems，`split=True, overlap=0.25`，44.1kHz stereo，輸出 vocals + 其餘 stems 相加為 accompaniment。

**三條路徑（P0 逐一驗證）：**

**路徑 1 — ExecuTorch（首選）**
- 用 `torch.export` 將 htdemucs 導出 `.pte`
- 難點：Demucs 有 dynamic shape（歌曲長度）→ 需固定 segment（例如 7.8s × N）+ 外層拼接，正好對應現有 `split=True` 行為
- 執行：ExecuTorch Android AAR（Maven），XNNPACK（CPU）+ QNN（Snapdragon NPU）
- **驗證標準：** 同一段音頻，輸出與 PC 版相關係數 ≥ 0.99

**路徑 2 — ONNX MDX-Net（備選）**
- UVR 生態有現成 ONNX 模型（vocals/instrumental 2-stem）
- 品質：人聲分離主觀接近 htdemucs；但**只有 2 stems**，accompaniment = 原聲 − vocals（會有殘留）
- 執行：ONNX Runtime Mobile + QNN EP

**路徑 3 — 唔分離（保底）**
- `mode=lyrics_only`，直接用原聲燒字幕
- 保證 app 一定可用，只係冇人聲消除

**記憶體策略：** 分段處理（segment 7.8s，overlap 0.25），峰值控制在 2GB 內。

### 5.3 歌詞模組

| 子模組 | 實作 |
|---|---|
| 自動搜尋 | NetEase `cloudsearch` + `lyric` API（沿用 PC 邏輯，注意 API 已改 `ar`/`al` 欄位） |
| 繁簡轉換 | 內建對照表（OpenCC 精簡版） |
| 雙語編輯 | `Korean||中文` 語法高亮、行號、拖拽排序 |
| `#SILENCE` | 波形圖（解碼後 RMS）+ 手勢選區 → 生成 `#SILENCE m:ss-m:ss` |
| 匯入/匯出 | `.txt` / 剪貼簿 / 分享 |

**關鍵約束（來自 PC 實戰）：** 翻譯行**絕對不能**進入對齊器 — 只餵 `||` 前主行。

### 5.4 對齊模組

| 部分 | 方案 |
|---|---|
| 轉錄 | `whisper.cpp`（官方 Android JNI 範例），模型 `ggml-turbo`（q5 約 600MB）或 `ggml-small`（約 180MB，省空間） |
| Per-block | 沿用 `#SILENCE` 切 block，每 block 獨立轉錄 + offset 合併 |
| 對齊 DP | 將 stable-ts 的 `align()` 邏輯移植到 Kotlin（約 400–600 行）：warping + char-level timestamps |
| 重對齊到原行 | 移植 `_split_segments` / char-count mapping（**注意重複行會塌陷** — 需加入「行數守恆」檢查） |
| 預檢產物 | 生成 SRT + timing summary，App 內顯示 |

**驗收：** 5 首基準歌（含重複行、`#SILENCE`、雙語）逐行時間誤差 ≤ 0.3s。

### 5.5 字幕模組

移植 `_write_ass_from_alignment()`（約 160 行純邏輯）：

- `\K` 逐字走色（left-to-right sweep）
- `●●●` 倒數（`\fs128`）+ 字體大小還原
- 雙行 `\N` 分隔
- 最後一字留 8cs 寬限
- `display_start = max(prev_end, s − 2.0)`
- 輸出 `Dialogue` 行 + SRT + summary

**注意：** 現時 PC 版輸出 `{\\K}`（雙反斜線），libass 仍可解析（2026-09 實測確認）—— 移植時建議直接輸出單反斜線（更標準）。

### 5.6 渲染模組

| 功能 | 方案 |
|---|---|
| 燒字幕 | `FFmpegKitNext` + libass（`subtitles=...:original_size=WxH`） |
| 變 Key | `rubberband` filter（需自建 ffmpeg 加入 `--enable-librubberband`）或 SoundTouch（LGPL） |
| 影片編碼 | **MediaCodec 硬件 H.264**（快、省電、無 GPL 問題）；必要時 fallback x264 |
| 音頻 | AAC 256k（MediaCodec 或 ffmpeg） |
| 容器 | MP4（MediaMuxer 或 ffmpeg） |

### 5.7 音域分析模組

- 移植 `analyze_song.py`：Krumhansl-Schmuckler chroma + pYIN
- 建議：**Essentia**（C++，有 Android build，含 `PitchYinFFT` + `KeyExtractor`）
- 或簡化：只做 pitch histogram（快 10x，誤差 ±2 半音，可能足夠顯示用）

### 5.8 Library / Music Bank

- **Room DB：** song / artist / key / range / pitch / duration / file / created_at
- **UI：** 列表 + 搜尋 + 按 range 散點圖（複刻 Music Bank canvas 概念）
- **匯出：** HTML（自帶搜尋）+ CSV
- **取代 iCloud：** SAF 選資料夾（Google Drive / OneDrive 由系統 provider 處理）

### 5.9 儲存與同步

| 用途 | 方案 |
|---|---|
| 中間檔 | app cache（可清理） |
| 完成品 | `MediaStore.Video`（Movies/KTV/） |
| 雲端 | SAF tree URI（Google Drive / OneDrive / WebDAV app） |
| 模型 | app filesDir 或可移至 SD |

### 5.10 任務服務

- `ForegroundService` + `foregroundServiceType="mediaProcessing"`（Android 14+ 上限 6 小時）
- 通知：階段名 + 進度 + ETA + 取消
- 喚醒鎖：`PARTIAL_WAKE_LOCK`
- 失敗恢復：每階段 checkpoint（對應現有 `--align-only` / `--burn-only`）

---

## 6. 分階段路線圖

### Phase 0 — 技術驗證（Spike）｜5–8 人日

> **目的：用數據決定架構，唔好靠估。**

| Spike | 內容 | 通過標準 |
|---|---|---|
| S1 | ExecuTorch 導出 htdemucs + Android 執行 | 輸出與 PC 相關係數 ≥ 0.99，單首 ≤ 5 分鐘 |
| S2 | ONNX MDX-Net 在 Android 執行 | 可跑通，品質主觀可接受 |
| S3 | whisper.cpp 在目標機轉錄 3:47 音頻 | ≤ 60s，韓文辨識正確率可接受 |
| S4 | FFmpegKitNext + libass 燒 ASS | 字幕正確渲染，時間軸對 |
| S5 | proot Debian + PC 版 Python 跑通 | 作為 golden reference 可用 |

**決策點：** S1 過 → 走路徑 1；S1 失敗 S2 過 → 路徑 2；兩者皆失敗 → 路徑 3 + 保留「接 PC」選項。

### Phase 1 — App 骨架｜10 人日

- Compose 專案、Navigation、主題（黑底）
- Room schema、Repository
- Foreground service 骨架 + 階段機
- 下載模組（youtubedl-android）+ 進度
- **里程碑：可以下載一條片並顯示標題／縮圖／時長**

### Phase 2 — 歌詞與對齊｜15 人日

- 歌詞編輯器（雙語、行號、`#SILENCE`）
- NetEase 搜尋
- whisper.cpp JNI 封裝
- 對齊 DP 移植 + 重對齊到原行
- SRT / summary 預檢畫面
- **里程碑：給定歌詞，可在手機上產生正確 timing 的 SRT**

### Phase 3 — 分離與渲染｜15–20 人日

- 分離引擎（Phase 0 選定者）
- ASS 生成移植
- FFmpegKitNext 燒錄 + 變 Key
- MediaCodec 輸出
- 兩階段 checkpoint 流程
- **里程碑：一條完整 KTV 影片在手機上產出，與 PC 版 AB 對比合格**

### Phase 4 — 分析、Library、同步｜10 人日

- 音域／調性分析
- Library UI + 匯出
- SAF 存檔 / 雲端
- 檔名規則
- **里程碑：完整流程 + 入庫 + 歸檔**

### Phase 5 — 打磨與真機驗證｜8–10 人日

- 錯誤處理、重試、極端輸入（超長歌、無人聲、純音樂）
- 真機矩陣測試（3 部不同 SoC）
- 效能調優（執行緒數、segment 大小、熱管理）
- Parity 測試報告
- **里程碑：5 首基準歌全部通過驗收**

### 總時程

| 階段 | 人日 | 日曆（單人） | 日曆（CP 並行） |
|---|---:|---|---|
| P0 Spike | 5–8 | 1.5–2 週 | 1 週 |
| P1 骨架 | 10 | 2 週 | 1.5 週 |
| P2 歌詞+對齊 | 15 | 3 週 | 2 週 |
| P3 分離+渲染 | 15–20 | 3–4 週 | 2.5 週 |
| P4 分析+Library | 10 | 2 週 | 1.5 週 |
| P5 打磨+驗證 | 8–10 | 2 週 | 1.5 週 |
| **合計** | **63–83** | **13–15 週** | **8–10 週** |

---

## 7. 風險登記冊

| ID | 風險 | 影響 | 機率 | 緩解 | 觸發後備案 |
|---|---|---|---|---|---|
| R1 | **Demucs 無法導出／太慢** | 🔴 極高（核心功能） | 中高 | P0 先驗證；分段固定 shape；XNNPACK + QNN | 改用 MDX-Net ONNX；或明示「PC 分離」可選模式 |
| R2 | rubberband 授權（GPL） | 🟠 中（若公開發佈） | 高 | 自建 ffmpeg 時可選；或改用 SoundTouch（LGPL） | 只支援 ±0 或提示音質差異 |
| R3 | 長跑熱 throttling | 🟠 中 | 高 | 進度顯示、可暫停、建議散熱 | 分階段（先對齊、隔一陣再燒錄） |
| R4 | Android 版本差異（FGS、儲存） | 🟠 中 | 中 | minSdk 29，主測 13–16 | 降級為 WorkManager + 前景提示 |
| R5 | 對齊 DP 移植後 parity 不足 | 🟠 中 | 中 | 用 5 首基準歌逐行對比 | 保留「手動微調時間」UI |
| R6 | yt-dlp 被 YouTube 改版打死 | 🟡 低中 | 高（週期性） | 內建更新按鈕 | 允許匯入本機檔案 |
| R7 | 上架政策（YouTube 下載） | 🟠 中 | 高 | 側載自用 | 不上架 |
| R8 | 授權污染（x264 GPL） | 🟠 中 | 中 | 用 MediaCodec 硬件編碼 | 若需 x264，App 需 GPL 開源 |

---

## 8. 測試與驗收

### 8.1 Parity 測試協議

**基準歌 5 首（覆蓋所有邊界）：**

| # | 歌曲 | 覆蓋場景 |
|---|---|---|
| 1 | BOL4 — 나의 사춘기에게 (live) | intro、humming 段 `#SILENCE`、重複行（어떡해 ×4、얼마나 ×3）、韓中雙語 |
| 2 | IU — Give You My Heart | 短 intro、韓中雙語、`-2` 變 Key |
| 3 | 林志炫 — 故事還有呢 | 中文弱唱段（已知對齊難）、長 intro |
| 4 | 一首純音樂（無人聲） | 極端輸入：無歌詞 |
| 5 | 一首 6 分鐘以上長歌 | 記憶體與穩定性 |

**對比方法：**

| 指標 | 方法 | 通過標準 |
|---|---|---|
| 字幕時間 | 逐行比對 `karaoke_summary.txt` | 每行 start/end 差 ≤ 0.3s |
| 行數 | 行數 == 歌詞行數 | 完全一致 |
| 分離品質 | AB 盲聽（LU 主觀） | 「唔差過 PC」 |
| 影片輸出 | ffprobe（解析度/時長/編碼） | 一致 |
| 檔名 | 字串比對 | 完全一致 |
| Key/Range | 比對字串 | key 相同、range 頭尾音相同 |

### 8.2 效能基準（目標機：SD 8 Gen 3 / 12GB）

| 階段 | PC | Android 目標 |
|---|---:|---:|
| 下載 | 50s | ≤ 90s |
| 分離 | 147s | ≤ 180s |
| 對齊 | 124s | ≤ 90s |
| 分析 | 41s | ≤ 40s |
| 燒錄 | 59s | ≤ 60s |
| **合計** | **~6.5 min** | **≤ 8 min** |

### 8.3 真機矩陣

| 裝置 | SoC | RAM | Android |
|---|---|---|---|
| 主力測試機 | Snapdragon 8 Gen 3 | 12GB | 15 |
| 次級 | Dimensity 9300 | 12GB | 14 |
| 低階 | Snapdragon 778G | 8GB | 13 |

---

## 9. 工程量明細（WBS）

| 模組 | 人日 |
|---|---:|
| 專案骨架 / CI / 建置 | 4 |
| 下載（youtubedl-android + fallback） | 5 |
| 分離引擎（含 P0 驗證後的整合） | 15 |
| 歌詞（搜尋/編輯/#SILENCE/繁簡） | 8 |
| 對齊（JNI + DP 移植 + 重對齊） | 12 |
| 字幕（ASS/SRT） | 5 |
| 渲染（字幕燒錄 + 編碼 + 變 Key） | 8 |
| 音域分析 | 4 |
| Library + 匯出 | 5 |
| 儲存/SAF/雲端 | 4 |
| 任務服務 / 進度 / 恢復 | 5 |
| 測試 / parity / 真機 | 10 |
| 文件 / 教學 | 3 |
| **合計** | **88 人日** |

> 88 人日為含 buffer 的估計（±20%）。

---

## 10. 法務與授權

| 元件 | 授權 | 影響 |
|---|---|---|
| FFmpeg | LGPL 2.1+（若含 x264/rubberband 則 GPL） | 分發需注意 |
| libass | ISC | ✅ 無問題 |
| **x264** | **GPL-2.0** | ⚠️ 用了就整個 app 要 GPL；建議改 MediaCodec |
| **rubberband** | **GPL-2.0** | ⚠️ 同上；建議 SoundTouch（LGPL） |
| Demucs | MIT | ✅ |
| whisper.cpp | MIT | ✅ |
| yt-dlp | Unlicense | ✅ |
| ExecuTorch | BSD-3 | ✅ |

**建議：**
- 自用側載 → 無需理會（但下載 YouTube 仍有 ToS 風險）
- 若分發給朋友 → 用 MediaCodec + SoundTouch，避免 GPL 傳染；或整個 app 開源

---

## 11. 範圍外（明確不做）

- iOS / iPad 版本
- 雲端渲染或帳號系統
- 自動上傳／發佈到任何平台
- 即時跟唱、評分
- 影片剪輯（Phase 3 之後再議）
- 多語言 UI（先做中文 + 英文）

---

## 12. 待 LU 決定（5 項）

| # | 問題 | 選項 | 影響 |
|---|---|---|---|
| **D1** | **要唔要上 Play Store？** | (a) 只側載自用 (b) 上架 | 決定 targetSdk、授權策略、能否用 x264/rubberband |
| **D2** | 分離品質 vs 速度？ | (a) 一定要 Demucs 級 (b) 可接受 MDX 級 (c) 可以唔分離 | 決定 R1 風險處理 |
| **D3** | 要唔要保留「接 PC」選項？ | (a) 純手機 (b) 手機優先，可選 PC offload | 影響架構複雜度 |
| **D4** | 目標手機係邊部？ | 型號 | 決定效能基準與測試矩陣 |
| **D5** | 要唔要 Phase 0 先做？（建議要） | (a) 先做 Spike (b) 直接開發 | 避免白做 2 個月 |

---

## 13. 附錄：Phase 0 驗證清單（可直接執行）

### S1 — ExecuTorch Demucs

> ⚠️ ExecuTorch **冇現成 htdemucs 導出工具**，要自己寫 wrapper（呢個就係 R1 風險所在）。

```python
# 1. 自寫 fixed-shape wrapper（參考 executorch/examples 內其他模型嘅 export 模式）
#    Demucs 原版是 dynamic length → 固定 segment = 7.8s @ 44.1kHz stereo
class SegmentWrapper(torch.nn.Module):
    def __init__(self, model): super().__init__(); self.m = model
    def forward(self, x):                      # x: [1, 2, 7.8*sr]
        return self.m(x)[0]                    # [4, 2, 7.8*sr]

# 2. torch.export + XNNPACK partition → .pte
# 3. adb push .pte → Android AAR 載入 → 逐 segment 跑，外層按 overlap 0.25 拼接
```

**通過：** 相關係數 ≥ 0.99（vs PC 輸出）；單 segment ≤ 12s（目標機）；整套 3:47 歌 ≤ 5 分鐘。

### S2 — ONNX MDX

```bash
# PC 先驗模型可載入
python -c "import onnxruntime as ort; ort.InferenceSession('mdx.onnx', providers=['CPUExecutionProvider'])"
# Android：ONNX Runtime Mobile + QNN EP，量 wall time
```

### S3 — whisper.cpp

```bash
git clone https://github.com/ggml-org/whisper.cpp
# 用 Android Studio 開 examples/whisper.android（NDK build，官方範例）
# 餵 3:47 韓文音頻，量 wall time + 目視檢查韓文逐字正確率
```

### S4 — FFmpegKitNext + libass

```bash
# 建置含 libass 的 AAR（FFmpegKitNext 是 source-only，要自己編）
# 燒一個現成 .ass 到 10s 片段，檢查字幕位置／時間／字型
```

### S5 — proot golden reference

```bash
pkg install proot-distro
proot-distro install debian
proot-distro login debian -- apt install python3 python3-pip ffmpeg
pip install torch --index-url https://download.pytorch.org/whl/cpu
pip install demucs stable-whisper
# 跑一首歌，記錄 realtime factor
```

---

## 14. 下一步

1. LU 審閱本計劃，回覆 §12 的 5 項決定
2. 批准 Phase 0（Spike）→ 出 Execution Envelope → 開工驗證
3. Phase 0 報告（含實測數據）→ 再決定是否進入 Phase 1

> **建議：** 唔好跳過 Phase 0。Demucs（R1）係整個項目唯一冇現成答案嘅環節；用 1–2 週驗證，好過花 2 個月後發現要推倒重來。

---

*文件位置：`C:\Users\user\Desktop\KTV_Master_v2\docs\KTV_Android_App_Plan_v1.0.md`*
