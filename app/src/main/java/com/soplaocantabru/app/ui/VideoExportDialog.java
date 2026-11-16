package com.soplaocantabru.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import com.soplaocantabru.app.R;
import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.io.FileContentProvider;
import com.soplaocantabru.app.map.VideoExporter;

import java.io.File;
import java.util.List;
import java.util.Locale;

/** Diálogo para elegir formato y duración y generar el vídeo del vuelo. */
public final class VideoExportDialog {

    private static final int[][] FORMATS = {
            {1080, 1920},
            {1080, 1080},
            {1920, 1080}
    };
    private static final String[] FORMAT_LABELS = {"9:16", "1:1", "16:9"};
    private static final String[] FORMAT_HINTS = {"Reels · TikTok", "Instagram", "YouTube"};

    private VideoExportDialog() {
    }

    public static void show(Activity activity, Ride ride, List<TrackPoint> points) {
        int dp = (int) (activity.getResources().getDisplayMetrics().density);
        int pad = 20 * dp;

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad / 2, pad, 0);

        root.addView(Ui.label(activity, "FORMATO"));

        LinearLayout formats = new LinearLayout(activity);
        formats.setOrientation(LinearLayout.HORIZONTAL);
        formats.setPadding(0, 8 * dp, 0, 16 * dp);
        final int[] selected = {0};
        final TextView[] formatViews = new TextView[FORMATS.length];
        for (int i = 0; i < FORMATS.length; i++) {
            LinearLayout col = new LinearLayout(activity);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(i == 0 ? 0 : 3 * dp, 0, 3 * dp, 0);
            col.setLayoutParams(lp);

            TextView chip = new TextView(activity);
            chip.setText(FORMAT_LABELS[i]);
            chip.setTextSize(14);
            chip.setTypeface(null, android.graphics.Typeface.BOLD);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, 12 * dp, 0, 12 * dp);
            chip.setBackgroundResource(i == 0 ? R.drawable.chip_on : R.drawable.chip_off);
            chip.setTextColor(activity.getColor(i == 0 ? R.color.white : R.color.muted));
            chip.setClickable(true);
            chip.setFocusable(true);
            final int index = i;
            chip.setOnClickListener(v -> {
                selected[0] = index;
                for (int k = 0; k < formatViews.length; k++) {
                    formatViews[k].setBackgroundResource(k == index
                            ? R.drawable.chip_on : R.drawable.chip_off);
                    formatViews[k].setTextColor(activity.getColor(k == index
                            ? R.color.white : R.color.muted));
                }
            });
            formatViews[i] = chip;
            col.addView(chip, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView hint = Ui.text(activity, FORMAT_HINTS[i], 9,
                    activity.getColor(R.color.muted2), false);
            hint.setGravity(Gravity.CENTER);
            hint.setPadding(0, 6 * dp, 0, 0);
            col.addView(hint);
            formats.addView(col);
        }
        formats.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(formats);

        root.addView(Ui.label(activity, "DURACIÓN"));

        LinearLayout durations = new LinearLayout(activity);
        durations.setOrientation(LinearLayout.HORIZONTAL);
        durations.setPadding(0, 8 * dp, 0, 8 * dp);
        final long fullMs = fullDuration(ride);
        final long[] chosenMs = {20000};
        final TextView[] durViews = new TextView[2];
        String[] durLabels = {"Corto (~20 s)", "Completo (~" + Math.round(fullMs / 1000.0) + " s)"};
        long[] durValues = {20000, fullMs};
        for (int i = 0; i < 2; i++) {
            TextView chip = new TextView(activity);
            chip.setText(durLabels[i]);
            chip.setTextSize(12);
            chip.setTypeface(null, android.graphics.Typeface.BOLD);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(0, 12 * dp, 0, 12 * dp);
            chip.setBackgroundResource(i == 0 ? R.drawable.chip_on : R.drawable.chip_off);
            chip.setTextColor(activity.getColor(i == 0 ? R.color.white : R.color.muted));
            chip.setClickable(true);
            chip.setFocusable(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(i == 0 ? 0 : 4 * dp, 0, i == 0 ? 4 * dp : 0, 0);
            chip.setLayoutParams(lp);
            final int index = i;
            chip.setOnClickListener(v -> {
                chosenMs[0] = durValues[index];
                for (int k = 0; k < durViews.length; k++) {
                    durViews[k].setBackgroundResource(k == index
                            ? R.drawable.chip_on : R.drawable.chip_off);
                    durViews[k].setTextColor(activity.getColor(k == index
                            ? R.color.white : R.color.muted));
                }
            });
            durViews[i] = chip;
            durations.addView(chip);
        }
        root.addView(durations);

        TextView hint = Ui.text(activity,
                "Se genera un MP4 con el mapa, la ruta y los datos en vivo. " +
                        "Mantén la app abierta mientras se crea.", 11,
                activity.getColor(R.color.muted), false);
        hint.setPadding(0, 6 * dp, 0, 0);
        root.addView(hint);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Exportar vídeo")
                .setView(root)
                .setNegativeButton("CANCELAR", null)
                .setPositiveButton("CREAR VÍDEO", null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    dialog.dismiss();
                    int[] fmt = FORMATS[selected[0]];
                    start(activity, ride, points, fmt[0], fmt[1], chosenMs[0]);
                }));
        dialog.show();
    }

    private static long fullDuration(Ride ride) {
        double km = ride == null ? 0 : ride.distanceM / 1000.0;
        long ms = Math.round(km * 3500);
        return Math.max(25000, Math.min(90000, ms));
    }

    private static void start(Activity activity, Ride ride, List<TrackPoint> points,
                              int w, int h, long ms) {
        int dp = (int) (activity.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(24 * dp, 20 * dp, 24 * dp, 8 * dp);
        TextView text = Ui.text(activity, "Preparando…", 12,
                activity.getColor(R.color.text), false);
        ProgressBar bar = new ProgressBar(activity, null,
                android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 6 * dp);
        lp.topMargin = 12 * dp;
        bar.setLayoutParams(lp);
        box.addView(text);
        box.addView(bar);

        AlertDialog progress = new AlertDialog.Builder(activity)
                .setTitle("Generando vídeo")
                .setView(box)
                .setCancelable(false)
                .create();
        progress.show();

        VideoExporter.exportAsync(activity, ride, points, w, h, ms,
                new VideoExporter.Listener() {
                    @Override
                    public void onProgress(double value, String phase) {
                        activity.runOnUiThread(() -> {
                            bar.setProgress((int) Math.round(value * 1000));
                            text.setText(phase + " " + Math.round(value * 100) + "%");
                        });
                    }

                    @Override
                    public void onDone(File file) {
                        activity.runOnUiThread(() -> {
                            if (!activity.isFinishing()) progress.dismiss();
                            showPreview(activity, file);
                        });
                    }

                    @Override
                    public void onError(Exception e) {
                        activity.runOnUiThread(() -> {
                            if (!activity.isFinishing()) progress.dismiss();
                            new AlertDialog.Builder(activity)
                                    .setTitle("No se pudo crear el vídeo")
                                    .setMessage(String.valueOf(e.getMessage()))
                                    .setPositiveButton("CERRAR", null)
                                    .show();
                        });
                    }
                });
    }

    private static void showPreview(Activity activity, File file) {
        if (activity.isFinishing()) return;
        int dp = (int) (activity.getResources().getDisplayMetrics().density);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(16 * dp, 10 * dp, 16 * dp, 0);

        final VideoView video = new VideoView(activity);
        int height = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.42);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, height);
        lp.bottomMargin = 10 * dp;
        video.setLayoutParams(lp);
        MediaController media = new MediaController(activity);
        media.setAnchorView(video);
        video.setMediaController(media);
        video.setVideoURI(FileContentProvider.uriFor(file));
        video.setOnPreparedListener(mp -> {
            mp.setLooping(true);
            video.start();
        });
        video.setOnErrorListener((mp, what, extra) -> false);
        box.addView(video);

        String mb = String.format(new Locale("es", "ES"), "%.1f", file.length() / 1048576.0);
        TextView info = Ui.text(activity,
                file.getName() + "\n" + mb + " MB · Previsualización. " +
                        "Pulsa GUARDAR para añadirlo a la galería o COMPARTIR para enviarlo.",
                11, activity.getColor(R.color.muted), false);
        info.setPadding(0, 0, 0, 6 * dp);
        box.addView(info);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Vídeo generado")
                .setView(box)
                .setPositiveButton("GUARDAR", null)
                .setNeutralButton("COMPARTIR", null)
                .setNegativeButton("CERRAR", null)
                .create();

        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                VideoExporter.publish(activity, file);
                Toast.makeText(activity, "Vídeo guardado en Galería → Movies/Soplao Cántabru",
                        Toast.LENGTH_LONG).show();
                dialog.dismiss();
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                Uri uri = VideoExporter.publish(activity, file);
                share(activity, uri);
                dialog.dismiss();
            });
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
                try {
                    video.stopPlayback();
                } catch (Exception ignored) {
                }
                //noinspection ResultOfMethodCallIgnored
                file.delete();
                dialog.dismiss();
            });
        });
        dialog.setOnDismissListener(d -> {
            try {
                video.stopPlayback();
            } catch (Exception ignored) {
            }
        });
        dialog.show();
    }

    private static void share(Activity activity, android.net.Uri uri) {
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("video/mp4");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(intent, "Compartir vídeo"));
        } catch (Exception e) {
            Toast.makeText(activity, "No se pudo compartir", Toast.LENGTH_SHORT).show();
        }
    }
}
