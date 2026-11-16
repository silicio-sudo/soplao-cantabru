package com.soplaocantabru.app.sensors;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;

/**
 * Barómetro del teléfono. La altitud relativa que da es mucho más estable que
 * la del GPS (resolución de pocos centímetros), así que es la fuente preferida
 * para calcular el desnivel. Se calibra con la primera altitud GPS válida.
 */
public class Barometer implements SensorEventListener {

    private static final double SEA_LEVEL_HPA = 1013.25;
    private static final double EXPONENT = 0.1903;

    private final SensorManager sensorManager;
    private final Sensor pressureSensor;

    private volatile boolean available;
    private volatile boolean hasReading;
    private volatile long lastUpdateMs;
    private volatile double pressureHpa;
    private volatile double rawAltitude;
    private volatile double offset;
    private volatile double altitude;

    public Barometer(Context context) {
        sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        pressureSensor = sensorManager == null
                ? null : sensorManager.getDefaultSensor(Sensor.TYPE_PRESSURE);
        available = pressureSensor != null;
        if (available) {
            try {
                sensorManager.registerListener(this, pressureSensor,
                        SensorManager.SENSOR_DELAY_NORMAL);
            } catch (Exception e) {
                available = false;
            }
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.values.length == 0) return;
        double p = event.values[0];
        if (p < 200 || p > 1200) return;

        if (!hasReading) {
            pressureHpa = p;
        } else {
            // Suavizado corto: quita el ruido sin retrasar los cambios reales.
            pressureHpa = pressureHpa + (p - pressureHpa) * 0.18;
        }
        rawAltitude = 44330.0 * (1.0 - Math.pow(pressureHpa / SEA_LEVEL_HPA, EXPONENT));
        altitude = rawAltitude + offset;
        lastUpdateMs = SystemClock.elapsedRealtime();
        hasReading = true;
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // El sensor de presión no expone una precisión utilizable.
    }

    public boolean available() {
        return available;
    }

    public boolean hasReading() {
        return hasReading && SystemClock.elapsedRealtime() - lastUpdateMs < 15000;
    }

    public double altitude() {
        return altitude;
    }

    /** Fija la altitud absoluta usando una referencia conocida (GPS al inicio). */
    public void anchorTo(double knownAltitude) {
        if (!hasReading) return;
        offset = knownAltitude - rawAltitude;
        altitude = knownAltitude;
    }

    public void stop() {
        hasReading = false;
        available = false;
        if (sensorManager != null && pressureSensor != null) {
            try {
                sensorManager.unregisterListener(this);
            } catch (Exception ignored) {
            }
        }
    }
}
