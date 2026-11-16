package com.soplaocantabru.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.Stats;
import com.soplaocantabru.app.ui.Ui;
import com.soplaocantabru.app.util.Format;

import java.util.List;

public class HistoryActivity extends Activity {

    private final TextView[] chips = new TextView[4];
    private String filter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        chips[0] = findViewById(R.id.filter_all);
        chips[1] = findViewById(R.id.filter_run);
        chips[2] = findViewById(R.id.filter_bike);
        chips[3] = findViewById(R.id.filter_walk);

        String[] values = new String[]{null, Sport.RUN, Sport.BIKE, Sport.WALK};
        for (int i = 0; i < chips.length; i++) {
            final String value = values[i];
            chips[i].setOnClickListener(v -> {
                filter = value;
                updateChips();
                load();
            });
        }
        updateChips();
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void updateChips() {
        String[] sports = Sport.all();
        for (int i = 0; i < chips.length; i++) {
            boolean selected = i == 0
                    ? filter == null
                    : filter != null && sports[i - 1].equals(filter);
            chips[i].setBackgroundResource(selected ? R.drawable.chip_on : R.drawable.chip_off);
            chips[i].setTextColor(selected ? Color.WHITE : getColor(R.color.muted));
        }
    }

    private void load() {
        Stats total = App.get(this).db().statsSince(0, null);
        ((TextView) findViewById(R.id.total_count)).setText(String.valueOf(total.count));
        ((TextView) findViewById(R.id.total_distance))
                .setText(Format.number(total.distanceM / 1000.0, 1) + " km");
        ((TextView) findViewById(R.id.total_time)).setText(Format.durationShort(total.seconds));
        ((TextView) findViewById(R.id.total_elev)).setText(Format.number(total.elevGain, 0) + " m");

        LinearLayout container = findViewById(R.id.list_container);
        container.removeAllViews();
        List<Ride> rides = App.get(this).db().rides(200, filter);
        View empty = findViewById(R.id.empty);
        if (rides.isEmpty()) {
            empty.setVisibility(View.VISIBLE);
            return;
        }
        empty.setVisibility(View.GONE);
        for (Ride r : rides) {
            container.addView(Ui.rideRow(this, r, v -> {
                Intent intent = new Intent(this, DetailActivity.class);
                intent.putExtra("activity_id", r.id);
                startActivity(intent);
            }));
        }
    }
}
