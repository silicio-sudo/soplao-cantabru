package com.soplaocantabru.app.io;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;

/**
 * Sirve archivos de la app (exportaciones y fotos) a otras aplicaciones:
 * cámara, compartir, visores...
 */
public class FileContentProvider extends ContentProvider {

    public static final String AUTHORITY = "com.soplaocantabru.app.files";

    /** URI para un archivo dentro de cache/exports. */
    public static Uri uriFor(File file) {
        return uriForPath("exports/" + file.getName());
    }

    /** URI para una foto temporal dentro de cache/photos. */
    public static Uri photoUriFor(File file) {
        return uriForPath("photos/" + file.getName());
    }

    public static Uri uriForPath(String relativePath) {
        while (relativePath.startsWith("/")) relativePath = relativePath.substring(1);
        return Uri.parse("content://" + AUTHORITY + "/" + relativePath);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    private File resolve(Uri uri) {
        if (getContext() == null) return null;
        String path = uri.getPath();
        if (path == null) return null;
        while (path.startsWith("/")) path = path.substring(1);
        if (path.isEmpty()) return null;
        try {
            File base = getContext().getCacheDir();
            File file = new File(base, path);
            String canonicalBase = base.getCanonicalPath() + File.separator;
            String canonical = file.getCanonicalPath();
            if (!canonical.startsWith(canonicalBase)) return null;
            return file;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        File file = resolve(uri);
        if (file == null || !file.exists()) return null;
        String[] cols = projection != null ? projection
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = file.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = file.length();
            else row[i] = null;
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        if (name == null) return "application/octet-stream";
        String ext = MimeTypeMap.getFileExtensionFromUrl(name);
        String mime = ext == null ? null
                : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase());
        if (mime != null) return mime;
        if (name.toLowerCase().endsWith(".gpx")) return "application/gpx+xml";
        if (name.toLowerCase().endsWith(".mp4")) return "video/mp4";
        if (name.toLowerCase().endsWith(".jpg") || name.toLowerCase().endsWith(".jpeg"))
            return "image/jpeg";
        return "application/octet-stream";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        File file = resolve(uri);
        if (file != null && file.exists()) {
            return file.delete() ? 1 : 0;
        }
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
        File file = resolve(uri);
        if (file == null) throw new java.io.FileNotFoundException(uri.toString());
        boolean write = mode != null && (mode.contains("w") || mode.contains("t"));
        if (write) {
            File dir = file.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            if (!file.exists()) {
                try {
                    file.createNewFile();
                } catch (Exception ignored) {
                }
            }
            return ParcelFileDescriptor.open(file,
                    ParcelFileDescriptor.MODE_CREATE
                            | ParcelFileDescriptor.MODE_TRUNCATE
                            | ParcelFileDescriptor.MODE_READ_WRITE);
        }
        if (!file.exists()) throw new java.io.FileNotFoundException(uri.toString());
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }
}
