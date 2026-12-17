# P1 Step 4a — 正式 App 骨架（2026-12-16）

新 project：`Desktop\KTV_Master_v2\android_app\`（package `com.ktv.app`）。

## 內容
- **雙 flavor**（Gradle `flavorDimensions "dist"`）：
  - `play` → applicationId `com.ktv.app`
  - `full` → applicationId `com.ktv.app.full`
  - `FlavorInfo`（src/play, src/full）`DIST` / `hasDownloader()`；暫無下載器依賴（placeholder）
- **ModelRepository**：`root(ctx)` = external files `models/`（debug）→ 否則 internal `files/models`；`alignDir()`、`fontsDir()`
  - layout：`models/{demucs.bin, align/{audio_encoder_q8.onnx, embed_tokens_q8.onnx, model_q8.onnx, mel_filters.bin, tok/*}, fonts/msjh.ttc}`
- **JobState**：`filesDir/jobs/<jobId>/state.json` 原子寫（tmp+rename）；stages：IMPORTED→AUDIO_EXTRACTED→SEPARATED→ALIGNED→RENDERED / FAILED
- **KtvPipeline**（`KTV_PIPE`）：source.mp4 → 44.1k wav → demucs (threads=1, exec) → amix+alimiter → voc16k → apad whole sec → align（job align dir、symlink models/tok/mel_filters、OnnxAligner）→ ASS（韓文 LTokenizer）→ **RenderStage**：
  - 1080p：`ass=...:fontsdir=...` 後 **`pad=1920:1088:0:0:black`**（唔用 scale）→ `h264_mediacodec -b:v 8M` → `-c copy -bsf:v h264_metadata=crop_right=0:crop_bottom=8` → 驗 dims==1920x1080 & frames>0
  - 16 對齊尺寸直接 mediacodec；唔過 → fallback `libopenh264 -b:v 4M`
- **JobOrchestrator / WorkerService**：FGS mediaProcessing + BIND_IMPORTANT + wake lock + unbind→onDestroy→50ms exit（同 Step 2 修法）；extras `job/input/lyrics/lang`
- **MainActivity**：Step 4a 為 debug 觸發（`am start --es job j3 --es input … --es lyrics … --es lang Korean`）；**Compose UI / SAF 未做（4b）**
- `android_app/app/build.gradle`：`packaging { jniLibs { useLegacyPackaging = true } }`；jniLibs 同 testapp（xmem / demucs / omp）

## Emulator 驗證（x86_64 API35）
- build：`app-play-debug.apk` 120.7 MB（`aapt2 dump badging` → package `com.ktv.app` v0.1.0 minSdk 29）✅
- 註：external files dir 若由 adb（shell）建立 → app uid **EACCES**（連 ls 都唔得）→ 用 `adb root` 把 models 放入 internal `files/models` 並 `chown 10208`（983 MB）
- j2（lyrics 引號被 adb shell 拆散 → 只收到「나의」）：derver ok → rows=1 → RENDERED
- **j3（正確引號 '나의 마음을 드려요 그대에게 받은 게 많아서'）**：
  - demucs exit 0 **197,279 ms**；align **11,317 ms**, **rows=9**；ass 648 B
  - render：`mc=true dims=0x0 want 1920x1080 frames=-1 good=false`（emulator 冇 HW encoder）→ **openh264 ok 374 frames 7,610,427 B** → done=true
  - state.json → **RENDERED**；align_out 9 words（나의 0–80 … 많아서 14480–15440）
  - ASS Dialogue：`0:00:00.00 → 0:00:15.44` 一行（lyrics 無 `\n`，單行）

## 未做 / 下一步（4b）
- Compose UI 4 頁 + SAF `OpenDocument` 匯入 + trans.txt 欄位
- 1088-pad→crop workaround **未喺真機 FTL 驗**（emulator 無 HW codec）
- flavor 隔離檢查（AAB 掃零 yt_dlp）、ModelRepository release/PAD 路徑
