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

import com.soplaocantabru.app.R;
import com.soplaocantabru.app.data.Checkpoint;
import com.soplaocantabru.app.data.Race;
import com.soplaocantabru.app.nav.RouteTrack;

/** Perfil de altura del track con los puntos del rutómetro marcados. */
public class ProfileView extends View {

    private RouteTrack track;
    private Race race;
    private double[] cpAlong;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cpPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float progress = -1;

    public ProfileView(Context context) {
        super(context);
        init();
    }

    public ProfileView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(getResources().getDisplayMetrics().density * 1.6f);
        line.setColor(getContext().getColor(R.color.accent));
        cpPaint.setStyle(Paint.Style.FILL);
        text.setColor(getContext().getColor(R.color.muted));
        text.setTextSize(getResources().getDisplayMetrics().scaledDensity * 8f);
    }

    public void setData(Race race, RouteTrack track) {
        this.race = race;
        this.track = track;
        if (race != null && track != null) {
            cpAlong = new double[race.checkpoints.size()];
            for (int i = 0; i < cpAlong.length; i++) {
                cpAlong[i] = track.indexForRaceKm(race, race.checkpoints.get(i).km);
                cpAlong[i] = cpAlong[i] >= 0 ? track.dist[(int) cpAlong[i]] : 0;
            }
        }
        invalidate();
    }

    public void setProgress(double meters) {
        progress = (float) meters;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (track == null || track.size < 2 || w < 10 || h < 10) return;

        float pad = getResources().getDisplayMetrics().density * 6;
        double minEle = Double.MAX_VALUE, maxEle = -Double.MAX_VALUE;
        for (int i = 0; i < track.size; i++) {
            if (track.ele[i] <= 0) continue;
            minEle = Math.min(minEle, track.ele[i]);
            maxEle = Math.max(maxEle, track.ele[i]);
        }
        if (maxEle <= minEle) {
            minEle = 0;
            maxEle = 100;
        }
        float span = (float) (maxEle - minEle);
        int samples = Math.min(700, w);
        Path path = new Path();
        Path area = new Path();
        double total = track.totalM;
        for (int i = 0; i < samples; i++) {
            double target = total * i / (double) (samples - 1);
            int idx = track.indexForDist(target);
            float ele = idx >= 0 ? track.ele[idx] : 0;
            float x = pad + (w - 2 * pad) * i / (float) (samples - 1);
            float y = h - pad - (h - 2 * pad) * ((ele - (float) minEle) / span);
            if (i == 0) {
                path.moveTo(x, y);
                area.moveTo(x, h - pad);
                area.lineTo(x, y);
            } else {
                path.lineTo(x, y);
                area.lineTo(x, y);
            }
        }
        area.lineTo(w - pad, h - pad);
        area.close();
        fill.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{Color.argb(110, 227, 6, 19), Color.argb(8, 227, 6, 19)},
                null, Shader.TileMode.CLAMP));
        canvas.drawPath(area, fill);
        canvas.drawPath(path, line);

        if (race != null && cpAlong != null) {
            for (int i = 0; i < cpAlong.length; i++) {
                Checkpoint cp = race.checkpoints.get(i);
                float x = pad + (w - 2 * pad) * (float) (cpAlong[i] / total);
                cpPaint.setColor(cp.isCutoff() ? getContext().getColor(R.color.red)
                        : getContext().getColor(R.color.text));
                canvas.drawCircle(x, h - pad - getResources().getDisplayMetrics().density * 3,
                        getResources().getDisplayMetrics().density * 2.1f, cpPaint);
            }
        }
        if (progress >= 0 && total > 0) {
            float x = pad + (w - 2 * pad) * (float) Math.min(1, progress / total);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.WHITE);
            p.setStrokeWidth(getResources().getDisplayMetrics().density * 2f);
            canvas.drawLine(x, pad, x, h - pad, p);
        }
    }
}
