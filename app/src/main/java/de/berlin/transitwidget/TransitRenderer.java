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
        // BVG U-Bahn (U5 warm brown matches screenshot)
        LINE_COLORS.put("U1", 0xFF55A822);
        LINE_COLORS.put("U2", 0xFFDA421E);
        LINE_COLORS.put("U3", 0xFF007A5B);
        LINE_COLORS.put("U4", 0xFFC4A600);
        LINE_COLORS.put("U5", 0xFF7E5228);
        LINE_COLORS.put("U6", 0xFF7A57A3);
        LINE_COLORS.put("U7", 0xFF3B82B8);
        LINE_COLORS.put("U8", 0xFF1D4E89);
        LINE_COLORS.put("U9", 0xFFE86F17);
        // S-Bahn Transit-app vivid card colors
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
            return 0xFFFF7A00; // MetroTram / MetroBus bright orange
        }
        switch (d.product) {
            case "regional": return 0xFFD80D1B; // DB red
            case "suburban": return 0xFF008D4F; // S-Bahn green
            case "subway":   return 0xFF1D4E89; // U-Bahn blue
            case "tram":     return 0xFFE65100; // Tram orange
            case "bus":
            default:         return 0xFFB0008C; // Standard bus magenta
        }
    }

    public static Bitmap render(TransitModels.Snapshot snap, int width, int height,
                                int maxRows, boolean showHeader, boolean isCube) {
        // RGB_565 keeps IPC bitmap compact (~2 bytes/pixel) and razor sharp
        Bitmap bmp = Bitmap.createBitmap(width, height,
                isCube ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565);
        Canvas c = new Canvas(bmp);
        c.drawColor(0xFF111115);

        float s = Math.min(width, height) / 360f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        int headerH = showHeader ? Math.round(height * (isCube ? 0.18f : 0.19f)) : 0;

        if (showHeader) {
            p.setShader(new LinearGradient(0, 0, width, headerH,
                    0xFFB800B8, 0xFFD900D0, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, width, headerH, p);
            p.setShader(null);

            // White navigation dart icon on left
            float padX = 12 * s;
            float dartCy = headerH * 0.42f;
            float dartSz = 10 * s;
            Path dart = new Path();
            dart.moveTo(padX, dartCy);
            dart.lineTo(padX + dartSz * 1.4f, dartCy - dartSz * 0.7f);
            dart.lineTo(padX + dartSz * 0.85f, dartCy + dartSz * 0.85f);
            dart.lineTo(padX + dartSz * 0.6f, dartCy + dartSz * 0.15f);
            dart.close();
            p.setColor(Color.WHITE);
            p.setStyle(Paint.Style.FILL);
            c.drawPath(dart, p);

            // Clock + weather on right
            ZonedDateTime nowBerlin = ZonedDateTime.now(BERLIN_TZ);
            String clockStr = HH_MM.format(nowBerlin);

            tp.setTextAlign(Paint.Align.RIGHT);
            tp.setColor(Color.WHITE);
            tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            tp.setTextSize(Math.max(18f, headerH * 0.39f));
            float clockW = tp.measureText(clockStr);
            float rightX = width - 12 * s;
            c.drawText(clockStr, rightX, headerH * 0.46f, tp);

            String weatherText = snap.weather != null && snap.weather.valid
                    ? (snap.weather.tempC + "°C " + weatherLabel(snap.weather.weatherCode))
                    : "Berlin";
            tp.setTextSize(Math.max(11f, headerH * 0.21f));
            tp.setColor(0xFFFCE4FF);
            tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            float wTextW = tp.measureText(weatherText);
            c.drawText(weatherText, rightX, headerH * 0.78f, tp);

            // Small weather dot/sun icon left of weather label
            if (snap.weather != null && snap.weather.valid) {
                drawMiniWeatherIcon(c, rightX - wTextW - 11 * s, headerH * 0.70f, 5.5f * s,
                        snap.weather.weatherCode, p);
            }

            // Stop name + live status dot on left (reserve full clock/weather column width)
            float rightReserve = Math.max(clockW, wTextW + 20 * s);
            float maxNameW = Math.max(70f, width - padX - dartSz * 2f - rightReserve - 18 * s);

            tp.setTextAlign(Paint.Align.LEFT);
            tp.setColor(Color.WHITE);
            tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            tp.setTextSize(Math.max(14f, headerH * 0.31f));
            String stopShort = TextUtils.ellipsize(snap.stopName, tp, maxNameW,
                    TextUtils.TruncateAt.END).toString();
            float nameX = padX + dartSz * 1.85f;
            c.drawText(stopShort, nameX, headerH * 0.46f, tp);

            // Status dot + LIVE / cached time
            float dotR = 3.5f * s;
            p.setColor(snap.live ? 0xFF22E568 : 0xFFFFB300);
            c.drawCircle(nameX + dotR, headerH * 0.72f, dotR, p);

            tp.setTextSize(Math.max(10f, headerH * 0.19f));
            tp.setColor(0xFFFCE4FF);
            tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
            String updTime = HH_MM.format(Instant.ofEpochMilli(snap.updatedAtMillis).atZone(BERLIN_TZ));
            String statusTxt = (snap.live ? "LIVE · " : "OFFLINE · ") + updTime;
            c.drawText(statusTxt, nameX + dotR * 3f, headerH * 0.78f, tp);

            // Subtle bottom accent hairline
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
            tp.setTextSize(17 * s);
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

        for (int i = 0; i < count; i++) {
            TransitModels.Departure d = snap.departures.get(i);
            float top = bodyTop + i * rowH;
            float bot = top + rowH;
            int bg = cardColor(d);

            // Full-bleed color block
            p.setColor(bg);
            p.setStyle(Paint.Style.FILL);
            c.drawRect(0, top, width, bot, p);

            // Subtle top-left watermark for U-Bahn (matching U5 screenshot!)
            if ("subway".equals(d.product)) {
                c.save();
                c.clipRect(0, top, width, bot);
                tp.setTextAlign(Paint.Align.LEFT);
                tp.setColor(0x1C000000);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(rowH * 0.95f);
                c.drawText(d.lineName, 4 * s, top + rowH * 0.78f, tp);
                c.restore();
            }

            // Subtle hairline between cards
            if (i > 0) {
                p.setColor(0x33000000);
                c.drawRect(0, top, width, top + Math.max(1f, s), p);
            }

            float padX = 11 * s;
            float badgeTop = top + rowH * 0.14f;
            float badgeH = Math.min(rowH * 0.36f, 32 * s);
            float badgeMidY = badgeTop + badgeH / 2f;

            // Mode-specific authentic logo badges
            if ("regional".equals(d.product)) {
                // DB white diamond + Bahn + bold line name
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
                tp.setTextSize(Math.max(7.5f, badgeH * 0.27f));
                c.drawText("Bahn", cx, badgeMidY + tp.getTextSize() * 0.36f, tp);

                tp.setTextAlign(Paint.Align.LEFT);
                tp.setColor(Color.WHITE);
                tp.setTextSize(Math.max(15f, badgeH * 0.96f));
                c.drawText(d.lineName, cx + r + 8 * s, badgeMidY + tp.getTextSize() * 0.35f, tp);

            } else if (d.lineName.startsWith("M")
                    && ("tram".equals(d.product) || "bus".equals(d.product))) {
                // Orange MetroBus / MetroTram circular M badge
                float r = badgeH * 0.52f;
                float cx = padX + r;
                p.setColor(Color.WHITE);
                c.drawCircle(cx, badgeMidY, r, p);

                tp.setTextAlign(Paint.Align.CENTER);
                tp.setColor(bg);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
                tp.setTextSize(Math.max(11f, badgeH * 0.68f));
                c.drawText("M", cx, badgeMidY + tp.getTextSize() * 0.36f, tp);

                tp.setTextAlign(Paint.Align.LEFT);
                tp.setColor(Color.WHITE);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(Math.max(15f, badgeH * 0.96f));
                c.drawText(d.lineName.substring(1), cx + r + 6 * s,
                        badgeMidY + tp.getTextSize() * 0.35f, tp);

            } else if ("suburban".equals(d.product)) {
                // S-Bahn white stadium pill
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(Math.max(13f, badgeH * 0.72f));
                float tw = tp.measureText(d.lineName);
                float pillW = Math.max(badgeH * 1.9f, tw + 16 * s);
                RectF rect = new RectF(padX, badgeTop, padX + pillW, badgeTop + badgeH);
                p.setColor(Color.WHITE);
                c.drawRoundRect(rect, badgeH / 2f, badgeH / 2f, p);

                tp.setTextAlign(Paint.Align.CENTER);
                tp.setColor(bg);
                c.drawText(d.lineName, rect.centerX(), badgeMidY + tp.getTextSize() * 0.36f, tp);

            } else if ("subway".equals(d.product)) {
                // U-Bahn crisp white rounded rectangle
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(Math.max(13f, badgeH * 0.72f));
                float tw = tp.measureText(d.lineName);
                float boxW = Math.max(badgeH * 1.5f, tw + 14 * s);
                RectF rect = new RectF(padX, badgeTop, padX + boxW, badgeTop + badgeH);
                p.setColor(Color.WHITE);
                c.drawRoundRect(rect, 5 * s, 5 * s, p);

                tp.setTextAlign(Paint.Align.CENTER);
                tp.setColor(bg);
                c.drawText(d.lineName, rect.centerX(), badgeMidY + tp.getTextSize() * 0.36f, tp);

            } else {
                // Bus / standard Tram bold white line number
                tp.setTextAlign(Paint.Align.LEFT);
                tp.setColor(Color.WHITE);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(Math.max(17f, badgeH * 1.05f));
                c.drawText(d.lineName, padX, badgeMidY + tp.getTextSize() * 0.35f, tp);
            }

            // Right-side live countdown + radio signal arcs
            long diffSec = (d.epochMillis - nowMs) / 1000L;
            int mins = Math.max(0, (int) (diffSec / 60L));
            float rightX = width - 11 * s;

            if (d.realtime) {
                drawLiveSignalArcs(c, rightX - 2 * s, top + rowH * 0.16f, s, p);
            }

            if (mins <= 59) {
                tp.setTextAlign(Paint.Align.RIGHT);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
                tp.setTextSize(Math.max(9.5f, rowH * 0.16f));
                tp.setColor(0xEEFFFFFF);
                float unitW = tp.measureText("min");
                c.drawText("min", rightX, top + rowH * 0.48f, tp);

                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(Math.max(20f, rowH * 0.48f));
                tp.setColor(Color.WHITE);
                String minStr = String.valueOf(mins);
                c.drawText(minStr, rightX - unitW - 3 * s, top + rowH * 0.48f, tp);
            } else {
                String hhmm = HH_MM.format(Instant.ofEpochMilli(d.epochMillis).atZone(BERLIN_TZ));
                tp.setTextAlign(Paint.Align.RIGHT);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                tp.setTextSize(Math.max(15f, rowH * 0.30f));
                tp.setColor(Color.WHITE);
                c.drawText(hhmm, rightX, top + rowH * 0.45f, tp);
            }

            // Extra grouped minutes & delay chip on bottom right
            StringBuilder subRight = new StringBuilder();
            if (d.delaySec >= 120) {
                subRight.append("+").append(d.delaySec / 60).append("m");
            }
            if (!d.extraMinutes.isEmpty()) {
                if (subRight.length() > 0) subRight.append("  ");
                subRight.append("next ");
                for (int k = 0; k < d.extraMinutes.size(); k++) {
                    if (k > 0) subRight.append(", ");
                    subRight.append(d.extraMinutes.get(k));
                }
                subRight.append("m");
            }
            float rightSubW = 0f;
            if (subRight.length() > 0 && rowH >= 48 * s) {
                tp.setTextAlign(Paint.Align.RIGHT);
                tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
                tp.setTextSize(Math.max(9.5f, rowH * 0.16f));
                tp.setColor(d.delaySec >= 120 ? 0xFFFFE57F : 0xDDFFFFFF);
                String sr = subRight.toString();
                c.drawText(sr, rightX, top + rowH * 0.80f, tp);
                rightSubW = tp.measureText(sr) + 10 * s;
            }

            // Direction row with white arrow circle
            float arrowR = Math.max(5.5f, Math.min(8f * s, rowH * 0.11f));
            float arrowCy = top + rowH * 0.74f;
            float arrowCx = padX + arrowR;
            drawRightArrowCircle(c, arrowCx, arrowCy, arrowR, bg, p);

            tp.setTextAlign(Paint.Align.LEFT);
            tp.setColor(Color.WHITE);
            tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            tp.setTextSize(Math.max(11f, Math.min(16f * s, rowH * 0.21f)));
            float maxDirW = Math.max(60f, width - (arrowCx + arrowR + 7 * s) - Math.max(rightSubW, 14 * s) - 6 * s);
            String dirShort = TextUtils.ellipsize(d.direction, tp, maxDirW,
                    TextUtils.TruncateAt.END).toString();
            c.drawText(dirShort, arrowCx + arrowR + 6 * s, arrowCy + tp.getTextSize() * 0.36f, tp);
        }

        return bmp;
    }

    public static byte[] renderCubeJpeg(TransitModels.Snapshot snap) {
        Bitmap bmp = render(snap, 240, 240, 3, true, true);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 88, out);
        bmp.recycle();
        return out.toByteArray();
    }

    private static void drawRightArrowCircle(Canvas c, float cx, float cy, float r, int fgColor, Paint p) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.WHITE);
        c.drawCircle(cx, cy, r, p);

        p.setColor(fgColor);
        p.setStrokeWidth(Math.max(1.5f, r * 0.26f));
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
        p.setStrokeWidth(Math.max(1.4f, 1.8f * s));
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
        } else if (code >= 51 && code <= 67 || (code >= 80 && code <= 99)) {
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
