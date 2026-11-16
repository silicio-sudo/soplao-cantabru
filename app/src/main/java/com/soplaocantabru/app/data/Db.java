package com.soplaocantabru.app.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;

import com.soplaocantabru.app.App;
import com.soplaocantabru.app.util.TrackAnalyzer;

import java.util.ArrayList;
import java.util.List;

public class Db extends SQLiteOpenHelper {

    private static final String NAME = "Soplao Cántabru.db";
    private static final int VERSION = 6;
    private static final int STATS_VERSION = 2;

    private final Context context;

    public Db(Context context) {
        super(context, NAME, null, VERSION);
        this.context = context.getApplicationContext();
    }

    private void dirty() {
        try {
            App.get(context).setCloudDirty(true);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE activities (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "sport TEXT NOT NULL," +
                "name TEXT NOT NULL," +
                "start_time INTEGER NOT NULL," +
                "end_time INTEGER NOT NULL," +
                "elapsed_s INTEGER NOT NULL DEFAULT 0," +
                "moving_s INTEGER NOT NULL DEFAULT 0," +
                "distance_m REAL NOT NULL DEFAULT 0," +
                "elev_gain_m REAL NOT NULL DEFAULT 0," +
                "elev_loss_m REAL NOT NULL DEFAULT 0," +
                "avg_speed REAL NOT NULL DEFAULT 0," +
                "max_speed REAL NOT NULL DEFAULT 0," +
                "calories INTEGER NOT NULL DEFAULT 0," +
                "avg_hr INTEGER NOT NULL DEFAULT 0," +
                "max_hr INTEGER NOT NULL DEFAULT 0," +
                "avg_cadence INTEGER NOT NULL DEFAULT 0," +
                "max_cadence INTEGER NOT NULL DEFAULT 0," +
                "avg_power INTEGER NOT NULL DEFAULT 0," +
                "max_power INTEGER NOT NULL DEFAULT 0," +
                "bike_id INTEGER NOT NULL DEFAULT 0," +
                "cloud_ms INTEGER NOT NULL DEFAULT 0," +
                "stats_version INTEGER NOT NULL DEFAULT 2," +
                "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE points (" +
                "activity_id INTEGER NOT NULL," +
                "seq INTEGER NOT NULL," +
                "lat REAL NOT NULL," +
                "lon REAL NOT NULL," +
                "ele REAL NOT NULL DEFAULT 0," +
                "t INTEGER NOT NULL," +
                "speed REAL NOT NULL DEFAULT 0," +
                "acc REAL NOT NULL DEFAULT 0," +
                "mt INTEGER NOT NULL DEFAULT 0," +
                "hr INTEGER NOT NULL DEFAULT 0," +
                "cad INTEGER NOT NULL DEFAULT 0," +
                "pwr INTEGER NOT NULL DEFAULT 0," +
                "sspeed REAL NOT NULL DEFAULT 0," +
                "PRIMARY KEY (activity_id, seq)," +
                "FOREIGN KEY (activity_id) REFERENCES activities(id) ON DELETE CASCADE)");

        db.execSQL("CREATE TABLE segments (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "name TEXT NOT NULL," +
                "sport TEXT NOT NULL," +
                "start_lat REAL NOT NULL," +
                "start_lon REAL NOT NULL," +
                "end_lat REAL NOT NULL," +
                "end_lon REAL NOT NULL," +
                "distance_m REAL NOT NULL," +
                "elev_gain_m REAL NOT NULL DEFAULT 0," +
                "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE efforts (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "segment_id INTEGER NOT NULL," +
                "activity_id INTEGER NOT NULL," +
                "start_ms INTEGER NOT NULL," +
                "elapsed_s INTEGER NOT NULL," +
                "distance_m REAL NOT NULL," +
                "avg_speed REAL NOT NULL," +
                "created_at INTEGER NOT NULL," +
                "FOREIGN KEY (segment_id) REFERENCES segments(id) ON DELETE CASCADE," +
                "FOREIGN KEY (activity_id) REFERENCES activities(id) ON DELETE CASCADE)");

        db.execSQL("CREATE TABLE bikes (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "name TEXT NOT NULL," +
                "type TEXT NOT NULL DEFAULT ''," +
                "brand TEXT NOT NULL DEFAULT ''," +
                "model TEXT NOT NULL DEFAULT ''," +
                "notes TEXT NOT NULL DEFAULT ''," +
                "active INTEGER NOT NULL DEFAULT 1," +
                "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE bike_tasks (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "bike_id INTEGER NOT NULL," +
                "name TEXT NOT NULL," +
                "interval_km REAL NOT NULL DEFAULT 0," +
                "last_km REAL NOT NULL DEFAULT 0," +
                "last_date INTEGER NOT NULL DEFAULT 0," +
                "notes TEXT NOT NULL DEFAULT ''," +
                "created_at INTEGER NOT NULL," +
                "FOREIGN KEY (bike_id) REFERENCES bikes(id) ON DELETE CASCADE)");

        db.execSQL("CREATE TABLE bike_logs (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "bike_id INTEGER NOT NULL," +
                "task_id INTEGER NOT NULL DEFAULT 0," +
                "name TEXT NOT NULL," +
                "km REAL NOT NULL DEFAULT 0," +
                "date_ms INTEGER NOT NULL," +
                "notes TEXT NOT NULL DEFAULT ''," +
                "created_at INTEGER NOT NULL," +
                "FOREIGN KEY (bike_id) REFERENCES bikes(id) ON DELETE CASCADE)");

        db.execSQL("CREATE TABLE photos (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                "activity_id INTEGER NOT NULL," +
                "file TEXT NOT NULL," +
                "lat REAL NOT NULL DEFAULT 0," +
                "lon REAL NOT NULL DEFAULT 0," +
                "taken_ms INTEGER NOT NULL DEFAULT 0," +
                "caption TEXT NOT NULL DEFAULT ''," +
                "created_at INTEGER NOT NULL," +
                "FOREIGN KEY (activity_id) REFERENCES activities(id) ON DELETE CASCADE)");

        db.execSQL("CREATE INDEX idx_activities_start ON activities(start_time)");
        db.execSQL("CREATE INDEX idx_activities_bike ON activities(bike_id, start_time)");
        db.execSQL("CREATE INDEX idx_activities_cloud ON activities(cloud_ms, start_time)");
        db.execSQL("CREATE INDEX idx_efforts_segment ON efforts(segment_id, elapsed_s)");
        db.execSQL("CREATE INDEX idx_points_activity ON points(activity_id, seq)");
        db.execSQL("CREATE INDEX idx_bike_tasks_bike ON bike_tasks(bike_id)");
        db.execSQL("CREATE INDEX idx_bike_logs_bike ON bike_logs(bike_id, date_ms)");
        db.execSQL("CREATE INDEX idx_photos_activity ON photos(activity_id, taken_ms)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE activities ADD COLUMN avg_hr INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE activities ADD COLUMN max_hr INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE activities ADD COLUMN avg_cadence INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE activities ADD COLUMN max_cadence INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE activities ADD COLUMN avg_power INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE activities ADD COLUMN max_power INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE points ADD COLUMN hr INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE points ADD COLUMN cad INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE points ADD COLUMN pwr INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE points ADD COLUMN sspeed REAL NOT NULL DEFAULT 0");
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE activities ADD COLUMN stats_version INTEGER NOT NULL DEFAULT 1");
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE activities ADD COLUMN bike_id INTEGER NOT NULL DEFAULT 0");
            db.execSQL("CREATE TABLE IF NOT EXISTS bikes (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "name TEXT NOT NULL," +
                    "type TEXT NOT NULL DEFAULT ''," +
                    "brand TEXT NOT NULL DEFAULT ''," +
                    "model TEXT NOT NULL DEFAULT ''," +
                    "notes TEXT NOT NULL DEFAULT ''," +
                    "active INTEGER NOT NULL DEFAULT 1," +
                    "created_at INTEGER NOT NULL)");
            db.execSQL("CREATE TABLE IF NOT EXISTS bike_tasks (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "bike_id INTEGER NOT NULL," +
                    "name TEXT NOT NULL," +
                    "interval_km REAL NOT NULL DEFAULT 0," +
                    "last_km REAL NOT NULL DEFAULT 0," +
                    "last_date INTEGER NOT NULL DEFAULT 0," +
                    "notes TEXT NOT NULL DEFAULT ''," +
                    "created_at INTEGER NOT NULL," +
                    "FOREIGN KEY (bike_id) REFERENCES bikes(id) ON DELETE CASCADE)");
            db.execSQL("CREATE TABLE IF NOT EXISTS bike_logs (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "bike_id INTEGER NOT NULL," +
                    "task_id INTEGER NOT NULL DEFAULT 0," +
                    "name TEXT NOT NULL," +
                    "km REAL NOT NULL DEFAULT 0," +
                    "date_ms INTEGER NOT NULL," +
                    "notes TEXT NOT NULL DEFAULT ''," +
                    "created_at INTEGER NOT NULL," +
                    "FOREIGN KEY (bike_id) REFERENCES bikes(id) ON DELETE CASCADE)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_activities_bike " +
                    "ON activities(bike_id, start_time)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_bike_tasks_bike ON bike_tasks(bike_id)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_bike_logs_bike " +
                    "ON bike_logs(bike_id, date_ms)");
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE activities ADD COLUMN cloud_ms INTEGER NOT NULL DEFAULT 0");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_activities_cloud " +
                    "ON activities(cloud_ms, start_time)");
        }
        if (oldVersion < 6) {
            db.execSQL("CREATE TABLE IF NOT EXISTS photos (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "activity_id INTEGER NOT NULL," +
                    "file TEXT NOT NULL," +
                    "lat REAL NOT NULL DEFAULT 0," +
                    "lon REAL NOT NULL DEFAULT 0," +
                    "taken_ms INTEGER NOT NULL DEFAULT 0," +
                    "caption TEXT NOT NULL DEFAULT ''," +
                    "created_at INTEGER NOT NULL," +
                    "FOREIGN KEY (activity_id) REFERENCES activities(id) ON DELETE CASCADE)");
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_photos_activity " +
                    "ON photos(activity_id, taken_ms)");
        }
    }

    // ---------------- Actividades ----------------

    public long insertRide(Ride r, List<TrackPoint> points) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues v = new ContentValues();
            v.put("sport", r.sport);
            v.put("name", r.name);
            v.put("start_time", r.startMs);
            v.put("end_time", r.endMs);
            v.put("elapsed_s", r.elapsedS);
            v.put("moving_s", r.durationS);
            v.put("distance_m", r.distanceM);
            v.put("elev_gain_m", r.elevGain);
            v.put("elev_loss_m", r.elevLoss);
            v.put("avg_speed", r.avgSpeed);
            v.put("max_speed", r.maxSpeed);
            v.put("calories", r.calories);
            v.put("avg_hr", r.avgHr);
            v.put("max_hr", r.maxHr);
            v.put("avg_cadence", r.avgCadence);
            v.put("max_cadence", r.maxCadence);
            v.put("avg_power", r.avgPower);
            v.put("max_power", r.maxPower);
            v.put("bike_id", r.bikeId);
            v.put("stats_version", STATS_VERSION);
            v.put("created_at", System.currentTimeMillis());
            long id = db.insertOrThrow("activities", null, v);
            r.id = id;

            SQLiteStatement st = db.compileStatement(
                    "INSERT INTO points(activity_id,seq,lat,lon,ele,t,speed,acc,mt,hr,cad,pwr,sspeed) " +
                            "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)");
            for (int i = 0; i < points.size(); i++) {
                TrackPoint p = points.get(i);
                st.bindLong(1, id);
                st.bindLong(2, i);
                st.bindDouble(3, p.lat);
                st.bindDouble(4, p.lon);
                st.bindDouble(5, p.ele);
                st.bindLong(6, p.timeMs);
                st.bindDouble(7, p.speed);
                st.bindDouble(8, p.accuracy);
                st.bindLong(9, p.movingMs);
                st.bindLong(10, p.hr);
                st.bindLong(11, p.cadence);
                st.bindLong(12, p.power);
                st.bindDouble(13, p.sensorSpeed);
                st.executeInsert();
            }
            st.close();
            db.setTransactionSuccessful();
            dirty();
            return id;
        } finally {
            db.endTransaction();
        }
    }

    public List<TrackPoint> points(long activityId) {
        List<TrackPoint> list = new ArrayList<>();
        Cursor c = getReadableDatabase().query("points",
                new String[]{"lat", "lon", "ele", "t", "speed", "acc", "mt", "hr", "cad", "pwr", "sspeed"},
                "activity_id=?", new String[]{String.valueOf(activityId)},
                null, null, "seq ASC");
        try {
            while (c.moveToNext()) {
                TrackPoint p = new TrackPoint();
                p.lat = c.getDouble(0);
                p.lon = c.getDouble(1);
                p.ele = c.getDouble(2);
                p.timeMs = c.getLong(3);
                p.speed = c.getDouble(4);
                p.accuracy = c.getDouble(5);
                p.movingMs = c.getLong(6);
                p.hr = c.getInt(7);
                p.cadence = c.getInt(8);
                p.power = c.getInt(9);
                p.sensorSpeed = c.getDouble(10);
                list.add(p);
            }
        } finally {
            c.close();
        }
        return list;
    }

    public List<Ride> rides(int limit, String sport) {
        List<Ride> list = new ArrayList<>();
        String where = sport == null ? null : "sport=?";
        String[] args = sport == null ? null : new String[]{sport};
        Cursor c = getReadableDatabase().query("activities", null, where, args,
                null, null, "start_time DESC", String.valueOf(limit));
        try {
            while (c.moveToNext()) list.add(Ride.from(c));
        } finally {
            c.close();
        }
        return list;
    }

    public Ride ride(long id) {
        Cursor c = getReadableDatabase().query("activities", null, "id=?",
                new String[]{String.valueOf(id)}, null, null, null);
        try {
            return c.moveToFirst() ? Ride.from(c) : null;
        } finally {
            c.close();
        }
    }

    public void renameRide(long id, String name) {
        ContentValues v = new ContentValues();
        v.put("name", name);
        getWritableDatabase().update("activities", v, "id=?", new String[]{String.valueOf(id)});
        dirty();
    }

    public void deleteRide(long id) {
        getWritableDatabase().delete("activities", "id=?", new String[]{String.valueOf(id)});
        dirty();
    }

    /** Marca la ruta como copiada en la nube (0 = pendiente). */
    public void setRideCloud(long id, long ms) {
        ContentValues v = new ContentValues();
        v.put("cloud_ms", ms);
        getWritableDatabase().update("activities", v, "id=?", new String[]{String.valueOf(id)});
    }

    /** Rutas que todavía no se han copiado a la carpeta de la nube. */
    public List<Ride> ridesPendingCloud(int limit) {
        List<Ride> list = new ArrayList<>();
        Cursor c = getReadableDatabase().query("activities", null, "cloud_ms=0", null,
                null, null, "start_time ASC", String.valueOf(limit));
        try {
            while (c.moveToNext()) list.add(Ride.from(c));
        } finally {
            c.close();
        }
        return list;
    }

    public int pendingCloudCount() {
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM activities WHERE cloud_ms=0", null);
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }

    /** Marca todas las rutas actuales como ya copiadas (por ejemplo al cambiar de carpeta). */
    public void markAllCloud(long ms) {
        ContentValues v = new ContentValues();
        v.put("cloud_ms", ms);
        getWritableDatabase().update("activities", v, null, null);
    }

    /**
     * Recalcula velocidad máxima y desnivel de las actividades grabadas con las
     * versiones antiguas (las que podían marcar picos falsos). Se ejecuta una
     * sola vez, en segundo plano, al actualizar la app.
     */
    public void recalculateLegacyStats() {
        SQLiteDatabase db = getWritableDatabase();
        List<Long> ids = new ArrayList<>();
        List<String> sports = new ArrayList<>();
        try (Cursor c = db.rawQuery(
                "SELECT id, sport FROM activities WHERE stats_version<?",
                new String[]{String.valueOf(STATS_VERSION)})) {
            while (c.moveToNext()) {
                ids.add(c.getLong(0));
                sports.add(c.getString(1));
            }
        }
        for (int i = 0; i < ids.size(); i++) {
            long id = ids.get(i);
            String sport = sports.get(i);
            List<TrackPoint> pts = points(id);
            ContentValues v = new ContentValues();
            if (pts.size() >= 3) {
                double[] gainLoss = TrackAnalyzer.elevationGainLoss(pts, sport, false);
                if (gainLoss != null) {
                    v.put("elev_gain_m", gainLoss[0]);
                    v.put("elev_loss_m", gainLoss[1]);
                }
                v.put("max_speed", TrackAnalyzer.maxSpeed(pts, sport));
            }
            v.put("stats_version", STATS_VERSION);
            db.update("activities", v, "id=?", new String[]{String.valueOf(id)});
        }
        if (!ids.isEmpty()) dirty();
    }

    public Stats statsSince(long sinceMs, String sport) {
        Stats s = new Stats();
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(*), IFNULL(SUM(distance_m),0), IFNULL(SUM(moving_s),0), IFNULL(SUM(elev_gain_m),0) " +
                        "FROM activities WHERE start_time>=?");
        List<String> args = new ArrayList<>();
        args.add(String.valueOf(sinceMs));
        if (sport != null) {
            sql.append(" AND sport=?");
            args.add(sport);
        }
        Cursor c = getReadableDatabase().rawQuery(sql.toString(), args.toArray(new String[0]));
        try {
            if (c.moveToFirst()) {
                s.count = c.getInt(0);
                s.distanceM = c.getDouble(1);
                s.seconds = c.getLong(2);
                s.elevGain = c.getDouble(3);
            }
        } finally {
            c.close();
        }
        return s;
    }

    // ---------------- Segmentos ----------------

    public long insertSegment(Segment s) {
        ContentValues v = new ContentValues();
        v.put("name", s.name);
        v.put("sport", s.sport);
        v.put("start_lat", s.startLat);
        v.put("start_lon", s.startLon);
        v.put("end_lat", s.endLat);
        v.put("end_lon", s.endLon);
        v.put("distance_m", s.distanceM);
        v.put("elev_gain_m", s.elevGain);
        v.put("created_at", System.currentTimeMillis());
        long id = getWritableDatabase().insertOrThrow("segments", null, v);
        s.id = id;
        dirty();
        return id;
    }

    public List<Segment> segments() {
        List<Segment> list = new ArrayList<>();
        Cursor c = getReadableDatabase().query("segments", null, null, null,
                null, null, "created_at DESC");
        try {
            while (c.moveToNext()) list.add(Segment.from(c));
        } finally {
            c.close();
        }
        return list;
    }

    public List<Segment> segmentsForSport(String sport) {
        List<Segment> list = new ArrayList<>();
        Cursor c = getReadableDatabase().query("segments", null, "sport=?",
                new String[]{sport}, null, null, "created_at DESC");
        try {
            while (c.moveToNext()) list.add(Segment.from(c));
        } finally {
            c.close();
        }
        return list;
    }

    public Segment segment(long id) {
        Cursor c = getReadableDatabase().query("segments", null, "id=?",
                new String[]{String.valueOf(id)}, null, null, null);
        try {
            return c.moveToFirst() ? Segment.from(c) : null;
        } finally {
            c.close();
        }
    }

    public int segmentCount() {
        Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM segments", null);
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }

    public void deleteSegment(long id) {
        getWritableDatabase().delete("segments", "id=?", new String[]{String.valueOf(id)});
        dirty();
    }

    // ---------------- Intentos ----------------

    public long insertEffort(Effort e) {
        ContentValues v = new ContentValues();
        v.put("segment_id", e.segmentId);
        v.put("activity_id", e.activityId);
        v.put("start_ms", e.startMs);
        v.put("elapsed_s", e.elapsedS);
        v.put("distance_m", e.distanceM);
        v.put("avg_speed", e.avgSpeed);
        v.put("created_at", System.currentTimeMillis());
        long id = getWritableDatabase().insertOrThrow("efforts", null, v);
        e.id = id;
        dirty();
        return id;
    }

    public List<Effort> efforts(long segmentId) {
        List<Effort> list = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT e.*, s.name AS segment_name, a.name AS activity_name " +
                        "FROM efforts e " +
                        "JOIN segments s ON s.id=e.segment_id " +
                        "JOIN activities a ON a.id=e.activity_id " +
                        "WHERE e.segment_id=? ORDER BY e.elapsed_s ASC",
                new String[]{String.valueOf(segmentId)});
        try {
            while (c.moveToNext()) list.add(Effort.from(c));
        } finally {
            c.close();
        }
        return list;
    }

    public List<Effort> effortsForRide(long activityId) {
        List<Effort> list = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT e.*, s.name AS segment_name, a.name AS activity_name " +
                        "FROM efforts e " +
                        "JOIN segments s ON s.id=e.segment_id " +
                        "JOIN activities a ON a.id=e.activity_id " +
                        "WHERE e.activity_id=? ORDER BY e.elapsed_s ASC",
                new String[]{String.valueOf(activityId)});
        try {
            while (c.moveToNext()) list.add(Effort.from(c));
        } finally {
            c.close();
        }
        return list;
    }

    public Effort bestEffort(long segmentId) {
        Cursor c = getReadableDatabase().query("efforts", null, "segment_id=?",
                new String[]{String.valueOf(segmentId)}, null, null, "elapsed_s ASC", "1");
        try {
            return c.moveToFirst() ? Effort.from(c) : null;
        } finally {
            c.close();
        }
    }

    public int effortCount(long segmentId) {
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM efforts WHERE segment_id=?",
                new String[]{String.valueOf(segmentId)});
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }

    // ---------------- Estadísticas por periodo ----------------

    public List<Ride> ridesBetween(long fromMs, long toMs, String sport) {
        List<Ride> list = new ArrayList<>();
        StringBuilder where = new StringBuilder("start_time>=? AND start_time<?");
        List<String> args = new ArrayList<>();
        args.add(String.valueOf(fromMs));
        args.add(String.valueOf(toMs));
        if (sport != null) {
            where.append(" AND sport=?");
            args.add(sport);
        }
        Cursor c = getReadableDatabase().query("activities", null, where.toString(),
                args.toArray(new String[0]), null, null, "start_time DESC");
        try {
            while (c.moveToNext()) list.add(Ride.from(c));
        } finally {
            c.close();
        }
        return list;
    }

    public Stats statsBetween(long fromMs, long toMs, String sport) {
        Stats s = new Stats();
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(*), IFNULL(SUM(distance_m),0), IFNULL(SUM(moving_s),0), " +
                        "IFNULL(SUM(elev_gain_m),0) FROM activities " +
                        "WHERE start_time>=? AND start_time<?");
        List<String> args = new ArrayList<>();
        args.add(String.valueOf(fromMs));
        args.add(String.valueOf(toMs));
        if (sport != null) {
            sql.append(" AND sport=?");
            args.add(sport);
        }
        Cursor c = getReadableDatabase().rawQuery(sql.toString(), args.toArray(new String[0]));
        try {
            if (c.moveToFirst()) {
                s.count = c.getInt(0);
                s.distanceM = c.getDouble(1);
                s.seconds = c.getLong(2);
                s.elevGain = c.getDouble(3);
            }
        } finally {
            c.close();
        }
        return s;
    }

    /** Totales agrupados por año natural (hora local del dispositivo). */
    public List<PeriodStats> yearlyTotals(String sport) {
        List<PeriodStats> list = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT CAST(strftime('%Y', start_time/1000, 'unixepoch', 'localtime') AS INTEGER) AS y, " +
                        "COUNT(*), IFNULL(SUM(distance_m),0), IFNULL(SUM(moving_s),0), " +
                        "IFNULL(SUM(elev_gain_m),0) FROM activities");
        List<String> args = new ArrayList<>();
        if (sport != null) {
            sql.append(" WHERE sport=?");
            args.add(sport);
        }
        sql.append(" GROUP BY y ORDER BY y ASC");
        Cursor c = getReadableDatabase().rawQuery(sql.toString(), args.toArray(new String[0]));
        try {
            while (c.moveToNext()) {
                PeriodStats p = new PeriodStats();
                p.label = String.valueOf(c.getInt(0));
                p.count = c.getInt(1);
                p.distanceM = c.getDouble(2);
                p.seconds = c.getLong(3);
                p.elevGain = c.getDouble(4);
                list.add(p);
            }
        } finally {
            c.close();
        }
        return list;
    }

    /** Rango temporal de las actividades: [primera, última]. Cero si no hay datos. */
    public long[] dataRange(String sport) {
        String sql = "SELECT MIN(start_time), MAX(end_time) FROM activities";
        String[] args = null;
        if (sport != null) {
            sql += " WHERE sport=?";
            args = new String[]{sport};
        }
        Cursor c = getReadableDatabase().rawQuery(sql, args);
        try {
            if (c.moveToFirst()) return new long[]{c.getLong(0), c.getLong(1)};
        } finally {
            c.close();
        }
        return new long[]{0, 0};
    }

    public void setRideBike(long activityId, long bikeId) {
        ContentValues v = new ContentValues();
        v.put("bike_id", bikeId);
        getWritableDatabase().update("activities", v, "id=?",
                new String[]{String.valueOf(activityId)});
        dirty();
    }

    // ---------------- Bicis ----------------

    public List<Bike> bikes() {
        List<Bike> list = new ArrayList<>();
        Cursor c = getReadableDatabase().query("bikes", null, null, null,
                null, null, "active DESC, created_at ASC");
        try {
            while (c.moveToNext()) list.add(Bike.from(c));
        } finally {
            c.close();
        }
        return list;
    }

    public Bike bike(long id) {
        Cursor c = getReadableDatabase().query("bikes", null, "id=?",
                new String[]{String.valueOf(id)}, null, null, null);
        try {
            return c.moveToFirst() ? Bike.from(c) : null;
        } finally {
            c.close();
        }
    }

    public long insertBike(Bike b) {
        ContentValues v = new ContentValues();
        v.put("name", b.name);
        v.put("type", b.type);
        v.put("brand", b.brand);
        v.put("model", b.model);
        v.put("notes", b.notes);
        v.put("active", b.active ? 1 : 0);
        v.put("created_at", System.currentTimeMillis());
        long id = getWritableDatabase().insertOrThrow("bikes", null, v);
        b.id = id;
        dirty();
        return id;
    }

    public void updateBike(Bike b) {
        ContentValues v = new ContentValues();
        v.put("name", b.name);
        v.put("type", b.type);
        v.put("brand", b.brand);
        v.put("model", b.model);
        v.put("notes", b.notes);
        v.put("active", b.active ? 1 : 0);
        getWritableDatabase().update("bikes", v, "id=?",
                new String[]{String.valueOf(b.id)});
        dirty();
    }

    public void deleteBike(long id) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues v = new ContentValues();
            v.put("bike_id", 0);
            db.update("activities", v, "bike_id=?", new String[]{String.valueOf(id)});
            db.delete("bikes", "id=?", new String[]{String.valueOf(id)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        dirty();
    }

    public Stats statsForBike(long bikeId) {
        Stats s = new Stats();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT COUNT(*), IFNULL(SUM(distance_m),0), IFNULL(SUM(moving_s),0), " +
                        "IFNULL(SUM(elev_gain_m),0) FROM activities WHERE bike_id=?",
                new String[]{String.valueOf(bikeId)});
        try {
            if (c.moveToFirst()) {
                s.count = c.getInt(0);
                s.distanceM = c.getDouble(1);
                s.seconds = c.getLong(2);
                s.elevGain = c.getDouble(3);
            }
        } finally {
            c.close();
        }
        return s;
    }

    public List<Ride> ridesForBike(long bikeId, int limit) {
        List<Ride> list = new ArrayList<>();
        Cursor c = getReadableDatabase().query("activities", null, "bike_id=?",
                new String[]{String.valueOf(bikeId)}, null, null,
                "start_time DESC", String.valueOf(limit));
        try {
            while (c.moveToNext()) list.add(Ride.from(c));
        } finally {
            c.close();
        }
        return list;
    }

    public List<BikeTask> bikeTasks(long bikeId) {
        List<BikeTask> list = new ArrayList<>();
        Cursor c = getReadableDatabase().query("bike_tasks", null, "bike_id=?",
                new String[]{String.valueOf(bikeId)}, null, null, "created_at ASC");
        try {
            while (c.moveToNext()) list.add(BikeTask.from(c));
        } finally {
            c.close();
        }
        return list;
    }

    public long insertBikeTask(BikeTask t) {
        ContentValues v = new ContentValues();
        v.put("bike_id", t.bikeId);
        v.put("name", t.name);
        v.put("interval_km", t.intervalKm);
        v.put("last_km", t.lastKm);
        v.put("last_date", t.lastDateMs);
        v.put("notes", t.notes);
        v.put("created_at", System.currentTimeMillis());
        long id = getWritableDatabase().insertOrThrow("bike_tasks", null, v);
        t.id = id;
        dirty();
        return id;
    }

    public void deleteBikeTask(long taskId) {
        getWritableDatabase().delete("bike_tasks", "id=?",
                new String[]{String.valueOf(taskId)});
        dirty();
    }

    /** Marca el mantenimiento como hecho hoy y guarda el registro histórico. */
    public void markTaskDone(BikeTask t, double km, long dateMs, String note) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues v = new ContentValues();
            v.put("last_km", km);
            v.put("last_date", dateMs);
            db.update("bike_tasks", v, "id=?", new String[]{String.valueOf(t.id)});
            t.lastKm = km;
            t.lastDateMs = dateMs;

            ContentValues log = new ContentValues();
            log.put("bike_id", t.bikeId);
            log.put("task_id", t.id);
            log.put("name", t.name);
            log.put("km", km);
            log.put("date_ms", dateMs);
            log.put("notes", note == null ? "" : note);
            log.put("created_at", System.currentTimeMillis());
            db.insertOrThrow("bike_logs", null, log);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        dirty();
    }

    public List<BikeLog> bikeLogs(long bikeId, int limit) {
        List<BikeLog> list = new ArrayList<>();
        Cursor c = getReadableDatabase().query("bike_logs", null, "bike_id=?",
                new String[]{String.valueOf(bikeId)}, null, null,
                "date_ms DESC", String.valueOf(limit));
        try {
            while (c.moveToNext()) list.add(BikeLog.from(c));
        } finally {
            c.close();
        }
        return list;
    }

    // ---------------- Fotos ----------------

    public long addPhoto(Photo p) {
        ContentValues v = new ContentValues();
        v.put("activity_id", p.rideId);
        v.put("file", p.file);
        v.put("lat", p.lat);
        v.put("lon", p.lon);
        v.put("taken_ms", p.takenMs);
        v.put("caption", p.caption == null ? "" : p.caption);
        v.put("created_at", System.currentTimeMillis());
        long id = getWritableDatabase().insertOrThrow("photos", null, v);
        p.id = id;
        return id;
    }

    public List<Photo> photos(long rideId) {
        List<Photo> list = new ArrayList<>();
        Cursor c = getReadableDatabase().query("photos", null, "activity_id=?",
                new String[]{String.valueOf(rideId)}, null, null, "taken_ms ASC, id ASC");
        try {
            while (c.moveToNext()) list.add(Photo.from(c));
        } finally {
            c.close();
        }
        return list;
    }

    public int photoCount(long rideId) {
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM photos WHERE activity_id=?",
                new String[]{String.valueOf(rideId)});
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }

    public void deletePhoto(long photoId) {
        getWritableDatabase().delete("photos", "id=?", new String[]{String.valueOf(photoId)});
    }
}
