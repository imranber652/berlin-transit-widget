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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class TransitApi {

    private static final String[] API_BASES = {
            "https://v6.bvg.transport.rest",
            "https://v6.vbb.transport.rest"
    };
    private static final long WEATHER_CACHE_MS = 10L * 60L * 1000L;
    private static final int MAX_NEARBY_STATIONS = 5;

    private static final class FetchResult {
        final String body;
        final String source;
        FetchResult(String body, String source) {
            this.body = body;
            this.source = source;
        }
    }

    public static List<TransitModels.StopItem> searchLocations(String query) throws Exception {
        String q = URLEncoder.encode(query.trim(), "UTF-8");
        String path = "/locations?stops=true&addresses=true&poi=false&results=8&query=" + q;
        FetchResult res = httpGetWithFallback(path, 5500, 6500);
        JSONArray arr = new JSONArray(res.body);
        List<TransitModels.StopItem> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null) continue;
            String type = obj.optString("type", "stop");
            String kind;
            if ("stop".equals(type) || "station".equals(type)) {
                kind = "stop";
            } else if ("location".equals(type)) {
                kind = "address";
            } else {
                continue;
            }
            String id = obj.isNull("id") ? "" : obj.optString("id", "");
            String name = obj.isNull("name") ? "" : obj.optString("name", "");
            if (name.isEmpty()) {
                name = obj.isNull("address") ? "" : obj.optString("address", "");
            }
            double lat = obj.optDouble("latitude", Double.NaN);
            double lon = obj.optDouble("longitude", Double.NaN);
            JSONObject loc = obj.optJSONObject("location");
            if (loc != null) {
                lat = loc.optDouble("latitude", lat);
                lon = loc.optDouble("longitude", lon);
            }
            if (name.isEmpty() || Double.isNaN(lat) || Double.isNaN(lon)) continue;
            if ("address".equals(kind)) {
                id = "";
            }
            out.add(new TransitModels.StopItem(id, name, kind, lat, lon, 0));
        }
        return out;
    }

    public static List<TransitModels.StopItem> findNearbyStations(
            double lat, double lon, int radiusM, String anchorStopId, String anchorStopName) {
        List<TransitModels.StopItem> out = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        if (radiusM <= 0) {
            if (anchorStopId != null && !anchorStopId.isEmpty()) {
                out.add(new TransitModels.StopItem(anchorStopId, anchorStopName, "stop", lat, lon, 0));
            }
            return out;
        }

        try {
            String path = String.format(Locale.US,
                    "/locations/nearby?latitude=%.6f&longitude=%.6f&distance=%d&results=10&stops=true&poi=false",
                    lat, lon, radiusM);
            FetchResult res = httpGetWithFallback(path, 5500, 6500);
            JSONArray arr = new JSONArray(res.body);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                String t = obj.optString("type", "");
                if (!"stop".equals(t) && !"station".equals(t)) continue;
                String id = obj.optString("id", "");
                String name = obj.optString("name", "");
                if (id.isEmpty() || name.isEmpty() || seenIds.contains(id)) continue;

                JSONObject loc = obj.optJSONObject("location");
                double slat = loc != null ? loc.optDouble("latitude", lat) : lat;
                double slon = loc != null ? loc.optDouble("longitude", lon) : lon;
                int dist = obj.has("distance")
                        ? obj.optInt("distance", haversineMeters(lat, lon, slat, slon))
                        : haversineMeters(lat, lon, slat, slon);

                boolean dupName = false;
                for (TransitModels.StopItem ex : out) {
                    if (ex.name.equalsIgnoreCase(name)) {
                        dupName = true;
                        break;
                    }
                }
                if (dupName) continue;

                seenIds.add(id);
                out.add(new TransitModels.StopItem(id, name, "stop", slat, slon, dist));
                if (out.size() >= MAX_NEARBY_STATIONS) break;
            }
        } catch (Exception ignored) { }

        if (anchorStopId != null && !anchorStopId.isEmpty() && !seenIds.contains(anchorStopId)) {
            out.add(0, new TransitModels.StopItem(anchorStopId, anchorStopName, "stop", lat, lon, 0));
            if (out.size() > MAX_NEARBY_STATIONS) {
                out = new ArrayList<>(out.subList(0, MAX_NEARBY_STATIONS));
            }
        }

        Collections.sort(out, new Comparator<TransitModels.StopItem>() {
            @Override
            public int compare(TransitModels.StopItem a, TransitModels.StopItem b) {
                return Integer.compare(a.distanceM, b.distanceM);
            }
        });
        return out;
    }

    public static TransitModels.Snapshot fetchSnapshot(Context ctx) {
        long nowMs = System.currentTimeMillis();
        TransitModels.WeatherInfo weather = getWeather(ctx);

        List<TransitModels.StopItem> stations = Prefs.getActiveStops(ctx);
        if (stations.isEmpty()) {
            stations = findNearbyStations(
                    Prefs.getLat(ctx),
                    Prefs.getLon(ctx),
                    Math.max(600, Prefs.getNearbyRadiusM(ctx)),
                    Prefs.getStopId(ctx),
                    Prefs.getStopName(ctx));
            if (!stations.isEmpty()) {
                Prefs.saveNearbyStops(ctx, stations);
            }
        }

        String header = Prefs.getStopName(ctx);
        if (stations.isEmpty()) {
            return new TransitModels.Snapshot(header, 0,
                    Collections.<TransitModels.Departure>emptyList(),
                    weather, nowMs, false, "NONE",
                    "No nearby stops found — search again");
        }

        StringBuilder filterQs = new StringBuilder();
        filterQs.append("?duration=60&results=18&remarks=false&ferry=false&express=false");
        if (!Prefs.showSubway(ctx)) filterQs.append("&subway=false");
        if (!Prefs.showSuburban(ctx)) filterQs.append("&suburban=false");
        if (!Prefs.showRegional(ctx)) filterQs.append("&regional=false");
        if (!Prefs.showTram(ctx)) filterQs.append("&tram=false");
        if (!Prefs.showBus(ctx)) filterQs.append("&bus=false");

        JSONArray mergedCache = new JSONArray();
        int okStations = 0;
        String lastSource = "BVG";
        String lastErr = "";

        for (TransitModels.StopItem st : stations) {
            try {
                String path = "/stops/" + st.id + "/departures" + filterQs;
                FetchResult res = httpGetWithFallback(path, 5000, 6000);
                lastSource = res.source;
                JSONArray deps = extractDeparturesArray(res.body);
                for (int i = 0; i < deps.length(); i++) {
                    JSONObject obj = deps.optJSONObject(i);
                    if (obj == null) continue;
                    obj.put("_stName", st.name);
                    obj.put("_stDist", st.distanceM);
                    mergedCache.put(obj);
                }
                okStations++;
            } catch (Exception e) {
                lastErr = safeMsg(e);
            }
        }

        if (okStations > 0) {
            String rawMerged = mergedCache.toString();
            Prefs.saveLastDepsCache(ctx, rawMerged, nowMs, lastSource);
            List<TransitModels.Departure> processed = parseAndGroup(ctx, rawMerged, nowMs);
            String msg = "LIVE (" + lastSource + ") · " + okStations + "/" + stations.size()
                    + " stations · " + processed.size() + " rows";
            return new TransitModels.Snapshot(header, stations.size(), processed, weather,
                    nowMs, true, lastSource, msg);
        }

        String cached = Prefs.getLastDepsCache(ctx);
        if (!cached.isEmpty()) {
            List<TransitModels.Departure> processed = parseAndGroup(ctx, cached, nowMs);
            return new TransitModels.Snapshot(header, stations.size(), processed, weather,
                    Prefs.getLastDepsTs(ctx), false, Prefs.getLastApiSource(ctx),
                    "CACHED (API error: " + lastErr + ")");
        }

        return new TransitModels.Snapshot(header, stations.size(),
                Collections.<TransitModels.Departure>emptyList(),
                weather, nowMs, false, "NONE",
                "Offline: " + (lastErr.isEmpty() ? "no internet" : lastErr));
    }

    public static TransitModels.Snapshot loadCachedSnapshot(Context ctx) {
        long nowMs = System.currentTimeMillis();
        long cacheTs = Prefs.getLastDepsTs(ctx);
        boolean fresh = cacheTs > 0 && (nowMs - cacheTs) <= 3L * 60L * 1000L;
        TransitModels.WeatherInfo weather = new TransitModels.WeatherInfo(
                Prefs.getCachedTempC(ctx), Prefs.getCachedWeatherCode(ctx), Prefs.hasCachedWeather(ctx));
        int stCount = Math.max(1, Prefs.getActiveStops(ctx).size());
        String cached = Prefs.getLastDepsCache(ctx);
        if (!cached.isEmpty()) {
            List<TransitModels.Departure> processed = parseAndGroup(ctx, cached, nowMs);
            String src = Prefs.getLastApiSource(ctx);
            return new TransitModels.Snapshot(Prefs.getStopName(ctx), stCount, processed, weather,
                    cacheTs, fresh, src,
                    (fresh ? "LIVE (" : "CACHED (") + src + ") · " + processed.size() + " rows");
        }
        return new TransitModels.Snapshot(Prefs.getStopName(ctx), stCount,
                Collections.<TransitModels.Departure>emptyList(), weather, nowMs, false, "NONE",
                "Tap Refresh Live Now");
    }

    private static JSONArray extractDeparturesArray(String raw) throws Exception {
        String trimmed = raw.trim();
        if (trimmed.startsWith("[")) {
            return new JSONArray(trimmed);
        }
        JSONObject root = new JSONObject(trimmed);
        JSONArray arr = root.optJSONArray("departures");
        return arr != null ? arr : new JSONArray();
    }

    private static List<TransitModels.Departure> parseAndGroup(Context ctx, String rawMerged, long nowMs) {
        List<TransitModels.Departure> flat = new ArrayList<>();
        Set<String> seenTrips = new HashSet<>();

        try {
            JSONArray arr = new JSONArray(rawMerged);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null || obj.optBoolean("cancelled", false)) continue;

                JSONObject line = obj.optJSONObject("line");
                if (line == null) continue;

                String name = line.optString("name", "").replace(" ", "").trim();
                String product = line.optString("product", "bus").toLowerCase(Locale.US);
                if (name.isEmpty() || !isProductAllowed(ctx, product)) continue;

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
                if (epochMs < nowMs - 30_000L) continue;

                String dir = obj.optString("direction", "").trim();
                String tripId = obj.isNull("tripId") ? "" : obj.optString("tripId", "");
                String dedupKey = !tripId.isEmpty()
                        ? (tripId + "|" + dir)
                        : (product + "|" + name + "|" + normalizeDir(dir) + "|" + (epochMs / 60_000L));
                if (seenTrips.contains(dedupKey)) continue;
                seenTrips.add(dedupKey);

                String stName = obj.optString("_stName", Prefs.getStopName(ctx));
                int stDist = obj.optInt("_stDist", 0);
                int delaySec = obj.isNull("delay") ? 0 : obj.optInt("delay", 0);

                flat.add(new TransitModels.Departure(
                        tripId, name, product, dir, stName, stDist, epochMs, delaySec, realtime));
            }
        } catch (Exception ignored) { }

        Collections.sort(flat, new Comparator<TransitModels.Departure>() {
            @Override
            public int compare(TransitModels.Departure a, TransitModels.Departure b) {
                return Long.compare(a.epochMillis, b.epochMillis);
            }
        });

        int mode = Prefs.getGroupMode(ctx);
        if (mode == Prefs.GROUP_RAW) {
            return flat;
        }

        // GROUP_BOTH_WAYS keys on product + line + direction so BOTH directions show!
        Map<String, TransitModels.Departure> grouped = new LinkedHashMap<>();
        for (TransitModels.Departure d : flat) {
            String key = (mode == Prefs.GROUP_ONE_LINE)
                    ? (d.product + "|" + d.lineName)
                    : (d.product + "|" + d.lineName + "|" + normalizeDir(d.direction));
            TransitModels.Departure existing = grouped.get(key);
            if (existing == null) {
                grouped.put(key, d);
            } else if (existing.extraEpochs.size() < 2) {
                existing.extraEpochs.add(d.epochMillis);
            }
        }
        return new ArrayList<>(grouped.values());
    }

    private static String normalizeDir(String dir) {
        if (dir == null) return "";
        return dir.toLowerCase(Locale.GERMANY)
                .replace("berlin", "")
                .replaceAll("[^a-z0-9äöüß]+", "");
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
            String raw = httpGet(url, 4000, 4500);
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
        String partHeader = "--" + boundary + "
"
                + "Content-Disposition: form-data; name="file"; filename="" + imgName + ""
"
                + "Content-Type: image/jpeg

";
        body.write(partHeader.getBytes(StandardCharsets.UTF_8));
        body.write(jpegBytes);
        body.write(("
--" + boundary + "--
").getBytes(StandardCharsets.UTF_8));
        byte[] payload = body.toByteArray();

        HttpURLConnection conn = (HttpURLConnection) new URL(
                "http://" + ip + "/doUpload?dir=/image/").openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(7000);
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

        httpGet("http://" + ip + "/set?img=/image/" + imgName, 4500, 5000);
        httpGet("http://" + ip + "/set?theme=3", 4500, 5000);
    }

    private static FetchResult httpGetWithFallback(String path, int connectMs, int readMs)
            throws Exception {
        Exception last = null;
        for (String base : API_BASES) {
            try {
                String body = httpGet(base + path, connectMs, readMs);
                String src = base.contains("vbb") ? "VBB" : "BVG";
                return new FetchResult(body, src);
            } catch (Exception e) {
                last = e;
            }
        }
        throw last != null ? last : new RuntimeException("All APIs failed");
    }

    private static String httpGet(String urlStr, int connectMs, int readMs) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(connectMs);
            conn.setReadTimeout(readMs);
            conn.setRequestProperty("User-Agent", "BerlinTransitWidget/2.0");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new RuntimeException("HTTP " + code);
            }
            InputStream is = conn.getInputStream();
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

    private static int haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return (int) Math.round(2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a)));
    }

    private static String safeMsg(Exception e) {
        String m = e.getMessage();
        return (m == null || m.trim().isEmpty()) ? e.getClass().getSimpleName() : m;
    }
}
