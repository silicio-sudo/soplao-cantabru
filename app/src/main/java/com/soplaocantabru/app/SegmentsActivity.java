package com.soplaocantabru.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;

import com.soplaocantabru.app.data.Effort;
import com.soplaocantabru.app.data.Segment;
import com.soplaocantabru.app.ui.Ui;

import java.util.List;

public class SegmentsActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_segments);
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        LinearLayout container = findViewById(R.id.list_container);
        container.removeAllViews();
        List<Segment> segments = App.get(this).db().segments();
        View empty = findViewById(R.id.empty);
        if (segments.isEmpty()) {
            empty.setVisibility(View.VISIBLE);
            return;
        }
        empty.setVisibility(View.GONE);
        for (Segment s : segments) {
            int attempts = App.get(this).db().effortCount(s.id);
            Effort best = App.get(this).db().bestEffort(s.id);
            container.addView(Ui.segmentRow(this, s, attempts, best, v -> {
                Intent intent = new Intent(this, SegmentDetailActivity.class);
                intent.putExtra("segment_id", s.id);
                startActivity(intent);
            }));
        }
    }
}
