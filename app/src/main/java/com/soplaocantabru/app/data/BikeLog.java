package com.soplaocantabru.app.data;

import android.database.Cursor;

public class BikeLog {

    public long id;
    public long bikeId;
    public long taskId;
    public String name = "";
    public double km;
    public long dateMs;
    public String notes = "";

    public static BikeLog from(Cursor c) {
        BikeLog l = new BikeLog();
        l.id = c.getLong(c.getColumnIndexOrThrow("id"));
        l.bikeId = c.getLong(c.getColumnIndexOrThrow("bike_id"));
        l.taskId = c.getLong(c.getColumnIndexOrThrow("task_id"));
        l.name = c.getString(c.getColumnIndexOrThrow("name"));
        l.km = c.getDouble(c.getColumnIndexOrThrow("km"));
        l.dateMs = c.getLong(c.getColumnIndexOrThrow("date_ms"));
        l.notes = c.getString(c.getColumnIndexOrThrow("notes"));
        return l;
    }
}
