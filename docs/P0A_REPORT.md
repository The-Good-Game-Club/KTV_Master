# P0-A 驗證報告（KTV Android App）

**日期：** 2026-12-15
**Envelope：** P0 驗證（LU 2026-12-15 批准）
**工作目錄：** `Desktop\KTV_Master_v2\prototype\p0\`
**計劃書：** `docs\KTV_Android_App_Plan_v1.1.md`

---

## 0. 總結（一句）

**分離路線 OK（demucs.cpp 品質過關）；對齊係真問題 —— 所有候選 aligner 都唔準，連 PC 版 stable-ts（golden）本身都有 collapse。**
LU 2026-12-15 裁定：**接受**，並在跑完成流程後加入「**事後 AI 檢測／人工微調**」步驟。

---

## 1. A1 — demucs.cpp（人聲分離）

| 指標 | 結果 | 門檻 | 判定 |
|---|---:|---|---|
| 相關系數（vs PyTorch htdemucs）| **0.9958 / 0.9940** | ≥0.99 | ✅ PASS |
| SI-SDR | 20.7 / 19.2 dB | — | ✅ |
| gain | 0.995 / 0.989 | ≈1 | ✅ |

- 輸入：林志炫《故事還有呢》live（327.6s），6 threads，無 OpenBLAS
- **時間：20 分 57 秒**（5:27 歌）→ PyTorch 約 3 分鐘 → **慢 ~7x**
- **峰值記憶體：RSS 3.0–4.1GB**（未做 streaming 改造）
- 編譯需要 3 個 fix：`-include intrin.h`（wavpack）、`p_target.string()`（4 個 cli）、CLI 第 4 個參數 = thread 數；執行時 PATH 要含 `C:\msys64\mingw64\bin`
- 權重：`ggml-model-htdemucs-4s-f16.bin`（84MB，HF Retrobear/demucs.cpp）

**結論：品質 OK。** 但要：
- (a) streaming I/O 改造（降 RAM 至 <700MB）
- (b) 接受慢（手機估 40–90 分鐘/首）

---

## 2. A2 — Silero VAD

- 林志炫 vocals（327.6s）：**45 段、122.3s voiced（37%）**
- 同 30 行 ×~4s ≈120s 吻合 → **覆蓋合理**（唔係漏檢）
- 之前「trim 完再 align 再 map back」得出 49s 誤差，係因為時間軸壓縮（1s→2.7s）放大誤差，**唔係 VAD 問題**

**結論：VAD 可用。**

---

## 3. A3 — 對齊（核心問題）

### 3.1 測試結果

| Aligner | 場景 | 中位誤差 | 備註 |
|---|---|---:|---|
| **Qwen3-ForcedAligner**（0.6B, Apache-2.0）| IU 全首 227s | **23.6s** | 62% zero-duration |
| | IU 57s 片段 | 0.33s | 30% zero-duration |
| | 林志炫 VAD-trim+map back | 49.3s | 時間壓縮放大 |
| | 林志炫 block-wise（4 blocks）| **0.95s** | P90 2.25s |
| **MMS_FA**（wav2vec2 CTC，拼音）| 林志炫 block-wise（13 行）| **1.40s** | P90 8.98s，有 9–12s outlier |

### 3.2 關鍵發現

1. **Qwen3-ForcedAligner 對歌唱唔夠準** — model card 寫明 audio type = 「Speech」（只有 Qwen3-ASR 寫「Singing Voice / BGM」）
2. **zero-duration 成因查明**：關掉 `fix_timestamp` 後 zero 由 30–62% → 1，但原始預測出現 `end < start`（例：`('把', 35.42, 35.26)`）→ **模型本身預測唔穩定**，`fix_timestamp` 只係拉平症狀
3. **golden（stable-ts）本身有 collapse**：林志炫 summary 有多組 `126.96 -> 126.96`（3 行）、`154.34 -> 154.34`（3 行）
   → **「≤0.3s vs golden」呢個判準唔成立**（兩個 aligner 都唔準，golden 亦非 ground truth）
4. MMS_FA 中文要 romanize（pypinyin ✓）；快（6.8s/block）但更差

### 3.3 LU 裁定（2026-12-15）

> 「PC 版呢一首歌都要再手動由你微調才過關，有一兩句在長的伴奏之後冇辦法完全準確」
> → **接受**，並在跑完成流程後加入 **AI 檢測／人工微調** 步驟（由 Hermes 或日後 app 內智能體做）

---

## 3.4 B 實驗：Qwen3-ASR-0.6B（標榜支援歌唱）

- 用同一個 block（林志炫 30.3–68.4s），`Qwen3ASRModel` + `forced_aligner`
- **ASR 轉錄文字錯好多**：`再难再苦，坦诚和洒脱，学会宽容太多，温柔是温柔。终生学忘...`（正解：再難再苦 把它熬成了灑脫 / 學會寬容才懂 溫柔是遼闊）
- **timestamps 同 ForcedAligner 一模一樣**（因為底下都係同一個 aligner）
- → **Qwen3-ASR 路線冇改善**（歌聲轉錄唔準）

---

## 4. A4 — pYIN / Krumhansl 重寫對照

| 項目 | librosa | numpy 重寫 |
|---|---|---|
| key（IU）| **G# maj** (r=0.75) | **D# maj** (r=0.53) ❌ 唔一致 |
| range | C2–B5 (47.4 半音) | YIN F2–C6 (43.0 半音) |

**結論：** numpy chroma 太粗糙（FFT 直接映射 + 未做諧波加權）→ key 差 5 個半音，**未 PASS**。需要改進算法或接受用其他方法。

---

## 5. 對 v1.1 計劃嘅修正

| # | 修正 |
|---|---|
| 1 | 驗收標準由「≤0.3s」改為「**行級中位 ≤1s + 無 zero/負 duration + 提供手動微調**」 |
| 2 | 新增 **對齊後 AI 檢測** 模組：flag 可疑行（zero-duration、duration<0.3s、突然大跳）→ 提示修正或重跑 |
| 3 | 新增 **手動微調 UI**（±0.2s、全句/單句） |
| 4 | demucs.cpp 需做 streaming I/O 改造（RAM 3–4GB → <700MB） |
| 5 | demucs.cpp 時間成本要寫入 UX（手機 40–90 分鐘/首） |
| 6 | pYIN/Krumhansl 要另行處理（現時重寫未達標） |

---

## 6. 未完成 / 建議下一步

- [ ] P0-B（要 Android 真機）：demucs.cpp arm64、FFmpegKitNext、MediaCodec、16KB page
- [ ] 試 Qwen3-ASR-0.6B（singing-capable）— 可選
- [ ] 改進 numpy chroma（或確認接受其他做法）
- [ ] 定義「AI 檢測」嘅具體規則（flag 條件）

---

## 7. 產出文件（`prototype\p0\`）

| 文件 | 內容 |
|---|---|
| `test_align_iu.py` / `analyse_iu_align.py` | Qwen3 對齊 IU（全首）|
| `test_align_excerpt.py` / `analyse_excerpt.py` | IU 57s 片段 |
| `test_vad_align.py` | Silero VAD + trim + map back |
| `test_block_align.py` | block-wise 對齊 |
| `test_ctc_align.py` / `analyse_ctc.py` | MMS_FA 拼音 CTC |
| `compare_demucs.py` / `a1_demucs_compare.json` | A1 相關係數 |
| `run_pc_golden.py` | 離線跑 PC golden（no download）|
| `test_a4_pyin.py` | A4 numpy chroma / YIN |
| `songs\linzhixuan\` | 林志炫 1080p + lyrics + golden + demucscpp 輸出 |
