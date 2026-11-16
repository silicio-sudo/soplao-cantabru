package com.soplaocantabru.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import com.soplaocantabru.app.data.Stats;
import com.soplaocantabru.app.map.OfflineMaps;
import com.soplaocantabru.app.map.OfflineMapsActivity;

public class FuncionesActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_funciones);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.func_route).setOnClickListener(v ->
                startActivity(new Intent(this, RouteActivity.class)));
        findViewById(R.id.func_offline).setOnClickListener(v ->
                startActivity(new Intent(this, OfflineMapsActivity.class)));
        findViewById(R.id.func_history).setOnClickListener(v ->
                startActivity(new Intent(this, HistoryActivity.class)));
        findViewById(R.id.func_segments).setOnClickListener(v ->
                startActivity(new Intent(this, SegmentsActivity.class)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        Stats all = App.get(this).db().statsSince(0, null);
        ((TextView) findViewById(R.id.history_sub))
                .setText(all.count + (all.count == 1 ? " actividad" : " actividades"));

        int segments = App.get(this).db().segmentCount();
        ((TextView) findViewById(R.id.segments_sub))
                .setText(segments + (segments == 1 ? " local" : " locales"));

        int zones = OfflineMaps.regions(this).size();
        ((TextView) findViewById(R.id.offline_sub))
                .setText(zones == 0 ? "Descarga zonas para usar sin cobertura"
                        : zones + (zones == 1 ? " zona guardada" : " zonas guardadas"));
    }
}
