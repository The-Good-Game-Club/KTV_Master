package com.ktv.app;

import org.jtransforms.fft.DoubleFFT_1D;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;

/**
 * FR-13: key (Krumhansl-Schmuckler 12-bin chroma) + vocal range (YIN-style autocorrelation f0, C2-C6).
 * Input: vocals16k_pad.wav (16k mono PCM16). Output: analysis.txt next to the job.
 */
public class AudioAnalysis {
    static final int SR = 16000, W = 1024, N = 2048, HOP = 512;
    static final double[] MAJ = {6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88};
    static final double[] MIN = {6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17};
    static final String[] PC = {"C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"};

    static String noteName(int midi) {
        return PC[((midi % 12) + 12) % 12] + (midi / 12 - 1);
    }

    public static String analyze(File wav, File outTxt) throws Exception {
        short[] pcm = KtvPipeline.readWavSamples(wav);
        int frames = pcm.length >= W ? (pcm.length - W) / HOP + 1 : 0;
        double[] x = new double[W];
        double[] buf = new double[2 * N];
        DoubleFFT_1D fft = new DoubleFFT_1D(N);
        double[] hist = new double[128];
        double[] chroma = new double[12];
        int voiced = 0;
        double dt = HOP / (double) SR;

        for (int fi = 0; fi < frames; fi++) {
            int off = fi * HOP;
            double e = 0;
            for (int i = 0; i < W; i++) {
                x[i] = pcm[off + i] / 32768.0;
                e += x[i] * x[i];
            }
            double rms = Math.sqrt(e / W);
            if (rms < 0.01) continue;

            for (int i = 0; i < 2 * N; i++) buf[i] = 0;
            for (int i = 0; i < W; i++) buf[2 * i] = x[i];
            fft.complexForward(buf);
            double[] pwr = new double[2 * N];
            for (int k = 0; k < N; k++) {
                double re = buf[2 * k], im = buf[2 * k + 1];
                pwr[2 * k] = re * re + im * im;
            }
            // chroma: 80..2000 Hz bins -> pitch class
            for (int k = 1; k < N / 2; k++) {
                double f = k * (double) SR / N;
                if (f < 80 || f > 2000) continue;
                double midi = 69 + 12 * (Math.log(f / 440.0) / Math.log(2));
                int pc = ((int) Math.round(midi)) % 12;
                if (pc < 0) pc += 12;
                chroma[pc] += pwr[2 * k];
            }
            // autocorrelation via inverse FFT of power spectrum
            fft.complexInverse(pwr, true);
            double[] s = new double[W + 260];
            for (int i = 0; i < W + 259; i++) s[i + 1] = s[i] + (i < W ? x[i] * x[i] : 0);
            double[] d = new double[248];
            double sumD = 0;
            int best = -1;
            double bestV = 1e9;
            double[] cmnd = new double[248];
            for (int t = 1; t <= 246; t++) {
                double e0 = s[W - t];
                double et = s[W] - s[t];
                double rt = pwr[2 * t];
                d[t] = Math.max(0, e0 + et - 2 * rt);
                sumD += d[t];
                cmnd[t] = sumD > 0 ? d[t] * t / sumD : 1;
            }
            for (int t = 16; t < 245; t++) {
                if (cmnd[t] < 0.15 && cmnd[t] <= cmnd[t - 1] && cmnd[t] <= cmnd[t + 1]) {
                    best = t;
                    break;
                }
            }
            if (best < 0) {
                for (int t = 16; t < 245; t++) if (cmnd[t] < bestV) { bestV = cmnd[t]; best = t; }
            }
            if (best < 0 || cmnd[best] > 0.45) continue;
            double a = cmnd[best - 1], b = cmnd[best], c = cmnd[best + 1];
            double den = a - 2 * b + c;
            double delta = den != 0 ? 0.5 * (a - c) / den : 0;
            if (delta > 1) delta = 1;
            if (delta < -1) delta = -1;
            double tau = best + delta;
            double f0 = SR / tau;
            if (f0 < 65.0 || f0 > 1050.0) continue;
            int midi = (int) Math.round(69 + 12 * (Math.log(f0 / 440.0) / Math.log(2)));
            if (midi < 0 || midi >= hist.length) continue;
            hist[midi] += dt;
            voiced++;
        }

        // key: Krumhansl-Schmuckler correlation over 24 keys
        double csum = 0;
        for (double v : chroma) csum += v;
        for (int i = 0; i < 12; i++) chroma[i] = csum > 0 ? chroma[i] / csum : 0;
        String bestKey = "?";
        double bestR = -2;
        for (int tonic = 0; tonic < 12; tonic++) {
            for (int mode = 0; mode < 2; mode++) {
                double[] prof = mode == 0 ? MAJ : MIN;
                double r = pearson(chroma, prof, tonic);
                if (r > bestR) {
                    bestR = r;
                    bestKey = PC[tonic] + (mode == 0 ? "" : "m");
                }
            }
        }

        // range: notes sung for >= max(0.25 s, 0.5% of voiced time)
        double voicedSec = voiced * dt;
        double thr = Math.max(0.12, voicedSec * 0.005);
        int lo = -1, hi = -1;
        for (int m = 0; m < hist.length; m++) {
            if (hist[m] >= thr) {
                if (lo < 0) lo = m;
                hi = m;
            }
        }
        String rangeStr = "?";
        int semis = 0;
        if (lo >= 0) {
            rangeStr = noteName(lo) + "-" + noteName(hi);
            semis = hi - lo;
        }
        String txt = String.format(Locale.US,
                "key=%s\nkey_corr=%.3f\nrange=%s\nrange_low=%s\nrange_high=%s\nsemitones=%d\nvoiced_sec=%.1f\nframes=%d\n",
                bestKey, bestR, rangeStr, lo >= 0 ? noteName(lo) : "?", hi >= 0 ? noteName(hi) : "?", semis, voicedSec, frames);
        Files.write(outTxt.toPath(), txt.getBytes(StandardCharsets.UTF_8));
        return txt.trim();
    }

    static double pearson(double[] x, double[] prof, int tonic) {
        double[] y = new double[12];
        for (int i = 0; i < 12; i++) y[i] = prof[(i - tonic + 12) % 12];
        double mx = 0, my = 0;
        for (int i = 0; i < 12; i++) { mx += x[i]; my += y[i]; }
        mx /= 12; my /= 12;
        double sxy = 0, sx = 0, sy = 0;
        for (int i = 0; i < 12; i++) {
            double dx = x[i] - mx, dy = y[i] - my;
            sxy += dx * dy; sx += dx * dx; sy += dy * dy;
        }
        return (sx > 0 && sy > 0) ? sxy / Math.sqrt(sx * sy) : 0;
    }
}
