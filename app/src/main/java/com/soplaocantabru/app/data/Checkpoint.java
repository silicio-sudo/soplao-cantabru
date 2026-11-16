package com.soplaocantabru.app.data;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Punto del rutómetro: control, avituallamiento, agua, sanitario o mecánico.
 */
public class Checkpoint {

    public static final int CONTROL = 1;
    public static final int WATER = 2;
    public static final int LIQUID = 4;
    public static final int SOLID = 8;
    public static final int MEDICAL = 16;
    public static final int MECHANIC = 32;
    public static final int START = 64;
    public static final int FINISH = 128;

    public String name = "";
    public double km;
    public int types;
    public int cutoffMin = -1;   // minutos desde medianoche
    public String cutoff = "";

    public boolean has(int type) {
        return (types & type) != 0;
    }

    public boolean isCutoff() {
        return cutoffMin >= 0;
    }

    /** Etiqueta corta para la lista y para la voz. */
    public String typeLabel() {
        StringBuilder sb = new StringBuilder();
        if (has(START)) sb.append("SALIDA");
        if (has(FINISH)) sb.append(sb.length() > 0 ? " · " : "").append("META");
        if (has(WATER)) sb.append(sb.length() > 0 ? " · " : "").append("AGUA");
        if (has(LIQUID)) sb.append(sb.length() > 0 ? " · " : "").append("LÍQUIDO");
        if (has(SOLID)) sb.append(sb.length() > 0 ? " · " : "").append("SÓLIDO");
        if (has(MEDICAL)) sb.append(sb.length() > 0 ? " · " : "").append("SANITARIO");
        if (has(MECHANIC)) sb.append(sb.length() > 0 ? " · " : "").append("MECÁNICO");
        if (sb.length() == 0 && has(CONTROL)) sb.append("CONTROL");
        return sb.toString();
    }

    /** Texto natural para el anuncio de voz. */
    public String spokenTypes() {
        StringBuilder sb = new StringBuilder();
        if (has(LIQUID) && has(SOLID)) sb.append("avituallamiento líquido y sólido");
        else if (has(LIQUID)) sb.append("avituallamiento líquido");
        else if (has(SOLID)) sb.append("avituallamiento sólido");
        if (has(WATER)) {
            if (sb.length() > 0) sb.append(" y ");
            sb.append("punto de agua");
        }
        if (has(MEDICAL)) {
            if (sb.length() > 0) sb.append(", ");
            sb.append("asistencia sanitaria");
        }
        if (has(MECHANIC)) {
            if (sb.length() > 0) sb.append(", ");
            sb.append("asistencia mecánica");
        }
        if (sb.length() == 0) sb.append(has(FINISH) ? "meta" : "control de paso");
        return sb.toString();
    }

    public String icon() {
        if (has(START)) return "🏁";
        if (has(FINISH)) return "🏆";
        if (has(MECHANIC)) return "🔧";
        if (has(MEDICAL)) return "✚";
        if (has(SOLID) && has(LIQUID)) return "🥤";
        if (has(SOLID)) return "🍞";
        if (has(LIQUID)) return "🥤";
        if (has(WATER)) return "💧";
        return "•";
    }

    public static Checkpoint fromJson(JSONObject o) {
        Checkpoint c = new Checkpoint();
        c.name = o.optString("n");
        c.km = o.optDouble("km", 0);
        c.cutoff = o.optString("cutoff", "");
        c.cutoffMin = parseClock(c.cutoff);
        JSONArray arr = o.optJSONArray("t");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                c.types |= parseType(arr.optString(i));
            }
        }
        return c;
    }

    private static int parseType(String s) {
        if ("start".equals(s)) return START;
        if ("finish".equals(s)) return FINISH;
        if ("water".equals(s)) return WATER;
        if ("liquid".equals(s)) return LIQUID;
        if ("solid".equals(s)) return SOLID;
        if ("medical".equals(s)) return MEDICAL;
        if ("mechanic".equals(s)) return MECHANIC;
        return CONTROL;
    }

    public static int parseClock(String text) {
        if (text == null) return -1;
        String t = text.trim();
        int h = t.indexOf(':');
        if (h <= 0) return -1;
        try {
            int hh = Integer.parseInt(t.substring(0, h).trim());
            int mm = Integer.parseInt(t.substring(h + 1).trim());
            return hh * 60 + mm;
        } catch (Exception e) {
            return -1;
        }
    }
}

