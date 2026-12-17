# P1 Step 5 — FTL ARM64 真機終極復測（PASS）（2026-12-17）

## 設備／版本
- FTL device: **Frogger-36-en-portrait**（Nothing Phone 4a, Android 16, arm64）
- 測試 APK：`android_app/ftl_build/app-play-debug.apk` 900,494,333 B（`-PembedModels` 用 `android_app/ftl_assets`，hardlink 981.8 MB 模型）＋ `app-play-debug-androidTest.apk` 5,401,639 B
- Test：`com.ktv.app.FtlPipelineTest#fullPipelineArm64`
- FTL matrix: `matrix-7044136923834116582` / history `bh.1d7537cf719fd04b`
- XML：tests=1 failures=0 time=167.92 s

## 新 code（Step 5 配套）
- `ModelRepository.root()`：external → internal 都冇 models 時，若 assets 有 `models/` → 遞迴 copy 去 `filesDir/models`（`AssetManager.list/open`）；FTL log：`copying models from assets ...` → `assets models copied ms=5789`（982 MB 只用 5.79 s）
- `app/build.gradle`：`testInstrumentationRunner`、androidTest deps（junit 1.2.1 / runner 1.6.2 / rules 1.6.1）、`sourceSets.main.assets.srcDirs += [embedModelsPath]`（只有 `-PembedModels` 時）
- `app/src/androidTest/java/com/ktv/app/FtlPipelineTest.java`：造 job `ftl1`（測試 asset input.mp4 1920×1080 15.64 s；lyrics 2 行；trans 2 行；lang Korean；lrc 2 行；`blockmax=5`；`key=2`）→ startForegroundService(JobOrchestrator) →  poll state.json（≤15 min）→ assert RENDERED、pipe_log 有 `align block 1`、`pitch shift 2 rc=0`、`good=true`＋`dims=1920x1080`、out.mp4 >500KB、frames>100
- `prototype/p0b/build_ftl.sh`（WSL build：`:app:assemblePlayDebug :app:assemblePlayDebugAndroidTest -PembedModels -PembedModelsPath=…/ftl_assets`）

## FTL 真機 logcat 實測（System.out/FTL_LOG 與 KTV_PIPE 一致）
```
FTL_STATE {"stage":"RENDERED",...} elapsedMs=168135
stage0 ok=true ms=77
stage1 demucs exit=0 ms=149059
stage1b accomp ok=true ms=112
stage2a voc16k ok=true ms=60 ; pad dur=15.62 whole=16 ok=true
align block 0 [0-8760] lines=1 words=4
align block 1 [8460-15620] lines=1 words=5
align ms=5163 rows=9
ass bytes=766
pitch shift 2 rc=0 ms=281
render mc=true dims=1920x1080 want 1920x1080 frames=374 good=true
render done=true ms=6927 bytes=4261395
PIPE END
FTL_OUT bytes=4261395 frames=374
```
- `grep Fatal signal / FATAL EXCEPTION` = **0**（真機冇 emulator 嗰種 Compose JIT SIGSEGV）
- 結論：**1088-pad + h264_metadata crop 走 hardware MediaCodec 一次直出 1920×1080 成功**（唔再跌 openh264）；多 block＋pitch＋VAD assets 全部上真機 OK

## 未做（Step 6）
- Play Asset Delivery（`install-time` pack <1 GiB；現 APK 900 MB 若走 PAD 要計埋 base）＋ AAB 簽名
- 10 秒 CC0 範例一鍵試玩掣
- `bundlePlayRelease.aab` 零 `youtubedl/yt_dlp` 字串掃描、`.so` 16KB 掃描（已喺 4c-2 做咗 debug APK；要對 AAB 再做）
- Play Console 物料（Privacy Policy、Data Safety、FGS 申報短片）
