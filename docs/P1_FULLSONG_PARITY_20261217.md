# 林志炫《斷了線》+《回家》（我是歌手）— 桌面版 vs Android 版對照

日期：2026-12-17｜來源：Bilibili BV1kEB8YoEVK（【4K修复】林志炫《断了线》+《回家》，362.7 s，1080p）
輸入統一：轉成 h264 1080p30 AAC（`work_terryl/src_h264.mp4` 150,480,164 B）＋ 酷歌詞 30 行純文字歌詞（無 LRC）
輸出：`iCloudDrive/🎤🎤🎤/林志炫_回家斷了線_桌面版.mp4`、`林志炫_回家斷了線_Android版.mp4`

## 結果一覽

| | 桌面版（KTV.py / stable-whisper turbo） | Android 版（com.ktv.app，emulator） |
|---|---|---|
| 檔案 | 170,082,845 B | 189,496,648 B |
| 影像 | 1920×1080, 30 fps, 10880 frames, h264 | 1920×1080, 30 fps, 10880 frames, h264 |
| 時長 | 362.695 s | 362.695 s |
| 伴奏音軌 | PyTorch htdemucs → AAC | demucs.cpp → AAC |
| 音軌相符 | **corr 0.9904、SI-SDR 17.1 dB**（補 5 ms AAC 延遲）— 幾乎一致 | |
| 字幕 | 逐字 `\K` sweep（白已唱／黃未唱）＋ 2 s lead-in 倒數 ●●●＋ pre-display | 逐字 `\kf` sweep（白已唱／黃未唱）；**今次新加**；冇倒數 dots |
| 歌詞行時間 | stable-ts（30 行；輸出已對齊） | Qwen3 DP＋Silero VAD 7 block（30 行 297 words）時間分佈不均（0.6–26.5 s 一行） |
| 字型 | Microsoft JhengHei 120（1920 畫布） | Noto Sans CJK 56（1280 畫布） |
| 生成耗時 | **13 分鐘**（demucs ~4、align ~7、burn 1.5） | **2 小時 11 分**（emulator）：demucs ~82 分、align 3.2 分、`\kf` 修正後 render 7.8 分（+ 手工 debug 重跑） |

## 對照細節
- 音軌：把兩條輸出片抽 16k mono → 逐 10 s 窗 cross-correlation：每個窗最佳 lag 都係 80 samples（5 ms，AAC encoder delay），corr 0.95–0.996；補償後全局 corr 0.99043、SI-SDR 17.14 dB。
- 字幕：兩版都有原片（Bilibili 4K 修復版）自帶嘅硬字幕＋我哋燒嘅大字層。桌面版在 t=100 s 顯示「一句句深深刺痛我」白＋「心底」黃；Android 版 t=100 s「一句句深深」白＋「刺痛我心底」黃 → 同一種語義，只係兩個 engine 嘅逐字時間點唔同。
- 差距主要係**對齊時間點**：Android 無 LRC（純文字）路徑由 VAD 分 7 個 block 後按有聲比例分詞 → 行長度明顯唔平均（例如 line0 18.1 s、line15 26.5 s、line17/18 得 0.6–0.7 s），而桌面 stable-ts 係全曲連貫對齊。Android 走 LRC 錨點路徑（4c-1a）時會好啲。

## 今次對照發現並即場修好嘅 bug（Android app）
1. **`alignRanges` int overflow**：`bStart * sr` 用 int，`bStart` > ~134 秒 → srcPos 變負數 → ArrayIndexOutOfBounds（任何 >2.2 分鐘嘅歌都會中）。改 `(long) bStart * sr / 1000`。
2. **`buildAss` 冇 karaoke tag**：原本只寫整行文字（全白、冇逐字變色）。已加逐字 `\kf<cs>`（用 align_out 逐字時間：詞內每字均分，duration 到下一字 start）。
3. `\kf` 單位 bug：`dur = (nxt-cs)*100`（應 /10）→ 一晚「\kf48000」；改 `round((nxt-cs)/10.0)` 後正常。

## 檔案位置
- `work_terryl/desktop_out/src_h264_instrumental_karaoke.mp4`（桌面版原檔）
- `work_terryl/android_out/out.mp4`（Android 版原檔）、`karaoke.ass`、`lines.tsv`、`align_out.tsv`
- 比較腳本：`compare_versions.py`、`diag_audio.py`；抽帧：`desktop_frame100.jpg`、`android_frame100c.jpg`
