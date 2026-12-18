# P1 驗收台賬（§12）— 2026-12-18

對照 `docs/KTV_Android_App_Plan_v1.1.md` §12「驗收測試（5 首基準歌）」判準：
行數守恆；中位時間誤差 ≤0.3s；VAD 邊界 ±0.5s；分離相關係數 ≥0.99；輸出可播；檔名規則一致。

## 已驗（有實證）

| 判準 | 結果 | 證據 |
|---|---|---|
| 分離相關係數 ≥0.99 | ✅ 全曲：corr 0.99043 / SI-SDR 17.14 dB（lag 80 samples 校正後）；15.6 s 片段：corr 0.99956 / SI-SDR 30.25 dB | work_terryl/COMPARE_DESKTOP_VS_ANDROID.md；ktv_parity 對照（2026-12-17） |
| 輸出可播 | ✅ 全曲 Android：h264 1920×1080 30fps 10880 frames 362.695 s /189 MB；音檔輸入：1280×720 30fps 468 frames | ffprobe（work_terryl/android_out/out_v3.mp4）；aot1/2/3 jobs |
| 檔名規則一致 | ✅ `{stem}_{pitch}_{range}.mp4` 例 `test_song_0_F#3-D#4.mp4`（MediaStore） | aot2 實測（2026-12-18），git 7b7c18b |
| 音域／調性（對照） | ✅ 15.6 s BOL4 片段：Java key=G#m、range F#3–D#4 ＝ librosa 0.11 pyin + chroma_stft KS 完全一致 | aot2，docs/play/PLAY_CONSOLE_CHECKLIST.md |
| arm64 真機 | ✅ FTL Nothing Phone 4a Android 16：demucs 149 s → align 5.1 s → ASS → openh264 374 frames（15.64 s clip） | docs/P1_STEP5_REPORT.md；FTL matrix |
| VAD 自動＋手動邊界 | ✅ 平文 path：自動 vad_blocks.txt；改邊界可 override；Tune UI ±0.5s + 重新對齊 | aot3（78.1 s 合成）：`vad nb=2 … li=[0,8,30]`；git 2e176d0 / 2c56622 |

## 未驗（§12 正式判準）

| 判準 | 狀態 | 缺什麼 |
|---|---|---|
| 行數守恆（100%） | ✅ Android（30/30 行） | full1（2026-12-18 重跑，現行 code）：歌詞 30 行 → lines.tsv 30 行、rows=297、無短行（<400ms）；VAD nb=7 segs=66 li=[0,1,7,15,19,24,29,30]；align 306.7 s；analysis key=Em range=E3–G5（27 st, voiced 208.1 s）；window blocks: 5844→45824→88960→136352→179856→218800→260272→288852 |
| 中位時間誤差 ≤0.3s | UNVERIFIED（vs desktop golden）／Android 重測一致性 ✓ | full1 vs 12-17 Android align_out_v2：297/297 行，283 字完全相同（95.3%）；差異字中位 0 ms、p90 0 ms、max start 2.0 s-end 3.44 s（區塊邊界）；lines diff 2（≤0.24 s）；⚠️ desktop golden align 檔已失，無法做 desktop 對照 |
| VAD 邊界 ±0.5s（BOL4 humming 段） | UNVERIFIED | BOL4 227 s 未在 Android 跑；無 `#SILENCE` 人工 ground truth 比對 |
| 5 首基準歌覆蓋 | 0 / 5 完整 | BOL4 source 有（prototype/p0/songs/bol4/source.mp4 227 s）；IU《Give You My Heart》/《故事還有呢》/純音樂未有素材；6 分鐘長歌有（林志炫 回家斷了線 362.7 s） |
| 純音樂（無人聲） | UNVERIFIED | 未跑 |

## 已跑過的 Android 真歌 / 片段（非正式 §12 全曲）

- 15.64 s BOL4 片段（androidTest/assets/input.mp4）：emulator 全鏈 PASS（WhatsAppStep3）；FTL arm64 PASS（Step5）
- 362.7 s 林志炫《回家斷了線》：emulator 全鏈走完（demucs ~80 分鐘 x86_64 1 thread；render 10880 frames）；audio parity corr 0.99043；字幕修 spillover 後仍未重跑全曲 render（只重跑 align）
- 15.6 s 音頻合成 job（aot1/2/3）：audio-only render、analysis、VAD override、Tune UI 實測

## 停手點 / 俾 LU 決定

全曲 §12 驗收在 emulator 上每首約 80–90 分鐘（demucs），5 首要 ~7–8 小時；FTL 真機較快但每次要上傳 ~900 MB APK。
選項：
1. 只跑 1 首全曲（林志炫 回家斷了線，已有 desktop golden）在 emulator 背景跑，補「行數守恆／中位誤差」
2. 等 LU 提供其餘基準歌（IU／故事還有呢／純音樂）
3. 接受現有實證（片段級 + audio parity + FTL 真機），§12 正式全曲驗收留待上架後／真機

## 2026-12-18 BOL4《나의 사춘기에게》全曲（§12 #1，emulator x86_64）

- Source：prototype/p0/songs/bol4/source.mp4（227 s）；lyrics LRCLIB plain 46 行；lang Korean（純文字 VAD path）
- demucs：**3,414.5 s（56.9 分鐘）**；stage1b 5.0 s；voc16k 0.87 s；pad dur=222.70 → whole=223
- VAD：`nb=6 segs=28 first=14112 last=218816 li=[0,10,20,31,40,44,46]`；vad_blocks = 13812 58812 / 58812 96304 / 96304 130944 / 130944 164320 / 164320 205584 / 205584 219316
- Align：**234.5 s、rows=200**；`lines.tsv 46 行`（=歌詞 46 行 → 行數守恆 ✓）
- Analysis：key=E（corr .655）、range=D3–B5（33 st）、voiced 151.6 s
- Render：fallback openh264 **6681 frames / 8,302,356 B / 135.8 s**；ffprobe h264 1920×1080 30fps 222.7 s + aac；60 s 幀韓文字幕「내가 너무나 싫어서」✓
- 未驗：VAD 邊界 vs 人工 `#SILENCE`（無 ground truth）；中位誤差 vs desktop golden（檔已失）
