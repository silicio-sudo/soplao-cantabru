package com.soplaocantabru.app.util;

import com.soplaocantabru.app.Sport;
import com.soplaocantabru.app.data.Split;
import com.soplaocantabru.app.data.TrackPoint;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

public final class TrackAnalyzer {

    /** Ventana usada para suavizar la velocidad de cada punto (segundos). */
    private static final double SPEED_WINDOW_S = 4.0;
    /** Ventana usada para calcular la velocidad máxima (segundos). */
    private static final double MAX_SPEED_WINDOW_S = 20.0;
    /** Separación entre muestras al recalcular el desnivel (metros). */
    private static final double ELE_STEP_M = 10.0;

    private TrackAnalyzer() {
    }

    /**
     * Velocidad máxima creíble según el deporte, en m/s. Antes estos límites
     * estaban en km/h y por eso dejaban pasar valores absurdos: 32 "km/h"
     * comparados con m/s son en realidad 115 km/h.
     */
    public static double plausibleMaxSpeed(String sport) {
        if (Sport.BIKE.equals(sport)) return 25.0; // 90 km/h
        if (Sport.WALK.equals(sport)) return 5.0;  // 18 km/h
        return 10.0;                               // 36 km/h
    }

    public static List<Split> splits(List<TrackPoint> pts) {
        List<Split> out = new ArrayList<>();
        if (pts == null || pts.size() < 2) return out;

        double cum = 0;
        double splitStartDist = 0;
        long splitStartTime = pts.get(0).movingMs;
        double splitElev = 0;
        double lastEle = pts.get(0).ele;
        boolean hasEle = pts.get(0).ele != 0;
        int index = 1;

        for (int i = 1; i < pts.size(); i++) {
            TrackPoint prev = pts.get(i - 1);
            TrackPoint p = pts.get(i);
            double d = Geo.distance(prev.lat, prev.lon, p.lat, p.lon);
            if (d > 150) continue;
            cum += d;

            if (hasEle && p.ele != 0) {
                double delta = p.ele - lastEle;
                if (delta > 1.0) splitElev += delta;
                if (Math.abs(delta) > 0.3) lastEle = p.ele;
            }

            while (cum >= splitStartDist + 1000.0 && d > 0) {
                double target = splitStartDist + 1000.0;
                double frac = (target - (cum - d)) / d;
                if (frac < 0) frac = 0;
                if (frac > 1) frac = 1;
                long t = prev.movingMs + (long) ((p.movingMs - prev.movingMs) * frac);
                long seconds = Math.max(1, (t - splitStartTime) / 1000);
                out.add(new Split(index, 1000, seconds, splitElev, false));
                splitStartTime = t;
                splitStartDist = target;
                splitElev = 0;
                index++;
            }
        }

        double rest = cum - splitStartDist;
        if (rest > 30) {
            long seconds = Math.max(1, (pts.get(pts.size() - 1).movingMs - splitStartTime) / 1000);
            out.add(new Split(index, rest, seconds, splitElev, true));
        }
        return out;
    }

    /**
     * Recalcula la velocidad de cada punto. La fuente principal es la velocidad
     * Doppler del GPS (muy estable); si no existe, se deduce de las posiciones.
     * Después se aplica mediana + media móvil para eliminar cualquier pico.
     */
    public static void smoothSpeeds(List<TrackPoint> pts, String sport) {
        if (pts == null || pts.size() < 2) return;
        double cap = plausibleMaxSpeed(sport);
        if (hasSpeedSeries(pts)) {
            double[] smooth = smoothedSeries(pts, cap);
            for (int i = 0; i < pts.size(); i++) pts.get(i).speed = smooth[i];
        } else {
            positionalSpeeds(pts, cap);
        }
    }

    /**
     * Velocidad máxima medida sobre la serie ya suavizada. Al usar ventanas de
     * varios segundos, un punto erróneo no puede marcar un récord falso.
     */
    public static double maxSpeed(List<TrackPoint> pts, String sport) {
        if (pts == null || pts.size() < 2) return 0;
        double cap = plausibleMaxSpeed(sport);
        double best = 0;
        if (hasSpeedSeries(pts)) {
            double[] smooth = smoothedSeries(pts, cap);
            for (double v : smooth) {
                if (v > best) best = v;
            }
        } else {
            best = positionalMaxSpeed(pts, cap);
        }
        return Math.min(best, cap);
    }

    private static boolean hasSpeedSeries(List<TrackPoint> pts) {
        int valid = 0;
        for (TrackPoint p : pts) {
            if (p.speed > 0.05) valid++;
        }
        return valid >= Math.max(3, (int) Math.ceil(pts.size() * 0.6));
    }

    /** Mediana de 5 muestras + media móvil de 5: quita picos sin deformar la curva. */
    private static double[] smoothedSeries(List<TrackPoint> pts, double cap) {
        int n = pts.size();
        double[] raw = new double[n];
        for (int i = 0; i < n; i++) {
            double v = pts.get(i).speed;
            if (v < 0) v = 0;
            if (v > cap) v = cap;
            raw[i] = v;
        }
        double[] median = medianFilter(raw, 5);
        return averageFilter(median, 5);
    }

    private static void positionalSpeeds(List<TrackPoint> pts, double cap) {
        int n = pts.size();
        double[] cum = cumulativeDistances(pts);

        int left = 0;
        int right = 0;
        double[] smoothed = new double[n];
        for (int i = 0; i < n; i++) {
            long t = pts.get(i).timeMs;
            while (left < i && t - pts.get(left).timeMs > SPEED_WINDOW_S * 1000) left++;
            if (right < i) right = i;
            while (right < n - 1
                    && pts.get(right + 1).timeMs - t <= SPEED_WINDOW_S * 1000) {
                right++;
            }

            long span = pts.get(right).timeMs - pts.get(left).timeMs;
            double speed = span >= 2000
                    ? (cum[right] - cum[left]) / (span / 1000.0) : 0;
            if (speed < 0) speed = 0;
            if (speed > cap) speed = cap;
            smoothed[i] = speed;
        }

        for (int i = 0; i < n; i++) {
            double value = smoothed[i];
            if (i > 0 && i < n - 1) {
                value = median3(smoothed[i - 1], smoothed[i], smoothed[i + 1]);
            }
            pts.get(i).speed = value;
        }
    }

    private static double positionalMaxSpeed(List<TrackPoint> pts, double cap) {
        int n = pts.size();
        double[] cum = cumulativeDistances(pts);
        double best = 0;
        int left = 0;
        for (int right = 1; right < n; right++) {
            long t = pts.get(right).timeMs;
            while (left < right && t - pts.get(left).timeMs > MAX_SPEED_WINDOW_S * 1000) {
                left++;
            }
            long span = t - pts.get(left).timeMs;
            if (span < MAX_SPEED_WINDOW_S * 750) continue;
            double speed = (cum[right] - cum[left]) / (span / 1000.0);
            if (speed > best) best = speed;
        }
        if (best <= 0) {
            for (TrackPoint p : pts) {
                if (p.speed > best) best = p.speed;
            }
        }
        return Math.min(best, cap);
    }

    private static double[] medianFilter(double[] values, int window) {
        int n = values.length;
        int half = window / 2;
        double[] out = new double[n];
        double[] buffer = new double[window];
        for (int i = 0; i < n; i++) {
            int from = Math.max(0, i - half);
            int to = Math.min(n - 1, i + half);
            int count = 0;
            for (int k = from; k <= to; k++) buffer[count++] = values[k];
            java.util.Arrays.sort(buffer, 0, count);
            int m = count / 2;
            out[i] = count % 2 == 0 ? (buffer[m - 1] + buffer[m]) / 2 : buffer[m];
        }
        return out;
    }

    private static double[] averageFilter(double[] values, int window) {
        int n = values.length;
        int half = window / 2;
        double[] out = new double[n];
        for (int i = 0; i < n; i++) {
            double sum = 0;
            int count = 0;
            for (int k = Math.max(0, i - half); k <= Math.min(n - 1, i + half); k++) {
                sum += values[k];
                count++;
            }
            out[i] = sum / count;
        }
        return out;
    }

    /**
     * Desnivel acumulado robusto. Filtra la altitud con una mediana, la suaviza
     * por distancia y simplifica el perfil (Douglas-Peucker) antes de sumar.
     * Es lo que evita que el ruido del GPS se convierta en cientos de metros.
     *
     * @return {ganancia, pérdida} o null si no hay suficientes datos.
     */
    public static double[] elevationGainLoss(List<TrackPoint> pts, String sport, boolean barometer) {
        if (pts == null || pts.size() < 3) return null;

        ArrayList<double[]> samples = elevationSamples(pts, 30);
        if (samples.size() < 3) {
            // Actividades antiguas: si el filtro de precisión deja muy pocos
            // puntos, aceptamos todos para no quedarnos sin corregir nada.
            samples = elevationSamples(pts, 200);
        }
        if (samples.size() < 3) return null;

        // 1. Mediana de 5 muestras sobre la altitud bruta.
        ArrayList<double[]> median = new ArrayList<>(samples.size());
        for (int i = 0; i < samples.size(); i++) {
            int from = Math.max(0, i - 2);
            int to = Math.min(samples.size() - 1, i + 2);
            double[] values = new double[to - from + 1];
            for (int k = from; k <= to; k++) values[k - from] = samples.get(k)[1];
            median.add(new double[]{samples.get(i)[0], median(values)});
        }

        // 2. Remuestreo cada 10 m para que el filtro no dependa de la velocidad.
        ArrayList<double[]> grid = resample(median, ELE_STEP_M);
        if (grid.size() < 3) return null;

        // 3. Media móvil por distancia. Con barómetro basta una ventana corta;
        //    con GPS hace falta una ventana amplia para eliminar el ruido.
        double smoothMeters;
        if (barometer) {
            smoothMeters = 30.0;
        } else if (Sport.BIKE.equals(sport)) {
            smoothMeters = 300.0;
        } else {
            smoothMeters = 180.0;
        }
        int window = Math.max(1, (int) Math.round(smoothMeters / ELE_STEP_M));
        ArrayList<double[]> smooth = movingAverage(grid, window);

        // 4. Simplificación del perfil y suma de tramos.
        double epsilon = barometer ? 1.0 : 3.0;
        ArrayList<double[]> simplified = simplify(smooth, epsilon);

        double gain = 0;
        double loss = 0;
        for (int i = 1; i < simplified.size(); i++) {
            double diff = simplified.get(i)[1] - simplified.get(i - 1)[1];
            if (diff > 0) gain += diff;
            else loss -= diff;
        }
        return new double[]{gain, loss};
    }

    public static int calories(String sport, double meters, long movingSeconds, float weightKg) {
        if (movingSeconds <= 0 || meters <= 0) return 0;
        double kmh = (meters / 1000.0) / (movingSeconds / 3600.0);
        double met;
        if (Sport.BIKE.equals(sport)) {
            if (kmh < 16) met = 4.0;
            else if (kmh < 20) met = 6.8;
            else if (kmh < 25) met = 8.0;
            else if (kmh < 30) met = 10.0;
            else met = 12.0;
        } else if (Sport.WALK.equals(sport)) {
            if (kmh < 4) met = 2.8;
            else if (kmh < 5.5) met = 3.5;
            else met = 4.3;
        } else {
            if (kmh < 8) met = 8.3;
            else if (kmh < 10) met = 9.8;
            else if (kmh < 12) met = 11.0;
            else if (kmh < 14) met = 12.5;
            else met = 14.0;
        }
        double kcal = met * 3.5 * weightKg / 200.0 * (movingSeconds / 60.0);
        return (int) Math.round(kcal);
    }

    private static double[] cumulativeDistances(List<TrackPoint> pts) {
        double[] cum = new double[pts.size()];
        for (int i = 1; i < pts.size(); i++) {
            TrackPoint a = pts.get(i - 1);
            TrackPoint b = pts.get(i);
            double d = Geo.distance(a.lat, a.lon, b.lat, b.lon);
            cum[i] = cum[i - 1] + (d > 150 ? 0 : d);
        }
        return cum;
    }

    private static ArrayList<double[]> elevationSamples(List<TrackPoint> pts, double maxAccuracy) {
        ArrayList<double[]> samples = new ArrayList<>();
        double cum = 0;
        for (int i = 0; i < pts.size(); i++) {
            TrackPoint p = pts.get(i);
            if (i > 0) {
                TrackPoint prev = pts.get(i - 1);
                double d = Geo.distance(prev.lat, prev.lon, p.lat, p.lon);
                if (d <= 150) cum += d;
            }
            if (p.ele == 0) continue;
            if (p.accuracy > maxAccuracy) continue;
            samples.add(new double[]{cum, p.ele});
        }
        return samples;
    }

    private static ArrayList<double[]> resample(ArrayList<double[]> input, double step) {
        ArrayList<double[]> out = new ArrayList<>();
        double start = input.get(0)[0];
        double end = input.get(input.size() - 1)[0];
        if (end - start < step * 2) {
            out.addAll(input);
            return out;
        }
        int k = 0;
        for (double dist = start; dist <= end; dist += step) {
            while (k < input.size() - 2 && input.get(k + 1)[0] < dist) k++;
            double[] a = input.get(k);
            double[] b = input.get(Math.min(k + 1, input.size() - 1));
            double f = b[0] > a[0] ? (dist - a[0]) / (b[0] - a[0]) : 0;
            out.add(new double[]{dist, a[1] + (b[1] - a[1]) * f});
        }
        return out;
    }

    private static ArrayList<double[]> movingAverage(ArrayList<double[]> input, int window) {
        ArrayList<double[]> out = new ArrayList<>(input.size());
        int half = Math.max(0, window / 2);
        for (int i = 0; i < input.size(); i++) {
            double sum = 0;
            int count = 0;
            for (int k = Math.max(0, i - half); k <= Math.min(input.size() - 1, i + half); k++) {
                sum += input.get(k)[1];
                count++;
            }
            out.add(new double[]{input.get(i)[0], sum / count});
        }
        return out;
    }

    /** Douglas-Peucker sobre (distancia, altitud). Elimina ruido sin borrar subidas reales. */
    private static ArrayList<double[]> simplify(ArrayList<double[]> input, double epsilon) {
        int n = input.size();
        if (n < 3) return input;
        boolean[] keep = new boolean[n];
        keep[0] = true;
        keep[n - 1] = true;
        ArrayDeque<int[]> stack = new ArrayDeque<>();
        stack.push(new int[]{0, n - 1});
        while (!stack.isEmpty()) {
            int[] range = stack.pop();
            int lo = range[0];
            int hi = range[1];
            if (hi <= lo + 1) continue;
            double[] a = input.get(lo);
            double[] b = input.get(hi);
            double dx = b[0] - a[0];
            double dy = b[1] - a[1];
            double length = Math.sqrt(dx * dx + dy * dy);
            double max = -1;
            int index = -1;
            for (int i = lo + 1; i < hi; i++) {
                double[] p = input.get(i);
                double distance;
                if (length == 0) {
                    distance = Math.hypot(p[0] - a[0], p[1] - a[1]);
                } else {
                    distance = Math.abs(dy * p[0] - dx * p[1] + b[0] * a[1] - b[1] * a[0])
                            / length;
                }
                if (distance > max) {
                    max = distance;
                    index = i;
                }
            }
            if (max > epsilon && index > 0) {
                keep[index] = true;
                stack.push(new int[]{lo, index});
                stack.push(new int[]{index, hi});
            }
        }
        ArrayList<double[]> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (keep[i]) out.add(input.get(i));
        }
        return out;
    }

    private static double median(double[] values) {
        double[] copy = values.clone();
        java.util.Arrays.sort(copy);
        int m = copy.length / 2;
        return copy.length % 2 == 0 ? (copy[m - 1] + copy[m]) / 2 : copy[m];
    }

    private static double median3(double a, double b, double c) {
        return Math.max(Math.min(a, b), Math.min(Math.max(a, b), c));
    }
}
