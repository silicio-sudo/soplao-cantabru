package com.soplaocantabru.app.data;

import android.database.Cursor;

import java.io.File;

/** Foto asociada a una actividad: se guarda una copia dentro de la app. */
public class Photo {

    public long id;
    public long rideId;
    /** Nombre del archivo dentro de files/photos. */
    public String file;
    public double lat;
    public double lon;
    public long takenMs;
    public String caption = "";
    public long createdAt;

    public static Photo from(Cursor c) {
        Photo p = new Photo();
        p.id = c.getLong(c.getColumnIndexOrThrow("id"));
        p.rideId = c.getLong(c.getColumnIndexOrThrow("activity_id"));
        p.file = c.getString(c.getColumnIndexOrThrow("file"));
        p.lat = c.getDouble(c.getColumnIndexOrThrow("lat"));
        p.lon = c.getDouble(c.getColumnIndexOrThrow("lon"));
        p.takenMs = c.getLong(c.getColumnIndexOrThrow("taken_ms"));
        int cap = c.getColumnIndex("caption");
        p.caption = cap >= 0 && !c.isNull(cap) ? c.getString(cap) : "";
        p.createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"));
        return p;
    }

    public File resolve(File photosDir) {
        return new File(photosDir, file);
    }
}
