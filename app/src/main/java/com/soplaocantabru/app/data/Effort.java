package com.soplaocantabru.app.data;

import android.database.Cursor;

public class Effort {

    public long id;
    public long segmentId;
    public long activityId;
    public long startMs;
    public long elapsedS;
    public double distanceM;
    public double avgSpeed;
    public long createdAt;

    // Datos de apoyo para listados.
    public String segmentName;
    public String activityName;

    public static Effort from(Cursor c) {
        Effort e = new Effort();
        e.id = c.getLong(c.getColumnIndexOrThrow("id"));
        e.segmentId = c.getLong(c.getColumnIndexOrThrow("segment_id"));
        e.activityId = c.getLong(c.getColumnIndexOrThrow("activity_id"));
        e.startMs = c.getLong(c.getColumnIndexOrThrow("start_ms"));
        e.elapsedS = c.getLong(c.getColumnIndexOrThrow("elapsed_s"));
        e.distanceM = c.getDouble(c.getColumnIndexOrThrow("distance_m"));
        e.avgSpeed = c.getDouble(c.getColumnIndexOrThrow("avg_speed"));
        e.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        int sn = c.getColumnIndex("segment_name");
        if (sn >= 0) e.segmentName = c.getString(sn);
        int an = c.getColumnIndex("activity_name");
        if (an >= 0) e.activityName = c.getString(an);
        return e;
    }
}
