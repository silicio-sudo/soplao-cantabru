package com.soplaocantabru.app.data;

/** Totales de un periodo (mes, trimestre o año) con su etiqueta. */
public class PeriodStats {

    public String label = "";
    public long fromMs;
    public long toMs;
    public int count;
    public double distanceM;
    public long seconds;
    public double elevGain;

    public static PeriodStats from(String label, Stats s) {
        PeriodStats p = new PeriodStats();
        p.label = label;
        if (s != null) {
            p.count = s.count;
            p.distanceM = s.distanceM;
            p.seconds = s.seconds;
            p.elevGain = s.elevGain;
        }
        return p;
    }

    public double km() {
        return distanceM / 1000.0;
    }

    public boolean hasData() {
        return count > 0;
    }
}
