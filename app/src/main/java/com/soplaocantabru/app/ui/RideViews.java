package com.soplaocantabru.app.ui;

import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.soplaocantabru.app.R;
import com.soplaocantabru.app.SegmentDetailActivity;
import com.soplaocantabru.app.data.Effort;
import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.Split;
import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.io.GpxExporter;
import com.soplaocantabru.app.map.MapView;
import com.soplaocantabru.app.util.Format;

import java.util.List;

public final class RideViews {

    private RideViews() {
    }

    public static void bindStats(Activity a, Ride r) {
        ((TextView) a.findViewById(R.id.stat_distance)).setText(Format.distance(r.distanceM));
        ((TextView) a.findViewById(R.id.stat_time)).setText(Format.duration(r.durationS));
        TextView primary = a.findViewById(R.id.stat_primary);
        TextView primaryLabel = a.findViewById(R.id.stat_primary_label);
        TextView avg = a.findViewById(R.id.stat_avg);
        TextView avgLabel = a.findViewById(R.id.stat_avg_label);

        if (r.isBike()) {
            primary.setText(Format.speed(r.avgSpeed) + " km/h");
            primaryLabel.setText("VELOCIDAD MEDIA");
        } else {
            primary.setText(Format.pace(r.avgSpeed) + " /km");
            primaryLabel.setText("RITMO MEDIO");
        }
        avg.setText(Format.speed(r.maxSpeed) + " km/h");
        avgLabel.setText("VEL. MÁXIMA");

        ((TextView) a.findViewById(R.id.stat_elev)).setText("+" + Format.elevation(r.elevGain));
        ((TextView) a.findViewById(R.id.stat_calories)).setText(r.calories + " kcal");
    }

    public static void bindMap(MapView map, List<TrackPoint> points) {
        map.post(() -> {
            map.setTrack(points);
            map.fitTrack();
        });
    }

    public static void fillSplits(Activity a, LinearLayout container, List<Split> splits) {
        container.removeAllViews();
        if (splits == null || splits.isEmpty()) {
            TextView empty = Ui.text(a, "Sin parciales (ruta demasiado corta).", 11,
                    a.getColor(R.color.muted), false);
            container.addView(empty);
            return;
        }

        double bestPace = Double.MAX_VALUE;
        for (Split s : splits) {
            if (!s.partial && s.distanceM > 100) {
                bestPace = Math.min(bestPace, s.seconds / (s.distanceM / 1000.0));
            }
        }

        for (int i = 0; i < splits.size(); i++) {
            Split s = splits.get(i);
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(a, 7), 0, Ui.dp(a, 7));

            LinearLayout left = new LinearLayout(a);
            left.setOrientation(LinearLayout.VERTICAL);
            left.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            String name = s.partial
                    ? Format.distance(s.distanceM)
                    : "Km " + s.index;
            left.addView(Ui.text(a, name, 12, a.getColor(R.color.text), true));
            if (s.elevGain > 1) {
                left.addView(Ui.text(a, "↑ " + Format.elevation(s.elevGain), 9,
                        a.getColor(R.color.muted), false));
            }
            row.addView(left);

            LinearLayout right = new LinearLayout(a);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.END);

            boolean fastest = !s.partial && s.distanceM > 100
                    && Math.abs(s.seconds / (s.distanceM / 1000.0) - bestPace) < 0.5;
            right.addView(Ui.text(a, Format.duration(s.seconds), 13,
                    fastest ? a.getColor(R.color.accent) : a.getColor(R.color.text), true));
            right.addView(Ui.text(a,
                    Format.pace(s.distanceM / Math.max(1, s.seconds)) + " /km", 9,
                    a.getColor(R.color.muted), false));
            row.addView(right);

            container.addView(row);
            if (i < splits.size() - 1) container.addView(Ui.divider(a));
        }
    }

    public static void fillEfforts(Activity a, View card, LinearLayout container, List<Effort> efforts) {
        container.removeAllViews();
        if (efforts == null || efforts.isEmpty()) {
            card.setVisibility(View.GONE);
            return;
        }
        card.setVisibility(View.VISIBLE);
        for (Effort e : efforts) {
            Ui.EffortRow row = Ui.effortRow(a, e, v -> {
                Intent intent = new Intent(a, SegmentDetailActivity.class);
                intent.putExtra("segment_id", e.segmentId);
                a.startActivity(intent);
            });
            container.addView(row.view);
        }
    }

    public static void fillReport(Activity a, Ride r) {
        TextView text = a.findViewById(R.id.report_text);
        if (text == null) return;
        StringBuilder sb = new StringBuilder();
        sb.append(Format.distance(r.distanceM)).append(" · ")
                .append(Format.duration(r.durationS)).append(" · ")
                .append(r.calories).append(" kcal\n");
        sb.append("Desnivel +").append(Format.elevation(r.elevGain))
                .append(" · ").append(r.isBike()
                        ? Format.speed(r.avgSpeed) + " km/h"
                        : Format.pace(r.avgSpeed) + " /km");
        if (r.hasSensorData()) {
            sb.append("\n");
            boolean first = true;
            if (r.maxHr > 0) {
                sb.append("Pulso ").append(r.avgHr).append("/").append(r.maxHr).append(" ppm");
                first = false;
            }
            if (r.maxCadence > 0) {
                if (!first) sb.append(" · ");
                sb.append("Cadencia ").append(r.avgCadence).append("/").append(r.maxCadence)
                        .append(" rpm");
                first = false;
            }
            if (r.maxPower > 0) {
                if (!first) sb.append(" · ");
                sb.append("Potencia ").append(r.avgPower).append("/").append(r.maxPower)
                        .append(" W");
            }
        }
        text.setText(sb.toString());
    }

    public static void fillSensors(Activity a, View card, LinearLayout container, Ride r) {
        container.removeAllViews();
        if (r == null || !r.hasSensorData()) {
            card.setVisibility(View.GONE);
            return;
        }
        card.setVisibility(View.VISIBLE);

        boolean first = true;
        if (r.maxHr > 0) {
            addSensorRow(a, container, "Pulso medio / máximo",
                    r.avgHr + " / " + r.maxHr + " ppm", a.getColor(R.color.red));
            first = false;
        }
        if (r.maxCadence > 0) {
            if (!first) container.addView(Ui.divider(a));
            addSensorRow(a, container, "Cadencia media / máxima",
                    r.avgCadence + " / " + r.maxCadence + " rpm", a.getColor(R.color.blue));
            first = false;
        }
        if (r.maxPower > 0) {
            if (!first) container.addView(Ui.divider(a));
            addSensorRow(a, container, "Potencia media / máxima",
                    r.avgPower + " / " + r.maxPower + " W", a.getColor(R.color.accent));
        }
    }

    private static void addSensorRow(Activity a, LinearLayout container,
                                     String label, String value, int color) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 6));

        TextView left = Ui.text(a, label, 11, a.getColor(R.color.muted), false);
        left.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(left);

        TextView right = Ui.text(a, value, 14, color, true);
        right.setGravity(Gravity.END);
        row.addView(right);
        container.addView(row);
    }

    public static void shareText(Activity a, Ride r) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_SUBJECT, r.name + " · Soplao Cántabru");
        intent.putExtra(Intent.EXTRA_TEXT, GpxExporter.summary(r));
        a.startActivity(Intent.createChooser(intent, "Compartir actividad"));
    }
}
