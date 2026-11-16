package com.soplaocantabru.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.util.Format;
import com.soplaocantabru.app.util.Geo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class ChartView extends View {

    public static final int MODE_AUTO = 0;
    public static final int MODE_HR = 1;
    public static final int MODE_POWER = 2;
    public static final int MODE_CADENCE = 3;
    public static final int MODE_SPEED = 4;
    /** Desnivel de fondo + pulso encima (dos ejes). */
    public static final int MODE_HR_ELEV = 5;
    /** Desnivel de fondo + velocidad encima (dos ejes). */
    public static final int MODE_SPEED_ELEV = 6;

    private final List<TrackPoint> points = new ArrayList<>();
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint elevPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path();
    private final Path area = new Path();
    private final float density;
    private boolean elevationMode;
    private int mode = MODE_AUTO;

    public ChartView(Context context) {
        this(context, null);
    }

    public ChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        linePaint.setColor(Color.rgb(252, 76, 2));
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp(2));
        linePaint.setStrokeJoin(Paint.Join.ROUND);

        elevPaint.setColor(Color.rgb(147, 160, 176));
        elevPaint.setStyle(Paint.Style.STROKE);
        elevPaint.setStrokeWidth(dp(1.4f));
        elevPaint.setStrokeJoin(Paint.Join.ROUND);

        fillPaint.setStyle(Paint.Style.FILL);

        gridPaint.setColor(Color.argb(30, 255, 255, 255));
        gridPaint.setStrokeWidth(dp(1));

        textPaint.setColor(Color.rgb(147, 160, 176));
        textPaint.setTextSize(dp(9));
    }

    public void setPoints(List<TrackPoint> pts) {
        points.clear();
        if (pts != null) points.addAll(pts);
        double minEle = Double.MAX_VALUE;
        double maxEle = -Double.MAX_VALUE;
        boolean hasElevation = false;
        for (TrackPoint p : points) {
            if (p.ele == 0) continue;
            hasElevation = true;
            if (p.ele < minEle) minEle = p.ele;
            if (p.ele > maxEle) maxEle = p.ele;
        }
        // Si el relieve es prácticamente plano, mostramos el perfil de velocidad.
        elevationMode = hasElevation && (maxEle - minEle) >= 5;
        mode = MODE_AUTO;
        invalidate();
    }

    public void setMode(int newMode) {
        mode = newMode;
        invalidate();
    }

    public int mode() {
        return mode;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (points.size() < 2) {
            drawEmpty(canvas, w, h, "Sin datos de perfil");
            return;
        }

        if (mode == MODE_HR_ELEV) {
            drawOverlay(canvas, w, h, ChartView.MODE_HR_ELEV);
            return;
        }
        if (mode == MODE_SPEED_ELEV) {
            drawOverlay(canvas, w, h, ChartView.MODE_SPEED_ELEV);
            return;
        }

        boolean elevation = mode == MODE_AUTO ? elevationMode : false;
        boolean heartRate = mode == MODE_HR;
        boolean power = mode == MODE_POWER;
        boolean cadence = mode == MODE_CADENCE;
        boolean speed = mode == MODE_SPEED || (mode == MODE_AUTO && !elevationMode);

        int lineColor = Color.rgb(252, 76, 2);
        if (heartRate) lineColor = Color.rgb(229, 72, 77);
        else if (power) lineColor = Color.rgb(252, 76, 2);
        else if (cadence) lineColor = Color.rgb(59, 130, 246);

        float left = dp(50);
        float right = w - dp(6);
        float top = dp(8);
        float bottom = h - dp(20);

        float[] values = new float[points.size()];
        boolean hasValues = false;
        for (int i = 0; i < points.size(); i++) {
            TrackPoint p = points.get(i);
            if (elevation) values[i] = (float) p.ele;
            else if (heartRate) values[i] = p.hr;
            else if (power) values[i] = p.power;
            else if (cadence) values[i] = p.cadence;
            else values[i] = (float) p.speed;
            if (values[i] > 0) hasValues = true;
        }

        if (!hasValues) {
            String message = heartRate ? "Sin datos de pulso"
                    : power ? "Sin datos de potencia"
                    : cadence ? "Sin datos de cadencia" : "Sin datos";
            drawEmpty(canvas, w, h, message);
            return;
        }

        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        for (float v : values) {
            if (v < min) min = v;
            if (v > max) max = v;
        }
        if (max - min < 1) {
            min -= 1;
            max += 1;
        }

        double cum = 0;
        double[] dist = new double[points.size()];
        for (int i = 1; i < points.size(); i++) {
            TrackPoint a = points.get(i - 1);
            TrackPoint b = points.get(i);
            cum += Geo.distance(a.lat, a.lon, b.lat, b.lon);
            dist[i] = cum;
        }

        // Rejilla horizontal.
        for (int i = 0; i <= 2; i++) {
            float y = top + (bottom - top) * i / 2f;
            canvas.drawLine(left, y, right, y, gridPaint);
        }

        line.reset();
        area.reset();
        for (int i = 0; i < points.size(); i++) {
            float x = left + (float) (dist[i] / Math.max(1.0, cum)) * (right - left);
            float y = bottom - ((values[i] - min) / (max - min)) * (bottom - top);
            if (i == 0) {
                line.moveTo(x, y);
                area.moveTo(x, bottom);
                area.lineTo(x, y);
            } else {
                line.lineTo(x, y);
                area.lineTo(x, y);
            }
        }
        area.lineTo(right, bottom);
        area.close();

        linePaint.setColor(lineColor);
        fillPaint.setShader(new LinearGradient(0, top, 0, bottom,
                Color.argb(90, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor)),
                Color.argb(4, Color.red(lineColor), Color.green(lineColor), Color.blue(lineColor)),
                Shader.TileMode.CLAMP));
        canvas.drawPath(area, fillPaint);
        canvas.drawPath(line, linePaint);

        String maxLabel;
        String minLabel;
        if (elevation) {
            maxLabel = String.format(Locale.US, "%.0f m", max);
            minLabel = String.format(Locale.US, "%.0f m", min);
        } else if (heartRate) {
            maxLabel = String.format(Locale.US, "%.0f bpm", max);
            minLabel = String.format(Locale.US, "%.0f bpm", min);
        } else if (power) {
            maxLabel = String.format(Locale.US, "%.0f W", max);
            minLabel = String.format(Locale.US, "%.0f W", min);
        } else if (cadence) {
            maxLabel = String.format(Locale.US, "%.0f rpm", max);
            minLabel = String.format(Locale.US, "%.0f rpm", min);
        } else {
            maxLabel = Format.speed(max) + " km/h";
            minLabel = Format.speed(min) + " km/h";
        }

        textPaint.setTextAlign(Paint.Align.RIGHT);
        textPaint.setColor(Color.rgb(147, 160, 176));
        canvas.drawText(maxLabel, left - dp(5), top + dp(3), textPaint);
        canvas.drawText(minLabel, left - dp(5), bottom + dp(3), textPaint);

        drawDistanceAxis(canvas, left, right, h, cum);
    }

    /**
     * Desnivel como área gris y encima el pulso o la velocidad con su propia
     * escala. Así se ve de un vistazo cómo sube el esfuerzo en cada rampa.
     */
    private void drawOverlay(Canvas canvas, int w, int h, int overlayMode) {
        boolean heartRate = overlayMode == MODE_HR_ELEV;
        int secondaryColor = heartRate ? Color.rgb(229, 72, 77) : Color.rgb(252, 76, 2);

        float left = dp(44);
        float right = w - dp(44);
        float top = dp(24);
        float bottom = h - dp(20);

        float[] ele = new float[points.size()];
        float[] sec = new float[points.size()];
        boolean hasEle = false;
        boolean hasSec = false;
        for (int i = 0; i < points.size(); i++) {
            TrackPoint p = points.get(i);
            ele[i] = (float) p.ele;
            sec[i] = heartRate ? p.hr : (float) (p.speed * 3.6);
            if (ele[i] > 0) hasEle = true;
            if (sec[i] > 0) hasSec = true;
        }
        if (!hasEle || !hasSec) {
            drawEmpty(canvas, w, h, !hasEle ? "Sin datos de desnivel"
                    : heartRate ? "Sin datos de pulso" : "Sin datos de velocidad");
            return;
        }

        float eleMin = Float.MAX_VALUE;
        float eleMax = -Float.MAX_VALUE;
        float secMin = Float.MAX_VALUE;
        float secMax = -Float.MAX_VALUE;
        for (int i = 0; i < points.size(); i++) {
            if (ele[i] > 0) {
                eleMin = Math.min(eleMin, ele[i]);
                eleMax = Math.max(eleMax, ele[i]);
            }
            if (sec[i] > 0) {
                secMin = Math.min(secMin, sec[i]);
                secMax = Math.max(secMax, sec[i]);
            }
        }
        if (eleMax - eleMin < 1) {
            eleMin -= 1;
            eleMax += 1;
        }
        if (secMax - secMin < 1) {
            secMin -= 1;
            secMax += 1;
        }

        double cum = 0;
        double[] dist = new double[points.size()];
        for (int i = 1; i < points.size(); i++) {
            TrackPoint a = points.get(i - 1);
            TrackPoint b = points.get(i);
            cum += Geo.distance(a.lat, a.lon, b.lat, b.lon);
            dist[i] = cum;
        }
        double total = Math.max(1.0, cum);

        for (int i = 0; i <= 2; i++) {
            float y = top + (bottom - top) * i / 2f;
            canvas.drawLine(left, y, right, y, gridPaint);
        }

        // Área del desnivel.
        line.reset();
        area.reset();
        for (int i = 0; i < points.size(); i++) {
            float x = left + (float) (dist[i] / total) * (right - left);
            float v = ele[i] > 0 ? ele[i] : eleMin;
            float y = bottom - ((v - eleMin) / (eleMax - eleMin)) * (bottom - top);
            if (i == 0) {
                line.moveTo(x, y);
                area.moveTo(x, bottom);
                area.lineTo(x, y);
            } else {
                line.lineTo(x, y);
                area.lineTo(x, y);
            }
        }
        area.lineTo(right, bottom);
        area.close();

        fillPaint.setShader(new LinearGradient(0, top, 0, bottom,
                Color.argb(70, 147, 160, 176), Color.argb(6, 147, 160, 176),
                Shader.TileMode.CLAMP));
        canvas.drawPath(area, fillPaint);
        canvas.drawPath(line, elevPaint);

        // Línea del pulso o de la velocidad.
        line.reset();
        area.reset();
        boolean started = false;
        for (int i = 0; i < points.size(); i++) {
            if (sec[i] <= 0) continue;
            float x = left + (float) (dist[i] / total) * (right - left);
            float y = bottom - ((sec[i] - secMin) / (secMax - secMin)) * (bottom - top);
            if (!started) {
                line.moveTo(x, y);
                area.moveTo(x, bottom);
                area.lineTo(x, y);
                started = true;
            } else {
                line.lineTo(x, y);
                area.lineTo(x, y);
            }
        }
        area.lineTo(right, bottom);
        area.close();
        fillPaint.setShader(new LinearGradient(0, top, 0, bottom,
                Color.argb(45, Color.red(secondaryColor), Color.green(secondaryColor),
                        Color.blue(secondaryColor)),
                Color.argb(2, Color.red(secondaryColor), Color.green(secondaryColor),
                        Color.blue(secondaryColor)),
                Shader.TileMode.CLAMP));
        canvas.drawPath(area, fillPaint);
        linePaint.setColor(secondaryColor);
        canvas.drawPath(line, linePaint);

        // Etiquetas de los dos ejes.
        textPaint.setTextAlign(Paint.Align.RIGHT);
        textPaint.setColor(Color.rgb(147, 160, 176));
        canvas.drawText(String.format(Locale.US, "%.0f m", eleMax),
                left - dp(5), top + dp(3), textPaint);
        canvas.drawText(String.format(Locale.US, "%.0f m", eleMin),
                left - dp(5), bottom + dp(3), textPaint);

        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(secondaryColor);
        if (heartRate) {
            canvas.drawText(String.format(Locale.US, "%.0f bpm", secMax),
                    right + dp(5), top + dp(3), textPaint);
            canvas.drawText(String.format(Locale.US, "%.0f bpm", secMin),
                    right + dp(5), bottom + dp(3), textPaint);
        } else {
            canvas.drawText(Format.speed(secMax), right + dp(5), top + dp(3), textPaint);
            canvas.drawText(Format.speed(secMin), right + dp(5), bottom + dp(3), textPaint);
        }

        drawLegend(canvas, left, top, heartRate, secondaryColor);
        drawDistanceAxis(canvas, left, right, h, cum);
    }

    private void drawLegend(Canvas canvas, float left, float top, boolean heartRate,
                            int secondaryColor) {
        float y = dp(9);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(Color.rgb(147, 160, 176));
        canvas.drawLine(left, y, left + dp(10), y, elevPaint);
        canvas.drawText("Desnivel", left + dp(14), y + dp(3), textPaint);
        float x = left + dp(14) + textPaint.measureText("Desnivel") + dp(16);

        linePaint.setColor(secondaryColor);
        canvas.drawLine(x, y, x + dp(10), y, linePaint);
        textPaint.setColor(secondaryColor);
        String label = heartRate ? "Pulso" : "Velocidad";
        canvas.drawText(label, x + dp(14), y + dp(3), textPaint);
    }

    private void drawDistanceAxis(Canvas canvas, float left, float right, int h, double cum) {
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(Color.rgb(147, 160, 176));
        canvas.drawText("0", left, h - dp(5), textPaint);
        textPaint.setTextAlign(Paint.Align.RIGHT);
        String totalLabel = cum >= 1000
                ? String.format(Locale.US, "%.1f km", cum / 1000.0)
                : String.format(Locale.US, "%.0f m", cum);
        canvas.drawText(totalLabel, right, h - dp(5), textPaint);
    }

    private void drawEmpty(Canvas canvas, int w, int h, String message) {
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setColor(Color.rgb(147, 160, 176));
        canvas.drawText(message, w / 2f, h / 2f, textPaint);
    }

    private float dp(float value) {
        return value * density;
    }
}
