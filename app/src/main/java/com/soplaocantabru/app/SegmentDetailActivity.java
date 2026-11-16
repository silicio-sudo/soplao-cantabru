package com.soplaocantabru.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.soplaocantabru.app.data.Effort;
import com.soplaocantabru.app.data.Segment;
import com.soplaocantabru.app.map.MapView;
import com.soplaocantabru.app.ui.Ui;
import com.soplaocantabru.app.util.Format;

import java.util.List;

public class SegmentDetailActivity extends Activity {

    private Segment segment;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_segment_detail);

        long id = getIntent().getLongExtra("segment_id", -1);
        segment = App.get(this).db().segment(id);
        if (segment == null) {
            finish();
            return;
        }

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_delete).setOnClickListener(v -> confirmDelete());

        ((TextView) findViewById(R.id.segment_name)).setText(segment.name);
        ((TextView) findViewById(R.id.sport_badge)).setText(Sport.upper(segment.sport));
        ((TextView) findViewById(R.id.segment_sub)).setText(
                Format.distance(segment.distanceM) + " · +" + Format.elevation(segment.elevGain));

        ((TextView) findViewById(R.id.stat_distance)).setText(Format.distance(segment.distanceM));
        ((TextView) findViewById(R.id.stat_elev)).setText("+" + Format.elevation(segment.elevGain));

        List<Effort> efforts = App.get(this).db().efforts(segment.id);
        ((TextView) findViewById(R.id.stat_efforts)).setText(String.valueOf(efforts.size()));
        ((TextView) findViewById(R.id.stat_best)).setText(
                efforts.isEmpty() ? "--:--" : Format.duration(efforts.get(0).elapsedS));

        MapView map = findViewById(R.id.map);
        map.setOnline(App.get(this).onlineMaps());
        map.setSegment(segment);
        map.post(() -> {
            map.setSegment(segment);
            map.fitTrack();
        });

        LinearLayout board = findViewById(R.id.leaderboard_container);
        board.removeAllViews();
        if (efforts.isEmpty()) {
            board.addView(Ui.text(this,
                    "Aún no has pasado por este segmento. Cuando grabes una ruta que pase por el inicio y el final, aparecerá aquí tu tiempo.",
                    11, getColor(R.color.muted), false));
            return;
        }

        for (int i = 0; i < efforts.size(); i++) {
            Effort e = efforts.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundResource(i == 0 ? R.drawable.bg_tag : R.drawable.bg_tag_grey);
            row.setPadding(Ui.dp(this, 11), Ui.dp(this, 10), Ui.dp(this, 11), Ui.dp(this, 10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 6);
            row.setLayoutParams(lp);
            row.setClickable(true);
            row.setFocusable(true);
            final long activityId = e.activityId;
            row.setOnClickListener(v -> {
                Intent intent = new Intent(this, DetailActivity.class);
                intent.putExtra("activity_id", activityId);
                startActivity(intent);
            });

            TextView rank = Ui.text(this, "#" + (i + 1), 13,
                    i == 0 ? getColor(R.color.accent) : getColor(R.color.muted), true);
            rank.setWidth(Ui.dp(this, 34));
            row.addView(rank);

            LinearLayout middle = new LinearLayout(this);
            middle.setOrientation(LinearLayout.VERTICAL);
            middle.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            middle.addView(Ui.text(this, Format.date(e.startMs), 10,
                    getColor(R.color.text), false));
            middle.addView(Ui.text(this, Format.speed(e.avgSpeed) + " km/h · "
                            + Format.distance(e.distanceM), 9, getColor(R.color.muted), false));
            row.addView(middle);

            row.addView(Ui.text(this, Format.duration(e.elapsedS), 17,
                    i == 0 ? getColor(R.color.accent) : getColor(R.color.text), true));
            board.addView(row);
        }
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setTitle("¿Eliminar segmento?")
                .setMessage("Se borrarán también todos tus intentos en este segmento.")
                .setPositiveButton("ELIMINAR", (d, w) -> {
                    App.get(this).db().deleteSegment(segment.id);
                    finish();
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }
}
