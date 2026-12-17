# P1 Step 4c-2 — 字型／16KB 核實 ＋ 升降 Key（Signalsmith Stretch JNI）（2026-12-17）

## A. AGY 兩點核實（實測）
- 字型：`models/fonts/` 只有 `NotoSansCJK-Regular.ttc`（19.5 MB），冇 msjh；ASS style fontname = `Noto Sans CJK TC`（4a fix 已換）→ AGY 講嘅 msjh 問題唔存在
- 16KB：解包 `app-play-debug.apk` 全部 39 個 `.so`（arm64-v8a 16 個、x86_64 16、armeabi-v7a/x86 各有 onnxruntime 同 androidx path）逐個 `llvm-readobj --program-headers` 檢查 **PT_LOAD Alignment 全部 = 16384**（包括 `libandroidx.graphics.path.so`）→ 唔使升 compose-bom（`2024.10.01` 暫時保留，未見問題）
- 新增 `libpitch.so`（見下）LOAD alignment 亦要過（build 後再驗）

## B. 升降 Key（Signalsmith Stretch，MIT，header-only）
- 來源：`Signalsmith-Audio/signalsmith-stretch`（main）＋`Signalsmith-Audio/linear` tag 0.6.6（include 路徑）；唔入 repo（只放 `native/pitch_jni.cpp` ＋ `prototype/p0b/build_pitch.sh`）
- `native/pitch_jni.cpp`：自寫 WAV reader（PCM16 + IEEE float32 + WAVE_FORMAT_EXTENSIBLE）／writer（PCM16）；`Stretch::presetDefault(ch, sr)`、`setTransposeSemitones(semi, 8000/sr)`、`exact(in, len, out, len)`；JNI `Java_com_ktv_app_PitchShift_shift(inPath, outPath, float)` 返回 0 ok / -1 read / -2 write / -3 empty / -4 exact fail
- `PitchShift.java`：`System.loadLibrary("pitch")`；`shift(File in, File out, float semitones)`
- `build_pitch.sh`：NDK r28 clang++ `aarch64-linux-android29` + `x86_64-linux-android29` → `jniLibs/<abi>/libpitch.so`（arm64 140 KB / x86_64 168 KB）
- `KtvPipeline.doRun`（buildAss 之後、render 之前）：讀 `key.txt`（int semitones，±12）；≠0 → `work/accomp44_key{p|m}<n>.wav`（cache，唔存在才 shift）→ 用佢做 render 音軌；log `pitch shift <n> rc=<rc> ms=<ms>`
- `TuneScreen`：`Key −1 / 顯示 / +1 / 重設` 一行（clamp −12..12；載入時讀 `key.txt`）；`儲存並重燒` 寫 `key.txt` → 16 秒重燒路徑（skip demucs/align）

## C. Emulator 實測（j3、key.txt=2）
- 第一次：`pitch shift 2 rc=-1`（accomp44.wav 係 IEEE float32 format 3 → reader 唔收）→ 加 float32/extensible 支援
- 第二次：`pitch shift 2 rc=0 ms=362` → `work/accomp44_keyp2.wav` 2,755,412 B（15.62 s）；render openh264 374 frames 7,564,710 B → PIPE END
- 音高核實（host FFT，4 s 窗）：原 154.5 Hz → 174.5 Hz；ratio 1.1294（期望 2^(2/12)=1.1225；≈ +2.1 semitone，bin 0.25 Hz）→ 有 shift 到

## D. 未做
- 升降 Key UI 只喺 TuneScreen（Result 頁未有掣）；冇升降後 preview 播放（要真機再驗）
- P1 音域／調性分析未做
- FTL 真機終極復測（1080p hardware MediaCodec、多 block、零 SIGSEGV）未跑
