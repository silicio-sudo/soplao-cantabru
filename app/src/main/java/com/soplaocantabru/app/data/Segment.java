package com.soplaocantabru.app.data;

import android.database.Cursor;

public class Segment {

    public long id;
    public String name;
    public String sport;
    public double startLat;
    public double startLon;
    public double endLat;
    public double endLon;
    public double distanceM;
    public double elevGain;
    public long createdAt;

    public static Segment from(Cursor c) {
        Segment s = new Segment();
        s.id = c.getLong(c.getColumnIndexOrThrow("id"));
        s.name = c.getString(c.getColumnIndexOrThrow("name"));
        s.sport = c.getString(c.getColumnIndexOrThrow("sport"));
        s.startLat = c.getDouble(c.getColumnIndexOrThrow("start_lat"));
        s.startLon = c.getDouble(c.getColumnIndexOrThrow("start_lon"));
        s.endLat = c.getDouble(c.getColumnIndexOrThrow("end_lat"));
        s.endLon = c.getDouble(c.getColumnIndexOrThrow("end_lon"));
        s.distanceM = c.getDouble(c.getColumnIndexOrThrow("distance_m"));
        s.elevGain = c.getDouble(c.getColumnIndexOrThrow("elev_gain_m"));
        s.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        return s;
    }
}
