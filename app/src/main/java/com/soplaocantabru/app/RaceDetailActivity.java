package com.soplaocantabru.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.soplaocantabru.app.data.Checkpoint;
import com.soplaocantabru.app.data.Race;
import com.soplaocantabru.app.data.RaceLibrary;
import com.soplaocantabru.app.io.FileContentProvider;
import com.soplaocantabru.app.map.MapView;
import com.soplaocantabru.app.map.OfflineMaps;
import com.soplaocantabru.app.nav.RouteTrack;
import com.soplaocantabru.app.nav.TrackStore;
import com.soplaocantabru.app.route.RoutePlan;
import com.soplaocantabru.app.ui.ProfileView;
import com.soplaocantabru.app.ui.RaceViews;
import com.soplaocantabru.app.ui.Ui;
import com.soplaocantabru.app.util.Format;
import com.soplaocantabru.app.util.WeatherClient;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** Ficha de la prueba: mapa, perfil, rutómetro, tiempo y descarga offline. */
public class RaceDetailActivity extends Activity {

    private static final int REQ_LOCATION = 220;
    private static final int REQ_NOTIF = 221;

    private Race race;
    private RouteTrack track;
    private MapView map;
    private ProfileView profile;
    private LinearLayout cpContainer;
    private LinearLayout weatherBox;
    private TextView weatherTitle;
    private TextView weatherDetail;
    private TextView startButton;
    private TextView offlineButton;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean pendingStart;
    private boolean forecastForEvent;
    private OfflineMaps.Job offlineJob;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        race = RaceLibrary.byId(this, getIntent().getStringExtra("race_id"));
        if (race == null) {
            finish();
            return;
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.bg));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        root.setPadding(p, p, p, Ui.dp(this, 28));
        scroll.addView(root);
        setContentView(scroll);

        // Cabecera
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = RaceViews.button(this, "‹", false);
        back.setTextSize(20);
        back.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setOnClickListener(v -> finish());
        top.addView(back);
        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setPadding(Ui.dp(this, 12), 0, 0, 0);
        TextView title = RaceViews.title(this, race.name, 22);
        titleBox.addView(title);
        TextView family = RaceViews.label(this, race.discipline.toUpperCase(Locale.getDefault())
                + " · SALIDA " + race.start);
        family.setTextColor(getColor(R.color.accent));
        family.setPadding(0, Ui.dp(this, 4), 0, 0);
        titleBox.addView(family);
        top.addView(titleBox);
        root.addView(top);

        // Cifras
        LinearLayout stats = new LinearLayout(this);
        stats.setBackgroundResource(R.drawable.bg_card);
        stats.setPadding(Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12));
        stats.addView(RaceViews.metric(this, Format.number(race.km, 1), "KILÓMETROS"));
        stats.addView(RaceViews.metric(this, "+" + Math.round(race.gain), "DESNIVEL D+"));
        stats.addView(RaceViews.metric(this, "-" + Math.round(race.loss), "DESNIVEL D-"));
        LinearLayout.LayoutParams statsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        statsLp.topMargin = Ui.dp(this, 14);
        root.addView(stats, statsLp);

        TextView blurb = RaceViews.body(this, race.blurb);
        blurb.setPadding(0, Ui.dp(this, 12), 0, 0);
        root.addView(blurb);

        if (race.estimated) {
            TextView warn = RaceViews.body(this,
                    "⚠ El rutómetro oficial de esta distancia aún no está publicado. "
                            + "Los puntos mostrados son orientativos y se actualizarán cuando la organización publique los cortes.");
            warn.setTextColor(0xFFEAB308);
            warn.setTextSize(11);
            warn.setPadding(0, Ui.dp(this, 10), 0, 0);
            root.addView(warn);
        }

        map = new MapView(this);
        LinearLayout.LayoutParams mapLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 210));
        mapLp.topMargin = Ui.dp(this, 14);
        root.addView(map, mapLp);

        profile = new ProfileView(this);
        LinearLayout.LayoutParams profLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 110));
        profLp.topMargin = Ui.dp(this, 10);
        root.addView(profile, profLp);

        TextView voiceTitle = RaceViews.label(this, "AVISOS DE VOZ CADA");
        voiceTitle.setTextColor(getColor(R.color.muted));
        root.addView(voiceTitle, gap(14));

        LinearLayout voiceRow = new LinearLayout(this);
        voiceRow.setOrientation(LinearLayout.HORIZONTAL);
        voiceRow.setPadding(0, Ui.dp(this, 7), 0, 0);
        buildVoiceChips(voiceRow);
        root.addView(voiceRow);

        startButton = RaceViews.button(this, "INICIAR PRUEBA · NAVEGACIÓN Y VOZ", true);
        startButton.setOnClickListener(v -> startRace());
        root.addView(startButton, gap(12));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        offlineButton = RaceViews.button(this, "DESCARGAR MAPA OFFLINE", false);
        offlineButton.setOnClickListener(v -> downloadOffline());
        actions.addView(offlineButton, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView share = RaceViews.button(this, "COMPARTIR TRACK", false);
        share.setOnClickListener(v -> shareTrack());
        LinearLayout.LayoutParams shareLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        shareLp.leftMargin = Ui.dp(this, 8);
        actions.addView(share, shareLp);
        root.addView(actions, gap(8));

        // Tiempo
        LinearLayout weather = RaceViews.card(this);
        weatherTitle = RaceViews.title(this, "PREVISIÓN DEL TIEMPO", 12);
        weatherTitle.setTextColor(getColor(R.color.muted));
        weatherTitle.setLetterSpacing(0.1f);
        weather.addView(weatherTitle);
        weatherDetail = RaceViews.body(this, "Consultando Open-Meteo…");
        weatherDetail.setPadding(0, Ui.dp(this, 6), 0, 0);
        weather.addView(weatherDetail);
        weatherBox = new LinearLayout(this);
        weatherBox.setOrientation(LinearLayout.VERTICAL);
        weatherBox.setPadding(0, Ui.dp(this, 6), 0, 0);
        weather.addView(weatherBox);
        root.addView(weather, gap(14));

        // Rutómetro
        TextView cpTitle = RaceViews.label(this, "RUTÓMETRO · CORTES Y AVITUALLAMIENTOS");
        cpTitle.setTextColor(getColor(R.color.muted));
        root.addView(cpTitle, gap(22));
        cpContainer = new LinearLayout(this);
        cpContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(cpContainer);

        TextView note = RaceViews.body(this,
                "Distancias, cortes y servicios según el rutómetro oficial 2027 de diezmildelsoplao.com. "
                        + "Los tiempos de paso son estimados con un ritmo de referencia ("
                        + (race.isBike() ? "15 km/h" : "5 km/h") + ").");
        note.setTextSize(10);
        note.setPadding(0, Ui.dp(this, 14), 0, 0);
        root.addView(note);

        buildCheckpoints(null);
        loadTrack();
    }

    private void loadTrack() {
        weatherDetail.setText("Cargando track…");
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
                    weatherDetail.setText("No se pudo cargar el track.");
                    return;
                }
                map.setOnline(App.get(this).onlineMaps());
                map.setRoute(track.polyline(3500));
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
                profile.setData(race, track);
                buildCheckpoints(track);
                fetchWeather();
            });
        }, "soplao-race-detail").start();
    }

    private void buildCheckpoints(RouteTrack t) {
        cpContainer.removeAllViews();
        for (Checkpoint c : race.checkpoints) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 9));

            TextView icon = RaceViews.title(this, c.icon(), 17);
            icon.setGravity(Gravity.CENTER);
            icon.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 28),
                    LinearLayout.LayoutParams.WRAP_CONTENT));
            row.addView(icon);

            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            TextView name = RaceViews.title(this, c.name, 13);
            info.addView(name);
            TextView types = RaceViews.body(this, c.typeLabel());
            types.setTextSize(9.5f);
            types.setPadding(0, Ui.dp(this, 2), 0, 0);
            info.addView(types);
            row.addView(info);

            LinearLayout right = new LinearLayout(this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.END);
            TextView km = RaceViews.title(this, Format.number(c.km, 1) + " km", 12);
            km.setGravity(Gravity.END);
            right.addView(km);
            if (t != null) {
                long eta = etaFor(c.km);
                TextView etaView = RaceViews.body(this, Format.time(eta));
                etaView.setTextSize(9.5f);
                etaView.setGravity(Gravity.END);
                etaView.setPadding(0, Ui.dp(this, 2), 0, 0);
                right.addView(etaView);
            }
            row.addView(right);

            if (c.isCutoff()) {
                TextView cut = RaceViews.pill(this, "CORTE " + c.cutoff,
                        0x26E5484D, 0xFFFF6B70);
                LinearLayout.LayoutParams cutLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                cutLp.leftMargin = Ui.dp(this, 8);
                row.addView(cut, cutLp);
            }
            cpContainer.addView(row);
            cpContainer.addView(RaceViews.divider(this));
        }
    }

    private long etaFor(double km) {
        double speed = race.isBike() ? 4.2 : 1.39;
        return departureMs() + (long) (km * 1000 / speed * 1000);
    }

    private long departureMs() {
        long now = System.currentTimeMillis();
        long event = eventDateMs();
        if (event > 0 && event > now - 12L * 3600 * 1000
                && event - now < 16L * 24 * 3600 * 1000) {
            forecastForEvent = true;
            return event;
        }
        forecastForEvent = false;
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, race.startMinutes() / 60);
        cal.set(Calendar.MINUTE, race.startMinutes() % 60);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() < System.currentTimeMillis() - 6 * 3600 * 1000L) {
            cal.add(Calendar.DAY_OF_MONTH, 1);
        }
        return cal.getTimeInMillis();
    }

    /** Fecha real de la prueba (2027-05-22) a la hora de salida. */
    private long eventDateMs() {
        String iso = RaceLibrary.eventDateIso();
        if (iso == null || iso.length() < 10) return 0;
        try {
            int y = Integer.parseInt(iso.substring(0, 4));
            int m = Integer.parseInt(iso.substring(5, 7));
            int d = Integer.parseInt(iso.substring(8, 10));
            Calendar cal = Calendar.getInstance();
            cal.clear();
            cal.set(y, m - 1, d, race.startMinutes() / 60, race.startMinutes() % 60, 0);
            return cal.getTimeInMillis();
        } catch (Exception e) {
            return 0;
        }
    }

    private void fetchWeather() {
        if (track == null) return;
        RoutePlan plan = new RoutePlan();
        plan.sport = race.isBike() ? "bike" : "run";
        int step = Math.max(1, track.size / 4000);
        for (int i = 0; i < track.size; i += step) {
            RoutePlan.Point pt = new RoutePlan.Point();
            pt.lat = track.lat[i];
            pt.lon = track.lon[i];
            pt.dist = track.dist[i];
            plan.points.add(pt);
        }
        if (plan.points.isEmpty()) return;
        RoutePlan.Point last = new RoutePlan.Point();
        last.lat = track.lat[track.size - 1];
        last.lon = track.lon[track.size - 1];
        last.dist = track.totalM;
        plan.points.add(last);
        plan.distanceM = track.totalM;
        double speed = race.isBike() ? 4.2 : 1.39;
        plan.durationS = track.totalM / speed;

        final long departure = departureMs();
        WeatherClient.fetchRouteForecast(this, plan, departure,
                forecast -> {
                    if (isFinishing()) return;
                    if (forecast.error != null || forecast.points.isEmpty()) {
                        weatherTitle.setText("PREVISIÓN DEL TIEMPO");
                        weatherDetail.setText(forecast.error == null
                                ? "Sin datos. Necesitas conexión para actualizar el pronóstico."
                                : forecast.error);
                        return;
                    }
                    weatherTitle.setText("PREVISIÓN DEL TIEMPO · " + race.name);
                    weatherTitle.setTextColor(forecast.rain
                            ? getColor(R.color.red) : getColor(R.color.green));
                    StringBuilder sb = new StringBuilder();
                    sb.append(forecast.rain ? "🌧️ Hay posibilidad de lluvia en la ruta."
                            : "☀️ Sin lluvia prevista durante la prueba.");
                    if (forecast.maxProbability > 0) {
                        sb.append(" Probabilidad máxima ").append(Math.round(forecast.maxProbability)).append("%.");
                    }
                    if (!forecastForEvent) {
                        sb.append(" Previsión de hoy a la hora de salida; el pronóstico de la prueba estará disponible en los 16 días previos.");
                    }
                    weatherDetail.setText(sb.toString());
                    weatherBox.removeAllViews();
                    for (WeatherClient.RoutePoint rp : forecast.points) {
                        LinearLayout row = new LinearLayout(this);
                        row.setGravity(Gravity.CENTER_VERTICAL);
                        row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
                        TextView left = RaceViews.body(this, Format.time(rp.etaMs) + " · km "
                                + Math.round(rp.km));
                        left.setTextSize(10);
                        left.setLayoutParams(new LinearLayout.LayoutParams(0,
                                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                        row.addView(left);
                        String desc = WeatherClient.icon(rp.code) + " "
                                + Math.round(rp.temperature) + "°C · "
                                + Math.round(rp.probability) + "%";
                        TextView right = RaceViews.body(this, desc);
                        right.setTextSize(10);
                        right.setTextColor(rp.rain ? getColor(R.color.red)
                                : getColor(R.color.text));
                        row.addView(right);
                        weatherBox.addView(row);
                    }
                });
    }

    private void buildVoiceChips(LinearLayout row) {
        row.removeAllViews();
        int current = App.get(this).voiceKmStep();
        int[] options = {0, 1, 2, 5, 10};
        for (int value : options) {
            String label = value == 0 ? "AUTO" : value + " km";
            TextView chip = Ui.chip(this, label, current == value, v -> {
                App.get(this).setVoiceKmStep(value);
                buildVoiceChips(row);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = Ui.dp(this, 4);
            row.addView(chip, lp);
        }
    }

    private void startRace() {
        if (track == null) {
            Toast.makeText(this, "Espera a que cargue el track", Toast.LENGTH_SHORT).show();
            return;
        }
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            pendingStart = true;
            List<String> perms = new ArrayList<>();
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
            perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
            if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS);
            requestPermissions(perms.toArray(new String[0]), REQ_LOCATION);
            return;
        }
        Intent i = new Intent(this, RaceActivity.class);
        i.putExtra("race_id", race.id);
        startActivity(i);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_LOCATION) return;
        boolean granted = false;
        for (int i = 0; i < permissions.length && i < grantResults.length; i++) {
            if (grantResults[i] == PackageManager.PERMISSION_GRANTED
                    && Manifest.permission.ACCESS_FINE_LOCATION.equals(permissions[i])) {
                granted = true;
            }
        }
        if (granted && pendingStart) {
            pendingStart = false;
            startRace();
        } else if (pendingStart) {
            pendingStart = false;
            new AlertDialog.Builder(this)
                    .setTitle("Permiso necesario")
                    .setMessage("Sin ubicación no se puede navegar ni grabar la ruta. "
                            + "Actívalo en Ajustes › Permisos.")
                    .setPositiveButton("ABRIR AJUSTES", (d, w) -> startActivity(
                            new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.parse("package:" + getPackageName()))))
                    .setNegativeButton("CANCELAR", null)
                    .show();
        }
    }

    private void downloadOffline() {
        if (track == null) return;
        if (offlineJob != null) {
            offlineJob.cancel();
            offlineJob = null;
            offlineButton.setText("DESCARGAR MAPA OFFLINE");
            return;
        }
        RoutePlan plan = new RoutePlan();
        plan.sport = race.isBike() ? "bike" : "run";
        for (int i = 0; i < track.size; i += Math.max(1, track.size / 3000)) {
            RoutePlan.Point pt = new RoutePlan.Point();
            pt.lat = track.lat[i];
            pt.lon = track.lon[i];
            pt.dist = track.dist[i];
            plan.points.add(pt);
        }
        OfflineMaps.Region region = OfflineMaps.planRoute(plan, 12, 15, 3.0);
        region.name = race.name + " · " + race.id;

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Descargando mapa offline")
                .setMessage("Preparando…")
                .setNegativeButton("CANCELAR", (d, w) -> {
                    if (offlineJob != null) offlineJob.cancel();
                })
                .setCancelable(false)
                .create();
        dialog.show();

        offlineButton.setText("CANCELAR DESCARGA");
        offlineJob = OfflineMaps.download(this, region, new OfflineMaps.Callback() {
            @Override
            public void onProgress(int done, int total, int failed) {
                int pct = total == 0 ? 0 : (int) (done * 100L / total);
                dialog.setMessage(pct + "% · " + done + " de " + total + " teselas"
                        + (failed > 0 ? "\n" + failed + " fallidas" : "")
                        + "\n\nGuarda el móvil con la app abierta unos minutos.");
            }

            @Override
            public void onFinished(boolean ok, String message, OfflineMaps.Region r) {
                offlineJob = null;
                offlineButton.setText("DESCARGAR MAPA OFFLINE");
                if (!isFinishing()) {
                    dialog.dismiss();
                    Toast.makeText(RaceDetailActivity.this, message, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void shareTrack() {
        try {
            File dir = new File(getCacheDir(), "shared");
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, "soplao-" + race.id + ".gpx");
            try (InputStream in = getAssets().open(race.track);
                 FileOutputStream fos = new FileOutputStream(out)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
            }
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/gpx+xml");
            intent.putExtra(Intent.EXTRA_STREAM, FileContentProvider.uriForPath("shared/" + out.getName()));
            intent.putExtra(Intent.EXTRA_SUBJECT, race.name + " · Soplao Cántabru");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Compartir track oficial"));
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo compartir el track", Toast.LENGTH_SHORT).show();
        }
    }

    private LinearLayout.LayoutParams gap(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, dp);
        return lp;
    }

    @Override
    protected void onDestroy() {
        if (offlineJob != null) offlineJob.cancel();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
