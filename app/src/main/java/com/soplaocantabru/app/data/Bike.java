package com.soplaocantabru.app.data;

import android.database.Cursor;

public class Bike {

    public long id;
    public String name = "";
    public String type = "";
    public String brand = "";
    public String model = "";
    public String notes = "";
    public boolean active = true;
    public long createdMs;

    public static Bike from(Cursor c) {
        Bike b = new Bike();
        b.id = c.getLong(c.getColumnIndexOrThrow("id"));
        b.name = c.getString(c.getColumnIndexOrThrow("name"));
        b.type = c.getString(c.getColumnIndexOrThrow("type"));
        b.brand = c.getString(c.getColumnIndexOrThrow("brand"));
        b.model = c.getString(c.getColumnIndexOrThrow("model"));
        b.notes = c.getString(c.getColumnIndexOrThrow("notes"));
        b.active = c.getInt(c.getColumnIndexOrThrow("active")) != 0;
        b.createdMs = c.getLong(c.getColumnIndexOrThrow("created_at"));
        return b;
    }

    /** "Carretera · Orbea Orca" o simplemente el tipo si no hay marca. */
    public String subtitle() {
        StringBuilder sb = new StringBuilder();
        if (type != null && !type.isEmpty()) sb.append(type);
        String brandModel = ((brand == null ? "" : brand) + " "
                + (model == null ? "" : model)).trim();
        if (!brandModel.isEmpty()) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(brandModel);
        }
        return sb.length() == 0 ? "Bici" : sb.toString();
    }
}
