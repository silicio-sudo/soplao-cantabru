package com.soplaocantabru.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.soplaocantabru.app.data.Effort;
import com.soplaocantabru.app.data.Bike;
import com.soplaocantabru.app.data.Photo;
import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.Split;
import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.io.CloudBackup;
import com.soplaocantabru.app.io.FileContentProvider;
import com.soplaocantabru.app.io.GpxExporter;
import com.soplaocantabru.app.io.StravaHelper;
import com.soplaocantabru.app.map.MapView;
import com.soplaocantabru.app.ui.ChartView;
import com.soplaocantabru.app.ui.RideViews;
import com.soplaocantabru.app.ui.Ui;
import com.soplaocantabru.app.ui.VideoExportDialog;
import com.soplaocantabru.app.util.Format;
import com.soplaocantabru.app.util.TrackAnalyzer;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class DetailActivity extends Activity {

    private static final int REQ_GPX = 22;
    private static final int REQ_CAMERA = 31;
    private static final int REQ_GALLERY = 32;

    private Ride ride;
    private List<TrackPoint> points;
    private List<Photo> photos = new ArrayList<>();
    private File pendingCameraFile;
    private MapView mapView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail);

        long id = getIntent().getLongExtra("activity_id", -1);
        ride = App.get(this).db().ride(id);
        if (ride == null) {
            Toast.makeText(this, "No se encontró la actividad", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        points = App.get(this).db().points(id);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_share).setOnClickListener(v -> RideViews.shareText(this, ride));
        findViewById(R.id.btn_gpx).setOnClickListener(v ->
                startActivityForResult(GpxExporter.createDocumentIntent(ride), REQ_GPX));
        findViewById(R.id.btn_strava).setOnClickListener(v ->
                StravaHelper.showDialog(this, ride, points));
        findViewById(R.id.btn_segment).setOnClickListener(v -> {
            Intent intent = new Intent(this, SegmentEditorActivity.class);
            intent.putExtra("activity_id", ride.id);
            startActivity(intent);
        });
        findViewById(R.id.btn_fly).setOnClickListener(v -> {
            Intent intent = new Intent(this, FlyActivity.class);
            intent.putExtra("activity_id", ride.id);
            startActivity(intent);
        });
        findViewById(R.id.btn_export_video).setOnClickListener(v ->
                VideoExportDialog.show(this, ride, points));
        findViewById(R.id.btn_add_photo).setOnClickListener(v -> choosePhotoSource());
        findViewById(R.id.btn_delete).setOnClickListener(v -> confirmDelete());
        findViewById(R.id.detail_name).setOnClickListener(v -> rename());

        ((TextView) findViewById(R.id.sport_badge)).setText(Sport.upper(ride.sport));
        bindHeader();
        RideViews.bindStats(this, ride);

        MapView map = findViewById(R.id.map);
        map.setOnline(App.get(this).onlineMaps());
        RideViews.bindMap(map, points);
        mapView = map;
        bindPhotos();

        ChartView chart = findViewById(R.id.chart);
        chart.setPoints(points);
        boolean hasHr = ride.maxHr > 0;
        boolean hasCadence = ride.maxCadence > 0;
        boolean hasPower = ride.maxPower > 0;
        boolean hasElevation = false;
        for (TrackPoint p : points) {
            if (p.ele != 0) {
                hasElevation = true;
                break;
            }
        }
        TextView hrChip = findViewById(R.id.chart_mode_hr);
        TextView hrElevChip = findViewById(R.id.chart_mode_hr_elev);
        TextView speedElevChip = findViewById(R.id.chart_mode_speed_elev);
        TextView cadenceChip = findViewById(R.id.chart_mode_cadence);
        TextView powerChip = findViewById(R.id.chart_mode_power);
        hrChip.setVisibility(hasHr ? View.VISIBLE : View.GONE);
        hrElevChip.setVisibility(hasHr && hasElevation ? View.VISIBLE : View.GONE);
        speedElevChip.setVisibility(hasElevation ? View.VISIBLE : View.GONE);
        cadenceChip.setVisibility(hasCadence ? View.VISIBLE : View.GONE);
        powerChip.setVisibility(hasPower ? View.VISIBLE : View.GONE);
        findViewById(R.id.chart_mode_profile).setOnClickListener(v ->
                selectChartMode(ChartView.MODE_AUTO));
        hrChip.setOnClickListener(v -> selectChartMode(ChartView.MODE_HR));
        hrElevChip.setOnClickListener(v -> selectChartMode(ChartView.MODE_HR_ELEV));
        speedElevChip.setOnClickListener(v -> selectChartMode(ChartView.MODE_SPEED_ELEV));
        cadenceChip.setOnClickListener(v -> selectChartMode(ChartView.MODE_CADENCE));
        powerChip.setOnClickListener(v -> selectChartMode(ChartView.MODE_POWER));
        selectChartMode(ChartView.MODE_AUTO);

        List<Split> splits = TrackAnalyzer.splits(points);
        RideViews.fillSplits(this, findViewById(R.id.splits_container), splits);

        List<Effort> efforts = App.get(this).db().effortsForRide(id);
        RideViews.fillEfforts(this, findViewById(R.id.efforts_card),
                findViewById(R.id.efforts_container), efforts);
        RideViews.fillSensors(this, findViewById(R.id.sensor_card),
                findViewById(R.id.sensor_container), ride);
    }

    private void selectChartMode(int mode) {
        ChartView chart = findViewById(R.id.chart);
        if (chart != null) chart.setMode(mode);
        styleChip(R.id.chart_mode_profile, mode == ChartView.MODE_AUTO);
        styleChip(R.id.chart_mode_hr, mode == ChartView.MODE_HR);
        styleChip(R.id.chart_mode_hr_elev, mode == ChartView.MODE_HR_ELEV);
        styleChip(R.id.chart_mode_speed_elev, mode == ChartView.MODE_SPEED_ELEV);
        styleChip(R.id.chart_mode_cadence, mode == ChartView.MODE_CADENCE);
        styleChip(R.id.chart_mode_power, mode == ChartView.MODE_POWER);
    }

    private void styleChip(int id, boolean selected) {
        TextView chip = findViewById(id);
        if (chip == null) return;
        chip.setBackgroundResource(selected ? R.drawable.chip_on : R.drawable.chip_off);
        chip.setTextColor(getColor(selected ? R.color.white : R.color.muted));
    }

    private void bindHeader() {
        ((TextView) findViewById(R.id.detail_name)).setText(ride.name);
        ((TextView) findViewById(R.id.detail_date)).setText(Format.dateLong(ride.startMs));
        bindBikeChip();
    }

    private void bindBikeChip() {
        TextView chip = findViewById(R.id.detail_bike);
        if (!ride.isBike()) {
            chip.setVisibility(View.GONE);
            return;
        }
        Bike bike = ride.bikeId > 0 ? App.get(this).db().bike(ride.bikeId) : null;
        if (bike != null) {
            chip.setText("BICI · " + bike.name + " · CAMBIAR");
            chip.setTextColor(getColor(R.color.muted));
        } else {
            chip.setText("ASIGNAR BICI");
            chip.setTextColor(getColor(R.color.accent));
        }
        chip.setVisibility(View.VISIBLE);
        chip.setOnClickListener(v -> chooseBike());
    }

    private void chooseBike() {
        List<Bike> bikes = App.get(this).db().bikes();
        final String[] names = new String[bikes.size() + 1];
        final long[] ids = new long[bikes.size() + 1];
        names[0] = "Sin bici";
        ids[0] = 0;
        for (int i = 0; i < bikes.size(); i++) {
            names[i + 1] = bikes.get(i).name;
            ids[i + 1] = bikes.get(i).id;
        }
        new AlertDialog.Builder(this)
                .setTitle("Bici de esta salida")
                .setItems(names, (d, which) -> {
                    long id = ids[which];
                    ride.bikeId = id;
                    App.get(this).db().setRideBike(ride.id, id);
                    bindBikeChip();
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void rename() {
        EditText input = new EditText(this);
        input.setText(ride.name);
        input.setSelection(ride.name.length());
        input.setTextColor(getColor(R.color.text));
        input.setSingleLine(true);
        LinearLayout wrap = new LinearLayout(this);
        int p = Math.round(20 * getResources().getDisplayMetrics().density);
        wrap.setPadding(p, p / 2, p, 0);
        wrap.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("Nombre de la actividad")
                .setView(wrap)
                .setPositiveButton("GUARDAR", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) {
                        ride.name = name;
                        App.get(this).db().renameRide(ride.id, name);
                        // El GPX de la nube incluye el nombre: se vuelve a copiar.
                        App.get(this).db().setRideCloud(ride.id, 0);
                        CloudBackup.syncPendingAsync(this);
                        bindHeader();
                    }
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setTitle("¿Eliminar actividad?")
                .setMessage("También se borrarán las fotos y los intentos de segmento de esta ruta.")
                .setPositiveButton("ELIMINAR", (d, w) -> {
                    for (Photo p : photos) {
                        File f = p.resolve(photosDir());
                        if (f.exists()) f.delete();
                    }
                    App.get(this).db().deleteRide(ride.id);
                    finish();
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    // ---------------- Fotos ----------------

    private File photosDir() {
        File dir = new File(getFilesDir(), "photos");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    private void choosePhotoSource() {
        new AlertDialog.Builder(this)
                .setTitle("Añadir foto")
                .setItems(new String[]{"Hacer una foto", "Elegir de la galería"}, (d, w) -> {
                    if (w == 0) takePhoto();
                    else pickPhoto();
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    private void takePhoto() {
        try {
            File dir = new File(getCacheDir(), "photos");
            if (!dir.exists()) dir.mkdirs();
            pendingCameraFile = new File(dir, "cam_" + System.currentTimeMillis() + ".jpg");
            Uri out = FileContentProvider.photoUriFor(pendingCameraFile);
            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            intent.putExtra(MediaStore.EXTRA_OUTPUT, out);
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(intent, REQ_CAMERA);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No hay cámara disponible", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo abrir la cámara", Toast.LENGTH_SHORT).show();
        }
    }

    private void pickPhoto() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(intent, "Elegir foto"), REQ_GALLERY);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No hay galería disponible", Toast.LENGTH_SHORT).show();
        }
    }

    private void importPhoto(Uri source) {
        try {
            File out = new File(photosDir(),
                    "p" + ride.id + "_" + System.currentTimeMillis() + ".jpg");
            long takenMs = readTakenMs(source, out);
            saveScaled(source, out);
            double lat = 0, lon = 0;
            TrackPoint near = nearestPoint(takenMs);
            if (near != null) {
                lat = near.lat;
                lon = near.lon;
            }
            Photo p = new Photo();
            p.rideId = ride.id;
            p.file = out.getName();
            p.lat = lat;
            p.lon = lon;
            p.takenMs = takenMs;
            App.get(this).db().addPhoto(p);
            bindPhotos();
            Toast.makeText(this, "Foto añadida", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo añadir la foto", Toast.LENGTH_SHORT).show();
        }
    }

    private void saveScaled(Uri source, File out) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = openInput(source)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        int sample = 1;
        int maxSide = Math.max(bounds.outWidth, bounds.outHeight);
        while (maxSide / sample > 2048) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap bmp;
        try (InputStream in = openInput(source)) {
            bmp = BitmapFactory.decodeStream(in, null, opts);
        }
        if (bmp == null) throw new Exception("No se pudo leer la imagen");
        try (FileOutputStream fos = new FileOutputStream(out)) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, fos);
        }
        bmp.recycle();
    }

    private InputStream openInput(Uri uri) throws Exception {
        if (uri == null) throw new Exception("Sin imagen");
        if ("file".equals(uri.getScheme())) {
            String path = uri.getPath();
            if (path == null) throw new Exception("Sin archivo");
            return new FileInputStream(new File(path));
        }
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("Sin acceso a la imagen");
        return in;
    }

    private long readTakenMs(Uri source, File saved) {
        try (InputStream in = openInput(source)) {
            ExifInterface exif = new ExifInterface(in);
            String dt = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL);
            if (dt == null) dt = exif.getAttribute(ExifInterface.TAG_DATETIME);
            if (dt != null) {
                SimpleDateFormat f = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US);
                Date d = f.parse(dt);
                if (d != null) return d.getTime();
            }
        } catch (Exception ignored) {
        }
        return saved.lastModified();
    }

    private TrackPoint nearestPoint(long ms) {
        if (points == null || points.isEmpty() || ms <= 0) return null;
        TrackPoint best = null;
        long bestDiff = Long.MAX_VALUE;
        for (TrackPoint p : points) {
            if (p.timeMs <= 0) continue;
            long d = Math.abs(p.timeMs - ms);
            if (d < bestDiff) {
                bestDiff = d;
                best = p;
            }
        }
        return bestDiff <= 30L * 60L * 1000L ? best : null;
    }

    private void bindPhotos() {
        if (ride == null) return;
        photos = App.get(this).db().photos(ride.id);
        TextView title = findViewById(R.id.photos_title);
        if (title != null) {
            title.setText(photos.isEmpty() ? "FOTOS" : "FOTOS · " + photos.size());
        }
        LinearLayout row = findViewById(R.id.photos_row);
        if (row == null) return;
        View scroll = findViewById(R.id.photos_scroll);
        View empty = findViewById(R.id.photos_empty);
        row.removeAllViews();
        boolean any = !photos.isEmpty();
        if (scroll != null) scroll.setVisibility(any ? View.VISIBLE : View.GONE);
        if (empty != null) empty.setVisibility(any ? View.GONE : View.VISIBLE);

        int dp = (int) getResources().getDisplayMetrics().density;
        File dir = photosDir();
        List<double[]> marks = new ArrayList<>();
        for (Photo p : photos) {
            ImageView iv = new ImageView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(94 * dp, 94 * dp);
            lp.setMarginEnd(8 * dp);
            iv.setLayoutParams(lp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundResource(R.drawable.bg_card);
            Bitmap bmp = decodeThumb(p.resolve(dir), 94 * dp);
            if (bmp != null) iv.setImageBitmap(bmp);
            iv.setOnClickListener(v -> showPhoto(p));
            row.addView(iv);
            if (p.lat != 0 || p.lon != 0) marks.add(new double[]{p.lat, p.lon});
        }
        if (mapView != null) mapView.setPhotoMarks(marks);
    }

    private Bitmap decodeThumb(File file, int sizePx) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), o);
            int sample = 1;
            int maxSide = Math.max(o.outWidth, o.outHeight);
            while (maxSide / sample > Math.max(1, sizePx) * 2) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), o2);
        } catch (Exception e) {
            return null;
        }
    }

    private void showPhoto(Photo p) {
        Bitmap bmp = decodeThumb(p.resolve(photosDir()), 1400);
        if (bmp == null) {
            Toast.makeText(this, "No se pudo abrir la foto", Toast.LENGTH_SHORT).show();
            return;
        }
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = (int) (10 * getResources().getDisplayMetrics().density);
        iv.setPadding(pad, pad, pad, pad);
        new AlertDialog.Builder(this)
                .setTitle(Format.date(p.takenMs))
                .setView(iv)
                .setPositiveButton("CERRAR", null)
                .setNeutralButton("ELIMINAR", (d, w) -> confirmDeletePhoto(p))
                .show();
    }

    private void confirmDeletePhoto(Photo p) {
        new AlertDialog.Builder(this)
                .setTitle("¿Eliminar esta foto?")
                .setMessage("Se borrará también del almacenamiento de la app.")
                .setPositiveButton("ELIMINAR", (d, w) -> {
                    App.get(this).db().deletePhoto(p.id);
                    File f = p.resolve(photosDir());
                    if (f.exists()) f.delete();
                    bindPhotos();
                })
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_GPX && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                GpxExporter.writeToUri(this, uri, ride, points);
                Toast.makeText(this, "GPX guardado", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "No se pudo guardar el GPX", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (requestCode == REQ_CAMERA) {
            if (resultCode == RESULT_OK && pendingCameraFile != null
                    && pendingCameraFile.exists() && pendingCameraFile.length() > 0) {
                importPhoto(Uri.fromFile(pendingCameraFile));
            }
            if (pendingCameraFile != null && pendingCameraFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                pendingCameraFile.delete();
            }
            pendingCameraFile = null;
            return;
        }
        if (requestCode == REQ_GALLERY && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            importPhoto(data.getData());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        StravaHelper.onPermissionResult(this, requestCode, permissions, grantResults, ride, points);
    }
}
