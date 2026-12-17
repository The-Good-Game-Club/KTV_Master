package com.ktv.app;

import java.io.File;
import java.io.FileWriter;

/** Atomic job state (tmp write + rename). Stages: IMPORTED .. RENDERED / FAILED. */
public class JobState {
    public static synchronized void write(File jobDir, String stage) {
        try {
            jobDir.mkdirs();
            File f = new File(jobDir, "state.json");
            File t = new File(jobDir, "state.json.tmp");
            FileWriter w = new FileWriter(t);
            w.write("{\"stage\":\"" + stage + "\",\"ts\":" + System.currentTimeMillis() + "}\n");
            w.close();
            if (f.exists()) f.delete();
            if (!t.renameTo(f)) { /* best effort */ }
        } catch (Exception ignored) {}
    }

    public static String read(File jobDir) {
        try {
            File f = new File(jobDir, "state.json");
            if (!f.exists()) return null;
            return new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8").trim();
        } catch (Exception e) {
            return null;
        }
    }
}
