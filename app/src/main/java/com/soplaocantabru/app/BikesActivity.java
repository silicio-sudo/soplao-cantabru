package com.soplaocantabru.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.soplaocantabru.app.data.Bike;
import com.soplaocantabru.app.data.BikeTask;
import com.soplaocantabru.app.data.Db;
import com.soplaocantabru.app.data.Stats;
import com.soplaocantabru.app.ui.Ui;
import com.soplaocantabru.app.util.Format;

import java.util.List;

public class BikesActivity extends Activity {

    private LinearLayout container;
    private TextView empty;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bikes);

        container = findViewById(R.id.bikes_container);
        empty = findViewById(R.id.bikes_empty);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_add_bike).setOnClickListener(v -> showBikeDialog(null));
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        container.removeAllViews();
        Db db = App.get(this).db();
        List<Bike> bikes = db.bikes();
        if (bikes.isEmpty()) {
            empty.setVisibility(View.VISIBLE);
            return;
        }
        empty.setVisibility(View.GONE);
        for (Bike bike : bikes) addBikeRow(bike);
    }

    private void addBikeRow(Bike bike) {
        Stats stats = App.get(this).db().statsForBike(bike.id);
        List<BikeTask> tasks = App.get(this).db().bikeTasks(bike.id);
        int due = 0;
        for (BikeTask t : tasks) {
            if (t.isDue(stats.distanceM / 1000.0)) due++;
        }

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundResource(R.drawable.bg_card);
        row.setPadding(Ui.dp(this, 14), Ui.dp(this, 13),
                Ui.dp(this, 14), Ui.dp(this, 13));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> openBike(bike.id));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 9);
        row.setLayoutParams(lp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        left.addView(Ui.text(this, bike.name, 15, getColor(R.color.text), true));
        TextView meta = Ui.text(this, bike.subtitle() + " · " + stats.count
                + (stats.count == 1 ? " salida" : " salidas"), 10,
                getColor(R.color.muted), false);
        meta.setPadding(0, Ui.dp(this, 3), 0, 0);
        left.addView(meta);
        top.addView(left);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        TextView km = Ui.text(this, Format.number(stats.distanceM / 1000.0, 0) + " km",
                17, getColor(R.color.text), true);
        km.setGravity(Gravity.END);
        right.addView(km);
        TextView sub = Ui.text(this, due > 0
                        ? due + (due == 1 ? " AVISO" : " AVISOS")
                        : "AL DÍA",
                9, due > 0 ? getColor(R.color.red) : getColor(R.color.green), true);
        sub.setGravity(Gravity.END);
        sub.setPadding(0, Ui.dp(this, 3), 0, 0);
        right.addView(sub);
        top.addView(right);

        row.addView(top);
        container.addView(row);
    }

    private void openBike(long id) {
        Intent intent = new Intent(this, BikeDetailActivity.class);
        intent.putExtra("bike_id", id);
        startActivity(intent);
    }

    private void showBikeDialog(Bike existing) {
        final EditText name = field("Nombre (ej. Orbea Orca)", InputType.TYPE_CLASS_TEXT);
        final EditText type = field("Tipo (Carretera, MTB, Gravel…)", InputType.TYPE_CLASS_TEXT);
        final EditText brand = field("Marca", InputType.TYPE_CLASS_TEXT);
        final EditText model = field("Modelo", InputType.TYPE_CLASS_TEXT);
        final EditText notes = field("Notas (opcional)", InputType.TYPE_CLASS_TEXT);
        if (existing != null) {
            name.setText(existing.name);
            type.setText(existing.type);
            brand.setText(existing.brand);
            model.setText(existing.model);
            notes.setText(existing.notes);
        }

        LinearLayout wrap = dialogFields();
        wrap.addView(name);
        wrap.addView(type);
        wrap.addView(brand);
        wrap.addView(model);
        wrap.addView(notes);

        new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Nueva bici" : "Editar bici")
                .setView(wrap)
                .setPositiveButton("GUARDAR", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) {
                        Toast.makeText(this, "Ponle un nombre a la bici",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Bike b = existing == null ? new Bike() : existing;
                    b.name = n;
                    b.type = type.getText().toString().trim();
                    b.brand = brand.getText().toString().trim();
                    b.model = model.getText().toString().trim();
                    b.notes = notes.getText().toString().trim();
                    if (existing == null) {
                        long id = App.get(this).db().insertBike(b);
                        openBike(id);
                    } else {
                        App.get(this).db().updateBike(b);
                        load();
                    }
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private EditText field(String hint, int inputType) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(getColor(R.color.muted));
        e.setTextColor(getColor(R.color.text));
        e.setInputType(inputType);
        e.setSingleLine(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 6);
        e.setLayoutParams(lp);
        return e;
    }

    private LinearLayout dialogFields() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(Ui.dp(this, 20), Ui.dp(this, 4),
                Ui.dp(this, 20), Ui.dp(this, 4));
        return wrap;
    }
}
