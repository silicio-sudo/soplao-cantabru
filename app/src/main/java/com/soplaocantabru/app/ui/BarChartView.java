package com.soplaocantabru.app.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import com.soplaocantabru.app.util.Format;

/** Gráfico de barras sencillo para los kilómetros de cada mes. */
public class BarChartView extends View {

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float density;
    private double[] values = new double[0];
    private String[] labels = new String[0];
    private int highlight = -1;

    public BarChartView(Context context) {
        this(context, null);
    }

    public BarChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        barPaint.setColor(Color.rgb(252, 76, 2));
        textPaint.setColor(Color.rgb(147, 160, 176));
        textPaint.setTextSize(dp(8));
        textPaint.setTextAlign(Paint.Align.CENTER);
        gridPaint.setColor(Color.argb(30, 255, 255, 255));
        gridPaint.setStrokeWidth(dp(1));
    }

    public void setData(double[] values, String[] labels, int highlight) {
        this.values = values == null ? new double[0] : values;
        this.labels = labels == null ? new String[0] : labels;
        this.highlight = highlight;
        invalidate();
    }

    public interface OnBarClickListener {
        void onBarClick(int index);
    }

    private OnBarClickListener barListener;

    public void setOnBarClickListener(OnBarClickListener listener) {
        barListener = listener;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            performClick();
            if (barListener != null && values.length > 0 && getWidth() > 0) {
                float left = dp(4);
                float right = getWidth() - dp(4);
                float slot = (right - left) / values.length;
                int index = (int) Math.floor((event.getX() - left) / slot);
                if (index >= 0 && index < values.length) {
                    barListener.onBarClick(index);
                }
            }
        }
        return true;
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0 || values.length == 0) return;

        float left = dp(4);
        float right = w - dp(4);
        float top = dp(8);
        float bottom = h - dp(18);

        double max = 1;
        for (double v : values) max = Math.max(max, v);

        canvas.drawLine(left, bottom, right, bottom, gridPaint);
        canvas.drawLine(left, top + (bottom - top) / 2f, right,
                top + (bottom - top) / 2f, gridPaint);

        float slot = (right - left) / values.length;
        float barWidth = Math.max(dp(4), slot - dp(5));
        for (int i = 0; i < values.length; i++) {
            float cx = left + slot * i + slot / 2f;
            float barHeight = (float) (values[i] / max) * (bottom - top);
            if (values[i] > 0 && barHeight < dp(2)) barHeight = dp(2);
            rect.set(cx - barWidth / 2f, bottom - barHeight,
                    cx + barWidth / 2f, bottom);
            boolean active = i == highlight;
            barPaint.setColor(active
                    ? Color.rgb(252, 76, 2)
                    : Color.argb(110, 252, 76, 2));
            canvas.drawRoundRect(rect, dp(2), dp(2), barPaint);

            if (i < labels.length && labels[i] != null) {
                textPaint.setColor(active ? Color.rgb(252, 76, 2)
                        : Color.rgb(147, 160, 176));
                canvas.drawText(labels[i], cx, h - dp(5), textPaint);
            }
        }

        // Etiqueta del máximo para dar escala.
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(Color.rgb(147, 160, 176));
        String maxLabel = Format.number(max, max >= 100 ? 0 : 1) + " km";
        canvas.drawText(maxLabel, left, top + dp(2), textPaint);
        textPaint.setTextAlign(Paint.Align.CENTER);
    }

    private float dp(float value) {
        return value * density;
    }
}
