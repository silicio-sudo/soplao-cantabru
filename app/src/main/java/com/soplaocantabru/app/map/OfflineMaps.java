package com.soplaocantabru.app.map;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.soplaocantabru.app.App;
import com.soplaocantabru.app.route.RoutePlan;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Gestión de zonas de mapa descargadas para usar sin cobertura.
 * Las teselas se guardan en files/offline_tiles y las zonas en preferencias.
 */
public final class OfflineMaps {

    public static final int MAX_TILES = 6000;
    public static final int TILE_BYTES_ESTIMATE = 15000;

    private static final String PREF = "offline_regions";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static class Region {
        public String id = "";
        public String name = "";
        public double centerLat;
        public double centerLon;
        public double radiusKm;
        public double minLat;
        public double maxLat;
        public double minLon;
        public double maxLon;
        public int minZoom = 12;
        public int maxZoom = 15;
        public int tiles;
        public long bytes;
        public long createdMs;

        public String toJson() {
            try {
                JSONObject o = new JSONObject();
                o.put("id", id);
                o.put("name", name);
                o.put("clat", centerLat);
                o.put("clon", centerLon);
                o.put("radius", radiusKm);
                o.put("minLat", minLat);
                o.put("maxLat", maxLat);
                o.put("minLon", minLon);
                o.put("maxLon", maxLon);
                o.put("minZoom", minZoom);
                o.put("maxZoom", maxZoom);
                o.put("tiles", tiles);
                o.put("bytes", bytes);
                o.put("created", createdMs);
                return o.toString();
            } catch (Exception e) {
                return null;
            }
        }

        public static Region fromJson(JSONObject o) {
            Region r = new Region();
            r.id = o.optString("id", "");
            r.name = o.optString("name", "");
            r.centerLat = o.optDouble("clat", 0);
            r.centerLon = o.optDouble("clon", 0);
            r.radiusKm = o.optDouble("radius", 0);
            r.minLat = o.optDouble("minLat", 0);
            r.maxLat = o.optDouble("maxLat", 0);
            r.minLon = o.optDouble("minLon", 0);
            r.maxLon = o.optDouble("maxLon", 0);
            r.minZoom = o.optInt("minZoom", 12);
            r.maxZoom = o.optInt("maxZoom", 15);
            r.tiles = o.optInt("tiles", 0);
            r.bytes = o.optLong("bytes", 0);
            r.createdMs = o.optLong("created", 0);
            return r;
        }
    }

    public interface Callback {
        void onProgress(int done, int total, int failed);

        void onFinished(boolean ok, String message, Region region);
    }

    public static class Job {
        private volatile boolean cancelled;

        public void cancel() {
            cancelled = true;
        }

        public boolean isCancelled() {
            return cancelled;
        }
    }

    private OfflineMaps() {
    }

    public static Region planRadius(double lat, double lon, double radiusKm,
                                    int minZoom, int maxZoom) {
        Region r = new Region();
        r.id = String.valueOf(System.currentTimeMillis());
        r.centerLat = lat;
        r.centerLon = lon;
        r.radiusKm = radiusKm;
        r.minZoom = Math.max(3, Math.min(18, minZoom));
        r.maxZoom = Math.max(r.minZoom, Math.min(18, maxZoom));
        r.createdMs = System.currentTimeMillis();
        double latDelta = radiusKm / 111.32;
        double cos = Math.cos(Math.toRadians(Math.max(-80, Math.min(80, lat))));
        if (cos < 0.08) cos = 0.08;
        double lonDelta = radiusKm / (111.32 * cos);
        r.minLat = Math.max(-85, lat - latDelta);
        r.maxLat = Math.min(85, lat + latDelta);
        r.minLon = Math.max(-179.99, lon - lonDelta);
        r.maxLon = Math.min(179.99, lon + lonDelta);
        r.tiles = tileCount(r);
        return r;
    }

    public static Region planRoute(RoutePlan plan, int minZoom, int maxZoom, double corridorKm) {
        Region r = new Region();
        r.id = String.valueOf(System.currentTimeMillis());
        r.name = "Ruta";
        r.minZoom = Math.max(3, Math.min(18, minZoom));
        r.maxZoom = Math.max(r.minZoom, Math.min(18, maxZoom));
        r.createdMs = System.currentTimeMillis();
        r.radiusKm = corridorKm;
        double minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
        for (RoutePlan.Point p : plan.points) {
            minLat = Math.min(minLat, p.lat);
            maxLat = Math.max(maxLat, p.lat);
            minLon = Math.min(minLon, p.lon);
            maxLon = Math.max(maxLon, p.lon);
        }
        if (minLat > maxLat) {
            minLat = maxLat = 0;
            minLon = maxLon = 0;
        }
        double latDelta = corridorKm / 111.32;
        double midLat = (minLat + maxLat) / 2;
        double cos = Math.cos(Math.toRadians(Math.max(-80, Math.min(80, midLat))));
        if (cos < 0.08) cos = 0.08;
        double lonDelta = corridorKm / (111.32 * cos);
        r.minLat = Math.max(-85, minLat - latDelta);
        r.maxLat = Math.min(85, maxLat + latDelta);
        r.minLon = Math.max(-179.99, minLon - lonDelta);
        r.maxLon = Math.min(179.99, maxLon + lonDelta);
        r.centerLat = (r.minLat + r.maxLat) / 2;
        r.centerLon = (r.minLon + r.maxLon) / 2;
        r.tiles = tileCount(r);
        return r;
    }

    public static int tileCount(Region r) {
        long total = 0;
        for (int z = r.minZoom; z <= r.maxZoom; z++) {
            int n = 1 << z;
            int x0 = clamp(xTile(r.minLon, z), 0, n - 1);
            int x1 = clamp(xTile(r.maxLon, z), 0, n - 1);
            int y0 = clamp(yTile(r.maxLat, z), 0, n - 1);
            int y1 = clamp(yTile(r.minLat, z), 0, n - 1);
            if (x1 < x0) {
                int t = x0;
                x0 = x1;
                x1 = t;
            }
            if (y1 < y0) {
                int t = y0;
                y0 = y1;
                y1 = t;
            }
            long count = (long) (x1 - x0 + 1) * (y1 - y0 + 1);
            total += count;
            if (total > 2000000) return 2000000;
        }
        return (int) total;
    }

    public static long estimateBytes(int tiles) {
        return (long) tiles * TILE_BYTES_ESTIMATE;
    }

    public static Job download(Context context, Region region, Callback callback) {
        final Context app = context.getApplicationContext();
        final Job job = new Job();
        new Thread(() -> {
            int total = tileCount(region);
            if (total <= 0) {
                MAIN.post(() -> callback.onFinished(false,
                        "No hay teselas que descargar en esta zona.", region));
                return;
            }
            if (total > MAX_TILES) {
                MAIN.post(() -> callback.onFinished(false,
                        "La zona es demasiado grande (" + total + " teselas). Reduce el radio o el detalle.",
                        region));
                return;
            }
            final List<int[]> tiles = new ArrayList<>();
            forEachTile(region, (z, x, y) -> tiles.add(new int[]{z, x, y}));

            AtomicInteger done = new AtomicInteger();
            AtomicInteger failed = new AtomicInteger();
            ExecutorService pool = Executors.newFixedThreadPool(2);
            for (int[] tile : tiles) {
                pool.execute(() -> {
                    if (job.isCancelled()) {
                        return;
                    }
                    try {
                        // Pausa entre teselas para no saturar el servidor de mapas.
                        Thread.sleep(120);
                    } catch (InterruptedException ignored) {
                    }
                    boolean ok = TileCache.downloadOffline(app, tile[0], tile[1], tile[2]);
                    if (!ok) {
                        failed.incrementAndGet();
                    }
                    int d = done.incrementAndGet();
                    if (d % 4 == 0 || d == tiles.size()) {
                        final int fd = d;
                        final int ff = failed.get();
                        MAIN.post(() -> callback.onProgress(fd, tiles.size(), ff));
                    }
                });
            }
            pool.shutdown();
            try {
                pool.awaitTermination(30, TimeUnit.MINUTES);
            } catch (InterruptedException ignored) {
            }

            if (job.isCancelled()) {
                // No dejamos teselas sueltas de una descarga cancelada.
                List<Region> existing = regions(app);
                forEachTile(region, (z, x, y) -> {
                    boolean covered = false;
                    for (Region other : existing) {
                        if (contains(other, z, x, y)) {
                            covered = true;
                            break;
                        }
                    }
                    if (!covered) TileCache.deleteOfflineTile(app, z, x, y);
                });
                MAIN.post(() -> callback.onFinished(false, "Descarga cancelada.", region));
                return;
            }
            region.tiles = done.get() - failed.get();
            if (region.tiles < 0) region.tiles = 0;
            long realBytes = 0;
            for (int[] tile : tiles) {
                java.io.File f = TileCache.offlineFile(app, tile[0], tile[1], tile[2]);
                if (f.exists()) realBytes += f.length();
            }
            region.bytes = realBytes > 0 ? realBytes : estimateBytes(region.tiles);
            if (region.tiles <= 0) {
                MAIN.post(() -> callback.onFinished(false,
                        "No se pudo descargar ninguna tesela. Comprueba tu conexión.", region));
                return;
            }
            List<Region> regions = regions(app);
            regions.add(region);
            saveRegions(app, regions);
            final int f = failed.get();
            MAIN.post(() -> callback.onFinished(true,
                    f == 0 ? "Zona descargada." : "Zona descargada con " + f + " teselas que fallaron.",
                    region));
        }, "Soplao Cántabru-offline-download").start();
        return job;
    }

    public static List<Region> regions(Context context) {
        List<Region> list = new ArrayList<>();
        String raw = App.get(context).prefs().getString(PREF, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                Region r = Region.fromJson(arr.getJSONObject(i));
                if (r.id != null && !r.id.isEmpty()) list.add(r);
            }
        } catch (Exception ignored) {
        }
        Collections.sort(list, new Comparator<Region>() {
            @Override
            public int compare(Region a, Region b) {
                return Long.compare(b.createdMs, a.createdMs);
            }
        });
        return list;
    }

    private static void saveRegions(Context context, List<Region> regions) {
        JSONArray arr = new JSONArray();
        for (Region r : regions) {
            try {
                arr.put(new JSONObject(r.toJson()));
            } catch (Exception ignored) {
            }
        }
        App.get(context).prefs().edit().putString(PREF, arr.toString()).apply();
    }

    public static void deleteRegion(Context context, Region target) {
        List<Region> all = regions(context);
        List<Region> remaining = new ArrayList<>();
        for (Region r : all) {
            if (!r.id.equals(target.id)) remaining.add(r);
        }
        forEachTile(target, (z, x, y) -> {
            boolean covered = false;
            for (Region other : remaining) {
                if (contains(other, z, x, y)) {
                    covered = true;
                    break;
                }
            }
            if (!covered) TileCache.deleteOfflineTile(context, z, x, y);
        });
        saveRegions(context, remaining);
    }

    public static void clearAll(Context context) {
        TileCache.clearOffline(context);
        saveRegions(context, new ArrayList<>());
    }

    private static boolean contains(Region r, int z, int x, int y) {
        if (z < r.minZoom || z > r.maxZoom) return false;
        int n = 1 << z;
        int x0 = clamp(xTile(r.minLon, z), 0, n - 1);
        int x1 = clamp(xTile(r.maxLon, z), 0, n - 1);
        int y0 = clamp(yTile(r.maxLat, z), 0, n - 1);
        int y1 = clamp(yTile(r.minLat, z), 0, n - 1);
        if (x1 < x0) {
            int t = x0;
            x0 = x1;
            x1 = t;
        }
        if (y1 < y0) {
            int t = y0;
            y0 = y1;
            y1 = t;
        }
        return x >= x0 && x <= x1 && y >= y0 && y <= y1;
    }

    private interface TileVisitor {
        void visit(int z, int x, int y);
    }

    private static void forEachTile(Region r, TileVisitor visitor) {
        for (int z = r.minZoom; z <= r.maxZoom; z++) {
            int n = 1 << z;
            int x0 = clamp(xTile(r.minLon, z), 0, n - 1);
            int x1 = clamp(xTile(r.maxLon, z), 0, n - 1);
            int y0 = clamp(yTile(r.maxLat, z), 0, n - 1);
            int y1 = clamp(yTile(r.minLat, z), 0, n - 1);
            if (x1 < x0) {
                int t = x0;
                x0 = x1;
                x1 = t;
            }
            if (y1 < y0) {
                int t = y0;
                y0 = y1;
                y1 = t;
            }
            for (int x = x0; x <= x1; x++) {
                for (int y = y0; y <= y1; y++) {
                    visitor.visit(z, x, y);
                }
            }
        }
    }

    private static int xTile(double lon, int z) {
        int n = 1 << z;
        return (int) Math.floor((lon + 180.0) / 360.0 * n);
    }

    private static int yTile(double lat, int z) {
        int n = 1 << z;
        double s = Math.sin(Math.toRadians(Math.max(-85.05112878, Math.min(85.05112878, lat))));
        double y = 0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI);
        return (int) Math.floor(y * n);
    }

    private static int clamp(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.getDefault(), "%.0f KB", bytes / 1024.0);
        return String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
