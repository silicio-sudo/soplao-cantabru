package com.soplaocantabru.app.map;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.soplaocantabru.app.R;
import com.soplaocantabru.app.ui.Ui;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Pantalla para descargar zonas de mapa y usarlas sin cobertura.
 */
public class OfflineMapsActivity extends Activity implements LocationListener {

    private static final int REQ_LOCATION = 71;

    private MapView map;
    private TextView estimate;
    private TextView status;
    private TextView downloadButton;
    private TextView zonesButton;
    private ProgressBar progress;
    private LinearLayout radiusChips;
    private LinearLayout zoomChips;
    private View offlinePanel;

    private final int[] radiusOptions = {3, 5, 10, 20};
    private final int[][] zoomOptions = {{12, 14}, {12, 15}, {12, 16}};
    private final String[] zoomLabels = {"Calles", "Detalle", "Máximo"};

    private int radiusKm = 5;
    private int minZoom = 12;
    private int maxZoom = 15;
    private boolean downloading;
    private boolean waitingFix;
    private OfflineMaps.Job job;
    private double initialLat = 40.4168;
    private double initialLon = -3.7038;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable estimateTask = this::updateEstimate;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_offline_maps);

        map = findViewById(R.id.offline_map);
        estimate = findViewById(R.id.offline_estimate);
        status = findViewById(R.id.offline_status);
        downloadButton = findViewById(R.id.btn_offline_download);
        zonesButton = findViewById(R.id.btn_offline_zones);
        progress = findViewById(R.id.offline_progress);
        radiusChips = findViewById(R.id.offline_radius_chips);
        zoomChips = findViewById(R.id.offline_zoom_chips);
        offlinePanel = findViewById(R.id.offline_panel);

        map.setOnline(true);
        map.setCrosshair(true);
        map.setOnMapChangeListener((lat, lon, zoom) -> {
            handler.removeCallbacks(estimateTask);
            handler.postDelayed(estimateTask, 250);
        });

        findViewById(R.id.btn_back).setOnClickListener(v -> onBackPressed());
        findViewById(R.id.btn_offline_center).setOnClickListener(v -> goToMyLocation());
        downloadButton.setOnClickListener(v -> startDownload());
        zonesButton.setOnClickListener(v -> showZones());

        rebuildChips();

        Location last = lastKnownLocation();
        if (last != null) {
            initialLat = last.getLatitude();
            initialLon = last.getLongitude();
        }
        map.setCenter(initialLat, initialLon, 12);
        refreshZonesButton();
        updateEstimate();
        offlinePanel.post(() -> {
            map.setCrosshairInset(offlinePanel.getHeight());
            map.setCenter(initialLat, initialLon, map.zoomLevel());
        });
    }

    private void rebuildChips() {
        radiusChips.removeAllViews();
        for (int option : radiusOptions) {
            radiusChips.addView(Ui.chip(this, option + " km", option == radiusKm, v -> {
                radiusKm = option;
                rebuildChips();
                updateEstimate();
            }));
        }
        zoomChips.removeAllViews();
        for (int i = 0; i < zoomOptions.length; i++) {
            final int index = i;
            boolean selected = minZoom == zoomOptions[i][0] && maxZoom == zoomOptions[i][1];
            String label = zoomLabels[i] + " · z" + zoomOptions[i][0] + "-" + zoomOptions[i][1];
            zoomChips.addView(Ui.chip(this, label, selected, v -> {
                minZoom = zoomOptions[index][0];
                maxZoom = zoomOptions[index][1];
                rebuildChips();
                updateEstimate();
            }));
        }
    }

    private void updateEstimate() {
        if (downloading) return;
        OfflineMaps.Region region = OfflineMaps.planRadius(
                map.crosshairLat(), map.crosshairLon(), radiusKm, minZoom, maxZoom);
        int tiles = OfflineMaps.tileCount(region);
        if (tiles > OfflineMaps.MAX_TILES) {
            estimate.setText("≈ " + tiles + " teselas · zona demasiado grande");
            estimate.setTextColor(getColor(R.color.red));
            status.setText("Reduce el radio o el nivel de detalle.");
        } else {
            estimate.setText("≈ " + tiles + " teselas · "
                    + OfflineMaps.formatBytes(OfflineMaps.estimateBytes(tiles)));
            estimate.setTextColor(getColor(R.color.accent));
            status.setText("Se guardará la zona marcada con la cruz.");
        }
        refreshZonesButton();
    }

    private void refreshZonesButton() {
        int count = OfflineMaps.regions(this).size();
        zonesButton.setText(count == 0 ? "ZONAS" : "ZONAS (" + count + ")");
    }

    private void startDownload() {
        if (downloading) return;
        OfflineMaps.Region region = OfflineMaps.planRadius(
                map.crosshairLat(), map.crosshairLon(), radiusKm, minZoom, maxZoom);
        int tiles = OfflineMaps.tileCount(region);
        if (tiles > OfflineMaps.MAX_TILES) {
            new AlertDialog.Builder(this)
                    .setTitle("Zona demasiado grande")
                    .setMessage("Esta zona necesita unas " + tiles + " teselas (máximo "
                            + OfflineMaps.MAX_TILES + "). Reduce el radio o baja el detalle.")
                    .setPositiveButton("ENTENDIDO", null)
                    .show();
            return;
        }
        if (tiles == 0) {
            Toast.makeText(this, "Mueve el mapa a una zona con calles", Toast.LENGTH_SHORT).show();
            return;
        }

        EditText name = new EditText(this);
        name.setText("Zona " + new SimpleDateFormat("d MMM HH:mm", Locale.getDefault())
                .format(new Date()));
        name.setTextColor(getColor(R.color.text));
        name.setHintTextColor(getColor(R.color.muted2));
        name.setSingleLine(true);
        name.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        new AlertDialog.Builder(this)
                .setTitle("Descargar " + tiles + " teselas")
                .setMessage("Ocupará aproximadamente "
                        + OfflineMaps.formatBytes(OfflineMaps.estimateBytes(tiles))
                        + ". Mantén la app abierta hasta que termine la descarga.")
                .setView(name)
                .setPositiveButton("DESCARGAR", (d, w) -> {
                    String value = name.getText().toString().trim();
                    region.name = value.isEmpty() ? "Zona" : value;
                    downloadRegion(region);
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void downloadRegion(OfflineMaps.Region region) {
        downloading = true;
        downloadButton.setAlpha(0.55f);
        downloadButton.setEnabled(false);
        zonesButton.setAlpha(0.55f);
        zonesButton.setEnabled(false);
        progress.setVisibility(View.VISIBLE);
        progress.setProgress(0);
        status.setText("Preparando la descarga…");
        job = OfflineMaps.download(this, region, new OfflineMaps.Callback() {
            @Override
            public void onProgress(int done, int total, int failed) {
                if (isFinishing() || isDestroyed()) return;
                int percent = total <= 0 ? 0 : (int) (done * 100L / total);
                progress.setProgress(percent);
                String extra = failed > 0 ? " · " + failed + " fallidas" : "";
                status.setText("Descargando… " + done + "/" + total + extra);
            }

            @Override
            public void onFinished(boolean ok, String message, OfflineMaps.Region finished) {
                if (isFinishing() || isDestroyed()) return;
                downloading = false;
                job = null;
                progress.setVisibility(View.GONE);
                downloadButton.setAlpha(1f);
                downloadButton.setEnabled(true);
                zonesButton.setAlpha(1f);
                zonesButton.setEnabled(true);
                if (ok) {
                    status.setText(message + " " + OfflineMaps.formatBytes(finished.bytes)
                            + " · " + finished.tiles + " teselas");
                    Toast.makeText(OfflineMapsActivity.this, message, Toast.LENGTH_LONG).show();
                } else {
                    status.setText(message);
                    Toast.makeText(OfflineMapsActivity.this, message, Toast.LENGTH_LONG).show();
                }
                refreshZonesButton();
                updateEstimate();
            }
        });
    }

    private void showZones() {
        List<OfflineMaps.Region> regions = OfflineMaps.regions(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 4));

        if (regions.isEmpty()) {
            TextView empty = Ui.text(this, "Todavía no hay zonas descargadas.", 12,
                    getColor(R.color.muted), false);
            content.addView(empty);
        } else {
            for (OfflineMaps.Region region : regions) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setBackgroundResource(R.drawable.bg_card);
                row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                        Ui.dp(this, 10), Ui.dp(this, 10));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = Ui.dp(this, 8);
                row.setLayoutParams(lp);

                TextView name = Ui.text(this, region.name, 13,
                        getColor(R.color.text), true);
                row.addView(name);

                String date = new SimpleDateFormat("d MMM yyyy · HH:mm", Locale.getDefault())
                        .format(new Date(region.createdMs));
                TextView meta = Ui.text(this, region.tiles + " teselas · "
                                + OfflineMaps.formatBytes(region.bytes) + " · " + date,
                        10, getColor(R.color.muted), false);
                meta.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 6));
                row.addView(meta);

                TextView delete = Ui.text(this, "BORRAR ESTA ZONA", 10,
                        getColor(R.color.red), true);
                delete.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 2));
                delete.setOnClickListener(v -> confirmDelete(region));
                row.addView(delete);
                content.addView(row);
            }

            TextView total = Ui.text(this, "Total en el móvil: "
                            + OfflineMaps.formatBytes(TileCache.offlineBytes(this))
                            + " · " + TileCache.offlineTileCount(this) + " teselas",
                    10, getColor(R.color.muted2), false);
            total.setGravity(Gravity.CENTER);
            total.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 10));
            content.addView(total);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        scroll.setPadding(0, 0, 0, 0);
        scroll.getLayoutParams();

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle("Zonas descargadas")
                .setView(scroll)
                .setPositiveButton("CERRAR", null);
        if (!regions.isEmpty()) {
            builder.setNegativeButton("BORRAR TODO", (d, w) -> confirmClearAll());
        }
        builder.show();
    }

    private void confirmDelete(OfflineMaps.Region region) {
        new AlertDialog.Builder(this)
                .setTitle("¿Borrar \"" + region.name + "\"?")
                .setMessage("Se eliminarán las teselas de esta zona que no usen otras zonas.")
                .setPositiveButton("BORRAR", (d, w) -> {
                    OfflineMaps.deleteRegion(this, region);
                    refreshZonesButton();
                    updateEstimate();
                    Toast.makeText(this, "Zona borrada", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void confirmClearAll() {
        new AlertDialog.Builder(this)
                .setTitle("¿Borrar todos los mapas?")
                .setMessage("Se eliminarán todas las zonas descargadas. Los mapas se volverán a descargar cuando tengas internet.")
                .setPositiveButton("BORRAR TODO", (d, w) -> {
                    OfflineMaps.clearAll(this);
                    refreshZonesButton();
                    updateEstimate();
                    Toast.makeText(this, "Mapas offline borrados", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void goToMyLocation() {
        if (!hasLocationPermission()) {
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, REQ_LOCATION);
            return;
        }
        Location last = lastKnownLocation();
        if (last != null) {
            map.setCenter(last.getLatitude(), last.getLongitude(), 13);
            return;
        }
        waitingFix = true;
        status.setText("Buscando señal GPS…");
        startFixUpdates();
    }

    @SuppressWarnings("MissingPermission")
    private void startFixUpdates() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this,
                    Looper.getMainLooper());
            lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000, 0, this,
                    Looper.getMainLooper());
        } catch (Exception e) {
            status.setText("No se pudo activar el GPS.");
        }
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressWarnings("MissingPermission")
    private Location lastKnownLocation() {
        if (!hasLocationPermission()) return null;
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            Location best = null;
            for (String provider : new String[]{LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER}) {
                Location l = lm.getLastKnownLocation(provider);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_LOCATION) return;
        if (hasLocationPermission()) goToMyLocation();
        else Toast.makeText(this, "Sin permiso de ubicación no puedo centrar el mapa",
                Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onLocationChanged(Location location) {
        if (!waitingFix) return;
        waitingFix = false;
        stopLocation();
        map.setCenter(location.getLatitude(), location.getLongitude(), 13);
        updateEstimate();
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
    }

    @Override
    public void onProviderEnabled(String provider) {
    }

    @Override
    public void onProviderDisabled(String provider) {
    }

    private void stopLocation() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            lm.removeUpdates(this);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onBackPressed() {
        if (downloading) {
            new AlertDialog.Builder(this)
                    .setTitle("Descarga en curso")
                    .setMessage("Si sales ahora la descarga puede detenerse. Mantén la app abierta hasta que termine.")
                    .setPositiveButton("SALIR", (d, w) -> finish())
                    .setNegativeButton("SEGUIR AQUÍ", null)
                    .show();
        } else {
            finish();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (waitingFix) startFixUpdates();
    }

    @Override
    protected void onPause() {
        stopLocation();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        stopLocation();
        super.onDestroy();
    }
}
