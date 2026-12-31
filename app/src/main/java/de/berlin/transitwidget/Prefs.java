package de.berlin.transitwidget;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    private static final String NAME = "berlin_transit_prefs";

    public static final String DEFAULT_STOP_ID = "900100003";
    public static final String DEFAULT_STOP_NAME = "S+U Alexanderplatz";
    public static final double DEFAULT_LAT = 52.521508;
    public static final double DEFAULT_LON = 13.411267;
    public static final String DEFAULT_CUBE_IP = "192.168.178.51";

    private static SharedPreferences sp(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static String getStopId(Context ctx) {
        return sp(ctx).getString("stop_id", DEFAULT_STOP_ID);
    }

    public static String getStopName(Context ctx) {
        return sp(ctx).getString("stop_name", DEFAULT_STOP_NAME);
    }

    public static double getLat(Context ctx) {
        return Double.parseDouble(sp(ctx).getString("lat", String.valueOf(DEFAULT_LAT)));
    }

    public static double getLon(Context ctx) {
        return Double.parseDouble(sp(ctx).getString("lon", String.valueOf(DEFAULT_LON)));
    }

    public static void setStop(Context ctx, String id, String name, double lat, double lon) {
        sp(ctx).edit()
                .putString("stop_id", id)
                .putString("stop_name", name)
                .putString("lat", String.valueOf(lat))
                .putString("lon", String.valueOf(lon))
                .apply();
    }

    public static boolean showSubway(Context ctx) { return sp(ctx).getBoolean("m_subway", true); }
    public static boolean showSuburban(Context ctx) { return sp(ctx).getBoolean("m_suburban", true); }
    public static boolean showRegional(Context ctx) { return sp(ctx).getBoolean("m_regional", true); }
    public static boolean showTram(Context ctx) { return sp(ctx).getBoolean("m_tram", true); }
    public static boolean showBus(Context ctx) { return sp(ctx).getBoolean("m_bus", true); }
    public static boolean groupByLine(Context ctx) { return sp(ctx).getBoolean("group_lines", true); }
    public static boolean showWeatherHeader(Context ctx) { return sp(ctx).getBoolean("show_weather", true); }
    public static int getMaxRows(Context ctx) { return sp(ctx).getInt("max_rows", 4); }
    public static int getRefreshSec(Context ctx) { return Math.max(60, sp(ctx).getInt("refresh_sec", 60)); }

    public static boolean isCubeEnabled(Context ctx) { return sp(ctx).getBoolean("cube_enabled", false); }
    public static String getCubeIp(Context ctx) { return sp(ctx).getString("cube_ip", DEFAULT_CUBE_IP); }
    public static int getCubeIntervalSec(Context ctx) { return Math.max(60, sp(ctx).getInt("cube_interval_sec", 120)); }
    public static long getLastCubePushMs(Context ctx) { return sp(ctx).getLong("last_cube_push_ms", 0L); }
    public static void setLastCubePushMs(Context ctx, long ms) {
        sp(ctx).edit().putLong("last_cube_push_ms", ms).apply();
    }

    public static void saveOptions(Context ctx, boolean subway, boolean suburban, boolean regional,
                                   boolean tram, boolean bus, boolean groupLines, boolean weather,
                                   int maxRows, int refreshSec, boolean cubeEnabled,
                                   String cubeIp, int cubeIntervalSec) {
        String cleanIp = cubeIp == null ? DEFAULT_CUBE_IP : cubeIp.trim()
                .replace("http://", "").replace("https://", "");
        while (cleanIp.endsWith("/")) {
            cleanIp = cleanIp.substring(0, cleanIp.length() - 1);
        }
        if (cleanIp.isEmpty()) cleanIp = DEFAULT_CUBE_IP;

        sp(ctx).edit()
                .putBoolean("m_subway", subway)
                .putBoolean("m_suburban", suburban)
                .putBoolean("m_regional", regional)
                .putBoolean("m_tram", tram)
                .putBoolean("m_bus", bus)
                .putBoolean("group_lines", groupLines)
                .putBoolean("show_weather", weather)
                .putInt("max_rows", maxRows)
                .putInt("refresh_sec", Math.max(60, refreshSec))
                .putBoolean("cube_enabled", cubeEnabled)
                .putString("cube_ip", cleanIp)
                .putInt("cube_interval_sec", Math.max(60, cubeIntervalSec))
                .apply();
    }

    public static int getCachedTempC(Context ctx) { return sp(ctx).getInt("w_temp", 0); }
    public static int getCachedWeatherCode(Context ctx) { return sp(ctx).getInt("w_code", 0); }
    public static long getCachedWeatherTs(Context ctx) { return sp(ctx).getLong("w_ts", 0L); }
    public static boolean hasCachedWeather(Context ctx) { return sp(ctx).getBoolean("w_valid", false); }

    public static void saveWeatherCache(Context ctx, int tempC, int code, long tsMs) {
        sp(ctx).edit()
                .putInt("w_temp", tempC)
                .putInt("w_code", code)
                .putLong("w_ts", tsMs)
                .putBoolean("w_valid", true)
                .apply();
    }

    public static String getLastDepsJson(Context ctx) {
        return sp(ctx).getString("last_deps_json", "");
    }

    public static long getLastDepsTs(Context ctx) {
        return sp(ctx).getLong("last_deps_ts", 0L);
    }

    public static void saveLastDepsJson(Context ctx, String json, long tsMs) {
        sp(ctx).edit()
                .putString("last_deps_json", json)
                .putLong("last_deps_ts", tsMs)
                .apply();
    }
}
