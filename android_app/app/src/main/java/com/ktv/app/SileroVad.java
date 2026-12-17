package com.ktv.app;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

import java.io.File;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;

/** Silero VAD v5 sequence model (silero_vad_16k_sequence.onnx): whole-file speech probs per 32 ms window. */
public class SileroVad {
    static final int WIN = 512, CTX = 64;

    public static float[] probs(short[] pcm, File modelFile) throws Exception {
        int n = (pcm.length - WIN) / WIN + 1;
        if (n <= 0) return new float[0];
        float[] fr = new float[n * 576];
        for (int k = 0; k < n; k++) {
            int i = k * WIN;
            int c0 = i - CTX;
            for (int j = 0; j < CTX; j++) {
                int idx = c0 + j;
                fr[k * 576 + j] = idx >= 0 ? pcm[idx] / 32768f : 0f;
            }
            for (int j = 0; j < WIN; j++) fr[k * 576 + CTX + j] = pcm[i + j] / 32768f;
        }
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        try (OrtSession sess = env.createSession(modelFile.getAbsolutePath(), new OrtSession.SessionOptions());
             OnnxTensor tin = OnnxTensor.createTensor(env, FloatBuffer.wrap(fr), new long[]{n, 576});
             OnnxTensor th = OnnxTensor.createTensor(env, FloatBuffer.wrap(new float[128]), new long[]{1, 1, 128});
             OnnxTensor tc = OnnxTensor.createTensor(env, FloatBuffer.wrap(new float[128]), new long[]{1, 1, 128})) {
            Map<String, OnnxTensor> in = new HashMap<>();
            in.put("input", tin);
            in.put("h", th);
            in.put("c", tc);
            try (OrtSession.Result r = sess.run(in)) {
                float[] p = new float[n];
                FloatBuffer fb = ((OnnxTensor) r.get(0)).getFloatBuffer();
                fb.get(p);
                return p;
            }
        }
    }
}
