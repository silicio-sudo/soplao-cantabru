package com.soplaocantabru.app.route;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Ruta calculada entre dos puntos. Guarda la geometría, los pasos de
 * navegación y los datos básicos para poder seguirla sin conexión.
 */
public class RoutePlan {

    public static class Point {
        public double lat;
        public double lon;
        public double dist;
    }

    public static class Step {
        public String instruction;
        public String name;
        public double startDist;
        public double dist;
        public double lat;
        public double lon;
    }

    public final List<Point> points = new ArrayList<>();
    public final List<Step> steps = new ArrayList<>();
    public double distanceM;
    public double durationS;
    public String fromLabel = "";
    public String toLabel = "";
    public String sport = "bike";
    public long createdMs;

    public double totalDistance() {
        if (distanceM > 0) return distanceM;
        if (!points.isEmpty()) return points.get(points.size() - 1).dist;
        return 0;
    }

    public long departureEta(long departureMs, double alongDist) {
        double total = totalDistance();
        if (total <= 0) return departureMs;
        double ratio = Math.max(0, Math.min(1, alongDist / total));
        return departureMs + (long) (ratio * durationS * 1000);
    }

    public int nearestIndex(double lat, double lon, int hint) {
        int size = points.size();
        if (size == 0) return -1;
        int from = 0;
        int to = size - 1;
        if (hint >= 0) {
            from = Math.max(0, hint - 400);
            to = Math.min(size - 1, hint + 400);
        }
        int best = from;
        double bestD = Double.MAX_VALUE;
        for (int i = from; i <= to; i++) {
            Point p = points.get(i);
            double d = com.soplaocantabru.app.util.Geo.distance(lat, lon, p.lat, p.lon);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        // Si el mejor está en el borde de la ventana, buscamos en toda la ruta.
        if (hint >= 0 && (best == from || best == to) && from > 0 && to < size - 1) {
            bestD = Double.MAX_VALUE;
            for (int i = 0; i < size; i++) {
                Point p = points.get(i);
                double d = com.soplaocantabru.app.util.Geo.distance(lat, lon, p.lat, p.lon);
                if (d < bestD) {
                    bestD = d;
                    best = i;
                }
            }
        }
        return best;
    }

    public String toJson() {
        try {
            JSONObject root = new JSONObject();
            root.put("distance", distanceM);
            root.put("duration", durationS);
            root.put("from", fromLabel);
            root.put("to", toLabel);
            root.put("sport", sport);
            root.put("created", createdMs);
            JSONArray pts = new JSONArray();
            // Las rutas muy largas se guardan simplificadas para no llenar las preferencias.
            int total = points.size();
            int step = total > 4000 ? (int) Math.ceil(total / 4000.0) : 1;
            for (int i = 0; i < total; i += step) {
                Point p = points.get(i);
                JSONArray a = new JSONArray();
                a.put(p.lat);
                a.put(p.lon);
                a.put(p.dist);
                pts.put(a);
            }
            if (total > 0 && (total - 1) % step != 0) {
                Point p = points.get(total - 1);
                JSONArray a = new JSONArray();
                a.put(p.lat);
                a.put(p.lon);
                a.put(p.dist);
                pts.put(a);
            }
            root.put("points", pts);
            JSONArray sts = new JSONArray();
            for (Step s : steps) {
                JSONObject o = new JSONObject();
                o.put("i", s.instruction == null ? "" : s.instruction);
                o.put("n", s.name == null ? "" : s.name);
                o.put("sd", s.startDist);
                o.put("d", s.dist);
                o.put("lat", s.lat);
                o.put("lon", s.lon);
                sts.put(o);
            }
            root.put("steps", sts);
            return root.toString();
        } catch (Exception e) {
            return null;
        }
    }

    public static RoutePlan fromJson(String json) {
        if (json == null || json.isEmpty()) return null;
        try {
            JSONObject root = new JSONObject(json);
            RoutePlan r = new RoutePlan();
            r.distanceM = root.optDouble("distance", 0);
            r.durationS = root.optDouble("duration", 0);
            r.fromLabel = root.optString("from", "");
            r.toLabel = root.optString("to", "");
            r.sport = root.optString("sport", "bike");
            r.createdMs = root.optLong("created", 0);
            JSONArray pts = root.optJSONArray("points");
            if (pts != null) {
                for (int i = 0; i < pts.length(); i++) {
                    JSONArray a = pts.getJSONArray(i);
                    Point p = new Point();
                    p.lat = a.getDouble(0);
                    p.lon = a.getDouble(1);
                    p.dist = a.optDouble(2, 0);
                    r.points.add(p);
                }
            }
            JSONArray sts = root.optJSONArray("steps");
            if (sts != null) {
                for (int i = 0; i < sts.length(); i++) {
                    JSONObject o = sts.getJSONObject(i);
                    Step s = new Step();
                    s.instruction = o.optString("i", "");
                    s.name = o.optString("n", "");
                    s.startDist = o.optDouble("sd", 0);
                    s.dist = o.optDouble("d", 0);
                    s.lat = o.optDouble("lat", 0);
                    s.lon = o.optDouble("lon", 0);
                    r.steps.add(s);
                }
            }
            if (r.points.size() < 2) return null;
            return r;
        } catch (Exception e) {
            return null;
        }
    }
}
