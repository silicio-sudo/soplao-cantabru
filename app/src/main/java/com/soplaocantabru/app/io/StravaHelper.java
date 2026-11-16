package com.soplaocantabru.app.io;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.widget.Toast;

import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.TrackPoint;

import java.util.List;

/**
 * Flujo sencillo para llevar una actividad a Strava sin depender de su API:
 * guarda el GPX en Descargas/Soplao Cántabru y abre la página de subida de Strava,
 * donde el usuario elige el archivo.
 */
public final class StravaHelper {

    public static final int REQ_STORAGE = 41;
    public static final String UPLOAD_URL = "https://www.strava.com/upload/select";

    private StravaHelper() {
    }

    public static void showDialog(Activity activity, Ride ride, List<TrackPoint> points) {
        new AlertDialog.Builder(activity)
                .setTitle("Subir a Strava")
                .setMessage("Se guardará una copia GPX en Descargas/Soplao Cántabru y se abrirá "
                        + "la página de subida de Strava.\n\nAllí pulsa «Subir actividad» y elige "
                        + "el archivo. Strava no permite importar GPX automáticamente desde "
                        + "otra app sin conectar su API.")
                .setPositiveButton("ABRIR STRAVA",
                        (d, w) -> exportAndOpen(activity, ride, points))
                .setNeutralButton("COMPARTIR GPX",
                        (d, w) -> GpxExporter.share(activity, ride, points))
                .setNegativeButton("CANCELAR", null)
                .show();
    }

    public static void exportAndOpen(Activity activity, Ride ride, List<TrackPoint> points) {
        if (GpxExporter.needsLegacyStoragePermission(activity)) {
            activity.requestPermissions(
                    new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
            return;
        }
        try {
            GpxExporter.exportToDownloads(activity, ride, points);
            Toast.makeText(activity,
                    "GPX guardado en Descargas/Soplao Cántabru", Toast.LENGTH_LONG).show();
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(UPLOAD_URL)));
        } catch (Exception e) {
            Toast.makeText(activity, "No se pudo guardar el GPX",
                    Toast.LENGTH_SHORT).show();
        }
    }

    public static void onPermissionResult(Activity activity, int requestCode,
                                          String[] permissions, int[] grantResults,
                                          Ride ride, List<TrackPoint> points) {
        if (requestCode != REQ_STORAGE) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            exportAndOpen(activity, ride, points);
        } else {
            Toast.makeText(activity,
                    "Sin permiso de almacenamiento no se puede guardar el GPX",
                    Toast.LENGTH_LONG).show();
        }
    }
}
