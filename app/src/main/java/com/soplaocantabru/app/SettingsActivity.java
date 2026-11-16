package com.soplaocantabru.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.soplaocantabru.app.io.BackupManager;
import com.soplaocantabru.app.io.CloudBackup;
import com.soplaocantabru.app.tracking.TrackingService;
import com.soplaocantabru.app.util.Format;

public class SettingsActivity extends Activity {

    private static final int REQ_TREE = 41;
    private static final int REQ_RESTORE = 42;

    private EditText weight;
    private EditText wheel;
    private Switch autoPause;
    private Switch maps;
    private Switch voice;
    private Switch cloud;
    private TextView cloudFolder;
    private TextView cloudStatus;
    private TextView cloudClear;
    private TextView cloudSync;
    private TextView cloudRestore;
    private boolean updatingCloud;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        weight = findViewById(R.id.weight_input);
        wheel = findViewById(R.id.wheel_input);
        autoPause = findViewById(R.id.switch_autopause);
        maps = findViewById(R.id.switch_maps);
        voice = findViewById(R.id.switch_voice);
        cloud = findViewById(R.id.switch_cloud);
        cloudFolder = findViewById(R.id.cloud_folder);
        cloudStatus = findViewById(R.id.cloud_status);
        cloudClear = findViewById(R.id.btn_cloud_clear);
        cloudSync = findViewById(R.id.btn_cloud_sync);
        cloudRestore = findViewById(R.id.btn_cloud_restore);

        bindSettingsFields();

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_save).setOnClickListener(v -> save());
        findViewById(R.id.btn_sensors).setOnClickListener(v ->
                startActivity(new Intent(this, SensorsActivity.class)));

        findViewById(R.id.btn_cloud_choose).setOnClickListener(v -> chooseFolder());
        cloudClear.setOnClickListener(v -> confirmClearFolder());
        cloudSync.setOnClickListener(v -> syncAll());
        cloudRestore.setOnClickListener(v -> pickRestore());
        cloud.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingCloud) return;
            CloudBackup.setEnabled(this, isChecked);
            refreshCloud();
            if (isChecked) sync(false, true);
        });
        refreshCloud();
    }

    private void bindSettingsFields() {
        App app = App.get(this);
        weight.setText(String.valueOf(app.weightKg()).replace(".0", ""));
        wheel.setText(String.valueOf(app.wheelCircumferenceMm()));
        autoPause.setChecked(app.autoPause());
        maps.setChecked(app.onlineMaps());
        voice.setChecked(app.voiceEnabled());
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshCloud();
    }

    private void chooseFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_TREE);
        } catch (Exception e) {
            Toast.makeText(this, "No hay ninguna app de archivos instalada",
                    Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        if (requestCode == REQ_TREE) {
            Uri tree = data.getData();
            CloudBackup.setFolder(this, tree, data.getFlags());
            refreshCloud();
            new AlertDialog.Builder(this)
                    .setTitle("Carpeta lista")
                    .setMessage("¿Quieres copiar también los GPX de las rutas que ya tenías? " +
                            "La copia completa se guardará de todos modos.")
                    .setPositiveButton("COPIAR TODAS", (d, w) -> sync(true, false))
                    .setNegativeButton("SOLO NUEVAS", (d, w) -> {
                        App.get(this).db().markAllCloud(System.currentTimeMillis());
                        refreshCloud();
                        if (CloudBackup.enabled(this)) {
                            CloudBackup.syncAsync(this, false, true, r -> {
                                if (!isFinishing() && !isDestroyed()) refreshCloud();
                            });
                        }
                    })
                    .show();
        } else if (requestCode == REQ_RESTORE) {
            confirmRestore(data.getData());
        }
    }

    private void pickRestore() {
        if (TrackingService.running) {
            Toast.makeText(this, "Termina la grabación antes de restaurar",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/gzip", "application/x-gzip", "application/json",
                "application/octet-stream", "text/plain"
        });
        try {
            startActivityForResult(intent, REQ_RESTORE);
        } catch (Exception e) {
            Toast.makeText(this, "No hay ninguna app de archivos instalada",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmRestore(Uri uri) {
        new AlertDialog.Builder(this)
                .setTitle("¿Restaurar copia completa?")
                .setMessage("Se borrarán todas las rutas, bicis, tareas y segmentos actuales " +
                        "y se sustituirán por los de la copia. Esta acción no se puede deshacer.")
                .setPositiveButton("RESTAURAR", (d, w) -> doRestore(uri))
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void doRestore(Uri uri) {
        if (TrackingService.running) {
            Toast.makeText(this, "Termina la grabación antes de restaurar",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        cloudRestore.setEnabled(false);
        cloudRestore.setAlpha(0.5f);
        cloudStatus.setText("Restaurando copia completa…");
        BackupManager.restoreAsync(this, uri, result -> {
            if (isFinishing() || isDestroyed()) return;
            cloudRestore.setEnabled(true);
            cloudRestore.setAlpha(1f);
            if (!result.ok) {
                refreshCloud();
                Toast.makeText(this, "No se pudo restaurar: " + result.error,
                        Toast.LENGTH_LONG).show();
                return;
            }
            bindSettingsFields();
            refreshCloud();
            Toast.makeText(this, "Restauradas " + result.activities + " rutas · "
                            + result.bikes + " bicis · " + result.segments + " segmentos",
                    Toast.LENGTH_LONG).show();
            if (CloudBackup.enabled(this)) {
                CloudBackup.syncAsync(this, false, true, r -> {
                    if (!isFinishing() && !isDestroyed()) refreshCloud();
                });
            }
        });
    }

    private void confirmClearFolder() {
        new AlertDialog.Builder(this)
                .setTitle("¿Quitar la carpeta?")
                .setMessage("Se dejarán de copiar rutas nuevas. Los archivos que ya estén en la nube no se borran.")
                .setPositiveButton("QUITAR", (d, w) -> {
                    CloudBackup.clearFolder(this);
                    refreshCloud();
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void syncAll() {
        if (!CloudBackup.hasFolder(this)) {
            Toast.makeText(this, "Elige primero una carpeta", Toast.LENGTH_SHORT).show();
            return;
        }
        sync(true, false);
    }

    private void sync(boolean all, boolean silent) {
        if (!CloudBackup.enabled(this)) {
            if (!silent) {
                Toast.makeText(this, "Activa la copia automática para sincronizar",
                        Toast.LENGTH_SHORT).show();
            }
            return;
        }
        cloudSync.setEnabled(false);
        cloudSync.setAlpha(0.5f);
        cloudStatus.setText("Copiando rutas y copia completa…");
        final boolean forceFull = !silent;
        CloudBackup.syncAsync(this, all, forceFull, result -> {
            if (isFinishing() || isDestroyed()) return;
            refreshCloud();
            if (result.error != null && !result.error.isEmpty()) {
                String prefix = result.copied > 0 ? "Copiadas " + result.copied + " rutas · " : "";
                Toast.makeText(this, prefix + result.error, Toast.LENGTH_LONG).show();
            } else if (!silent) {
                String message;
                if (result.copied > 0 && result.fullWritten) {
                    message = "Copiadas " + result.copied + " rutas y copia completa";
                } else if (result.copied > 0) {
                    message = "Copiadas " + result.copied + " rutas";
                } else if (result.fullWritten) {
                    message = "Copia completa actualizada";
                } else {
                    message = "No hay cambios que copiar";
                }
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void refreshCloud() {
        if (cloudFolder == null) return;
        boolean hasFolder = CloudBackup.hasFolder(this);
        boolean on = CloudBackup.enabled(this);

        cloudFolder.setText(hasFolder ? CloudBackup.folderLabel(this) : "Sin carpeta elegida");
        cloudFolder.setTextColor(getColor(hasFolder ? R.color.text : R.color.muted2));
        cloudClear.setVisibility(hasFolder ? View.VISIBLE : View.GONE);

        updatingCloud = true;
        cloud.setChecked(on);
        cloud.setEnabled(hasFolder);
        updatingCloud = false;

        cloudSync.setEnabled(hasFolder);
        cloudSync.setAlpha(hasFolder ? 1f : 0.4f);

        if (!hasFolder) {
            cloudStatus.setText("Las rutas se quedan solo en el móvil.");
            return;
        }
        StringBuilder sb = new StringBuilder();
        int pending = CloudBackup.pendingCount(this);
        if (pending == 0) {
            sb.append("Todas las rutas están copiadas.");
        } else if (pending == 1) {
            sb.append("1 ruta pendiente de copiar.");
        } else {
            sb.append(pending).append(" rutas pendientes de copiar.");
        }
        long last = CloudBackup.lastSyncMs(this);
        if (last > 0) {
            sb.append(" Última copia: ").append(Format.date(last)).append('.');
        }
        long lastFull = CloudBackup.lastFullMs(this);
        sb.append('\n').append("Copia completa: ")
                .append(lastFull > 0 ? Format.date(lastFull) : "pendiente");
        String error = CloudBackup.lastError(this);
        if (error != null && !error.isEmpty()) {
            sb.append('\n').append(error);
        }
        cloudStatus.setText(sb.toString());
    }

    private void save() {
        String raw = weight.getText().toString().trim().replace(',', '.');
        float kg;
        try {
            kg = Float.parseFloat(raw);
        } catch (Exception e) {
            Toast.makeText(this, "Introduce un peso válido", Toast.LENGTH_SHORT).show();
            return;
        }
        if (kg < 30 || kg > 250) {
            Toast.makeText(this, "El peso debe estar entre 30 y 250 kg", Toast.LENGTH_SHORT).show();
            return;
        }
        int wheelMm;
        try {
            wheelMm = Integer.parseInt(wheel.getText().toString().trim());
        } catch (Exception e) {
            Toast.makeText(this, "Introduce un perímetro de rueda válido", Toast.LENGTH_SHORT).show();
            return;
        }
        if (wheelMm < 1000 || wheelMm > 3000) {
            Toast.makeText(this, "El perímetro debe estar entre 1000 y 3000 mm", Toast.LENGTH_SHORT).show();
            return;
        }
        App app = App.get(this);
        app.setWeightKg(kg);
        app.setWheelCircumferenceMm(wheelMm);
        app.setAutoPause(autoPause.isChecked());
        app.setOnlineMaps(maps.isChecked());
        app.setVoiceEnabled(voice.isChecked());
        app.setCloudDirty(true);
        Toast.makeText(this, "Ajustes guardados", Toast.LENGTH_SHORT).show();
        finish();
    }
}
