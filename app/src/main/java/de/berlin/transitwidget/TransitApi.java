package de.berlin.transitwidget;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class TransitApi {

    private static final long WEATHER_CACHE_MS = 10L * 60L * 1000L;

    public static List<TransitModels.StopItem> searchStops(String query) throws Exception {
        String q = URLEncoder.encode(query.trim(), "UTF-8");
        String url = "https://v6.bvg.transport.rest/locations?poi=false&addresses=false&results=8&query=" + q;
        String raw = httpGet(url, 10000);
        JSONArray arr = new JSONArray(raw);
        List<TransitModels.StopItem> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null) continue;
            String t = obj.optString("type", "stop");
            if (!"stop".equals(t) && !"station".equals(t)) continue;
            String id = obj.optString("id", "");
            String name = obj.optString("name", "");
            if (id.isEmpty() || name.isEmpty()) continue;
            JSONObject loc = obj.optJSONObject("location");
            double lat = loc != null ? loc.optDouble("latitude", Prefs.DEFAULT_LAT) : Prefs.DEFAULT_LAT;
            double lon = loc != null ? loc.optDouble("longitude", Prefs.DEFAULT_LON) : Prefs.DEFAULT_LON;
            out.add(new TransitModels.StopItem(id, name, lat, lon));
        }
        return out;
    }

    public static TransitModels.Snapshot fetchSnapshot(Context ctx) {
        String stopId = Prefs.getStopId(ctx);
        String stopName = Prefs.getStopName(ctx);
        TransitModels.WeatherInfo weather = getWeather(ctx);
        long nowMs = System.currentTimeMillis();

        StringBuilder url = new StringBuilder();
        url.append("https://v6.bvg.transport.rest/stops/")
           .append(stopId)
           .append("/departures?duration=90&results=30&remarks=false&ferry=false&express=false");
        if (!Prefs.showSubway(ctx)) url.append("&subway=false");
        if (!Prefs.showSuburban(ctx)) url.append("&suburban=false");
        if (!Prefs.showRegional(ctx)) url.append("&regional=false");
        if (!Prefs.showTram(ctx)) url.append("&tram=false");
        if (!Prefs.showBus(ctx)) url.append("&bus=false");

        try {
            String raw = httpGet(url.toString(), 10000);
            List<TransitModels.Departure> parsed = parseDepartures(ctx, raw, nowMs);
            Prefs.saveLastDepsJson(ctx, raw, nowMs);
            return new TransitModels.Snapshot(stopName, parsed, weather, nowMs, true,
                    "Live · " + parsed.size() + " lines");
        } catch (Exception e) {
            String cached = Prefs.getLastDepsJson(ctx);
            if (!cached.isEmpty()) {
                try {
                    List<TransitModels.Departure> parsed = parseDepartures(ctx, cached, nowMs);
                    return new TransitModels.Snapshot(stopName, parsed, weather,
                            Prefs.getLastDepsTs(ctx), false,
                            "Offline (cached): " + safeMsg(e));
                } catch (Exception ignored) { }
            }
            return new TransitModels.Snapshot(stopName, Collections.<TransitModels.Departure>emptyList(),
                    weather, nowMs, false, "Error: " + safeMsg(e));
        }
    }

    public static TransitModels.Snapshot loadCachedSnapshot(Context ctx) {
        long nowMs = System.currentTimeMillis();
        TransitModels.WeatherInfo weather = new TransitModels.WeatherInfo(
                Prefs.getCachedTempC(ctx), Prefs.getCachedWeatherCode(ctx), Prefs.hasCachedWeather(ctx));
        String cached = Prefs.getLastDepsJson(ctx);
        if (!cached.isEmpty()) {
            try {
                List<TransitModels.Departure> parsed = parseDepartures(ctx, cached, nowMs);
                return new TransitModels.Snapshot(Prefs.getStopName(ctx), parsed, weather,
                        Prefs.getLastDepsTs(ctx), false, "Cached — tap Refresh");
            } catch (Exception ignored) { }
        }
        return new TransitModels.Snapshot(Prefs.getStopName(ctx),
                Collections.<TransitModels.Departure>emptyList(), weather, nowMs, false,
                "Tap Refresh to load live data");
    }

    private static List<TransitModels.Departure> parseDepartures(Context ctx, String raw, long nowMs)
            throws Exception {
        String trimmed = raw.trim();
        JSONArray arr;
        if (trimmed.startsWith("[")) {
            arr = new JSONArray(trimmed);
        } else {
            JSONObject root = new JSONObject(trimmed);
            arr = root.optJSONArray("departures");
            if (arr == null) arr = new JSONArray();
        }

        List<TransitModels.Departure> flat = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null || obj.optBoolean("cancelled", false)) continue;

            JSONObject line = obj.optJSONObject("line");
            if (line == null) continue;

            String name = line.optString("name", "").replace(" ", "").trim();
            String product = line.optString("product", "bus").toLowerCase(Locale.US);
            if (name.isEmpty()) continue;

            // Client-side product filter safety check
            if (!isProductAllowed(ctx, product)) continue;

            String whenStr = obj.isNull("when") ? "" : obj.optString("when", "");
            boolean realtime = !whenStr.isEmpty();
            if (whenStr.isEmpty()) {
                whenStr = obj.isNull("plannedWhen") ? "" : obj.optString("plannedWhen", "");
            }
            if (whenStr.isEmpty()) continue;

            long epochMs;
            try {
                epochMs = OffsetDateTime.parse(whenStr).toInstant().toEpochMilli();
            } catch (Exception ignored) {
                continue;
            }
            // Drop trains that departed > 35 seconds ago
            if (epochMs < nowMs - 35_000L) continue;

            String dir = obj.optString("direction", "").trim();
            int delaySec = obj.isNull("delay") ? 0 : obj.optInt("delay", 0);

            flat.add(new TransitModels.Departure(name, product, dir, epochMs, delaySec, realtime));
        }

        Collections.sort(flat, new Comparator<TransitModels.Departure>() {
            @Override
            public int compare(TransitModels.Departure a, TransitModels.Departure b) {
                return Long.compare(a.epochMillis, b.epochMillis);
            }
        });

        if (!Prefs.groupByLine(ctx)) {
            return flat;
        }

        Map<String, TransitModels.Departure> grouped = new LinkedHashMap<>();
        for (TransitModels.Departure d : flat) {
            String key = d.product + "|" + d.lineName;
            TransitModels.Departure existing = grouped.get(key);
            if (existing == null) {
                grouped.put(key, d);
            } else if (existing.extraMinutes.size() < 2) {
                int mins = Math.max(0, (int) ((d.epochMillis - nowMs) / 60_000L));
                existing.extraMinutes.add(mins);
            }
        }
        return new ArrayList<>(grouped.values());
    }

    private static boolean isProductAllowed(Context ctx, String product) {
        switch (product) {
            case "subway":   return Prefs.showSubway(ctx);
            case "suburban": return Prefs.showSuburban(ctx);
            case "regional": return Prefs.showRegional(ctx);
            case "tram":     return Prefs.showTram(ctx);
            case "bus":      return Prefs.showBus(ctx);
            default:         return false;
        }
    }

    private static TransitModels.WeatherInfo getWeather(Context ctx) {
        long now = System.currentTimeMillis();
        if (Prefs.hasCachedWeather(ctx) && (now - Prefs.getCachedWeatherTs(ctx)) < WEATHER_CACHE_MS) {
            return new TransitModels.WeatherInfo(
                    Prefs.getCachedTempC(ctx), Prefs.getCachedWeatherCode(ctx), true);
        }
        try {
            String url = String.format(Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                            "&current=temperature_2m,weather_code&timezone=Europe%%2FBerlin",
                    Prefs.getLat(ctx), Prefs.getLon(ctx));
            String raw = httpGet(url, 8000);
            JSONObject cur = new JSONObject(raw).optJSONObject("current");
            if (cur != null) {
                int temp = (int) Math.round(cur.optDouble("temperature_2m", 0));
                int code = cur.optInt("weather_code", 0);
                Prefs.saveWeatherCache(ctx, temp, code, now);
                return new TransitModels.WeatherInfo(temp, code, true);
            }
        } catch (Exception ignored) { }

        return new TransitModels.WeatherInfo(
                Prefs.getCachedTempC(ctx), Prefs.getCachedWeatherCode(ctx), Prefs.hasCachedWeather(ctx));
    }

    public static void pushJpegToUltra(String cubeIp, byte[] jpegBytes) throws Exception {
        String ip = cubeIp.trim().replace("http://", "").replace("https://", "");
        while (ip.endsWith("/")) ip = ip.substring(0, ip.length() - 1);

        String imgName = "transit.jpg";
        String boundary = "----BerlinTransitBoundary" + System.currentTimeMillis();

        ByteArrayOutputStream body = new ByteArrayOutputStream();
        String partHeader = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"" + imgName + "\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n";
        body.write(partHeader.getBytes(StandardCharsets.UTF_8));
        body.write(jpegBytes);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        byte[] payload = body.toByteArray();

        HttpURLConnection conn = (HttpURLConnection) new URL(
                "http://" + ip + "/doUpload?dir=/image/").openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(10000);
            conn.setFixedLengthStreamingMode(payload.length);
            conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new RuntimeException("Upload HTTP " + code);
            }
        } finally {
            conn.disconnect();
        }

        httpGet("http://" + ip + "/set?img=/image/" + imgName, 7000);
        httpGet("http://" + ip + "/set?theme=3", 7000);
    }

    private static String httpGet(String urlStr, int timeoutMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            conn.setRequestProperty("User-Agent", "BerlinTransitWidget/1.0");
            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            if (code < 200 || code >= 300) {
                throw new RuntimeException("HTTP " + code);
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }

    private static String safeMsg(Exception e) {
        String m = e.getMessage();
        return (m == null || m.trim().isEmpty()) ? e.getClass().getSimpleName() : m;
    }
}
