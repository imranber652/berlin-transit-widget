package de.berlin.transitwidget;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class TransitRenderer {

    private static final ZoneId BERLIN_TZ = ZoneId.of("Europe/Berlin");
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMANY);

    private static final Map<String, Integer> LINE_COLORS = new HashMap<>();
    static {
        LINE_COLORS.put("U1", 0xFF55A822);
        LINE_COLORS.put("U2", 0xFFDA421E);
        LINE_COLORS.put("U3", 0xFF007A5B);
        LINE_COLORS.put("U4", 0xFFC4A600);
        LINE_COLORS.put("U5", 0xFF7E5228);
        LINE_COLORS.put("U6", 0xFF7A57A3);
        LINE_COLORS.put("U7", 0xFF3B82B8);
        LINE_COLORS.put("U8", 0xFF1D4E89);
        LINE_COLORS.put("U9", 0xFFE86F17);

        LINE_COLORS.put("S1", 0xFFDA6BA2);
        LINE_COLORS.put("S2", 0xFF007734);
        LINE_COLORS.put("S3", 0xFF0066AD);
        LINE_COLORS.put("S5", 0xFFEC6011);
        LINE_COLORS.put("S7", 0xFF8A56AC);
        LINE_COLORS.put("S9", 0xFFB80F44);
        LINE_COLORS.put("S25", 0xFF007734);
        LINE_COLORS.put("S26", 0xFF007734);
        LINE_COLORS.put("S41", 0xFFAD5937);
        LINE_COLORS.put("S42", 0xFFCB6418);
        LINE_COLORS.put("S45", 0xFFCD9C53);
        LINE_COLORS.put("S46", 0xFFCD9C53);
        LINE_COLORS.put("S47", 0xFFCD9C53);
        LINE_COLORS.put("S75", 0xFF8A56AC);
        LINE_COLORS.put("S8", 0xFF66AA22);
        LINE_COLORS.put("S85", 0xFF66AA22);
    }

    private static int cardColor(TransitModels.Departure d) {
        Integer exact = LINE_COLORS.get(d.lineName);
        if (exact != null) return exact;
        if (d.lineName.startsWith("M") && ("tram".equals(d.product) || "bus".equals(d.product))) {
            return 0xFFFF7A00;
        }
        switch (d.product) {
            case "regional": return 0xFFD80D1B;
            case "suburban": return 0xFF008D4F;
            case "subway":   return 0xFF1D4E89;
            case "tram":     return 0xFFE65100;
            case "bus":
            default:         return 0xFFB0008C;
        }
    }

    public static String computeCubeSignature(TransitModels.Snapshot snap, int maxRows) {
        long nowMs = System.currentTimeMillis();
        String clock = HH_MM.format(ZonedDateTime.now(BERLIN_TZ));
        StringBuilder sb = new StringBuilder();
        sb.append(clock).append("|").append(snap.live ? 1 : 0).append("|");
        if (snap.weather != null && snap.weather.valid) {
            sb.append(snap.weather.tempC).append(":").append(snap.weather.weatherCode);
        }
        int n = Math.min(maxRows, snap.departures.size());
        for (int i = 0; i < n; i++) {
            TransitModels.Departure d = snap.departures.get(i);
            int mins = Math.max(0, (int) ((d.epochMillis - nowMs) / 60_000L));
            sb.append("|").append(d.lineName).append(":").append(shortStation(d.stopName))
              .append(":").append(d.direction).append(":").append(mins);
        }
        return sb.toString();
    }

    public static Bitmap render(TransitModels.Snapshot snap, int width, int height,
                                int maxRows, boolean showHeader, boolean showStation,
                                boolean isCube) {
        Bitmap bmp = Bitmap.createBitmap(width, height,
                isCube ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565);
        Canvas c = new Canvas(bmp);
        c.drawColor(0xFF111115);

        float s = Math.min(width, height) / 360f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        int headerH = showHeader ? Math.round(height * (isCube ? 0.19f : (maxRows >= 6 ? 0.155f : 0.18f))) : 0;

        if (showHeader) {
            p.setShader(new LinearGradient(0, 0, width, headerH,
                    0xFFB800B8, 0xFFD900D0, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, width, headerH, p);
            p.setShader(null);

            float padX = 12 * s;
            float dartCy = headerH * 0.41f;
            float dartSz = 9.5f * s;
            Path dart = new Path();
            dart.moveTo(padX, dartCy);
            dart.lineTo(padX + dartSz * 1.4f, dartCy - dartSz * 0.7f);
            dart.lineTo(padX + dartSz * 0.85f, dartCy + dartSz * 0.85f);
            dart.lineTo(padX + dartSz * 0.6f, dartCy + dartSz * 0.15f);
            dart.close();
            p.setColor(Color.WHITE);
            p.setStyle(Paint.Style.FILL);
            c.drawPath(dart, p);

            String clockStr = HH_MM.format(ZonedDateTime.now(BERLIN_TZ));
            tp.setTextAlign(Paint.Align.RIGHT);
            tp.setColor(Color.WHITE);
            tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            tp.setTextSize(Math.max(17f, headerH * 0.40f));
            float clockW = tp.measureText(clockStr);
            float rightX = width - 12 * s;
            c.drawText(clockStr, rightX, headerH * 0.46f, tp);

            String weatherText = snap.weather != null && snap.weather.valid
                    ? (snap.weather.tempC + "°C " + weatherLabel(snap.weather.weatherCode))
                    : "Berlin";
            tp.setTextSize(Math.max(10f, headerH * 0.22f));
            tp.setColor(0xFFFCE4FF);
            tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            float wTextW = tp.measureText(weatherText);
            c.drawText(weatherText, rightX, headerH * 0.79f, tp);

            if (snap.weather != null && snap.weather.valid) {
                drawMiniWeatherIcon(c, rightX - wTextW - 11 * s, headerH * 0.71f, 5.2f * s,
                        snap.weather.weatherCode, p);
            }

            float rightReserve = Math.max(clockW, wTextW + 20 * s);
            float maxNameW = Math.max(70f, width - padX - dartSz * 2f - rightReserve - 16 * s);

            tp.setTextAlign(Paint.Align.LEFT);
            tp.setColor(Color.WHITE);
            tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            tp.setTextSize(Math.max(13f, headerH * 0.30f));
            String title = TextUtils.ellipsize(snap.headerLabel, tp, maxNameW,
                    TextUtils.TruncateAt.END).toString();
            float nameX = padX + dartSz * 1.85f;
            c.drawText(title, nameX, headerH * 0.46f, tp);

            float dotR = 3.2f * s;
            p.setColor(snap.live ? 0xFF22E568 : 0xFFFFB300);
            c.drawCircle(nameX + dotR, headerH * 0.73f, dotR, p);

            tp.setTextSize(Math.max(9.5f, headerH * 0.20f));
            tp.setColor(0xFFFCE4FF);
            tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            String updTime = HH_MM.format(Instant.ofEpochMilli(snap.fetchedAtMillis).atZone(BERLIN_TZ));
            String stLabel = (!isCube && snap.stationCount > 1) ? (" · " + snap.stationCount + " st") : "";
            String statusTxt = (snap.live ? "LIVE " : "CACHED ") + updTime + stLabel;
            c.drawText(statusTxt, nameX + dotR * 3f, headerH * 0.79f, tp);

            p.setColor(0x44FFFFFF);
            c.drawRect(0, headerH - Math.max(1f, s), width, headerH, p);
        }

        int bodyTop = headerH;
        int bodyH = height - bodyTop;
        int count = Math.min(maxRows, snap.departures.size());

        if (count == 0) {
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setColor(0xFFE0E0EA);
            tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            tp.setTextSize(16 * s);
            c.drawText("No live departures", width / 2f, bodyTop + bodyH * 0.44f, tp);
            tp.setTextSize(11 * s);
            tp.setColor(0xFFA0A0B0);
            tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            String msg = TextUtils.ellipsize(snap.statusMessage, tp, width - 24 * s,
                    TextUtils.TruncateAt.END).toString();
            c.drawText(msg, width / 2f, bodyTop + bodyH * 0.56f, tp);
            return bmp;
        }

        long nowMs = System.currentTimeMillis();
        float rowH = (float) bodyH / (float) count;
        boolean compact = rowH < 64 * s;
        boolean showFooterLine = showStation && !compact && snap.stationCount > 1;

        for (int i = 0; i < count; i++) {
            TransitModels.Departure d = snap.departures.get(i);
            float top = bodyTop + i * rowH;
            float bot = top + rowH;
            int bg = cardColor(d);

            p.setColor(bg);
            p.setStyle(Paint.Style.FILL);
            c.drawRect(0, top, width, bot, p);

            if ("subway".equals(d.product)) {
                c.save();
                c.clipRect(0, top, width, bot);
                tp.setTextAlign(Paint.Align.LEFT);
                tp.setColor(0x18000000);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(rowH * 0.92f);
                c.drawText(d.lineName, 4 * s, top + rowH * 0.80f, tp);
                c.restore();
            }

            if (i > 0) {
                p.setColor(0x38000000);
                c.drawRect(0, top, width, top + Math.max(1f, s), p);
            }

            float padX = 10 * s;
            float badgeTop = top + rowH * (compact ? 0.11f : 0.10f);
            float badgeH = Math.min(rowH * (compact ? 0.42f : 0.34f), compact ? 26 * s : 30 * s);
            float badgeMidY = badgeTop + badgeH / 2f;

            if ("regional".equals(d.product)) {
                float r = badgeH * 0.62f;
                float cx = padX + r;
                Path diamond = new Path();
                diamond.moveTo(cx, badgeMidY - r);
                diamond.lineTo(cx + r, badgeMidY);
                diamond.lineTo(cx, badgeMidY + r);
                diamond.lineTo(cx - r, badgeMidY);
                diamond.close();
                p.setColor(Color.WHITE);
                c.drawPath(diamond, p);

                tp.setTextAlign(Paint.Align.CENTER);
                tp.setColor(bg);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(Math.max(7f, badgeH * 0.27f));
                c.drawText("Bahn", cx, badgeMidY + tp.getTextSize() * 0.36f, tp);

                tp.setTextAlign(Paint.Align.LEFT);
                tp.setColor(Color.WHITE);
                tp.setTextSize(Math.max(13f, badgeH * 0.92f));
                c.drawText(d.lineName, cx + r + 7 * s, badgeMidY + tp.getTextSize() * 0.35f, tp);

            } else if (d.lineName.startsWith("M")
                    && ("tram".equals(d.product) || "bus".equals(d.product))) {
                float r = badgeH * 0.52f;
                float cx = padX + r;
                p.setColor(Color.WHITE);
                c.drawCircle(cx, badgeMidY, r, p);

                tp.setTextAlign(Paint.Align.CENTER);
                tp.setColor(bg);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
                tp.setTextSize(Math.max(10f, badgeH * 0.68f));
                c.drawText("M", cx, badgeMidY + tp.getTextSize() * 0.36f, tp);

                tp.setTextAlign(Paint.Align.LEFT);
                tp.setColor(Color.WHITE);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(Math.max(13f, badgeH * 0.92f));
                c.drawText(d.lineName.substring(1), cx + r + 6 * s,
                        badgeMidY + tp.getTextSize() * 0.35f, tp);

            } else if ("suburban".equals(d.product)) {
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(Math.max(11.5f, badgeH * 0.72f));
                float tw = tp.measureText(d.lineName);
                float pillW = Math.max(badgeH * 1.85f, tw + 14 * s);
                RectF rect = new RectF(padX, badgeTop, padX + pillW, badgeTop + badgeH);
                p.setColor(Color.WHITE);
                c.drawRoundRect(rect, badgeH / 2f, badgeH / 2f, p);

                tp.setTextAlign(Paint.Align.CENTER);
                tp.setColor(bg);
                c.drawText(d.lineName, rect.centerX(), badgeMidY + tp.getTextSize() * 0.36f, tp);

            } else if ("subway".equals(d.product)) {
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(Math.max(11.5f, badgeH * 0.72f));
                float tw = tp.measureText(d.lineName);
                float boxW = Math.max(badgeH * 1.45f, tw + 12 * s);
                RectF rect = new RectF(padX, badgeTop, padX + boxW, badgeTop + badgeH);
                p.setColor(Color.WHITE);
                c.drawRoundRect(rect, 5 * s, 5 * s, p);

                tp.setTextAlign(Paint.Align.CENTER);
                tp.setColor(bg);
                c.drawText(d.lineName, rect.centerX(), badgeMidY + tp.getTextSize() * 0.36f, tp);

            } else {
                tp.setTextAlign(Paint.Align.LEFT);
                tp.setColor(Color.WHITE);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(Math.max(14f, badgeH * 1.0f));
                c.drawText(d.lineName, padX, badgeMidY + tp.getTextSize() * 0.35f, tp);
            }

            long diffSec = (d.epochMillis - nowMs) / 1000L;
            int mins = Math.max(0, (int) (diffSec / 60L));
            float rightX = width - 10 * s;

            if (d.realtime) {
                drawLiveSignalArcs(c, rightX - 1 * s, top + rowH * (compact ? 0.14f : 0.13f), s, p);
            }

            float minBaseline = top + rowH * (compact ? 0.49f : 0.45f);
            if (mins <= 59) {
                tp.setTextAlign(Paint.Align.RIGHT);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
                tp.setTextSize(Math.max(9f, rowH * (compact ? 0.19f : 0.16f)));
                tp.setColor(0xEEFFFFFF);
                float unitW = tp.measureText("min");
                c.drawText("min", rightX, minBaseline, tp);

                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(Math.max(18f, rowH * (compact ? 0.46f : 0.43f)));
                tp.setColor(Color.WHITE);
                c.drawText(String.valueOf(mins), rightX - unitW - 3 * s, minBaseline, tp);
            } else {
                String hhmm = HH_MM.format(Instant.ofEpochMilli(d.epochMillis).atZone(BERLIN_TZ));
                tp.setTextAlign(Paint.Align.RIGHT);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(Math.max(13f, rowH * 0.28f));
                tp.setColor(Color.WHITE);
                c.drawText(hhmm, rightX, minBaseline, tp);
            }

            StringBuilder subRight = new StringBuilder();
            if (d.delaySec >= 120) {
                subRight.append("+").append(d.delaySec / 60).append("m");
            }
            if (!d.extraEpochs.isEmpty()) {
                if (subRight.length() > 0) subRight.append("  ");
                for (int k = 0; k < d.extraEpochs.size(); k++) {
                    int em = Math.max(0, (int) ((d.extraEpochs.get(k) - nowMs) / 60_000L));
                    if (k > 0) subRight.append(", ");
                    subRight.append(em);
                }
                subRight.append("m");
            }

            float rightSubW = 0f;
            float dirCenterY = top + rowH * (compact ? 0.77f : (showFooterLine ? 0.59f : 0.73f));
            if (subRight.length() > 0) {
                tp.setTextAlign(Paint.Align.RIGHT);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
                tp.setTextSize(Math.max(8.5f, rowH * (compact ? 0.20f : 0.16f)));
                tp.setColor(d.delaySec >= 120 ? 0xFFFFE57F : 0xEEFFFFFF);
                String sr = subRight.toString();
                c.drawText(sr, rightX, dirCenterY + tp.getTextSize() * 0.36f, tp);
                rightSubW = tp.measureText(sr) + 8 * s;
            }

            float arrowR = Math.max(4.5f, Math.min(7.2f * s, rowH * 0.12f));
            float arrowCx = padX + arrowR;
            drawRightArrowCircle(c, arrowCx, dirCenterY, arrowR, bg, p);

            String dirLabel = d.direction;
            if (compact && showStation && snap.stationCount > 1) {
                dirLabel = d.direction + "  ·  " + shortStation(d.stopName);
            }

            tp.setTextAlign(Paint.Align.LEFT);
            tp.setColor(Color.WHITE);
            tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            tp.setTextSize(Math.max(10f, Math.min(15f * s, rowH * (compact ? 0.23f : 0.20f))));
            float maxDirW = Math.max(55f, width - (arrowCx + arrowR + 6 * s) - Math.max(rightSubW, 12 * s) - 6 * s);
            String dirShort = TextUtils.ellipsize(dirLabel, tp, maxDirW,
                    TextUtils.TruncateAt.END).toString();
            c.drawText(dirShort, arrowCx + arrowR + 5 * s, dirCenterY + tp.getTextSize() * 0.36f, tp);

            if (showFooterLine) {
                tp.setTextAlign(Paint.Align.LEFT);
                tp.setColor(0xDDFCEBFF);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
                tp.setTextSize(Math.max(8.5f, Math.min(12f * s, rowH * 0.15f)));
                String stText = shortStation(d.stopName);
                if (d.stopDistanceM > 0) {
                    stText = stText + " · " + d.stopDistanceM + "m";
                }
                String stShort = TextUtils.ellipsize(stText, tp, width - 20 * s,
                        TextUtils.TruncateAt.END).toString();
                c.drawText(stShort, padX, top + rowH * 0.87f, tp);
            }
        }

        return bmp;
    }

    public static byte[] renderCubeJpeg(TransitModels.Snapshot snap) {
        Bitmap bmp = render(snap, 240, 240, 3, true, true, true);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 88, out);
        bmp.recycle();
        return out.toByteArray();
    }

    private static String shortStation(String name) {
        if (name == null) return "";
        return name.replace(" (Berlin)", "")
                .replace("Bahnhof", "Bhf")
                .replace("Straße", "Str.");
    }

    private static void drawRightArrowCircle(Canvas c, float cx, float cy, float r, int fgColor, Paint p) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.WHITE);
        c.drawCircle(cx, cy, r, p);

        p.setColor(fgColor);
        p.setStrokeWidth(Math.max(1.4f, r * 0.26f));
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(cx - r * 0.45f, cy, cx + r * 0.35f, cy, p);
        Path head = new Path();
        head.moveTo(cx + r * 0.08f, cy - r * 0.42f);
        head.lineTo(cx + r * 0.55f, cy);
        head.lineTo(cx + r * 0.08f, cy + r * 0.42f);
        c.drawPath(head, p);
    }

    private static void drawLiveSignalArcs(Canvas c, float x, float y, float s, Paint p) {
        p.setStyle(Paint.Style.STROKE);
        p.setColor(Color.WHITE);
        p.setStrokeWidth(Math.max(1.3f, 1.7f * s));
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawArc(new RectF(x - 6 * s, y, x + 2 * s, y + 8 * s), 270, 90, false, p);
        c.drawArc(new RectF(x - 10 * s, y - 4 * s, x + 6 * s, y + 12 * s), 270, 90, false, p);
        p.setStyle(Paint.Style.FILL);
    }

    private static void drawMiniWeatherIcon(Canvas c, float cx, float cy, float r, int code, Paint p) {
        p.setStyle(Paint.Style.FILL);
        if (code <= 1) {
            p.setColor(0xFFFFD54F);
            c.drawCircle(cx, cy, r, p);
        } else if ((code >= 51 && code <= 67) || (code >= 80 && code <= 99)) {
            p.setColor(0xFF81D4FA);
            c.drawCircle(cx - r * 0.35f, cy, r * 0.65f, p);
            c.drawCircle(cx + r * 0.3f, cy - r * 0.1f, r * 0.68f, p);
        } else {
            p.setColor(0xFFF5F5F5);
            c.drawCircle(cx - r * 0.35f, cy + r * 0.1f, r * 0.6f, p);
            c.drawCircle(cx + r * 0.25f, cy - r * 0.15f, r * 0.72f, p);
        }
    }

    private static String weatherLabel(int code) {
        if (code == 0 || code == 1) return "Clear";
        if (code == 2) return "Cloudy";
        if (code == 3) return "Overcast";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 57) return "Drizzle";
        if (code >= 61 && code <= 67) return "Rain";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Showers";
        if (code >= 95) return "Storm";
        return "Berlin";
    }
}
