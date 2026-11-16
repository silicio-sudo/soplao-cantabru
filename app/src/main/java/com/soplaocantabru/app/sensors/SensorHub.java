package com.soplaocantabru.app.sensors;

import android.os.SystemClock;

import java.util.EnumMap;
import java.util.Map;

/**
 * Últimos valores recibidos de los sensores BLE. La grabación y la interfaz
 * leen de aquí; los callbacks de Bluetooth escriben.
 */
public class SensorHub {

    private static final long STALE_MS = 7000;

    private volatile int heartRate;
    private volatile long heartRateTime;
    private volatile int cadence;
    private volatile long cadenceTime;
    private volatile double speed;
    private volatile long speedTime;
    private volatile int power;
    private volatile long powerTime;

    private final Map<SensorKind, Boolean> connected = new EnumMap<>(SensorKind.class);
    private final Map<SensorKind, String> names = new EnumMap<>(SensorKind.class);

    public void setHeartRate(int bpm) {
        heartRate = bpm;
        heartRateTime = SystemClock.elapsedRealtime();
    }

    public void setCadence(int rpm) {
        cadence = rpm;
        cadenceTime = SystemClock.elapsedRealtime();
    }

    public void setSpeed(double metersPerSecond) {
        speed = metersPerSecond;
        speedTime = SystemClock.elapsedRealtime();
    }

    public void setPower(int watts) {
        power = watts;
        powerTime = SystemClock.elapsedRealtime();
    }

    public int heartRate() {
        return fresh(heartRateTime) ? heartRate : 0;
    }

    public int cadence() {
        return fresh(cadenceTime) ? cadence : 0;
    }

    public double speed() {
        return fresh(speedTime) ? speed : 0;
    }

    public int power() {
        return fresh(powerTime) ? power : 0;
    }

    public synchronized void setConnected(SensorKind kind, boolean value) {
        connected.put(kind, value);
        if (!value) {
            if (kind == SensorKind.HEART_RATE) heartRateTime = 0;
            if (kind == SensorKind.CADENCE) {
                cadenceTime = 0;
                speedTime = 0;
            }
            if (kind == SensorKind.POWER) powerTime = 0;
        }
    }

    public synchronized boolean connected(SensorKind kind) {
        return Boolean.TRUE.equals(connected.get(kind));
    }

    public synchronized void setName(SensorKind kind, String name) {
        names.put(kind, name);
    }

    public synchronized String name(SensorKind kind) {
        return names.get(kind);
    }

    public synchronized boolean anyConnected() {
        for (Boolean value : connected.values()) {
            if (Boolean.TRUE.equals(value)) return true;
        }
        return false;
    }

    private static boolean fresh(long time) {
        return time > 0 && SystemClock.elapsedRealtime() - time < STALE_MS;
    }
}
