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
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.soplaocantabru.app.data.Checkpoint;
import com.soplaocantabru.app.data.Photo;
import com.soplaocantabru.app.data.Race;
import com.soplaocantabru.app.data.RaceLibrary;
import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.io.FileContentProvider;
import com.soplaocantabru.app.map.MapView;
import com.soplaocantabru.app.nav.RaceHub;
import com.soplaocantabru.app.nav.RaceSession;
import com.soplaocantabru.app.nav.RouteTrack;
import com.soplaocantabru.app.nav.TrackStore;
import com.soplaocantabru.app.tracking.TrackRecorder;
import com.soplaocantabru.app.tracking.TrackingService;
import com.soplaocantabru.app.ui.ProfileView;
import com.soplaocantabru.app.ui.RaceViews;
import com.soplaocantabru.app.ui.Ui;
import com.soplaocantabru.app.util.Format;
import com.soplaocantabru.app.util.WeatherClient;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Pantalla de carrera: mapa, próximo punto, cortes y avisos de voz. */
public class RaceActivity extends Activity {

    private static final int REQ_PERMS = 230;
    private static final int REQ_PHOTO = 231;

    private Race race;
    private RouteTrack track;
    private MapView map;
    private ProfileView profile;
    private ProgressBar progress;
    private TextView gps;
    private TextView status;
    private TextView nextName;
    private TextView nextType;
    private TextView nextKm;
    private TextView nextEta;
    private TextView nextCutoff;
    private TextView offRoute;
    private TextView kmValue;
    private TextView timeValue;
    private TextView paceValue;
    private TextView remainValue;
    private TextView etaValue;
    private TextView avgValue;
    private LinearLayout pauseButton;
    private LinearLayout voiceButton;
    private TextView countdown;
    private LinearLayout root;

    private TrackingService service;
    private boolean bound;
    private boolean bindRequested;
    private boolean finishing;
    private boolean summaryLaunched;
    private boolean started;
    private boolean ready;
    private int countValue = 3;
    private long lastMapUpdate;
    private int lastPointCount;
    private File pendingPhoto;
    private double pendingTemp = Double.NaN;
    private double pendingRain = -1;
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
            handler.postDelayed(this, 900);
        }
    };

    private final Runnable countdownTick = new Runnable() {
        @Override
        public void run() {
            if (!isFinishing() && countValue > 1) {
                countValue--;
                countdown.setText(String.valueOf(countValue));
                handler.postDelayed(this, 900);
            } else {
                countdown.setVisibility(View.GONE);
                startRecording();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        race = RaceLibrary.byId(this, getIntent().getStringExtra("race_id"));
        if (race == null) {
            finish();
            return;
        }

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(getColor(R.color.bg));
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        frame.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        countdown = new TextView(this);
        countdown.setTextSize(90);
        countdown.setTextColor(getColor(R.color.accent));
        countdown.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        countdown.setGravity(Gravity.CENTER);
        countdown.setText("3");
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        frame.addView(countdown, clp);
        setContentView(frame);

        buildUi();
        fetchWeatherNow();
        loadTrack();
    }

    private void buildUi() {
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = RaceViews.button(this, "‹", false);
        back.setTextSize(20);
        back.setPadding(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 2));
        back.setOnClickListener(v -> onBackPressed());
        top.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(Ui.dp(this, 10), 0, 0, 0);
        titles.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView name = RaceViews.title(this, race.name, 15);
        titles.addView(name);
        status = RaceViews.label(this, "PREPARANDO…");
        status.setTextColor(getColor(R.color.muted));
        status.setPadding(0, Ui.dp(this, 3), 0, 0);
        titles.addView(status);
        top.addView(titles);
        gps = RaceViews.pill(this, "GPS…", getColor(R.color.surface2), getColor(R.color.muted));
        top.addView(gps);
        root.addView(top);

        // Próximo punto
        LinearLayout next = RaceViews.card(this);
        next.setBackgroundResource(R.drawable.bg_record_panel);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView label = RaceViews.label(this, "PRÓXIMO PUNTO");
        label.setTextColor(getColor(R.color.accent));
        info.addView(label);
        nextName = RaceViews.title(this, "—", 17);
        nextName.setPadding(0, Ui.dp(this, 4), 0, 0);
        info.addView(nextName);
        nextType = RaceViews.body(this, "");
        nextType.setTextSize(10);
        nextType.setPadding(0, Ui.dp(this, 2), 0, 0);
        info.addView(nextType);
        row.addView(info);

        LinearLayout dist = new LinearLayout(this);
        dist.setOrientation(LinearLayout.VERTICAL);
        dist.setGravity(Gravity.END);
        nextKm = RaceViews.title(this, "—", 24);
        nextKm.setGravity(Gravity.END);
        dist.addView(nextKm);
        nextEta = RaceViews.body(this, "");
        nextEta.setTextSize(9.5f);
        nextEta.setGravity(Gravity.END);
        nextEta.setPadding(0, Ui.dp(this, 3), 0, 0);
        dist.addView(nextEta);
        row.addView(dist);
        next.addView(row);
        nextCutoff = RaceViews.body(this, "");
        nextCutoff.setTextSize(10);
        nextCutoff.setPadding(0, Ui.dp(this, 8), 0, 0);
        next.addView(nextCutoff);
        root.addView(next, gap(8));

        offRoute = RaceViews.title(this, "⚠ FUERA DEL TRACK", 12);
        offRoute.setTextColor(Color.WHITE);
        GradientDrawable red = new GradientDrawable();
        red.setColor(getColor(R.color.red));
        red.setCornerRadius(Ui.dp(this, 8));
        offRoute.setBackground(red);
        offRoute.setGravity(Gravity.CENTER);
        offRoute.setPadding(Ui.dp(this, 8), Ui.dp(this, 7), Ui.dp(this, 8), Ui.dp(this, 7));
        offRoute.setVisibility(View.GONE);
        root.addView(offRoute, gap(6));

        // Métricas
        LinearLayout metrics = new LinearLayout(this);
        metrics.addView(RaceViews.metric(this, "0,0", "KM"));
        kmValue = (TextView) ((LinearLayout) metrics.getChildAt(0)).getChildAt(0);
        metrics.addView(RaceViews.metric(this, "00:00", "TIEMPO"));
        timeValue = (TextView) ((LinearLayout) metrics.getChildAt(1)).getChildAt(0);
        metrics.addView(RaceViews.metric(this, "--", "RITMO"));
        paceValue = (TextView) ((LinearLayout) metrics.getChildAt(2)).getChildAt(0);
        root.addView(metrics, gap(8));

        LinearLayout metrics2 = new LinearLayout(this);
        metrics2.addView(RaceViews.metric(this, "—", "RESTAN"));
        remainValue = (TextView) ((LinearLayout) metrics2.getChildAt(0)).getChildAt(0);
        metrics2.addView(RaceViews.metric(this, "—", "LLEGADA"));
        etaValue = (TextView) ((LinearLayout) metrics2.getChildAt(1)).getChildAt(0);
        metrics2.addView(RaceViews.metric(this, "—", "MEDIA"));
        avgValue = (TextView) ((LinearLayout) metrics2.getChildAt(2)).getChildAt(0);
        root.addView(metrics2, gap(4));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgress(0);
        root.addView(progress, gap(6));

        profile = new ProfileView(this);
        LinearLayout.LayoutParams profLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 54));
        profLp.topMargin = Ui.dp(this, 4);
        root.addView(profile, profLp);

        map = new MapView(this);
        LinearLayout.LayoutParams mapLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        mapLp.topMargin = Ui.dp(this, 6);
        root.addView(map, mapLp);

        // Botonera
        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER);
        buttons.setPadding(0, Ui.dp(this, 8), 0, 0);

        pauseButton = action("II", "PAUSA", v -> {
            if (service != null) service.pauseOrResume();
            handler.postDelayed(this::updateUi, 400);
        });
        buttons.addView(pauseButton, weight());

        View photo = action("📷", "FOTO", v -> takePhoto());
        buttons.addView(photo, weight());

        voiceButton = action("🔊", "VOZ", v -> {
            boolean on = !App.get(this).voiceEnabled();
            App.get(this).setVoiceEnabled(on);
            Toast.makeText(this, on ? "Voz activada" : "Voz desactivada", Toast.LENGTH_SHORT).show();
            updateVoiceButton();
        });
        buttons.addView(voiceButton, weight());

        View finish = action("■", "TERMINAR", v -> confirmFinish());
        buttons.addView(finish, weight());
        root.addView(buttons);
    }

    private LinearLayout action(String icon, String label, View.OnClickListener listener) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setClickable(true);
        box.setFocusable(true);
        TextView i = RaceViews.title(this, icon, 17);
        i.setGravity(Gravity.CENTER);
        TextView l = RaceViews.label(this, label);
        l.setGravity(Gravity.CENTER);
        l.setPadding(0, Ui.dp(this, 3), 0, 0);
        box.addView(i);
        box.addView(l);
        box.setOnClickListener(listener);
        return box;
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    private LinearLayout.LayoutParams gap(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, dp);
        return lp;
    }

    private void ensureBound() {
        if (bindRequested) return;
        bindRequested = true;
        bindService(new Intent(this, TrackingService.class), connection, Context.BIND_AUTO_CREATE);
    }

    private void loadTrack() {
        if (RaceHub.track != null && RaceHub.race != null
                && race.id.equals(RaceHub.race.id)) {
            track = RaceHub.track;
            onTrackReady();
            return;
        }
        new Thread(() -> {
            RouteTrack t = null;
            try {
                t = TrackStore.load(this, race.track);
            } catch (Exception ignored) {
            }
            final RouteTrack loaded = t;
            handler.post(() -> {
                if (isFinishing()) return;
                track = loaded;
                if (track == null) {
                    status.setText("ERROR AL CARGAR TRACK");
                    return;
                }
                RaceHub.prepare(race, track);
                onTrackReady();
            });
        }, "soplao-race-track").start();
    }

    private void onTrackReady() {
        ready = true;
        map.setOnline(App.get(this).onlineMaps());
        map.setRoute(track.polyline(4000));
        List<MapView.WeatherDot> dots = new ArrayList<>();
        for (Checkpoint c : race.checkpoints) {
            int idx = track.indexForRaceKm(race, c.km);
            if (idx < 0) continue;
            int color = c.isCutoff() ? Color.rgb(229, 72, 77)
                    : c.has(Checkpoint.FINISH) ? Color.rgb(34, 197, 94)
                    : Color.rgb(245, 247, 250);
            dots.add(new MapView.WeatherDot(track.lat[idx], track.lon[idx], color, null));
        }
        map.setWeatherDots(dots);
        map.setLiveMode(true);
        map.setFollow(true);
        profile.setData(race, track);

        if (TrackingService.running) {
            countdown.setVisibility(View.GONE);
            started = true;
            ensureBound();
            return;
        }
        if (!hasLocationPermission()) {
            requestPermissions();
            return;
        }
        handler.postDelayed(countdownTick, 1000);
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void requestPermissions() {
        List<String> perms = new ArrayList<>();
        perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS);
        requestPermissions(perms.toArray(new String[0]), REQ_PERMS);
    }

    private void startRecording() {
        if (started || isFinishing()) return;
        started = true;
        if (service != null || TrackingService.running) return;
        Intent intent = new Intent(this, TrackingService.class)
                .setAction(TrackingService.ACTION_START)
                .putExtra(TrackingService.EXTRA_SPORT, race.isBike() ? "bike" : "run")
                .putExtra(TrackingService.EXTRA_RACE_ID, race.id)
                .putExtra(TrackingService.EXTRA_TEMP, pendingTemp)
                .putExtra(TrackingService.EXTRA_RAIN, pendingRain);
        startForegroundService(intent);
        ensureBound();
    }

    private void fetchWeatherNow() {
        WeatherClient.fetchNow(this, track != null ? track.lat[0] : 43.308, -4.236,
                now -> {
                    pendingTemp = now.temperature;
                    pendingRain = now.rainProb;
                });
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(TrackingService.ACTION_SAVED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(savedReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(savedReceiver, filter);
        }
        if (TrackingService.running) {
            ensureBound();
        }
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
        bindRequested = false;
        try {
            unregisterReceiver(savedReceiver);
        } catch (Exception ignored) {
        }
        super.onStop();
    }

    private void updateUi() {
        if (service == null) {
            status.setText(ready ? "CONECTANDO…" : "PREPARANDO…");
            return;
        }
        RaceSession session = service.raceSession();
        TrackRecorder rec = service.recorder();
        if (session == null || rec == null) {
            status.setText("SIN SESIÓN DE PRUEBA");
            return;
        }
        long now = System.currentTimeMillis();
        session.setPosition(rec.currentLat(), rec.currentLon());

        status.setText(rec.isPaused() ? "● EN PAUSA" : rec.isAutoPaused() ? "● AUTO-PAUSA" : "● GRABANDO");
        status.setTextColor(rec.isPaused() || rec.isAutoPaused()
                ? getColor(R.color.muted) : getColor(R.color.accent));

        float acc = service.accuracy();
        boolean fix = service.hasFix();
        if (!fix) {
            gps.setText("GPS…");
            gps.setTextColor(getColor(R.color.muted));
        } else {
            gps.setText("GPS ±" + Math.max(1, Math.round(acc)) + " m");
            gps.setTextColor(acc <= 20 ? getColor(R.color.green) : 0xFFEAB308);
        }

        kmValue.setText(Format.number(rec.distance() / 1000.0, 2));
        timeValue.setText(Format.duration(rec.durationS()));
        if (race.isBike()) {
            paceValue.setText(Format.speed(rec.avgSpeed()));
        } else {
            paceValue.setText(Format.pace(rec.avgSpeed()));
        }
        remainValue.setText(Format.number(session.remainingM() / 1000.0, 1));
        etaValue.setText(Format.time(session.etaFinish(now, rec.avgSpeed())));
        avgValue.setText(race.isBike() ? Format.speed(rec.avgSpeed()) + " km/h"
                : Format.pace(rec.avgSpeed()) + "/km");

        progress.setProgress((int) Math.round(session.progress() * 1000));
        profile.setProgress(session.alongM);

        Checkpoint next = session.nextCheckpoint();
        if (next != null) {
            nextName.setText(next.name);
            nextType.setText(next.typeLabel());
            double to = session.distanceToNext();
            nextKm.setText(to < 950 ? Math.round(to / 10.0) * 10 + " m"
                    : Format.number(to / 1000.0, 1) + " km");
            long eta = session.etaFor(session.cpAlongM[session.nextCheckpointIndex()],
                    now, rec.avgSpeed());
            nextEta.setText("LLEGADA " + Format.time(eta));
            if (next.isCutoff()) {
                long margin = session.cutoffMarginMs(next, now, rec.avgSpeed());
                long min = Math.abs(margin) / 60000;
                if (margin >= 0) {
                    nextCutoff.setText("CORTE " + next.cutoff + " · VAS CON " + min + " MIN DE MARGEN");
                    nextCutoff.setTextColor(min < 12
                            ? 0xFFEAB308 : getColor(R.color.green));
                } else {
                    nextCutoff.setText("CORTE " + next.cutoff + " · " + min + " MIN TARDE · APRIETA");
                    nextCutoff.setTextColor(getColor(R.color.red));
                }
            } else {
                nextCutoff.setText("Sin corte en este punto");
                nextCutoff.setTextColor(getColor(R.color.muted));
            }
        }

        if (session.offRouteM > 70) {
            offRoute.setVisibility(View.VISIBLE);
            offRoute.setText("⚠ FUERA DEL TRACK · " + Math.round(session.offRouteM) + " m");
        } else {
            offRoute.setVisibility(View.GONE);
        }
        updateVoiceButton();

        long t = System.currentTimeMillis();
        int count = rec.pointCount();
        List<TrackPoint> snap = null;
        if (t - lastMapUpdate > 2500 || Math.abs(count - lastPointCount) >= 6) {
            snap = rec.snapshot();
            lastMapUpdate = t;
            lastPointCount = count;
        }
        if (snap != null && !snap.isEmpty()) {
            map.setTrack(snap);
            TrackPoint p = snap.get(snap.size() - 1);
            map.setLive(p.lat, p.lon, (float) p.accuracy);
        }
    }

    private void updateVoiceButton() {
        if (voiceButton == null) return;
        boolean on = App.get(this).voiceEnabled();
        voiceButton.setAlpha(on ? 1f : 0.4f);
    }

    private void takePhoto() {
        if (service == null) {
            Toast.makeText(this, "Espera a que arranque la grabación", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            File dir = new File(getCacheDir(), "photos");
            if (!dir.exists()) dir.mkdirs();
            pendingPhoto = new File(dir, "soplao_" + System.currentTimeMillis() + ".jpg");
            Uri out = FileContentProvider.photoUriFor(pendingPhoto);
            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            intent.putExtra(MediaStore.EXTRA_OUTPUT, out);
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(intent, REQ_PHOTO);
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo abrir la cámara", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PHOTO) return;
        if (resultCode != RESULT_OK || pendingPhoto == null || !pendingPhoto.exists()) {
            pendingPhoto = null;
            return;
        }
        try {
            File dir = new File(getFilesDir(), "photos");
            if (!dir.exists()) dir.mkdirs();
            String name = "soplao_" + System.currentTimeMillis() + ".jpg";
            File dst = new File(dir, name);
            try (FileInputStream in = new FileInputStream(pendingPhoto);
                 FileOutputStream out = new FileOutputStream(dst)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            TrackRecorder rec = service == null ? null : service.recorder();
            double lat = rec != null ? rec.currentLat() : 0;
            double lon = rec != null ? rec.currentLon() : 0;
            if (service != null) {
                service.addPendingPhoto(name, lat, lon, System.currentTimeMillis());
            }
            Toast.makeText(this, "Foto guardada en la actividad", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo guardar la foto", Toast.LENGTH_SHORT).show();
        } finally {
            if (pendingPhoto != null && pendingPhoto.exists()) pendingPhoto.delete();
            pendingPhoto = null;
        }
    }

    private void confirmFinish() {
        if (finishing) return;
        if (service == null || service.recorder() == null) {
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("¿Terminar " + race.name + "?")
                .setMessage("Se guardará la ruta, las fotos y podrás compartir el GPX o subirlo a Strava.")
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
                    }, 7000);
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

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_PERMS) return;
        boolean granted = false;
        for (int i = 0; i < permissions.length && i < grantResults.length; i++) {
            if (grantResults[i] == PackageManager.PERMISSION_GRANTED
                    && Manifest.permission.ACCESS_FINE_LOCATION.equals(permissions[i])) {
                granted = true;
            }
        }
        if (granted) {
            handler.postDelayed(countdownTick, 500);
        } else {
            Toast.makeText(this, "Activa la ubicación precisa para navegar por el track", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    public void onBackPressed() {
        if (finishing) return;
        if (service != null && service.recorder() != null) {
            new AlertDialog.Builder(this)
                    .setTitle("La prueba sigue en marcha")
                    .setMessage("Puedes ocultar la app: la grabación, el GPS y los avisos de voz seguirán funcionando.")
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
