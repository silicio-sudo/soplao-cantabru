package com.soplaocantabru.app.io;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.util.Format;
import com.soplaocantabru.app.util.TrackAnalyzer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

public final class GpxExporter {

    private GpxExporter() {
    }

    public static File writeFile(Context context, Ride ride, List<TrackPoint> points) throws Exception {
        File dir = new File(context.getCacheDir(), "exports");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        File file = new File(dir, "Soplao Cántabru-" + ride.id + ".gpx");
        FileOutputStream fos = new FileOutputStream(file);
        fos.write(build(ride, points).getBytes(StandardCharsets.UTF_8));
        fos.flush();
        fos.close();
        return file;
    }

    public static void writeToUri(Context context, Uri uri, Ride ride, List<TrackPoint> points)
            throws Exception {
        byte[] data = build(ride, points).getBytes(StandardCharsets.UTF_8);
        OutputStreamWriter writer = new OutputStreamWriter(
                context.getContentResolver().openOutputStream(uri), StandardCharsets.UTF_8);
        writer.write(new String(data, StandardCharsets.UTF_8));
        writer.flush();
        writer.close();
    }

    /**
     * Guarda el GPX en Descargas/Soplao Cántabru para poder subirlo desde el navegador
     * (por ejemplo, a Strava). En Android 10+ no hace falta ningún permiso.
     */
    public static Uri exportToDownloads(Context context, Ride ride, List<TrackPoint> points)
            throws Exception {
        String fileName = "Soplao Cántabru-" + ride.id + ".gpx";
        byte[] data = build(ride, points).getBytes(StandardCharsets.UTF_8);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "application/gpx+xml");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/Soplao Cántabru");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);

            Uri uri = context.getContentResolver()
                    .insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IOException("No se pudo crear el archivo");

            try (OutputStream out = context.getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IOException("No se pudo abrir el archivo");
                out.write(data);
                out.flush();
            } catch (Exception e) {
                context.getContentResolver().delete(uri, null, null);
                throw e;
            }

            values.clear();
            values.put(MediaStore.MediaColumns.IS_PENDING, 0);
            context.getContentResolver().update(uri, values, null, null);
            return uri;
        }

        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "Soplao Cántabru");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta de descargas");
        }
        File file = new File(dir, fileName);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(data);
            out.flush();
        }
        return Uri.fromFile(file);
    }

    public static boolean needsLegacyStoragePermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return false;
        return context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    public static void share(Activity activity, Ride ride, List<TrackPoint> points) {
        try {
            File file = writeFile(activity, ride, points);
            Uri uri = FileContentProvider.uriFor(file);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/gpx+xml");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_SUBJECT, ride.name + " · Soplao Cántabru");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(intent, "Compartir ruta GPX"));
        } catch (Exception e) {
            android.widget.Toast.makeText(activity, "No se pudo crear el GPX",
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    public static Intent createDocumentIntent(Ride ride) {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/gpx+xml");
        intent.putExtra(Intent.EXTRA_TITLE, "Soplao Cántabru-" + ride.id + ".gpx");
        return intent;
    }

    public static String build(Ride ride, List<TrackPoint> points) {
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        iso.setTimeZone(TimeZone.getTimeZone("UTC"));

        // Exportamos siempre las velocidades ya suavizadas, también en rutas
        // antiguas, para no propagar picos falsos a otras apps.
        List<TrackPoint> export = new ArrayList<>(points.size());
        for (TrackPoint p : points) export.add(p.copy());
        TrackAnalyzer.smoothSpeeds(export, ride.sport);

        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<gpx version=\"1.1\" creator=\"Soplao Cántabru\" xmlns=\"http://www.topografix.com/GPX/1/1\" ")
                .append("xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" ")
                .append("xmlns:gpxtpx=\"http://www.garmin.com/xmlschemas/TrackPointExtension/v1\" ")
                .append("xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1 ")
                .append("http://www.topografix.com/GPX/1/1/gpx.xsd\">\n");
        sb.append("  <metadata>\n");
        sb.append("    <name>").append(esc(ride.name)).append("</name>\n");
        sb.append("    <time>").append(iso.format(new Date(ride.startMs))).append("</time>\n");
        sb.append("  </metadata>\n");
        sb.append("  <trk>\n");
        sb.append("    <name>").append(esc(ride.name)).append("</name>\n");
        String type = "running";
        if ("bike".equals(ride.sport)) type = "cycling";
        else if ("walk".equals(ride.sport)) type = "walking";
        sb.append("    <type>").append(type).append("</type>\n");
        sb.append("    <trkseg>\n");
        for (TrackPoint p : export) {
            sb.append("      <trkpt lat=\"").append(String.format(Locale.US, "%.7f", p.lat))
                    .append("\" lon=\"").append(String.format(Locale.US, "%.7f", p.lon)).append("\">\n");
            if (p.ele != 0) {
                sb.append("        <ele>").append(String.format(Locale.US, "%.1f", p.ele)).append("</ele>\n");
            }
            sb.append("        <time>").append(iso.format(new Date(p.timeMs))).append("</time>\n");
            boolean hasSensors = p.hr > 0 || p.cadence > 0 || p.power > 0;
            if (p.speed > 0.1 || hasSensors) {
                sb.append("        <extensions>\n");
                if (p.speed > 0.1) {
                    sb.append("          <speed>")
                            .append(String.format(Locale.US, "%.2f", p.speed))
                            .append("</speed>\n");
                }
                if (hasSensors) {
                    sb.append("          <gpxtpx:TrackPointExtension>\n");
                    if (p.hr > 0) {
                        sb.append("            <gpxtpx:hr>").append(p.hr).append("</gpxtpx:hr>\n");
                    }
                    if (p.cadence > 0) {
                        sb.append("            <gpxtpx:cad>").append(p.cadence).append("</gpxtpx:cad>\n");
                    }
                    if (p.power > 0) {
                        sb.append("            <gpxtpx:power>").append(p.power).append("</gpxtpx:power>\n");
                    }
                    sb.append("          </gpxtpx:TrackPointExtension>\n");
                }
                sb.append("        </extensions>\n");
            }
            sb.append("      </trkpt>\n");
        }
        sb.append("    </trkseg>\n");
        sb.append("  </trk>\n");
        sb.append("</gpx>\n");
        return sb.toString();
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    public static String summary(Ride ride) {
        StringBuilder sb = new StringBuilder();
        sb.append(ride.name).append(" — Soplao Cántabru\n");
        sb.append(Format.distance(ride.distanceM)).append(" · ")
                .append(Format.duration(ride.durationS)).append(" · ")
                .append(ride.isBike() ? Format.speed(ride.avgSpeed) + " km/h"
                        : Format.pace(ride.avgSpeed) + " /km").append("\n");
        sb.append("Desnivel +").append(Format.elevation(ride.elevGain))
                .append(" · ").append(ride.calories).append(" kcal\n");
        if (ride.hasSensorData()) {
            if (ride.maxHr > 0) {
                sb.append("Pulso ").append(ride.avgHr).append("/").append(ride.maxHr)
                        .append(" ppm");
            }
            if (ride.maxCadence > 0) {
                if (ride.maxHr > 0) sb.append(" · ");
                sb.append("Cadencia ").append(ride.avgCadence).append("/")
                        .append(ride.maxCadence).append(" rpm");
            }
            if (ride.maxPower > 0) {
                if (ride.maxHr > 0 || ride.maxCadence > 0) sb.append(" · ");
                sb.append("Potencia ").append(ride.avgPower).append("/")
                        .append(ride.maxPower).append(" W");
            }
            sb.append("\n");
        }
        sb.append(Format.date(ride.startMs));
        return sb.toString();
    }
}
