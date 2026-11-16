package com.soplaocantabru.app.tracking;

import com.soplaocantabru.app.data.Segment;
import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.util.Geo;

import java.util.ArrayList;
import java.util.List;

/**
 * Detecta en tiempo real el paso por segmentos locales.
 * Un intento empieza al pasar a menos de 30 m del inicio y termina
 * al pasar a menos de 30 m del final, habiendo recorrido la distancia del segmento.
 */
public class SegmentMatcher {

    public static class Result {
        public long segmentId;
        public long startMs;
        public long elapsedS;
        public double distanceM;
        public double avgSpeed;

        public Result(long segmentId, long startMs, long elapsedS, double distanceM) {
            this.segmentId = segmentId;
            this.startMs = startMs;
            this.elapsedS = elapsedS;
            this.distanceM = distanceM;
            this.avgSpeed = elapsedS > 0 ? distanceM / elapsedS : 0;
        }
    }

    private static class State {
        Segment segment;
        boolean active;
        boolean armed = true;
        long startMt;
        long startMs;
        double startDist;
        long lastFinishMs;
    }

    private static final double RADIUS = 30.0;

    private final List<State> states = new ArrayList<>();
    private final List<Result> results = new ArrayList<>();

    public SegmentMatcher(List<Segment> segments) {
        for (Segment s : segments) {
            State st = new State();
            st.segment = s;
            states.add(st);
        }
    }

    public synchronized void onPoint(TrackPoint p, double totalDistance) {
        for (State st : states) {
            Segment s = st.segment;

            if (st.active) {
                long elapsed = (p.movingMs - st.startMt) / 1000;
                double covered = totalDistance - st.startDist;
                double toEnd = Geo.distance(p.lat, p.lon, s.endLat, s.endLon);

                if (toEnd <= RADIUS
                        && elapsed >= Math.max(4, (long) (s.distanceM / 30.0))
                        && covered >= s.distanceM * 0.72) {
                    Result r = new Result(s.id, st.startMs, Math.max(1, elapsed), covered);
                    results.add(r);
                    st.active = false;
                    st.armed = false;
                    st.lastFinishMs = p.timeMs;
                } else if (elapsed > 3 * 3600 || covered > s.distanceM * 2 + 1000) {
                    st.active = false;
                    st.armed = false;
                }
                continue;
            }

            double toStart = Geo.distance(p.lat, p.lon, s.startLat, s.startLon);
            if (!st.armed) {
                if (toStart > RADIUS * 2) st.armed = true;
            }

            if (st.armed && toStart <= RADIUS && p.timeMs - st.lastFinishMs > 30000) {
                double toEnd = Geo.distance(p.lat, p.lon, s.endLat, s.endLon);
                if (toEnd < RADIUS && s.distanceM < 60) continue;
                st.active = true;
                st.armed = false;
                st.startMt = p.movingMs;
                st.startMs = p.timeMs;
                st.startDist = totalDistance;
            }
        }
    }

    /** Devuelve el nombre del segmento activo, o null. */
    public synchronized String activeName() {
        for (State st : states) if (st.active) return st.segment.name;
        return null;
    }

    public synchronized long activeElapsedMs(long currentMovingMs) {
        for (State st : states) {
            if (st.active) return Math.max(0, currentMovingMs - st.startMt);
        }
        return 0;
    }

    public synchronized List<Result> results() {
        return new ArrayList<>(results);
    }
}
