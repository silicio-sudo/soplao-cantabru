package com.soplaocantabru.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.soplaocantabru.app.data.Checkpoint;
import com.soplaocantabru.app.data.Race;
import com.soplaocantabru.app.data.RaceLibrary;
import com.soplaocantabru.app.ui.RaceViews;
import com.soplaocantabru.app.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/** Lista de distancias de una modalidad. */
public class RaceListActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String family = getIntent().getStringExtra("family");
        String group = getIntent().getStringExtra("group");

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.bg));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        root.setPadding(p, p, p, Ui.dp(this, 26));
        scroll.addView(root);
        setContentView(scroll);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = RaceViews.button(this, "‹", false);
        back.setTextSize(20);
        back.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        back.setOnClickListener(v -> finish());
        top.addView(back);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(Ui.dp(this, 12), 0, 0, 0);
        TextView title = RaceViews.title(this, titleOf(family, group), 22);
        titles.addView(title);
        TextView sub = RaceViews.label(this, "ELIGE TU DISTANCIA · 2027");
        sub.setTextColor(getColor(R.color.accent));
        sub.setPadding(0, Ui.dp(this, 4), 0, 0);
        titles.addView(sub);
        top.addView(titles);
        root.addView(top);

        List<Race> list = filter(family, group);
        for (Race race : list) {
            root.addView(card(race), topMargin(14));
        }

        TextView note = RaceViews.body(this,
                "Al entrar en una prueba descargas su track, ves el perfil, los cortes y los "
                        + "avituallamientos, y puedes descargar el mapa offline de la zona.");
        note.setTextSize(10);
        note.setPadding(0, Ui.dp(this, 18), 0, 0);
        root.addView(note);
    }

    private List<Race> filter(String family, String group) {
        List<Race> out = new ArrayList<>();
        for (Race r : RaceLibrary.all(this)) {
            if (family != null && !family.isEmpty()) {
                if (family.equals(r.family)) out.add(r);
            } else if (group != null && !group.isEmpty()) {
                if (group.equals(r.group)) out.add(r);
            } else {
                out.add(r);
            }
        }
        return out;
    }

    private String titleOf(String family, String group) {
        if (family == null) return "trail".equals(group) ? "TRAIL" : "BICI";
        if ("btt".equals(family)) return "BTT";
        if ("gravel".equals(family)) return "GRAVEL";
        if ("ebike".equals(family)) return "E-BIKE";
        if ("maraton".equals(family)) return "MARATÓN";
        if ("ultra".equals(family)) return "ULTRAMARATÓN";
        if ("rutaapie".equals(family)) return "RUTA A PIE";
        if ("speedtrail".equals(family)) return "SPEED TRAIL";
        return "PRUEBAS";
    }

    private View card(Race race) {
        LinearLayout card = RaceViews.card(this);
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView name = RaceViews.title(this, race.name, 17);
        left.addView(name);
        TextView sub = RaceViews.body(this, "D+ " + Math.round(race.gain) + " m · "
                + race.checkpoints.size() + " puntos · salida " + race.start);
        sub.setTextSize(10);
        sub.setPadding(0, Ui.dp(this, 5), 0, 0);
        left.addView(sub);

        int cutoffs = 0;
        for (Checkpoint c : race.checkpoints) if (c.isCutoff()) cutoffs++;
        TextView right = RaceViews.pill(this, cutoffs + " CORTES",
                getColor(R.color.accent_soft), getColor(R.color.accent));
        row.addView(left);
        row.addView(right);
        card.addView(row);

        TextView km = RaceViews.title(this, String.format(java.util.Locale.getDefault(),
                "%.1f", race.km) + " km", 27);
        km.setPadding(0, Ui.dp(this, 12), 0, 0);
        card.addView(km);

        TextView blurb = RaceViews.body(this, race.blurb);
        blurb.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(blurb);

        if (race.estimated) {
            TextView est = RaceViews.pill(this, "RUTÓMETRO ORIENTATIVO · PENDIENTE OFICIAL",
                    0x22EAB308, 0xFFEAB308);
            est.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 10);
            card.addView(est, lp);
        }

        TextView go = RaceViews.button(this, "VER TRACK Y RUTÓMETRO", true);
        go.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        go.setOnClickListener(v -> {
            Intent i = new Intent(this, RaceDetailActivity.class);
            i.putExtra("race_id", race.id);
            startActivity(i);
        });
        card.addView(go, topMargin(14));
        return card;
    }

    private LinearLayout.LayoutParams topMargin(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, dp);
        return lp;
    }
}
