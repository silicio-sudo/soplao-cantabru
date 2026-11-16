package com.soplaocantabru.app.data;

import android.database.Cursor;

import com.soplaocantabru.app.util.Format;

public class Ride {

    public long id;
    public String sport;
    public String name;
    public long startMs;
    public long endMs;
    public long durationS;
    public long elapsedS;
    public double distanceM;
    public double elevGain;
    public double elevLoss;
    public double avgSpeed;
    public double maxSpeed;
    public int calories;
    public int avgHr;
    public int maxHr;
    public int avgCadence;
    public int maxCadence;
    public int avgPower;
    public int maxPower;
    public long bikeId;

    public static Ride from(Cursor c) {
        Ride r = new Ride();
        r.id = c.getLong(c.getColumnIndexOrThrow("id"));
        r.sport = c.getString(c.getColumnIndexOrThrow("sport"));
        r.name = c.getString(c.getColumnIndexOrThrow("name"));
        r.startMs = c.getLong(c.getColumnIndexOrThrow("start_time"));
        r.endMs = c.getLong(c.getColumnIndexOrThrow("end_time"));
        r.durationS = c.getLong(c.getColumnIndexOrThrow("moving_s"));
        r.elapsedS = c.getLong(c.getColumnIndexOrThrow("elapsed_s"));
        r.distanceM = c.getDouble(c.getColumnIndexOrThrow("distance_m"));
        r.elevGain = c.getDouble(c.getColumnIndexOrThrow("elev_gain_m"));
        r.elevLoss = c.getDouble(c.getColumnIndexOrThrow("elev_loss_m"));
        r.avgSpeed = c.getDouble(c.getColumnIndexOrThrow("avg_speed"));
        r.maxSpeed = c.getDouble(c.getColumnIndexOrThrow("max_speed"));
        r.calories = c.getInt(c.getColumnIndexOrThrow("calories"));
        r.avgHr = c.getInt(c.getColumnIndexOrThrow("avg_hr"));
        r.maxHr = c.getInt(c.getColumnIndexOrThrow("max_hr"));
        r.avgCadence = c.getInt(c.getColumnIndexOrThrow("avg_cadence"));
        r.maxCadence = c.getInt(c.getColumnIndexOrThrow("max_cadence"));
        r.avgPower = c.getInt(c.getColumnIndexOrThrow("avg_power"));
        r.maxPower = c.getInt(c.getColumnIndexOrThrow("max_power"));
        int bikeIndex = c.getColumnIndex("bike_id");
        r.bikeId = bikeIndex >= 0 ? c.getLong(bikeIndex) : 0;
        return r;
    }

    public boolean hasSensorData() {
        return maxHr > 0 || maxCadence > 0 || maxPower > 0;
    }

    public String paceOrSpeed() {
        if ("bike".equals(sport)) return Format.speed(avgSpeed) + " km/h";
        return Format.pace(avgSpeed) + " /km";
    }

    public boolean isBike() {
        return "bike".equals(sport);
    }
}
