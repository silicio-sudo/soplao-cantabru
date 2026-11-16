package com.soplaocantabru.app.sensors;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.soplaocantabru.app.App;

import java.util.EnumMap;
import java.util.Map;

/**
 * Conexión con sensores BLE estándar: pulsómetro (0x180D), cadencia/velocidad
 * (0x1816) y potenciómetro (0x1818).
 */
public class BleSensors {

    private static final String TAG = "Soplao CántabruBLE";
    private static final int MAX_RETRIES = 4;

    private final Context context;
    private final SensorHub hub;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<SensorKind, Link> links = new EnumMap<>(SensorKind.class);
    private boolean started;

    public BleSensors(Context context, SensorHub hub) {
        this.context = context.getApplicationContext();
        this.hub = hub;
    }

    public void start() {
        if (started) return;
        started = true;
        for (SensorKind kind : SensorKind.values()) {
            String address = address(context, kind);
            if (address == null || address.isEmpty()) continue;
            Link link = new Link(kind, address);
            links.put(kind, link);
            link.connect();
        }
    }

    public void stop() {
        started = false;
        handler.removeCallbacksAndMessages(null);
        for (Link link : links.values()) link.close();
        links.clear();
    }

    public static boolean hasConfiguredSensors(Context context) {
        for (SensorKind kind : SensorKind.values()) {
            String address = address(context, kind);
            if (address != null && !address.isEmpty()) return true;
        }
        return false;
    }

    public static String address(Context context, SensorKind kind) {
        return prefs(context).getString("sensor_" + kind.key + "_address", "");
    }

    public static String name(Context context, SensorKind kind) {
        return prefs(context).getString("sensor_" + kind.key + "_name", "");
    }

    public static void save(Context context, SensorKind kind, String address, String name) {
        prefs(context).edit()
                .putString("sensor_" + kind.key + "_address", address)
                .putString("sensor_" + kind.key + "_name", name == null ? "" : name)
                .apply();
    }

    public static void clear(Context context, SensorKind kind) {
        prefs(context).edit()
                .remove("sensor_" + kind.key + "_address")
                .remove("sensor_" + kind.key + "_name")
                .apply();
    }

    private static SharedPreferences prefs(Context context) {
        return App.get(context).prefs();
    }

    private boolean canConnect() {
        if (Build.VERSION.SDK_INT >= 31) {
            return context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private class Link extends BluetoothGattCallback {

        final SensorKind kind;
        final String address;
        BluetoothGatt gatt;
        int retries;
        boolean closed;

        int lastWheelRevs = -1;
        int lastWheelTime = -1;
        int lastCrankRevs = -1;
        int lastCrankTime = -1;

        Link(SensorKind kind, String address) {
            this.kind = kind;
            this.address = address;
        }

        void connect() {
            if (closed || !started || gatt != null) return;
            if (!canConnect()) {
                Log.w(TAG, "Sin permiso BLUETOOTH_CONNECT para " + kind.key);
                return;
            }
            BluetoothManager manager =
                    (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter == null || !adapter.isEnabled()) return;
            try {
                BluetoothDevice device = adapter.getRemoteDevice(address);
                gatt = device.connectGatt(context, false, this, BluetoothDevice.TRANSPORT_LE);
                if (gatt == null) retry();
            } catch (Exception e) {
                Log.w(TAG, "No se pudo conectar con " + address, e);
                retry();
            }
        }

        private void retry() {
            if (closed || !started || retries >= MAX_RETRIES) return;
            retries++;
            handler.postDelayed(this::connect, 5000L * retries);
        }

        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            if (newState == BluetoothGatt.STATE_CONNECTED) {
                retries = 0;
                hub.setConnected(kind, true);
                try {
                    BluetoothDevice device = g.getDevice();
                    String name = device == null ? null : device.getName();
                    if (name == null || name.isEmpty()) name = BleSensors.name(context, kind);
                    hub.setName(kind, name);
                } catch (SecurityException ignored) {
                }
                try {
                    g.discoverServices();
                } catch (SecurityException ignored) {
                }
            } else if (newState == BluetoothGatt.STATE_DISCONNECTED) {
                hub.setConnected(kind, false);
                closeGatt();
                retry();
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            if (status != BluetoothGatt.GATT_SUCCESS) return;
            try {
                BluetoothGattService service = g.getService(kind.service);
                if (service == null) {
                    Log.w(TAG, "Servicio no encontrado en " + kind.key);
                    return;
                }
                BluetoothGattCharacteristic ch = service.getCharacteristic(kind.characteristic);
                if (ch == null) {
                    Log.w(TAG, "Característica no encontrada en " + kind.key);
                    return;
                }
                g.setCharacteristicNotification(ch, true);
                BluetoothGattDescriptor descriptor = ch.getDescriptor(SensorKind.CCCD);
                if (descriptor != null) {
                    if (Build.VERSION.SDK_INT >= 33) {
                        g.writeDescriptor(descriptor,
                                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    } else {
                        descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                        g.writeDescriptor(descriptor);
                    }
                }
            } catch (SecurityException e) {
                Log.w(TAG, "Sin permiso al activar notificaciones", e);
            }
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic ch) {
            byte[] data = ch.getValue();
            handleNotification(data);
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic ch,
                                            byte[] value) {
            handleNotification(value);
        }

        private void handleNotification(byte[] data) {
            if (data == null || data.length == 0) return;
            if (kind == SensorKind.HEART_RATE) parseHeartRate(data);
            else if (kind == SensorKind.CADENCE) parseCsc(data);
            else if (kind == SensorKind.POWER) parsePower(data);
        }

        private void parseHeartRate(byte[] data) {
            int flags = data[0] & 0xFF;
            int bpm;
            if ((flags & 0x01) != 0 && data.length >= 3) {
                bpm = (data[1] & 0xFF) | ((data[2] & 0xFF) << 8);
            } else if (data.length >= 2) {
                bpm = data[1] & 0xFF;
            } else {
                return;
            }
            if (bpm > 0 && bpm < 260) hub.setHeartRate(bpm);
        }

        private void parseCsc(byte[] data) {
            int flags = data[0] & 0xFF;
            int i = 1;

            if ((flags & 0x01) != 0 && data.length >= i + 6) {
                int wheel = readUInt32(data, i);
                int wheelTime = readUInt16(data, i + 4);
                i += 6;
                if (lastWheelRevs >= 0 && lastWheelTime >= 0) {
                    long revs = (wheel - (long) lastWheelRevs) & 0xFFFFFFFFL;
                    int dt = (wheelTime - lastWheelTime) & 0xFFFF;
                    if (dt > 0 && revs > 0 && revs < 1000) {
                        double circumference =
                                App.get(context).wheelCircumferenceMm() / 1000.0;
                        double speed = revs * circumference / (dt / 1024.0);
                        if (speed >= 0 && speed < 40) hub.setSpeed(speed);
                    }
                }
                lastWheelRevs = wheel;
                lastWheelTime = wheelTime;
            }

            if ((flags & 0x02) != 0 && data.length >= i + 4) {
                int crank = readUInt16(data, i);
                int crankTime = readUInt16(data, i + 2);
                if (lastCrankRevs >= 0 && lastCrankTime >= 0) {
                    int revs = (crank - lastCrankRevs) & 0xFFFF;
                    int dt = (crankTime - lastCrankTime) & 0xFFFF;
                    if (dt > 0 && revs >= 0 && revs < 100) {
                        int rpm = (int) Math.round(revs * 60.0 * 1024.0 / dt);
                        if (rpm >= 0 && rpm < 250) hub.setCadence(rpm);
                    }
                }
                lastCrankRevs = crank;
                lastCrankTime = crankTime;
            }
        }

        private void parsePower(byte[] data) {
            // La potencia instantánea siempre ocupa los bytes 2-3; los flags
            // solo indican qué campos opcionales vienen después.
            if (data.length < 4) return;
            int watts = (short) readUInt16(data, 2);
            if (watts >= 0 && watts < 3000) hub.setPower(watts);
        }

        void closeGatt() {
            BluetoothGatt g = gatt;
            gatt = null;
            if (g == null) return;
            try {
                g.disconnect();
            } catch (Exception ignored) {
            }
            try {
                g.close();
            } catch (Exception ignored) {
            }
        }

        void close() {
            closed = true;
            hub.setConnected(kind, false);
            closeGatt();
        }
    }

    private static int readUInt16(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
    }

    private static int readUInt32(byte[] data, int offset) {
        return (data[offset] & 0xFF)
                | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16)
                | ((data[offset + 3] & 0xFF) << 24);
    }
}
