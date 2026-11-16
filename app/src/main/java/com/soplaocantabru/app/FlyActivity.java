package com.soplaocantabru.app;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.map.FlyRenderer;
import com.soplaocantabru.app.map.FlyView;
import com.soplaocantabru.app.ui.VideoExportDialog;

import java.util.List;

/** Reproduce la ruta en modo "vuelo" con datos en vivo. */
public class FlyActivity extends Activity implements FlyView.Listener {

    private Ride ride;
    private List<TrackPoint> points;
    private FlyView flyView;
    private View controls;
    private TextView playButton;
    private TextView[] speedChips;
    private ProgressBar progress;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideControls = () -> {
        if (controls != null && controls.getVisibility() == View.VISIBLE) {
            controls.animate().alpha(0f).setDuration(250)
                    .withEndAction(() -> controls.setVisibility(View.GONE)).start();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_fly);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);

        long id = getIntent().getLongExtra("activity_id", -1);
        ride = App.get(this).db().ride(id);
        points = ride == null ? null : App.get(this).db().points(id);
        if (ride == null || points == null || points.size() < 2) {
            Toast.makeText(this, "No se encontró la ruta", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        flyView = findViewById(R.id.fly_view);
        controls = findViewById(R.id.fly_controls);
        playButton = findViewById(R.id.fly_play);
        progress = findViewById(R.id.fly_progress);

        FlyRenderer renderer = new FlyRenderer(this, ride, points, App.get(this).onlineMaps());
        if (renderer.isEmpty()) {
            Toast.makeText(this, "Esta ruta no tiene recorrido suficiente", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        flyView.setRenderer(renderer);
        flyView.setDurationMs(watchDuration());
        flyView.setListener(this);

        findViewById(R.id.fly_close).setOnClickListener(v -> finish());
        playButton.setOnClickListener(v -> {
            flyView.toggle();
            updatePlayLabel();
            scheduleHide();
        });

        speedChips = new TextView[]{
                findViewById(R.id.fly_sp05),
                findViewById(R.id.fly_sp1),
                findViewById(R.id.fly_sp2),
                findViewById(R.id.fly_sp4)
        };
        float[] factors = {0.5f, 1f, 2f, 4f};
        for (int i = 0; i < speedChips.length; i++) {
            final float factor = factors[i];
            speedChips[i].setOnClickListener(v -> {
                flyView.setSpeedFactor(factor);
                styleSpeed(factor);
                scheduleHide();
            });
        }
        styleSpeed(1f);

        findViewById(R.id.fly_export).setOnClickListener(v -> {
            flyView.pause();
            updatePlayLabel();
            VideoExportDialog.show(this, ride, points);
        });

        flyView.setOnClickListener(v -> {
            if (controls.getVisibility() == View.VISIBLE) {
                handler.removeCallbacks(hideControls);
                hideControls.run();
            } else {
                showControls();
            }
        });

        handler.postDelayed(() -> {
            if (flyView != null) flyView.play();
            updatePlayLabel();
            scheduleHide();
        }, 600);
    }

    private long watchDuration() {
        double km = (ride != null ? ride.distanceM : 0) / 1000.0;
        long ms = Math.round(km * 3500);
        return Math.max(18000, Math.min(75000, ms));
    }

    private void styleSpeed(float selected) {
        float[] factors = {0.5f, 1f, 2f, 4f};
        for (int i = 0; i < speedChips.length; i++) {
            boolean on = Math.abs(factors[i] - selected) < 0.01f;
            speedChips[i].setBackgroundResource(on ? R.drawable.chip_on : R.drawable.chip_off);
            speedChips[i].setTextColor(getColor(on ? R.color.white : R.color.muted));
        }
    }

    private void updatePlayLabel() {
        if (playButton != null) {
            playButton.setText(flyView != null && flyView.isPlaying() ? "❚❚" : "▶");
        }
    }

    private void showControls() {
        handler.removeCallbacks(hideControls);
        if (controls.getVisibility() != View.VISIBLE) {
            controls.setAlpha(0f);
            controls.setVisibility(View.VISIBLE);
            controls.animate().alpha(1f).setDuration(180).start();
        }
        scheduleHide();
    }

    private void scheduleHide() {
        handler.removeCallbacks(hideControls);
        if (flyView != null && flyView.isPlaying()) {
            handler.postDelayed(hideControls, 4000);
        }
    }

    @Override
    public void onTick(double value, boolean finished) {
        if (progress != null) progress.setProgress((int) Math.round(value * 1000));
        if (finished) {
            updatePlayLabel();
            showControls();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (flyView != null) {
            flyView.pause();
            updatePlayLabel();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }
}
