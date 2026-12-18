package com.ktv.app;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** :worker process — runs one KTV job (copy input -> pipeline), then stopSelf -> onUnbind -> onDestroy -> exit. */
public class WorkerService extends Service {
    private static final String TAG = "KTVP0B_WORKER";
    public static final int MSG_START = 1;
    public static final int MSG_DONE = 2;

    private final Messenger messenger = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message msg) {
            if (msg.what != MSG_START) return;
            Bundle b = msg.getData();
            final String job = b.getString("job");
            final String input = b.getString("input");
            final String lyrics = b.getString("lyrics");
            final String lang = b.getString("lang");
            final String trans = b.getString("trans");
            final Messenger reply = msg.replyTo;
            new Thread(new Runnable() {
                @Override public void run() { doJob(job, input, lyrics, lang, trans, reply); }
            }).start();
        }
    });

    @Override public IBinder onBind(Intent intent) { return messenger.getBinder(); }

    private android.os.PowerManager mPm;
    private android.os.PowerManager.OnThermalStatusChangedListener mThermal;

    @Override public void onCreate() {
        super.onCreate();
        try {
            mPm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
            if (mPm != null && android.os.Build.VERSION.SDK_INT >= 30) {
                mThermal = new android.os.PowerManager.OnThermalStatusChangedListener() {
                    @Override public void onThermalStatusChanged(int status) {
                        KtvPipeline.log("thermal status=" + status);
                        KtvPipeline.onThermalStatus(status);
                    }
                };
                mPm.addThermalStatusListener(getMainExecutor(), mThermal);
                KtvPipeline.log("thermal listener registered status0=" + mPm.getCurrentThermalStatus());
            }
        } catch (Throwable t) { KtvPipeline.log("thermal listener err " + t); }
    }

    @Override public boolean onUnbind(Intent intent) { return false; }

    @Override public void onDestroy() {
        Log.i(TAG, "onDestroy");
        try { if (mPm != null && mThermal != null) mPm.removeThermalStatusListener(mThermal); } catch (Throwable ignored) {}
        try {
            java.lang.Process d = KtvPipeline.curDemucs;
            if (d != null) { d.destroyForcibly(); Log.i(TAG, "demucs destroyed"); }
        } catch (Throwable ignored) {}
        new Thread(new Runnable() {
            @Override public void run() {
                try { Thread.sleep(50); } catch (InterruptedException ignored) {}
                Process.killProcess(Process.myPid());
                System.exit(0);
            }
        }).start();
    }

    private void doJob(String job, String input, String lyrics, String lang, String trans, Messenger reply) {
        Context ctx = getApplicationContext();
        File jobDir = new File(new File(ctx.getFilesDir(), "jobs"), job == null ? "job" : job);
        try {
            jobDir.mkdirs();
            JobState.write(jobDir, "IMPORTED");
            File src = new File(jobDir, "source.mp4");
            if (!src.exists() && input != null) {
                copy(new File(input), src);
            }
            if (lyrics != null) writeText(new File(jobDir, "lyrics.txt"), lyrics);
            if (lang != null) writeText(new File(jobDir, "lang.txt"), lang);
            if (trans != null) writeText(new File(jobDir, "trans.txt"), trans);
            File models = ModelRepository.root(ctx);
            if (models == null) {
                Log.e(TAG, "no model root");
                JobState.write(jobDir, "FAILED_NOMODELS");
            } else {
                Log.i(TAG, "job=" + job + " models=" + models + " src=" + src.length() + "B");
                KtvPipeline.run(ctx, jobDir, models);
            }
        } catch (Throwable t) {
            Log.e(TAG, "doJob failed", t);
            JobState.write(jobDir, "FAILED");
        }
        if (reply != null) {
            try { reply.send(Message.obtain(null, MSG_DONE)); } catch (Exception ignored) {}
        }
        stopSelf();
    }

    private static void copy(File from, File to) throws Exception {
        InputStream in = new java.io.FileInputStream(from);
        FileOutputStream out = new FileOutputStream(to);
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.close();
        in.close();
    }

    private static void writeText(File f, String s) throws Exception {
        java.io.FileWriter w = new java.io.FileWriter(f);
        w.write(s);
        w.close();
    }
}
