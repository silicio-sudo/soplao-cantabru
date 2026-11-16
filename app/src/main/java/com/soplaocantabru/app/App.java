package com.soplaocantabru.app;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import com.soplaocantabru.app.data.Db;
import com.soplaocantabru.app.io.CloudBackup;

public class App extends Application {

    public static final String PREF_CLOUD_DIRTY = "cloud_full_dirty";

    private static App instance;
    private Db db;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        db = new Db(this);
        // Corrige una sola vez las actividades antiguas con picos de GPS.
        new Thread(() -> {
            try {
                db.recalculateLegacyStats();
            } catch (Exception ignored) {
            }
        }, "Soplao Cántabru-stats").start();
        // Reintenta copias pendientes (por ejemplo si la nube estaba sin conexión).
        CloudBackup.syncPendingAsync(this);
    }

    public static App get(Context c) {
        if (instance == null) {
            return (App) c.getApplicationContext();
        }
        return instance;
    }

    public Db db() {
        return db;
    }

    public SharedPreferences prefs() {
        return getSharedPreferences("Soplao Cántabru", MODE_PRIVATE);
    }

    public float weightKg() {
        return prefs().getFloat("weight", 75f);
    }

    public void setWeightKg(float kg) {
        prefs().edit().putFloat("weight", kg).apply();
    }

    public boolean autoPause() {
        return prefs().getBoolean("autopause", true);
    }

    public void setAutoPause(boolean v) {
        prefs().edit().putBoolean("autopause", v).apply();
    }

    public boolean onlineMaps() {
        return prefs().getBoolean("online_maps", true);
    }

    public void setOnlineMaps(boolean v) {
        prefs().edit().putBoolean("online_maps", v).apply();
    }

    public boolean voiceEnabled() {
        return prefs().getBoolean("voice_enabled", true);
    }

    public void setVoiceEnabled(boolean v) {
        prefs().edit().putBoolean("voice_enabled", v).apply();
    }

    /** Cada cuántos km se da el aviso de ritmo. 0 = automático por modalidad. */
    public int voiceKmStep() {
        return prefs().getInt("voice_km_step", 0);
    }

    public void setVoiceKmStep(int km) {
        prefs().edit().putInt("voice_km_step", Math.max(0, km)).apply();
    }

    public String lastSport() {
        return prefs().getString("sport", Sport.RUN);
    }

    public void setLastSport(String sport) {
        prefs().edit().putString("sport", sport).apply();
    }

    public int wheelCircumferenceMm() {
        return prefs().getInt("wheel_mm", 2096);
    }

    public void setWheelCircumferenceMm(int mm) {
        prefs().edit().putInt("wheel_mm", mm).apply();
    }

    public long selectedBikeId() {
        return prefs().getLong("bike_id", 0);
    }

    public void setSelectedBikeId(long id) {
        prefs().edit().putLong("bike_id", id).apply();
    }

    /** Hay cambios que aún no están en la copia completa de la nube. */
    public boolean cloudDirty() {
        return prefs().getBoolean(PREF_CLOUD_DIRTY, false);
    }

    public void setCloudDirty(boolean dirty) {
        prefs().edit().putBoolean(PREF_CLOUD_DIRTY, dirty).apply();
    }
}
