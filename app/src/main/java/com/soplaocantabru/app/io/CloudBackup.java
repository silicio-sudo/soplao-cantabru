package com.soplaocantabru.app.io;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;

import com.soplaocantabru.app.App;
import com.soplaocantabru.app.Sport;
import com.soplaocantabru.app.data.Db;
import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.TrackPoint;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Copia automática de las rutas en GPX a una carpeta elegida por el usuario
 * mediante el selector de archivos del sistema (Google Drive, OneDrive, Dropbox…).
 * No se piden cuentas ni permisos de red a Soplao Cántabru: es la app de la nube
 * instalada en el móvil la que sincroniza los archivos.
 */
public final class CloudBackup {

    private static final String PREF_URI = "cloud_tree_uri";
    private static final String PREF_NAME = "cloud_tree_name";
    private static final String PREF_ENABLED = "cloud_enabled";
    private static final String PREF_LAST_MS = "cloud_last_ms";
    private static final String PREF_LAST_ERROR = "cloud_last_error";
    private static final String PREF_FULL_MS = "cloud_full_ms";

    private static final String MIME_GPX = "application/gpx+xml";
    private static final String MIME_BACKUP = "application/gzip";
    private static final int MAX_SYNC = 1000000;
    /** La copia completa no se regenera más de una vez cada 10 minutos. */
    private static final long FULL_MIN_INTERVAL_MS = 10 * 60 * 1000L;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Soplao Cántabru-cloud");
        t.setDaemon(true);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private CloudBackup() {
    }

    public interface Callback {
        void onFinished(Result result);
    }

    public static final class Result {
        public final int total;
        public final int copied;
        public final int failed;
        public final boolean fullWritten;
        public final String error;
        public final boolean skipped;

        Result(int total, int copied, int failed, boolean fullWritten, String error,
               boolean skipped) {
            this.total = total;
            this.copied = copied;
            this.failed = failed;
            this.fullWritten = fullWritten;
            this.error = error;
            this.skipped = skipped;
        }
    }

    // ---------------- Ajustes guardados ----------------

    public static boolean hasFolder(Context context) {
        String uri = prefs(context).getString(PREF_URI, null);
        return uri != null && !uri.isEmpty();
    }

    public static String folderUri(Context context) {
        return prefs(context).getString(PREF_URI, "");
    }

    public static String folderLabel(Context context) {
        return prefs(context).getString(PREF_NAME, "");
    }

    /** Activa o desactiva la copia automática (solo si ya hay carpeta). */
    public static boolean enabled(Context context) {
        return hasFolder(context) && prefs(context).getBoolean(PREF_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(PREF_ENABLED, enabled).apply();
    }

    public static long lastSyncMs(Context context) {
        return prefs(context).getLong(PREF_LAST_MS, 0);
    }

    public static long lastFullMs(Context context) {
        return prefs(context).getLong(PREF_FULL_MS, 0);
    }

    public static String lastError(Context context) {
        return prefs(context).getString(PREF_LAST_ERROR, "");
    }

    public static int pendingCount(Context context) {
        try {
            return App.get(context).db().pendingCloudCount();
        } catch (Exception e) {
            return 0;
        }
    }

    /** Guarda la carpeta elegida y pide permiso permanente sobre ella. */
    public static void setFolder(Context context, Uri tree, int grantFlags) {
        ContentResolver cr = context.getContentResolver();
        String previous = folderUri(context);
        if (!previous.isEmpty() && !previous.equals(tree.toString())) {
            try {
                cr.releasePersistableUriPermission(Uri.parse(previous),
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {
            }
        }
        int flags = grantFlags & (android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                | android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        if (flags == 0) {
            flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        }
        try {
            cr.takePersistableUriPermission(tree, flags);
        } catch (SecurityException ignored) {
            // Algunos proveedores no permiten permiso permanente; se intentará igualmente.
        }
        prefs(context).edit()
                .putString(PREF_URI, tree.toString())
                .putString(PREF_NAME, label(context, tree))
                .putBoolean(PREF_ENABLED, true)
                .putString(PREF_LAST_ERROR, "")
                .apply();
    }

    public static void clearFolder(Context context) {
        String uri = folderUri(context);
        if (!uri.isEmpty()) {
            try {
                context.getContentResolver().releasePersistableUriPermission(Uri.parse(uri),
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {
            }
        }
        prefs(context).edit()
                .remove(PREF_URI)
                .remove(PREF_NAME)
                .remove(PREF_LAST_ERROR)
                .putBoolean(PREF_ENABLED, false)
                .apply();
    }

    /** Nombre legible: "Drive · Soplao Cántabru". */
    public static String label(Context context, Uri tree) {
        String name = null;
        try (Cursor c = context.getContentResolver().query(tree,
                new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},
                null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (Exception ignored) {
        }
        if (name == null || name.trim().isEmpty()) {
            String segment = tree.getLastPathSegment();
            if (segment != null) {
                // En almacenamiento local el id es "0123-4567:Download/Soplao Cántabru".
                int colon = segment.indexOf(':');
                name = colon >= 0 && colon + 1 < segment.length()
                        ? segment.substring(colon + 1) : segment;
            }
        }
        if (name == null) name = "Carpeta";
        String provider = null;
        try {
            PackageManager pm = context.getPackageManager();
            ProviderInfo info = pm.resolveContentProvider(tree.getAuthority(), 0);
            if (info != null) provider = String.valueOf(info.loadLabel(pm));
        } catch (Exception ignored) {
        }
        return provider == null || provider.isEmpty() ? name : provider + " · " + name;
    }

    // ---------------- Sincronización ----------------

    /** Copia las rutas pendientes sin avisar al usuario. */
    public static void syncPendingAsync(Context context) {
        syncAsync(context, false, false, null);
    }

    /** Copia todas las rutas (o solo las pendientes) y avisa en el hilo principal. */
    public static void syncAsync(Context context, boolean all, Callback callback) {
        syncAsync(context, all, false, callback);
    }

    public static void syncAsync(Context context, boolean all, boolean forceFull,
                                 Callback callback) {
        final Context app = context.getApplicationContext();
        if (!enabled(app)) {
            if (callback != null) {
                MAIN.post(() -> callback.onFinished(
                        new Result(0, 0, 0, false, null, true)));
            }
            return;
        }
        EXECUTOR.execute(() -> {
            Result result;
            try {
                result = runSync(app, all, forceFull);
            } catch (Exception e) {
                result = new Result(0, 0, 1, false, friendly(e), false);
            }
            if (callback != null) {
                final Result r = result;
                MAIN.post(() -> callback.onFinished(r));
            }
        });
    }

    private static Result runSync(Context context, boolean all, boolean forceFull) {
        synchronized (BackupManager.LOCK) {
            App app = App.get(context);
            Db db = app.db();
            List<Ride> rides = all
                    ? db.rides(MAX_SYNC, null)
                    : db.ridesPendingCloud(1000);

            Uri tree = Uri.parse(folderUri(app));
            int copied = 0;
            int failed = 0;
            String firstError = null;

            for (Ride ride : rides) {
                try {
                    List<TrackPoint> points = db.points(ride.id);
                    writeRide(app.getContentResolver(), tree, ride, points);
                    db.setRideCloud(ride.id, System.currentTimeMillis());
                    copied++;
                } catch (Exception e) {
                    failed++;
                    if (firstError == null) firstError = friendly(e);
                    if (e instanceof SecurityException) break;
                }
            }

            boolean fullWritten = false;
            long now = System.currentTimeMillis();
            long lastFull = prefs(app).getLong(PREF_FULL_MS, 0);
            boolean fullDue = forceFull || lastFull == 0
                    || (app.cloudDirty() && now - lastFull >= FULL_MIN_INTERVAL_MS);
            if (fullDue) {
                // Se marca limpio antes de escribir: si algo cambia mientras se
                // genera la copia, volverá a quedar pendiente para la próxima.
                app.setCloudDirty(false);
                try {
                    writeFullBackup(app, tree);
                    fullWritten = true;
                } catch (Exception e) {
                    app.setCloudDirty(true);
                    if (firstError == null) firstError = friendly(e);
                }
            }

            SharedPreferences.Editor ed = prefs(app).edit();
            if (copied > 0 || fullWritten) ed.putLong(PREF_LAST_MS, System.currentTimeMillis());
            if (fullWritten) {
                ed.putLong(PREF_FULL_MS, System.currentTimeMillis());
            }
            ed.putString(PREF_LAST_ERROR, firstError == null ? "" : firstError);
            ed.apply();

            // Si la copia completa está pendiente pero aún no toca por el límite
            // de 10 minutos, se reintenta sola un poco después.
            if (!fullDue && !forceFull && app.cloudDirty() && lastFull > 0) {
                long delay = Math.max(1000L, FULL_MIN_INTERVAL_MS - (now - lastFull)) + 500L;
                MAIN.postDelayed(() -> syncPendingAsync(context), delay);
            }

            return new Result(rides.size(), copied, failed, fullWritten, firstError, false);
        }
    }

    private static void writeFullBackup(Context context, Uri tree) throws Exception {
        ContentResolver cr = context.getContentResolver();
        Uri document = findDocument(cr, tree, BackupManager.FILE_NAME);
        OutputStream out;
        if (document == null) {
            document = DocumentsContract.createDocument(cr, parentDocumentUri(tree), MIME_BACKUP,
                    BackupManager.FILE_NAME);
            if (document == null) {
                throw new IOException("La carpeta no permite crear la copia completa");
            }
            out = cr.openOutputStream(document, "w");
        } else {
            out = null;
            try {
                out = cr.openOutputStream(document, "wt");
            } catch (Exception ignored) {
                out = null;
            }
            if (out == null) out = cr.openOutputStream(document, "w");
        }
        if (out == null) throw new IOException("No se pudo abrir la copia completa");
        try {
            BackupManager.write(context, out);
        } finally {
            try {
                out.close();
            } catch (Exception ignored) {
            }
        }
    }

    private static void writeRide(ContentResolver cr, Uri tree, Ride ride,
                                  List<TrackPoint> points) throws Exception {
        String name = fileName(ride);
        byte[] data = GpxExporter.build(ride, points).getBytes(StandardCharsets.UTF_8);

        Uri document = findDocument(cr, tree, name);
        if (document == null) {
            document = DocumentsContract.createDocument(cr, parentDocumentUri(tree), MIME_GPX, name);
            if (document == null) {
                throw new IOException("La carpeta no permite crear archivos");
            }
            writeDocument(cr, document, data, false);
        } else {
            // Si la ruta cambió de nombre, se reescribe el mismo archivo.
            writeDocument(cr, document, data, true);
        }
    }

    private static void writeDocument(ContentResolver cr, Uri document, byte[] data,
                                      boolean overwrite) throws IOException {
        OutputStream out = null;
        if (overwrite) {
            try {
                out = cr.openOutputStream(document, "wt");
            } catch (Exception ignored) {
                out = null;
            }
        }
        if (out == null) {
            out = cr.openOutputStream(document, "w");
        }
        if (out == null) throw new IOException("No se pudo abrir el archivo de la nube");
        try {
            out.write(data);
            out.flush();
        } finally {
            try {
                out.close();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * URI de la propia carpeta (documento), necesaria para crear archivos dentro.
     * Pasar la URI "tree" directamente provoca "Invalid URI" en Android.
     */
    private static Uri parentDocumentUri(Uri tree) {
        try {
            return DocumentsContract.buildDocumentUriUsingTree(
                    tree, DocumentsContract.getTreeDocumentId(tree));
        } catch (Exception e) {
            return tree;
        }
    }

    private static Uri findDocument(ContentResolver cr, Uri tree, String name) {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(
                tree, DocumentsContract.getTreeDocumentId(tree));
        try (Cursor c = cr.query(children, new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (c == null) return null;
            while (c.moveToNext()) {
                String display = c.getString(1);
                if (name.equals(display)) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0));
                }
            }
        } catch (Exception ignored) {
            // Si no se puede listar, se intenta crear el documento.
        }
        return null;
    }

    /** Nombre estable: cambiar el nombre de la ruta no crea archivos duplicados. */
    private static String fileName(Ride ride) {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US);
        String kind = "carrera";
        if (Sport.BIKE.equals(ride.sport)) kind = "bici";
        else if (Sport.WALK.equals(ride.sport)) kind = "paseo";
        return "Soplao Cántabru_" + f.format(new Date(ride.startMs)) + "_" + kind + "_" + ride.id + ".gpx";
    }

    private static String friendly(Exception e) {
        if (e instanceof SecurityException) {
            return "Permiso de la carpeta perdido. Vuelve a elegirla.";
        }
        String message = e.getMessage();
        if (e instanceof IllegalArgumentException && message != null
                && message.startsWith("Invalid URI")) {
            return "La carpeta elegida no es válida. Vuelve a elegirla.";
        }
        if (message == null || message.trim().isEmpty()) {
            return "Error al copiar en la nube (" + e.getClass().getSimpleName() + ")";
        }
        return message;
    }

    private static SharedPreferences prefs(Context context) {
        return App.get(context).prefs();
    }
}
