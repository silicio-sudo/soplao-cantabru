package com.soplaocantabru.app.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Piezas de interfaz reutilizadas por las pantallas de la prueba. */
public final class RaceViews {

    private RaceViews() {
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundResource(com.soplaocantabru.app.R.drawable.bg_card);
        int p = Ui.dp(c, 14);
        l.setPadding(p, p, p, p);
        return l;
    }

    public static TextView title(Context c, String text, float sp) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(c.getColor(com.soplaocantabru.app.R.color.text));
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        t.setIncludeFontPadding(false);
        return t;
    }

    public static TextView body(Context c, String text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(c.getColor(com.soplaocantabru.app.R.color.muted));
        t.setLineSpacing(Ui.dp(c, 3), 1f);
        return t;
    }

    public static TextView label(Context c, String text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(9.5f);
        t.setTextColor(c.getColor(com.soplaocantabru.app.R.color.muted));
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        t.setLetterSpacing(0.12f);
        t.setIncludeFontPadding(false);
        return t;
    }

    public static TextView pill(Context c, String text, int bg, int fg) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(10);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        t.setTextColor(fg);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(Ui.dp(c, 20));
        d.setColor(bg);
        t.setBackground(d);
        t.setPadding(Ui.dp(c, 9), Ui.dp(c, 4), Ui.dp(c, 9), Ui.dp(c, 4));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    public static TextView button(Context c, String text, boolean primary) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(13);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(c, 14), Ui.dp(c, 13), Ui.dp(c, 14), Ui.dp(c, 13));
        t.setBackgroundResource(primary
                ? com.soplaocantabru.app.R.drawable.btn_primary
                : com.soplaocantabru.app.R.drawable.btn_secondary);
        t.setTextColor(primary ? Color.WHITE : c.getColor(com.soplaocantabru.app.R.color.text));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    public static LinearLayout metric(Context c, String value, String label) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        box.setLayoutParams(lp);
        TextView v = title(c, value, 19);
        v.setGravity(Gravity.CENTER);
        TextView l = label(c, label);
        l.setGravity(Gravity.CENTER);
        l.setPadding(0, Ui.dp(c, 3), 0, 0);
        box.addView(v);
        box.addView(l);
        return box;
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(c.getColor(com.soplaocantabru.app.R.color.divider));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(c, 1));
        lp.topMargin = Ui.dp(c, 10);
        lp.bottomMargin = Ui.dp(c, 10);
        v.setLayoutParams(lp);
        return v;
    }

    public static LinearLayout.LayoutParams margins(Context c, int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(c, left), Ui.dp(c, top), Ui.dp(c, right), Ui.dp(c, bottom));
        return lp;
    }
}
