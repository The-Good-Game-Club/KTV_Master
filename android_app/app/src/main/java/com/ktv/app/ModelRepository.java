package com.ktv.app;

import android.content.Context;
import android.content.res.AssetManager;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.file.Files;

/**
 * Model root: debug reads external files dir (adb push); release (PAD) reads internal filesDir/models;
 * asset-embedded builds (FTL / Play asset pack) copy assets/models → filesDir/models once, then write .ready_v1.
 */
public class ModelRepository {
    public static final String DEMUCS = "demucs.bin";
    public static final String ALIGN = "align";
    public static final String FONTS = "fonts";
    public static final String READY = ".ready_v1";

    public static File root(Context ctx) {
        boolean debuggable = (ctx.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        if (debuggable) {
            File ext = new File(ctx.getExternalFilesDir(null), "models");
            if (new File(ext, DEMUCS).exists()) return ext;
        }
        File in = new File(ctx.getFilesDir(), "models");
        boolean hasAssets = false;
        try {
            String[] top = ctx.getAssets().list("models");
            hasAssets = top != null && top.length > 0;
        } catch (Throwable ignored) {}
        if (!hasAssets) {
            // dev path (adb push): models were placed manually
            return new File(in, DEMUCS).exists() ? in : null;
        }
        if (new File(in, READY).exists() && new File(in, DEMUCS).exists()) return in;
        try {
            android.os.StatFs sf = new android.os.StatFs(ctx.getFilesDir().getAbsolutePath());
            long avail = sf.getAvailableBytes();
            if (avail < 1500L * 1024 * 1024) {
                Log.w("KTV_PIPE", "not enough space for models: avail=" + avail);
                return null;
            }
        } catch (Throwable ignored) {}
        try {
            long t0 = System.currentTimeMillis();
            Log.i("KTV_PIPE", "copying models from assets ...");
            copyAssets(ctx.getAssets(), "models", in);
            if (new File(in, DEMUCS).exists() && new File(in, "align/model_q8.onnx").exists()) {
                try { Files.write(new File(in, READY).toPath(), "1".getBytes()); } catch (Throwable ignored) {}
                Log.i("KTV_PIPE", "assets models copied ms=" + (System.currentTimeMillis() - t0));
                return in;
            }
        } catch (Throwable t) {
            Log.w("KTV_PIPE", "assets models err " + t);
        }
        return null;
    }

    static void copyAssets(AssetManager am, String path, File dst) throws Exception {
        String[] items = am.list(path);
        if (items == null || items.length == 0) {
            dst.getParentFile().mkdirs();
            try (InputStream is = am.open(path); FileOutputStream os = new FileOutputStream(dst)) {
                byte[] buf = new byte[1 << 20];
                int n;
                while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
            }
            return;
        }
        dst.mkdirs();
        for (String it : items) copyAssets(am, path + "/" + it, new File(dst, it));
    }

    public static File alignDir(File modelRoot) {
        return new File(modelRoot, ALIGN);
    }

    public static File fontsDir(File modelRoot) {
        return new File(modelRoot, FONTS);
    }
}
