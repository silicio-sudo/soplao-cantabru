package com.soplaocantabru.app.map;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import com.soplaocantabru.app.data.Segment;
import com.soplaocantabru.app.data.TrackPoint;

import java.util.ArrayList;
import java.util.List;

public class MapView extends View {

    private static final int MAP_BG = Color.rgb(18, 26, 34);
    private static final int TILE_MISSING = Color.rgb(24, 33, 43);
    private static final int TRACK = Color.rgb(252, 76, 2);
    private static final int ROUTE = Color.rgb(59, 130, 246);
    private static final int GREEN = Color.rgb(34, 197, 94);
    private static final int BLUE = Color.rgb(59, 130, 246);
    private static final int TEXT = Color.rgb(245, 247, 250);

    private final List<TrackPoint> track = new ArrayList<>();
    private final List<double[]> photoMarks = new ArrayList<>();
    private final List<double[]> route = new ArrayList<>();
    private final List<WeatherDot> weatherDots = new ArrayList<>();
    private Segment segment;
    private double centerLat = 40.4168;
    private double centerLon = -3.7038;
    private double zoom = 16;

    private boolean follow = true;
    private boolean online = true;
    private boolean liveMode;
    private boolean fitted;
    private boolean fitPending;
    private int bottomInset;
    private boolean hasLive;
    private boolean crosshair;
    private int crosshairInset;
    private double liveLat;
    private double liveLon;
    private float liveAccuracy;

    private OnMapTapListener tapListener;
    private OnMapChangeListener changeListener;

    private final Paint tilePaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint missingPaint = new Paint();
    private final Paint gridPaint = new Paint();
    private final Paint trackShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint routeShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint routePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint attributionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crossPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint crossLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path trackPath = new Path();
    private final Path routePath = new Path();
    private final Path segmentPath = new Path();
    private final RectF rect = new RectF();

    private GestureDetector gestures;
    private ScaleGestureDetector scaleDetector;
    private final float density;

    public interface OnMapTapListener {
        void onMapTap(double lat, double lon);
    }

    public interface OnMapChangeListener {
        void onMapChanged(double lat, double lon, double zoom);
    }

    public static class WeatherDot {
        public final double lat;
        public final double lon;
        public final int color;
        public final String label;

        public WeatherDot(double lat, double lon, int color, String label) {
            this.lat = lat;
            this.lon = lon;
            this.color = color;
            this.label = label;
        }
    }

    public MapView(Context context) {
        this(context, null);
    }

    public MapView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        setBackgroundColor(MAP_BG);

        missingPaint.setColor(TILE_MISSING);
        gridPaint.setColor(Color.argb(28, 255, 255, 255));
        gridPaint.setStrokeWidth(dp(1));

        trackShadow.setColor(Color.argb(110, 0, 0, 0));
        trackShadow.setStyle(Paint.Style.STROKE);
        trackShadow.setStrokeWidth(dp(9));
        trackShadow.setStrokeCap(Paint.Cap.ROUND);
        trackShadow.setStrokeJoin(Paint.Join.ROUND);

        trackPaint.setColor(TRACK);
        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(dp(4.5f));
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setStrokeJoin(Paint.Join.ROUND);

        routeShadow.setColor(Color.argb(160, 5, 10, 18));
        routeShadow.setStyle(Paint.Style.STROKE);
        routeShadow.setStrokeWidth(dp(12));
        routeShadow.setStrokeCap(Paint.Cap.ROUND);
        routeShadow.setStrokeJoin(Paint.Join.ROUND);

        routePaint.setColor(ROUTE);
        routePaint.setStyle(Paint.Style.STROKE);
        routePaint.setStrokeWidth(dp(6.5f));
        routePaint.setStrokeCap(Paint.Cap.ROUND);
        routePaint.setStrokeJoin(Paint.Join.ROUND);

        dashPaint.setColor(Color.argb(180, 252, 76, 2));
        dashPaint.setStyle(Paint.Style.STROKE);
        dashPaint.setStrokeWidth(dp(2.5f));
        dashPaint.setPathEffect(new DashPathEffect(new float[]{dp(8), dp(7)}, 0));

        dotPaint.setColor(BLUE);
        dotPaint.setStyle(Paint.Style.FILL);

        ringPaint.setColor(Color.WHITE);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(dp(2.5f));

        accPaint.setColor(Color.argb(40, 59, 130, 246));
        accPaint.setStyle(Paint.Style.FILL);

        labelPaint.setColor(TEXT);
        labelPaint.setTextSize(dp(9));
        labelPaint.setFakeBoldText(true);
        labelPaint.setShadowLayer(dp(3), 0, dp(1), Color.BLACK);

        attributionPaint.setColor(Color.argb(190, 200, 210, 220));
        attributionPaint.setTextSize(dp(8.5f));
        attributionPaint.setShadowLayer(dp(2), 0, 0, Color.BLACK);

        crossPaint.setColor(Color.argb(45, 252, 76, 2));
        crossPaint.setStyle(Paint.Style.FILL);
        crossLine.setColor(Color.argb(230, 252, 76, 2));
        crossLine.setStrokeWidth(dp(2));
        crossLine.setStyle(Paint.Style.STROKE);

        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                follow = false;
                double world = worldSize();
                centerLon -= dx / world * 360.0;
                centerLat = yToLat(latToY(centerLat) + dy / world);
                centerLat = Math.max(-85, Math.min(85, centerLat));
                notifyMapChange();
                invalidate();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                follow = false;
                zoom = Math.min(19, zoom + 1);
                notifyMapChange();
                invalidate();
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (tapListener != null) {
                    double[] ll = latLonAt(e.getX(), e.getY());
                    tapListener.onMapTap(ll[0], ll[1]);
                }
                return true;
            }
        });

        scaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                follow = false;
                double factor = detector.getScaleFactor();
                zoom = Math.max(3, Math.min(19, zoom + Math.log(factor) / Math.log(2)));
                notifyMapChange();
                invalidate();
                return true;
            }
        });
    }

    public void setOnline(boolean online) {
        this.online = online;
        invalidate();
    }

    public void setFollow(boolean follow) {
        this.follow = follow;
        if (follow) {
            if (hasLive) {
                centerLat = liveLat;
                centerLon = liveLon;
            } else if (!track.isEmpty()) {
                TrackPoint p = track.get(track.size() - 1);
                centerLat = p.lat;
                centerLon = p.lon;
            } else if (!route.isEmpty()) {
                double[] p = route.get(0);
                centerLat = p[0];
                centerLon = p[1];
            }
            zoom = Math.max(zoom, 16);
            notifyMapChange();
            invalidate();
        }
    }

    /** Modo grabación: sigue la posición sin reencuadrar toda la ruta. */
    public void setLiveMode(boolean live) {
        this.liveMode = live;
        if (live) {
            zoom = 16;
            follow = true;
        }
    }

    public void setTrack(List<TrackPoint> pts) {
        track.clear();
        if (pts != null) track.addAll(pts);
        if (!fitted && !liveMode && track.size() > 1) {
            fitted = true;
            fitTrack();
        } else if (follow && !track.isEmpty()) {
            TrackPoint p = track.get(track.size() - 1);
            centerLat = p.lat;
            centerLon = p.lon;
        }
        invalidate();
    }

    /** Línea azul de la ruta planificada. */
    /** Chinchetas de las fotos de la ruta. */
    public void setPhotoMarks(java.util.List<double[]> marks) {
        photoMarks.clear();
        if (marks != null) photoMarks.addAll(marks);
        invalidate();
    }

    public void setRoute(List<double[]> pts) {
        route.clear();
        if (pts != null) route.addAll(pts);
        if (route.size() > 1) {
            fitted = true;
            if (getWidth() > 0 && getHeight() > 0) {
                fitRoute();
            } else {
                fitPending = true;
            }
        }
        invalidate();
    }

    public void clearRoute() {
        route.clear();
        weatherDots.clear();
        invalidate();
    }

    public void setWeatherDots(List<WeatherDot> dots) {
        weatherDots.clear();
        if (dots != null) weatherDots.addAll(dots);
        invalidate();
    }

    public void setCrosshair(boolean visible) {
        crosshair = visible;
        invalidate();
    }

    /** Espacio inferior tapado por un panel; la cruz se dibuja por encima. */
    public void setCrosshairInset(int px) {
        crosshairInset = Math.max(0, px);
        invalidate();
    }

    /** Latitud del punto marcado por la cruz del mapa. */
    public double crosshairLat() {
        return latLonAt(getWidth() / 2f, (getHeight() - crosshairInset) / 2f)[0];
    }

    /** Longitud del punto marcado por la cruz del mapa. */
    public double crosshairLon() {
        return latLonAt(getWidth() / 2f, (getHeight() - crosshairInset) / 2f)[1];
    }

    public void setOnMapTapListener(OnMapTapListener listener) {
        tapListener = listener;
    }

    public void setOnMapChangeListener(OnMapChangeListener listener) {
        changeListener = listener;
    }

    public void setCenter(double lat, double lon, double zoomLevel) {
        follow = false;
        fitted = true;
        centerLat = Math.max(-85, Math.min(85, lat));
        centerLon = lon;
        zoom = Math.max(3, Math.min(19, zoomLevel));
        if (crosshairInset > 0) {
            // Coloca el punto bajo la cruz, no bajo el centro de la vista.
            centerLat = yToLat(latToY(centerLat) + (crosshairInset / 2.0) / worldSize());
        }
        notifyMapChange();
        invalidate();
    }

    /**
     * Espacio (en píxeles) que tapa un panel inferior. Se usa solo para que al
     * encuadrar una ruta el recorrido quede en la parte visible del mapa.
     */
    public void setBottomInset(int px) {
        bottomInset = Math.max(0, px);
        invalidate();
    }

    public double zoomLevel() {
        return zoom;
    }

    public void fitTrack() {
        if (track.isEmpty() && segment == null) return;
        double minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
        boolean any = false;
        for (TrackPoint p : track) {
            minLat = Math.min(minLat, p.lat);
            maxLat = Math.max(maxLat, p.lat);
            minLon = Math.min(minLon, p.lon);
            maxLon = Math.max(maxLon, p.lon);
            any = true;
        }
        if (segment != null) {
            minLat = Math.min(minLat, Math.min(segment.startLat, segment.endLat));
            maxLat = Math.max(maxLat, Math.max(segment.startLat, segment.endLat));
            minLon = Math.min(minLon, Math.min(segment.startLon, segment.endLon));
            maxLon = Math.max(maxLon, Math.max(segment.startLon, segment.endLon));
            any = true;
        }
        if (!any) return;
        fitBounds(minLat, maxLat, minLon, maxLon, 46);
    }

    public void fitRoute() {
        if (route.size() < 2) return;
        double minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
        for (double[] p : route) {
            minLat = Math.min(minLat, p[0]);
            maxLat = Math.max(maxLat, p[0]);
            minLon = Math.min(minLon, p[1]);
            maxLon = Math.max(maxLon, p[1]);
        }
        fitBounds(minLat, maxLat, minLon, maxLon, 56);
    }

    private void fitBounds(double minLat, double maxLat, double minLon, double maxLon, float padDp) {
        centerLat = (minLat + maxLat) / 2;
        centerLon = (minLon + maxLon) / 2;

        if (maxLat - minLat < 0.00002 && maxLon - minLon < 0.00002) {
            zoom = 16;
            notifyMapChange();
            invalidate();
            return;
        }

        int w = getWidth();
        int h = getHeight() - bottomInset;
        if (w <= 0 || h <= 0) {
            fitPending = true;
            return;
        }
        double pad = dp(padDp);
        double tx = (maxLon - minLon) / 360.0;
        double ty = Math.abs(latToY(maxLat) - latToY(minLat));
        double zx = Math.log(Math.max(1, (w - pad) / (tx * 256.0))) / Math.log(2);
        double zy = Math.log(Math.max(1, (h - pad) / (ty * 256.0))) / Math.log(2);
        zoom = Math.max(3, Math.min(18, Math.min(zx, zy)));
        if (bottomInset > 0) {
            // El centro del mapa queda un poco más abajo para que la ruta se vea
            // por encima del panel inferior.
            centerLat = yToLat(latToY(centerLat) + (bottomInset / 2.0) / worldSize());
        }
        notifyMapChange();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (fitPending && w > 0 && h > 0) {
            fitPending = false;
            if (route.size() > 1) {
                fitRoute();
            } else if (!track.isEmpty() || segment != null) {
                fitTrack();
            }
        }
    }

    public void setSegment(Segment s) {
        setSegment(s, true);
    }

    public void setSegment(Segment s, boolean fit) {
        this.segment = s;
        if (fit) {
            fitted = false;
            fitTrack();
        }
        invalidate();
    }

    public void setLive(double lat, double lon, float accuracy) {
        hasLive = true;
        liveLat = lat;
        liveLon = lon;
        liveAccuracy = accuracy;
        if (follow) {
            centerLat = lat;
            centerLon = lon;
        }
        invalidate();
    }

    public double centerLat() {
        return centerLat;
    }

    public double centerLon() {
        return centerLon;
    }

    public void zoomIn() {
        follow = false;
        zoom = Math.min(19, zoom + 1);
        notifyMapChange();
        invalidate();
    }

    public void zoomOut() {
        follow = false;
        zoom = Math.max(3, zoom - 1);
        notifyMapChange();
        invalidate();
    }

    public double[] latLonAt(float x, float y) {
        double lon = centerLon + (x - getWidth() / 2.0) / worldSize() * 360.0;
        double worldY = latToY(centerLat) + (y - getHeight() / 2.0) / worldSize();
        return new double[]{yToLat(worldY), lon};
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        }
        scaleDetector.onTouchEvent(event);
        gestures.onTouchEvent(event);
        return true;
    }

    private void notifyMapChange() {
        if (changeListener != null) {
            final double lat = centerLat;
            final double lon = centerLon;
            final double z = zoom;
            post(() -> changeListener.onMapChanged(lat, lon, z));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;

        int z = (int) Math.floor(zoom);
        z = Math.max(3, Math.min(19, z));
        int n = 1 << z;
        double world = worldSize();
        double tilePx = world / n;

        double leftWorld = centerLonToX() - (w / 2.0) / world;
        double rightWorld = centerLonToX() + (w / 2.0) / world;
        double topWorld = latToY(centerLat) - (h / 2.0) / world;
        double bottomWorld = latToY(centerLat) + (h / 2.0) / world;

        int x0 = (int) Math.floor(leftWorld * n);
        int x1 = (int) Math.floor(rightWorld * n);
        int y0 = Math.max(0, (int) Math.floor(topWorld * n));
        int y1 = Math.min(n - 1, (int) Math.floor(bottomWorld * n));

        boolean missing = false;
        for (int tx = x0; tx <= x1; tx++) {
            int wrapped = ((tx % n) + n) % n;
            double screenX = (tx / (double) n - centerLonToX()) * world + w / 2.0;
            for (int ty = y0; ty <= y1; ty++) {
                double screenY = (ty / (double) n - latToY(centerLat)) * world + h / 2.0;
                rect.set((float) screenX, (float) screenY,
                        (float) (screenX + tilePx) + 1, (float) (screenY + tilePx) + 1);
                Bitmap b = TileCache.get(getContext(), z, wrapped, ty, online);
                if (b != null) {
                    canvas.drawBitmap(b, null, rect, tilePaint);
                } else {
                    missing = true;
                    canvas.drawRect(rect, missingPaint);
                }
            }
        }

        // Retícula tenue cuando faltan teselas.
        if (missing) {
            for (int tx = x0; tx <= x1 + 1; tx++) {
                float sx = (float) ((tx / (double) n - centerLonToX()) * world + w / 2.0);
                canvas.drawLine(sx, 0, sx, h, gridPaint);
            }
            for (int ty = y0; ty <= y1 + 1; ty++) {
                float sy = (float) ((ty / (double) n - latToY(centerLat)) * world + h / 2.0);
                canvas.drawLine(0, sy, w, sy, gridPaint);
            }
        }

        // Ruta planificada.
        if (route.size() > 1) {
            buildRoutePath();
            canvas.drawPath(routePath, routeShadow);
            canvas.drawPath(routePath, routePaint);
            double[] first = route.get(0);
            double[] last = route.get(route.size() - 1);
            drawMarker(canvas, first[0], first[1], GREEN, "INICIO");
            drawMarker(canvas, last[0], last[1], TRACK, "DESTINO");
        }

        // Segmento (línea discontinua entre inicio y fin).
        if (segment != null) {
            segmentPath.reset();
            segmentPath.moveTo(sx(segment.startLon), sy(segment.startLat));
            segmentPath.lineTo(sx(segment.endLon), sy(segment.endLat));
            canvas.drawPath(segmentPath, dashPaint);
            drawMarker(canvas, segment.startLat, segment.startLon, GREEN, "INICIO");
            drawMarker(canvas, segment.endLat, segment.endLon, TRACK, "FIN");
        }

        // Ruta grabada.
        if (track.size() > 1) {
            buildTrackPath();
            canvas.drawPath(trackPath, trackShadow);
            canvas.drawPath(trackPath, trackPaint);
            TrackPoint first = track.get(0);
            drawMarker(canvas, first.lat, first.lon, GREEN, null);
            TrackPoint last = track.get(track.size() - 1);
            if (!hasLive || com.soplaocantabru.app.util.Geo.distance(last.lat, last.lon, liveLat, liveLon) > 12) {
                drawMarker(canvas, last.lat, last.lon, TRACK, null);
            }
        }

        // Chinchetas de fotos.
        for (double[] m : photoMarks) {
            float px = sx(m[1]);
            float py = sy(m[0]);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.WHITE);
            canvas.drawCircle(px, py, dp(7), p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            p.setColor(TRACK);
            canvas.drawCircle(px, py, dp(7), p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.rgb(40, 48, 58));
            canvas.drawCircle(px, py, dp(2.5f), p);
        }

        // Puntos de previsión meteorológica y de control.
        for (WeatherDot dot : weatherDots) {
            float px = sx(dot.lon);
            float py = sy(dot.lat);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(dot.color);
            canvas.drawCircle(px, py, dp(4), p);
            p.setColor(Color.WHITE);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1.3f));
            canvas.drawCircle(px, py, dp(4), p);
            if (dot.label != null && !dot.label.isEmpty()) {
                canvas.drawText(dot.label, px + dp(9), py + dp(3), labelPaint);
            }
        }

        // Posición actual.
        if (hasLive) {
            float px = sx(liveLon);
            float py = sy(liveLat);
            double metersPerPixel = 156543.03392 * Math.cos(Math.toRadians(liveLat)) / Math.pow(2, zoom);
            float accPx = (float) (liveAccuracy / Math.max(0.01, metersPerPixel));
            if (liveAccuracy > 0 && accPx < w * 2f) {
                canvas.drawCircle(px, py, accPx, accPaint);
            }
            canvas.drawCircle(px, py, dp(8), dotPaint);
            canvas.drawCircle(px, py, dp(8), ringPaint);
        }

        // Cruz para elegir la zona del mapa offline.
        if (crosshair) {
            float cx = w / 2f;
            float cy = (h - crosshairInset) / 2f;
            canvas.drawCircle(cx, cy, dp(17), crossPaint);
            canvas.drawLine(cx - dp(34), cy, cx - dp(7), cy, crossLine);
            canvas.drawLine(cx + dp(7), cy, cx + dp(34), cy, crossLine);
            canvas.drawLine(cx, cy - dp(34), cx, cy - dp(7), crossLine);
            canvas.drawLine(cx, cy + dp(7), cx, cy + dp(34), crossLine);
            canvas.drawCircle(cx, cy, dp(3), crossLine);
        }

        canvas.drawText("© OpenStreetMap", w - dp(76), h - dp(7), attributionPaint);

        if (missing && online) {
            postInvalidateDelayed(900);
        }
    }

    private void buildTrackPath() {
        trackPath.reset();
        int size = track.size();
        int step = Math.max(1, size / 3000);
        boolean started = false;
        for (int i = 0; i < size; i += step) {
            TrackPoint p = track.get(i);
            float x = sx(p.lon);
            float y = sy(p.lat);
            if (!started) {
                trackPath.moveTo(x, y);
                started = true;
            } else {
                trackPath.lineTo(x, y);
            }
        }
        TrackPoint last = track.get(size - 1);
        trackPath.lineTo(sx(last.lon), sy(last.lat));
    }

    private void buildRoutePath() {
        routePath.reset();
        int size = route.size();
        int step = Math.max(1, size / 4000);
        boolean started = false;
        for (int i = 0; i < size; i += step) {
            double[] p = route.get(i);
            float x = sx(p[1]);
            float y = sy(p[0]);
            if (!started) {
                routePath.moveTo(x, y);
                started = true;
            } else {
                routePath.lineTo(x, y);
            }
        }
        double[] last = route.get(size - 1);
        routePath.lineTo(sx(last[1]), sy(last[0]));
    }

    private void drawMarker(Canvas canvas, double lat, double lon, int color, String label) {
        float x = sx(lon);
        float y = sy(lat);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.argb(60, Color.red(color), Color.green(color), Color.blue(color)));
        canvas.drawCircle(x, y, dp(12), p);
        p.setColor(color);
        canvas.drawCircle(x, y, dp(6.5f), p);
        p.setColor(Color.WHITE);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(2));
        canvas.drawCircle(x, y, dp(6.5f), p);
        if (label != null) {
            canvas.drawText(label, x + dp(11), y + dp(3), labelPaint);
        }
    }

    private double worldSize() {
        return 256.0 * Math.pow(2, zoom);
    }

    private double centerLonToX() {
        return (centerLon + 180.0) / 360.0;
    }

    private double latToY(double lat) {
        double s = Math.sin(Math.toRadians(Math.max(-85.05112878, Math.min(85.05112878, lat))));
        return 0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI);
    }

    private double yToLat(double y) {
        double n = Math.PI - 2 * Math.PI * y;
        return Math.toDegrees(Math.atan(0.5 * (Math.exp(n) - Math.exp(-n))));
    }

    private float sx(double lon) {
        return (float) (((lon + 180) / 360.0 - centerLonToX()) * worldSize() + getWidth() / 2.0);
    }

    private float sy(double lat) {
        return (float) ((latToY(lat) - latToY(centerLat)) * worldSize() + getHeight() / 2.0);
    }

    private float dp(float value) {
        return value * density;
    }
}
