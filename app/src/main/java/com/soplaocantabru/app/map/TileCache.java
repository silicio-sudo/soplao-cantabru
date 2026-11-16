package com.soplaocantabru.app.map;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Caché de teselas de OpenStreetMap en memoria y disco.
 *
 * Hay dos carpetas:
 *  - cache/tiles: teselas que se van viendo al navegar (se pueden borrar).
 *  - files/offline_tiles: teselas descargadas expresamente para usar sin
 *    cobertura. Se consultan primero y no se borran al limpiar la caché.
 *
 * Se respeta el uso razonable del servicio: User-Agent propio, caché local y
 * descargas limitadas desde la pantalla de mapas offline.
 */
public final class TileCache {

    public static final String USER_AGENT = "Soplao Cántabru/1.8 (Android; com.soplaocantabru.app)";

    private static final int MAX_MEMORY_KB = 24 * 1024;

    private static final LruCache<String, Bitmap> MEMORY = new LruCache<String, Bitmap>(MAX_MEMORY_KB) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount() / 1024;
        }
    };

    private static final Set<String> PENDING = Collections.synchronizedSet(new HashSet<String>());
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);

    private TileCache() {
    }

    public static Bitmap get(Context context, int z, int x, int y, boolean allowNetwork) {
        String key = z + "/" + x + "/" + y;
        Bitmap cached = MEMORY.get(key);
        if (cached != null) return cached;

        File file = offlineFile(context, z, x, y);
        if (file.exists()) {
            Bitmap b = decode(file);
            if (b != null) {
                MEMORY.put(key, b);
                return b;
            }
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }

        file = cacheFile(context, z, x, y);
        if (file.exists()) {
            Bitmap b = decode(file);
            if (b != null) {
                MEMORY.put(key, b);
                return b;
            }
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }

        if (allowNetwork && hasNetwork(context) && !PENDING.contains(key)) {
            PENDING.add(key);
            final Context app = context.getApplicationContext();
            final int fz = z, fx = x, fy = y;
            POOL.execute(() -> download(app, fz, fx, fy, key, cacheFile(app, fz, fx, fy), false));
        }
        return null;
    }

    /**
     * Descarga una tesela para la zona offline. Devuelve true si ya estaba o
     * si se ha guardado correctamente. Es bloqueante: se llama desde los hilos
     * de descarga, nunca desde la interfaz.
     */
    public static boolean downloadOffline(Context context, int z, int x, int y) {
        File target = offlineFile(context, z, x, y);
        if (target.exists() && target.length() > 0) return true;
        String key = z + "/" + x + "/" + y;
        return download(context.getApplicationContext(), z, x, y, key, target, true);
    }

    private static boolean download(Context context, int z, int x, int y, String key,
                                    File target, boolean force) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL("https://tile.openstreetmap.org/" + z + "/" + x + "/" + y + ".png");
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setInstanceFollowRedirects(true);
            int code = conn.getResponseCode();
            if (code == 429) {
                // Demasiadas peticiones: esperamos y reintentamos una vez.
                try {
                    Thread.sleep(2500);
                } catch (InterruptedException ignored) {
                }
                conn.disconnect();
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(15000);
                conn.setRequestProperty("User-Agent", USER_AGENT);
                conn.setInstanceFollowRedirects(true);
                code = conn.getResponseCode();
            }
            if (code != 200) return false;

            InputStream in = conn.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream(16384);
            byte[] buffer = new byte[8192];
            int read;
            int total = 0;
            while ((read = in.read(buffer)) != -1) {
                total += read;
                if (total > 400 * 1024) break;
                out.write(buffer, 0, read);
            }
            in.close();
            byte[] bytes = out.toByteArray();
            if (bytes.length == 0) return false;
            Bitmap b = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (b == null) return false;

            MEMORY.put(key, b);
            File dir = target.getParentFile();
            if (dir != null && !dir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
            }
            File tmp = new File(target.getAbsolutePath() + ".tmp");
            FileOutputStream fos = new FileOutputStream(tmp);
            fos.write(bytes);
            fos.flush();
            fos.close();
            if (target.exists()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(target);
            return target.exists() && target.length() > 0;
        } catch (Exception ignored) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
            PENDING.remove(key);
        }
    }

    /** Número de teselas que se están descargando ahora mismo. */
    public static int pending() {
        return PENDING.size();
    }

    private static Bitmap decode(File file) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), o);
        } catch (Exception e) {
            return null;
        }
    }

    public static File offlineFile(Context context, int z, int x, int y) {
        return new File(new File(new File(context.getFilesDir(), "offline_tiles"), String.valueOf(z)),
                x + "_" + y + ".png");
    }

    private static File cacheFile(Context context, int z, int x, int y) {
        return new File(new File(new File(context.getCacheDir(), "tiles"), String.valueOf(z)),
                x + "_" + y + ".png");
    }

    public static boolean hasOffline(Context context, int z, int x, int y) {
        File f = offlineFile(context, z, x, y);
        return f.exists() && f.length() > 0;
    }

    /** Sin red no tiene sentido intentar descargar teselas. */
    public static boolean hasNetwork(Context context) {
        try {
            android.net.ConnectivityManager cm =
                    (android.net.ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            android.net.Network network = cm.getActiveNetwork();
            if (network == null) return false;
            android.net.NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            return caps != null
                    && caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return true;
        }
    }

    public static File offlineRoot(Context context) {
        return new File(context.getFilesDir(), "offline_tiles");
    }

    public static long offlineBytes(Context context) {
        return dirSize(offlineRoot(context));
    }

    public static int offlineTileCount(Context context) {
        return countFiles(offlineRoot(context));
    }

    public static void clearOffline(Context context) {
        deleteRecursive(offlineRoot(context));
        MEMORY.evictAll();
    }

    public static void deleteOfflineTile(Context context, int z, int x, int y) {
        File f = offlineFile(context, z, x, y);
        //noinspection ResultOfMethodCallIgnored
        if (f.exists()) f.delete();
        MEMORY.remove(z + "/" + x + "/" + y);
    }

    private static long dirSize(File dir) {
        if (dir == null || !dir.exists()) return 0;
        File[] files = dir.listFiles();
        if (files == null) return 0;
        long total = 0;
        for (File f : files) {
            if (f.isDirectory()) total += dirSize(f);
            else total += f.length();
        }
        return total;
    }

    private static int countFiles(File dir) {
        if (dir == null || !dir.exists()) return 0;
        File[] files = dir.listFiles();
        if (files == null) return 0;
        int total = 0;
        for (File f : files) {
            if (f.isDirectory()) total += countFiles(f);
            else if (f.getName().endsWith(".png")) total++;
        }
        return total;
    }

    private static void deleteRecursive(File file) {
        if (file == null || !file.exists()) return;
        File[] files = file.listFiles();
        if (files != null) {
            for (File f : files) deleteRecursive(f);
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
