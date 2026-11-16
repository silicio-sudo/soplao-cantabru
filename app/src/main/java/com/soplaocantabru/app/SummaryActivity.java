package com.soplaocantabru.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.soplaocantabru.app.data.Effort;
import com.soplaocantabru.app.data.Bike;
import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.Split;
import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.io.GpxExporter;
import com.soplaocantabru.app.io.StravaHelper;
import com.soplaocantabru.app.map.MapView;
import com.soplaocantabru.app.ui.RideViews;
import com.soplaocantabru.app.util.Format;
import com.soplaocantabru.app.util.TrackAnalyzer;
import com.soplaocantabru.app.util.WeatherClient;

import java.util.List;

public class SummaryActivity extends Activity {

    private static final int REQ_GPX = 21;

    private Ride ride;
    private List<TrackPoint> points;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_summary);

        long id = getIntent().getLongExtra("activity_id", -1);
        ride = App.get(this).db().ride(id);
        if (ride == null) {
            Toast.makeText(this, "No se encontró la actividad", Toast.LENGTH_SHORT).show();
            openMain();
            return;
        }
        points = App.get(this).db().points(id);

        MapView map = findViewById(R.id.map);
        map.setOnline(App.get(this).onlineMaps());
        RideViews.bindMap(map, points);

        bindHeader();
        RideViews.bindStats(this, ride);

        List<Split> splits = TrackAnalyzer.splits(points);
        RideViews.fillSplits(this, findViewById(R.id.splits_container), splits);

        List<Effort> efforts = App.get(this).db().effortsForRide(id);
        RideViews.fillEfforts(this, findViewById(R.id.efforts_card),
                findViewById(R.id.efforts_container), efforts);

        RideViews.fillReport(this, ride);
        RideViews.fillSensors(this, findViewById(R.id.sensor_card),
                findViewById(R.id.sensor_container), ride);
        loadWeather();

        findViewById(R.id.btn_share).setOnClickListener(v -> RideViews.shareText(this, ride));
        findViewById(R.id.btn_gpx).setOnClickListener(v ->
                startActivityForResult(GpxExporter.createDocumentIntent(ride), REQ_GPX));
        findViewById(R.id.btn_strava).setOnClickListener(v ->
                StravaHelper.showDialog(this, ride, points));
        findViewById(R.id.btn_done).setOnClickListener(v -> openMain());
        findViewById(R.id.btn_discard).setOnClickListener(v -> confirmDiscard());

        findViewById(R.id.summary_name).setOnClickListener(v -> rename());
    }

    private void bindHeader() {
        ((TextView) findViewById(R.id.summary_name)).setText(ride.name);
        String date = Format.dateLong(ride.startMs);
        if (ride.bikeId > 0) {
            Bike bike = App.get(this).db().bike(ride.bikeId);
            if (bike != null) date += " · " + bike.name;
        }
        ((TextView) findViewById(R.id.summary_date)).setText(date);
    }

    private void loadWeather() {
        if (points == null || points.isEmpty()) return;
        TrackPoint start = null;
        for (TrackPoint p : points) {
            if (p.lat != 0 || p.lon != 0) {
                start = p;
                break;
            }
        }
        if (start == null) return;

        View card = findViewById(R.id.weather_card);
        WeatherClient.fetch(this, start.lat, start.lon, weather -> {
            if (weather == null || isFinishing()) return;
            ((TextView) findViewById(R.id.weather_temp))
                    .setText(Math.round(weather.temperature) + "°");
            ((TextView) findViewById(R.id.weather_desc)).setText(weather.description);
            StringBuilder detail = new StringBuilder();
            detail.append("Sensación ").append(Math.round(weather.feelsLike)).append("°")
                    .append(" · Viento ").append(Math.round(weather.windKmh)).append(" km/h")
                    .append(" · Humedad ").append(weather.humidity).append("%");
            if (weather.precipitation > 0) {
                detail.append(" · Lluvia ").append(weather.precipitation).append(" mm");
            }
            ((TextView) findViewById(R.id.weather_detail)).setText(detail.toString());
            card.setVisibility(View.VISIBLE);
        });
    }

    private void rename() {
        EditText input = new EditText(this);
        input.setText(ride.name);
        input.setSelection(ride.name.length());
        input.setTextColor(getColor(R.color.text));
        input.setHintTextColor(getColor(R.color.muted));
        input.setSingleLine(true);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(dp(20), dp(8), dp(20), 0);
        wrap.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("Nombre de la actividad")
                .setView(wrap)
                .setPositiveButton("GUARDAR", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) {
                        ride.name = name;
                        App.get(this).db().renameRide(ride.id, name);
                        bindHeader();
                    }
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void confirmDiscard() {
        new AlertDialog.Builder(this)
                .setTitle("¿Descartar actividad?")
                .setMessage("Se borrará esta ruta y sus intentos de segmento.")
                .setPositiveButton("DESCARTAR", (d, w) -> {
                    App.get(this).db().deleteRide(ride.id);
                    openMain();
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void openMain() {
        Intent intent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    @Override
    public void onBackPressed() {
        openMain();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_GPX && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                GpxExporter.writeToUri(this, uri, ride, points);
                Toast.makeText(this, "GPX guardado", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "No se pudo guardar el GPX", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        StravaHelper.onPermissionResult(this, requestCode, permissions, grantResults, ride, points);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
