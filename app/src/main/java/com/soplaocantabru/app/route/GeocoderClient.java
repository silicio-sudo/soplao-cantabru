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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Búsqueda de direcciones y lugares con Nominatim (OpenStreetMap), sin clave.
 * Se usa solo cuando el usuario escribe o toca el mapa.
 */
public final class GeocoderClient {

    private static final String BASE = "https://nominatim.openstreetmap.org/";
    private static final String UA = "Soplao Cántabru/1.8 (Android; com.soplaocantabru.app)";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static class Place {
        public String label;
        public String shortLabel;
        public double lat;
        public double lon;
    }

    public interface SearchCallback {
        void onResult(List<Place> places, String error);
    }

    public interface OneCallback {
        void onResult(Place place, String error);
    }

    private GeocoderClient() {
    }

    public static void search(Context context, String query, SearchCallback callback) {
        final String q = query == null ? "" : query.trim();
        if (q.length() < 3) {
            callback.onResult(new ArrayList<>(), null);
            return;
        }
        new Thread(() -> {
            List<Place> places = new ArrayList<>();
            String error = null;
            HttpURLConnection conn = null;
            try {
                String url = BASE + "search?format=json&limit=6&addressdetails=1"
                        + "&accept-language=es&q=" + URLEncoder.encode(q, "UTF-8");
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(9000);
                conn.setReadTimeout(12000);
                conn.setRequestProperty("User-Agent", UA);
                conn.setRequestProperty("Accept", "application/json");
                if (conn.getResponseCode() != 200) {
                    error = "No se pudo buscar la dirección.";
                } else {
                    String body = read(conn);
                    JSONArray arr = new JSONArray(body);
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i);
                        Place p = new Place();
                        p.label = o.optString("display_name", "");
                        p.lat = o.optDouble("lat", 0);
                        p.lon = o.optDouble("lon", 0);
                        p.shortLabel = shortLabel(o, p.label);
                        if (!p.label.isEmpty()) places.add(p);
                    }
                }
            } catch (Exception e) {
                error = "Sin conexión: no se pudo buscar la dirección.";
            } finally {
                if (conn != null) conn.disconnect();
            }
            final List<Place> result = places;
            final String message = error;
            MAIN.post(() -> callback.onResult(result, message));
        }, "Soplao Cántabru-geocode").start();
    }

    public static void reverse(Context context, double lat, double lon, OneCallback callback) {
        new Thread(() -> {
            Place place = null;
            String error = null;
            HttpURLConnection conn = null;
            try {
                String url = BASE + "reverse?format=json&zoom=18&addressdetails=1"
                        + "&accept-language=es&lat=" + String.format(Locale.US, "%.6f", lat)
                        + "&lon=" + String.format(Locale.US, "%.6f", lon);
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(9000);
                conn.setReadTimeout(12000);
                conn.setRequestProperty("User-Agent", UA);
                conn.setRequestProperty("Accept", "application/json");
                if (conn.getResponseCode() != 200) {
                    error = "No se pudo obtener la dirección.";
                } else {
                    JSONObject o = new JSONObject(read(conn));
                    if (!o.has("error")) {
                        place = new Place();
                        place.label = o.optString("display_name", "");
                        place.lat = lat;
                        place.lon = lon;
                        place.shortLabel = shortLabel(o, place.label);
                        if (place.shortLabel == null || place.shortLabel.isEmpty()) {
                            place.shortLabel = String.format(Locale.US, "%.5f, %.5f", lat, lon);
                        }
                    }
                }
            } catch (Exception e) {
                error = "Sin conexión: no se pudo obtener la dirección.";
            } finally {
                if (conn != null) conn.disconnect();
            }
            final Place result = place;
            final String message = error;
            MAIN.post(() -> callback.onResult(result, message));
        }, "Soplao Cántabru-reverse").start();
    }

    private static String shortLabel(JSONObject o, String fallback) {
        String name = o.optString("name", "");
        JSONObject address = o.optJSONObject("address");
        String city = "";
        if (address != null) {
            city = address.optString("city",
                    address.optString("town",
                            address.optString("village",
                                    address.optString("municipality", ""))));
            if (name.isEmpty()) {
                name = address.optString("road", address.optString("pedestrian", ""));
                String number = address.optString("house_number", "");
                if (!number.isEmpty()) name += " " + number;
            }
        }
        if (!name.isEmpty() && !city.isEmpty()) return name + " · " + city;
        if (!name.isEmpty()) return name;
        if (fallback == null) return "";
        int comma = fallback.indexOf(',');
        return comma > 0 ? fallback.substring(0, comma) : fallback;
    }

    private static String read(HttpURLConnection conn) throws Exception {
        StringBuilder body = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                conn.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) body.append(line);
        }
        return body.toString();
    }
}
