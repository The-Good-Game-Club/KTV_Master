先讚一樣嘢：**P0-B §4 用 15s vs 60s 單線程實測推翻我之前「streaming I/O 可壓到 <900MB」嘅假設，做得非常紮實。** `demucs.cpp` 確實因為 `demucs_segment_buffers_4s` 將 U-Net 所有層激活張量同時常駐唔複用 + `im2col` 展開，令單 segment 固定食 **~2.2GB RSS**。

以下直接按你三個重點嚴格審閱：

---

### 1) 兩份報告有冇事實錯誤或致命漏洞？

有 **3 個致命業務／架構漏洞** 同 **2 個技術診斷補充**，唔補會喺正式寫 App 時卡死：

| 級別 | 位置 | 問題／漏洞真相 | 修正做法 |
|---|---|---|---|
| 🔴 **致命漏洞 1** | P0-A §3.1 | **「純文字歌詞點樣自動切入 VAD Block」嘅雞生蛋盲區！**<br>報告見全首直餵 `Qwen3-ForcedAligner` 誤差 **23.6s**（因超出模型 ~60s 最佳窗口導致尾部 slot 塌陷），改用 `block-wise (4 blocks)` 誤差即降至 **0.95s**。**但請諗清楚**：PC 測試之所以切到 4 個 block 並知道每個 block 對應邊幾行歌詞，係因為有人工 `#SILENCE` 或偷看咗 golden 時間！喺真實 App「一鍵全自動」下，用戶只俾一條片 + 30 行純文字歌詞，Silero VAD 切出 45 段音訊，**程式點知第 1–7 行歌詞屬於前 40 秒、第 8 行屬於間奏後？** | 只有兩條路：① 強制先跑一次輕量粗轉錄／滑動窗口錨點將純文字歌詞自動分段（≤45s/block）再餵 Aligner；或 ② 歌詞來源優先拉帶時間軸嘅 `.lrc`（如 LRCLIB），無 `.lrc` 時提供簡易「聽間奏點一下切段」UI。**唔可以假設純文字天然識自動對號入座入 VAD block。** |
| 🔴 **致命漏洞 2** | P0-A §3 + P0-B 全文 | **P0 完全漏驗 `Qwen3-ForcedAligner-0.6B` 點樣喺 Android 無 Python 下跑同食幾多 RAM！**<br>P0-A 只喺 PC Python (`qwen-asr`/PyTorch) 測準確度，P0-B 淨係編咗 `demucs.cpp`。但 `Qwen3-ForcedAligner-0.6B` 係 0.6B 模型（FP16 ~1.2GB、INT8 ONNX ~650MB，推理 RAM 約 **1.5–2.2GB**），而且 `sherpa-onnx` 原生只封裝咗 `Qwen3-ASR` 轉錄，**未內置呢個 Aligner 嘅現成 Android Kotlin API**（你要自己用 ONNX Runtime C++ 寫 Mel 前端 + Qwen BPE Tokenizer + slot 解碼）。另外若用 FP16（1.2GB），加埋 `htdemucs` 會直接**爆 Google Play Asset Delivery `install-time` 1GB 上限**。 | 必須確認採用 **INT8 量化版 ONNX**（控制總模型包 < 800MB），並補一個細 Spike 驗證 Android ONNX Runtime 載入該模型嘅峰值 RAM（≤ 2GB）與前端特徵對齊。 |
| 🟠 **高危風險 3** | P0-A §1 + P0-B §4 | **`demucs.cpp` 2.2GB RSS +「40–90 分鐘/首」喺 Android 上嘅兩個現實死穴：**<br>1. **撞 Android 15 `mediaProcessing` 6 小時硬上限**：90 分鐘一首，24 小時內跑第 4 首歌就會觸發 `Service.onTimeout()` 強殺；且 **Google Play 審核員只會測 2–3 分鐘**，見進度條唔郁會當 App 死機拒審。<br>2. **同作者其實有更快更省 RAM 嘅 `sevagh/demucs.onnx`**：既然你為咗 VAD 同 Qwen3 **已經要打包 ONNX Runtime**，用 ORT 跑 `htdemucs.onnx`（有層間 Memory Arena 複用 + XNNPACK NEON 優化）通常比純 Eigen `demucs.cpp` **快 3–5 倍且更省 RAM**。 | ① 若照用 `demucs.cpp`，App 必須鎖死 **1 thread**（2.2GB 已貼近 8GB 手機背景 `lmkd` 斬殺線），並提供**「免分離快速模式（原聲直燒）」+ 10 秒內置 Demo 片**供 Play 審核員秒測過關；<br>② 建議順手試埋 `htdemucs.onnx` on ORT，有機會將 60 分鐘縮返去 12–15 分鐘。 |
| 🟡 **算法診斷** | P0-A §4 | **點解 `numpy chroma` 測出 `D# maj` 而 `librosa` 係 `G# maj`？唔係隨機錯 5 半音，係錯咗去「屬調（完全五度，+7/-5 半音）」！**<br>`G#` 基音嘅第 3 泛音（$3f_0$）正正係 `D#`。你用線性 FFT 直接投射又無做對數壓縮，高頻泛音 bin 密度遠多過低頻基音，能量蓋過主音就會系統性偏去五度屬音。 | 唔好放棄自寫：改用 **C2–C5 (65–523Hz) Direct CQT / Goertzel 濾波器組** + 幅值取 **`log1p` 對數壓縮** 後先算 Krumhansl 相關係數，10 行碼即可變返 `G# maj`；音域改取 voiced 音高 **P5–P95 分位數** 濾走氣音極值。 |
| 🟡 **架構提醒** | P0-A §5 #2 | 「對齊後 AI 檢測模組」**千祈唔好喺手機載入多個 LLM 智能體**。 | 用純 Kotlin **確定性規則（Rule-based）** 檢查 `end <= start`、`duration < 0.25s`、每秒字數異常或橫跨 >3s VAD 靜音段即可，零 RAM 開銷。 |

---

### 2) 下一步（WSL2 裝 `FFmpegKitNext` + APK 級測試）有冇要修正嘅地方？

有 **5 個實操坑位**，開工前先設定好會慳返你一日 debug 時間：

1. **先鎖死 WSL2 記憶體上限，且「編譯」同「模擬器」唔好同時開！**
   - 你部 Windows 得 16GB RAM（平時剩 ~4.7GB），WSL2 預設會搶走 8GB；若一邊跑 WSL2 Nix 編譯 `FFmpegKitNext`、一邊開住 4GB 模擬器，主機必爆 RAM 卡死。
   - 先建 `C:\Users\user\.wslconfig` 寫入 `memory=6GB` 及 `processors=4`；喺 WSL2 編完 AAR 後執行 `wsl --shutdown` 徹底釋放記憶體，再返 Windows 起 Headless 模擬器跑 APK。
2. **`FFmpegKitNext` 只編兩個 ABI + 嚴守 LGPL + 雙重驗 16KB 對齊**：
   - 指定只編 **`x86_64` 同 `arm64-v8a`**（砍走 `armeabi-v7a` 同 `x86`，編譯快一倍）。
   - 開 `--enable-libass`（連 `freetype`/`harfbuzz`/`fribidi`/`fontconfig`）同 `--enable-jni --enable-mediacodec`，**嚴禁開 `--enable-gpl` / `x264` / `rubberband`**。
   - 編出 AAR 後解壓，對入面**每一個 `.so`** 跑一次 `llvm-readobj -l` 確認 `Alignment: 16384`（防範第三方子依賴庫漏落 linker flag）。
3. **APK 內唔可以用 `LD_LIBRARY_PATH` 載入 `libomp.so`（修正 P0-B §2 做法）**：
   - `adb shell` 可以設 `LD_LIBRARY_PATH`，但正式 APK JNI `System.loadLibrary()` 唔食呢套。必須喺 Gradle/CMake 將 NDK 對應 ABI 嘅 `libomp.so` 顯式複製入 `app/src/main/jniLibs/<abi>/libomp.so`。
4. **`:worker` 子進程跑 `h264_mediacodec` 嘅兩個必死陷阱**：
   - **JNI VM 註冊**：FFmpeg 調用 Android `MediaCodec` 依賴 `av_jni_set_java_vm()`；當你將燒錄擺喺獨立 `:worker` 子進程時，**必須確保 `FFmpegKitConfig.init()` 喺 `:worker` 進程內被執行**，否則會報 `No Java virtual machine has been registered` 失敗。
   - **顯式碼率與像素格式**：`-c:v h264_mediacodec` 無 CRF 模式，測試命令必須顯式加 **`-pix_fmt nv12 -b:v 8M`**（1080p），否則預設極低碼率會燒出馬賽克。
5. **`:worker` APK 測試必須記錄兩個硬數據先算 PASS**：
   - 跑緊時查 `adb shell cat /proc/<worker_pid>/oom_score_adj` → 驗證 `BIND_IMPORTANT` 確實將分數壓到 **`<= 200`**（如果係 `700+` 即係綁定寫錯，真機熄屏必死）；
   - `:worker` 執行 `exitProcess(0)` 後查主進程 `adb shell dumpsys meminfo <pkg>` → 確認 2.2GB Native RAM 100% 歸還系統、主進程回落 `< 150MB`。

---

### 3) 一句結論

**建議「微調後即刻繼續」：照去下一步做 WSL2 `FFmpegKitNext` + APK 級（`libass` / `MediaCodec` / `:worker`）驗證，但同時必須將「純文字歌詞點切入 VAD block」同「`Qwen3-ForcedAligner` INT8 ONNX Android 端載入驗證」補入 P0 尾項，唔好留到 P3 先爆煲。**
