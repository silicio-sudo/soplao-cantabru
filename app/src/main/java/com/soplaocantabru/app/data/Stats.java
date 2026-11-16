package com.soplaocantabru.app.data;

public class Stats {

    public int count;
    public double distanceM;
    public long seconds;
    public double elevGain;

    public void add(Ride r) {
        count++;
        distanceM += r.distanceM;
        seconds += r.durationS;
        elevGain += r.elevGain;
    }
}
