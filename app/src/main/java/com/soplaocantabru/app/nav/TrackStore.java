package com.soplaocantabru.app.nav;

import android.content.Context;
import android.content.res.AssetManager;
import android.util.Xml;

import com.soplaocantabru.app.util.Geo;

import org.xmlpull.v1.XmlPullParser;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;

/**
 * Carga los GPX de assets y los convierte en una caché binaria propia.
 * Así el track abre al instante y no consume batería en cada salida.
 */
public final class TrackStore {

    private static final int VERSION = 3;
    private static final double MIN_STEP_M = 7.0;
    private static final double ELE_STEP_M = 14.0;

    private TrackStore() {
    }

    public static synchronized RouteTrack load(Context context, String asset) throws Exception {
        File cache = cacheFile(context, asset);
        if (cache.exists()) {
            try {
                RouteTrack track = read(cache, asset);
                if (track != null && track.size > 2) return track;
            } catch (Exception ignored) {
                // Caché corrupta: se vuelve a generar.
            }
        }
        RouteTrack track = parse(context.getAssets(), asset);
        try {
            write(cache, track);
        } catch (Exception ignored) {
        }
        return track;
    }

    public static boolean isCached(Context context, String asset) {
        return cacheFile(context, asset).exists();
    }

    private static File cacheFile(Context context, String asset) {
        String name = asset.replace('/', '_').replace(".gpx", "") + ".bin";
        File dir = new File(context.getFilesDir(), "tracks");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return new File(dir, name);
    }

    private static RouteTrack parse(AssetManager assets, String asset) throws Exception {
        InputStream in = new BufferedInputStream(assets.open(asset), 1 << 16);
        XmlPullParser parser = Xml.newPullParser();
        parser.setInput(in, "UTF-8");

        ArrayList<int[]> latLon = new ArrayList<>();     // lat*1e6, lon*1e6
        ArrayList<Float> eles = new ArrayList<>();
        ArrayList<Float> dists = new ArrayList<>();
        ArrayList<double[]> raw = new ArrayList<>();    // solo para el último punto

        double total = 0;
        double gain = 0, loss = 0;
        double prevLat = 0, prevLon = 0, prevEle = 0;
        boolean hasPrev = false;
        double lastKeptDist = -1;
        double lastKeptEle = 0;

        int event = parser.getEventType();
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && "trkpt".equals(parser.getName())) {
                double lat = 0, lon = 0;
                try {
                    lat = Double.parseDouble(parser.getAttributeValue(null, "lat"));
                    lon = Double.parseDouble(parser.getAttributeValue(null, "lon"));
                } catch (Exception ignored) {
                }
                double ele = 0;
                int inner = parser.next();
                while (!(inner == XmlPullParser.END_TAG && "trkpt".equals(parser.getName()))) {
                    if (inner == XmlPullParser.START_TAG && "ele".equals(parser.getName())) {
                        try {
                            ele = Double.parseDouble(parser.nextText().trim());
                        } catch (Exception ignored) {
                        }
                        inner = parser.next();
                    } else if (inner == XmlPullParser.END_DOCUMENT) {
                        break;
                    } else {
                        inner = parser.next();
                    }
                }

                if (lat != 0 && lon != 0) {
                    if (hasPrev) {
                        total += Geo.distance(prevLat, prevLon, lat, lon);
                        if (ele > 0 && prevEle > 0) {
                            double diff = ele - prevEle;
                            if (diff > 3) gain += diff;
                            else if (diff < -3) loss += -diff;
                        }
                    }
                    prevLat = lat;
                    prevLon = lon;
                    prevEle = ele;
                    hasPrev = true;

                    boolean keep = latLon.isEmpty()
                            || total - lastKeptDist >= MIN_STEP_M
                            || (ele > 0 && Math.abs(ele - lastKeptEle) >= ELE_STEP_M);
                    if (keep) {
                        latLon.add(new int[]{(int) Math.round(lat * 1e6), (int) Math.round(lon * 1e6)});
                        eles.add((float) ele);
                        dists.add((float) total);
                        lastKeptDist = total;
                        lastKeptEle = ele;
                    }
                    // Guardamos el último punto real para cerrar el track.
                    if (raw.size() < 2) raw.add(new double[]{lat, lon, ele, total});
                    else raw.set(1, new double[]{lat, lon, ele, total});
                }
            }
            event = parser.next();
        }
        try {
            in.close();
        } catch (Exception ignored) {
        }

        if (raw.size() == 2) {
            double[] last = raw.get(1);
            int n = latLon.size();
            if (n == 0 || Math.abs(dists.get(n - 1) - last[3]) > 0.5) {
                latLon.add(new int[]{(int) Math.round(last[0] * 1e6), (int) Math.round(last[1] * 1e6)});
                eles.add((float) last[2]);
                dists.add((float) last[3]);
            }
        }
        if (latLon.isEmpty()) throw new IllegalStateException("Track vacío");

        int n = latLon.size();
        double[] lat = new double[n];
        double[] lon = new double[n];
        float[] el = new float[n];
        double[] ds = new double[n];
        for (int i = 0; i < n; i++) {
            lat[i] = latLon.get(i)[0] / 1e6;
            lon[i] = latLon.get(i)[1] / 1e6;
            el[i] = eles.get(i);
            ds[i] = dists.get(i);
        }
        return new RouteTrack(asset, lat, lon, el, ds, n, total, gain, loss);
    }

    private static void write(File file, RouteTrack t) throws Exception {
        DataOutputStream out = new DataOutputStream(new FileOutputStream(file));
        try {
            out.writeUTF("SCTRACK");
            out.writeInt(VERSION);
            out.writeInt(t.size);
            out.writeDouble(t.totalM);
            out.writeDouble(t.gain);
            out.writeDouble(t.loss);
            for (int i = 0; i < t.size; i++) {
                out.writeInt((int) Math.round(t.lat[i] * 1e6));
                out.writeInt((int) Math.round(t.lon[i] * 1e6));
                out.writeFloat(t.ele[i]);
                out.writeFloat((float) t.dist[i]);
            }
        } finally {
            out.close();
        }
    }

    private static RouteTrack read(File file, String asset) throws Exception {
        DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file), 1 << 16));
        try {
            if (!"SCTRACK".equals(in.readUTF())) return null;
            if (in.readInt() != VERSION) return null;
            int n = in.readInt();
            if (n <= 0 || n > 500000) return null;
            double total = in.readDouble();
            double gain = in.readDouble();
            double loss = in.readDouble();
            double[] lat = new double[n];
            double[] lon = new double[n];
            float[] ele = new float[n];
            double[] dist = new double[n];
            for (int i = 0; i < n; i++) {
                lat[i] = in.readInt() / 1e6;
                lon[i] = in.readInt() / 1e6;
                ele[i] = in.readFloat();
                dist[i] = in.readFloat();
            }
            return new RouteTrack(asset, lat, lon, ele, dist, n, total, gain, loss);
        } finally {
            in.close();
        }
    }
}

