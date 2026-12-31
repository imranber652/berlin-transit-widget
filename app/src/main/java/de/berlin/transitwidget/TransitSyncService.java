package de.berlin.transitwidget;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class TransitSyncService extends Service {

    private static final String CHANNEL_ID = "berlin_transit_live_sync";
    private static final int NOTIF_ID = 4041;
    public static final String ACTION_FORCE_FETCH = "de.berlin.transitwidget.ACTION_FORCE_FETCH";

    private ScheduledExecutorService exec;
    private volatile long lastFetchMs = 0L;
    private BroadcastReceiver timeReceiver;

    public static void ensureRunning(Context ctx) {
        if (!Prefs.isKeepAliveEnabled(ctx) && !Prefs.isCubeEnabled(ctx)) return;
        Intent i = new Intent(ctx, TransitSyncService.class);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(i);
            } else {
                ctx.startService(i);
            }
        } catch (Exception ignored) { }
    }

    public static void stop(Context ctx) {
        try {
            ctx.stopService(new Intent(ctx, TransitSyncService.class));
        } catch (Exception ignored) { }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        startAsForeground("Starting live Berlin transit sync...");

        exec = Executors.newSingleThreadScheduledExecutor();

        // Fires at :00 of every minute so the widget clock & countdowns never drift
        timeReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (exec == null || exec.isShutdown()) return;
                exec.execute(new Runnable() {
                    @Override
                    public void run() {
                        handleMinuteTick();
                    }
                });
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(timeReceiver, filter);

        exec.scheduleWithFixedDelay(new Runnable() {
            @Override
            public void run() {
                try {
                    long now = System.currentTimeMillis();
                    long intervalMs = Prefs.getRefreshSec(TransitSyncService.this) * 1000L;
                    if (now - lastFetchMs >= intervalMs) {
                        fetchAndPublish();
                    }
                } catch (Exception ignored) { }
            }
        }, 0, 15, TimeUnit.SECONDS);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Prefs.isKeepAliveEnabled(this) && !Prefs.isCubeEnabled(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_FORCE_FETCH.equals(intent.getAction()) && exec != null) {
            exec.execute(new Runnable() {
                @Override
                public void run() {
                    fetchAndPublish();
                }
            });
        }
        return START_STICKY;
    }

    @Override
    public void onTimeout(int startId, int fgsType) {
        stopSelf(startId);
    }

    @Override
    public void onDestroy() {
        if (timeReceiver != null) {
            try { unregisterReceiver(timeReceiver); } catch (Exception ignored) { }
            timeReceiver = null;
        }
        if (exec != null) {
            exec.shutdownNow();
            exec = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void handleMinuteTick() {
        TransitModels.Snapshot cached = TransitApi.loadCachedSnapshot(this);
        BerlinTransitWidget.pushSnapshotToAll(this, cached);
        maybePushCube(cached);

        long now = System.currentTimeMillis();
        long intervalMs = Prefs.getRefreshSec(this) * 1000L;
        if (now - lastFetchMs >= intervalMs) {
            fetchAndPublish();
        }
    }

    private void fetchAndPublish() {
        lastFetchMs = System.currentTimeMillis();
        TransitModels.Snapshot snap = TransitApi.fetchSnapshot(this);
        BerlinTransitWidget.pushSnapshotToAll(this, snap);
        maybePushCube(snap);
        updateNotification(snap.statusMessage);
    }

    private void maybePushCube(TransitModels.Snapshot snap) {
        if (!Prefs.isCubeEnabled(this)) return;
        long now = System.currentTimeMillis();
        long minMs = Prefs.getCubeIntervalSec(this) * 1000L;
        if (now - Prefs.getLastCubePushMs(this) < minMs) return;

        String sig = TransitRenderer.computeCubeSignature(snap, 3);
        if (Prefs.isCubeOnlyOnChange(this) && sig.equals(Prefs.getLastCubeHash(this))) {
            return;
        }

        try {
            byte[] jpg = TransitRenderer.renderCubeJpeg(snap);
            TransitApi.pushJpegToUltra(Prefs.getCubeIp(this), jpg);
            Prefs.saveCubePushState(this, now, sig);
        } catch (Exception ignored) { }
    }

    private void startAsForeground(String text) {
        Notification n = buildNotification(text);
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private void updateNotification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NOTIF_ID, buildNotification(text));
        }
    }

    private Notification buildNotification(String text) {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(
                this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        return b.setContentTitle("Berlin Transit Live")
                .setContentText(text)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "Berlin Transit Live Sync",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }
}
