package com.soplaocantabru.app.data;

public class Split {

    public int index;
    public double distanceM;
    public long seconds;
    public double elevGain;
    public boolean partial;

    public Split(int index, double distanceM, long seconds, double elevGain, boolean partial) {
        this.index = index;
        this.distanceM = distanceM;
        this.seconds = seconds;
        this.elevGain = elevGain;
        this.partial = partial;
    }
}
