# P1 Step 3 — 全鏈路 15s 冒煙 APK（2026-12-16）

**流程**（`:worker` 內 `Pipeline.java`，mode=pipe）；觸發：`am start --ipipe 1` → JobOrchestrator(FGS) → bind Worker → MSG_START{mode=pipe}。

| 階段 | 內容 | 結果 |
|---|---|---|
| stage0 | ffmpeg 抽 44.1k stereo wav | ok 814 ms |
| stage1 | `libdemucs_main.so`（demucs_mt.cpp，**threads=1**） | exit 0，**131,349 ms** |
| stage1b | drums+bass+other `amix normalize=0` → accomp44.wav (f32) | ok 103 ms |
| stage2a | vocals → 16k mono（pcm_s16le） | ok 43 ms |
| stage2a_pad | `apad=whole_dur=9`：8.76 → **9.0 s** | ok，padDur=9.0 |
| stage2b | OnnxAligner（Qwen3-ForcedAligner q8 + Korean LTokenizer + DP） | 7,773 ms，rows=4 |
| stage2c | ASS（Dialogue 0:00:00.00→0:00:08.64） | 643 B |
| stage3 | burn `-map 0:v:0 -map 1:a:0 -vf ass=...,scale even,format=nv12 -c:v h264_mediacodec -b:v 8M -c:a aac -shortest` | ok=true 但 **frames=-1、bytes=5752** → 判定 fail |
| stage3b | fallback `-c:v libopenh264 -b:v 4M` | **frames=210，bytes=4,268,875** → done |

## 輸出
- `out.mp4`：h264 **1920×1080**，**210 frames**，**8.76 s**，aac 379 frames，4.27 MB
- align_out.tsv：나의 0–80 / 마음 2080–2480 / 을 2480–2560 / 드려요 8400–8640 ms
- frame 視覺：韓文「나의 마음을 드려요」+ 中文「所以把我的心獻給你」清晰、無豆腐

## 途中捉到 + 修好嘅 3 個 bug
1. **IU checkpoint mp4 只有 video 冇 audio** → 要用 checkpoint 的 `vocals.wav`+`accompaniment.wav` amix 出聲再 mux 成 input.mp4（audio aac）；否則 stage0「Output file does not contain any stream」。
2. **demucs 4 threads → 全局 OOM（lmkd kill，exit 137）**：anon-rss 1,872,200 kB、total-vm 15.2 GB；emulator MemAvailable 只有 2.6–2.9 GB → 改 `threads.txt`（Pipeline 讀）＝**1** → **exit 0、131 s**（8.76 s clip）。
3. **ONNX audio_encoder 要求 T（mel frames）% 100 == 0（1 秒倍數）**：8.76 s→876 frames 第二窗 76 → `Reshape … Input shape:{128,76}, requested {128,76,100}` ORT_FAIL → 用 ffmpeg `apad=whole_dur=⌈dur⌉` pad 到 9.0 s 解決。

## 未做
- **Silero VAD 未接入**（今次用整段 1 block 對齊；VAD 仍係下一步）
- clip 係 **8.76 s / 1 行（韓+中）**，未做 15 s / 2 行含英文詞
- 未上 FTL 真機（arm64）跑；模型仍係 push 去 /sdcard（未入 Asset Delivery）
