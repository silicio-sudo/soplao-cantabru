package com.soplaocantabru.app.nav;

import com.soplaocantabru.app.data.Checkpoint;
import com.soplaocantabru.app.data.Race;
import com.soplaocantabru.app.util.Geo;

/**
 * Track de la prueba ya cargado en memoria. Se guarda también una caché
 * binaria para que abrir una prueba sea instantáneo y funcione sin datos.
 */
public class RouteTrack {

    public final String asset;
    public final double[] lat;
    public final double[] lon;
    public final float[] ele;
    public final double[] dist;   // metros acumulados
    public final int size;
    public final double totalM;
    public final double gain;
    public final double loss;

    public RouteTrack(String asset, double[] lat, double[] lon, float[] ele,
                      double[] dist, int size, double totalM, double gain, double loss) {
        this.asset = asset;
        this.lat = lat;
        this.lon = lon;
        this.ele = ele;
        this.dist = dist;
        this.size = size;
        this.totalM = totalM;
        this.gain = gain;
        this.loss = loss;
    }

    public int nearest(double qLat, double qLon, int hint) {
        if (size == 0) return -1;
        int from = 0;
        int to = size - 1;
        if (hint >= 0) {
            from = Math.max(0, hint - 120);
            to = Math.min(size - 1, hint + 260);
        }
        int best = from;
        double bestD = Double.MAX_VALUE;
        for (int i = from; i <= to; i++) {
            double d = Geo.distance(qLat, qLon, lat[i], lon[i]);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        if (hint >= 0 && bestD > 120 && (best == from || best == to)) {
            bestD = Double.MAX_VALUE;
            for (int i = 0; i < size; i++) {
                double d = Geo.distance(qLat, qLon, lat[i], lon[i]);
                if (d < bestD) {
                    bestD = d;
                    best = i;
                }
            }
        }
        return best;
    }

    public double offRoute(int index, double qLat, double qLon) {
        if (index < 0 || index >= size) return 1e9;
        return Geo.distance(qLat, qLon, lat[index], lon[index]);
    }

    /** Índice del punto del track que corresponde a un km del rutómetro. */
    public int indexForRaceKm(Race race, double km) {
        double ratio = race.km > 0 ? Math.max(0, Math.min(1, km / race.km)) : 0;
        double target = ratio * totalM;
        return indexForDist(target);
    }

    public int indexForDist(double meters) {
        if (size == 0) return -1;
        int lo = 0, hi = size - 1;
        while (lo < hi) {
            int mid = (lo + hi) / 2;
            if (dist[mid] < meters) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    public double trackKmOfCheckpoint(Race race, Checkpoint c) {
        int idx = indexForRaceKm(race, c.km);
        return idx < 0 ? c.km : dist[idx] / 1000.0;
    }

    /** Polilínea simplificada para pintar en el mapa. */
    public java.util.List<double[]> polyline(int maxPoints) {
        java.util.ArrayList<double[]> out = new java.util.ArrayList<>();
        if (size == 0) return out;
        int step = Math.max(1, (int) Math.ceil(size / (double) Math.max(2, maxPoints)));
        for (int i = 0; i < size; i += step) {
            out.add(new double[]{lat[i], lon[i]});
        }
        double[] last = new double[]{lat[size - 1], lon[size - 1]};
        if (out.isEmpty() || out.get(out.size() - 1)[0] != last[0]
                || out.get(out.size() - 1)[1] != last[1]) {
            out.add(last);
        }
        return out;
    }
}

