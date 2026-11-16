package com.soplaocantabru.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.soplaocantabru.app.data.Bike;
import com.soplaocantabru.app.data.BikeLog;
import com.soplaocantabru.app.data.BikeTask;
import com.soplaocantabru.app.data.Db;
import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.Stats;
import com.soplaocantabru.app.ui.Ui;
import com.soplaocantabru.app.util.Format;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class BikeDetailActivity extends Activity {

    private static final Locale ES = new Locale("es", "ES");

    private long bikeId;
    private Bike bike;
    private double km;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_bike_detail);

        bikeId = getIntent().getLongExtra("bike_id", -1);
        bike = App.get(this).db().bike(bikeId);
        if (bike == null) {
            Toast.makeText(this, "No se encontró la bici", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_edit_bike).setOnClickListener(v -> showEditDialog());
        findViewById(R.id.btn_add_task).setOnClickListener(v -> showTaskDialog());
        findViewById(R.id.btn_delete_bike).setOnClickListener(v -> confirmDeleteBike());
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        bike = App.get(this).db().bike(bikeId);
        if (bike == null) {
            finish();
            return;
        }
        Stats stats = App.get(this).db().statsForBike(bikeId);
        km = stats.distanceM / 1000.0;

        ((TextView) findViewById(R.id.bike_name)).setText(bike.name);
        ((TextView) findViewById(R.id.bike_meta)).setText(bike.subtitle());
        TextView notes = findViewById(R.id.bike_notes);
        notes.setText(bike.notes);
        notes.setVisibility(bike.notes != null && !bike.notes.isEmpty()
                ? View.VISIBLE : View.GONE);

        ((TextView) findViewById(R.id.bike_km))
                .setText(Format.number(km, 0) + " km");
        ((TextView) findViewById(R.id.bike_rides)).setText(String.valueOf(stats.count));
        ((TextView) findViewById(R.id.bike_time)).setText(Format.durationShort(stats.seconds));
        ((TextView) findViewById(R.id.bike_elev))
                .setText(Format.number(stats.elevGain, 0) + " m");

        List<BikeTask> tasks = App.get(this).db().bikeTasks(bikeId);
        bindAlerts(tasks);
        bindTasks(tasks);
        bindLogs();
        bindRides();
    }

    private void bindAlerts(List<BikeTask> tasks) {
        LinearLayout container = findViewById(R.id.alerts_container);
        View card = findViewById(R.id.alerts_card);
        container.removeAllViews();
        int due = 0;
        for (BikeTask t : tasks) {
            if (!t.isDue(km)) continue;
            due++;
            double over = t.usedKm(km) - t.intervalKm;
            TextView row = Ui.text(this, t.name + ": toca cambiar. Llevas "
                            + Format.number(over, 0) + " km de más.",
                    11, getColor(R.color.red), false);
            row.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            container.addView(row);
        }
        if (due == 0) {
            card.setVisibility(View.GONE);
        } else {
            card.setVisibility(View.VISIBLE);
            ((TextView) findViewById(R.id.alerts_title)).setText(
                    due == 1 ? "1 AVISO DE MANTENIMIENTO"
                            : due + " AVISOS DE MANTENIMIENTO");
        }
    }

    private void bindTasks(List<BikeTask> tasks) {
        LinearLayout container = findViewById(R.id.tasks_container);
        container.removeAllViews();
        if (tasks.isEmpty()) {
            container.addView(Ui.text(this,
                    "Añade tareas como “Cadena cada 3.000 km” o “Neumáticos cada 4.000 km”\n" +
                            "y Soplao Cántabru te avisará cuando toque cambiarlos.",
                    11, getColor(R.color.muted), false));
            return;
        }
        boolean first = true;
        for (BikeTask task : tasks) {
            if (!first) container.addView(Ui.divider(this));
            container.addView(taskRow(task));
            first = false;
        }
    }

    private View taskRow(BikeTask task) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundResource(R.drawable.bg_tag_grey);
        row.setPadding(Ui.dp(this, 11), Ui.dp(this, 10),
                Ui.dp(this, 11), Ui.dp(this, 9));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = Ui.text(this, task.name, 12, getColor(R.color.text), true);
        name.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(name);

        String status;
        int color;
        if (task.intervalKm <= 0) {
            status = "SIN LÍMITE";
            color = getColor(R.color.muted);
        } else if (task.isDue(km)) {
            status = "CAMBIAR YA";
            color = getColor(R.color.red);
        } else {
            double left = task.remainingKm(km);
            status = "QUEDAN " + Format.number(left, 0) + " KM";
            color = task.progress(km) >= 80 ? 0xFFEAB308 : getColor(R.color.green);
        }
        TextView statusView = Ui.text(this, status, 9, color, true);
        top.addView(statusView);
        row.addView(top);

        ProgressBar bar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(task.progress(km));
        bar.setProgressTintList(ColorStateList.valueOf(
                task.isDue(km) ? getColor(R.color.red) : getColor(R.color.accent)));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(
                getColor(R.color.divider)));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 6));
        barLp.topMargin = Ui.dp(this, 8);
        bar.setLayoutParams(barLp);
        row.addView(bar);

        StringBuilder detail = new StringBuilder();
        if (task.intervalKm > 0) {
            detail.append("Cada ").append(Format.number(task.intervalKm, 0))
                    .append(" km · ");
        }
        detail.append("Llevas ").append(Format.number(task.usedKm(km), 0)).append(" km");
        if (task.lastDateMs > 0) {
            detail.append(" · último cambio ").append(shortDate(task.lastDateMs));
        }
        TextView detailView = Ui.text(this, detail.toString(), 9,
                getColor(R.color.muted), false);
        detailView.setPadding(0, Ui.dp(this, 6), 0, 0);
        row.addView(detailView);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actionsLp.topMargin = Ui.dp(this, 8);
        actions.setLayoutParams(actionsLp);

        TextView done = Ui.text(this, "REGISTRAR CAMBIO", 9,
                getColor(R.color.accent), true);
        done.setBackgroundResource(R.drawable.bg_tag);
        done.setPadding(Ui.dp(this, 10), Ui.dp(this, 6),
                Ui.dp(this, 10), Ui.dp(this, 6));
        done.setClickable(true);
        done.setFocusable(true);
        done.setOnClickListener(v -> showDoneDialog(task));
        actions.addView(done);

        TextView remove = Ui.text(this, "ELIMINAR", 9, getColor(R.color.red), true);
        remove.setPadding(Ui.dp(this, 14), Ui.dp(this, 6),
                Ui.dp(this, 4), Ui.dp(this, 6));
        remove.setClickable(true);
        remove.setFocusable(true);
        remove.setOnClickListener(v -> confirmDeleteTask(task));
        actions.addView(remove);

        row.addView(actions);
        return row;
    }

    private void bindLogs() {
        LinearLayout container = findViewById(R.id.logs_container);
        container.removeAllViews();
        List<BikeLog> logs = App.get(this).db().bikeLogs(bikeId, 20);
        if (logs.isEmpty()) {
            container.addView(Ui.text(this, "Aún no hay cambios registrados.", 11,
                    getColor(R.color.muted), false));
            return;
        }
        boolean first = true;
        for (BikeLog log : logs) {
            if (!first) container.addView(Ui.divider(this));
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            left.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            left.addView(Ui.text(this, log.name, 12, getColor(R.color.text), true));
            String sub = "A los " + Format.number(log.km, 0) + " km";
            if (log.notes != null && !log.notes.isEmpty()) sub += " · " + log.notes;
            left.addView(Ui.text(this, sub, 9, getColor(R.color.muted), false));
            row.addView(left);
            row.addView(Ui.text(this, shortDate(log.dateMs), 10,
                    getColor(R.color.muted), false));
            container.addView(row);
            first = false;
        }
    }

    private void bindRides() {
        LinearLayout container = findViewById(R.id.rides_container);
        container.removeAllViews();
        List<Ride> rides = App.get(this).db().ridesForBike(bikeId, 5);
        if (rides.isEmpty()) {
            container.addView(Ui.text(this,
                    "Todavía no hay salidas con esta bici.\nElige esta bici al empezar una ruta.",
                    11, getColor(R.color.muted), false));
            return;
        }
        for (Ride ride : rides) {
            container.addView(Ui.rideRow(this, ride, v -> {
                Intent intent = new Intent(this, DetailActivity.class);
                intent.putExtra("activity_id", ride.id);
                startActivity(intent);
            }));
        }
    }

    private void showEditDialog() {
        EditText name = field("Nombre", InputType.TYPE_CLASS_TEXT);
        EditText type = field("Tipo (Carretera, MTB, Gravel…)", InputType.TYPE_CLASS_TEXT);
        EditText brand = field("Marca", InputType.TYPE_CLASS_TEXT);
        EditText model = field("Modelo", InputType.TYPE_CLASS_TEXT);
        EditText notes = field("Notas", InputType.TYPE_CLASS_TEXT);
        name.setText(bike.name);
        type.setText(bike.type);
        brand.setText(bike.brand);
        model.setText(bike.model);
        notes.setText(bike.notes);

        LinearLayout wrap = dialogFields();
        wrap.addView(name);
        wrap.addView(type);
        wrap.addView(brand);
        wrap.addView(model);
        wrap.addView(notes);

        new AlertDialog.Builder(this)
                .setTitle("Editar bici")
                .setView(wrap)
                .setPositiveButton("GUARDAR", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) {
                        Toast.makeText(this, "Ponle un nombre a la bici",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    bike.name = n;
                    bike.type = type.getText().toString().trim();
                    bike.brand = brand.getText().toString().trim();
                    bike.model = model.getText().toString().trim();
                    bike.notes = notes.getText().toString().trim();
                    App.get(this).db().updateBike(bike);
                    load();
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void showTaskDialog() {
        EditText name = field("Tarea (Cadena, Neumáticos, Frenos…)", InputType.TYPE_CLASS_TEXT);
        EditText interval = field("Cada cuántos km (0 = sin límite)",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText offset = field("Km ya hechos desde el último cambio",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText notes = field("Notas (opcional)", InputType.TYPE_CLASS_TEXT);

        LinearLayout wrap = dialogFields();
        wrap.addView(name);
        wrap.addView(interval);
        wrap.addView(offset);
        wrap.addView(notes);

        new AlertDialog.Builder(this)
                .setTitle("Nueva tarea de mantenimiento")
                .setView(wrap)
                .setPositiveButton("AÑADIR", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) {
                        Toast.makeText(this, "Escribe el nombre de la tarea",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    BikeTask t = new BikeTask();
                    t.bikeId = bikeId;
                    t.name = n;
                    t.intervalKm = parseNumber(interval.getText().toString());
                    double done = parseNumber(offset.getText().toString());
                    t.lastKm = Math.max(0, km - done);
                    t.lastDateMs = System.currentTimeMillis();
                    t.notes = notes.getText().toString().trim();
                    App.get(this).db().insertBikeTask(t);
                    load();
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void showDoneDialog(BikeTask task) {
        EditText kmInput = field("Kilómetros actuales",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        kmInput.setText(Format.number(km, 0));
        EditText note = field("Nota (marca, modelo, precio…)", InputType.TYPE_CLASS_TEXT);

        LinearLayout wrap = dialogFields();
        wrap.addView(Ui.text(this, "Registrar cambio de “" + task.name + "”", 13,
                getColor(R.color.text), true));
        wrap.addView(kmInput);
        wrap.addView(note);

        new AlertDialog.Builder(this)
                .setTitle("Mantenimiento hecho")
                .setView(wrap)
                .setPositiveButton("GUARDAR", (d, w) -> {
                    double atKm = parseNumber(kmInput.getText().toString());
                    if (atKm <= 0) atKm = km;
                    App.get(this).db().markTaskDone(task, atKm,
                            System.currentTimeMillis(), note.getText().toString().trim());
                    Toast.makeText(this, "Cambio registrado", Toast.LENGTH_SHORT).show();
                    load();
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void confirmDeleteTask(BikeTask task) {
        new AlertDialog.Builder(this)
                .setTitle("¿Eliminar tarea?")
                .setMessage("Se quitará “" + task.name + "” del mantenimiento, " +
                        "pero el historial de cambios se conserva.")
                .setPositiveButton("ELIMINAR", (d, w) -> {
                    App.get(this).db().deleteBikeTask(task.id);
                    load();
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void confirmDeleteBike() {
        new AlertDialog.Builder(this)
                .setTitle("¿Eliminar bici?")
                .setMessage("Las rutas se conservan, pero dejarán de estar asociadas a "
                        + bike.name + ". También se borrarán sus tareas de mantenimiento.")
                .setPositiveButton("ELIMINAR", (d, w) -> {
                    App.get(this).db().deleteBike(bikeId);
                    if (App.get(this).selectedBikeId() == bikeId) {
                        App.get(this).setSelectedBikeId(0);
                    }
                    finish();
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

    private static double parseNumber(String raw) {
        if (raw == null) return 0;
        try {
            return Double.parseDouble(raw.trim().replace(',', '.'));
        } catch (Exception e) {
            return 0;
        }
    }

    private String shortDate(long ms) {
        if (ms <= 0) return "—";
        return new SimpleDateFormat("d MMM yyyy", ES).format(new Date(ms));
    }
}
