package de.berlin.transitwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.RemoteViews;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class BerlinTransitWidget extends AppWidgetProvider {

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();

    @Override
    public void onEnabled(Context context) {
        super.onEnabled(context);
        WidgetScheduler.scheduleNext(context);
    }

    @Override
    public void onDisabled(Context context) {
        super.onDisabled(context);
        if (!Prefs.isCubeEnabled(context)) {
            WidgetScheduler.cancel(context);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();
        if (WidgetScheduler.ACTION_REFRESH.equals(action)) {
            final Context appCtx = context.getApplicationContext();
            final PendingResult pr = goAsync();
            EXEC.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        refreshNowSync(appCtx);
                    } finally {
                        AppWidgetManager mgr = AppWidgetManager.getInstance(appCtx);
                        int[] ids = mgr.getAppWidgetIds(
                                new ComponentName(appCtx, BerlinTransitWidget.class));
                        if (ids.length > 0 || Prefs.isCubeEnabled(appCtx)) {
                            WidgetScheduler.scheduleNext(appCtx);
                        }
                        pr.finish();
                    }
                }
            });
        }
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager mgr, int[] appWidgetIds) {
        final Context appCtx = context.getApplicationContext();
        // Paint cached snapshot immediately so the widget is never blank on placement
        TransitModels.Snapshot cached = TransitApi.loadCachedSnapshot(appCtx);
        pushBitmapToAllWidgets(appCtx, mgr, appWidgetIds, cached);

        final PendingResult pr = goAsync();
        EXEC.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    refreshNowSync(appCtx);
                } finally {
                    WidgetScheduler.scheduleNext(appCtx);
                    pr.finish();
                }
            }
        });
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager mgr,
                                          int appWidgetId, Bundle newOptions) {
        super.onAppWidgetOptionsChanged(context, mgr, appWidgetId, newOptions);
        TransitModels.Snapshot cached = TransitApi.loadCachedSnapshot(context);
        pushBitmapToWidget(context, mgr, appWidgetId, cached);
    }

    public static TransitModels.Snapshot refreshNowSync(Context ctx) {
        TransitModels.Snapshot snap = TransitApi.fetchSnapshot(ctx);
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, BerlinTransitWidget.class));
        if (ids.length > 0) {
            pushBitmapToAllWidgets(ctx, mgr, ids, snap);
        }

        if (Prefs.isCubeEnabled(ctx)) {
            long now = System.currentTimeMillis();
            long minMs = Prefs.getCubeIntervalSec(ctx) * 1000L;
            if (now - Prefs.getLastCubePushMs(ctx) >= minMs) {
                try {
                    byte[] jpg = TransitRenderer.renderCubeJpeg(snap);
                    TransitApi.pushJpegToUltra(Prefs.getCubeIp(ctx), jpg);
                    Prefs.setLastCubePushMs(ctx, now);
                } catch (Exception ignored) { }
            }
        }
        return snap;
    }

    private static void pushBitmapToAllWidgets(Context ctx, AppWidgetManager mgr,
                                               int[] ids, TransitModels.Snapshot snap) {
        for (int id : ids) {
            pushBitmapToWidget(ctx, mgr, id, snap);
        }
    }

    private static void pushBitmapToWidget(Context ctx, AppWidgetManager mgr,
                                           int appWidgetId, TransitModels.Snapshot snap) {
        Bundle opts = mgr.getAppWidgetOptions(appWidgetId);
        int minWdp = opts != null ? opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 240) : 240;
        int maxHdp = opts != null ? opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 260) : 260;
        if (minWdp < 120) minWdp = 240;
        if (maxHdp < 120) maxHdp = 240;

        float aspect = (float) minWdp / (float) maxHdp;
        aspect = Math.max(0.55f, Math.min(2.2f, aspect));

        // Keep RGB_565 bitmap safely under ~800 KB for Binder IPC reliability
        int targetW;
        int targetH;
        if (aspect >= 1f) {
            targetW = 640;
            targetH = Math.max(290, Math.round(640f / aspect));
        } else {
            targetH = 640;
            targetW = Math.max(320, Math.round(640f * aspect));
        }

        Bitmap bmp = TransitRenderer.render(snap, targetW, targetH,
                Prefs.getMaxRows(ctx), Prefs.showWeatherHeader(ctx), false);

        RemoteViews views = new RemoteViews(ctx.getPackageName(), R.layout.widget_berlin_transit);
        views.setImageViewBitmap(R.id.widget_image, bmp);

        // Top header bar -> open Settings / Stop Search
        Intent settingsIntent = new Intent(ctx, MainActivity.class);
        settingsIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent settingsPi = PendingIntent.getActivity(
                ctx, appWidgetId, settingsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.tap_settings, settingsPi);

        // Departure cards -> immediate refresh
        Intent refreshIntent = new Intent(ctx, BerlinTransitWidget.class);
        refreshIntent.setAction(WidgetScheduler.ACTION_REFRESH);
        PendingIntent refreshPi = PendingIntent.getBroadcast(
                ctx, 2000 + appWidgetId, refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.tap_refresh, refreshPi);

        mgr.updateAppWidget(appWidgetId, views);
    }
}
