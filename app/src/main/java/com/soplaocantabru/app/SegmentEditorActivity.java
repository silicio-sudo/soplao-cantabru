package com.soplaocantabru.app;

import android.app.Activity;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.Segment;
import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.map.MapView;
import com.soplaocantabru.app.util.Format;
import com.soplaocantabru.app.util.Geo;

import java.util.List;

public class SegmentEditorActivity extends Activity {

    private Ride ride;
    private List<TrackPoint> points;
    private double[] cumulative;
    private double total;
    private SeekBar seekStart;
    private SeekBar seekEnd;
    private TextView startLabel;
    private TextView endLabel;
    private TextView distanceText;
    private TextView elevText;
    private EditText nameInput;
    private MapView map;
    private boolean updating;
    private Segment preview;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_segment_editor);

        long id = getIntent().getLongExtra("activity_id", -1);
        ride = App.get(this).db().ride(id);
        if (ride == null) {
            Toast.makeText(this, "No se encontró la actividad", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        points = App.get(this).db().points(id);
        if (points.size() < 2) {
            Toast.makeText(this, "La ruta no tiene suficientes puntos", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        cumulative = new double[points.size()];
        for (int i = 1; i < points.size(); i++) {
            TrackPoint a = points.get(i - 1);
            TrackPoint b = points.get(i);
            cumulative[i] = cumulative[i - 1] + Geo.distance(a.lat, a.lon, b.lat, b.lon);
        }
        total = cumulative[points.size() - 1];
        if (total < 100) {
            Toast.makeText(this, "La ruta es demasiado corta para crear un segmento", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        seekStart = findViewById(R.id.seek_start);
        seekEnd = findViewById(R.id.seek_end);
        startLabel = findViewById(R.id.start_label);
        endLabel = findViewById(R.id.end_label);
        distanceText = findViewById(R.id.segment_distance);
        elevText = findViewById(R.id.segment_elev);
        nameInput = findViewById(R.id.segment_name);
        map = findViewById(R.id.map);

        map.setOnline(App.get(this).onlineMaps());
        map.setFollow(false);
        map.post(() -> {
            map.setTrack(points);
            map.fitTrack();
        });

        seekStart.setProgress(0);
        seekEnd.setProgress(1000);
        seekStart.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (updating || !fromUser) return;
                int minGap = minGapProgress();
                if (seekEnd.getProgress() - progress < minGap) {
                    updating = true;
                    seekEnd.setProgress(Math.min(1000, progress + minGap));
                    updating = false;
                }
                updatePreview();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        seekEnd.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (updating || !fromUser) return;
                int minGap = minGapProgress();
                if (progress - seekStart.getProgress() < minGap) {
                    updating = true;
                    seekStart.setProgress(Math.max(0, progress - minGap));
                    updating = false;
                }
                updatePreview();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });

        findViewById(R.id.btn_save).setOnClickListener(v -> save());
        updatePreview();
    }

    private int minGapProgress() {
        int gap = (int) Math.ceil(100.0 / total * 1000.0);
        return Math.max(1, Math.min(1000, gap));
    }

    private double progressToDistance(int progress) {
        return total * progress / 1000.0;
    }

    private int indexAtOrAfter(double distance) {
        for (int i = 0; i < cumulative.length; i++) {
            if (cumulative[i] >= distance) return i;
        }
        return cumulative.length - 1;
    }

    private int indexAtOrBefore(double distance) {
        for (int i = cumulative.length - 1; i >= 0; i--) {
            if (cumulative[i] <= distance) return i;
        }
        return 0;
    }

    private void updatePreview() {
        double startDist = progressToDistance(seekStart.getProgress());
        double endDist = progressToDistance(seekEnd.getProgress());
        startLabel.setText(Format.number(startDist / 1000.0, 2) + " km");
        endLabel.setText(Format.number(endDist / 1000.0, 2) + " km");

        int a = indexAtOrAfter(startDist);
        int b = indexAtOrBefore(endDist);
        if (b <= a) {
            preview = null;
            distanceText.setText("0 m");
            elevText.setText("0 m");
            map.setSegment(null, false);
            return;
        }

        Segment s = new Segment();
        s.sport = ride.sport;
        s.startLat = points.get(a).lat;
        s.startLon = points.get(a).lon;
        s.endLat = points.get(b).lat;
        s.endLon = points.get(b).lon;
        s.distanceM = Math.max(0, endDist - startDist);

        double gain = 0;
        double last = points.get(a).ele;
        for (int i = a + 1; i <= b; i++) {
            double ele = points.get(i).ele;
            if (ele != 0) {
                double diff = ele - last;
                if (diff > 0.8) gain += diff;
                if (Math.abs(diff) > 0.3) last = ele;
            }
        }
        s.elevGain = gain;
        s.name = nameInput.getText().toString().trim();
        if (s.name.isEmpty()) {
            s.name = "Segmento " + Format.number(startDist / 1000.0, 1)
                    + "–" + Format.number(endDist / 1000.0, 1) + " km";
        }
        preview = s;
        distanceText.setText(Format.distance(s.distanceM));
        elevText.setText("+" + Format.elevation(gain));
        map.setSegment(s, false);
    }

    private void save() {
        updatePreview();
        if (preview == null || preview.distanceM < 100) {
            Toast.makeText(this, "Selecciona un tramo de al menos 100 m", Toast.LENGTH_SHORT).show();
            return;
        }
        String name = nameInput.getText().toString().trim();
        if (name.isEmpty()) {
            name = "Segmento " + Format.number(progressToDistance(seekStart.getProgress()) / 1000.0, 1)
                    + "–" + Format.number(progressToDistance(seekEnd.getProgress()) / 1000.0, 1) + " km";
        }
        preview.name = name;
        App.get(this).db().insertSegment(preview);
        Toast.makeText(this, "Segmento creado", Toast.LENGTH_SHORT).show();
        finish();
    }
}
