package com.soplaocantabru.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.soplaocantabru.app.data.Race;
import com.soplaocantabru.app.data.RaceLibrary;
import com.soplaocantabru.app.nav.RaceHub;
import com.soplaocantabru.app.nav.TrackStore;
import com.soplaocantabru.app.ui.Ui;

import java.util.List;

/** Arranque con el logo del Soplao y preparación de los tracks. */
public class SplashActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView status;
    private boolean launched;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(getColor(R.color.bg));
        int pad = Ui.dp(this, 26);
        root.setPadding(pad, pad, pad, pad);

        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER);
        card.setPadding(Ui.dp(this, 18), Ui.dp(this, 18),
                Ui.dp(this, 18), Ui.dp(this, 18));
        GradientDrawable white = new GradientDrawable();
        white.setColor(Color.WHITE);
        white.setCornerRadius(Ui.dp(this, 18));
        card.setBackground(white);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        card.setLayoutParams(cardLp);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.soplao_logo);
        logo.setAdjustViewBounds(true);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(
                Ui.dp(this, 260), LinearLayout.LayoutParams.WRAP_CONTENT);
        logo.setLayoutParams(logoLp);
        card.addView(logo);
        root.addView(card);

        TextView name = new TextView(this);
        name.setText("SOPLAO CÁNTABRU");
        name.setTextSize(25);
        name.setTextColor(getColor(R.color.text));
        name.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        name.setLetterSpacing(0.08f);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nameLp.topMargin = Ui.dp(this, 30);
        root.addView(name, nameLp);

        TextView tag = new TextView(this);
        tag.setText("El Infierno Cántabro · navegación y voz");
        tag.setTextSize(12);
        tag.setTextColor(getColor(R.color.muted));
        tag.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tagLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tagLp.topMargin = Ui.dp(this, 8);
        root.addView(tag, tagLp);

        status = new TextView(this);
        status.setText("Preparando tracks…");
        status.setTextSize(10);
        status.setTextColor(getColor(R.color.muted2));
        status.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = Ui.dp(this, 34);
        root.addView(status, statusLp);

        TextView foot = new TextView(this);
        foot.setText("Datos y tracks oficiales de diezmildelsoplao.com\nApp no oficial · edición 2027");
        foot.setTextSize(9);
        foot.setTextColor(getColor(R.color.muted2));
        foot.setGravity(Gravity.CENTER);
        foot.setLineSpacing(Ui.dp(this, 2), 1f);
        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        footLp.topMargin = Ui.dp(this, 46);
        root.addView(foot, footLp);

        setContentView(root);

        boolean cached = true;
        for (Race race : RaceLibrary.all(this)) {
            if (!TrackStore.isCached(this, race.track)) {
                cached = false;
                break;
            }
        }
        final boolean allCached = cached;
        // Dejamos pintar el logo antes de lanzar el trabajo pesado.
        root.postDelayed(() -> {
            if (!allCached) new Thread(this::prepare, "soplaocantabru-splash").start();
        }, 250);
        handler.postDelayed(this::go, allCached ? 1300 : 3400);
    }

    private void prepare() {
        List<Race> races = RaceLibrary.all(this);
        int total = races.size();
        int done = 0;
        for (Race race : races) {
            if (isFinishing()) return;
            final String text = "Preparando " + race.name + " (" + (done + 1) + "/" + total + ")";
            handler.post(() -> status.setText(text));
            try {
                TrackStore.load(this, race.track);
            } catch (Exception ignored) {
            }
            done++;
        }
        handler.post(() -> status.setText("Todo listo"));
    }

    private void go() {
        if (launched || isFinishing()) return;
        launched = true;
        startActivity(new Intent(this, MainActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
