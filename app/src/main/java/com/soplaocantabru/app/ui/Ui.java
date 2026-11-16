package com.soplaocantabru.app.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.soplaocantabru.app.R;
import com.soplaocantabru.app.data.Effort;
import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.Segment;
import com.soplaocantabru.app.util.Format;

public final class Ui {

    private Ui() {
    }

    public static int dp(Context c, float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    public static TextView text(Context c, CharSequence value, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    public static TextView label(Context c, String value) {
        TextView t = text(c, value, 9, c.getColor(R.color.muted), true);
        t.setLetterSpacing(0.1f);
        return t;
    }

    /** Chip reutilizable para selecciones (deporte, radio, detalle de mapa...). */
    public static TextView chip(Context c, String value, boolean selected, View.OnClickListener listener) {
        TextView t = new TextView(c);
        t.setText(value);
        t.setTextSize(12);
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setBackgroundResource(selected ? R.drawable.chip_on : R.drawable.chip_off);
        t.setTextColor(selected ? c.getColor(R.color.white) : c.getColor(R.color.muted));
        t.setGravity(android.view.Gravity.CENTER);
        t.setPadding(dp(c, 13), dp(c, 9), dp(c, 13), dp(c, 9));
        t.setClickable(true);
        t.setFocusable(true);
        if (listener != null) t.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(c, 7);
        t.setLayoutParams(lp);
        return t;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(c.getColor(R.color.divider));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(c, 1));
        lp.topMargin = dp(c, 10);
        lp.bottomMargin = dp(c, 10);
        v.setLayoutParams(lp);
        return v;
    }

    public static LinearLayout rideRow(Context c, Ride r, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundResource(R.drawable.bg_card);
        row.setPadding(dp(c, 14), dp(c, 13), dp(c, 14), dp(c, 13));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(listener);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(c, 9);
        row.setLayoutParams(rowLp);

        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(android.view.Gravity.CENTER_VERTICAL);

        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView name = text(c, r.name, 14, c.getColor(R.color.text), true);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        left.addView(name);

        TextView meta = text(c, Format.date(r.startMs) + " · " + Format.duration(r.durationS),
                10, c.getColor(R.color.muted), false);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = dp(c, 3);
        meta.setLayoutParams(metaLp);
        left.addView(meta);

        top.addView(left);

        LinearLayout right = new LinearLayout(c);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(android.view.Gravity.END);
        TextView value = text(c, Format.distanceValue(r.distanceM) + " " + Format.distanceUnit(r.distanceM),
                16, c.getColor(R.color.text), true);
        value.setGravity(android.view.Gravity.END);
        right.addView(value);
        TextView pace = text(c, r.paceOrSpeed(), 10, c.getColor(R.color.accent), true);
        LinearLayout.LayoutParams paceLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        paceLp.topMargin = dp(c, 3);
        pace.setLayoutParams(paceLp);
        right.addView(pace);
        top.addView(right);

        row.addView(top);

        LinearLayout bottom = new LinearLayout(c);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bottomLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bottomLp.topMargin = dp(c, 9);
        bottom.setLayoutParams(bottomLp);

        TextView tag = text(c, sportUpper(r.sport), 9, c.getColor(R.color.muted), true);
        tag.setBackgroundResource(R.drawable.bg_tag_grey);
        tag.setPadding(dp(c, 7), dp(c, 4), dp(c, 7), dp(c, 4));
        bottom.addView(tag);

        TextView extra = text(c, "  Desnivel +" + Format.elevation(r.elevGain)
                + "  ·  " + r.calories + " kcal", 10, c.getColor(R.color.muted), false);
        bottom.addView(extra);
        row.addView(bottom);

        return row;
    }

    public static LinearLayout segmentRow(Context c, Segment s, int attempts,
                                          Effort best, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_card);
        row.setPadding(dp(c, 14), dp(c, 13), dp(c, 14), dp(c, 13));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(listener);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(c, 9);
        row.setLayoutParams(rowLp);

        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView name = text(c, s.name, 14, c.getColor(R.color.text), true);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        left.addView(name);

        String meta = string(c, s.sport) + " · " + Format.distance(s.distanceM)
                + " · " + attempts + (attempts == 1 ? " intento" : " intentos");
        TextView sub = text(c, meta, 10, c.getColor(R.color.muted), false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(c, 3);
        sub.setLayoutParams(subLp);
        left.addView(sub);
        row.addView(left);

        LinearLayout right = new LinearLayout(c);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(android.view.Gravity.END);
        TextView time = text(c, best == null ? "--:--" : Format.duration(best.elapsedS),
                17, c.getColor(R.color.accent), true);
        time.setGravity(android.view.Gravity.END);
        right.addView(time);
        TextView lbl = label(c, "MEJOR TIEMPO");
        lbl.setGravity(android.view.Gravity.END);
        right.addView(lbl);
        row.addView(right);

        return row;
    }

    public static EffortRow effortRow(Context c, Effort e, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_tag_grey);
        row.setPadding(dp(c, 11), dp(c, 9), dp(c, 11), dp(c, 9));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(listener);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(c, 6);
        row.setLayoutParams(rowLp);

        LinearLayout left = new LinearLayout(c);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        left.addView(text(c, e.segmentName == null ? "Segmento" : e.segmentName,
                12, c.getColor(R.color.text), true));
        left.addView(text(c, Format.distance(e.distanceM) + " · " + Format.speed(e.avgSpeed) + " km/h",
                9, c.getColor(R.color.muted), false));
        row.addView(left);

        row.addView(text(c, Format.duration(e.elapsedS), 16, c.getColor(R.color.accent), true));

        EffortRow result = new EffortRow();
        result.view = row;
        result.effort = e;
        return result;
    }

    public static class EffortRow {
        public LinearLayout view;
        public Effort effort;
    }

    private static String string(Context c, String sport) {
        if ("bike".equals(sport)) return "Bici";
        if ("walk".equals(sport)) return "Caminar";
        return "Correr";
    }

    private static String sportUpper(String sport) {
        if ("bike".equals(sport)) return "BICI";
        if ("walk".equals(sport)) return "CAMINAR";
        return "CORRER";
    }
}
