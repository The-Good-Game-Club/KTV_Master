# P1 Step 4a — AGY follow-up fixes（2026-12-16）

1. **字型換走 msjh.ttc（版權）** → `NotoSansCJK-Regular.ttc`（19.5 MB，OFL）；ASS `Fontname` → **Noto Sans CJK TC**
   - emulator internal `files/models/fonts/NotoSansCJK-Regular.ttc`（msjh.ttc 已刪）
   - 抽 frame 驗證：韓文渲染清晰、無 tofu（frame_app_1s.png）
2. **Resume / 10 秒重燒**：`KtvPipeline` 檢查 `work/accomp44.wav` & `work/vocals16k_pad.wav` 存在 → `resume: skip stage0/demucs`；`align_out.tsv` 存在 → `resume: skip align`
   - emulator 重跑 job j3：skip demucs + skip align → ASS 0.65 s → render 14.9 s（emulator）→ 全程 **17.4 s** → RENDERED
   - log：`resume: skip stage0/demucs (existing stems) dur=16.0`、`resume: skip align (existing rows=9)`
3. **RenderStage 通用 pad**：`ew = w & ~1`、`eh = h & ~1`；`padW=(16-(ew%16))%16`、`padH=(16-(eh%16))%16`；奇數邊先 `scale=ew:eh`；任何 aspect（直向/超寬）通用；驗收 `dims == ew x eh && frames>0`
4. **其他**：`OnnxAligner.run(alignDir, modelsDir, outFile)`（唔再 symlink；mel_filters/tok/models 由 modelsDir 讀）；MainActivity onCreate 先 `getExternalFilesDir(null)/models.mkdirs()`（app uid 建目錄 → 之後 adb push 唔會 EACCES）
