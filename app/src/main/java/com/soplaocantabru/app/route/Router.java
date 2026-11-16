package com.soplaocantabru.app.route;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Cálculo de rutas con OSRM (servidores públicos de FOSSGIS/OpenStreetMap).
 * No necesita clave. Bici usa el perfil de bicicleta y correr/caminar el de
 * peatón.
 */
public final class Router {

    private static final String BASE = "https://routing.openstreetmap.de/";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public interface Callback {
        void onResult(RoutePlan plan, String error);
    }

    private Router() {
    }

    public static void route(Context context, String sport,
                             double fromLat, double fromLon,
                             double toLat, double toLon,
                             String fromLabel, String toLabel,
                             Callback callback) {
        Context app = context.getApplicationContext();
        new Thread(() -> {
            RoutePlan plan = null;
            String error = null;
            HttpURLConnection conn = null;
            try {
                String profile = "bike".equals(sport) ? "routed-bike" : "routed-foot";
                String url = BASE + profile + "/route/v1/driving/"
                        + fmt(fromLon) + "," + fmt(fromLat) + ";"
                        + fmt(toLon) + "," + fmt(toLat)
                        + "?overview=full&geometries=geojson&steps=true&alternatives=false";
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(18000);
                conn.setRequestProperty("User-Agent", "Soplao Cántabru/1.8 (Android; com.soplaocantabru.app)");
                conn.setRequestProperty("Accept", "application/json");
                int code = conn.getResponseCode();
                if (code != 200) {
                    error = "El servicio de rutas no responde (HTTP " + code + ").";
                } else {
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                            conn.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                    }
                    plan = parse(body.toString(), sport, fromLabel, toLabel);
                    if (plan == null) error = "No se ha encontrado una ruta entre esos puntos.";
                }
            } catch (Exception e) {
                error = "Sin conexión: para calcular la ruta necesitas internet.";
            } finally {
                if (conn != null) conn.disconnect();
            }

            final RoutePlan result = plan;
            final String message = error;
            MAIN.post(() -> callback.onResult(result, message));
        }, "Soplao Cántabru-router").start();
    }

    private static RoutePlan parse(String body, String sport, String fromLabel, String toLabel) {
        try {
            JSONObject root = new JSONObject(body);
            String code = root.optString("code", "");
            if (!"Ok".equals(code)) {
                String msg = root.optString("message", "");
                if (msg == null || msg.isEmpty()) msg = "No hay ruta disponible.";
                return null;
            }
            JSONArray routes = root.optJSONArray("routes");
            if (routes == null || routes.length() == 0) return null;
            JSONObject route = routes.getJSONObject(0);

            RoutePlan plan = new RoutePlan();
            plan.sport = sport;
            plan.fromLabel = fromLabel == null ? "" : fromLabel;
            plan.toLabel = toLabel == null ? "" : toLabel;
            plan.createdMs = System.currentTimeMillis();
            plan.distanceM = route.optDouble("distance", 0);
            plan.durationS = route.optDouble("duration", 0);

            JSONObject geometry = route.optJSONObject("geometry");
            JSONArray coords = geometry == null ? null : geometry.optJSONArray("coordinates");
            if (coords == null || coords.length() < 2) return null;
            double cumulative = 0;
            double prevLat = 0, prevLon = 0;
            for (int i = 0; i < coords.length(); i++) {
                JSONArray c = coords.getJSONArray(i);
                RoutePlan.Point p = new RoutePlan.Point();
                p.lon = c.getDouble(0);
                p.lat = c.getDouble(1);
                if (i > 0) {
                    cumulative += com.soplaocantabru.app.util.Geo.distance(prevLat, prevLon, p.lat, p.lon);
                }
                p.dist = cumulative;
                plan.points.add(p);
                prevLat = p.lat;
                prevLon = p.lon;
            }
            if (plan.distanceM <= 0) plan.distanceM = cumulative;

            JSONArray legs = route.optJSONArray("legs");
            if (legs != null && legs.length() > 0) {
                JSONArray steps = legs.getJSONObject(0).optJSONArray("steps");
                if (steps != null) {
                    double stepDist = 0;
                    for (int i = 0; i < steps.length(); i++) {
                        JSONObject step = steps.getJSONObject(i);
                        JSONObject maneuver = step.optJSONObject("maneuver");
                        String type = maneuver == null ? "" : maneuver.optString("type", "");
                        String modifier = maneuver == null ? "" : maneuver.optString("modifier", "");
                        int exit = maneuver == null ? 0 : maneuver.optInt("exit", 0);
                        String name = step.optString("name", "");
                        double d = step.optDouble("distance", 0);

                        RoutePlan.Step s = new RoutePlan.Step();
                        s.name = name;
                        s.dist = d;
                        s.startDist = stepDist;
                        if (maneuver != null && maneuver.optJSONArray("location") != null) {
                            JSONArray loc = maneuver.optJSONArray("location");
                            s.lon = loc.optDouble(0, 0);
                            s.lat = loc.optDouble(1, 0);
                        }
                        s.instruction = instruction(type, modifier, exit, name);
                        if (!s.instruction.isEmpty()) plan.steps.add(s);
                        stepDist += d;
                    }
                }
            }
            if (plan.points.size() >= 2) return plan;
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String instruction(String type, String modifier, int exit, String name) {
        String action;
        if ("depart".equals(type)) {
            return name == null || name.isEmpty() ? "Empieza la ruta" : "Empieza por " + name;
        }
        if ("arrive".equals(type)) return "Llegada al destino";
        if ("roundabout".equals(type) || "rotary".equals(type)) {
            action = exit > 0
                    ? "Toma la salida " + exit + " de la rotonda"
                    : "Entra en la rotonda";
        } else if ("merge".equals(type)) {
            action = "Incorpórate";
        } else if ("fork".equals(type)) {
            action = "En la bifurcación";
        } else if ("end of road".equals(type)) {
            action = "Al final de la calle";
        } else if ("new name".equals(type) || "continue".equals(type)
                || "notification".equals(type)) {
            action = "Continúa";
        } else if ("turn".equals(type)) {
            action = "Gira";
        } else if ("on ramp".equals(type)) {
            action = "Toma la incorporación";
        } else if ("off ramp".equals(type)) {
            action = "Toma la salida";
        } else {
            action = "Continúa";
        }

        String mod = modifier == null ? "" : modifier;
        if ("left".equals(mod)) action += " a la izquierda";
        else if ("right".equals(mod)) action += " a la derecha";
        else if ("slight left".equals(mod)) action += " ligeramente a la izquierda";
        else if ("slight right".equals(mod)) action += " ligeramente a la derecha";
        else if ("sharp left".equals(mod)) action += " cerrado a la izquierda";
        else if ("sharp right".equals(mod)) action += " cerrado a la derecha";
        else if ("uturn".equals(mod)) action += " y da la vuelta";
        else if ("straight".equals(mod)) action += " recto";

        if (name != null && !name.isEmpty()
                && !"Llegada al destino".equals(action)
                && !action.endsWith("recto")) {
            action += " por " + name;
        } else if (name != null && !name.isEmpty() && action.endsWith("recto")) {
            action += " por " + name;
        }
        return action;
    }

    private static String fmt(double v) {
        return String.format(Locale.US, "%.6f", v);
    }

    public static void save(Context context, RoutePlan plan) {
        if (plan == null) return;
        String json = plan.toJson();
        if (json != null) {
            com.soplaocantabru.app.App.get(context).prefs().edit()
                    .putString("last_route", json).apply();
        }
    }

    public static RoutePlan load(Context context) {
        String json = com.soplaocantabru.app.App.get(context).prefs()
                .getString("last_route", null);
        return RoutePlan.fromJson(json);
    }
}
