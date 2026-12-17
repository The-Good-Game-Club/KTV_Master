# P0-B 報告（Android 模擬器路線）— 進行中

**日期：** 2026-12-15
**環境：** Windows i5-10400 / 16GB / 無 CUDA；Android SDK 裝在 `C:\Android`

---

## 1. 模擬器環境（已建成）

| 項目 | 內容 |
|---|---|
| cmdline-tools | 19.0（`C:\Android\cmdline-tools\latest`）|
| 套件 | platform-tools、platforms;android-36、build-tools;36.0.0、ndk;28.2.13676358、emulator 37.3.10、system-images;android-35;google_apis_ps16k;x86_64 |
| AVD | `ktv_ps16k`（pixel_7）|
| 啟動命令 | `emulator -avd ktv_ps16k -memory 4096 -cores 4 -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot` |
| 實測 | ✅ Android 15 / x86_64 / **`getconf PAGE_SIZE` = 16384（16KB）** |

---

## 2. demucs.cpp Android 交叉編譯（NDK 28.2）

| 項目 | 結果 |
|---|---|
| x86_64 Android ELF | ✅ `demucs.cpp.main` 等 6 個可執行檔 |
| arm64-v8a Android ELF | ✅ `EM_AARCH64` |
| **16KB page 對齊** | ✅ `llvm-readobj -l` → `Alignment: 16384`（x86_64 及 arm64 都 PASS）|
| 執行時須知 | 要 push NDK 嘅 `libomp.so` 並設 `LD_LIBRARY_PATH`（否則 `CANNOT LINK: library libomp.so not found`）|

---

## 3. Emulator 實跑（x86_64）

| 項目 | 結果 |
|---|---|
| 輸入 | 15s clip（44.1k stereo）|
| 執行 | `adb shell` → `./demucs.cpp.main model clip15.wav out15` |
| **時間** | **206.2s**（≈13.7x realtime，emulator 4 cores）|
| 產出 | target_0..3 wav ✅ |
| 對照 host 單線程 | 160.4s（emulator 慢約 1.3x）|

---

## 4. ⚠️ 記憶體真相（推翻「streaming → <900MB」假設）

| 設定 | Clip | 時間 | Peak RSS |
|---|---|---|---|
| 1 thread (`demucs.cpp.main`) | 15s | 160.4s | **2197 MB** |
| 1 thread | 60s | 469.9s | **2339 MB** |
| 6 threads (`demucs_mt`) | 327.6s | 1257s (20m57) | ~3.0–4.1 GB |
| 2 threads | 60s | 371.2s | **3667 MB** |

**結論：**
- 1 thread 嘅 peak **同 clip 長度無關**（15s vs 60s 都 ~2.2–2.3GB）
- → 峰值係**模型單 segment 嘅 activation 記憶體**，唔係 thread 數乘出來
- → **streaming I/O 改造唔會將峰值降到 <900MB**（AGY 原假設錯）
- 實測選項：threads 越少記憶體越省（1 thread 2.2GB、6 threads 3–4GB），但時間越慢

---

## 5. 未做 / 下一步

- [x] 2 threads 量測：371.2s / **3667MB**（比 1 thread 更高，證實 thread 會放大 peak）
- [ ] APK 級測試：libass 字幕燒錄（FFmpegKitNext 需自建，可能要 WSL/Linux）、MediaCodec 流程、`:worker` + `BIND_IMPORTANT` 回收
- [ ] 真機專屬項目（thermal / NEON / 硬件 codec）→ 建議 Firebase Test Lab 免費真機

---

## 6. APK 級實測（2026-12-16，模擬器 Android 15 / x86_64 / 16KB）

### 6.1 建置
- FFmpegKitNext 9.0.2 AAR（`--enable-lib-libass --enable-lib-freetype --enable-lib-harfbuzz --enable-lib-fribidi --enable-lib-fontconfig --enable-lib-android-media-codec`，**無 GPL**）
- **全部 20 個 `.so` 16KB 對齊 PASS**（`llvm-readobj`：`Alignment: 16384`，零 `4096`）
- 測試 APK：`prototype\p0bpp-debug.apk`（33MB，minSdk 29 / targetSdk 36）

### 6.2 Test A — libass 字幕燒錄（mpeg4 軟編碼）
- 命令：`-vf subtitles=...:fontsdir=...` + `-c:v mpeg4 -q:v 3`
- **rc=0 / 300 frames / 3.16MB / 10.04s**
- libass **0.17.4**、FriBidi 1.0.16、HarfBuzz 14.2.1
- **fontselect: Microsoft JhengHei → MicrosoftJhengHeiRegular**（由 `fontsdir` 載入 `msjh.ttc`）
- 韓文字符不在 msjh → **自動 fallback 到 `/system/fonts/NotoSansCJK-Regular.ttc`**
- **視覺驗證（抽 frame）**：
  - t=2s：`你好世界`（中文）✅ 走色 白→金、無豆腐
  - t=6s：`안녕하세요`（韓文）✅ 走色 白→金、無豆腐

### 6.3 Test B — MediaCodec 硬件編碼
- `-c:v h264_mediacodec -pix_fmt nv12 -b:v 8M`
- **rc=1（失敗）**：`Error submitting video frame to the encoder` / `error code -11 (Try again)` / `video:0KiB`
- ⚠️ 已知模擬器軟件 codec 限制（AGY 預先警告過）→ **必須真機驗**（Firebase Test Lab / Samsung RTL）
- ⚠️ 注意：早前同一命令在 emulator 曾回 **rc=0 但 video:0KiB**（靜默無畫面）→ 驗收必須檢查 frame count，不可只看 return code

### 6.4 未做
- [ ] `:worker` 進程 + `BIND_IMPORTANT`（`oom_score_adj ≤ 200`）+ 退出後 meminfo
- [ ] 真機 MediaCodec 硬件路徑

### 6.5 MediaCodec 深入測試（cmds.txt matrix，2026-12-16）

| # | 設定 | rc | 輸出 | 判定 |
|---|---|---|---:|---|
| 1 | `-encoders` 列表 | 0 | — | 只列出 software encoders |
| 2 | `h264_mediacodec` + `-pix_fmt nv12` @720p | 1 | 317B | ❌ 失敗（Error submitting video frame -11）|
| 3 | `h264_mediacodec` + `-pix_fmt yuv420p` @720p | 0 | **317B** | ⚠️ **rc=0 但零 frame（空容器）** |
| 4 | `h264_mediacodec` baseline @360p nv12 | 0 | **317B** | ⚠️ 同上 |
| 5 | `h264_mediacodec` 無指定 pix_fmt | 0 | **317B** | ⚠️ 同上 |
| 6 | `mpeg4_mediacodec` | 1 | 0B | ❌ 不支援 |
| 7 | `mpeg4`（純軟件，對照組）| 0 | **784KB** | ✅ 有真實畫面 |

**結論：**
- 模擬器只有 `c2.android.*` 軟件 codec，冇硬件 encoder
- **`h264_mediacodec` 在模擬器上唔可用**：一係 rc=1，一係 rc=0 但輸出 0 frame（317B 空 MP4）
- ⚠️ **驗收鐵律：MediaCodec 路徑一定要檢查 frame count / 檔案大小，唔可以只信 return code**
- → 硬件編碼必須真機驗（Firebase Test Lab 免費層／Samsung RTL／日後實機）

### 6.6 建議：加 software encoder 後備（openh264）
- 現時無 GPL 的 H.264 軟件編碼器：FFmpegKitNext 可加 `--enable-lib-openh264`（BSD）
- 好處：MediaCodec 失敗時可 fallback（Play 合規、無 GPL）
- 或在 v1 直接只用 MediaCodec，失敗即報錯（視 LU 決定）

### 6.7 openh264（軟件 H.264 後備）— 2026-12-16 加建測試

- FFmpegKitNext 加 `--enable-lib-openh264` 重建（約 40 分鐘）→ AAR 9.0.2 (29.7MB)
- 測試命令：`-c:v libopenh264 -b:v 4M`
- **rc=0、輸出 o7 970KB / o8 1.06MB、h264 1280×720、89 frames、2.97s** ✅
- 抽 frame 視覺驗證：`你好世界` 字幕正常、白→金走色、無豆腐 ✅
- → **建議：v1 app 軟件編碼後備用 libopenh264（BSD、Play 合規），MediaCodec 失敗時 fallback**

### 6.8 `:worker` 進程 + BIND_IMPORTANT — 2026-12-16

- Manifest 加 `WorkerService` `android:process=":worker"`；MainActivity `bindService(..., BIND_AUTO_CREATE | BIND_IMPORTANT)`
- 實測：`pidof com.ktv.p0b:worker` → 有 worker 進程；`/proc/<pid>/oom_score_adj` = **0**（低 = 高優先）
- ⚠️ 觀察到兩個問題：
  1. `ByteBuffer.allocateDirect(100MB)` ×6 在第 2 個 bid 就 OOM（只做到 100MB）→ 模擬器 direct buffer 限制（待查）
  2. worker `killProcess(myPid)` 後 activity 仍 bound → **service 即刻被重新創建（無限重啟）** → 生產設計要避免：worker exit 前要 `stopSelf()` + activity `unbindService`，或者用唔系 bind 的 one-shot 流程
- → 結論：BIND_IMPORTANT 令 oom_score_adj 有效；但「worker exit + bound activity」會造成 restart loop，必須處理


## 6.9 Firebase Test Lab 真機驗證（2026-12-16）

環境：GCP project `ktv-p0b-20261216`（**無 billing**，Spark 免費層；只啟用 Cloud Testing API）；`gcloud firebase test android run --type robo`，裝置 **Nothing Phone (4a) / Frogger · Android 36 · en · portrait**。
（另一條 OnePlus 11 CPH2449 · Android 14 matrix `matrix-3quto0buzdtwx` 一直 PENDING >40min，未執行；不影響結論。）

APK：`app-debug.apk`（35,056,721 B）。測試輸入 in.mp4 + test.ass 已內嵌 assets，App 啟動時複製入 `getExternalFilesDir()` 後自動執行 cmds。

真機 logcat（`gs://test-lab-0ivvtak9iy5vq-kht611dvp2i4m/2026-12-16_13:48:22.451060_lVrb/Frogger-36-en-portrait/logcat`）：

| cmd | 設定 | rc | 輸出 bytes | duration | frames | 解像度 | codec |
|---|---|---|---|---|---|---|---|
| cmd1 | h264_mediacodec -b:v 8M + 字幕 | 0 | 475,238 | 2.9696 s | 89 | 1280x720 | h264 |
| cmd2 | libopenh264 -b:v 4M + 字幕 | 0 | 971,828 | 2.9696 s | 89 | 1280x720 | h264 |
| cmd3 | mpeg4 -q:v 3 + 字幕 | 0 | 786,902 | 2.9696 s | 89 | 1280x720 | mpeg4 |

- frames/duration 由 App 內 `FFprobeKit.getMediaInformation()` 量度（log tag `FTLPRB`）。
- logcat 見 `allocate(c2.qti.avc.encoder)` → **Qualcomm 硬件 encoder** 真正被使用。
- 對照模擬器（MediaCodec 317 B / 0 frame，只有 c2.android.* software codec）：真機硬件 encoder 正常，兩者唔矛盾。
- 結論：**MediaCodec 硬件編碼在真實 Android 裝置可行**；libopenh264 保留作軟件 fallback。
