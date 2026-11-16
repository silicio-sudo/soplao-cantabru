package com.soplaocantabru.app.map;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.View;

/** Vista que reproduce el vuelo sobre la ruta. */
public class FlyView extends View {

    public interface Listener {
        void onTick(double progress, boolean finished);
    }

    private FlyRenderer renderer;
    private int zoom = 15;
    private double total = 0;
    private double meters = 0;
    private long durationMs = 30000;
    private float speedFactor = 1f;
    private boolean playing = false;
    private long lastFrameNs = 0;
    private Listener listener;

    public FlyView(Context context) {
        this(context, null);
    }

    public FlyView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setBackgroundColor(0xFF0B0F14);
    }

    public void setRenderer(FlyRenderer r) {
        renderer = r;
        total = r == null ? 0 : r.total();
        meters = 0;
        if (getWidth() > 0) zoom = r.zoomFor(getWidth(), getHeight());
        invalidate();
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void setDurationMs(long ms) {
        durationMs = Math.max(5000, ms);
    }

    public void setSpeedFactor(float f) {
        speedFactor = Math.max(0.1f, Math.min(8f, f));
    }

    public float speedFactor() {
        return speedFactor;
    }

    public boolean isPlaying() {
        return playing;
    }

    public void play() {
        if (total <= 0) return;
        if (meters >= total) meters = 0;
        playing = true;
        lastFrameNs = 0;
        postOnAnimation(tick);
    }

    public void pause() {
        playing = false;
        lastFrameNs = 0;
        invalidate();
    }

    public void toggle() {
        if (playing) pause(); else play();
    }

    public void seek(double progress) {
        meters = Math.max(0, Math.min(1, progress)) * total;
        invalidate();
        if (listener != null) listener.onTick(total <= 0 ? 0 : meters / total, false);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (renderer == null) return;
            long now = System.nanoTime();
            if (lastFrameNs == 0) lastFrameNs = now;
            double dt = (now - lastFrameNs) / 1_000_000_000.0;
            lastFrameNs = now;
            if (dt > 0.25) dt = 0.25;
            boolean finished = false;
            if (playing) {
                double perSecond = total / Math.max(1.0, durationMs / 1000.0);
                meters += perSecond * dt * speedFactor;
                if (meters >= total) {
                    meters = total;
                    playing = false;
                    finished = true;
                }
            }
            invalidate();
            if (listener != null) listener.onTick(total <= 0 ? 0 : meters / total, finished);
            if (playing) postOnAnimation(this);
        }
    };

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (renderer != null && w > 0 && h > 0) {
            zoom = renderer.zoomFor(w, h);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (renderer == null) return;
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        FlyRenderer.Sample s = renderer.sampleAt(meters);
        double progress = total <= 0 ? 0 : Math.max(0, Math.min(1, meters / total));
        renderer.draw(canvas, w, h, s.lat, s.lon, zoom, meters, progress);
    }
}
