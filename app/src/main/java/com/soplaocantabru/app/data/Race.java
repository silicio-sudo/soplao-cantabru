package com.soplaocantabru.app.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Una prueba (distancia y modalidad) con su track y sus puntos de control.
 * Los datos salen del rutómetro oficial de Los 10.000 del Soplao.
 */
public class Race {

    public String id = "";
    public String name = "";
    public String family = "";
    public String group = "bike";       // bike | trail
    public String discipline = "";
    public String track = "";
    public String start = "08:00";
    public String blurb = "";
    public double km;
    public double gain;
    public double loss;
    public boolean estimated;
    public final List<Checkpoint> checkpoints = new ArrayList<>();

    public boolean isBike() {
        return "bike".equals(group);
    }

    /** Minutos desde medianoche de la hora de salida oficial. */
    public int startMinutes() {
        try {
            String[] p = start.split(":");
            return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
        } catch (Exception e) {
            return 8 * 60;
        }
    }

    public Checkpoint checkpointAt(int index) {
        if (index < 0 || index >= checkpoints.size()) return null;
        return checkpoints.get(index);
    }

    public static Race fromJson(JSONObject o) {
        Race r = new Race();
        r.id = o.optString("id");
        r.name = o.optString("name");
        r.family = o.optString("family");
        r.group = o.optString("group", "bike");
        r.discipline = o.optString("discipline");
        r.track = o.optString("track");
        r.start = o.optString("start", "08:00");
        r.blurb = o.optString("blurb");
        r.km = o.optDouble("km", 0);
        r.gain = o.optDouble("gain", 0);
        r.loss = o.optDouble("loss", 0);
        r.estimated = o.optBoolean("estimated", false);
        JSONArray cps = o.optJSONArray("checkpoints");
        if (cps != null) {
            for (int i = 0; i < cps.length(); i++) {
                JSONObject c = cps.optJSONObject(i);
                if (c != null) r.checkpoints.add(Checkpoint.fromJson(c));
            }
        }
        return r;
    }
}

