package com.soplaocantabru.app.map;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import com.soplaocantabru.app.Sport;
import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.util.Geo;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Dibuja un fotograma del "vuelo" sobre la ruta: mapa, trazado, marcador y HUD.
 * Se usa tanto en pantalla (FlyActivity) como para generar el vídeo.
 */
public class FlyRenderer {

    public static final int ORANGE = Color.rgb(252, 76, 2);
    private static final int BG = Color.rgb(13, 17, 22);
    private static final int PANEL = Color.argb(235, 8, 11, 16);
    private static final int MUTED = Color.rgb(143, 161, 184);
    private static final int WHITE = Color.WHITE;

    private final Context ctx;
    private final List<TrackPoint> pts;
    private final Ride ride;
    private final boolean online;
    private final double[] cum;
    private final double total;
    private final long startMs;
    private final String sportLabel;
    private final String dateText;

    private final Paint tilePaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint bgPaint = new Paint();
    private final Paint missingPaint = new Paint();
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint panelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textBold = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path trackPath = new Path();
    private final Path donePath = new Path();
    private final RectF rect = new RectF();
    private final SimpleDateFormat dateFmt =
            new SimpleDateFormat("d 'de' MMMM 'de' yyyy", new Locale("es", "ES"));

    public FlyRenderer(Context context, Ride ride, List<TrackPoint> points, boolean online) {
        this.ctx = context.getApplicationContext();
        this.ride = ride;
        this.pts = new ArrayList<>(points == null ? new ArrayList<TrackPoint>() : points);
        this.online = online;
        this.startMs = ride != null ? ride.startMs : System.currentTimeMillis();
        this.sportLabel = ride != null ? Sport.upper(ride.sport) : "RUTA";
        this.dateText = dateFmt.format(new Date(startMs));

        int n = pts.size();
        cum = new double[Math.max(1, n)];
        double d = 0;
        for (int i = 1; i < n; i++) {
            TrackPoint a = pts.get(i - 1), b = pts.get(i);
            d += Geo.distance(a.lat, a.lon, b.lat, b.lon);
            cum[i] = d;
        }
        total = n > 0 ? cum[n - 1] : 0;

        bgPaint.setColor(BG);
        missingPaint.setColor(Color.rgb(24, 33, 43));

        shadowPaint.setStyle(Paint.Style.STROKE);
        shadowPaint.setColor(Color.argb(115, 0, 0, 0));
        shadowPaint.setStrokeCap(Paint.Cap.ROUND);
        shadowPaint.setStrokeJoin(Paint.Join.ROUND);

        basePaint.setStyle(Paint.Style.STROKE);
        basePaint.setColor(Color.argb(80, 255, 255, 255));
        basePaint.setStrokeCap(Paint.Cap.ROUND);
        basePaint.setStrokeJoin(Paint.Join.ROUND);

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setColor(ORANGE);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setStrokeJoin(Paint.Join.ROUND);

        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setColor(Color.argb(60, 252, 76, 2));
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeJoin(Paint.Join.ROUND);

        panelPaint.setColor(PANEL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(Color.argb(30, 255, 255, 255));

        textPaint.setColor(WHITE);
        textPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        textBold.setColor(WHITE);
        textBold.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
    }

    public double total() {
        return total;
    }

    public boolean isEmpty() {
        return pts.size() < 2 || total <= 0;
    }

    /** Zoom que encuadra la ruta completa en un lienzo w x h. */
    public int zoomFor(int w, int h) {
        double minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
        for (TrackPoint p : pts) {
            minLat = Math.min(minLat, p.lat);
            maxLat = Math.max(maxLat, p.lat);
            minLon = Math.min(minLon, p.lon);
            maxLon = Math.max(maxLon, p.lon);
        }
        double tx = Math.abs(lonX(maxLon) - lonX(minLon));
        double ty = Math.abs(latY(maxLat) - latY(minLat));
        double usableW = w * 0.72;
        double usableH = h * 0.55;
        double zx = Math.log(Math.max(1, usableW / Math.max(1e-9, tx * 256.0))) / Math.log(2);
        double zy = Math.log(Math.max(1, usableH / Math.max(1e-9, ty * 256.0))) / Math.log(2);
        double z = Math.min(zx, zy);
        if (Double.isNaN(z) || Double.isInfinite(z)) z = 15;
        return (int) Math.max(3, Math.min(17, Math.floor(z)));
    }

    /** Muestrea posición, rumbo, velocidad, altitud y tiempo a una distancia dada. */
    public Sample sampleAt(double meters) {
        Sample s = new Sample();
        if (pts.isEmpty()) return s;
        if (meters < 0) meters = 0;
        if (meters > total) meters = total;
        int i = 0;
        if (total > 0) {
            int lo = 0, hi = pts.size() - 1;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (cum[mid] < meters) lo = mid + 1;
                else hi = mid;
            }
            i = Math.max(0, Math.min(pts.size() - 2, lo - (lo > 0 && cum[lo] > meters ? 1 : 0)));
            while (i > 0 && cum[i] > meters) i--;
        }
        int j = Math.min(i + 1, pts.size() - 1);
        TrackPoint a = pts.get(i), b = pts.get(j);
        double seg = cum[j] - cum[i];
        double f = seg > 0.01 ? (meters - cum[i]) / seg : 0;
        f = Math.max(0, Math.min(1, f));
        s.lat = a.lat + (b.lat - a.lat) * f;
        s.lon = a.lon + (b.lon - a.lon) * f;
        s.ele = a.ele + (b.ele - a.ele) * f;
        s.meters = meters;

        double dt = (b.timeMs - a.timeMs) / 1000.0;
        double sp = a.speed;
        if (sp <= 0 && b.speed > 0) sp = b.speed;
        if (sp <= 0 && dt > 0.2 && seg > 1) sp = seg / dt;
        s.speed = Math.max(0, sp);

        long t = a.movingMs > 0 ? a.movingMs : Math.max(0, a.timeMs - startMs);
        if (b.movingMs > 0) t = (long) (a.movingMs + (b.movingMs - a.movingMs) * f);
        s.seconds = t;

        double dLon = (b.lon - a.lon) * Math.cos(Math.toRadians((a.lat + b.lat) / 2));
        double dLat = b.lat - a.lat;
        double brg = Math.toDegrees(Math.atan2(dLon, dLat));
        if (Double.isNaN(brg)) brg = 0;
        s.bearing = brg;
        return s;
    }

    /** Pide las teselas visibles (dispara la descarga) y devuelve cuántas faltan. */
    public int prefetch(int w, int h, double lat, double lon, int zoom) {
        int z = Math.max(3, Math.min(19, zoom));
        int n = 1 << z;
        double world = 256.0 * Math.pow(2, z);
        double tilePx = world / n;
        double xc = lonX(lon), yc = latY(lat);
        int x0 = (int) Math.floor((xc - (w / 2.0) / world) * n);
        int x1 = (int) Math.floor((xc + (w / 2.0) / world) * n);
        int y0 = Math.max(0, (int) Math.floor((yc - (h / 2.0) / world) * n));
        int y1 = Math.min(n - 1, (int) Math.floor((yc + (h / 2.0) / world) * n));
        int missing = 0;
        for (int tx = x0; tx <= x1; tx++) {
            int wrapped = ((tx % n) + n) % n;
            for (int ty = y0; ty <= y1; ty++) {
                if (TileCache.get(ctx, z, wrapped, ty, online) == null) missing++;
            }
        }
        return missing;
    }

    /** Dibuja un fotograma completo. progress = 0..1 para la barra inferior. */
    public void draw(Canvas canvas, int w, int h, double lat, double lon, int zoom,
                     double meters, double progress) {
        canvas.drawRect(0, 0, w, h, bgPaint);
        int z = Math.max(3, Math.min(19, zoom));
        int n = 1 << z;
        double world = 256.0 * Math.pow(2, z);
        double xc = lonX(lon), yc = latY(lat);
        double tilePx = world / n;

        int x0 = (int) Math.floor((xc - (w / 2.0) / world) * n);
        int x1 = (int) Math.floor((xc + (w / 2.0) / world) * n);
        int y0 = Math.max(0, (int) Math.floor((yc - (h / 2.0) / world) * n));
        int y1 = Math.min(n - 1, (int) Math.floor((yc + (h / 2.0) / world) * n));
        for (int tx = x0; tx <= x1; tx++) {
            int wrapped = ((tx % n) + n) % n;
            float screenX = (float) ((tx / (double) n - xc) * world + w / 2.0);
            for (int ty = y0; ty <= y1; ty++) {
                float screenY = (float) ((ty / (double) n - yc) * world + h / 2.0);
                rect.set(screenX, screenY, screenX + (float) tilePx + 1, screenY + (float) tilePx + 1);
                Bitmap b = TileCache.get(ctx, z, wrapped, ty, online);
                if (b != null) canvas.drawBitmap(b, null, rect, tilePaint);
                else canvas.drawRect(rect, missingPaint);
            }
        }

        float u = Math.min(w, h) / 1080f;
        drawTrack(canvas, w, h, lat, lon, zoom, meters, u);
        drawHud(canvas, w, h, meters, progress, u);
    }

    private void drawTrack(Canvas canvas, int w, int h, double lat, double lon, int zoom,
                           double meters, float u) {
        if (pts.size() < 2) return;
        double world = 256.0 * Math.pow(2, zoom);
        double xc = lonX(lon), yc = latY(lat);
        int size = pts.size();
        int step = Math.max(1, size / 2000);

        trackPath.reset();
        boolean started = false;
        for (int i = 0; i < size; i += step) {
            TrackPoint p = pts.get(i);
            float x = (float) ((lonX(p.lon) - xc) * world + w / 2.0);
            float y = (float) ((latY(p.lat) - yc) * world + h / 2.0);
            if (!started) {
                trackPath.moveTo(x, y);
                started = true;
            } else {
                trackPath.lineTo(x, y);
            }
        }
        TrackPoint end = pts.get(size - 1);
        trackPath.lineTo((float) ((lonX(end.lon) - xc) * world + w / 2.0),
                (float) ((latY(end.lat) - yc) * world + h / 2.0));

        shadowPaint.setStrokeWidth(9 * u);
        basePaint.setStrokeWidth(5 * u);
        canvas.drawPath(trackPath, shadowPaint);
        canvas.drawPath(trackPath, basePaint);

        // Tramo recorrido en naranja.
        Sample s = sampleAt(meters);
        donePath.reset();
        boolean began = false;
        for (int i = 0; i < size; i += step) {
            TrackPoint p = pts.get(i);
            if (cum[i] > meters) break;
            float x = (float) ((lonX(p.lon) - xc) * world + w / 2.0);
            float y = (float) ((latY(p.lat) - yc) * world + h / 2.0);
            if (!began) {
                donePath.moveTo(x, y);
                began = true;
            } else {
                donePath.lineTo(x, y);
            }
        }
        float mx = (float) ((lonX(s.lon) - xc) * world + w / 2.0);
        float my = (float) ((latY(s.lat) - yc) * world + h / 2.0);
        if (!began) {
            donePath.moveTo(mx, my);
            began = true;
        }
        donePath.lineTo(mx, my);

        glowPaint.setStrokeWidth(18 * u);
        trackPaint.setStrokeWidth(7 * u);
        canvas.drawPath(donePath, glowPaint);
        canvas.drawPath(donePath, trackPaint);

        // Inicio y fin.
        TrackPoint first = pts.get(0);
        pin(canvas, (float) ((lonX(first.lon) - xc) * world + w / 2.0),
                (float) ((latY(first.lat) - yc) * world + h / 2.0), Color.rgb(34, 197, 94), u);
        pin(canvas, (float) ((lonX(end.lon) - xc) * world + w / 2.0),
                (float) ((latY(end.lat) - yc) * world + h / 2.0), Color.rgb(255, 91, 91), u);

        // Marcador con rumbo.
        float r = 21 * u;
        if (s.bearing != 0) {
            canvas.save();
            canvas.translate(mx, my);
            canvas.rotate((float) s.bearing);
            Path arrow = new Path();
            arrow.moveTo(0, -(r + 17 * u));
            arrow.lineTo(-9 * u, -(r + 3 * u));
            arrow.lineTo(9 * u, -(r + 3 * u));
            arrow.close();
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(WHITE);
            p.setShadowLayer(7 * u, 0, 1 * u, Color.argb(140, 0, 0, 0));
            canvas.drawPath(arrow, p);
            canvas.restore();
        }
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setColor(ORANGE);
        dot.setShadowLayer(10 * u, 0, 2 * u, Color.argb(120, 0, 0, 0));
        canvas.drawCircle(mx, my, r, dot);
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(4 * u);
        ring.setColor(WHITE);
        canvas.drawCircle(mx, my, r, ring);
    }

    private void pin(Canvas canvas, float x, float y, int color, float u) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        canvas.drawCircle(x, y, 9 * u, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3.5f * u);
        p.setColor(WHITE);
        canvas.drawCircle(x, y, 9 * u, p);
    }

    private void drawHud(Canvas canvas, int w, int h, double meters,
                         double progress, float u) {
        float m = 46 * u;
        Sample s = sampleAt(meters);

        // Marca.
        textBold.setTextSize(27 * u);
        textBold.setTextAlign(Paint.Align.RIGHT);
        textBold.setColor(Color.argb(230, 255, 255, 255));
        setShadow(6 * u, 2 * u);
        canvas.drawText("Soplao Cántabru", w - m, m + 26 * u, textBold);
        clearShadow();
        textBold.setTextAlign(Paint.Align.LEFT);

        // Pastilla del deporte.
        float pillH = 44 * u;
        textBold.setTextSize(22 * u);
        textBold.setColor(WHITE);
        float labelW = textBold.measureText(sportLabel);
        float pillW = pillH / 2 + 13 * u + 10 * u + labelW + 17 * u;
        roundRect(canvas, m, m, m + pillW, m + pillH, pillH / 2, Color.argb(220, 8, 11, 16));
        strokePaint.setStrokeWidth(1.5f * u);
        roundRectStroke(canvas, m, m, m + pillW, m + pillH, pillH / 2);
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        dot.setColor(ORANGE);
        canvas.drawCircle(m + pillH / 2, m + pillH / 2, 13 * u, dot);
        canvas.drawText(sportLabel, m + pillH / 2 + 13 * u + 10 * u,
                m + pillH / 2 + 8 * u, textBold);

        // Título.
        float ty = m + pillH + 48 * u;
        textBold.setTextSize(54 * u);
        textBold.setColor(WHITE);
        float maxW = Math.min(w - 2 * m, w * 0.68f);
        String name = ride != null && ride.name != null && !ride.name.isEmpty()
                ? ride.name : "Ruta";
        List<String> lines = wrap(name, maxW, 2);
        setShadow(10 * u, 3 * u);
        for (int i = 0; i < lines.size(); i++) {
            canvas.drawText(lines.get(i), m, ty + i * 62 * u, textBold);
        }
        clearShadow();
        ty += (lines.size() - 1) * 62 * u;

        // Fecha.
        ty += 34 * u;
        textPaint.setTextSize(25 * u);
        textPaint.setColor(Color.argb(220, 255, 255, 255));
        setShadow(8 * u, 2 * u);
        canvas.drawText(dateText, m, ty, textPaint);
        clearShadow();

        // Chips fijos.
        ty += 28 * u;
        float chH = 44 * u;
        float chx = m;
        textBold.setTextSize(24 * u);
        List<String> chips = new ArrayList<>();
        chips.add(num(meters / 1000.0, 2) + " km");
        if (ride != null && ride.durationS > 0) chips.add(duration(ride.durationS));
        if (ride != null) chips.add("+" + Math.round(ride.elevGain) + " m");
        for (String txt : chips) {
            float cw = textBold.measureText(txt) + 30 * u;
            roundRect(canvas, chx, ty, chx + cw, ty + chH, 12 * u, Color.argb(205, 8, 11, 16));
            roundRectStroke(canvas, chx, ty, chx + cw, ty + chH, 12 * u);
            textBold.setColor(Color.rgb(231, 238, 247));
            canvas.drawText(txt, chx + 15 * u, ty + 30 * u, textBold);
            chx += cw + 10 * u;
        }

        // Panel inferior.
        float panelW = w - 2 * m;
        float panelH = 214 * u;
        float panelY = h - m - panelH;
        textPaint.setTextSize(20 * u);
        textPaint.setColor(Color.argb(150, 255, 255, 255));
        textPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText("© OpenStreetMap", w - m, panelY - 14 * u, textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);

        roundRect(canvas, m, panelY, m + panelW, panelY + panelH, 20 * u, PANEL);
        roundRectStroke(canvas, m, panelY, m + panelW, panelY + panelH, 20 * u);

        String[][] stats = new String[][]{
                {"VELOCIDAD", s.speed > 0 ? num(s.speed * 3.6, 1) : "—", "km/h"},
                {"DISTANCIA", num(meters / 1000.0, 2), "km"},
                {"TIEMPO", s.seconds > 0 ? duration(s.seconds) : "—", ""},
                {"ALTITUD", s.ele != 0 ? String.valueOf(Math.round(s.ele)) : "—", "m"}
        };
        float padX = 28 * u;
        float colW = (panelW - padX * 2) / 4f;
        for (int i = 0; i < stats.length; i++) {
            float x = m + padX + colW * i;
            if (i > 0) {
                Paint div = new Paint(Paint.ANTI_ALIAS_FLAG);
                div.setStrokeWidth(1.5f * u);
                div.setColor(Color.argb(22, 255, 255, 255));
                canvas.drawLine(x - 10 * u, panelY + 32 * u, x - 10 * u,
                        panelY + panelH - 64 * u, div);
            }
            textBold.setTextSize(20 * u);
            textBold.setColor(MUTED);
            canvas.drawText(stats[i][0], x, panelY + 50 * u, textBold);

            textBold.setTextSize(44 * u);
            textBold.setColor(WHITE);
            float vw = textBold.measureText(stats[i][1]);
            canvas.drawText(stats[i][1], x, panelY + 108 * u, textBold);
            if (stats[i][2] != null && !stats[i][2].isEmpty()) {
                textBold.setTextSize(21 * u);
                textBold.setColor(MUTED);
                canvas.drawText(stats[i][2], x + vw + 8 * u, panelY + 108 * u, textBold);
            }
        }

        // Barra de progreso.
        float barX = m + padX;
        float barY = panelY + panelH - 42 * u;
        float barW = panelW - padX * 2;
        roundRect(canvas, barX, barY, barX + barW, barY + 10 * u, 5 * u,
                Color.argb(36, 255, 255, 255));
        float pw = (float) (barW * Math.max(0, Math.min(1, progress)));
        if (pw > 2 * u) roundRect(canvas, barX, barY, barX + pw, barY + 10 * u, 5 * u, ORANGE);
    }

    private void roundRect(Canvas c, float x0, float y0, float x1, float y1, float r, int color) {
        rect.set(x0, y0, x1, y1);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        c.drawRoundRect(rect, r, r, p);
    }

    private void roundRectStroke(Canvas c, float x0, float y0, float x1, float y1, float r) {
        rect.set(x0, y0, x1, y1);
        c.drawRoundRect(rect, r, r, strokePaint);
    }

    private void setShadow(float blur, float dy) {
        textBold.setShadowLayer(blur, 0, dy, Color.argb(150, 0, 0, 0));
        textPaint.setShadowLayer(blur, 0, dy, Color.argb(150, 0, 0, 0));
    }

    private void clearShadow() {
        textBold.clearShadowLayer();
        textPaint.clearShadowLayer();
    }

    private List<String> wrap(String text, float maxW, int maxLines) {
        List<String> lines = new ArrayList<>();
        String[] words = text.split("\\s+");
        String cur = "";
        for (String word : words) {
            if (word.isEmpty()) continue;
            String test = cur.isEmpty() ? word : cur + " " + word;
            if (textBold.measureText(test) <= maxW || cur.isEmpty()) {
                cur = test;
            } else {
                if (lines.size() + 1 >= maxLines) {
                    lines.add(cur + " …");
                    return lines;
                }
                lines.add(cur);
                cur = word;
            }
        }
        if (!cur.isEmpty() && lines.size() < maxLines) lines.add(cur);
        if (lines.isEmpty()) lines.add("");
        return lines;
    }

    private static String num(double v, int decimals) {
        return String.format(new Locale("es", "ES"), "%." + decimals + "f", v);
    }

    private static String duration(long seconds) {
        if (seconds < 0) seconds = 0;
        long hh = seconds / 3600;
        long mm = (seconds % 3600) / 60;
        long ss = seconds % 60;
        if (hh > 0) return String.format(Locale.US, "%d:%02d:%02d", hh, mm, ss);
        return String.format(Locale.US, "%02d:%02d", mm, ss);
    }

    private static double lonX(double lon) {
        return (lon + 180.0) / 360.0;
    }

    private static double latY(double lat) {
        double s = Math.sin(Math.toRadians(Math.max(-85.05112878,
                Math.min(85.05112878, lat))));
        return 0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI);
    }

    /** Datos de un punto concreto del recorrido. */
    public static class Sample {
        public double lat;
        public double lon;
        public double ele;
        public double speed;
        public long seconds;
        public double bearing;
        public double meters;
    }
}
