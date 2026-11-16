package com.soplaocantabru.app.data;

public class TrackPoint {

    public double lat;
    public double lon;
    public double ele;
    public long timeMs;
    public double speed;
    public double accuracy;
    public long movingMs;
    public int hr;
    public int cadence;
    public int power;
    public double sensorSpeed;

    public TrackPoint() {
    }

    public TrackPoint(double lat, double lon, double ele, long timeMs) {
        this.lat = lat;
        this.lon = lon;
        this.ele = ele;
        this.timeMs = timeMs;
    }

    public TrackPoint copy() {
        TrackPoint p = new TrackPoint(lat, lon, ele, timeMs);
        p.speed = speed;
        p.accuracy = accuracy;
        p.movingMs = movingMs;
        p.hr = hr;
        p.cadence = cadence;
        p.power = power;
        p.sensorSpeed = sensorSpeed;
        return p;
    }
}
