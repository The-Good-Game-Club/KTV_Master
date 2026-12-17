先抓一個你喺 P0-A 數據入面已經爆咗、**唔使上真機都知必死嘅大雷**：
> `demucs.cpp` 跑 327.6s 歌，**RSS 3.0–4.1GB**（耗時 20m57s），而你部 Windows 主機當時 **得 ~4.7GB Free RAM** + **GTX 650 Ti (1GB)**。

兩件事你要即刻意識到：
1. **3.0–4.1GB Native RSS 擺上任何 8GB/12GB Android 真機背景跑，100% 被 `lmkd` 強殺**（原因通常係 `demucs_mt` 開 6 threads **並行跑 6 個 segment**，令每個約 500MB 嘅中間 STFT/Transformer buffer 乘大咗 6 倍，外加全曲 4-stem `Eigen::MatrixXf` 常駐；另外 21 分鐘極慢請檢查 CMake 是否漏開 **`Release` (`-O3 -DNDEBUG`)**，Eigen 無 `-DNDEBUG` 會逐元素檢查邊界兼關閉 SIMD，慢 5–8 倍）。
2. 你部 PC 得 4.7GB 剩餘 RAM，如果照常規開 Android Studio + 6GB RAM 模擬器跑一個食 4GB RAM 嘅 `demucs.cpp`，**你部 Windows 主機會直接爆 RAM 瘋狂寫 SSD Pagefile 卡死**。

基於呢個現實，以下逐題回答：

---

### 1. 可行嗎？（Windows `x86_64` 模擬器跑 P0-B）

**有條件可行**（前提係你先修低 `demucs.cpp` RSS，並且用 **CLI Headless 無視窗模式** 起模擬器，唔好同時開 Android Studio GUI）。

- **要唔要 WHPX？`HyperVisorPresent = True` 代表乜？**
  - Windows 用 **WHPX（Windows Hypervisor Platform）**（KVM 係 Linux 專用，Intel HAXM 已淘汰且與 Hyper-V 衝突）。
  - `HyperVisorPresent = True` + `VirtualizationFirmwareEnabled = False` **係 Windows 正常現象**：代表你 BIOS 嘅 Intel VT-x **已經開咗**，而且 Hyper-V hypervisor 已接管底層並向 WMI 隱藏咗 `VMX` 旗標。你只需喺管理員 PowerShell 確認開啟咗 WHPX API 即可硬件加速跑 `x86_64` image：
    ```powershell
    Get-WindowsOptionalFeature -Online -FeatureName HypervisorPlatform
    ```
  - ⚠️ **絕對唔好喺 Windows 跑 `arm64-v8a` 模擬器 image**：無 WHPX 硬件加速，純 QEMU 軟解 ARM64 慢 20–50 倍，一首歌會跑成十幾個鐘。因此所有 Native 庫（`demucs.cpp`、`FFmpegKitNext`、ONNX）都必須多編一個 **`x86_64` ABI** 專門餵俾模擬器。
- **用邊個 API Level / Image 最省事？**
  - 揀 **`system-images;android-35;google_apis_ps16k;x86_64`**（或 API 36 對應嘅 `ps16k` image）。
  - **理由**：① 原生 AOSP `default` 冇 16KB page 變體；② 揀 `google_apis_ps16k`（**唔好**揀 `google_apis_playstore`）既有 `adb root` 權限方便直接讀 `/proc/<pid>/smaps_rollup` 同 `oom_score_adj`，又原生啟用 16KB page 模擬（`adb shell getconf PAGE_SIZE` 返回 `16384`）及 Android 15+ `mediaProcessing` FGS 規則。

---

### 2. 模擬器可以做邊啲驗證？（有效項）

| 驗證項目 | 有效性 | 說明與注意事項 |
|---|---|---|
| **16KB Page `dlopen` / JNI 調用** | ✅ **有效（針對 x86_64）** | **唔係加啟動 flag `-page-size 16k`**，而係靠上面個 **`ps16k` system image**。只要 `.so` 嘅 ELF `PT_LOAD` 未對齊 `16384 (0x4000)`，Bionic `linker64` 會同真機一樣即刻拒絕載入並 crash。<br>*(注：上架用嘅 `arm64-v8a/*.so` 請直接喺 PC 用 NDK `llvm-readobj -l libxxx.so` 靜態檢查 `Alignment: 16384`，1 秒驗完，比模擬器更準)*。 |
| **`FFmpegKitNext` + `libass` 燒 ASS** | ✅ **100% 有效** | `libass` + `harfbuzz` + `fontconfig` 屬純 CPU 軟渲染，`x86_64` 同 `arm64` 出嚟嘅韓中雙語字型、`{\K}` 走色、`●●●` 倒數視覺效果完全一致。 |
| **`MediaCodec` 編碼 API 管線** | ⚠️ **半有效（僅驗 API 流程）** | 模擬器冇硬件編碼晶片，會自動落入 AOSP Codec 2.0 **軟件編碼器 `c2.android.avc.encoder` / `c2.android.aac.encoder`**。足夠測通解碼 → 濾鏡 → `MediaCodec` → `MediaMuxer` 狀態機同音畫同步，但**驗唔到真機硬件兼容性**。 |
| **`mediaProcessing` FGS + `:worker` (`BIND_IMPORTANT`)** | ✅ **95% 有效** | AOSP 嘅跨進程 Binder IPC、`Service.onTimeout()`、`:worker` `exitProcess(0)` 後 Native Heap 100% 歸零、以及 `cat /proc/<pid>/oom_score_adj`（確認 `BIND_IMPORTANT` 成功壓低優先級）完全可信。 |

---

### 3. 模擬器唔可以信邊啲？（無效／假陽性陷阱）

1. **真機硬件 `MediaCodec` 嘅色彩格式與 Stride 坑（最高危假陽性）**：模擬器個軟編 `c2.android.avc.encoder` 好寬容，`YUV420P` 或古怪解析度都照食；真機 Qualcomm / MTK 硬件 `h264_mediacodec` 嚴格要求 `NV12`、16-byte stride alignment 同 Level 限制——**模擬器燒得過，真機好常見綠邊、花屏或 `CodecException`**。
2. **ARM64 NEON / FP16 指令集行為**：模擬器跑緊你粒 i5 嘅 SSE/AVX 指令，完全測唔到 `arm64-v8a` Eigen NEON vectorization bug 或精度差異。
3. **耗時與熱降頻（Thermal Throttling）**：WHPX 直接跑桌面 65W CPU，反映唔到手機大小核同 3 分鐘過熱降頻 50% 嘅真實時間。
4. **OEM 殺後台與真機 `lmkd` 殺進程水位**：純淨 AOSP 冇 Xiaomi/Samsung/vivo 熄屏殺後台策略。
5. **硬件級 16KB MMU 邊界**：x86_64 CPU 物理 MMU 只有 4KB page，`ps16k` image 係 kernel 軟模擬 16KB `mmap`，涉及真機 GPU/DMA buffer 16KB 對齊問題測唔出。

---

### 4. 最快、唔爆 16GB RAM + GTX 650 Ti 嘅 Setup 路徑

你張 **GTX 650 Ti (1GB Kepler 舊卡)** 開預設 Emulator GUI 極易因 Vulkan/OpenGL 驅動太舊黑屏崩潰，加上 RAM 緊絀，**請跳過 Android Studio GUI，直接用 Command-Line Tools + Headless 模式**：

1. **安裝組件**：下載官方 `commandlinetools-win-latest.zip`（~150MB）+ JDK 17，執行：
   ```powershell
   sdkmanager "platform-tools" "platforms;android-36" "build-tools;36.0.0" "ndk;28.0.13004108" "emulator" "system-images;android-35;google_apis_ps16k;x86_64"
   avdmanager create avd -n ktv_ps16k -k "system-images;android-35;google_apis_ps16k;x86_64" -d pixel_7
   ```
2. **省 RAM + 避開舊顯卡啟動指令**（先閂瀏覽器/閒置程式，將模擬器鎖喺 **4GB RAM** + **SwiftShader 軟渲染無視窗**）：
   ```powershell
   emulator -avd ktv_ps16k -memory 4096 -cores 4 -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect
   ```
   *(全程用 `adb install` / `adb logcat` / `adb pull` 驗收燒出嚟嘅 MP4；需要睇 UI 畫面時先臨時開輕量 `scrcpy`)*。
3. **體積與時間**：下載約 **5 GB**，解壓連 NDK r28 + AVD 鏡像佔 C: 約 **15–18 GB**；約 **30 分鐘** 搞掂。

---

### 5. 替代方案比較（有冇更輕嘅選擇？）

- **WSL2 跑 Waydroid / Cuttlefish**：**唔建議**。Waydroid 要自編 WSL2 kernel 加 `binder` 兼且 GTX 650 Ti 冇現代 GPU 加速；Cuttlefish 雙層虛擬化喺 16GB RAM 主機直接爆記憶體，比官方 WHPX Headless 麻煩十倍。
- **WSL2 + NDK 編 `arm64-v8a` CLI + `qemu-aarch64-static` + `llvm-readobj`**：**極力推薦用嚟驗純 C++ 算法層！** 零 VM 開銷（只佔幾百 MB），唔使白編一套 `x86_64` 版，仲可以喺 PC 直接真測 `arm64-v8a` NEON 指令輸出同 ELF 16KB alignment；唯一缺點係跑唔到 Android `MediaCodec` 同 `ForegroundService`。
- **免費雲端真機（Firebase Test Lab / Samsung Remote Test Lab）**：**強烈推薦補位！** Firebase Spark 免費層每日送 **5 次真機測試配額**，Samsung RTL 完全免費遠端控真機（有 S23/S24 Android 15/16）。編好 `arm64-v8a` APK 掟上去跑一段 30 秒短片，一毫子都唔使花就驗到真機 Qualcomm 硬件 `MediaCodec` 同 ARM64 16KB page！

---

### 6. 結論：值唔值得用模擬器做 P0-B？點樣分工最聰明？

**結論：唔值得為咗喺模擬器跑 `demucs.cpp` 而大費周章，但非常值得用 Headless 模擬器驗 `libass` 字幕渲染同 `:worker` 多進程架構。單靠模擬器唔可以 100% 取代真機。**

建議你將 P0-B 拆成 **三步曲（零買機成本都做得完）**：
1. **先喺 PC / WSL2 修好 `demucs.cpp`（唔起模擬器）**：確認開齊 `-O3 -DNDEBUG`，改為**單 segment 串行推理 + 2-stem 即時落碟**，將 327s 歌嘅 RSS 由 `3.0–4.1GB` 壓到 **`≤ 900MB`**，並用 NDK 編出 `arm64-v8a` `.so` 以 `llvm-readobj -l` 驗過 16KB 對齊（呢步唔過，後面擺落乜機都死）。
2. **本機 Headless `x86_64 ps16k` 模擬器**：專驗 **16KB `dlopen`、`FFmpegKitNext + libass + NotoSansCJK` 韓中字幕燒錄視覺效果、`:worker` (`BIND_IMPORTANT`) 進程退出回收 RAM、軟編 `MediaCodec` 管線**。
3. **雲端免費真機（Firebase Test Lab / Samsung RTL）或借朋友真機跑 1 次**：只驗最後兩項模擬器盲區——**真機硬件 `h264_mediacodec` 編碼無花屏崩潰**，以及 **ARM64 實機跑一首歌嘅真實時間與記憶體峰值**。
