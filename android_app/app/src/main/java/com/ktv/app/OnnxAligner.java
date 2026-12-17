package com.ktv.app;

import android.util.Log;

import org.jtransforms.fft.DoubleFFT_1D;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/** P1-1: Qwen3-ForcedAligner ONNX q8 pipeline on Android (mel + token ids + 3 graphs). */
public class OnnxAligner {
    private static final String TAG = "KTVP0B";

    static final long TOK_AUDIO_START = 151669L;
    static final long TOK_AUDIO_END = 151670L;
    static final long TOK_AUDIO_PAD = 151676L;
    static final long TOK_TIMESTAMP = 151705L;

    static final int N_FFT = 400;
    static final int HOP = 160;
    static final int N_MEL = 128;
    static final int N_FREQ = 201;
    static final int WIN = 800; // n_window_infer frames = 8 s

    static final class Holder {
        String dir;
        OrtEnvironment env;
        OrtSession.SessionOptions so;
        OrtSession sae, set, sm;
        AlignerTokenizer tok;
        float[] melFilters;
    }
    private static Holder cached;

    static synchronized Holder getHolder(File modelsDir) throws Exception {
        String key = modelsDir.getAbsolutePath();
        if (cached != null && key.equals(cached.dir)) return cached;
        closeCache();
        Holder h = new Holder();
        h.dir = key;
        h.env = OrtEnvironment.getEnvironment();
        h.so = new OrtSession.SessionOptions();
        h.so.setIntraOpNumThreads(4);
        h.sae = h.env.createSession(new File(modelsDir, "audio_encoder_q8.onnx").getAbsolutePath(), h.so);
        h.set = h.env.createSession(new File(modelsDir, "embed_tokens_q8.onnx").getAbsolutePath(), h.so);
        h.sm = h.env.createSession(new File(modelsDir, "model_q8.onnx").getAbsolutePath(), h.so);
        h.melFilters = readFloatsLE(new File(modelsDir, "mel_filters.bin"));
        h.tok = new AlignerTokenizer(new File(modelsDir, "tok"));
        cached = h;
        return h;
    }

    static synchronized AlignerTokenizer getTokenizer(File modelsDir) throws Exception {
        return getHolder(modelsDir).tok;
    }

    public static synchronized void closeCache() {
        if (cached == null) return;
        try { cached.sae.close(); } catch (Throwable ignored) {}
        try { cached.set.close(); } catch (Throwable ignored) {}
        try { cached.sm.close(); } catch (Throwable ignored) {}
        try { cached.so.close(); } catch (Throwable ignored) {}
        cached = null;
    }

    public static void run(File alignDir, File modelsDir, File outFile) throws Exception {
        run(alignDir, modelsDir, outFile, null, null);
    }

    public static void run(File alignDir, File modelsDir, File outFile, int[] aLo, int[] aHi) throws Exception {
        long wall0 = System.currentTimeMillis();
        StringBuilder log = new StringBuilder();
        Holder h = getHolder(modelsDir);

        // ---- 1. audio ----
        float[] x = readWavMono(new File(alignDir, "block.wav"));
        int T = x.length / HOP;
        log.append("wav samples=").append(x.length).append(" T=").append(T).append('\n');

        // ---- 2. mel features ----
        float[] melFilters = h.melFilters;
        long t0 = System.currentTimeMillis();
        float[] fv = computeFeatures(x, melFilters, T);
        long melMs = System.currentTimeMillis() - t0;
        log.append("mel ms=").append(melMs).append(" featLen=").append(fv.length).append('\n');

        File pyFvFile = new File(alignDir, "py_input_features.bin");
        if (pyFvFile.exists()) {
            float[] pyFv = readFloatsLE(pyFvFile);
            if (pyFv.length == fv.length) {
                double maxd = 0, sum = 0;
                for (int i = 0; i < fv.length; i++) {
                    double d = Math.abs(fv[i] - pyFv[i]);
                    if (d > maxd) maxd = d;
                    sum += d;
                }
                log.append(String.format("feat vs py: mean|d|=%.6f max|d|=%.6f%n", sum / fv.length, maxd));
            } else {
                log.append("feat len mismatch py ").append(pyFv.length).append('\n');
            }
        }

        // ---- 3. onnx sessions (cached in Holder) ----
        File mdl = modelsDir;
        OrtEnvironment env = h.env;
        long t1 = System.currentTimeMillis();
        OrtSession sae = h.sae;

        // ---- 4. audio encoder, 8s windows ----
        t1 = System.currentTimeMillis();
        List<float[]> embParts = new ArrayList<>();
        int nTok = 0;
        int winIdx = 0;
        for (int st = 0; st < T; st += WIN) {
            int len = Math.min(WIN, T - st);
            float[] chunk = new float[N_MEL * len];
            for (int m = 0; m < N_MEL; m++) {
                System.arraycopy(fv, m * T + st, chunk, m * len, len);
            }
            long[] mask = new long[len];
            for (int i = 0; i < len; i++) mask[i] = 1L;
            Map<String, OnnxTensor> in = new HashMap<>();
            try (OnnxTensor tf = OnnxTensor.createTensor(env, FloatBuffer.wrap(chunk), new long[]{1, N_MEL, len});
                 OnnxTensor tm = OnnxTensor.createTensor(env, LongBuffer.wrap(mask), new long[]{1, len})) {
                in.put("input_features", tf);
                in.put("input_features_mask", tm);
                try (OrtSession.Result r = sae.run(in)) {
                    float[] e = flattenFloats(((OnnxTensor) r.get(0)).getValue());
                    embParts.add(e);
                    nTok += e.length / 1024;
                    log.append("win ").append(winIdx).append(" frames=").append(len)
                            .append(" toks=").append(e.length / 1024).append('\n');
                }
            }
            winIdx++;
        }
        log.append("audio_encoder ms=").append(System.currentTimeMillis() - t1).append(" totalToks=").append(nTok).append('\n');

        float[] audioEmb = new float[nTok * 1024];
        int off = 0;
        for (float[] p : embParts) {
            System.arraycopy(p, 0, audioEmb, off, p.length);
            off += p.length;
        }
        embParts.clear();

        // ---- 5. input ids (BPE tokenizer + language word splitter) ----
        String text = new String(Files.readAllBytes(new File(alignDir, "words.txt").toPath()), "UTF-8");
        String lang = "Chinese";
        File langF = new File(alignDir, "lang.txt");
        if (langF.exists()) lang = new String(Files.readAllBytes(langF.toPath()), "UTF-8").trim();
        long tt0 = System.currentTimeMillis();
        AlignerTokenizer tok = h.tok;
        List<String> words = tok.splitWords(text, lang);
        long[] ids = tok.buildIds(words, nTok);
        int S = ids.length;
        log.append("tokenizer ms=").append(System.currentTimeMillis() - tt0)
                .append(" lang=").append(lang).append('\n');
        log.append("ids S=").append(S).append(" words=").append(words.size()).append('\n');

        File pyIdsFile = new File(alignDir, "py_input_ids.i64");
        if (pyIdsFile.exists()) {
            long[] py = readLongsLE(pyIdsFile);
            int mism = 0;
            if (py.length == ids.length) {
                for (int i = 0; i < ids.length; i++) if (py[i] != ids[i]) mism++;
                log.append("ids vs py: mismatch=").append(mism).append('\n');
            } else {
                log.append("ids len mismatch py=").append(py.length).append(" got=").append(ids.length).append('\n');
            }
        }

        // ---- 6. embed_tokens ----
        t1 = System.currentTimeMillis();
        float[] emb;
        try (OnnxTensor ti = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), new long[]{1, S})) {
            Map<String, OnnxTensor> in = new HashMap<>();
            in.put("input_ids", ti);
            try (OrtSession.Result r = h.set.run(in)) {
                emb = flattenFloats(((OnnxTensor) r.get(0)).getValue());
            }
        }
        log.append("embed_tokens ms=").append(System.currentTimeMillis() - t1).append(" len=").append(emb.length).append('\n');
        if (emb.length != S * 1024) throw new IOException("embed size mismatch " + emb.length + " vs " + (S * 1024));

        // replace audio rows
        int ai = 0;
        for (int i = 0; i < S; i++) {
            if (ids[i] == TOK_AUDIO_PAD) {
                System.arraycopy(audioEmb, ai * 1024, emb, i * 1024, 1024);
                ai++;
            }
        }
        audioEmb = null;

        // ---- 7. model ----
        t1 = System.currentTimeMillis();
        long[] ones = new long[S];
        long[] pos = new long[S];
        for (int i = 0; i < S; i++) { ones[i] = 1L; pos[i] = i; }
        float[] logits;
        try (OnnxTensor te = OnnxTensor.createTensor(env, FloatBuffer.wrap(emb), new long[]{1, S, 1024});
             OnnxTensor tm = OnnxTensor.createTensor(env, LongBuffer.wrap(ones), new long[]{1, S});
             OnnxTensor tp = OnnxTensor.createTensor(env, LongBuffer.wrap(pos), new long[]{1, S})) {
            Map<String, OnnxTensor> in = new HashMap<>();
            in.put("inputs_embeds", te);
            in.put("attention_mask", tm);
            in.put("position_ids", tp);
            try (OrtSession.Result r = h.sm.run(in)) {
                logits = flattenFloats(((OnnxTensor) r.get(0)).getValue());
            }
        }
        log.append("model ms=").append(System.currentTimeMillis() - t1).append(" logits=").append(logits.length).append('\n');

        // ---- 8. monotonic Viterbi DP over timestamp rows (valid slots 0..M) ----
        int V = logits.length / S;
        List<Integer> rows = new ArrayList<>();
        for (int i = 0; i < S; i++) if (ids[i] == TOK_TIMESTAMP) rows.add(i);
        int K = rows.size();
        double durSec = (double) T * HOP / 16000.0;
        try {
            File df = new File(alignDir, "dur.txt");
            if (df.exists()) durSec = Double.parseDouble(new String(Files.readAllBytes(df.toPath()), "UTF-8").trim());
        } catch (Exception ignored) {}
        int M = Math.min(V - 1, (int) Math.ceil(durSec / 0.08) + 1);
        int minDur = (K / 2 <= M) ? 1 : 0; // fallback when lyrics words > available slots
        double NEG = -1e30;
        double[][] dp = new double[K][M + 1];
        int[][] prev = new int[K][M + 1];
        for (int t = 0; t <= M; t++) { dp[0][t] = logits[rows.get(0) * V + t]; prev[0][t] = -1; }
        if (aLo != null && aLo.length > 0 && aLo[0] >= 0) {
            int lo = Math.max(0, aLo[0]), hi = Math.min(M, aHi[0]);
            double bestIn = NEG;
            for (int t = lo; t <= hi; t++) if (dp[0][t] > bestIn) bestIn = dp[0][t];
            if (bestIn > -1e29) for (int t = 0; t <= M; t++) if (t < lo || t > hi) dp[0][t] = NEG;
        }
        for (int k = 1; k < K; k++) {
            boolean odd = (k % 2 == 1);
            int base = rows.get(k) * V;
            double runMax = NEG; int runIdx = -1;
            for (int t = 0; t <= M; t++) {
                int addIdx = odd ? t - minDur : t;
                if (addIdx >= 0 && dp[k - 1][addIdx] > runMax) { runMax = dp[k - 1][addIdx]; runIdx = addIdx; }
                if (runIdx >= 0) { dp[k][t] = runMax + logits[base + t]; prev[k][t] = runIdx; }
                else { dp[k][t] = NEG; prev[k][t] = -1; }
            }
            if (aLo != null && (k % 2 == 0) && (k / 2) < aLo.length && aLo[k / 2] >= 0) {
                int lo = Math.max(0, aLo[k / 2]), hi = Math.min(M, aHi[k / 2]);
                double bestIn = NEG;
                for (int t = lo; t <= hi; t++) if (dp[k][t] > bestIn) bestIn = dp[k][t];
                if (bestIn > -1e29) for (int t = 0; t <= M; t++) if (t < lo || t > hi) { dp[k][t] = NEG; prev[k][t] = -1; }
            }
        }
        int bt = 0; double bv2 = NEG;
        for (int t = 0; t <= M; t++) if (dp[K - 1][t] > bv2) { bv2 = dp[K - 1][t]; bt = t; }
        int[] dpSlots = new int[K];
        for (int k = K - 1; k >= 0; k--) { dpSlots[k] = bt; bt = prev[k][bt]; }

        // plain argmax for comparison only
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < S; i++) {
            if (ids[i] == TOK_TIMESTAMP) {
                int base = i * V; int best = 0; float bv = logits[base];
                for (int k = 1; k < V; k++) { float v = logits[base + k]; if (v > bv) { bv = v; best = k; } }
                slots.add(best);
            }
        }
        int diffArg = 0, zeroDur = 0, rev = 0;
        for (int k = 0; k < K; k++) if (slots.get(k) != dpSlots[k]) diffArg++;
        for (int w = 0; w < K / 2; w++) {
            if (slots.get(2 * w).intValue() == slots.get(2 * w + 1).intValue()) zeroDur++;
            if (slots.get(2 * w).intValue() > slots.get(2 * w + 1).intValue()) rev++;
        }
        log.append("slots=").append(K).append(" V=").append(V).append(" M=").append(M).append('\n');
        log.append("DP argmaxDiff=").append(diffArg).append(" argmaxZeroDur=").append(zeroDur)
                .append(" argmaxRev=").append(rev).append('\n');

        StringBuilder out = new StringBuilder();
        for (int w = 0; w < words.size(); w++) {
            int s0 = dpSlots[2 * w] * 80;
            int e0 = dpSlots[2 * w + 1] * 80;
            out.append(w).append('\t').append(words.get(w)).append('\t').append(s0).append('\t').append(e0).append('\n');
        }
        try (FileOutputStream fo = new FileOutputStream(outFile)) {
            fo.write(out.toString().getBytes("UTF-8"));
        }
        log.append("wall ms=").append(System.currentTimeMillis() - wall0).append('\n');
        log.append(vmPeak());

        Log.i(TAG, "ALIGNRESULT BEGIN");
        for (String ln : log.toString().split("\n")) Log.i(TAG, "ALIGNRESULT " + ln);
        Log.i(TAG, "ALIGNRESULT END");
        Log.i(TAG, "ALIGNRESULT out=" + outFile.getAbsolutePath());
    }

    // ---------------- helpers ----------------

    static String vmPeak() {
        StringBuilder sb = new StringBuilder();
        try {
            for (String ln : Files.readAllLines(new File("/proc/self/status").toPath())) {
                if (ln.startsWith("VmHWM") || ln.startsWith("VmRSS") || ln.startsWith("VmPeak")) sb.append(ln).append('\n');
            }
        } catch (Throwable t) { sb.append("vm read err\n"); }
        Runtime rt = Runtime.getRuntime();
        sb.append("java heap total=").append(rt.totalMemory() / 1048576).append("MB max=").append(rt.maxMemory() / 1048576).append("MB\n");
        return sb.toString();
    }

    static float[] readFloatsLE(File f) throws IOException {
        byte[] b = Files.readAllBytes(f.toPath());
        FloatBuffer fb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
        float[] out = new float[fb.remaining()];
        fb.get(out);
        return out;
    }

    static long[] readLongsLE(File f) throws IOException {
        byte[] b = Files.readAllBytes(f.toPath());
        LongBuffer lb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asLongBuffer();
        long[] out = new long[lb.remaining()];
        lb.get(out);
        return out;
    }

    static float[] readWavMono(File f) throws IOException {
        byte[] b = Files.readAllBytes(f.toPath());
        int pos = -1;
        for (int i = 12; i + 8 <= b.length; i++) {
            if (b[i] == 'd' && b[i + 1] == 'a' && b[i + 2] == 't' && b[i + 3] == 'a') { pos = i; break; }
        }
        if (pos < 0) throw new IOException("wav data chunk not found");
        int size = (b[pos + 4] & 0xff) | ((b[pos + 5] & 0xff) << 8) | ((b[pos + 6] & 0xff) << 16) | ((b[pos + 7] & 0xff) << 24);
        int start = pos + 8;
        if (size <= 0 || start + size > b.length) size = b.length - start;
        int n = size / 2;
        float[] x = new float[n];
        for (int i = 0; i < n; i++) {
            short s = (short) ((b[start + 2 * i] & 0xff) | ((b[start + 2 * i + 1] & 0xff) << 8));
            x[i] = s / 32768.0f;
        }
        return x;
    }

    static float[] computeFeatures(float[] x, float[] melFilters, int T) {
        int L = x.length;
        int P = N_FFT / 2;
        float[] xp = new float[L + 2 * P];
        for (int j = 0; j < P; j++) xp[j] = x[P - j];                 // reflect left
        System.arraycopy(x, 0, xp, P, L);
        for (int j = 0; j < P; j++) xp[P + L + j] = x[L - 2 - j];     // reflect right

        double[] win = new double[N_FFT];
        for (int i = 0; i < N_FFT; i++) win[i] = 0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / N_FFT);

        DoubleFFT_1D fft = new DoubleFFT_1D(N_FFT);
        double[] buf = new double[2 * N_FFT];
        double[] mag2 = new double[N_FREQ];
        float[] out = new float[N_MEL * T];
        float maxv = Float.NEGATIVE_INFINITY;

        for (int t = 0; t < T; t++) {
            int s = t * HOP;
            for (int i = 0; i < N_FFT; i++) {
                buf[2 * i] = xp[s + i] * win[i];
                buf[2 * i + 1] = 0.0;
            }
            fft.complexForward(buf);
            for (int f = 0; f < N_FREQ; f++) {
                double re = buf[2 * f], im = buf[2 * f + 1];
                mag2[f] = re * re + im * im;
            }
            for (int m = 0; m < N_MEL; m++) {
                float acc = 0f;
                int mo = m;
                for (int f = 0; f < N_FREQ; f++) {
                    acc += melFilters[f * N_MEL + mo] * (float) mag2[f];
                }
                float lv = (float) Math.log10(Math.max(acc, 1e-10f));
                out[m * T + t] = lv;
                if (lv > maxv) maxv = lv;
            }
        }
        float floor = maxv - 8f;
        for (int i = 0; i < out.length; i++) {
            float v = out[i];
            if (v < floor) v = floor;
            out[i] = (v + 4f) / 4f;
        }
        return out;
    }

    static Map<Integer, int[]> loadChar2Ids(File f) throws IOException {
        ByteBuffer bb = ByteBuffer.wrap(Files.readAllBytes(f.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        int n = bb.getInt();
        Map<Integer, int[]> m = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) {
            int cp = bb.getInt();
            int cnt = bb.getInt();
            int[] ids = new int[cnt];
            for (int k = 0; k < cnt; k++) ids[k] = bb.getInt();
            m.put(cp, ids);
        }
        return m;
    }

    static float[] flattenFloats(Object v) {
        // count
        int n = count(v);
        float[] out = new float[n];
        int[] idx = {0};
        fill(v, out, idx);
        return out;
    }

    static int count(Object v) {
        if (v instanceof float[]) return ((float[]) v).length;
        if (v instanceof float[][]) {
            int n = 0;
            for (float[] r : (float[][]) v) n += r.length;
            return n;
        }
        if (v instanceof float[][][]) {
            int n = 0;
            for (float[][] r : (float[][][]) v) for (float[] q : r) n += q.length;
            return n;
        }
        throw new RuntimeException("unexpected tensor type " + v.getClass());
    }

    static void fill(Object v, float[] out, int[] idx) {
        if (v instanceof float[]) {
            float[] a = (float[]) v;
            System.arraycopy(a, 0, out, idx[0], a.length);
            idx[0] += a.length;
        } else if (v instanceof float[][]) {
            for (float[] r : (float[][]) v) fill(r, out, idx);
        } else if (v instanceof float[][][]) {
            for (float[][] r : (float[][][]) v) fill(r, out, idx);
        }
    }
}
