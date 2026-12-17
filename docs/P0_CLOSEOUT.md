# P0 收工總結（KTV Android App）

**日期：** 2026-12-16
**範圍：** P0 驗證（P0-A PC；P0-B Android 模擬器）
**詳細報告：** `P0A_REPORT.md`、`P0B_REPORT.md`、`P0_REVIEW_agy_carbon.md`、`P0B_EMULATOR_RESEARCH_agy.md`
**裁定：GO**（有條件；見「未解」）

---

## 1. 三項核心假設結果

| 假設 | 結果 | 判定 |
|---|---|---|
| `demucs.cpp` 品質同 PC 版一致 | corr 0.9958 / 0.9940；SI-SDR 20.7 / 19.2 dB | ✅ PASS |
| 對齊（無人手 #SILENCE）可到 ±0.3s | Qwen3-ForcedAligner block median 0.95s（全曲 23.6s）| ⚠️ 未達 |

LU 2026-12-15 裁定：**接受**，加「事後 AI 檢測＋手動 ±0.2s 微調」

| 手機端可行性 | 結果 |
|---|---|
| 16KB page 對齊（arm64 + x86_64 NDK build）| ✅ `Alignment: 16384` 全部 20 個 .so |
| libass 韓中字幕渲染 | ✅ 抽 frame 視覺驗證（走色正常、無豆腐、字型 fallback 正常）|
| 軟件 H.264 備用編碼（libopenh264）| ✅ h264 1280×720 89 frames |
| `:worker` + `BIND_IMPORTANT` | ✅ worker pid 出現、oom_score_adj=0 |
| 真機 MediaCodec（硬件編碼）| ✅ **FTL 真機**（Nothing Phone 4a · Android 36）：`c2.qti.avc.encoder` → 89 frames / 2.97 s / 475 KB（同 openh264、mpeg4 對照一致）｜2026-12-16 |

---

## 2. 已定案技術棧（v1.1）

- 輸入：SAF / share intent（**唔做 App 內 YouTube 下載** → Play 合規）
- 分離：`sevagh/demucs.cpp`（MIT）＋ NDK（1 thread = ~2.2GB RSS floor；6 threads ~3-4GB）
- 對齊：`Qwen3-ForcedAligner-0.6B`（Apache-2.0，11 語種）＋ `Silero VAD`（MIT）切段
- 字幕：自寫 ASS + **libass**（FFmpegKitNext LGPL build，已建 9.0.2 AAR）
- 變 Key：`Signalsmith Stretch`（MIT）
- 編碼：MediaCodec（真機）／**libopenh264**（軟件後備，BSD）
- 音域：自寫 pYIN + Krumhansl（待改進）
- 打包：Play Asset Delivery（模型）＋ CC0 demo

---

## 3. 未解項目（帶入 P1/P4）

| # | 問題 | 現況 | 可能解法 |
|---|---|---|---|
| U1 | **純文字歌詞 → VAD block 自動對應** | 兩個方法失敗：全曲粗對齊 23%、按音節比例 17% | (a) LRC 時間軸 (b) whisper.cpp GBNF grammar (c) 局部迭代 |
| U2 | 全曲對齊誤差 23.6s | block-wise 0.95s 較好 | 用 U1 的方法切 block |
| U3 | numpy chroma key 唔對（G# vs D#）| 屬調（五度）混淆 | CQT/Goertzel + log 壓縮 |
| U4 | ~~真機 MediaCodec~~ | ✅ **已驗**（FTL 2026-12-16，見 `P0B_REPORT.md` §6.9）| — |
| U5 | `:worker` exit 後被 activity 重新 bind 無限重啟 | 已觀察 | `stopSelf()` + `unbindService` 設計 |
| U6 | 模擬器 direct buffer 100MB 就 OOM | 已觀察 | 待查（或真機再驗）|
| U7 | 速度：demucs.cpp 1 thread 2.2GB / 6 thread 3-4GB；PC 21 分鐘/首 | 已量 | 接受（速度唔係問題）或評估 demucs.onnx |

---

## 4. P0 交付物索引

- 計劃書：`KTV_Android_App_Plan_v1.1.md`
- 審核：`KTV_Android_App_Plan_v1.0_REVIEW_agy_carbon.md`、`..._REVIEW2_...`、`P0_REVIEW_agy_carbon.md`、`P0B_EMULATOR_RESEARCH_agy.md`
- 核實：`KTV_Android_App_Plan_VERIFY_20261214.md`
- 報告：`P0A_REPORT.md`、`P0B_REPORT.md`
- 原型：`prototype\p0\`（PC 測試）、`prototype\p0b\`（Android SDK/emulator/AAR/APK/測試腳本）
- AAR：`prototype\p0b\ffmpeg-kit-next-9.0.2.aar`
- APK：`prototype\p0b\app-debug.apk`


---

## 5. AGY 進度審閱要點（2026-12-16，全文見 `P0_PROGRESS_REVIEW_agy_carbon.md`）

**判定：進度 ≈80% 合乎計劃，但 P0 漏咗兩項 Android 端未驗黑盒**

1. 🔴 **Qwen3-ForcedAligner 從未喺 Android 驗**：PC 只用 Python/PyTorch 跑；Android 要 `onnxruntime-android` 自寫 mel 前端／BPE／時間槽解碼，真機 RAM（估 1.5–2.2GB）同體積未知。
2. 🟠 **demucs.cpp JNI + libomp 未喺真機 ARM64 跑 2.2GB 峰值**：模擬器只用 adb shell CLI；FTL 只跑 3 秒 MediaCodec。

**要即刻修正：**
- U1+U2 係產品死結：0.95s median 前提係人手切 4 block；U1 失敗（23%/17%）退全曲 → 23.6s + 62% zero。→ 用 `.lrc`（LRCLIB.net）行級時間；純 txt 用「15 秒點 3 下」人工切段；加 timestamp sanitizer（end<=start 插值）；加 Tap-to-Sync。
- U5 正統修法：**主進程 ForegroundService** bind `:worker`（唔可以 Activity bind）→ unbind → onDestroy → 延遲 50ms exitProcess(0)。
- U6 係測試擺烏龍：`ByteBuffer.allocateDirect` 計入 ART Java heap 上限（256–512MB）；JNI C++ `malloc`/Eigen 唔受限 → 用 C++ malloc 重測即可銷案。
- MediaCodec 單機風險：scale even + `format=nv12`；FFprobe 驗 frames≥95% 且 size>50KB，唔過自動 fallback `libopenh264`。
- libass 要補韓文測試（`나의 사춘기에게`）—— 之前只驗中文。
- U3：限 65–523Hz + CQT 36-bin + log1p，半日可修。

**完成度：≈14%**（全案 ~95–105 人日；已完成 ~13–15 人日淨基建排雷）

**P1 建議次序：** ①Aligner ONNX on Android（3–4d）→ ②FGS + worker 生命週期（3d）→ ③全鏈路 15s 冒煙 APK 上真機（3–4d）→ ④Compose UI + SAF + 雙 flavor（4–5d）

**其他：** 備份 29.7MB AAR + build script + hash；試 demucs.onnx via ORT（壓 RAM/時間、避 mediaProcessing 6h/day 上限）；買平價二手真機做長跑（FTL 單次 timeout 15–30 分鐘）。
