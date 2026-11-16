package com.soplaocantabru.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import com.soplaocantabru.app.data.Bike;
import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.map.MapView;
import com.soplaocantabru.app.sensors.BleSensors;
import com.soplaocantabru.app.sensors.SensorHub;
import com.soplaocantabru.app.tracking.TrackRecorder;
import com.soplaocantabru.app.tracking.TrackingService;
import com.soplaocantabru.app.util.Format;
import com.soplaocantabru.app.util.TrackAnalyzer;

import java.util.List;

public class RecordActivity extends Activity {

    private MapView map;
    private TextView distance;
    private TextView distanceUnit;
    private TextView time;
    private TextView primary;
    private TextView primaryLabel;
    private TextView elev;
    private TextView calories;
    private TextView avg;
    private TextView sportView;
    private TextView gps;
    private TextView status;
    private TextView pointsView;
    private TextView pausedBadge;
    private TextView pauseButton;
    private TextView pauseLabel;
    private TextView countdownNum;
    private View countdown;
    private View segmentBanner;
    private TextView segmentName;
    private TextView segmentTime;
    private View sensorPanel;
    private TextView sensorHr;
    private TextView sensorCadence;
    private TextView sensorPower;
    private TextView sensorSpeed;

    private TrackingService service;
    private boolean bound;
    private boolean finishing;
    private boolean summaryLaunched;
    private boolean countdownRunning;
    private String sport = Sport.RUN;
    private long bikeId;
    private String bikeName = "";
    private int countValue = 3;
    private long lastTrackUpdate;
    private int lastPointCount;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((TrackingService.LocalBinder) binder).service();
            bound = true;
            service.setUiVisible(true);
            updateUi();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
            bound = false;
        }
    };

    private final BroadcastReceiver savedReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            long id = intent.getLongExtra(TrackingService.EXTRA_ID, -1);
            openSummary(id);
        }
    };

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateUi();
            handler.postDelayed(this, 700);
        }
    };

    private final Runnable countdownTick = new Runnable() {
        @Override
        public void run() {
            if (!countdownRunning) return;
            if (countValue > 1) {
                countValue--;
                countdownNum.setText(String.valueOf(countValue));
                handler.postDelayed(this, 800);
            } else {
                countdownRunning = false;
                countdown.setVisibility(View.GONE);
                startRecording();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_record);

        sport = getIntent().getStringExtra("sport");
        if (!Sport.valid(sport)) sport = App.get(this).lastSport();
        bikeId = Sport.BIKE.equals(sport)
                ? getIntent().getLongExtra(TrackingService.EXTRA_BIKE_ID, 0) : 0;
        if (bikeId <= 0 && Sport.BIKE.equals(sport)) {
            bikeId = App.get(this).selectedBikeId();
        }
        if (bikeId > 0) {
            Bike bike = App.get(this).db().bike(bikeId);
            if (bike != null) bikeName = bike.name;
            else bikeId = 0;
        }

        map = findViewById(R.id.map);
        distance = findViewById(R.id.record_distance);
        distanceUnit = findViewById(R.id.record_distance_unit);
        time = findViewById(R.id.record_time);
        primary = findViewById(R.id.record_metric_primary);
        primaryLabel = findViewById(R.id.record_metric_primary_label);
        elev = findViewById(R.id.record_elev);
        calories = findViewById(R.id.record_calories);
        avg = findViewById(R.id.record_avg);
        sportView = findViewById(R.id.record_sport);
        gps = findViewById(R.id.gps_status);
        status = findViewById(R.id.record_status);
        pointsView = findViewById(R.id.record_points);
        pausedBadge = findViewById(R.id.record_paused);
        pauseButton = findViewById(R.id.btn_pause);
        pauseLabel = findViewById(R.id.pause_label);
        countdown = findViewById(R.id.countdown);
        countdownNum = findViewById(R.id.countdown_num);
        segmentBanner = findViewById(R.id.segment_banner);
        segmentName = findViewById(R.id.segment_name);
        segmentTime = findViewById(R.id.segment_time);
        sensorPanel = findViewById(R.id.sensor_panel);
        sensorHr = findViewById(R.id.sensor_hr);
        sensorCadence = findViewById(R.id.sensor_cadence);
        sensorPower = findViewById(R.id.sensor_power);
        sensorSpeed = findViewById(R.id.sensor_speed);

        map.setOnline(App.get(this).onlineMaps());
        map.setLiveMode(true);
        map.setFollow(true);
        applySportLabel();

        findViewById(R.id.btn_back).setOnClickListener(v -> onBackPressed());
        findViewById(R.id.btn_center).setOnClickListener(v -> map.setFollow(true));
        pauseButton.setOnClickListener(v -> togglePause());
        findViewById(R.id.btn_finish).setOnClickListener(v -> confirmFinish());
        findViewById(R.id.countdown_skip).setOnClickListener(v -> {
            countdownRunning = false;
            handler.removeCallbacks(countdownTick);
            countdown.setVisibility(View.GONE);
            startRecording();
        });

        Location last = lastKnownLocation();
        if (last != null) {
            map.setLive(last.getLatitude(), last.getLongitude(),
                    last.hasAccuracy() ? last.getAccuracy() : 0);
        }

        if (TrackingService.running) {
            if (TrackingService.currentSport != null) {
                sport = TrackingService.currentSport;
                bikeId = TrackingService.currentBikeId;
                if (bikeId > 0) {
                    Bike bike = App.get(this).db().bike(bikeId);
                    if (bike != null) bikeName = bike.name;
                }
                applySportLabel();
            }
            countdown.setVisibility(View.GONE);
        } else {
            countdown.setVisibility(View.VISIBLE);
            countdownRunning = true;
            handler.postDelayed(countdownTick, 800);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        bindService(new Intent(this, TrackingService.class), connection, Context.BIND_AUTO_CREATE);
        IntentFilter filter = new IntentFilter(TrackingService.ACTION_SAVED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(savedReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(savedReceiver, filter);
        }
        if (service != null) service.setUiVisible(true);
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(ticker);
        if (bound) {
            if (service != null) service.setUiVisible(false);
            unbindService(connection);
            bound = false;
            service = null;
        }
        try {
            unregisterReceiver(savedReceiver);
        } catch (Exception ignored) {
        }
        super.onStop();
    }

    private void startRecording() {
        if (TrackingService.running) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Falta el permiso de ubicación", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        Intent intent = new Intent(this, TrackingService.class)
                .setAction(TrackingService.ACTION_START)
                .putExtra(TrackingService.EXTRA_SPORT, sport)
                .putExtra(TrackingService.EXTRA_BIKE_ID, bikeId);
        startForegroundService(intent);
        status.setText("● BUSCANDO GPS");
        handler.post(ticker);
    }

    private void togglePause() {
        if (service == null) return;
        service.pauseOrResume();
        updateUi();
    }

    private void confirmFinish() {
        if (finishing) return;
        if (service == null || service.recorder() == null) {
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("¿Terminar actividad?")
                .setMessage("Se guardará la ruta y verás el resumen.")
                .setPositiveButton("TERMINAR", (d, w) -> {
                    finishing = true;
                    status.setText("● GUARDANDO…");
                    handler.removeCallbacks(ticker);
                    service.stopAndSave();
                    handler.postDelayed(() -> {
                        if (!summaryLaunched && !isFinishing()) {
                            startActivity(new Intent(this, MainActivity.class)
                                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
                            finish();
                        }
                    }, 6000);
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void openSummary(long id) {
        if (summaryLaunched) return;
        if (id <= 0) {
            if (finishing) {
                Toast.makeText(this, "Actividad demasiado corta, no se guardó", Toast.LENGTH_LONG).show();
                startActivity(new Intent(this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
                finish();
            }
            return;
        }
        summaryLaunched = true;
        Intent intent = new Intent(this, SummaryActivity.class);
        intent.putExtra("activity_id", id);
        startActivity(intent);
        finish();
    }

    private void updateUi() {
        applySportLabel();

        if (service == null) {
            status.setText("● CONECTANDO…");
            return;
        }

        updateGpsPill();

        TrackRecorder rec = service.recorder();
        if (rec == null) {
            distance.setText("0");
            distanceUnit.setText("m");
            time.setText("00:00");
            pointsView.setText("0 puntos GPS");
            sensorPanel.setVisibility(View.GONE);
            return;
        }

        updateSensorPanel();

        double dist = rec.distance();
        long dur = rec.durationS();
        long movingMs = rec.movingMs();

        if (dist < 1000) {
            distance.setText(Format.number(dist, 0));
            distanceUnit.setText("m");
        } else {
            distance.setText(Format.number(dist / 1000.0, 2));
            distanceUnit.setText("km");
        }
        time.setText(Format.duration(dur));

        if (rec.isPaused()) {
            status.setText("● EN PAUSA");
            status.setTextColor(getColor(R.color.muted));
            pausedBadge.setVisibility(View.VISIBLE);
            pausedBadge.setText("EN PAUSA");
            pauseButton.setText("▶");
            pauseLabel.setText("Reanudar");
        } else if (rec.isAutoPaused()) {
            status.setText("● AUTO-PAUSA");
            status.setTextColor(getColor(R.color.muted));
            pausedBadge.setVisibility(View.VISIBLE);
            pausedBadge.setText("AUTO-PAUSA");
            pauseButton.setText("II");
            pauseLabel.setText("Pausar");
        } else {
            status.setText(rec.isRunning() ? "● GRABANDO" : "● BUSCANDO GPS");
            status.setTextColor(getColor(R.color.accent));
            pausedBadge.setVisibility(View.GONE);
            pauseButton.setText("II");
            pauseLabel.setText("Pausar");
        }

        if (Sport.BIKE.equals(sport)) {
            primary.setText(Format.speed(rec.avgSpeed()) + " km/h");
            primaryLabel.setText("VELOCIDAD MEDIA");
            avg.setText(Format.speed(rec.maxSpeed()) + " km/h");
        } else {
            primary.setText(Format.pace(rec.avgSpeed()) + " /km");
            primaryLabel.setText("RITMO MEDIO");
            avg.setText(Format.speed(rec.avgSpeed()) + " km/h");
        }

        elev.setText("+" + Format.elevation(rec.elevGain()));
        calories.setText(TrackAnalyzer.calories(sport, dist, dur, App.get(this).weightKg()) + " kcal");
        pointsView.setText(rec.pointCount() + " puntos GPS");

        long now = System.currentTimeMillis();
        int count = rec.pointCount();
        List<TrackPoint> snap = null;
        if (now - lastTrackUpdate > 1800 || Math.abs(count - lastPointCount) >= 5) {
            snap = rec.snapshot();
            lastTrackUpdate = now;
            lastPointCount = count;
        }
        if (snap != null && !snap.isEmpty()) {
            map.setTrack(snap);
        }
        if (rec.isRunning() && !rec.isPaused()) {
            List<TrackPoint> pts = snap != null ? snap : rec.snapshot();
            if (!pts.isEmpty()) {
                TrackPoint p = pts.get(pts.size() - 1);
                map.setLive(p.lat, p.lon, (float) p.accuracy);
            }
        }

        String seg = rec.activeSegmentName();
        if (seg != null) {
            segmentBanner.setVisibility(View.VISIBLE);
            segmentName.setText(seg);
            segmentTime.setText(Format.duration(rec.activeSegmentElapsedMs() / 1000));
        } else {
            segmentBanner.setVisibility(View.GONE);
        }
    }

    private void applySportLabel() {
        if (sportView == null) return;
        String label = Sport.upper(sport);
        if (Sport.BIKE.equals(sport) && bikeName != null && !bikeName.isEmpty()) {
            label += " · " + bikeName;
        }
        sportView.setText(label);
    }

    private void updateSensorPanel() {
        if (service == null) {
            sensorPanel.setVisibility(View.GONE);
            return;
        }
        if (!BleSensors.hasConfiguredSensors(this)) {
            sensorPanel.setVisibility(View.GONE);
            return;
        }
        sensorPanel.setVisibility(View.VISIBLE);
        SensorHub hub = service.sensorHub();
        int hr = hub == null ? 0 : hub.heartRate();
        int cadence = hub == null ? 0 : hub.cadence();
        int power = hub == null ? 0 : hub.power();
        double speed = hub == null ? 0 : hub.speed();

        sensorHr.setText(hr > 0 ? String.valueOf(hr) : "--");
        sensorHr.setTextColor(hr > 0 ? getColor(R.color.red) : getColor(R.color.muted));
        sensorCadence.setText(cadence > 0 ? String.valueOf(cadence) : "--");
        sensorCadence.setTextColor(cadence > 0 ? getColor(R.color.blue) : getColor(R.color.muted));
        sensorPower.setText(power > 0 ? String.valueOf(power) : "--");
        sensorPower.setTextColor(power > 0 ? getColor(R.color.accent) : getColor(R.color.muted));
        sensorSpeed.setText(speed > 0 ? Format.speed(speed) : "--");
        sensorSpeed.setTextColor(speed > 0 ? getColor(R.color.text) : getColor(R.color.muted));
    }

    private void updateGpsPill() {
        float acc = service.accuracy();
        boolean fix = service.hasFix();
        if (!fix) {
            gps.setText("● GPS…");
            gps.setTextColor(getColor(R.color.muted));
            return;
        }
        int rounded = Math.max(1, Math.round(acc));
        gps.setText("● GPS ±" + rounded + " m");
        if (acc <= 15) gps.setTextColor(getColor(R.color.green));
        else if (acc <= 35) gps.setTextColor(0xFFEAB308);
        else gps.setTextColor(getColor(R.color.red));
    }

    @SuppressWarnings("MissingPermission")
    private Location lastKnownLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            Location best = null;
            for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
                Location l = lm.getLastKnownLocation(provider);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public void onBackPressed() {
        if (finishing) return;
        if (service != null && service.recorder() != null) {
            new AlertDialog.Builder(this)
                    .setTitle("La grabación sigue en marcha")
                    .setMessage("Puedes ocultar la app: Soplao Cántabru seguirá grabando en segundo plano.")
                    .setPositiveButton("OCULTAR", (d, w) -> moveTaskToBack(true))
                    .setNeutralButton("SEGUIR AQUÍ", null)
                    .setNegativeButton("TERMINAR", (d, w) -> confirmFinish())
                    .show();
        } else {
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
