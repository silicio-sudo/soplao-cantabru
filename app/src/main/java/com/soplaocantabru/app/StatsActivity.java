package com.soplaocantabru.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.soplaocantabru.app.data.PeriodStats;
import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.Stats;
import com.soplaocantabru.app.ui.BarChartView;
import com.soplaocantabru.app.ui.Ui;
import com.soplaocantabru.app.util.Format;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Entrenos agrupados por mes, trimestre y año. Cada fila compara el periodo
 * con el mismo periodo del año anterior.
 */
public class StatsActivity extends Activity {

    private static final String[] MONTHS = {
            "ENERO", "FEBRERO", "MARZO", "ABRIL", "MAYO", "JUNIO",
            "JULIO", "AGOSTO", "SEPTIEMBRE", "OCTUBRE", "NOVIEMBRE", "DICIEMBRE"
    };
    private static final String[] MONTHS_SHORT = {
            "E", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D"
    };
    private static final String[] QUARTERS = {"T1", "T2", "T3", "T4"};
    private static final Locale ES_LOCALE = new Locale("es", "ES");

    private final TextView[] chips = new TextView[4];
    private String filter;
    private int year;
    private int minYear;
    private BarChartView bars;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_stats);

        year = Calendar.getInstance().get(Calendar.YEAR);
        long[] range = App.get(this).db().dataRange(null);
        minYear = range[0] > 0 ? yearOf(range[0]) : year;
        if (minYear > year) minYear = year;

        bars = findViewById(R.id.stats_bars);
        bars.setOnBarClickListener(index -> {
            if (index < 0 || index > 11) return;
            showPeriod(MONTHS[index] + " " + year,
                    startOfMonth(year, index), startOfMonth(year, index + 1));
        });
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_year_prev).setOnClickListener(v -> changeYear(-1));
        findViewById(R.id.btn_year_next).setOnClickListener(v -> changeYear(1));

        chips[0] = findViewById(R.id.filter_all);
        chips[1] = findViewById(R.id.filter_run);
        chips[2] = findViewById(R.id.filter_bike);
        chips[3] = findViewById(R.id.filter_walk);
        String[] values = new String[]{null, Sport.RUN, Sport.BIKE, Sport.WALK};
        for (int i = 0; i < chips.length; i++) {
            final String value = values[i];
            chips[i].setOnClickListener(v -> {
                filter = value;
                updateChips();
                load();
            });
        }
        updateChips();
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void changeYear(int delta) {
        int next = year + delta;
        if (next < minYear || next > Calendar.getInstance().get(Calendar.YEAR)) return;
        year = next;
        load();
    }

    private void updateChips() {
        String[] sports = Sport.all();
        for (int i = 0; i < chips.length; i++) {
            boolean selected = i == 0
                    ? filter == null
                    : filter != null && sports[i - 1].equals(filter);
            chips[i].setBackgroundResource(selected ? R.drawable.chip_on : R.drawable.chip_off);
            chips[i].setTextColor(selected ? Color.WHITE : getColor(R.color.muted));
        }
    }

    private void load() {
        if (year < minYear) year = minYear;
        ((TextView) findViewById(R.id.stats_year)).setText(String.valueOf(year));
        findViewById(R.id.btn_year_prev).setAlpha(year > minYear ? 1f : 0.35f);
        findViewById(R.id.btn_year_next).setAlpha(
                year < Calendar.getInstance().get(Calendar.YEAR) ? 1f : 0.35f);

        long from = startOfYear(year);
        long to = startOfYear(year + 1);
        PeriodStats current = period(from, to);
        PeriodStats previous = previousPeriod(from, to);
        bindSummary(current, previous);
        bindBars();
        bindMonths();
        bindQuarters();
        bindYears();
    }

    private void bindSummary(PeriodStats current, PeriodStats previous) {
        ((TextView) findViewById(R.id.year_distance))
                .setText(Format.number(current.km(), 1) + " km");
        ((TextView) findViewById(R.id.year_time))
                .setText(Format.durationShort(current.seconds));
        ((TextView) findViewById(R.id.year_count)).setText(String.valueOf(current.count));
        ((TextView) findViewById(R.id.year_elev))
                .setText(Format.number(current.elevGain, 0) + " m");

        TextView compare = findViewById(R.id.year_compare);
        if (!previous.hasData()) {
            compare.setText(current.hasData()
                    ? "Aún no hay datos de " + (year - 1) + " para comparar."
                    : "Sin actividades en " + year + ".");
            compare.setTextColor(getColor(R.color.muted));
            return;
        }
        double km = percent(current.distanceM, previous.distanceM);
        double time = percent(current.seconds, previous.seconds);
        double elev = percent(current.elevGain, previous.elevGain);
        String reference = year == Calendar.getInstance().get(Calendar.YEAR)
                ? "Vs mismo periodo de " + (year - 1)
                : "Vs " + (year - 1);
        compare.setText(reference + ":  "
                + "km " + pctText(km) + "  ·  tiempo " + pctText(time)
                + "  ·  desnivel " + pctText(elev));
        compare.setTextColor(km >= 0 ? getColor(R.color.green) : getColor(R.color.red));
    }

    private void bindBars() {
        double[] values = new double[12];
        long now = System.currentTimeMillis();
        for (int m = 0; m < 12; m++) {
            long from = startOfMonth(year, m);
            if (from > now) continue;
            values[m] = period(from, startOfMonth(year, m + 1)).km();
        }
        int highlight = -1;
        Calendar today = Calendar.getInstance();
        if (year == today.get(Calendar.YEAR)) {
            highlight = today.get(Calendar.MONTH);
        }
        bars.setData(values, MONTHS_SHORT, highlight);
    }

    private void bindMonths() {
        LinearLayout container = findViewById(R.id.months_container);
        container.removeAllViews();
        long now = System.currentTimeMillis();
        boolean first = true;
        for (int m = 0; m < 12; m++) {
            long from = startOfMonth(year, m);
            if (from > now) break;
            long to = startOfMonth(year, m + 1);
            PeriodStats cur = period(from, to);
            PeriodStats prev = previousPeriod(from, to);
            if (!first) container.addView(Ui.divider(this));
            addPeriodRow(container, MONTHS[m], MONTHS[m] + " " + year, cur, prev,
                    String.valueOf(year - 1), from, to);
            first = false;
        }
        if (first) {
            container.addView(Ui.text(this, "Sin actividades en " + year + ".", 11,
                    getColor(R.color.muted), false));
        }
    }

    private void bindQuarters() {
        LinearLayout container = findViewById(R.id.quarters_container);
        container.removeAllViews();
        long now = System.currentTimeMillis();
        boolean first = true;
        for (int q = 0; q < 4; q++) {
            long from = startOfMonth(year, q * 3);
            if (from > now) break;
            long to = startOfMonth(year, q * 3 + 3);
            PeriodStats cur = period(from, to);
            PeriodStats prev = previousPeriod(from, to);
            String label = QUARTERS[q] + " · " + shortMonth(q * 3) + "–" + shortMonth(q * 3 + 2);
            if (!first) container.addView(Ui.divider(this));
            addPeriodRow(container, label, label + " " + year, cur, prev,
                    String.valueOf(year - 1), from, to);
            first = false;
        }
        if (first) {
            container.addView(Ui.text(this, "Sin actividades en " + year + ".", 11,
                    getColor(R.color.muted), false));
        }
    }

    private void bindYears() {
        LinearLayout container = findViewById(R.id.years_container);
        container.removeAllViews();
        List<PeriodStats> years = App.get(this).db().yearlyTotals(filter);
        if (years.isEmpty()) {
            container.addView(Ui.text(this, "Todavía no hay actividades guardadas.", 11,
                    getColor(R.color.muted), false));
            return;
        }
        boolean first = true;
        for (int i = years.size() - 1; i >= 0; i--) {
            int y = parseInt(years.get(i).label);
            if (y <= 0) continue;
            PeriodStats cur = period(startOfYear(y), startOfYear(y + 1));
            PeriodStats prev = previousPeriod(startOfYear(y), startOfYear(y + 1));
            if (!first) container.addView(Ui.divider(this));
            addPeriodRow(container, String.valueOf(y), String.valueOf(y), cur, prev,
                    String.valueOf(y - 1), startOfYear(y), startOfYear(y + 1));
            first = false;
        }
    }

    private void addPeriodRow(LinearLayout container, String title, String dialogTitle,
                              PeriodStats cur, PeriodStats prev, String previousLabel,
                              final long fromMs, final long toMs) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        left.addView(Ui.text(this, cur.hasData() ? title + "  ›" : title, 12,
                getColor(R.color.text), true));

        String subtitle;
        if (cur.hasData()) {
            subtitle = cur.count + (cur.count == 1 ? " salida" : " salidas")
                    + " · " + Format.durationShort(cur.seconds)
                    + " · +" + Format.number(cur.elevGain, 0) + " m";
        } else {
            subtitle = "Sin actividades";
        }
        TextView sub = Ui.text(this, subtitle, 9, getColor(R.color.muted), false);
        sub.setPadding(0, Ui.dp(this, 2), 0, 0);
        left.addView(sub);
        row.addView(left);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);

        TextView value = Ui.text(this, cur.hasData()
                        ? Format.number(cur.km(), 1) + " km" : "—",
                15, cur.hasData() ? getColor(R.color.text) : getColor(R.color.muted2), true);
        value.setGravity(Gravity.END);
        right.addView(value);

        TextView delta = Ui.text(this, deltaText(cur, prev, previousLabel), 9,
                deltaColor(cur, prev), true);
        delta.setGravity(Gravity.END);
        delta.setPadding(0, Ui.dp(this, 2), 0, 0);
        right.addView(delta);
        row.addView(right);

        if (cur.hasData()) {
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> showPeriod(dialogTitle, fromMs, toMs));
        }
        container.addView(row);
    }

    /** Lista las actividades de un mes, trimestre o año concreto. */
    private void showPeriod(String title, long fromMs, long toMs) {
        final List<Ride> rides = App.get(this).db().ridesBetween(fromMs, toMs, filter);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 10);
        box.setPadding(pad, pad / 2, pad, pad / 2);

        if (rides.isEmpty()) {
            box.addView(Ui.text(this, "Sin actividades en este periodo.", 12,
                    getColor(R.color.muted), false));
        } else {
            double km = 0;
            long seconds = 0;
            for (Ride r : rides) {
                km += r.distanceM;
                seconds += r.durationS;
            }
            box.addView(Ui.text(this,
                    rides.size() + (rides.size() == 1 ? " salida" : " salidas")
                            + " · " + Format.number(km / 1000.0, 1) + " km · "
                            + Format.durationShort(seconds),
                    11, getColor(R.color.muted), false));
            box.addView(Ui.divider(this));
        }

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        int rowHeight = Ui.dp(this, 58);
        int content = Ui.dp(this, 40) + rides.size() * rowHeight;
        int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.6);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.min(content, maxHeight)));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(scroll)
                .setPositiveButton("CERRAR", null)
                .create();

        for (Ride r : rides) {
            box.addView(Ui.rideRow(this, r, v -> {
                dialog.dismiss();
                Intent intent = new Intent(this, DetailActivity.class);
                intent.putExtra("activity_id", r.id);
                startActivity(intent);
            }));
        }
        dialog.show();
    }

    private String deltaText(PeriodStats cur, PeriodStats prev, String previousLabel) {
        if (!cur.hasData()) return "";
        boolean partial = cur.toMs > System.currentTimeMillis();
        String label = partial ? previousLabel + " (parcial)" : previousLabel;
        if (!prev.hasData()) return "sin datos " + label;
        double pct = percent(cur.distanceM, prev.distanceM);
        return pctText(pct) + " vs " + label;
    }

    private int deltaColor(PeriodStats cur, PeriodStats prev) {
        if (!cur.hasData() || !prev.hasData()) return getColor(R.color.muted2);
        return percent(cur.distanceM, prev.distanceM) >= 0
                ? getColor(R.color.green) : getColor(R.color.red);
    }

    private static double percent(double current, double previous) {
        if (previous <= 0) return 0;
        return (current - previous) / previous * 100.0;
    }

    private static String pctText(double pct) {
        String sign = pct >= 0 ? "+" : "";
        return sign + Format.number(pct, 1) + " %";
    }

    private PeriodStats period(long from, long to) {
        long now = System.currentTimeMillis();
        PeriodStats p = new PeriodStats();
        p.fromMs = from;
        p.toMs = to;
        if (from > now) return p;
        long end = Math.min(to, now + 1);
        Stats s = App.get(this).db().statsBetween(from, end, filter);
        p.count = s.count;
        p.distanceM = s.distanceM;
        p.seconds = s.seconds;
        p.elevGain = s.elevGain;
        return p;
    }

    /**
     * Mismo rango un año antes. Si el periodo actual está sin terminar, se corta
     * también el periodo anterior para comparar de forma justa.
     */
    private PeriodStats previousPeriod(long from, long to) {
        long now = System.currentTimeMillis();
        PeriodStats p = new PeriodStats();
        if (from > now) return p;
        long end = Math.min(to, now + 1);
        long prevFrom = shiftYears(from, -1);
        long prevTo = shiftYears(end, -1);
        Stats s = App.get(this).db().statsBetween(prevFrom, prevTo, filter);
        p.fromMs = prevFrom;
        p.toMs = prevTo;
        p.count = s.count;
        p.distanceM = s.distanceM;
        p.seconds = s.seconds;
        p.elevGain = s.elevGain;
        return p;
    }

    private long startOfYear(int y) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, Calendar.JANUARY, 1);
        return c.getTimeInMillis();
    }

    private long startOfMonth(int y, int month) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, month, 1);
        return c.getTimeInMillis();
    }

    private long shiftYears(long ms, int delta) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        c.add(Calendar.YEAR, delta);
        return c.getTimeInMillis();
    }

    private int yearOf(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return c.get(Calendar.YEAR);
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (Exception e) {
            return -1;
        }
    }

    private String shortMonth(int month) {
        String full = MONTHS[month % 12].toLowerCase(ES_LOCALE);
        return full.substring(0, 3);
    }
}
