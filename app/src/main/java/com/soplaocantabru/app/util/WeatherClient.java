package com.soplaocantabru.app.util;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.soplaocantabru.app.route.RoutePlan;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Tiempo actual y previsión a lo largo de una ruta usando Open-Meteo
 * (gratuito, sin API key).
 */
public final class WeatherClient {

    public interface Callback {
        void onResult(Weather weather);
    }

    public interface RouteCallback {
        void onResult(RouteForecast forecast);
    }

    public interface NowCallback {
        void onResult(Now now);
    }

    public static class Now {
        public double temperature;
        public double feelsLike;
        public double rainProb;
        public double precipitation;
        public double windKmh;
        public int code;
        public String description = "";
    }

    public static class Weather {
        public double temperature;
        public double feelsLike;
        public double windKmh;
        public double precipitation;
        public int humidity;
        public int code;
        public String description;
    }

    public static class RoutePoint {
        public double km;
        public double lat;
        public double lon;
        public long etaMs;
        public double temperature;
        public double precipitation;
        public double probability;
        public double windKmh;
        public double windDir;
        public int code;
        public String description;
        public boolean rain;
    }

    public static class RouteForecast {
        public final List<RoutePoint> points = new ArrayList<>();
        public boolean rain;
        public int rainyCount;
        public double maxProbability;
        public double maxPrecipitation;
        public RoutePoint firstRain;
        public long departureMs;
        public String error;
    }

    private static final Map<String, Weather> CACHE = new HashMap<>();

    private WeatherClient() {
    }

    public static void fetch(Context context, double lat, double lon, Callback callback) {
        if (lat == 0 && lon == 0) return;
        String key = String.format(Locale.US, "%.3f,%.3f", lat, lon);
        synchronized (CACHE) {
            Weather cached = CACHE.get(key);
            if (cached != null) {
                callback.onResult(cached);
                return;
            }
        }

        Context app = context.getApplicationContext();
        new Thread(() -> {
            Weather weather = null;
            HttpURLConnection connection = null;
            try {
                String url = "https://api.open-meteo.com/v1/forecast?latitude="
                        + String.format(Locale.US, "%.5f", lat)
                        + "&longitude=" + String.format(Locale.US, "%.5f", lon)
                        + "&current=temperature_2m,apparent_temperature,"
                        + "relative_humidity_2m,precipitation,weather_code,wind_speed_10m"
                        + "&timezone=auto";
                connection = (HttpURLConnection) new URL(url).openConnection();
                connection.setConnectTimeout(6000);
                connection.setReadTimeout(6000);
                connection.setRequestProperty("User-Agent", "Soplao Cántabru/1.8");

                if (connection.getResponseCode() == 200) {
                    StringBuilder body = new StringBuilder();
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                            connection.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) body.append(line);
                    }
                    JSONObject root = new JSONObject(body.toString());
                    JSONObject current = root.getJSONObject("current");
                    Weather w = new Weather();
                    w.temperature = current.optDouble("temperature_2m", 0);
                    w.feelsLike = current.optDouble("apparent_temperature", w.temperature);
                    w.humidity = current.optInt("relative_humidity_2m", 0);
                    w.precipitation = current.optDouble("precipitation", 0);
                    w.code = current.optInt("weather_code", 0);
                    w.windKmh = current.optDouble("wind_speed_10m", 0);
                    w.description = describe(w.code);
                    weather = w;
                    synchronized (CACHE) {
                        CACHE.put(key, w);
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (connection != null) connection.disconnect();
            }

            final Weather result = weather;
            if (result != null) {
                new Handler(Looper.getMainLooper()).post(() -> callback.onResult(result));
            }
        }, "Soplao Cántabru-weather").start();
    }

    /**
     * Previsión por horas en varios puntos de la ruta. Calcula la hora de paso
     * de cada punto con la duración estimada de OSRM y busca la hora concreta
     * en la que el usuario estará allí.
     */
    public static void fetchRouteForecast(Context context, RoutePlan plan,
                                          long departureMs, RouteCallback callback) {
        if (plan == null || plan.points.size() < 2) {
            RouteForecast empty = new RouteForecast();
            empty.error = "Primero calcula una ruta.";
            callback.onResult(empty);
            return;
        }
        final long now = System.currentTimeMillis();
        if (departureMs > now + 16L * 24 * 3600 * 1000) {
            RouteForecast late = new RouteForecast();
            late.error = "El pronóstico solo llega a unos 16 días.";
            callback.onResult(late);
            return;
        }

        Context app = context.getApplicationContext();
        new Thread(() -> {
            RouteForecast forecast;
            HttpURLConnection conn = null;
            try {
                double totalM = plan.totalDistance();
                double totalKm = Math.max(0.1, totalM / 1000.0);
                int count = Math.max(4, Math.min(16, (int) Math.ceil(totalKm / 5.0) + 1));
                List<RoutePoint> samples = new ArrayList<>();
                int pointIndex = 0;
                for (int i = 0; i < count; i++) {
                    double target = totalM * i / (double) (count - 1);
                    while (pointIndex < plan.points.size() - 1
                            && plan.points.get(pointIndex + 1).dist < target) {
                        pointIndex++;
                    }
                    RoutePlan.Point p = plan.points.get(pointIndex);
                    RoutePoint rp = new RoutePoint();
                    rp.lat = p.lat;
                    rp.lon = p.lon;
                    rp.km = target / 1000.0;
                    rp.etaMs = plan.departureEta(departureMs, target);
                    samples.add(rp);
                }

                StringBuilder lats = new StringBuilder();
                StringBuilder lons = new StringBuilder();
                for (int i = 0; i < samples.size(); i++) {
                    if (i > 0) {
                        lats.append(',');
                        lons.append(',');
                    }
                    lats.append(String.format(Locale.US, "%.5f", samples.get(i).lat));
                    lons.append(String.format(Locale.US, "%.5f", samples.get(i).lon));
                }
                int days = Math.min(16, Math.max(2,
                        (int) Math.ceil((departureMs - now) / 86400000.0) + 2));
                String url = "https://api.open-meteo.com/v1/forecast?latitude=" + lats
                        + "&longitude=" + lons
                        + "&hourly=temperature_2m,precipitation,precipitation_probability,"
                        + "weather_code,wind_speed_10m,wind_direction_10m"
                        + "&wind_speed_unit=kmh&timezone=UTC&forecast_days=" + days;
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(18000);
                conn.setRequestProperty("User-Agent", "Soplao Cántabru/1.8");
                conn.setRequestProperty("Accept", "application/json");
                if (conn.getResponseCode() != 200) {
                    RouteForecast failed = new RouteForecast();
                    failed.error = "El servicio del tiempo no responde (HTTP "
                            + conn.getResponseCode() + ").";
                    forecast = failed;
                } else {
                    String body = read(conn);
                    JSONArray locations;
                    if (body.trim().startsWith("[")) {
                        locations = new JSONArray(body);
                    } else {
                        locations = new JSONArray();
                        locations.put(new JSONObject(body));
                    }
                    forecast = parseForecast(locations, samples, departureMs);
                }
            } catch (Exception e) {
                RouteForecast failed = new RouteForecast();
                failed.error = "Sin conexión: no se pudo consultar el tiempo.";
                forecast = failed;
            } finally {
                if (conn != null) conn.disconnect();
            }

            final RouteForecast result = forecast;
            new Handler(Looper.getMainLooper()).post(() -> callback.onResult(result));
        }, "Soplao Cántabru-route-weather").start();
    }

    /**
     * Tiempo actual + probabilidad de lluvia de las próximas horas, para los
     * avisos de cambio durante la prueba.
     */
    public static void fetchNow(Context context, double lat, double lon, NowCallback callback) {
        if (lat == 0 && lon == 0) return;
        new Thread(() -> {
            Now result = null;
            HttpURLConnection conn = null;
            try {
                String url = "https://api.open-meteo.com/v1/forecast?latitude="
                        + String.format(Locale.US, "%.5f", lat)
                        + "&longitude=" + String.format(Locale.US, "%.5f", lon)
                        + "&current=temperature_2m,apparent_temperature,precipitation,"
                        + "weather_code,wind_speed_10m"
                        + "&hourly=precipitation_probability"
                        + "&forecast_days=1&timezone=auto";
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(7000);
                conn.setReadTimeout(9000);
                conn.setRequestProperty("User-Agent", "SoplaoCantabru/1.0");
                if (conn.getResponseCode() == 200) {
                    JSONObject root = new JSONObject(read(conn));
                    JSONObject current = root.optJSONObject("current");
                    if (current != null) {
                        Now n = new Now();
                        n.temperature = current.optDouble("temperature_2m", 0);
                        n.feelsLike = current.optDouble("apparent_temperature", n.temperature);
                        n.precipitation = current.optDouble("precipitation", 0);
                        n.code = current.optInt("weather_code", 0);
                        n.windKmh = current.optDouble("wind_speed_10m", 0);
                        n.description = describe(n.code);
                        JSONObject hourly = root.optJSONObject("hourly");
                        if (hourly != null) {
                            JSONArray probs = hourly.optJSONArray("precipitation_probability");
                            String nowText = current.optString("time", "");
                            JSONArray times = hourly.optJSONArray("time");
                            int start = 0;
                            if (times != null && nowText.length() >= 13) {
                                String hour = nowText.substring(0, 13);
                                for (int i = 0; i < times.length(); i++) {
                                    String t = times.optString(i, "");
                                    if (t.length() >= 13 && t.substring(0, 13).compareTo(hour) >= 0) {
                                        start = i;
                                        break;
                                    }
                                }
                            }
                            double max = 0;
                            for (int i = start; i < Math.min(start + 3, probs == null ? 0 : probs.length()); i++) {
                                max = Math.max(max, opt(probs, i));
                            }
                            n.rainProb = max;
                        }
                        result = n;
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
            final Now value = result;
            if (value != null) {
                new Handler(Looper.getMainLooper()).post(() -> callback.onResult(value));
            }
        }, "soplaocantabru-weather-now").start();
    }

    private static RouteForecast parseForecast(JSONArray locations, List<RoutePoint> samples,
                                               long departureMs) {
        RouteForecast result = new RouteForecast();
        result.departureMs = departureMs;
        for (int i = 0; i < samples.size(); i++) {
            RoutePoint rp = samples.get(i);
            if (i >= locations.length()) {
                result.points.add(rp);
                continue;
            }
            JSONObject loc = locations.optJSONObject(i);
            JSONObject hourly = loc == null ? null : loc.optJSONObject("hourly");
            if (hourly == null) {
                result.points.add(rp);
                continue;
            }
            JSONArray times = hourly.optJSONArray("time");
            if (times == null || times.length() == 0) {
                result.points.add(rp);
                continue;
            }
            long first = parseUtc(times.optString(0, ""));
            if (first <= 0) {
                result.points.add(rp);
                continue;
            }
            double hourPos = (rp.etaMs - first) / 3600000.0;
            int last = times.length() - 1;
            int i0 = (int) Math.floor(hourPos);
            if (i0 < 0) i0 = 0;
            if (i0 > last) i0 = last;
            int i1 = Math.min(i0 + 1, last);
            double f = hourPos - i0;
            if (f < 0) f = 0;
            if (f > 1) f = 1;

            rp.temperature = lerp(hourly.optJSONArray("temperature_2m"), i0, i1, f);
            rp.precipitation = lerp(hourly.optJSONArray("precipitation"), i0, i1, f);
            rp.probability = lerp(hourly.optJSONArray("precipitation_probability"), i0, i1, f);
            rp.windKmh = lerp(hourly.optJSONArray("wind_speed_10m"), i0, i1, f);
            rp.windDir = lerp(hourly.optJSONArray("wind_direction_10m"), i0, i1, f);
            JSONArray codes = hourly.optJSONArray("weather_code");
            rp.code = codes == null ? 0 : (int) Math.round(opt(codes, f < 0.5 ? i0 : i1));
            rp.description = describe(rp.code);
            rp.rain = isRainCode(rp.code) || rp.precipitation >= 0.15;
            result.points.add(rp);

            if (rp.probability > result.maxProbability) result.maxProbability = rp.probability;
            if (rp.precipitation > result.maxPrecipitation) {
                result.maxPrecipitation = rp.precipitation;
            }
            if (rp.rain) {
                result.rainyCount++;
                result.rain = true;
                if (result.firstRain == null) result.firstRain = rp;
            }
        }
        return result;
    }

    private static double lerp(JSONArray array, int i0, int i1, double f) {
        if (array == null || array.length() == 0) return 0;
        double a = opt(array, i0);
        double b = opt(array, i1);
        return a + (b - a) * f;
    }

    private static double opt(JSONArray array, int index) {
        if (array == null || array.length() == 0) return 0;
        if (index < 0) index = 0;
        if (index >= array.length()) index = array.length() - 1;
        return array.optDouble(index, 0);
    }

    private static long parseUtc(String text) {
        if (text == null || text.length() < 16) return 0;
        try {
            int year = Integer.parseInt(text.substring(0, 4));
            int month = Integer.parseInt(text.substring(5, 7));
            int day = Integer.parseInt(text.substring(8, 10));
            int hour = Integer.parseInt(text.substring(11, 13));
            int minute = Integer.parseInt(text.substring(14, 16));
            Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US);
            cal.clear();
            cal.set(year, month - 1, day, hour, minute, 0);
            return cal.getTimeInMillis();
        } catch (Exception e) {
            return 0;
        }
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

    private static boolean isRainCode(int code) {
        if (code >= 51 && code <= 67) return true;
        if (code >= 71 && code <= 77) return true;
        if (code >= 80 && code <= 86) return true;
        return code >= 95;
    }

    public static String describe(int code) {
        if (code == 0) return "Despejado";
        if (code == 1) return "Mayormente despejado";
        if (code == 2) return "Parcialmente nublado";
        if (code == 3) return "Nublado";
        if (code == 45 || code == 48) return "Niebla";
        if (code >= 51 && code <= 57) return "Llovizna";
        if (code >= 61 && code <= 67) return "Lluvia";
        if (code >= 71 && code <= 77) return "Nieve";
        if (code >= 80 && code <= 82) return "Chubascos";
        if (code >= 85 && code <= 86) return "Nieve fuerte";
        if (code >= 95) return "Tormenta";
        return "Meteo variable";
    }

    public static String icon(int code) {
        if (code == 0 || code == 1) return "☀️";
        if (code == 2) return "⛅";
        if (code == 3) return "☁️";
        if (code == 45 || code == 48) return "🌫️";
        if (code >= 51 && code <= 67) return "🌧️";
        if (code >= 71 && code <= 77) return "🌨️";
        if (code >= 80 && code <= 82) return "🌦️";
        if (code >= 85 && code <= 86) return "❄️";
        if (code >= 95) return "⛈️";
        return "🌡️";
    }
}
