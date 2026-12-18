package com.ktv.app;

import android.content.Context;
import android.system.Os;
import android.util.Log;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.FFprobeKit;
import com.arthenica.ffmpegkit.MediaInformation;
import com.arthenica.ffmpegkit.ReturnCode;
import com.arthenica.ffmpegkit.StreamInformation;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Formal Step-4 pipeline: source.mp4 -> wav -> demucs -> align -> ASS -> render (mediacodec+pad/crop, fallback openh264). */
public class KtvPipeline {
    static final String TAG = "KTV_PIPE";
    static File logf;
    public static volatile Process curDemucs = null;
    public static volatile boolean thermalPaused = false;

    /** Thermal hook: >= THERMAL_STATUS_SEVERE(3) pauses the demucs child (SIGSTOP); lower resumes (SIGCONT). */
    public static void onThermalStatus(int status) {
        Process p = curDemucs;
        if (p == null) return;
        try {
            int pid = demucsPid();
            if (pid < 0) return;
            if (status >= 3) {
                if (!thermalPaused) {
                    Os.kill(pid, android.system.OsConstants.SIGSTOP);
                    thermalPaused = true;
                    log("thermal status=" + status + " -> SIGSTOP demucs pid=" + pid);
                }
            } else if (thermalPaused) {
                Os.kill(pid, android.system.OsConstants.SIGCONT);
                thermalPaused = false;
                log("thermal status=" + status + " -> SIGCONT demucs pid=" + pid);
            }
        } catch (Throwable t) { log("thermal ctl err " + t); }
    }

    static int demucsPid() {
        File[] ps = new File("/proc").listFiles();
        if (ps == null) return -1;
        for (File d : ps) {
            String n = d.getName();
            if (n.isEmpty() || !Character.isDigit(n.charAt(0))) continue;
            try (java.io.FileInputStream in = new java.io.FileInputStream(new File(d, "cmdline"))) {
                byte[] b = new byte[512];
                int r = in.read(b);
                if (r <= 0) continue;
                String cmd = new String(b, 0, r, "UTF-8");
                if (cmd.contains("demucs")) return Integer.parseInt(n);
            } catch (Throwable ignored) {}
        }
        return -1;
    }

    public static void run(Context ctx, File jobDir, File models) {
        logf = new File(jobDir, "pipe_log.txt");
        try { new FileWriter(logf).close(); } catch (Exception ignored) {}
        try {
            doRun(ctx, jobDir, models);
        } catch (Throwable t) {
            Log.e(TAG, "pipeline failed", t);
            log("FAILED " + t);
            JobState.write(jobDir, "FAILED");
        }
        log("PIPE END");
    }

    static synchronized void log(String s) {
        Log.i(TAG, s);
        try (FileWriter w = new FileWriter(logf, true)) { w.write(s + "\n"); } catch (Exception ignored) {}
    }

    static void doRun(Context ctx, File jobDir, File models) throws Exception {
        File src = new File(jobDir, "source.mp4");
        File work = new File(jobDir, "work");
        work.mkdirs();
        File mix = new File(work, "mix44.wav");
        File stems = new File(work, "stems");
        stems.mkdirs();

        File acc = new File(work, "accomp44.wav");
        File voc16p = new File(work, "vocals16k_pad.wav");
        File voc16 = new File(work, "vocals16k.wav");
        boolean haveStems = acc.exists() && voc16p.exists() && voc16p.length() > 1000;
        double dur;
        if (haveStems) {
            dur = wavDurSec(voc16p);
            log("resume: skip stage0/demucs (existing stems) dur=" + dur);
        } else {
        long t0 = System.currentTimeMillis();
        boolean ok = ff("-y -i " + q(src) + " -vn -ar 44100 -ac 2 -c:a pcm_s16le " + q(mix), "stage0");
        log("stage0 ok=" + ok + " ms=" + (System.currentTimeMillis() - t0));
        if (!ok) throw new Exception("stage0");
        JobState.write(jobDir, "AUDIO_EXTRACTED");

        t0 = System.currentTimeMillis();
        String nativeDir = ctx.getApplicationInfo().nativeLibraryDir;
        ProcessBuilder pb = new ProcessBuilder(nativeDir + "/libdemucs_main.so",
                new File(models, ModelRepository.DEMUCS).getAbsolutePath(),
                mix.getAbsolutePath(), stems.getAbsolutePath(), "1");
        pb.environment().put("LD_LIBRARY_PATH", nativeDir);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        curDemucs = p;
        BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()));
        String ln; int i = 0;
        while ((ln = br.readLine()) != null) { if ((i++ % 100) == 0) log("demucs> " + ln); }
        int code = p.waitFor();
        curDemucs = null;
        log("stage1 demucs exit=" + code + " ms=" + (System.currentTimeMillis() - t0));
        File vocals = new File(stems, "target_3_vocals.wav");
        if (code != 0 || !vocals.exists()) throw new Exception("demucs");

        t0 = System.currentTimeMillis();
        ok = ff("-y -i " + q(new File(stems, "target_0_drums.wav")) + " -i " + q(new File(stems, "target_1_bass.wav"))
                + " -i " + q(new File(stems, "target_2_other.wav"))
                + " -filter_complex [0:a][1:a][2:a]amix=inputs=3:normalize=0,alimiter=limit=0.98:level=false[a] -map [a] -c:a pcm_f32le " + q(acc), "stage1b");
        log("stage1b accomp ok=" + ok + " ms=" + (System.currentTimeMillis() - t0));

        t0 = System.currentTimeMillis();
        ok = ff("-y -i " + q(vocals) + " -ar 16000 -ac 1 -c:a pcm_s16le " + q(voc16), "stage2a");
        log("stage2a voc16k ok=" + ok + " ms=" + (System.currentTimeMillis() - t0));
        if (!ok) throw new Exception("stage2a");
        dur = wavDurSec(voc16);
        int whole = (int) Math.ceil(dur);
        ok = ff("-y -i " + q(voc16) + " -af apad=whole_dur=" + whole + " -c:a pcm_s16le " + q(voc16p), "stage2a_pad");
        log("stage2a pad dur=" + dur + " whole=" + whole + " ok=" + ok + " padDur=" + wavDurSec(voc16p));
        if (!ok) throw new Exception("stage2a_pad");
        // free the 4 stems (float32 wav ~120MB each for a 6-min song) after voc16k is built
        try {
            new File(stems, "target_0_drums.wav").delete();
            new File(stems, "target_1_bass.wav").delete();
            new File(stems, "target_2_other.wav").delete();
            vocals.delete();
            log("stems cleaned");
        } catch (Throwable ignored) {}
        }
        if (dur > 660.0) throw new Exception("input too long: " + dur + "s > 10 min");
        JobState.write(jobDir, "SEPARATED");

        // ---- align ----
        File aModels = ModelRepository.alignDir(models);
        File align = new File(jobDir, "align");
        align.mkdirs();
        File alignOut = new File(jobDir, "align_out.tsv");
        boolean haveAlign = alignOut.exists() && alignOut.length() > 0;
        File realignF = new File(jobDir, "realign.txt");
        if (realignF.exists()) {
            realignF.delete();
            alignOut.delete();
            haveAlign = false;
            log("realign flag: re-running align (skip demucs)");
        }
        if (haveAlign) {
            log("resume: skip align (existing rows=" + countNonEmpty(alignOut) + ")");
        } else {
        long t0 = System.currentTimeMillis();
        File lrcF = new File(jobDir, "lrc.txt");
        String langS = readText(new File(jobDir, "lang.txt")).trim();
        if (lrcF.exists()) {
            alignBlocks(jobDir, align, aModels, lrcF, voc16, dur, alignOut, langS);
        } else if (dur > 45.0 && alignPlainBlocks(jobDir, align, aModels, voc16, dur, alignOut, langS)) {
            // VAD segmented path done
        } else {
        Files.copy(voc16p.toPath(), new File(align, "block.wav").toPath(), StandardCopyOption.REPLACE_EXISTING);
        Files.copy(new File(jobDir, "lyrics.txt").toPath(), new File(align, "words.txt").toPath(), StandardCopyOption.REPLACE_EXISTING);
        writeText(new File(align, "lang.txt"), readText(new File(jobDir, "lang.txt")).trim());
        writeText(new File(align, "dur.txt"), String.valueOf(dur));
        OnnxAligner.run(align, aModels, alignOut);
        }
        log("align ms=" + (System.currentTimeMillis() - t0) + " rows=" + countNonEmpty(alignOut));
        }
        JobState.write(jobDir, "ALIGNED");

        File ass = new File(jobDir, "karaoke.ass");
        buildAss(jobDir, align, aModels, ass);
        log("ass bytes=" + ass.length());

        try {
            File vocAn = new File(work, "vocals16k_pad.wav");
            if (vocAn.exists()) {
                long ta = System.currentTimeMillis();
                String anTxt = AudioAnalysis.analyze(vocAn, new File(jobDir, "analysis.txt"));
                log("analysis ms=" + (System.currentTimeMillis() - ta) + " " + anTxt.replace('\n', ' '));
            }
        } catch (Throwable t) { log("analysis failed " + t); }

        File keyF = new File(jobDir, "key.txt");
        if (keyF.exists()) {
            try {
                int semi = Integer.parseInt(readText(keyF).trim());
                if (semi != 0) {
                    File accKey = new File(jobDir, "work/accomp44_key" + (semi > 0 ? "p" : "m") + Math.abs(semi) + ".wav");
                    if (!accKey.exists() || accKey.length() < 1000) {
                        long tk = System.currentTimeMillis();
                        int rc = PitchShift.shift(acc, accKey, (float) semi);
                        log("pitch shift " + semi + " rc=" + rc + " ms=" + (System.currentTimeMillis() - tk));
                    }
                    if (accKey.exists() && accKey.length() > 1000) acc = accKey;
                }
            } catch (Throwable t) { log("pitch err " + t); }
        }
        render(ctx, jobDir, src, acc, ass, models);

        // copy out to external (debug convenience; release skips to avoid duplicate 180MB per song)
        try {
            if ((ctx.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                File ext = new File(ctx.getExternalFilesDir(null), "out");
                ext.mkdirs();
                Files.copy(new File(jobDir, "out.mp4").toPath(), new File(ext, "out_" + jobDir.getName() + ".mp4").toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Throwable ignored) {}
    }

    static void render(Context ctx, File jobDir, File src, File acc, File ass, File models) throws Exception {
        int w = 0, h = 0;
        try {
            MediaInformation mi = FFprobeKit.getMediaInformation(src.getAbsolutePath()).getMediaInformation();
            if (mi != null) {
                for (StreamInformation st : mi.getStreams()) {
                    if ("video".equals(st.getType())) { w = (int) (long) st.getWidth(); h = (int) (long) st.getHeight(); break; }
                }
            }
        } catch (Throwable ignored) {}
        int ew = w & ~1, eh = h & ~1;
        int padW = (16 - (ew % 16)) % 16, padH = (16 - (eh % 16)) % 16;
        String evenF = (w != ew || h != eh) ? ("scale=" + ew + ":" + eh + ",") : "";
        File fonts = ModelRepository.fontsDir(models);
        String af = "ass=" + ass.getAbsolutePath() + ":fontsdir=" + fonts.getAbsolutePath();
        File out = new File(jobDir, "out.mp4");
        if (out.exists()) out.delete();
        long t0 = System.currentTimeMillis();

        if (w <= 0 || h <= 0) {
            // audio-only input (FR-01): render a 1280×720 black canvas with ASS + accompaniment
            boolean ok = ff("-y -f lavfi -i color=c=black:s=1280x720:r=30 -i " + q(acc) + " -map 0:v:0 -map 1:a:0 -vf " + af
                    + ",format=nv12 -c:v libopenh264 -b:v 4M -c:a aac -b:a 192k -shortest " + q(out), "render_black");
            int fr2 = videoFrames(out);
            if (!(ok && fr2 > 0)) {
                if (out.exists()) out.delete();
                File png = new File(jobDir, "black.png");
                try (java.io.InputStream in = ctx.getAssets().open("black.png"); java.io.FileOutputStream fo = new java.io.FileOutputStream(png)) {
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
                } catch (Throwable t) { log("black.png asset err " + t); }
                if (png.exists()) {
                    String durS = String.format(java.util.Locale.US, "%.3f", wavDurSec(acc));
                    ok = ff("-y -loop 1 -framerate 30 -i " + q(png) + " -i " + q(acc) + " -map 0:v:0 -map 1:a:0 -vf " + af
                            + ",format=nv12 -t " + durS + " -c:v libopenh264 -b:v 4M -c:a aac -b:a 192k " + q(out), "render_black_png");
                    fr2 = videoFrames(out);
                }
            }
            log("render audio-only ok=" + ok + " frames=" + fr2 + " bytes=" + out.length());
            if (!(ok && fr2 > 0)) throw new Exception("render audio-only failed");
            JobState.write(jobDir, "RENDERED");
            return;
        }

        boolean mc = false;
        if (w > 0 && h > 0) {
            if (padW == 0 && padH == 0) {
                mc = ff("-y -i " + q(src) + " -i " + q(acc) + " -map 0:v:0 -map 1:a:0 -vf " + af + ","
                        + evenF + "format=nv12 -c:v h264_mediacodec -b:v 8M -c:a aac -b:a 192k -shortest " + q(out), "render_mc");
            } else {
                File padF = new File(jobDir, "tmp_pad.mp4");
                if (padF.exists()) padF.delete();
                boolean ok1 = ff("-y -i " + q(src) + " -i " + q(acc) + " -map 0:v:0 -map 1:a:0 -vf " + af + ","
                        + evenF + "pad=" + (ew + padW) + ":" + (eh + padH) + ":0:0:black,format=nv12"
                        + " -c:v h264_mediacodec -b:v 8M -c:a aac -b:a 192k -shortest " + q(padF), "render_mc_pad");
                if (ok1) {
                    mc = ff("-y -i " + q(padF) + " -c copy -bsf:v h264_metadata=crop_right=" + padW
                            + ":crop_bottom=" + padH + " " + q(out), "render_mc_crop");
                }
            }
        }
        int[] d = videoDims(out);
        int fr = videoFrames(out);
        boolean mcGood = mc && w > 0 && d[0] == ew && d[1] == eh && fr > 0;
        log("render mc=" + mc + " dims=" + d[0] + "x" + d[1] + " want " + ew + "x" + eh + " frames=" + fr + " good=" + mcGood);
        boolean done = mcGood;
        if (!done) {
            if (out.exists()) out.delete();
            boolean ok = ff("-y -i " + q(src) + " -i " + q(acc) + " -map 0:v:0 -map 1:a:0 -vf " + af
                    + ",scale=trunc(iw/2)*2:trunc(ih/2)*2,format=nv12 -c:v libopenh264 -b:v 4M -c:a aac -b:a 192k -shortest " + q(out), "render_oh");
            int fr2 = videoFrames(out);
            log("render openh264 ok=" + ok + " frames=" + fr2 + " bytes=" + out.length());
            done = ok && fr2 > 0;
        }
        log("render done=" + done + " ms=" + (System.currentTimeMillis() - t0) + " bytes=" + out.length());
        if (!done) throw new Exception("render failed");
        JobState.write(jobDir, "RENDERED");
    }

    // ---------------- helpers ----------------

    static void link(File target, File link) throws Exception {
        if (link.exists() || Files.isSymbolicLink(link.toPath())) link.delete();
        Os.symlink(target.getAbsolutePath(), link.getAbsolutePath());
    }

    static String q(File f) { return "\"" + f.getAbsolutePath() + "\""; }

    static boolean ff(String args, String name) {
        FFmpegSession s = FFmpegKit.execute(args);
        ReturnCode rc = s.getReturnCode();
        boolean ok = ReturnCode.isSuccess(rc);
        if (!ok) {
            String out = s.getOutput();
            String tail = out == null ? "" : out.substring(Math.max(0, out.length() - 300)).replace('\n', ' ');
            log(name + " FAIL rc=" + rc + " tail=" + tail);
        }
        return ok;
    }

    static int[] videoDims(File f) {
        int[] r = {0, 0};
        if (!f.exists()) return r;
        try {
            MediaInformation mi = FFprobeKit.getMediaInformation(f.getAbsolutePath()).getMediaInformation();
            if (mi != null) for (StreamInformation st : mi.getStreams()) {
                if ("video".equals(st.getType())) { r[0] = (int) (long) st.getWidth(); r[1] = (int) (long) st.getHeight(); break; }
            }
        } catch (Throwable ignored) {}
        return r;
    }

    static int videoFrames(File f) {
        if (!f.exists()) return -1;
        try {
            MediaInformation mi = FFprobeKit.getMediaInformation(f.getAbsolutePath()).getMediaInformation();
            if (mi == null) return -1;
            for (StreamInformation st : mi.getStreams()) {
                if ("video".equals(st.getType())) {
                    JSONObject props = st.getAllProperties();
                    String nb = props != null ? props.optString("nb_frames", null) : null;
                    if (nb != null && !nb.isEmpty() && !"null".equals(nb)) {
                        try { return Integer.parseInt(nb); } catch (Exception ignored) {}
                    }
                    return 1;
                }
            }
        } catch (Throwable ignored) {}
        return -1;
    }

    static Integer parseLrcTime(String tag) {
        int c = tag.indexOf(':');
        if (c < 1) return null;
        if (!Character.isDigit(tag.charAt(0))) return null;
        try {
            int m = Integer.parseInt(tag.substring(0, c).trim());
            String rest = tag.substring(c + 1).trim();
            int dot = rest.indexOf('.');
            int sec, fracMs = 0;
            if (dot < 0) {
                sec = Integer.parseInt(rest);
            } else {
                sec = Integer.parseInt(rest.substring(0, dot));
                String f = rest.substring(dot + 1);
                for (int i = 0; i < f.length(); i++) if (!Character.isDigit(f.charAt(i))) return null;
                if (f.length() == 1) fracMs = Integer.parseInt(f) * 100;
                else if (f.length() == 2) fracMs = Integer.parseInt(f) * 10;
                else if (f.length() == 3) fracMs = Integer.parseInt(f);
                else fracMs = Integer.parseInt(f.substring(0, 3));
            }
            return m * 60000 + sec * 1000 + fracMs;
        } catch (Exception e) { return null; }
    }

    static void alignBlocks(File jobDir, File align, File aModels, File lrcFile, File voc16, double dur,
                            File alignOut, String lang) throws Exception {
        java.util.List<Integer> ptime = new java.util.ArrayList<>();
        java.util.List<String> ptext = new java.util.ArrayList<>();
        java.util.List<Integer> blankTimes = new java.util.ArrayList<>();
        for (String ln : Files.readAllLines(lrcFile.toPath(), StandardCharsets.UTF_8)) {
            ln = ln.trim();
            if (ln.isEmpty() || !ln.startsWith("[")) continue;
            java.util.List<Integer> tags = new java.util.ArrayList<>();
            String rest = ln;
            while (rest.startsWith("[")) {
                int rb = rest.indexOf(']');
                if (rb < 2) break;
                Integer t = parseLrcTime(rest.substring(1, rb).trim());
                if (t != null) tags.add(t);
                rest = rest.substring(rb + 1).trim();
            }
            if (tags.isEmpty()) continue;
            String text = rest.trim();
            if (text.isEmpty()) { for (int t : tags) blankTimes.add(t); continue; }
            for (int t : tags) { ptime.add(t); ptext.add(text); }
        }
        if (ptime.isEmpty()) throw new Exception("lrc parse empty");
        Integer[] order = new Integer[ptime.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> Integer.compare(ptime.get(a), ptime.get(b)));
        int n = order.length;
        int[] times = new int[n];
        String[] texts = new String[n];
        for (int i = 0; i < n; i++) { times[i] = ptime.get(order[i]); texts[i] = ptext.get(order[i]); }
        java.util.Collections.sort(blankTimes);

        int blockMax = 45000;
        try {
            File bf = new File(jobDir, "blockmax.txt");
            if (bf.exists()) blockMax = (int) (Double.parseDouble(readText(bf).trim()) * 1000);
        } catch (Exception ignored) {}
        java.util.List<int[]> groups = new java.util.ArrayList<>();
        int i = 0;
        while (i < n) {
            int start = times[i];
            int j = i;
            while (j + 1 < n && (times[j + 1] - start) <= blockMax) j++;
            groups.add(new int[]{i, j});
            i = j + 1;
        }
        java.util.List<int[]> blocks = new java.util.ArrayList<>();
        int durMs = (int) Math.round(dur * 1000);
        for (int[] g : groups) {
            int i0 = g[0], i1 = g[1];
            int bStart = Math.max(0, times[i0] - 300);
            int bEnd = (i1 + 1 < n ? times[i1 + 1] : durMs);
            bEnd = Math.min(bEnd, times[i1] + 12000);
            for (int bt : blankTimes) { if (bt > times[i1]) { bEnd = Math.min(bEnd, bt); break; } }
            bEnd = Math.min(bEnd, durMs);
            if (bEnd > bStart) blocks.add(new int[]{i0, i1, bStart, bEnd});
        }
        alignRanges(jobDir, align, aModels, voc16, durMs, alignOut, lang, blocks, texts, times);
    }

    /** blocks: {lineFrom, lineTo, bStartMs, bEndMs}; times != null → LRC anchors per line start. */
    static void alignRanges(File jobDir, File align, File aModels, File voc16, int durMs, File alignOut,
                            String lang, java.util.List<int[]> blocks, String[] texts, int[] times) throws Exception {
        short[] all = readWavSamples(voc16);
        int sr = 16000;
        AlignerTokenizer tk = OnnxAligner.getTokenizer(aModels);
        StringBuilder sb = new StringBuilder();
        int idx = 0, k = 0;
        try {
            for (int bi = 0; bi < blocks.size(); bi++) {
                int[] g = blocks.get(bi);
                int i0 = g[0], i1 = g[1], bStart = g[2], bEnd = g[3];
                if (bEnd <= bStart) continue;
                int guard = 0;
                while (true) {
                int s0 = (int) ((long) bStart * sr / 1000);
                int s1 = (int) Math.min(all.length, (long) bEnd * sr / 1000);
                int nn = s1 - s0;
                int padN = ((nn + sr - 1) / sr) * sr;
                short[] slice = new short[Math.max(padN, sr)];
                System.arraycopy(all, s0, slice, 0, Math.max(0, Math.min(nn, slice.length)));
                writeWav16(new File(align, "block.wav"), slice, sr);
                StringBuilder tb = new StringBuilder();
                java.util.List<Integer> cnt = new java.util.ArrayList<>();
                for (int li = i0; li <= i1; li++) {
                    if (tb.length() > 0) tb.append('\n');
                    tb.append(texts[li]);
                    cnt.add(tk.splitWords(texts[li], lang).size());
                }
                writeText(new File(align, "words.txt"), tb.toString());
                writeText(new File(align, "lang.txt"), lang);
                writeText(new File(align, "dur.txt"), String.valueOf((bEnd - bStart) / 1000.0));
                int sum = 0; for (int c : cnt) sum += c;
                int[] aLo = null, aHi = null;
                if (times != null) {
                    aLo = new int[sum]; aHi = new int[sum];
                    java.util.Arrays.fill(aLo, -1);
                    int off = 0;
                    for (int q = 0; q <= i1 - i0; q++) {
                        int slot = (times[i0 + q] - bStart) / 80;
                        aLo[off] = Math.max(0, slot - 15);
                        aHi[off] = slot + 25;
                        off += cnt.get(q);
                    }
                }
                File bout = new File(jobDir, "align_block_" + k + ".tsv");
                OnnxAligner.run(align, aModels, bout, aLo, aHi);
                java.util.List<String[]> rows = new java.util.ArrayList<>();
                for (String ln : Files.readAllLines(bout.toPath(), StandardCharsets.UTF_8)) {
                    if (ln.trim().isEmpty()) continue;
                    String[] p = ln.split("\t");
                    if (p.length < 4) continue;
                    rows.add(p);
                }
                // Plain-text (VAD) path: a tail line whose words all collapsed onto the 80 ms
                // minimum slot means the line actually belongs to the NEXT block. Move it over
                // and re-align this block (max 2 lines; keep at least the first line).
                if (times == null && bi < blocks.size() - 1 && i1 > i0 && guard < 2) {
                    int cLast = cnt.get(cnt.size() - 1);
                    if (cLast >= 4 && rows.size() >= cLast) {
                        int n80 = 0;
                        for (int q = rows.size() - cLast; q < rows.size(); q++) {
                            int s = Integer.parseInt(rows.get(q)[2]);
                            int e2 = Integer.parseInt(rows.get(q)[3]);
                            if (e2 - s <= 80) n80++;
                        }
                        if (n80 * 2 >= cLast) {
                            i1--;
                            blocks.get(bi + 1)[0] = i1 + 1;
                            guard++;
                            log("spill block " + k + " -> line " + (i1 + 1) + " tail80=" + n80 + "/" + cLast);
                            continue;
                        }
                    }
                }
                int w = 0;
                for (String[] p : rows) {
                    int s = Integer.parseInt(p[2]) + bStart;
                    int e = Integer.parseInt(p[3]) + bStart;
                    sb.append(idx++).append('\t').append(p[1]).append('\t').append(s).append('\t').append(e).append('\n');
                    w++;
                }
                log("align block " + k + " [" + bStart + "-" + bEnd + "] lines=" + (i1 - i0 + 1) + " words=" + w);
                k++;
                break;
                }
            }
        } finally {
            OnnxAligner.closeCache();
        }
        // enforce global monotonic order across blocks
        int prevEnd = 0;
        StringBuilder sb2 = new StringBuilder();
        for (String ln : sb.toString().split("\n")) {
            if (ln.trim().isEmpty()) continue;
            String[] p = ln.split("\t");
            int s = Integer.parseInt(p[2]), e = Integer.parseInt(p[3]);
            if (s < prevEnd) s = prevEnd;
            if (e < s) e = s;
            prevEnd = e;
            sb2.append(p[0]).append('\t').append(p[1]).append('\t').append(s).append('\t').append(e).append('\n');
        }
        writeText(alignOut, sb2.toString());
    }

    /** Plain text (no LRC): Silero VAD → speech segs → cut blocks at silence gaps → assign lines by voiced share. */
    static boolean alignPlainBlocks(File jobDir, File align, File aModels, File voc16, double dur,
                                    File alignOut, String lang) {
        try {
            File vadModel = new File(aModels, "silero_vad_16k_sequence.onnx");
            if (!vadModel.exists()) { log("vad model missing"); return false; }
            short[] pcm = readWavSamples(voc16);
            float[] probs = SileroVad.probs(pcm, vadModel);
            int nw = probs.length;
            if (nw == 0) return false;
            int durMs = (int) Math.round(dur * 1000);
            java.util.List<int[]> segs = new java.util.ArrayList<>();
            int runStart = -1, lastEnd = -1;
            for (int i = 0; i < nw; i++) {
                if (probs[i] > 0.5f) {
                    int t0 = i * 32, t1 = t0 + 32;
                    if (runStart < 0) { runStart = t0; lastEnd = t1; }
                    else if (t0 - lastEnd <= 200) lastEnd = t1;
                    else { segs.add(new int[]{runStart, lastEnd}); runStart = t0; lastEnd = t1; }
                }
            }
            if (runStart >= 0) segs.add(new int[]{runStart, lastEnd});
            java.util.List<int[]> segs2 = new java.util.ArrayList<>();
            for (int[] s : segs) if (s[1] - s[0] >= 250) segs2.add(s);
            if (segs2.isEmpty()) { log("vad: no speech"); return false; }
            int firstVoiced = segs2.get(0)[0], lastVoiced = segs2.get(segs2.size() - 1)[1];
            int maxBlock = 45000;
            try { File bf = new File(jobDir, "blockmax.txt"); if (bf.exists()) maxBlock = (int) (Double.parseDouble(readText(bf).trim()) * 1000); } catch (Exception ignored) {}
            java.util.List<int[]> ranges = new java.util.ArrayList<>();
            File vbf = new File(jobDir, "vad_blocks.txt");
            if (vbf.exists()) {
                try {
                    int prev = 0;
                    for (String ln : java.nio.file.Files.readAllLines(vbf.toPath())) {
                        String[] t = ln.trim().split("\\s+");
                        if (t.length < 2) continue;
                        int a = Integer.parseInt(t[0]), b = Integer.parseInt(t[1]);
                        if (a >= 0 && b > a && a >= prev) { ranges.add(new int[]{a, b}); prev = b; }
                    }
                } catch (Throwable t) { ranges.clear(); }
                if (!ranges.isEmpty()) log("vad override blocks=" + ranges.size());
            }
            int cur = Math.max(0, firstVoiced - 300);
            int endMs = Math.min(durMs, lastVoiced + 500);
            if (ranges.isEmpty()) {
                while (cur < endMs) {
                    if (endMs - cur <= maxBlock + 3000) { ranges.add(new int[]{cur, endMs}); break; }
                    int lo = cur + Math.max(5000, maxBlock - 15000), hi = cur + maxBlock + 3000;
                    int bestMid = -1, bestGap = -1;
                    for (int i = 0; i + 1 < segs2.size(); i++) {
                        int gap = segs2.get(i + 1)[0] - segs2.get(i)[1];
                        int mid = (segs2.get(i + 1)[0] + segs2.get(i)[1]) / 2;
                        if (mid >= lo && mid <= hi && gap > bestGap) { bestGap = gap; bestMid = mid; }
                    }
                    if (bestMid < 0) bestMid = cur + maxBlock;
                    ranges.add(new int[]{cur, bestMid});
                    cur = bestMid;
                }
            }
            try {
                StringBuilder vb = new StringBuilder();
                for (int[] r : ranges) vb.append(r[0]).append(' ').append(r[1]).append('\n');
                writeText(vbf, vb.toString());
            } catch (Exception ignored) {}
            int nb = ranges.size();
            String[] texts = readText(new File(jobDir, "lyrics.txt")).replace("\r", "").split("\n");
            int nl = texts.length;
            if (nb > nl) { log("vad blocks " + nb + " > lines " + nl); return false; }
            int[] voiced = new int[nb];
            for (int b = 0; b < nb; b++) {
                int bs = ranges.get(b)[0], be = ranges.get(b)[1];
                for (int[] sg : segs2) {
                    int ov = Math.min(be, sg[1]) - Math.max(bs, sg[0]);
                    if (ov > 0) voiced[b] += ov;
                }
            }
            int total = 0; for (int v : voiced) total += v;
            if (total <= 0) return false;
            int[] li = new int[nb + 1];
            int cum = 0;
            for (int b = 0; b < nb - 1; b++) {
                cum += voiced[b];
                int x = (int) Math.round((double) cum / total * nl);
                int minIdx = li[b] + 1;
                int maxIdx = nl - (nb - 1 - b);
                if (x < minIdx) x = minIdx;
                if (x > maxIdx) x = maxIdx;
                li[b + 1] = x;
            }
            li[nb] = nl;
            java.util.List<int[]> blocks = new java.util.ArrayList<>();
            for (int b = 0; b < nb; b++) blocks.add(new int[]{li[b], li[b + 1] - 1, ranges.get(b)[0], ranges.get(b)[1]});
            log("vad nb=" + nb + " segs=" + segs2.size() + " first=" + firstVoiced + " last=" + lastVoiced + " li=" + java.util.Arrays.toString(li));
            alignRanges(jobDir, align, aModels, voc16, durMs, alignOut, lang, blocks, texts, null);
            return true;
        } catch (Throwable t) {
            log("alignPlainBlocks err " + t);
            try { OnnxAligner.closeCache(); } catch (Throwable ignored) {}
            return false;
        }
    }

    static short[] readWavSamples(File f) throws Exception {
        byte[] b = Files.readAllBytes(f.toPath());
        int pos = -1;
        for (int i = 12; i + 8 <= b.length; i++) {
            if (b[i] == 'd' && b[i + 1] == 'a' && b[i + 2] == 't' && b[i + 3] == 'a') { pos = i + 8; break; }
        }
        if (pos < 0) return new short[0];
        int n = (b.length - pos) / 2;
        short[] s = new short[n];
        for (int i = 0; i < n; i++) s[i] = (short) ((b[pos + 2 * i] & 0xff) | (b[pos + 2 * i + 1] << 8));
        return s;
    }

    static void writeWav16(File f, short[] s, int sr) throws Exception {
        int dataLen = s.length * 2;
        ByteBuffer bb = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN);
        bb.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        bb.putInt(36 + dataLen);
        bb.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        bb.put("fmt ".getBytes(StandardCharsets.US_ASCII));
        bb.putInt(16);
        bb.putShort((short) 1);
        bb.putShort((short) 1);
        bb.putInt(sr);
        bb.putInt(sr * 2);
        bb.putShort((short) 2);
        bb.putShort((short) 16);
        bb.put("data".getBytes(StandardCharsets.US_ASCII));
        bb.putInt(dataLen);
        for (short v : s) bb.putShort(v);
        Files.write(f.toPath(), bb.array());
    }

    static double wavDurSec(File f) {
        try {
            byte[] b = Files.readAllBytes(f.toPath());
            for (int i = 12; i + 8 <= b.length; i++) {
                if (b[i] == 'd' && b[i + 1] == 'a' && b[i + 2] == 't' && b[i + 3] == 'a') {
                    int size = (b[i + 4] & 0xff) | ((b[i + 5] & 0xff) << 8) | ((b[i + 6] & 0xff) << 16) | ((b[i + 7] & 0xff) << 24);
                    return (size / 2.0) / 16000.0;
                }
            }
        } catch (Exception ignored) {}
        return 0;
    }

    static String readText(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    static void writeText(File f, String s) throws Exception {
        FileWriter w = new FileWriter(f);
        w.write(s);
        w.close();
    }

    static int countNonEmpty(File f) throws Exception {
        int n = 0;
        if (f.exists()) for (String l : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) if (!l.trim().isEmpty()) n++;
        return n;
    }

    static String ts(int ms) {
        int h = ms / 3600000, m = (ms % 3600000) / 60000, s = (ms % 60000) / 1000, cs = (ms % 1000) / 10;
        return String.format("%d:%02d:%02d.%02d", h, m, s, cs);
    }

    static void buildAss(File jobDir, File align, File aModels, File assOut) throws Exception {
        String lyrics = readText(new File(jobDir, "lyrics.txt"));
        String lang = readText(new File(jobDir, "lang.txt")).trim();
        String[] lines = lyrics.replace("\r", "").split("\n");
        String[] trans = null;
        File tf = new File(jobDir, "trans.txt");
        if (tf.exists()) trans = readText(tf).replace("\r", "").split("\n");

        AlignerTokenizer tok = new AlignerTokenizer(new File(aModels, "tok"));
        List<Integer> counts = new ArrayList<>();
        for (String l : lines) counts.add(tok.splitWords(l, lang).size());

        List<Integer> ss = new ArrayList<>(), es = new ArrayList<>();
        List<String> wtext = new ArrayList<>();
        for (String ln : Files.readAllLines(new File(jobDir, "align_out.tsv").toPath(), StandardCharsets.UTF_8)) {
            if (ln.trim().isEmpty()) continue;
            String[] p = ln.split("\t");
            if (p.length < 4) continue;
            ss.add(Integer.parseInt(p[2]));
            es.add(Integer.parseInt(p[3]));
            wtext.add(p[1]);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("[Script Info]\nScriptType: v4.00+\nPlayResX: 1280\nPlayResY: 720\nWrapStyle: 2\n\n");
        sb.append("[V4+ Styles]\nFormat: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n");
        sb.append("Style: Karaoke,Noto Sans CJK TC,78,&H00FFFFFF,&H0000CCFF,&H00000000,&H80000000,-1,0,0,0,100,100,0,0,1,3,0,2,30,30,40,1\n\n");
        sb.append("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n");
        int wi = 0;
        int prevEnd = 0;
        StringBuilder lb = new StringBuilder();
        for (int li = 0; li < lines.length; li++) {
            int c = counts.get(li);
            if (c <= 0 || wi + c > ss.size()) continue;
            int s = ss.get(wi), e = es.get(wi + c - 1);
            lb.append(li).append('\t').append(wi).append('\t').append(wi + c).append('\t')
              .append(s).append('\t').append(e).append('\t').append(lines[li].trim().replace("\t", " ")).append('\n');
            // Phrase boundaries: split on the original whitespace so spaces only appear between
            // phrases (Chinese words are per-character tokens, not space-separated words).
            String[] segs = lines[li].trim().split("\\s+");
            java.util.List<Integer> segEnds = new java.util.ArrayList<>();
            int acc = 0;
            for (String sg : segs) {
                acc += tok.splitWords(sg, lang).size();
                segEnds.add(acc);
            }
            boolean segOk = segEnds.size() > 1 && acc == c;
            int totalCp = 0;
            for (int j = 0; j < c; j++) {
                String wd = wtext.get(wi + j);
                totalCp += wd.codePointCount(0, wd.length());
            }
            int wrapAfter = -1;
            if (segOk && totalCp > 11) {
                int best = Integer.MAX_VALUE, pref = 0;
                for (int q = 0; q < segEnds.size() - 1; q++) {
                    pref = 0;
                    for (int j = 0; j < segEnds.get(q); j++) {
                        String wd = wtext.get(wi + j);
                        pref += wd.codePointCount(0, wd.length());
                    }
                    int d = Math.abs(pref * 2 - totalCp);
                    if (d < best) { best = d; wrapAfter = segEnds.get(q); }
                }
            }
            int dispStart = Math.max(prevEnd, s - 2000);
            if (dispStart > s) dispStart = s;
            int leadCs = (s - dispStart) / 10;
            boolean longGap = (s - prevEnd) >= 3000;
            StringBuilder kt = new StringBuilder();
            if (longGap) {
                kt.append("{\\kf67}●{\\kf67}●{\\kf66}● ");
            } else if (leadCs > 0) {
                kt.append("{\\k").append(leadCs).append('}');
            }
            for (int j = 0; j < c; j++) {
                String wd = wtext.get(wi + j);
                int[] cps = wd.codePoints().toArray();
                int n = cps.length;
                if (n == 0) continue;
                int wS = ss.get(wi + j), wE = es.get(wi + j);
                for (int k = 0; k < n; k++) {
                    double cs = wS + (wE - wS) * (double) k / n;
                    double ce = wS + (wE - wS) * (double) (k + 1) / n;
                    int dur = (int) Math.round((ce - cs) / 10.0);
                    if (dur < 1) dur = 1;
                    kt.append("{\\kf").append(dur).append('}').appendCodePoint(cps[k]);
                }
                if (j + 1 < c) {
                    int nxtS = ss.get(wi + j + 1);
                    if (nxtS > wE) {
                        int gcs = (int) Math.round((nxtS - wE) / 10.0);
                        if (gcs > 0) kt.append("{\\k").append(gcs).append('}');
                    }
                    if (segOk) {
                        int done = j + 1;
                        if (segEnds.contains(done)) kt.append(done == wrapAfter ? "\\N" : " ");
                    } else if (lines[li].indexOf(' ') >= 0) {
                        kt.append(' ');
                    }
                }
            }
            String text = kt.toString();
            if (trans != null && li < trans.length && !trans[li].trim().isEmpty()) text += "\\N" + trans[li].trim();
            sb.append("Dialogue: 0,").append(ts(dispStart)).append(',').append(ts(e)).append(",Karaoke,,0,0,0,,").append(text).append('\n');
            prevEnd = e;
            wi += c;
        }
        writeText(new File(jobDir, "lines.tsv"), lb.toString());
        FileWriter w = new FileWriter(assOut);
        w.write(sb.toString());
        w.close();
    }
}
