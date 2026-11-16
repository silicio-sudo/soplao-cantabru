package com.soplaocantabru.app.tracking;

import android.location.Location;
import android.os.Build;
import android.os.SystemClock;

import com.soplaocantabru.app.Sport;
import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.Segment;
import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.sensors.Barometer;
import com.soplaocantabru.app.sensors.SensorHub;
import com.soplaocantabru.app.util.Format;
import com.soplaocantabru.app.util.Geo;
import com.soplaocantabru.app.util.TrackAnalyzer;

import java.util.ArrayList;
import java.util.List;

public class TrackRecorder {

    public final String sport;

    private static final int SPEED_RING = 32;
    private static final long SPEED_WINDOW_MS = 6000;
    private static final long MIN_SPEED_SPAN_MS = 2500;

    private final Object lock = new Object();
    private final ArrayList<TrackPoint> points = new ArrayList<>();
    private final SegmentMatcher matcher;
    private final SensorHub sensors;
    private final Barometer barometer;

    private final long[] speedTime = new long[SPEED_RING];
    private final double[] speedDistance = new double[SPEED_RING];
    private int speedHead;
    private int speedSize;

    private final double[] speedHistory = new double[3];
    private int speedHistoryHead;
    private int speedHistoryCount;

    private final double[] eleWindow = new double[5];
    private int eleWindowHead;
    private int eleWindowCount;
    private int eleSource; // 0 = ninguno, 1 = GPS, 2 = barómetro
    private boolean anyBarometer;
    private boolean baroCalibrated;
    private int resolvedSource;
    private double eleShift;

    private long startWallMs;
    private long movingMs;
    private long lastTickElapsed;
    private long lastMovementElapsed;
    private long lastPointWall;

    private double distance;
    private double elevGain;
    private double elevLoss;
    private double maxSpeed;
    private double lastSpeed;

    private double lastLat;
    private double lastLon;
    private double lastEle;
    private boolean hasLast;
    private double smoothEle;
    private boolean hasSmooth;

    private boolean paused;
    private boolean autoPaused;
    private boolean rebaseElevation;

    public TrackRecorder(String sport, List<Segment> segments) {
        this(sport, segments, null, null);
    }

    public TrackRecorder(String sport, List<Segment> segments, SensorHub sensors) {
        this(sport, segments, sensors, null);
    }

    public TrackRecorder(String sport, List<Segment> segments, SensorHub sensors,
                         Barometer barometer) {
        this.sport = sport;
        this.matcher = new SegmentMatcher(segments);
        this.sensors = sensors;
        this.barometer = barometer;
        this.lastTickElapsed = SystemClock.elapsedRealtime();
        this.lastMovementElapsed = this.lastTickElapsed;
    }

    public void add(Location loc) {
        synchronized (lock) {
            if (loc == null) return;

            float accuracy = loc.hasAccuracy() ? loc.getAccuracy() : 0;
            if (accuracy > 30f) {
                // Con más de 30 m de error el punto solo aporta ruido.
                lastSpeed = 0;
                return;
            }

            long t = loc.getTime();
            if (t <= 0) t = System.currentTimeMillis();
            double lat = loc.getLatitude();
            double lon = loc.getLongitude();
            double gpsEle = loc.hasAltitude() ? loc.getAltitude() : 0;
            float verticalAccuracy = -1;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && loc.hasVerticalAccuracy()) {
                verticalAccuracy = loc.getVerticalAccuracyMeters();
            }

            if (paused) {
                // En pausa manual no se acumula nada. Actualizamos la referencia
                // para que al reanudar no se cuente el trayecto como un salto.
                lastLat = lat;
                lastLon = lon;
                lastPointWall = t;
                lastSpeed = 0;
                return;
            }

            if (!hasLast) {
                startWallMs = t;
                lastPointWall = t;
                lastTickElapsed = SystemClock.elapsedRealtime();
                lastMovementElapsed = lastTickElapsed;
                movingMs = 0;
                lastLat = lat;
                lastLon = lon;
                hasLast = true;
                lastSpeed = plausibleDoppler(loc, TrackAnalyzer.plausibleMaxSpeed(sport));
                if (lastSpeed < 0) lastSpeed = 0;

                double ele = resolveElevation(gpsEle, verticalAccuracy);
                accumulateElevation(ele, verticalAccuracy, resolvedSource);

                TrackPoint p = new TrackPoint(lat, lon, hasSmooth ? smoothEle : 0, t);
                p.accuracy = accuracy;
                p.speed = 0;
                p.movingMs = 0;
                applySensors(p);
                points.add(p);
                pushSpeed(t, distance);
                matcher.onPoint(p, 0);
                return;
            }

            double d = Geo.distance(lastLat, lastLon, lat, lon);
            double dt = (t - lastPointWall) / 1000.0;
            if (dt <= 0) return;

            double plausible = TrackAnalyzer.plausibleMaxSpeed(sport);
            if (d > 150 || d / dt > plausible) {
                // Salto de GPS: reanclamos sin sumar distancia y sin marcar récord.
                lastSpeed = 0;
                lastLat = lat;
                lastLon = lon;
                lastPointWall = t;
                return;
            }
            if (d < 1.2) {
                lastSpeed = plausibleDoppler(loc, plausible);
                if (lastSpeed < 0) lastSpeed = 0;
                return;
            }

            updateClockLocked();
            movingMs = Math.max(0, movingMs);
            if (autoPaused && (d / dt > 0.7 || (loc.hasSpeed() && loc.getSpeed() > 0.8))) {
                autoPaused = false;
                lastTickElapsed = SystemClock.elapsedRealtime();
            }

            distance += d;
            pushSpeed(t, distance);

            // La velocidad Doppler del GPS es mucho más fiable que dividir
            // distancia entre tiempo. Solo usamos la ventana como respaldo.
            double doppler = plausibleDoppler(loc, plausible);
            if (doppler >= 0.1) {
                lastSpeed = doppler;
            } else {
                double window = windowSpeed();
                lastSpeed = window > 0.05 ? window : d / dt;
            }
            if (lastSpeed < 0) lastSpeed = 0;
            if (lastSpeed > plausible) lastSpeed = plausible;
            updateMaxSpeed(lastSpeed);

            double ele = resolveElevation(gpsEle, verticalAccuracy);
            accumulateElevation(ele, verticalAccuracy, resolvedSource);

            lastLat = lat;
            lastLon = lon;
            lastPointWall = t;
            lastMovementElapsed = SystemClock.elapsedRealtime();

            TrackPoint p = new TrackPoint(lat, lon, hasSmooth ? smoothEle : 0, t);
            p.accuracy = accuracy;
            p.speed = lastSpeed;
            p.movingMs = movingMs;
            applySensors(p);
            points.add(p);
            matcher.onPoint(p, distance);
        }
    }

    private double resolveElevation(double gpsEle, float verticalAccuracy) {
        if (barometer != null && barometer.available() && barometer.hasReading()) {
            if (!baroCalibrated) {
                if (gpsEle == 0 || (verticalAccuracy > 0 && verticalAccuracy > 30)) {
                    resolvedSource = 1;
                    return 0;
                }
                barometer.anchorTo(gpsEle);
                baroCalibrated = true;
            }
            anyBarometer = true;
            resolvedSource = 2;
            return barometer.altitude();
        }
        resolvedSource = 1;
        if (gpsEle == 0) return 0;
        if (verticalAccuracy > 0 && verticalAccuracy > 25) return 0;
        return gpsEle;
    }

    private void accumulateElevation(double ele, float verticalAccuracy, int source) {
        if (ele == 0) return;

        double adjusted = ele + eleShift;
        if (rebaseElevation || source != eleSource) {
            // Cambio de fuente o vuelta de una pausa: desplazamos la nueva
            // altitud para que la serie siga siendo continua y no cuente salto.
            if (hasSmooth) {
                eleShift += smoothEle - adjusted;
                adjusted = smoothEle;
            }
            rebaseElevation = false;
            eleSource = source;
            eleWindow[0] = adjusted;
            eleWindowHead = 1;
            eleWindowCount = 1;
            smoothEle = adjusted;
            lastEle = adjusted;
            hasSmooth = true;
            return;
        }

        eleWindow[eleWindowHead] = adjusted;
        eleWindowHead = (eleWindowHead + 1) % eleWindow.length;
        if (eleWindowCount < eleWindow.length) eleWindowCount++;

        double med = median(eleWindow, eleWindowCount);
        smoothEle = hasSmooth ? smoothEle * 0.70 + med * 0.30 : med;
        hasSmooth = true;

        double deadband = source == 2
                ? 0.8
                : Math.max(2.5, Math.min(6.0, verticalAccuracy * 0.4));
        double diff = smoothEle - lastEle;
        if (diff > deadband) {
            elevGain += diff;
            lastEle = smoothEle;
        } else if (diff < -deadband) {
            elevLoss += -diff;
            lastEle = smoothEle;
        }
    }

    private void pushSpeed(long t, double d) {
        speedTime[speedHead] = t;
        speedDistance[speedHead] = d;
        speedHead = (speedHead + 1) % SPEED_RING;
        if (speedSize < SPEED_RING) speedSize++;
    }

    /** Velocidad Doppler válida (m/s) o -1 si el GPS no la ofrece con garantías. */
    private static double plausibleDoppler(Location loc, double plausible) {
        if (!loc.hasSpeed()) return -1;
        if (loc.hasSpeedAccuracy() && loc.getSpeedAccuracyMetersPerSecond() >= 2.0f) return -1;
        double speed = loc.getSpeed();
        if (speed < 0 || speed > plausible) return -1;
        return speed;
    }

    private double windowSpeed() {
        if (speedSize < 2) return 0;
        int newest = (speedHead - 1 + SPEED_RING) % SPEED_RING;
        long tNew = speedTime[newest];
        double dNew = speedDistance[newest];
        long cutoff = tNew - SPEED_WINDOW_MS;
        int oldest = newest;
        for (int k = 1; k < speedSize; k++) {
            int idx = (newest - k + SPEED_RING) % SPEED_RING;
            if (speedTime[idx] < cutoff) break;
            oldest = idx;
        }
        long span = tNew - speedTime[oldest];
        if (span < MIN_SPEED_SPAN_MS) return 0;
        return (dNew - speedDistance[oldest]) / (span / 1000.0);
    }

    private void updateMaxSpeed(double speed) {
        speedHistory[speedHistoryHead] = speed;
        speedHistoryHead = (speedHistoryHead + 1) % speedHistory.length;
        if (speedHistoryCount < speedHistory.length) speedHistoryCount++;
        // Exigimos al menos dos ventanas consecutivas: un pico suelto no cuenta.
        if (speedHistoryCount < 2) return;
        double med = median(speedHistory, speedHistoryCount);
        if (med > maxSpeed) maxSpeed = med;
    }

    private void clearSpeedWindow() {
        speedHead = 0;
        speedSize = 0;
        speedHistoryHead = 0;
        speedHistoryCount = 0;
        lastSpeed = 0;
    }

    /** Avanza el reloj de tiempo en movimiento. Llamar cada segundo desde el servicio. */
    public void tick() {
        synchronized (lock) {
            updateClockLocked();
        }
    }

    private void updateClockLocked() {
        long now = SystemClock.elapsedRealtime();
        long dt = now - lastTickElapsed;
        lastTickElapsed = now;
        if (dt < 0 || dt > 10000) dt = 1000;
        if (!paused && !autoPaused && startWallMs > 0) {
            movingMs += dt;
        }
    }

    public void pause() {
        synchronized (lock) {
            updateClockLocked();
            paused = true;
            rebaseElevation = true;
            clearSpeedWindow();
        }
    }

    public void resume() {
        synchronized (lock) {
            paused = false;
            autoPaused = false;
            lastTickElapsed = SystemClock.elapsedRealtime();
            // Damos otros 12 s para empezar a moverse antes de que la
            // auto-pausa vuelva a detener el cronómetro.
            lastMovementElapsed = lastTickElapsed;
            rebaseElevation = true;
            clearSpeedWindow();
        }
    }

    public void setAutoPaused(boolean value) {
        synchronized (lock) {
            if (paused) return;
            if (value && !autoPaused) updateClockLocked();
            autoPaused = value;
            if (!value) {
                lastTickElapsed = SystemClock.elapsedRealtime();
                clearSpeedWindow();
            }
        }
    }

    public boolean isPaused() {
        synchronized (lock) {
            return paused;
        }
    }

    public boolean isAutoPaused() {
        synchronized (lock) {
            return autoPaused;
        }
    }

    public boolean isRunning() {
        synchronized (lock) {
            return startWallMs > 0;
        }
    }

    public long startedAt() {
        synchronized (lock) {
            return startWallMs;
        }
    }

    public long lastPointWall() {
        synchronized (lock) {
            return lastPointWall;
        }
    }

    public long durationS() {
        synchronized (lock) {
            return movingMs / 1000;
        }
    }

    public long movingMs() {
        synchronized (lock) {
            return movingMs;
        }
    }

    public double distance() {
        synchronized (lock) {
            return distance;
        }
    }

    public double elevGain() {
        synchronized (lock) {
            return elevGain;
        }
    }

    public double elevLoss() {
        synchronized (lock) {
            return elevLoss;
        }
    }

    public double maxSpeed() {
        synchronized (lock) {
            return maxSpeed;
        }
    }

    public double avgSpeed() {
        synchronized (lock) {
            long s = durationS();
            return s > 0 ? distance / s : 0;
        }
    }

    public double lastSpeed() {
        synchronized (lock) {
            return lastSpeed;
        }
    }

    public double currentLat() {
        synchronized (lock) {
            return lastLat;
        }
    }

    public double currentLon() {
        synchronized (lock) {
            return lastLon;
        }
    }

    public boolean hasPosition() {
        synchronized (lock) {
            return hasLast;
        }
    }

    public long millisSinceMovement() {
        synchronized (lock) {
            return SystemClock.elapsedRealtime() - lastMovementElapsed;
        }
    }

    public List<TrackPoint> snapshot() {
        synchronized (lock) {
            return new ArrayList<>(points);
        }
    }

    public int pointCount() {
        synchronized (lock) {
            return points.size();
        }
    }

    public String activeSegmentName() {
        return matcher.activeName();
    }

    public long activeSegmentElapsedMs() {
        synchronized (lock) {
            return matcher.activeElapsedMs(movingMs);
        }
    }

    public List<SegmentMatcher.Result> segmentResults() {
        return matcher.results();
    }

    private void applySensors(TrackPoint p) {
        if (sensors == null) return;
        p.hr = sensors.heartRate();
        p.cadence = sensors.cadence();
        p.power = sensors.power();
        p.sensorSpeed = sensors.speed();
    }

    public SensorHub sensors() {
        return sensors;
    }

    public Ride toRide(float weightKg) {
        synchronized (lock) {
            tick();
            Ride r = new Ride();
            r.sport = sport;
            long start = startWallMs > 0 ? startWallMs : System.currentTimeMillis();
            long end = lastPointWall > start ? lastPointWall : System.currentTimeMillis();
            long movingForRide = points.isEmpty() ? movingMs : points.get(points.size() - 1).movingMs;
            r.startMs = start;
            r.endMs = end;
            r.elapsedS = Math.max(1, (end - start) / 1000);
            r.durationS = Math.max(0, movingForRide / 1000);
            r.distanceM = distance;
            r.avgSpeed = r.durationS > 0 ? distance / r.durationS : 0;

            // Pasada final sobre la pista completa: esto es lo que hace que el
            // resumen coincida con lo que luego calcula Strava. La velocidad de
            // cada punto se suaviza y el desnivel se recalcula desde cero.
            TrackAnalyzer.smoothSpeeds(points, sport);
            double[] gainLoss = TrackAnalyzer.elevationGainLoss(points, sport, anyBarometer);
            if (gainLoss != null) {
                r.elevGain = gainLoss[0];
                r.elevLoss = gainLoss[1];
            } else {
                r.elevGain = elevGain;
                r.elevLoss = elevLoss;
            }
            r.maxSpeed = TrackAnalyzer.maxSpeed(points, sport);

            long hrSum = 0;
            long cadSum = 0;
            long powerSum = 0;
            int hrCount = 0;
            int cadCount = 0;
            int powerCount = 0;
            for (TrackPoint p : points) {
                if (p.hr > 0) {
                    hrSum += p.hr;
                    hrCount++;
                    if (p.hr > r.maxHr) r.maxHr = p.hr;
                }
                if (p.cadence > 0) {
                    cadSum += p.cadence;
                    cadCount++;
                    if (p.cadence > r.maxCadence) r.maxCadence = p.cadence;
                }
                if (p.power > 0) {
                    powerSum += p.power;
                    powerCount++;
                    if (p.power > r.maxPower) r.maxPower = p.power;
                }
            }
            r.avgHr = hrCount > 0 ? (int) Math.round((double) hrSum / hrCount) : 0;
            r.avgCadence = cadCount > 0 ? (int) Math.round((double) cadSum / cadCount) : 0;
            r.avgPower = powerCount > 0 ? (int) Math.round((double) powerSum / powerCount) : 0;

            r.calories = TrackAnalyzer.calories(sport, distance, r.durationS, weightKg);
            // Con potenciómetro, kJ ≈ kcal es más preciso que la estimación por MET.
            if (r.avgPower > 0 && r.durationS > 0 && powerCount >= 10) {
                r.calories = (int) Math.round(r.avgPower * r.durationS / 1000.0);
            }
            r.name = Format.autoName(sport, start);
            return r;
        }
    }

    private static double median(double[] values, int count) {
        double[] copy = new double[count];
        System.arraycopy(values, 0, copy, 0, count);
        java.util.Arrays.sort(copy);
        int m = count / 2;
        return count % 2 == 0 ? (copy[m - 1] + copy[m]) / 2 : copy[m];
    }
}
