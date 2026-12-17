package com.ktv.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.PowerManager;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;

/** Main-process FGS that owns the :worker binding (job mode). */
public class JobOrchestrator extends Service {
    private static final String TAG = "KTVP0B_ORCH";
    private static final String CH = "ktv_orch";
    private static final int NOTIF_ID = 42;
    private static final long WAKELOCK_TIMEOUT_MS = 90 * 60 * 1000L;

    private final Messenger reply = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message msg) {
            if (msg.what == WorkerService.MSG_DONE) {
                Log.i(TAG, "got MSG_DONE");
                finishUp();
            }
        }
    });

    private Messenger worker;
    private boolean bound = false;
    private String job, input, lyrics, lang, trans;
    private PowerManager.WakeLock wakeLock;

    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder service) {
            worker = new Messenger(service);
            try {
                Message m = Message.obtain(null, WorkerService.MSG_START);
                Bundle b = new Bundle();
                b.putString("job", job);
                b.putString("input", input);
                b.putString("lyrics", lyrics);
                b.putString("lang", lang);
                b.putString("trans", trans);
                m.setData(b);
                m.replyTo = reply;
                worker.send(m);
                Log.i(TAG, "sent MSG_START job=" + job);
            } catch (Exception e) {
                Log.e(TAG, "send MSG_START failed", e);
            }
        }
        @Override public void onServiceDisconnected(ComponentName name) {
            Log.e(TAG, "onServiceDisconnected -> unbind + fail");
            if (bound) { bound = false; try { unbindService(conn); } catch (Exception ignored) {} }
            releaseWakeLock();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
    };

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        job = intent != null ? intent.getStringExtra("job") : null;
        input = intent != null ? intent.getStringExtra("input") : null;
        lyrics = intent != null ? intent.getStringExtra("lyrics") : null;
        lang = intent != null ? intent.getStringExtra("lang") : null;
        trans = intent != null ? intent.getStringExtra("trans") : null;
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 35) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING);
        } else {
            startForeground(NOTIF_ID, n);
        }
        Log.i(TAG, "onStartCommand job=" + job);
        if (wakeLock == null) {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ktv:orchestrator");
            wakeLock.acquire(WAKELOCK_TIMEOUT_MS);
        }
        if (!bound) {
            bound = bindService(new Intent(this, WorkerService.class), conn,
                    Context.BIND_AUTO_CREATE | Context.BIND_IMPORTANT);
            Log.i(TAG, "bindService returned " + bound);
        }
        return START_NOT_STICKY;
    }

    @Override public void onTimeout(int startId, int fgsType) {
        Log.e(TAG, "onTimeout fgsType=" + fgsType);
        finishUp();
    }

    private void finishUp() {
        if (bound) { bound = false; unbindService(conn); }
        releaseWakeLock();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void releaseWakeLock() {
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); } catch (Exception ignored) {}
    }

    private Notification buildNotification() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(CH, "KTV jobs", NotificationManager.IMPORTANCE_LOW));
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        return b.setContentTitle("KTV job").setContentText(job == null ? "running" : job)
                .setSmallIcon(android.R.drawable.stat_sys_download).build();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onDestroy() {
        if (bound) { bound = false; try { unbindService(conn); } catch (Exception ignored) {} }
        releaseWakeLock();
        super.onDestroy();
    }
}
