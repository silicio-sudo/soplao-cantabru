package com.soplaocantabru.app.nav;

import com.soplaocantabru.app.data.Checkpoint;
import com.soplaocantabru.app.data.Race;
import com.soplaocantabru.app.util.Format;
import com.soplaocantabru.app.util.Geo;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Motor de navegación y avisos de una prueba: sitúa al corredor en el track,
 * calcula tiempos de paso y márgenes sobre los cortes, y genera los mensajes
 * que luego lee el entrenador de voz.
 */
public class RaceSession {

    private static final int SPEED_SAMPLES = 32;
    private static final long SPEED_WINDOW_MS = 300000;   // 5 minutos
    private static final long SAMPLE_EVERY_MS = 15000;

    public final Race race;
    public final RouteTrack track;
    public final double[] cpAlongM;
    public final long startWallMs;

    public int index = -1;
    public double alongM;
    public double offRouteM;
    public double totalM;

    private final long[] sampleTime = new long[SPEED_SAMPLES];
    private final double[] sampleDist = new double[SPEED_SAMPLES];
    private int sampleHead;
    private int sampleCount;
    private long lastSampleMs;
    private int lastAnnouncedKm;
    private final boolean[] announced3;
    private final boolean[] announced700;
    private final boolean[] passed;
    private int nextIndex;
    private long lastOffWarnMs;
    private long lastCutoffWarnMs;
    private boolean firstFixDone;
    private boolean halfDone;
    private boolean finishDone;
    private double baselineTemp = Double.NaN;
    private double baselineRain = -1;
    /** Cada cuántos km avisar del ritmo. 0 = automático (5 bici / 1 trail). */
    public int kmStep;

    public RaceSession(Race race, RouteTrack track) {
        this.race = race;
        this.track = track;
        this.totalM = track.totalM;
        int n = race.checkpoints.size();
        cpAlongM = new double[n];
        for (int i = 0; i < n; i++) {
            int idx = track.indexForRaceKm(race, race.checkpoints.get(i).km);
            cpAlongM[i] = idx < 0 ? 0 : track.dist[idx];
        }
        announced3 = new boolean[n];
        announced700 = new boolean[n];
        passed = new boolean[n];
        startWallMs = System.currentTimeMillis();
        nextIndex = 1 < n ? 1 : 0;
    }

    public boolean hasPosition() {
        return index >= 0;
    }

    public void setPosition(double lat, double lon) {
        if (lat == 0 && lon == 0) return;
        if (index < 0) {
            int first = track.nearest(lat, lon, -1);
            if (first < 0) return;
            double dStart = Geo.distance(lat, lon, track.lat[0], track.lon[0]);
            double dEnd = Geo.distance(lat, lon, track.lat[track.size - 1], track.lon[track.size - 1]);
            // Las pruebas salen y llegan en el mismo pueblo: al arrancar nos
            // quedamos con la salida, no con la meta.
            if (first > track.size / 2 && dStart <= dEnd + 200) first = 0;
            index = first;
        } else {
            index = track.nearest(lat, lon, index);
        }
        if (index < 0) return;
        alongM = track.dist[index];
        offRouteM = track.offRoute(index, lat, lon);
    }

    public double remainingM() {
        return Math.max(0, totalM - alongM);
    }

    public double progress() {
        return totalM > 0 ? Math.max(0, Math.min(1, alongM / totalM)) : 0;
    }

    public void sample(long now, double avgSpeed) {
        if (lastSampleMs == 0 || now - lastSampleMs >= SAMPLE_EVERY_MS) {
            sampleTime[sampleHead] = now;
            sampleDist[sampleHead] = alongM;
            sampleHead = (sampleHead + 1) % SPEED_SAMPLES;
            if (sampleCount < SPEED_SAMPLES) sampleCount++;
            lastSampleMs = now;
        }
    }

    /** Velocidad reciente (m/s) o -1 si aún no hay datos suficientes. */
    public double recentSpeed(long now) {
        if (sampleCount < 3) return -1;
        int newest = (sampleHead - 1 + SPEED_SAMPLES) % SPEED_SAMPLES;
        long cutoff = sampleTime[newest] - SPEED_WINDOW_MS;
        int oldest = newest;
        for (int k = 1; k < sampleCount; k++) {
            int idx = (newest - k + SPEED_SAMPLES) % SPEED_SAMPLES;
            if (sampleTime[idx] < cutoff) break;
            oldest = idx;
        }
        long span = sampleTime[newest] - sampleTime[oldest];
        if (span < 45000) return -1;
        double d = sampleDist[newest] - sampleDist[oldest];
        if (d < 0) return -1;
        return d / (span / 1000.0);
    }

    public double speedForEta(long now, double avgSpeed) {
        double recent = recentSpeed(now);
        double speed;
        if (recent > 0.6) {
            speed = avgSpeed > 0.6 ? recent * 0.75 + avgSpeed * 0.25 : recent;
        } else {
            speed = avgSpeed;
        }
        if (speed <= 0.5) {
            speed = race.isBike() ? 4.2 : 1.7;
        }
        return speed;
    }

    public long etaFor(double targetAlongM, long now, double avgSpeed) {
        double remain = Math.max(0, targetAlongM - alongM);
        double speed = speedForEta(now, avgSpeed);
        return now + (long) (remain / speed * 1000.0);
    }

    public long etaFinish(long now, double avgSpeed) {
        return etaFor(totalM, now, avgSpeed);
    }

    public int nextCheckpointIndex() {
        for (int i = 0; i < cpAlongM.length; i++) {
            if (cpAlongM[i] > alongM + 5) return i;
        }
        return cpAlongM.length - 1;
    }

    public Checkpoint nextCheckpoint() {
        int i = nextCheckpointIndex();
        return i >= 0 ? race.checkpoints.get(i) : null;
    }

    public double distanceToNext() {
        int i = nextCheckpointIndex();
        if (i < 0) return 0;
        return Math.max(0, cpAlongM[i] - alongM);
    }

    public long cutoffTodayMs(int minutes) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(startWallMs);
        cal.set(Calendar.HOUR_OF_DAY, minutes / 60);
        cal.set(Calendar.MINUTE, minutes % 60);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    /** Margen en ms sobre el corte (positivo = llegas antes). */
    public long cutoffMarginMs(Checkpoint cp, long now, double avgSpeed) {
        if (cp == null || !cp.isCutoff()) return Long.MAX_VALUE;
        int i = race.checkpoints.indexOf(cp);
        double target = i >= 0 ? cpAlongM[i] : alongM;
        long eta = etaFor(target, now, avgSpeed);
        return cutoffTodayMs(cp.cutoffMin) - eta;
    }

    public String cutoffLine(Checkpoint cp, long now, double avgSpeed) {
        if (cp == null || !cp.isCutoff()) return "Sin corte";
        long margin = cutoffMarginMs(cp, now, avgSpeed);
        long min = Math.abs(margin) / 60000;
        if (margin >= 0) return "Corte " + cp.cutoff + " · " + min + " min de margen";
        return "Corte " + cp.cutoff + " · " + min + " min TARDE";
    }

    /**
     * Genera los avisos que deben sonar en este instante. Devuelve una lista
     * corta y ordenada: primero seguridad, luego cutoffs, luego progreso.
     */
    public List<String> tick(long now, double avgSpeed, boolean moving) {
        List<String> out = new ArrayList<>();
        if (index < 0) return out;

        if (!firstFixDone) {
            firstFixDone = true;
            StringBuilder sb = new StringBuilder();
            sb.append("Track cargado. ").append(race.name).append(", ")
                    .append(Format.number(race.km, 0)).append(" kilómetros. ");
            Checkpoint n = nextCheckpoint();
            if (n != null && n.km > 0) {
                sb.append("Próximo punto, ").append(n.name).append(", a ")
                        .append(spokenKm(distanceToNext())).append(". ");
                if (n.isCutoff()) {
                    sb.append("Corte a las ").append(n.cutoff).append(". ");
                }
            }
            sb.append("Sigue el track. Te aviso en cada punto.");
            out.add(sb.toString());
        }

        if (offRouteM > 90 && now - lastOffWarnMs > 90000 && moving) {
            lastOffWarnMs = now;
            if (offRouteM > 250) {
                out.add("Estás a " + Math.round(offRouteM) + " metros del track. Revisa el mapa y vuelve al recorrido.");
            } else {
                out.add("Te has desviado del track. Vuelve al recorrido.");
            }
        }

        // Puntos de paso: avisos a 3 km y 700 m, y paso realizado.
        for (int i = 0; i < cpAlongM.length; i++) {
            Checkpoint cp = race.checkpoints.get(i);
            double remain = cpAlongM[i] - alongM;
            if (remain > 0 && remain <= 3000 && !announced3[i] && moving) {
                announced3[i] = true;
                out.add(checkpointMessage(cp, i, remain, now, avgSpeed));
            }
            if (remain > 0 && remain <= 700 && !announced700[i] && moving) {
                announced700[i] = true;
                out.add(checkpointMessage(cp, i, remain, now, avgSpeed));
            }
            if (remain <= 0 && !passed[i] && (cp.has(Checkpoint.LIQUID)
                    || cp.has(Checkpoint.SOLID) || cp.has(Checkpoint.WATER)
                    || cp.isCutoff() || cp.has(Checkpoint.FINISH))) {
                passed[i] = true;
                if (cp.has(Checkpoint.FINISH)) {
                    if (!finishDone) {
                        finishDone = true;
                        out.add("Meta. Has completado " + race.name + ". Enhorabuena.");
                    }
                } else {
                    out.add("Pasas " + cp.name + ". " + cp.spokenTypes() + ".");
                }
            }
        }

        // Aviso extra si el margen de corte se está estrechando.
        Checkpoint next = nextCheckpoint();
        if (next != null && next.isCutoff() && moving) {
            long margin = cutoffMarginMs(next, now, avgSpeed);
            if (margin < 12 * 60000 && now - lastCutoffWarnMs > 90000) {
                lastCutoffWarnMs = now;
                out.add(cutoffWarning(next, margin));
            }
        }

        // Progreso cada X km (automático según modalidad).
        int stepKm = kmStep > 0 ? kmStep : (race.isBike() ? 5 : 1);
        int reachedKm = (int) Math.floor(alongM / (stepKm * 1000.0)) * stepKm;
        if (moving && reachedKm > lastAnnouncedKm) {
            lastAnnouncedKm = reachedKm;
            if (reachedKm > 0 && reachedKm < race.km - 0.5) {
                out.add(progressMessage(now, avgSpeed));
            }
        }

        if (!halfDone && alongM >= totalM / 2 && totalM > 5000) {
            halfDone = true;
            out.add("Mitad del recorrido. Llevas " + spokenKm(alongM) + " de "
                    + spokenKm(totalM) + ". Quedan " + spokenKm(remainingM()) + ".");
        }
        return out;
    }

    private String checkpointMessage(Checkpoint cp, int i, double remain, long now, double avgSpeed) {
        StringBuilder sb = new StringBuilder();
        sb.append("En ").append(spokenKm(remain)).append(", ").append(cp.name).append(". ");
        sb.append(cp.spokenTypes()).append(". ");
        if (cp.isCutoff()) {
            long eta = etaFor(cpAlongM[i], now, avgSpeed);
            long margin = cutoffTodayMs(cp.cutoffMin) - eta;
            long min = Math.abs(margin) / 60000;
            if (margin >= 0) {
                sb.append("Corte a las ").append(cp.cutoff).append(", vas con ")
                        .append(min).append(" minutos de margen.");
            } else {
                sb.append("Corte a las ").append(cp.cutoff).append(", ojo: con este ritmo llegarías ")
                        .append(min).append(" minutos tarde.");
            }
        }
        return sb.toString();
    }

    private String cutoffWarning(Checkpoint cp, long margin) {
        long min = Math.abs(margin) / 60000;
        if (margin >= 0) {
            return "Atención, solo " + min + " minutos de margen para el corte de " + cp.name
                    + " a las " + cp.cutoff + ". Aprieta el ritmo.";
        }
        return "Riesgo de corte en " + cp.name + ": con este ritmo llegarías " + min
                + " minutos tarde. Aprieta el ritmo.";
    }

    private String progressMessage(long now, double avgSpeed) {
        StringBuilder sb = new StringBuilder();
        sb.append("Kilómetro ").append(Math.round(alongM / 1000.0)).append(" de ")
                .append(Math.round(race.km)).append(". ");
        if (race.isBike()) {
            sb.append("Media ").append(Format.number(avgSpeed * 3.6, 1)).append(" kilómetros por hora. ");
        } else {
            sb.append("Ritmo medio ").append(spokenPace(avgSpeed)).append(". ");
        }
        sb.append("Quedan ").append(spokenKm(remainingM())).append(". ");
        sb.append("Llegada estimada a las ").append(Format.time(etaFinish(now, avgSpeed))).append(".");
        return sb.toString();
    }

    public String startMessage(double temp, double rainProb) {
        StringBuilder sb = new StringBuilder();
        sb.append("Empieza ").append(race.name).append(". ");
        sb.append("Salida oficial a las ").append(race.start).append(". ");
        if (!Double.isNaN(temp)) {
            sb.append("Previsión ahora, ").append(Math.round(temp)).append(" grados");
            sb.append(rainProb >= 20
                    ? ", probabilidad de lluvia " + Math.round(rainProb) + " por ciento. "
                    : ". ");
        }
        sb.append("Te aviso de los cortes, avituallamientos y del ritmo. ¡Suerte!");
        return sb.toString();
    }

    public void setWeatherBaseline(double temp, double rainProb) {
        baselineTemp = temp;
        baselineRain = rainProb;
    }

    public boolean hasWeatherBaseline() {
        return baselineRain >= 0 || !Double.isNaN(baselineTemp);
    }

    /** Devuelve un aviso si el tiempo cambia de forma relevante. */
    public String weatherAlert(double temp, double rainProb, String description) {
        String alert = null;
        if (baselineRain >= 0 && rainProb - baselineRain >= 20 && rainProb >= 45) {
            alert = "Cambio de tiempo: sube la probabilidad de lluvia al "
                    + Math.round(rainProb) + " por ciento. " + description + ".";
        } else if (!Double.isNaN(baselineTemp) && baselineTemp - temp >= 6) {
            alert = "Cambio de tiempo: baja la temperatura a " + Math.round(temp)
                    + " grados. Abrígate en el próximo avituallamiento.";
        } else if (!Double.isNaN(baselineTemp) && temp - baselineTemp >= 8) {
            alert = "Cambio de tiempo: sube la temperatura a " + Math.round(temp)
                    + " grados. Bebe en el próximo punto de agua.";
        }
        if (alert != null) {
            baselineTemp = temp;
            baselineRain = rainProb;
        }
        return alert;
    }

    public static String spokenKm(double meters) {
        if (meters < 950) return Math.round(meters / 10.0) * 10 + " metros";
        double km = meters / 1000.0;
        if (Math.abs(km - Math.round(km)) < 0.1) return Math.round(km) + " kilómetros";
        return Format.number(km, 1) + " kilómetros";
    }

    public static String spokenPace(double mps) {
        if (mps <= 0.2) return "sin datos";
        int secPerKm = (int) Math.round(1000.0 / mps);
        int m = secPerKm / 60;
        int s = secPerKm % 60;
        return m + " minutos " + s + " segundos por kilómetro";
    }
}

