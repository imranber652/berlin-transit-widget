package de.berlin.transitwidget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

public final class WidgetScheduler {

    public static final String ACTION_REFRESH = "de.berlin.transitwidget.ACTION_REFRESH";

    private static PendingIntent buildIntent(Context ctx) {
        Intent i = new Intent(ctx, BerlinTransitWidget.class);
        i.setAction(ACTION_REFRESH);
        return PendingIntent.getBroadcast(
                ctx,
                1001,
                i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    public static void scheduleNext(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        long triggerAt = System.currentTimeMillis() + (Prefs.getRefreshSec(ctx) * 1000L);
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, buildIntent(ctx));
    }

    public static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        am.cancel(buildIntent(ctx));
    }
}
