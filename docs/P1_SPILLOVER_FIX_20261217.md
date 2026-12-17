# P1 — Plain-text VAD 邊界 spillover 自癒 ＋ buildAss 視覺修正（2026-12-17）

## 已核實的真實原因

- `alignPlainBlocks` 用「每 block 有聲時長比例」分派歌詞行：`li = [0,1,7,15,19,24,29,30]` → block2 = line 7–14（8 行），block3 = line 15–18。
- block2 音訊範圍 [88,960–136,352 ms] 但只得 line 7–13 的歌聲；line14（13 字）被派入 block2，DP 將 13 字壓入 132,000–134,720 ms，**9/13 字 = 80 ms 下限**（line13 也被擠成 6/10）；block3 開頭 136,352 ms 起掛住 line15，令「家」字拉成 13,520 ms；block3 尾 line17/18 亦 7/7 全 80 ms。
- 人聲 RMS 實測（job big1 `vocals16k.wav`）：line13 尾音至 ~134.35 s；line14 實際唱 139.2–140.1 + 142.85–148.2 s；line15 由 149.05 s 起。VAD 切點 136,352 ms 正確，錯的是**行⇄block 分派**，不是 VAD cut、也不是 DP 本身。

## 修正（KtvPipeline.java）

1. `alignRanges`（只限 plain-text path，`times == null`）：每跑完一個 block，檢查最後一行（≥4 詞）是否 ≥50% 字 duration ≤80 ms；是就將尾行退回下一 block 開頭（`blocks.get(bi+1)[0] = i1`），重跑當前 block。每 block 最多退 2 行，至少保留第一行。log：`spill block ...`。LRC path 不變。
2. `buildAss`：
   - font 56→78、Bold=-1、Outline 3；
   - 每行 `dispStart = max(prevEnd, s-2000)`，有 2 s pre-display；
   - `s - prevEnd ≥ 3 s` → 行首 3 點倒數 `{\kf67}●{\kf67}●{\kf66}● `（合共 200 cs）；
   - `\kf` = 字自身時間（`ce-cs`），詞間空隙另加 `{\k<gap>}`（唔再慢掃）；
   - >11 字且原文有空格 → 最近中點用 `\N` 換行；
   - 空格只保留原文 phrase 邊界（唔再每個中文字之間插空格）。

## 快速測試（沒有重燒 1.5 小時片）

- Build：WSL `:app:assemblePlayDebug` 45 s → `app-play-debug.apk` 141,111,314 B（14:57）。
- `adb install -r` 成功（lastUpdateTime 10:43:59 → 14:58:23）。
- 重用 emulator job `big1` 的 stems；刪 `align_out.tsv` / `align_block_*.tsv`，`am start-foreground-service … --es job big1` 只跑 alignment（280 s），一見 align_out 即 `am force-stop`，**冇跑完 render**。
- Emulator log：
  - `vad nb=7 segs=66 first=6144 last=288352 li=[0, 1, 7, 15, 19, 24, 29, 30]`
  - `spill block 2 -> line 14 tail80=9/13`
  - `spill block 3 -> line 18 tail80=7/7`
  - `spill block 3 -> line 17 tail80=5/7`
  - `align block 2 … lines=7 words=79`；`align block 3 … lines=3 words=31`；`align block 4 … lines=7 words=49`
  - `align ms=335817 rows=297`
- 新 timing（`docs/evidence/20261217_spillover/align_out.tsv`）：
  - line13 129.36–133.52；line14 138.75–148.51（13 字，≤80 ms 只有 1）；line15 148.99–162.83；line16 163.71–178.27；line17 181.30–187.78；line18 189.62–192.50。
- 新 ASS（`docs/evidence/20261217_spillover/karaoke.ass`）用 libass 抽 4 幀：
  - t=137.2 s：line14 的 ●●● 2 s 倒數在跑（第 1 點半白），文字未開掃；
  - t=142.0 s：line14 兩行（「说不爱你容易」／「却逃不过夜的眼」）正常、無越界；
  - t=52.5 s：長句 2 行 `\N` 正常、字級/粗體/outline 正常。
- 未做：完整 1080p render（`work_terryl/android_out/out.mp4` 仍是修正前版本）；release AAB 最後要重編。

## v2 完整 render + iCloud（2026-12-17 16:45）
- 16:38 emulator 冷開（bboot 28.5s；`adb root` 要在 reboot 後重做）→ `am start-foreground-service JobOrchestrator --es job big1` → `resume skip stems`、`skip align (rows=297)` → `ass bytes=6224` → render `openh264 ok=true frames=10880 bytes=189,423,026`（369,870 ms）→ state RENDERED
- 新 out: `work_terryl/android_out/out_v2.mp4` 189,423,026 B；`karaoke_v2.ass`、`lines_v2.tsv`、`align_out_v2.tsv`
- 抽幀：t=137.5 s → 三點倒數（第1白、2-3黃）＋line14 提前黃字；t=142.0 s → line14 兩行、「說不愛你容易」白/「卻」白/「逃不過夜的眼」黃；粗體大字
- iCloud `🎤🎤🎤/林志炫_回家斷了線_Android版.mp4` 已覆蓋為 v2（189,423,026 B）
- git: 2102bd3（已 push origin/main）

## AGY 計劃合規審核 → 第一類快修（21:24–21:31，v3）
- 審核報告存 `docs/P1_PLAN_COMPLIANCE_AGY_20261217.md`：0 硬性違反、5 可接受偏離、3 新捉 bug
- 快修：① minSdk 29→35（避開 API 34 FGS `MissingForegroundServiceTypeException`）② 外部 `out` 副本＋external models mkdirs 加 `FLAG_DEBUGGABLE` gate ③ stage2a 後刪 `stems/target_0..3.wav`（6 分鐘歌省 ~500MB）④ buildAss `longGap` 去 `li>0`（第 0 行長前奏都有 ●●●）⑤ 輸入 >660 s 報錯 ⑥ NewJob 加 Key −12..+12（寫 key.txt）
- Build 140,993,982 B（21:24）→ install → resume big1 → ass 6248 → render 375,312 ms → **out_v3 189,424,248 B**
- 抽幀 t=4.8s：●●●（1 白 2 黃）＋ line0「回家 回家 我需要你」黃字 → iCloud Android版 已換 v3

## 已知殘留（非今次 block 錯派）

- line14 尾字「眼」4.56 s、line16 尾字「边」2.48 s — Qwen DP 將尾字拉長到停頓；屬模型對齊精度，不是行⇄block 錯位。
- line25「而你又怎么能够」4/7 字 ≤80 ms（block 內部，非尾行）— 修正前已存在。
