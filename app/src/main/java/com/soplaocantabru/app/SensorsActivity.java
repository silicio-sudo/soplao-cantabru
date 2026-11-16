package com.soplaocantabru.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import com.soplaocantabru.app.sensors.BleSensors;
import com.soplaocantabru.app.sensors.SensorKind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SensorsActivity extends Activity {

    private static final int REQ_BLE = 71;
    private static final long SCAN_MS = 9000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, ScanResult> matched = new LinkedHashMap<>();
    private final Map<String, ScanResult> nearby = new LinkedHashMap<>();

    private TextView hrStatus;
    private TextView cscStatus;
    private TextView powerStatus;
    private TextView hrClear;
    private TextView cscClear;
    private TextView powerClear;
    private TextView hrScan;
    private TextView cscScan;
    private TextView powerScan;

    private SensorKind pendingKind;
    private SensorKind scanningKind;
    private BluetoothLeScanner scanner;
    private ScanCallback scanCallback;
    private TextView scanningButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sensors);

        hrStatus = findViewById(R.id.hr_status);
        cscStatus = findViewById(R.id.csc_status);
        powerStatus = findViewById(R.id.power_status);
        hrClear = findViewById(R.id.hr_clear);
        cscClear = findViewById(R.id.csc_clear);
        powerClear = findViewById(R.id.power_clear);
        hrScan = findViewById(R.id.hr_scan);
        cscScan = findViewById(R.id.csc_scan);
        powerScan = findViewById(R.id.power_scan);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        hrScan.setOnClickListener(v -> requestScan(SensorKind.HEART_RATE));
        cscScan.setOnClickListener(v -> requestScan(SensorKind.CADENCE));
        powerScan.setOnClickListener(v -> requestScan(SensorKind.POWER));
        hrClear.setOnClickListener(v -> clearSensor(SensorKind.HEART_RATE));
        cscClear.setOnClickListener(v -> clearSensor(SensorKind.CADENCE));
        powerClear.setOnClickListener(v -> clearSensor(SensorKind.POWER));

        refresh();
    }

    private void refresh() {
        bindStatus(SensorKind.HEART_RATE, hrStatus, hrClear);
        bindStatus(SensorKind.CADENCE, cscStatus, cscClear);
        bindStatus(SensorKind.POWER, powerStatus, powerClear);
    }

    private void bindStatus(SensorKind kind, TextView status, TextView clear) {
        String address = BleSensors.address(this, kind);
        if (address == null || address.isEmpty()) {
            status.setText("No configurado");
            status.setTextColor(getColor(R.color.muted));
            clear.setVisibility(View.GONE);
            return;
        }
        String name = BleSensors.name(this, kind);
        if (name == null || name.isEmpty()) name = "Sensor";
        status.setText(name + "\n" + address);
        status.setTextColor(getColor(R.color.text));
        clear.setVisibility(View.VISIBLE);
    }

    private void clearSensor(SensorKind kind) {
        BleSensors.clear(this, kind);
        refresh();
        Toast.makeText(this, "Sensor eliminado", Toast.LENGTH_SHORT).show();
    }

    private void requestScan(SensorKind kind) {
        pendingKind = kind;
        List<String> missing = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                    != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.BLUETOOTH_SCAN);
            }
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
        } else if (Build.VERSION.SDK_INT >= 23
                && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }

        if (missing.isEmpty()) {
            startScan(kind);
        } else {
            requestPermissions(missing.toArray(new String[0]), REQ_BLE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_BLE) return;
        boolean granted = grantResults.length > 0;
        for (int result : grantResults) {
            if (result != PackageManager.PERMISSION_GRANTED) granted = false;
        }
        if (granted && pendingKind != null) {
            startScan(pendingKind);
        } else {
            Toast.makeText(this, "Sin permiso Bluetooth no se pueden buscar sensores",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void startScan(SensorKind kind) {
        stopScan();
        BluetoothManager manager =
                (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) {
            Toast.makeText(this, "Este dispositivo no tiene Bluetooth", Toast.LENGTH_LONG).show();
            return;
        }
        if (!adapter.isEnabled()) {
            Toast.makeText(this, "Activa el Bluetooth para buscar sensores", Toast.LENGTH_LONG).show();
            return;
        }
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            Toast.makeText(this, "No se pudo iniciar el escáner Bluetooth", Toast.LENGTH_LONG).show();
            return;
        }

        matched.clear();
        nearby.clear();
        scanningKind = kind;
        scanningButton = buttonFor(kind);
        if (scanningButton != null) {
            scanningButton.setText("BUSCANDO...");
            scanningButton.setAlpha(0.6f);
        }

        scanCallback = new ScanCallback() {
            @Override
            public void onScanResult(int callbackType, ScanResult result) {
                if (result == null || result.getDevice() == null) return;
                String address = result.getDevice().getAddress();
                boolean match = false;
                if (result.getScanRecord() != null
                        && result.getScanRecord().getServiceUuids() != null) {
                    for (android.os.ParcelUuid uuid : result.getScanRecord().getServiceUuids()) {
                        if (kind.service.equals(uuid.getUuid())) {
                            match = true;
                            break;
                        }
                    }
                }
                if (match) matched.put(address, result);
                else nearby.put(address, result);
            }

            @Override
            public void onScanFailed(int errorCode) {
                stopScan();
                Toast.makeText(SensorsActivity.this,
                        "Error al buscar sensores (" + errorCode + ")", Toast.LENGTH_LONG).show();
            }
        };

        try {
            ScanSettings settings = new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build();
            scanner.startScan(null, settings, scanCallback);
        } catch (SecurityException e) {
            stopScan();
            Toast.makeText(this, "Permiso Bluetooth denegado", Toast.LENGTH_LONG).show();
            return;
        } catch (Exception e) {
            stopScan();
            Toast.makeText(this, "No se pudo iniciar la búsqueda", Toast.LENGTH_LONG).show();
            return;
        }

        handler.postDelayed(this::finishScan, SCAN_MS);
    }

    private void finishScan() {
        SensorKind kind = scanningKind;
        boolean usedFallback = matched.isEmpty();
        Map<String, ScanResult> source = usedFallback ? nearby : matched;
        List<ScanResult> results = new ArrayList<>(source.values());
        results.sort(Comparator.comparingInt(ScanResult::getRssi).reversed());
        stopScan();
        if (kind == null) return;

        if (results.isEmpty()) {
            Toast.makeText(this, "No se encontraron sensores. Acércalos y vuelve a intentarlo.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        final List<ScanResult> finalResults = results;
        String[] items = new String[results.size()];
        for (int i = 0; i < results.size(); i++) {
            ScanResult result = results.get(i);
            String name = null;
            try {
                name = result.getDevice().getName();
            } catch (SecurityException ignored) {
            }
            if (name == null || name.trim().isEmpty()) name = "Dispositivo sin nombre";
            items[i] = name + "\n" + result.getDevice().getAddress()
                    + "  ·  " + result.getRssi() + " dBm";
        }

        String title = usedFallback
                ? "Dispositivos cercanos"
                : "Elige " + kind.label.toLowerCase();
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(items, (dialog, which) -> select(kind, finalResults.get(which)))
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void select(SensorKind kind, ScanResult result) {
        String address = result.getDevice().getAddress();
        String name = null;
        try {
            name = result.getDevice().getName();
        } catch (SecurityException ignored) {
        }
        if (name == null || name.trim().isEmpty()) name = "Sensor " + kind.label.toLowerCase();
        BleSensors.save(this, kind, address, name);
        refresh();
        Toast.makeText(this,
                "Guardado. Se conectará al empezar a grabar.", Toast.LENGTH_LONG).show();
    }

    private TextView buttonFor(SensorKind kind) {
        if (kind == SensorKind.HEART_RATE) return hrScan;
        if (kind == SensorKind.CADENCE) return cscScan;
        return powerScan;
    }

    private void stopScan() {
        handler.removeCallbacksAndMessages(null);
        if (scanCallback != null && scanner != null) {
            try {
                scanner.stopScan(scanCallback);
            } catch (Exception ignored) {
            }
        }
        scanCallback = null;
        if (scanningButton != null) {
            scanningButton.setText("BUSCAR");
            scanningButton.setAlpha(1f);
            scanningButton = null;
        }
        scanningKind = null;
    }

    @Override
    protected void onDestroy() {
        stopScan();
        super.onDestroy();
    }
}
