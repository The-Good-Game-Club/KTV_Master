package com.ktv.app;

import android.content.Context;
import android.content.Intent;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertTrue;

/** Step 5: ARM64 real-device full-chain check (2 LRC blocks + key +2 + hardware MediaCodec 1080p). */
@RunWith(AndroidJUnit4.class)
public class FtlPipelineTest {

    @Test
    public void fullPipelineArm64() throws Exception {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Context tctx = InstrumentationRegistry.getInstrumentation().getContext();
        File jobDir = new File(new File(ctx.getFilesDir(), "jobs"), "ftl1");
        deleteRec(jobDir);
        jobDir.mkdirs();

        try (InputStream is = tctx.getAssets().open("input.mp4");
             FileOutputStream os = new FileOutputStream(new File(jobDir, "source.mp4"))) {
            byte[] b = new byte[1 << 16];
            int n;
            while ((n = is.read(b)) > 0) os.write(b, 0, n);
        }
        write(jobDir, "lyrics.txt", "나의 마음을 드려요\n그대에게 받은 게 많아서\n");
        write(jobDir, "trans.txt", "所以把我的心獻給你\n因為從你身上 받은 게 많아서\n");
        write(jobDir, "lang.txt", "Korean");
        write(jobDir, "lrc.txt", "[00:00.00]나의 마음을 드려요\n[00:08.76]그대에게 받은 게 많아서\n");
        write(jobDir, "blockmax.txt", "5");
        write(jobDir, "key.txt", "2");

        Intent i = new Intent(ctx, JobOrchestrator.class);
        i.putExtra("job", "ftl1");
        long t0 = System.currentTimeMillis();
        ctx.startForegroundService(i);

        String stage = "";
        while (System.currentTimeMillis() - t0 < 15 * 60 * 1000L) {
            Thread.sleep(3000);
            String st = JobState.read(jobDir);
            if (st.contains("RENDERED") || st.contains("FAILED")) { stage = st; break; }
        }
        long elapsed = System.currentTimeMillis() - t0;
        String logTxt = "";
        File lf = new File(jobDir, "pipe_log.txt");
        if (lf.exists()) logTxt = new String(Files.readAllBytes(lf.toPath()), StandardCharsets.UTF_8);
        System.out.println("FTL_STATE " + stage + " elapsedMs=" + elapsed);
        System.out.println("FTL_LOG_BEGIN\n" + logTxt + "\nFTL_LOG_END");

        assertTrue("state RENDERED (got " + stage + ")", stage.contains("RENDERED"));
        assertTrue("2 LRC blocks (align block 1)", logTxt.contains("align block 1"));
        assertTrue("pitch shift rc=0", logTxt.contains("pitch shift 2 rc=0"));
        assertTrue("hw mediacodec good (got: " + logTxt + ")", logTxt.contains("good=true") && logTxt.contains("dims=1920x1080"));

        File out = new File(jobDir, "out.mp4");
        assertTrue("out exists", out.exists() && out.length() > 500_000);
        int fr = KtvPipeline.videoFrames(out);
        System.out.println("FTL_OUT bytes=" + out.length() + " frames=" + fr);
        assertTrue("frames=" + fr, fr > 100);
    }

    static void write(File dir, String name, String s) throws Exception {
        Files.write(new File(dir, name).toPath(), s.getBytes(StandardCharsets.UTF_8));
    }

    static void deleteRec(File f) {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteRec(k);
        }
        f.delete();
    }
}
