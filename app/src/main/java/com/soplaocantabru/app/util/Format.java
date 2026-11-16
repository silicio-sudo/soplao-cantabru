package com.soplaocantabru.app.util;

import com.soplaocantabru.app.Sport;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class Format {

    private static final Locale ES = new Locale("es", "ES");

    private Format() {
    }

    public static String duration(long seconds) {
        if (seconds < 0) seconds = 0;
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        long s = seconds % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    public static String durationShort(long seconds) {
        long h = seconds / 3600;
        long m = (seconds % 3600) / 60;
        if (h > 0) return h + " h " + m + " min";
        return Math.max(1, m) + " min";
    }

    public static String distance(double meters) {
        if (meters < 1000) {
            return String.format(ES, "%.0f m", meters);
        }
        return String.format(ES, "%.2f km", meters / 1000.0);
    }

    public static String distanceValue(double meters) {
        if (meters < 1000) {
            return String.format(ES, "%.0f", meters);
        }
        return String.format(ES, "%.2f", meters / 1000.0);
    }

    public static String distanceUnit(double meters) {
        return meters < 1000 ? "m" : "km";
    }

    public static String pace(double metersPerSecond) {
        if (metersPerSecond < 0.25) return "--:--";
        double secPerKm = 1000.0 / metersPerSecond;
        if (secPerKm > 5999) return "--:--";
        int total = (int) Math.round(secPerKm);
        int m = total / 60;
        int s = total % 60;
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    public static String speed(double metersPerSecond) {
        return String.format(ES, "%.1f", metersPerSecond * 3.6);
    }

    public static String elevation(double meters) {
        return String.format(ES, "%.0f m", meters);
    }

    public static String number(double value, int decimals) {
        return String.format(ES, "%." + decimals + "f", value);
    }

    public static String calories(int kcal) {
        return kcal + " kcal";
    }

    public static String date(long millis) {
        SimpleDateFormat f = new SimpleDateFormat("EEE d MMM · HH:mm", ES);
        String s = f.format(new Date(millis));
        return capitalize(s);
    }

    public static String dateLong(long millis) {
        SimpleDateFormat f = new SimpleDateFormat("EEEE, d 'de' MMMM 'de' yyyy · HH:mm", ES);
        return capitalize(f.format(new Date(millis)));
    }

    public static String day(long millis) {
        SimpleDateFormat f = new SimpleDateFormat("d MMM", ES);
        return f.format(new Date(millis));
    }

    public static String time(long millis) {
        SimpleDateFormat f = new SimpleDateFormat("HH:mm", ES);
        return f.format(new Date(millis));
    }

    public static String autoName(String sport, long millis) {
        int hour = Integer.parseInt(new SimpleDateFormat("H", Locale.US).format(new Date(millis)));
        String moment;
        if (hour < 6) moment = "de madrugada";
        else if (hour < 12) moment = "de la mañana";
        else if (hour < 15) moment = "del mediodía";
        else if (hour < 20) moment = "de la tarde";
        else moment = "de la noche";

        if (Sport.BIKE.equals(sport)) return "Salida en bici " + moment;
        if (Sport.WALK.equals(sport)) return "Paseo " + moment;
        return "Carrera " + moment;
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
