package com.soplaocantabru.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.soplaocantabru.app.data.Race;
import com.soplaocantabru.app.data.RaceLibrary;
import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.tracking.TrackingService;
import com.soplaocantabru.app.ui.RaceViews;
import com.soplaocantabru.app.ui.Ui;

import java.util.List;

/** Pantalla principal: modalidades del Soplao y accesos rápidos. */
public class MainActivity extends Activity {

    private LinearLayout content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(getColor(R.color.bg));
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 16);
        content.setPadding(pad, pad, pad, Ui.dp(this, 26));
        scroll.addView(content);
        setContentView(scroll);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        build();
    }

    private void build() {
        content.removeAllViews();

        // Cabecera con el logo oficial sobre tarjeta blanca.
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout logoCard = new LinearLayout(this);
        GradientDrawable white = new GradientDrawable();
        white.setColor(Color.WHITE);
        white.setCornerRadius(Ui.dp(this, 12));
        logoCard.setBackground(white);
        int lp = Ui.dp(this, 8);
        logoCard.setPadding(lp, lp, lp, lp);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.soplao_logo);
        logo.setAdjustViewBounds(true);
        logoCard.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 150),
                LinearLayout.LayoutParams.WRAP_CONTENT));
        head.addView(logoCard);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(Ui.dp(this, 12), 0, 0, 0);
        TextView app = RaceViews.title(this, "SOPLAO CÁNTABRU", 17);
        app.setLetterSpacing(0.06f);
        titles.addView(app);
        TextView sub = RaceViews.label(this, "EL INFIERNO CÁNTABRO · 2027");
        sub.setTextColor(getColor(R.color.accent));
        sub.setPadding(0, Ui.dp(this, 3), 0, 0);
        titles.addView(sub);
        head.addView(titles);
        content.addView(head);

        TextView date = RaceViews.body(this, "Sábado 22 de mayo de 2027 · Cabezón de la Sal (Cantabria)");
        date.setPadding(0, Ui.dp(this, 12), 0, 0);
        content.addView(date);

        if (TrackingService.running) {
            LinearLayout live = RaceViews.card(this);
            live.setBackgroundResource(R.drawable.bg_record_panel);
            TextView t = RaceViews.title(this, "PRUEBA EN CURSO", 13);
            t.setTextColor(getColor(R.color.accent));
            TextView s = RaceViews.body(this, TrackingService.currentRaceId != null
                    ? "Toca para volver a la navegación y los avisos."
                    : "Toca para volver a la grabación.");
            s.setPadding(0, Ui.dp(this, 4), 0, 0);
            live.addView(t);
            live.addView(s);
            live.setOnClickListener(v -> startActivity(new Intent(this,
                    TrackingService.currentRaceId != null ? RaceActivity.class : RecordActivity.class)));
            content.addView(live, RaceViews.margins(this, 0, 14, 0, 0));
        }

        TextView bikeTitle = sectionTitle("BICI · 3 MODALIDADES");
        content.addView(bikeTitle, top(20));
        LinearLayout bikeRow = new LinearLayout(this);
        bikeRow.setOrientation(LinearLayout.HORIZONTAL);
        bikeRow.addView(modality("BTT", "150 / 110 / 70 km", "btt", getColor(R.color.accent)), weight());
        bikeRow.addView(modality("GRAVEL", "110 km", "gravel", 0xFF3B82F6), weight());
        bikeRow.addView(modality("E-BIKE", "70 km", "ebike", 0xFF22C55E), weight());
        content.addView(bikeRow);

        content.addView(sectionTitle("TRAIL · 4 MODALIDADES"), top(20));
        LinearLayout trailRow1 = new LinearLayout(this);
        trailRow1.setOrientation(LinearLayout.HORIZONTAL);
        trailRow1.addView(modality("MARATÓN", "40 km", "maraton", 0xFFEAB308), weight());
        trailRow1.addView(modality("ULTRA", "110 / 75 km", "ultra", 0xFFA855F7), weight());
        content.addView(trailRow1);
        LinearLayout trailRow2 = new LinearLayout(this);
        trailRow2.setOrientation(LinearLayout.HORIZONTAL);
        trailRow2.setPadding(0, Ui.dp(this, 8), 0, 0);
        trailRow2.addView(modality("RUTA A PIE", "40 km", "rutaapie", 0xFF14B8A6), weight());
        trailRow2.addView(modality("SPEED TRAIL", "21 km", "speedtrail", 0xFFF97316), weight());
        content.addView(trailRow2);

        content.addView(sectionTitle("HERRAMIENTAS"), top(24));
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.addView(tool("HISTORIAL", v -> startActivity(new Intent(this, HistoryActivity.class))), weight());
        tools.addView(tool("MAPA OFFLINE", v -> startActivity(new Intent(this, com.soplaocantabru.app.map.OfflineMapsActivity.class))), weight());
        tools.addView(tool("AJUSTES", v -> startActivity(new Intent(this, SettingsActivity.class))), weight());
        content.addView(tools);

        TextView free = RaceViews.button(this, "ENTRENO LIBRE (GRABAR SIN PRUEBA)", false);
        free.setOnClickListener(v -> startActivity(new Intent(this, RecordActivity.class)
                .putExtra("sport", App.get(this).lastSport())));
        content.addView(free, top(12));

        List<Ride> rides = App.get(this).db().rides(4, null);
        if (!rides.isEmpty()) {
            content.addView(sectionTitle("ÚLTIMAS ACTIVIDADES"), top(24));
            for (Ride r : rides) {
                content.addView(Ui.rideRow(this, r, v -> {
                    Intent intent = new Intent(this, DetailActivity.class);
                    intent.putExtra("activity_id", r.id);
                    startActivity(intent);
                }), top(8));
            }
        }

        TextView note = RaceViews.body(this,
                "Tracks y rutómetros oficiales de diezmildelsoplao.com. "
                        + "Aplicación no oficial: en carrera manda siempre la organización. "
                        + "Funciona sin cobertura una vez descargado el mapa de la zona.");
        note.setTextSize(10);
        note.setPadding(0, Ui.dp(this, 22), 0, 0);
        content.addView(note);

        TextView credit = RaceViews.label(this, "SOPLAO CÁNTABRU · v1.0 · CANTABRIA");
        credit.setGravity(Gravity.CENTER);
        credit.setPadding(0, Ui.dp(this, 16), 0, 0);
        content.addView(credit);
    }

    private TextView sectionTitle(String text) {
        TextView t = RaceViews.label(this, text);
        t.setTextColor(getColor(R.color.muted));
        return t;
    }

    private LinearLayout.LayoutParams top(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, dp);
        return lp;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = Ui.dp(this, 4);
        lp.leftMargin = Ui.dp(this, 4);
        return lp;
    }

    private View modality(String name, String sub, String family, int color) {
        LinearLayout card = RaceViews.card(this);
        card.setClickable(true);
        card.setFocusable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(getColor(R.color.surface));
        bg.setCornerRadius(Ui.dp(this, 14));
        bg.setStroke(Ui.dp(this, 1), getColor(R.color.divider));
        card.setBackground(bg);

        View stripe = new View(this);
        stripe.setBackgroundColor(color);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 3));
        sp.bottomMargin = Ui.dp(this, 10);
        card.addView(stripe, sp);

        TextView n = RaceViews.title(this, name, 15);
        n.setTextColor(color);
        card.addView(n);
        TextView s = RaceViews.body(this, sub);
        s.setTextSize(10);
        s.setPadding(0, Ui.dp(this, 5), 0, 0);
        card.addView(s);

        card.setOnClickListener(v -> {
            Intent i = new Intent(this, RaceListActivity.class);
            i.putExtra("family", family);
            startActivity(i);
        });
        return card;
    }

    private View tool(String text, View.OnClickListener listener) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundResource(R.drawable.bg_card);
        box.setPadding(Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12));
        box.setClickable(true);
        TextView t = RaceViews.label(this, text);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        box.setOnClickListener(listener);
        return box;
    }
}
