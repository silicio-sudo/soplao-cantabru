package com.soplaocantabru.app.io;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.JsonReader;
import android.util.JsonWriter;

import com.soplaocantabru.app.App;
import com.soplaocantabru.app.data.Db;
import com.soplaocantabru.app.data.TrackPoint;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Copia completa de Soplao Cántabru en un único JSON comprimido (rutas con todos sus
 * puntos, bicis, mantenimiento y segmentos). Se puede guardar en la nube y
 * restaurar en otro móvil.
 */
public final class BackupManager {

    public static final String FILE_NAME = "Soplao Cántabru_copia_completa.json.gz";
    public static final int FORMAT = 1;

    /** Evita que una restauración y una copia se ejecuten a la vez. */
    public static final Object LOCK = new Object();

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Soplao Cántabru-restore");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final String[] POINT_COLUMNS = {
            "lat", "lon", "ele", "t", "speed", "acc", "mt", "hr", "cad", "pwr", "sspeed"
    };
    private static final String[][] BIKE_SPEC = {
            {"id", "L"}, {"name", "S"}, {"type", "S"}, {"brand", "S"}, {"model", "S"},
            {"notes", "S"}, {"active", "L"}, {"created_at", "L"}
    };
    private static final String[][] TASK_SPEC = {
            {"id", "L"}, {"bike_id", "L"}, {"name", "S"}, {"interval_km", "D"},
            {"last_km", "D"}, {"last_date", "L"}, {"notes", "S"}, {"created_at", "L"}
    };
    private static final String[][] LOG_SPEC = {
            {"id", "L"}, {"bike_id", "L"}, {"task_id", "L"}, {"name", "S"},
            {"km", "D"}, {"date_ms", "L"}, {"notes", "S"}, {"created_at", "L"}
    };
    private static final String[][] SEGMENT_SPEC = {
            {"id", "L"}, {"name", "S"}, {"sport", "S"}, {"start_lat", "D"},
            {"start_lon", "D"}, {"end_lat", "D"}, {"end_lon", "D"},
            {"distance_m", "D"}, {"elev_gain_m", "D"}, {"created_at", "L"}
    };
    private static final String[][] ACTIVITY_SPEC = {
            {"id", "L"}, {"sport", "S"}, {"name", "S"}, {"start_time", "L"},
            {"end_time", "L"}, {"elapsed_s", "L"}, {"moving_s", "L"},
            {"distance_m", "D"}, {"elev_gain_m", "D"}, {"elev_loss_m", "D"},
            {"avg_speed", "D"}, {"max_speed", "D"}, {"calories", "L"},
            {"avg_hr", "L"}, {"max_hr", "L"}, {"avg_cadence", "L"},
            {"max_cadence", "L"}, {"avg_power", "L"}, {"max_power", "L"},
            {"bike_id", "L"}, {"stats_version", "L"}, {"created_at", "L"}
    };
    private static final String[][] EFFORT_SPEC = {
            {"id", "L"}, {"segment_id", "L"}, {"start_ms", "L"}, {"elapsed_s", "L"},
            {"distance_m", "D"}, {"avg_speed", "D"}, {"created_at", "L"}
    };

    private BackupManager() {
    }

    public interface RestoreCallback {
        void onFinished(RestoreResult result);
    }

    public static final class RestoreResult {
        public final boolean ok;
        public final int activities;
        public final int points;
        public final int bikes;
        public final int segments;
        public final int efforts;
        public final String error;

        RestoreResult(boolean ok, int activities, int points, int bikes, int segments,
                      int efforts, String error) {
            this.ok = ok;
            this.activities = activities;
            this.points = points;
            this.bikes = bikes;
            this.segments = segments;
            this.efforts = efforts;
            this.error = error;
        }
    }

    // ---------------- Exportar ----------------

    /** Escribe la copia completa comprimida. Cierra el flujo recibido. */
    public static void write(Context context, OutputStream raw) throws Exception {
        synchronized (LOCK) {
            Db db = App.get(context).db();
            SQLiteDatabase sql = db.getReadableDatabase();
            GZIPOutputStream gz = new GZIPOutputStream(raw);
            JsonWriter w = new JsonWriter(new OutputStreamWriter(gz, StandardCharsets.UTF_8));
            try {
                w.beginObject();
                w.name("app").value("Soplao Cántabru");
                w.name("format").value(FORMAT);
                w.name("exported_at").value(System.currentTimeMillis());

                writeSettings(context, w);
                writeBikes(sql, w);
                writeTasks(sql, w);
                writeLogs(sql, w);
                writeSegments(sql, w);
                writeActivities(sql, w);

                w.endObject();
                w.flush();
            } finally {
                w.close();
            }
        }
    }

    private static void writeSettings(Context context, JsonWriter w) throws IOException {
        App app = App.get(context);
        w.name("settings").beginObject();
        w.name("weight_kg").value(app.weightKg());
        w.name("wheel_mm").value(app.wheelCircumferenceMm());
        w.name("auto_pause").value(app.autoPause());
        w.name("online_maps").value(app.onlineMaps());
        w.name("voice").value(app.voiceEnabled());
        w.endObject();
    }

    private static void writeBikes(SQLiteDatabase sql, JsonWriter w) throws IOException {
        Cursor c = sql.query("bikes", null, null, null, null, null, "id ASC");
        w.name("bikes").beginArray();
        try {
            while (c.moveToNext()) {
                w.beginObject();
                w.name("id").value(l(c, "id"));
                w.name("name").value(s(c, "name"));
                w.name("type").value(s(c, "type"));
                w.name("brand").value(s(c, "brand"));
                w.name("model").value(s(c, "model"));
                w.name("notes").value(s(c, "notes"));
                w.name("active").value(l(c, "active"));
                w.name("created_at").value(l(c, "created_at"));
                w.endObject();
            }
        } finally {
            c.close();
        }
        w.endArray();
    }

    private static void writeTasks(SQLiteDatabase sql, JsonWriter w) throws IOException {
        Cursor c = sql.query("bike_tasks", null, null, null, null, null, "id ASC");
        w.name("bike_tasks").beginArray();
        try {
            while (c.moveToNext()) {
                w.beginObject();
                w.name("id").value(l(c, "id"));
                w.name("bike_id").value(l(c, "bike_id"));
                w.name("name").value(s(c, "name"));
                w.name("interval_km").value(d(c, "interval_km"));
                w.name("last_km").value(d(c, "last_km"));
                w.name("last_date").value(l(c, "last_date"));
                w.name("notes").value(s(c, "notes"));
                w.name("created_at").value(l(c, "created_at"));
                w.endObject();
            }
        } finally {
            c.close();
        }
        w.endArray();
    }

    private static void writeLogs(SQLiteDatabase sql, JsonWriter w) throws IOException {
        Cursor c = sql.query("bike_logs", null, null, null, null, null, "id ASC");
        w.name("bike_logs").beginArray();
        try {
            while (c.moveToNext()) {
                w.beginObject();
                w.name("id").value(l(c, "id"));
                w.name("bike_id").value(l(c, "bike_id"));
                w.name("task_id").value(l(c, "task_id"));
                w.name("name").value(s(c, "name"));
                w.name("km").value(d(c, "km"));
                w.name("date_ms").value(l(c, "date_ms"));
                w.name("notes").value(s(c, "notes"));
                w.name("created_at").value(l(c, "created_at"));
                w.endObject();
            }
        } finally {
            c.close();
        }
        w.endArray();
    }

    private static void writeSegments(SQLiteDatabase sql, JsonWriter w) throws IOException {
        Cursor c = sql.query("segments", null, null, null, null, null, "id ASC");
        w.name("segments").beginArray();
        try {
            while (c.moveToNext()) {
                w.beginObject();
                w.name("id").value(l(c, "id"));
                w.name("name").value(s(c, "name"));
                w.name("sport").value(s(c, "sport"));
                w.name("start_lat").value(d(c, "start_lat"));
                w.name("start_lon").value(d(c, "start_lon"));
                w.name("end_lat").value(d(c, "end_lat"));
                w.name("end_lon").value(d(c, "end_lon"));
                w.name("distance_m").value(d(c, "distance_m"));
                w.name("elev_gain_m").value(d(c, "elev_gain_m"));
                w.name("created_at").value(l(c, "created_at"));
                w.endObject();
            }
        } finally {
            c.close();
        }
        w.endArray();
    }

    private static void writeActivities(SQLiteDatabase sql, JsonWriter w) throws IOException {
        Cursor c = sql.query("activities", null, null, null, null, null, "start_time ASC");
        w.name("activities").beginArray();
        try {
            while (c.moveToNext()) {
                long id = l(c, "id");
                w.beginObject();
                w.name("id").value(id);
                w.name("sport").value(s(c, "sport"));
                w.name("name").value(s(c, "name"));
                w.name("start_time").value(l(c, "start_time"));
                w.name("end_time").value(l(c, "end_time"));
                w.name("elapsed_s").value(l(c, "elapsed_s"));
                w.name("moving_s").value(l(c, "moving_s"));
                w.name("distance_m").value(d(c, "distance_m"));
                w.name("elev_gain_m").value(d(c, "elev_gain_m"));
                w.name("elev_loss_m").value(d(c, "elev_loss_m"));
                w.name("avg_speed").value(d(c, "avg_speed"));
                w.name("max_speed").value(d(c, "max_speed"));
                w.name("calories").value(l(c, "calories"));
                w.name("avg_hr").value(l(c, "avg_hr"));
                w.name("max_hr").value(l(c, "max_hr"));
                w.name("avg_cadence").value(l(c, "avg_cadence"));
                w.name("max_cadence").value(l(c, "max_cadence"));
                w.name("avg_power").value(l(c, "avg_power"));
                w.name("max_power").value(l(c, "max_power"));
                w.name("bike_id").value(l(c, "bike_id"));
                w.name("stats_version").value(l(c, "stats_version"));
                w.name("created_at").value(l(c, "created_at"));

                w.name("points").beginArray();
                Cursor p = sql.query("points", POINT_COLUMNS,
                        "activity_id=?", new String[]{String.valueOf(id)},
                        null, null, "seq ASC");
                try {
                    while (p.moveToNext()) {
                        w.beginArray();
                        w.value(d(p, 0));
                        w.value(d(p, 1));
                        w.value(d(p, 2));
                        w.value(l(p, 3));
                        w.value(d(p, 4));
                        w.value(d(p, 5));
                        w.value(l(p, 6));
                        w.value(l(p, 7));
                        w.value(l(p, 8));
                        w.value(l(p, 9));
                        w.value(d(p, 10));
                        w.endArray();
                    }
                } finally {
                    p.close();
                }
                w.endArray();

                w.name("efforts").beginArray();
                Cursor e = sql.query("efforts", null, "activity_id=?",
                        new String[]{String.valueOf(id)}, null, null, "id ASC");
                try {
                    while (e.moveToNext()) {
                        w.beginObject();
                        w.name("id").value(l(e, "id"));
                        w.name("segment_id").value(l(e, "segment_id"));
                        w.name("start_ms").value(l(e, "start_ms"));
                        w.name("elapsed_s").value(l(e, "elapsed_s"));
                        w.name("distance_m").value(d(e, "distance_m"));
                        w.name("avg_speed").value(d(e, "avg_speed"));
                        w.name("created_at").value(l(e, "created_at"));
                        w.endObject();
                    }
                } finally {
                    e.close();
                }
                w.endArray();
                w.endObject();
            }
        } finally {
            c.close();
        }
        w.endArray();
    }

    // ---------------- Restaurar ----------------

    public static void restoreAsync(Context context, Uri uri, RestoreCallback callback) {
        final Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            RestoreResult result;
            try (InputStream in = app.getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException("No se pudo abrir el archivo");
                result = restore(app, in);
            } catch (Exception e) {
                result = new RestoreResult(false, 0, 0, 0, 0, 0, friendly(e));
            }
            final RestoreResult r = result;
            MAIN.post(() -> callback.onFinished(r));
        });
    }

    /** Restaura la copia reemplazando todos los datos actuales. */
    public static RestoreResult restore(Context context, InputStream raw) throws Exception {
        synchronized (LOCK) {
            BufferedInputStream buffered = new BufferedInputStream(raw);
            buffered.mark(2);
            int b1 = buffered.read();
            int b2 = buffered.read();
            buffered.reset();
            InputStream data = (b1 == 0x1f && b2 == 0x8b)
                    ? new GZIPInputStream(buffered) : buffered;

            JsonReader r = new JsonReader(new InputStreamReader(data, StandardCharsets.UTF_8));
            try {
                r.beginObject();
                expect(r, "app");
                String appName = r.nextString();
                if (!"Soplao Cántabru".equals(appName)) {
                    throw new IOException("El archivo no es una copia de Soplao Cántabru");
                }
                expect(r, "format");
                int format = r.nextInt();
                if (format > FORMAT) {
                    throw new IOException("La copia es de una versión más nueva de Soplao Cántabru");
                }

                App app = App.get(context);
                SQLiteDatabase db = app.db().getWritableDatabase();
                List<ContentValues> bikes = new ArrayList<>();
                List<ContentValues> tasks = new ArrayList<>();
                List<ContentValues> logs = new ArrayList<>();
                List<ContentValues> segments = new ArrayList<>();
                List<ContentValues> efforts = new ArrayList<>();
                BackupSettings settings = new BackupSettings();
                int[] counts = new int[3]; // actividades, puntos, esfuerzos leídos

                SQLiteStatement pointStmt = null;
                db.beginTransaction();
                try {
                    deleteAll(db);
                    pointStmt = db.compileStatement(
                            "INSERT INTO points(activity_id,seq,lat,lon,ele,t,speed,acc,mt,hr,cad,pwr,sspeed) " +
                                    "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)");

                    while (r.hasNext()) {
                        String name = r.nextName();
                        switch (name) {
                            case "exported_at":
                                r.skipValue();
                                break;
                            case "settings":
                                settings = readSettings(r);
                                break;
                            case "bikes":
                                bikes = readRows(r, BIKE_SPEC);
                                break;
                            case "bike_tasks":
                                tasks = readRows(r, TASK_SPEC);
                                break;
                            case "bike_logs":
                                logs = readRows(r, LOG_SPEC);
                                break;
                            case "segments":
                                segments = readRows(r, SEGMENT_SPEC);
                                break;
                            case "activities":
                                readActivities(r, db, pointStmt, efforts, counts);
                                break;
                            default:
                                r.skipValue();
                                break;
                        }
                    }

                    // Las bicis y los segmentos primero para respetar las claves foráneas.
                    insertRows(db, "bikes", bikes);
                    insertRows(db, "bike_tasks", tasks);
                    insertRows(db, "bike_logs", logs);
                    insertRows(db, "segments", segments);
                    insertRows(db, "efforts", efforts);

                    // En el dispositivo nuevo las rutas deben volver a copiarse a la nube.
                    db.execSQL("UPDATE activities SET cloud_ms=0");
                    db.setTransactionSuccessful();
                } finally {
                    if (pointStmt != null) pointStmt.close();
                    db.endTransaction();
                }

                settings.apply(app);
                app.setCloudDirty(true);

                return new RestoreResult(true, counts[0], counts[1], bikes.size(),
                        segments.size(), efforts.size(), null);
            } finally {
                try {
                    r.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static void readActivities(JsonReader r, SQLiteDatabase db,
                                       SQLiteStatement pointStmt,
                                       List<ContentValues> allEfforts,
                                       int[] counts) throws IOException {
        r.beginArray();
        while (r.hasNext()) {
            ContentValues values = new ContentValues();
            List<TrackPoint> points = new ArrayList<>();
            List<ContentValues> efforts = new ArrayList<>();

            r.beginObject();
            while (r.hasNext()) {
                String name = r.nextName();
                if ("points".equals(name)) {
                    readPoints(r, points);
                } else if ("efforts".equals(name)) {
                    readEfforts(r, efforts);
                } else if (!putKnown(values, name, r, ACTIVITY_SPEC)) {
                    r.skipValue();
                }
            }
            r.endObject();

            Long rawId = values.getAsLong("id");
            if (rawId == null || rawId <= 0) {
                throw new IOException("Ruta sin identificador en la copia");
            }
            long id = rawId;
            db.insertOrThrow("activities", null, values);

            for (int i = 0; i < points.size(); i++) {
                TrackPoint p = points.get(i);
                pointStmt.bindLong(1, id);
                pointStmt.bindLong(2, i);
                pointStmt.bindDouble(3, p.lat);
                pointStmt.bindDouble(4, p.lon);
                pointStmt.bindDouble(5, p.ele);
                pointStmt.bindLong(6, p.timeMs);
                pointStmt.bindDouble(7, p.speed);
                pointStmt.bindDouble(8, p.accuracy);
                pointStmt.bindLong(9, p.movingMs);
                pointStmt.bindLong(10, p.hr);
                pointStmt.bindLong(11, p.cadence);
                pointStmt.bindLong(12, p.power);
                pointStmt.bindDouble(13, p.sensorSpeed);
                pointStmt.executeInsert();
            }
            for (ContentValues e : efforts) {
                e.put("activity_id", id);
                allEfforts.add(e);
            }

            counts[0]++;
            counts[1] += points.size();
            counts[2] += efforts.size();
        }
        r.endArray();
    }

    private static void readPoints(JsonReader r, List<TrackPoint> points) throws IOException {
        r.beginArray();
        while (r.hasNext()) {
            r.beginArray();
            TrackPoint p = new TrackPoint();
            p.lat = r.nextDouble();
            p.lon = r.nextDouble();
            p.ele = r.nextDouble();
            p.timeMs = r.nextLong();
            p.speed = r.nextDouble();
            p.accuracy = r.nextDouble();
            p.movingMs = r.nextLong();
            p.hr = (int) r.nextLong();
            p.cadence = (int) r.nextLong();
            p.power = (int) r.nextLong();
            p.sensorSpeed = r.nextDouble();
            r.endArray();
            points.add(p);
        }
        r.endArray();
    }

    private static void readEfforts(JsonReader r, List<ContentValues> efforts) throws IOException {
        r.beginArray();
        while (r.hasNext()) {
            ContentValues v = new ContentValues();
            r.beginObject();
            while (r.hasNext()) {
                String name = r.nextName();
                if (!putKnown(v, name, r, EFFORT_SPEC)) r.skipValue();
            }
            r.endObject();
            efforts.add(v);
        }
        r.endArray();
    }

    private static BackupSettings readSettings(JsonReader r) throws IOException {
        BackupSettings s = new BackupSettings();
        r.beginObject();
        while (r.hasNext()) {
            String name = r.nextName();
            switch (name) {
                case "weight_kg":
                    s.weight = (float) r.nextDouble();
                    s.hasWeight = true;
                    break;
                case "wheel_mm":
                    s.wheel = (int) r.nextLong();
                    s.hasWheel = true;
                    break;
                case "auto_pause":
                    s.autoPause = r.nextBoolean();
                    s.hasAutoPause = true;
                    break;
                case "online_maps":
                    s.onlineMaps = r.nextBoolean();
                    s.hasOnlineMaps = true;
                    break;
                case "voice":
                    s.voice = r.nextBoolean();
                    s.hasVoice = true;
                    break;
                default:
                    r.skipValue();
                    break;
            }
        }
        r.endObject();
        return s;
    }

    private static List<ContentValues> readRows(JsonReader r, String[][] spec) throws IOException {
        List<ContentValues> rows = new ArrayList<>();
        r.beginArray();
        while (r.hasNext()) {
            ContentValues v = new ContentValues();
            r.beginObject();
            while (r.hasNext()) {
                String name = r.nextName();
                if (!putKnown(v, name, r, spec)) r.skipValue();
            }
            r.endObject();
            rows.add(v);
        }
        r.endArray();
        return rows;
    }

    private static boolean putKnown(ContentValues values, String name, JsonReader r,
                                    String[][] spec) throws IOException {
        for (String[] field : spec) {
            if (!field[0].equals(name)) continue;
            if ("L".equals(field[1])) {
                values.put(name, r.nextLong());
            } else if ("D".equals(field[1])) {
                values.put(name, r.nextDouble());
            } else {
                values.put(name, r.nextString());
            }
            return true;
        }
        return false;
    }

    private static void insertRows(SQLiteDatabase db, String table, List<ContentValues> rows)
            throws IOException {
        for (ContentValues v : rows) {
            if (db.insertOrThrow(table, null, v) < 0) {
                throw new IOException("No se pudo restaurar la tabla " + table);
            }
        }
    }

    private static void deleteAll(SQLiteDatabase db) {
        db.execSQL("DELETE FROM efforts");
        db.execSQL("DELETE FROM points");
        db.execSQL("DELETE FROM bike_logs");
        db.execSQL("DELETE FROM bike_tasks");
        db.execSQL("DELETE FROM activities");
        db.execSQL("DELETE FROM bikes");
        db.execSQL("DELETE FROM segments");
    }

    private static void expect(JsonReader r, String name) throws IOException {
        if (!r.hasNext()) throw new IOException("Copia incompleta");
        String found = r.nextName();
        if (!name.equals(found)) throw new IOException("Formato de copia no válido");
    }

    private static long l(Cursor c, String column) {
        return c.getLong(c.getColumnIndexOrThrow(column));
    }

    private static double d(Cursor c, String column) {
        return finite(c.getDouble(c.getColumnIndexOrThrow(column)));
    }

    private static String s(Cursor c, String column) {
        String value = c.getString(c.getColumnIndexOrThrow(column));
        return value == null ? "" : value;
    }

    private static long l(Cursor c, int index) {
        return c.getLong(index);
    }

    private static double d(Cursor c, int index) {
        return finite(c.getDouble(index));
    }

    /** El JSON no admite NaN ni infinito; se guardan como 0. */
    private static double finite(double value) {
        return Double.isNaN(value) || Double.isInfinite(value) ? 0d : value;
    }

    private static String friendly(Exception e) {
        String message = e.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return "No se pudo restaurar la copia (" + e.getClass().getSimpleName() + ")";
        }
        return message;
    }

    private static final class BackupSettings {
        float weight;
        int wheel;
        boolean autoPause;
        boolean onlineMaps;
        boolean voice;
        boolean hasWeight;
        boolean hasWheel;
        boolean hasAutoPause;
        boolean hasOnlineMaps;
        boolean hasVoice;

        void apply(App app) {
            if (hasWeight && weight >= 30 && weight <= 250) app.setWeightKg(weight);
            if (hasWheel && wheel >= 1000 && wheel <= 3000) app.setWheelCircumferenceMm(wheel);
            if (hasAutoPause) app.setAutoPause(autoPause);
            if (hasOnlineMaps) app.setOnlineMaps(onlineMaps);
            if (hasVoice) app.setVoiceEnabled(voice);
        }
    }
}
