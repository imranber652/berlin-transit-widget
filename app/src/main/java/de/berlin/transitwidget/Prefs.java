package de.berlin.transitwidget;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class Prefs {
    private static final String NAME = "berlin_transit_prefs";

    public static final String DEFAULT_STOP_ID = "900100003";
    public static final String DEFAULT_STOP_NAME = "S+U Alexanderplatz";
    public static final double DEFAULT_LAT = 52.521508;
    public static final double DEFAULT_LON = 13.411267;
    public static final String DEFAULT_CUBE_IP = "192.168.178.51";

    public static final int GROUP_BOTH_WAYS = 0;
    public static final int GROUP_RAW = 1;
    public static final int GROUP_ONE_LINE = 2;

    private static SharedPreferences sp(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static String getStopId(Context ctx) {
        return sp(ctx).getString("stop_id", DEFAULT_STOP_ID);
    }

    public static String getStopName(Context ctx) {
        return sp(ctx).getString("stop_name", DEFAULT_STOP_NAME);
    }

    public static String getStopKind(Context ctx) {
        return sp(ctx).getString("stop_kind", "stop");
    }

    public static double getLat(Context ctx) {
        try {
            return Double.parseDouble(sp(ctx).getString("lat", String.valueOf(DEFAULT_LAT)));
        } catch (Exception e) {
            return DEFAULT_LAT;
        }
    }

    public static double getLon(Context ctx) {
        try {
            return Double.parseDouble(sp(ctx).getString("lon", String.valueOf(DEFAULT_LON)));
        } catch (Exception e) {
            return DEFAULT_LON;
        }
    }

    public static void setHomeAnchor(Context ctx, String id, String name, String kind,
                                     double lat, double lon) {
        sp(ctx).edit()
                .putString("stop_id", id == null ? "" : id)
                .putString("stop_name", name == null ? DEFAULT_STOP_NAME : name)
                .putString("stop_kind", kind == null ? "stop" : kind)
                .putString("lat", String.valueOf(lat))
                .putString("lon", String.valueOf(lon))
                .apply();
    }

    public static void saveNearbyStops(Context ctx, List<TransitModels.StopItem> stops) {
        JSONArray arr = new JSONArray();
        for (TransitModels.StopItem s : stops) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", s.id);
                o.put("name", s.name);
                o.put("lat", s.lat);
                o.put("lon", s.lon);
                o.put("dist", s.distanceM);
                arr.put(o);
            } catch (Exception ignored) { }
        }
        sp(ctx).edit().putString("nearby_stops_json", arr.toString()).apply();
    }

    public static List<TransitModels.StopItem> getActiveStops(Context ctx) {
        List<TransitModels.StopItem> out = new ArrayList<>();
        int radius = getNearbyRadiusM(ctx);
        if (radius > 0) {
            String raw = sp(ctx).getString("nearby_stops_json", "");
            if (!raw.isEmpty()) {
                try {
                    JSONArray arr = new JSONArray(raw);
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        String id = o.optString("id", "");
                        String name = o.optString("name", "");
                        if (id.isEmpty() || name.isEmpty()) continue;
                        out.add(new TransitModels.StopItem(
                                id, name, "stop",
                                o.optDouble("lat", getLat(ctx)),
                                o.optDouble("lon", getLon(ctx)),
                                o.optInt("dist", 0)));
                    }
                } catch (Exception ignored) { }
            }
        }
        if (out.isEmpty()) {
            String id = getStopId(ctx);
            if (!id.isEmpty() && "stop".equals(getStopKind(ctx))) {
                out.add(new TransitModels.StopItem(
                        id, getStopName(ctx), "stop", getLat(ctx), getLon(ctx), 0));
            }
        }
        return out;
    }

    public static int getNearbyRadiusM(Context ctx) {
        return sp(ctx).getInt("nearby_radius_m", 600);
    }

    public static boolean showSubway(Context ctx) { return sp(ctx).getBoolean("m_subway", true); }
    public static boolean showSuburban(Context ctx) { return sp(ctx).getBoolean("m_suburban", true); }
    public static boolean showRegional(Context ctx) { return sp(ctx).getBoolean("m_regional", true); }
    public static boolean showTram(Context ctx) { return sp(ctx).getBoolean("m_tram", true); }
    public static boolean showBus(Context ctx) { return sp(ctx).getBoolean("m_bus", true); }

    public static int getGroupMode(Context ctx) {
        return sp(ctx).getInt("group_mode", GROUP_BOTH_WAYS);
    }

    public static boolean showStationOnCards(Context ctx) {
        return sp(ctx).getBoolean("show_station_cards", true);
    }

    public static boolean showWeatherHeader(Context ctx) {
        return sp(ctx).getBoolean("show_weather", true);
    }

    public static int getMaxRows(Context ctx) {
        return sp(ctx).getInt("max_rows", 6);
    }

    public static int getRefreshSec(Context ctx) {
        return Math.max(30, sp(ctx).getInt("refresh_sec", 60));
    }

    public static boolean isKeepAliveEnabled(Context ctx) {
        return sp(ctx).getBoolean("keep_alive_service", true);
    }

    public static boolean isCubeEnabled(Context ctx) {
        return sp(ctx).getBoolean("cube_enabled", false);
    }

    public static boolean isCubeOnlyOnChange(Context ctx) {
        return sp(ctx).getBoolean("cube_only_change", true);
    }

    public static String getCubeIp(Context ctx) {
        return sp(ctx).getString("cube_ip", DEFAULT_CUBE_IP);
    }

    public static int getCubeIntervalSec(Context ctx) {
        return Math.max(30, sp(ctx).getInt("cube_interval_sec", 90));
    }

    public static long getLastCubePushMs(Context ctx) {
        return sp(ctx).getLong("last_cube_push_ms", 0L);
    }

    public static String getLastCubeHash(Context ctx) {
        return sp(ctx).getString("last_cube_hash", "");
    }

    public static void saveCubePushState(Context ctx, long ms, String hash) {
        sp(ctx).edit()
                .putLong("last_cube_push_ms", ms)
                .putString("last_cube_hash", hash == null ? "" : hash)
                .apply();
    }

    public static void saveOptions(Context ctx, boolean keepAlive, int refreshSec,
                                   int radiusM, boolean subway, boolean suburban,
                                   boolean regional, boolean tram, boolean bus,
                                   int groupMode, int maxRows, boolean showStation,
                                   boolean weather, boolean cubeEnabled,
                                   boolean cubeOnlyChange, String cubeIp,
                                   int cubeIntervalSec) {
        String cleanIp = cubeIp == null ? DEFAULT_CUBE_IP : cubeIp.trim()
                .replace("http://", "").replace("https://", "");
        while (cleanIp.endsWith("/")) {
            cleanIp = cleanIp.substring(0, cleanIp.length() - 1);
        }
        if (cleanIp.isEmpty()) cleanIp = DEFAULT_CUBE_IP;

        sp(ctx).edit()
                .putBoolean("keep_alive_service", keepAlive)
                .putInt("refresh_sec", Math.max(30, refreshSec))
                .putInt("nearby_radius_m", Math.max(0, radiusM))
                .putBoolean("m_subway", subway)
                .putBoolean("m_suburban", suburban)
                .putBoolean("m_regional", regional)
                .putBoolean("m_tram", tram)
                .putBoolean("m_bus", bus)
                .putInt("group_mode", groupMode)
                .putInt("max_rows", Math.max(3, Math.min(8, maxRows)))
                .putBoolean("show_station_cards", showStation)
                .putBoolean("show_weather", weather)
                .putBoolean("cube_enabled", cubeEnabled)
                .putBoolean("cube_only_change", cubeOnlyChange)
                .putString("cube_ip", cleanIp)
                .putInt("cube_interval_sec", Math.max(30, cubeIntervalSec))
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

    public static String getLastDepsCache(Context ctx) {
        return sp(ctx).getString("last_multi_deps_v2", "");
    }

    public static long getLastDepsTs(Context ctx) {
        return sp(ctx).getLong("last_multi_deps_ts", 0L);
    }

    public static String getLastApiSource(Context ctx) {
        return sp(ctx).getString("last_api_src", "BVG");
    }

    public static void saveLastDepsCache(Context ctx, String json, long tsMs, String apiSource) {
        sp(ctx).edit()
                .putString("last_multi_deps_v2", json)
                .putLong("last_multi_deps_ts", tsMs)
                .putString("last_api_src", apiSource == null ? "BVG" : apiSource)
                .apply();
    }
}
