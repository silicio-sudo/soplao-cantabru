package com.soplaocantabru.app.data;

import android.database.Cursor;

public class BikeTask {

    public long id;
    public long bikeId;
    public String name = "";
    public double intervalKm;
    public double lastKm;
    public long lastDateMs;
    public String notes = "";
    public long createdMs;

    public static BikeTask from(Cursor c) {
        BikeTask t = new BikeTask();
        t.id = c.getLong(c.getColumnIndexOrThrow("id"));
        t.bikeId = c.getLong(c.getColumnIndexOrThrow("bike_id"));
        t.name = c.getString(c.getColumnIndexOrThrow("name"));
        t.intervalKm = c.getDouble(c.getColumnIndexOrThrow("interval_km"));
        t.lastKm = c.getDouble(c.getColumnIndexOrThrow("last_km"));
        t.lastDateMs = c.getLong(c.getColumnIndexOrThrow("last_date"));
        t.notes = c.getString(c.getColumnIndexOrThrow("notes"));
        t.createdMs = c.getLong(c.getColumnIndexOrThrow("created_at"));
        return t;
    }

    public double usedKm(double bikeKm) {
        return Math.max(0, bikeKm - lastKm);
    }

    public double remainingKm(double bikeKm) {
        if (intervalKm <= 0) return -1;
        return intervalKm - usedKm(bikeKm);
    }

    public boolean isDue(double bikeKm) {
        return intervalKm > 0 && usedKm(bikeKm) >= intervalKm;
    }

    public int progress(double bikeKm) {
        if (intervalKm <= 0) return 0;
        return (int) Math.round(Math.min(1, usedKm(bikeKm) / intervalKm) * 100);
    }
}
