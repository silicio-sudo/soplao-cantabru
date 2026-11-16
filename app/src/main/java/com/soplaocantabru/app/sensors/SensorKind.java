package com.soplaocantabru.app.sensors;

import java.util.UUID;

public enum SensorKind {

    HEART_RATE("hr", "Pulsómetro",
            "0000180d-0000-1000-8000-00805f9b34fb",
            "00002a37-0000-1000-8000-00805f9b34fb"),

    CADENCE("csc", "Cadencia y velocidad",
            "00001816-0000-1000-8000-00805f9b34fb",
            "00002a5b-0000-1000-8000-00805f9b34fb"),

    POWER("power", "Potenciómetro",
            "00001818-0000-1000-8000-00805f9b34fb",
            "00002a63-0000-1000-8000-00805f9b34fb");

    public static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    public final String key;
    public final String label;
    public final UUID service;
    public final UUID characteristic;

    SensorKind(String key, String label, String service, String characteristic) {
        this.key = key;
        this.label = label;
        this.service = UUID.fromString(service);
        this.characteristic = UUID.fromString(characteristic);
    }
}
