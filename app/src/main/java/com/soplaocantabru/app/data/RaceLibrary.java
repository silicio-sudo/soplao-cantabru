package com.soplaocantabru.app.data;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Catálogo de pruebas incluido en la app (assets/races.json). */
public final class RaceLibrary {

    private static List<Race> cache;
    private static String eventName = "Los 10.000 del Soplao";
    private static String eventDate = "";
    private static String eventDateIso = "";
    private static String note = "";

    private RaceLibrary() {
    }

    public static synchronized List<Race> all(Context context) {
        if (cache != null) return cache;
        List<Race> list = new ArrayList<>();
        try {
            String json = read(context, "races.json");
            JSONObject root = new JSONObject(json);
            eventName = root.optString("event", eventName);
            eventDate = root.optString("date", "");
            eventDateIso = root.optString("dateIso", "");
            note = root.optString("note", "");
            JSONArray arr = root.optJSONArray("races");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) list.add(Race.fromJson(o));
                }
            }
        } catch (Exception ignored) {
        }
        cache = Collections.unmodifiableList(list);
        return cache;
    }

    public static List<Race> byGroup(Context context, String group) {
        List<Race> out = new ArrayList<>();
        for (Race r : all(context)) {
            if (group == null || group.equals(r.group)) out.add(r);
        }
        return out;
    }

    public static Race byId(Context context, String id) {
        if (id == null) return null;
        for (Race r : all(context)) {
            if (id.equals(r.id)) return r;
        }
        return null;
    }

    public static String eventName() {
        return eventName;
    }

    public static String eventDate() {
        return eventDate;
    }

    public static String eventDateIso() {
        return eventDateIso;
    }

    public static String note() {
        return note;
    }

    private static String read(Context context, String asset) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open(asset), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) sb.append(line).append('\n');
        }
        return sb.toString();
    }
}

