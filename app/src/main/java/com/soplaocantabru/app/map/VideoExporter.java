package com.soplaocantabru.app.map;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.TrackPoint;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * Genera un MP4 (H.264) con el vuelo sobre la ruta y el HUD superpuesto.
 * Todo local: MediaCodec + MediaMuxer, sin librerías externas.
 */
public final class VideoExporter {

    public interface Listener {
        void onProgress(double value, String phase);

        void onDone(File file);

        void onError(Exception e);
    }

    private interface Progress {
        void onProgress(double value, String phase);
    }

    private static final int FPS = 30;

    private VideoExporter() {
    }

    public static void exportAsync(Context context, Ride ride, List<TrackPoint> points,
                                   int width, int height, long durationMs, Listener listener) {
        Context app = context.getApplicationContext();
        Thread thread = new Thread(() -> {
            try {
                File file = export(app, ride, points, width, height, durationMs,
                        (value, phase) -> listener.onProgress(value, phase));
                listener.onDone(file);
            } catch (Exception e) {
                listener.onError(e);
            }
        }, "Soplao Cántabru-video");
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        thread.start();
    }

    private static File export(Context ctx, Ride ride, List<TrackPoint> points,
                               int width, int height, long durationMs,
                               Progress listener) throws Exception {
        FlyRenderer renderer = new FlyRenderer(ctx, ride, points, true);
        if (renderer.isEmpty()) throw new Exception("La ruta no tiene puntos suficientes.");

        int zoom = renderer.zoomFor(width, height);
        // Precarga de teselas de todo el recorrido.
        listener.onProgress(0, "Preparando el mapa…");
        for (int i = 0; i <= 30; i++) {
            FlyRenderer.Sample s = renderer.sampleAt(renderer.total() * i / 30.0);
            renderer.prefetch(width, height, s.lat, s.lon, zoom);
            listener.onProgress(i / 60.0, "Preparando el mapa…");
        }
        long waited = 0;
        while (TileCache.pending() > 0 && waited < 20000) {
            Thread.sleep(120);
            waited += 120;
        }

        File dir = new File(ctx.getCacheDir(), "exports");
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("No se pudo crear la carpeta.");
        String name = "Soplao Cántabru_" + slug(ride != null ? ride.name : "ruta")
                + "_" + width + "x" + height + ".mp4";
        File out = new File(dir, name);
        if (out.exists() && !out.delete()) {
            // sin permisos para reemplazar: usa otro nombre
            out = new File(dir, "Soplao Cántabru_" + System.currentTimeMillis() + ".mp4");
        }

        MediaCodec codec = null;
        MediaMuxer muxer = null;
        try {
            MediaFormat format = MediaFormat.createVideoFormat(
                    MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            format.setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, FPS);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);

            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();

            muxer = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(frame);
            int[] pixels = new int[width * height];
            int[] argb = pixels;

            int totalFrames = (int) Math.max(1, durationMs * FPS / 1000);
            int track = -1;
            boolean muxerStarted = false;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long ptsUs = 0;

            for (int i = 0; i < totalFrames; i++) {
                double progress = totalFrames <= 1 ? 1 : i / (double) (totalFrames - 1);
                FlyRenderer.Sample s = renderer.sampleAt(renderer.total() * progress);
                renderer.draw(canvas, width, height, s.lat, s.lon, zoom,
                        renderer.total() * progress, progress);

                int inIndex = codec.dequeueInputBuffer(20000);
                if (inIndex < 0) continue;
                Image image = codec.getInputImage(inIndex);
                if (image == null) throw new Exception("El codificador no admite imágenes YUV.");
                frame.getPixels(argb, 0, width, 0, 0, width, height);
                fillYuv(image, argb, width, height);
                codec.queueInputBuffer(inIndex, 0, width * height * 3 / 2, ptsUs, 0);

                ptsUs += 1_000_000L / FPS;

                while (true) {
                    int outIndex = codec.dequeueOutputBuffer(info, 0);
                    if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) break;
                    if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        track = muxer.addTrack(codec.getOutputFormat());
                        muxer.start();
                        muxerStarted = true;
                        continue;
                    }
                    if (outIndex < 0) continue;
                    ByteBuffer data = codec.getOutputBuffer(outIndex);
                    if (data != null && info.size > 0 && muxerStarted) {
                        data.position(info.offset);
                        data.limit(info.offset + info.size);
                        muxer.writeSampleData(track, data, info);
                    }
                    codec.releaseOutputBuffer(outIndex, false);
                }

                if (i % 5 == 0) {
                    listener.onProgress(0.45 + 0.5 * progress, "Grabando vídeo…");
                }
            }

            // Fin de flujo.
            int inIndex = codec.dequeueInputBuffer(20000);
            if (inIndex >= 0) {
                codec.queueInputBuffer(inIndex, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            }
            boolean eos = false;
            long guard = System.currentTimeMillis() + 15000;
            while (!eos && System.currentTimeMillis() < guard) {
                int outIndex = codec.dequeueOutputBuffer(info, 10000);
                if (outIndex == MediaCodec.INFO_TRY_AGAIN_LATER) continue;
                if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (!muxerStarted) {
                        track = muxer.addTrack(codec.getOutputFormat());
                        muxer.start();
                        muxerStarted = true;
                    }
                    continue;
                }
                if (outIndex < 0) continue;
                ByteBuffer data = codec.getOutputBuffer(outIndex);
                if (data != null && info.size > 0 && muxerStarted) {
                    data.position(info.offset);
                    data.limit(info.offset + info.size);
                    muxer.writeSampleData(track, data, info);
                }
                eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                codec.releaseOutputBuffer(outIndex, false);
            }
            frame.recycle();
            listener.onProgress(0.99, "Guardando vídeo…");
        } finally {
            try {
                if (codec != null) {
                    codec.stop();
                    codec.release();
                }
            } catch (Exception ignored) {
            }
            try {
                if (muxer != null) {
                    muxer.stop();
                    muxer.release();
                }
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    /** Copia el vídeo a la galería (Movies/Soplao Cántabru) y devuelve su URI. */
    public static Uri publish(Context ctx, File file) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = ctx.getContentResolver();
                ContentValues v = new ContentValues();
                v.put(MediaStore.Video.Media.DISPLAY_NAME, file.getName());
                v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
                v.put(MediaStore.Video.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_MOVIES + "/Soplao Cántabru");
                v.put(MediaStore.Video.Media.IS_PENDING, 1);
                Uri uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
                if (uri != null) {
                    try (OutputStream out = resolver.openOutputStream(uri);
                         FileInputStream in = new FileInputStream(file)) {
                        if (out != null) {
                            byte[] buf = new byte[65536];
                            int n;
                            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        }
                    }
                    v.clear();
                    v.put(MediaStore.Video.Media.IS_PENDING, 0);
                    resolver.update(uri, v, null, null);
                    return uri;
                }
            } else {
                File movies = new File(Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_MOVIES), "Soplao Cántabru");
                if (movies.exists() || movies.mkdirs()) {
                    File copy = new File(movies, file.getName());
                    try (FileInputStream in = new FileInputStream(file);
                         FileOutputStream out = new FileOutputStream(copy)) {
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                    android.media.MediaScannerConnection.scanFile(ctx,
                            new String[]{copy.getAbsolutePath()}, new String[]{"video/mp4"}, null);
                }
            }
        } catch (Exception ignored) {
        }
        return com.soplaocantabru.app.io.FileContentProvider.uriFor(file);
    }

    private static void fillYuv(Image image, int[] argb, int w, int h) {
        Image.Plane[] planes = image.getPlanes();
        ByteBuffer yBuf = planes[0].getBuffer();
        ByteBuffer uBuf = planes[1].getBuffer();
        ByteBuffer vBuf = planes[2].getBuffer();
        int yRow = planes[0].getRowStride();
        int yPix = planes[0].getPixelStride();
        int uRow = planes[1].getRowStride();
        int uPix = planes[1].getPixelStride();
        int vRow = planes[2].getRowStride();
        int vPix = planes[2].getPixelStride();

        for (int y = 0; y < h; y++) {
            int srcRow = y * w;
            int yBase = y * yRow;
            int cBase = (y >> 1) * uRow;
            for (int x = 0; x < w; x++) {
                int c = argb[srcRow + x];
                int r = (c >> 16) & 0xFF;
                int g = (c >> 8) & 0xFF;
                int b = c & 0xFF;
                int yy = ((66 * r + 129 * g + 25 * b + 128) >> 8) + 16;
                if (yy < 0) yy = 0;
                else if (yy > 255) yy = 255;
                yBuf.put(yBase + x * yPix, (byte) yy);
                if ((x & 1) == 0 && (y & 1) == 0) {
                    int uu = ((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128;
                    int vv = ((112 * r - 94 * g - 18 * b + 128) >> 8) + 128;
                    if (uu < 0) uu = 0;
                    else if (uu > 255) uu = 255;
                    if (vv < 0) vv = 0;
                    else if (vv > 255) vv = 255;
                    uBuf.put(cBase + (x >> 1) * uPix, (byte) uu);
                    vBuf.put(cBase + (x >> 1) * vPix, (byte) vv);
                }
            }
        }
    }

    private static String slug(String text) {
        String s = Normalizer.normalize(text == null ? "ruta" : text, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
        if (s.isEmpty()) s = "ruta";
        return s.length() > 40 ? s.substring(0, 40) : s;
    }
}
