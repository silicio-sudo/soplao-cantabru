package com.soplaocantabru.app.tracking;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import com.soplaocantabru.app.App;
import com.soplaocantabru.app.R;
import com.soplaocantabru.app.RaceActivity;
import com.soplaocantabru.app.RecordActivity;
import com.soplaocantabru.app.Sport;
import com.soplaocantabru.app.SummaryActivity;
import com.soplaocantabru.app.data.Effort;
import com.soplaocantabru.app.data.Photo;
import com.soplaocantabru.app.data.Race;
import com.soplaocantabru.app.data.RaceLibrary;
import com.soplaocantabru.app.data.Ride;
import com.soplaocantabru.app.data.Segment;
import com.soplaocantabru.app.data.TrackPoint;
import com.soplaocantabru.app.io.CloudBackup;
import com.soplaocantabru.app.nav.RaceHub;
import com.soplaocantabru.app.nav.RaceSession;
import com.soplaocantabru.app.nav.RouteTrack;
import com.soplaocantabru.app.nav.TrackStore;
import com.soplaocantabru.app.sensors.Barometer;
import com.soplaocantabru.app.sensors.BleSensors;
import com.soplaocantabru.app.sensors.SensorHub;
import com.soplaocantabru.app.util.Format;
import com.soplaocantabru.app.util.WeatherClient;
import com.soplaocantabru.app.voice.VoiceCoach;

import java.util.ArrayList;
import java.util.List;

public class TrackingService extends Service implements LocationListener {

    public static final String ACTION_START = "com.soplaocantabru.app.START";
    public static final String ACTION_PAUSE = "com.soplaocantabru.app.PAUSE";
    public static final String ACTION_RESUME = "com.soplaocantabru.app.RESUME";
    public static final String ACTION_STOP = "com.soplaocantabru.app.STOP";
    public static final String ACTION_SAVED = "com.soplaocantabru.app.ACTIVITY_SAVED";
    public static final String EXTRA_SPORT = "sport";
    public static final String EXTRA_BIKE_ID = "bike_id";
    public static final String EXTRA_RACE_ID = "race_id";
    public static final String EXTRA_TEMP = "temp";
    public static final String EXTRA_RAIN = "rain";
    public static final String EXTRA_ID = "id";

    private static final String CHANNEL_ID = "soplaocantabru_tracking";
    private static final int NOTIF_ID = 41;
    private static final int NOTIF_SAVED_ID = 42;
    private static final long WEATHER_EVERY_MS = 20 * 60 * 1000L;

    public static volatile boolean running;
    public static volatile String currentSport;
    public static volatile long currentBikeId;
    public static volatile String currentRaceId;

    private final IBinder binder = new LocalBinder();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private TrackRecorder recorder;
    private long bikeId;
    private LocationManager locationManager;
    private PowerManager.WakeLock wakeLock;
    private SensorHub sensorHub;
    private BleSensors bleSensors;
    private Barometer barometer;
    private VoiceCoach voice;
    private RaceSession raceSession;
    private Race race;
    private final List<Photo> pendingPhotos = new ArrayList<>();
    private boolean saving;
    private boolean uiVisible;
    private boolean gpsGoodAnnounced;
    private int announcedKm;
    private float lastAccuracy = -1;
    private long lastNotificationUpdate;
    private long lastWeatherCheck;
    private int tickCount;

    public class LocalBinder extends Binder {
        public TrackingService service() {
            return TrackingService.this;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || intent.getAction() == null) {
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (ACTION_START.equals(action)) {
            if (recorder == null) {
                String sport = intent.getStringExtra(EXTRA_SPORT);
                long bike = intent.getLongExtra(EXTRA_BIKE_ID, 0);
                String raceId = intent.getStringExtra(EXTRA_RACE_ID);
                startRecording(sport == null ? "run" : sport, bike, raceId,
                        intent.getDoubleExtra(EXTRA_TEMP, Double.NaN),
                        intent.getDoubleExtra(EXTRA_RAIN, -1));
            }
        } else if (ACTION_PAUSE.equals(action)) {
            if (recorder != null) {
                boolean wasStopped = recorder.isAutoPaused();
                recorder.pause();
                if (!wasStopped) announce("Actividad parada.");
                updateNotification();
            }
        } else if (ACTION_RESUME.equals(action)) {
            if (recorder != null) {
                recorder.resume();
                announce("Actividad reanudada.");
                updateNotification();
            }
        } else if (ACTION_STOP.equals(action)) {
            finishAndSave(!uiVisible);
        }
        return START_NOT_STICKY;
    }

    private void startRecording(String sport, long bike, String raceId,
                                double temp, double rain) {
        List<Segment> segments = App.get(this).db().segmentsForSport(sport);
        sensorHub = new SensorHub();
        bleSensors = new BleSensors(this, sensorHub);
        barometer = new Barometer(this);
        recorder = new TrackRecorder(sport, segments, sensorHub, barometer);
        currentSport = sport;
        currentRaceId = raceId;
        bikeId = bike;
        currentBikeId = bike;
        running = true;
        saving = false;
        gpsGoodAnnounced = false;
        announcedKm = 0;
        pendingPhotos.clear();
        lastWeatherCheck = Double.isNaN(temp) ? 0 : System.currentTimeMillis();
        voice = new VoiceCoach(this, App.get(this).voiceEnabled());
        prepareRace(raceId, temp, rain);
        if (raceSession == null) {
            announce("Inicio de actividad: " + Sport.name(sport) + ". Buscando señal GPS.");
        }
        bleSensors.start();

        startForeground(NOTIF_ID, buildNotification());

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SoplaoCantabru:gps");
        wakeLock.setReferenceCounted(false);
        wakeLock.acquire(6 * 60 * 60 * 1000L);

        requestLocation();
        handler.post(ticker);
    }

    private void prepareRace(String raceId, double temp, double rain) {
        if (raceId == null || raceId.isEmpty()) return;
        try {
            Race r = RaceHub.race;
            RouteTrack track = RaceHub.track;
            if (r == null || !raceId.equals(r.id)) {
                r = RaceLibrary.byId(this, raceId);
            }
            if (track == null && r != null) {
                try {
                    track = TrackStore.load(this, r.track);
                } catch (Exception ignored) {
                }
            }
            if (r == null || track == null) return;
            race = r;
            raceSession = new RaceSession(r, track);
            raceSession.kmStep = App.get(this).voiceKmStep();
            RaceHub.prepare(r, track);
            RaceHub.session = raceSession;
            if (!Double.isNaN(temp)) raceSession.setWeatherBaseline(temp, Math.max(0, rain));
            announce(raceSession.startMessage(temp, rain));
        } catch (Exception ignored) {
            raceSession = null;
        }
    }

    private void requestLocation() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this,
                    Looper.getMainLooper());
        } catch (Exception ignored) {
        }
        try {
            locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 4000, 0, this,
                    Looper.getMainLooper());
        } catch (Exception ignored) {
        }
    }

    private void stopLocation() {
        if (locationManager != null) {
            try {
                locationManager.removeUpdates(this);
            } catch (Exception ignored) {
            }
        }
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (recorder == null) return;
            recorder.tick();
            tickCount++;

            boolean wasAutoPaused = recorder.isAutoPaused();
            if (App.get(TrackingService.this).autoPause() && !recorder.isPaused()) {
                boolean stopped = recorder.millisSinceMovement() > 12000
                        && recorder.lastSpeed() < 0.8;
                if (stopped && !recorder.isAutoPaused()) {
                    recorder.setAutoPaused(true);
                } else if (!stopped && recorder.isAutoPaused()
                        && recorder.millisSinceMovement() < 4000) {
                    recorder.setAutoPaused(false);
                }
            }
            if (wasAutoPaused != recorder.isAutoPaused()) {
                announce(recorder.isAutoPaused() ? "Actividad parada." : "Actividad reanudada.");
            }

            if (raceSession != null) {
                updateRace();
            } else {
                announceProgressIfNeeded();
            }

            if (raceSession != null && System.currentTimeMillis() - lastWeatherCheck > WEATHER_EVERY_MS) {
                checkWeather();
            }

            if (System.currentTimeMillis() - lastNotificationUpdate > 4000) {
                updateNotification();
            }
            handler.postDelayed(this, 1000);
        }
    };

    private void updateRace() {
        if (recorder == null || raceSession == null) return;
        if (!recorder.hasPosition()) return;
        long now = System.currentTimeMillis();
        raceSession.setPosition(recorder.currentLat(), recorder.currentLon());
        double avg = recorder.avgSpeed();
        raceSession.sample(now, avg);
        boolean moving = !recorder.isPaused() && !recorder.isAutoPaused()
                && recorder.lastSpeed() > 0.5;
        for (String message : raceSession.tick(now, avg, moving)) {
            announce(message);
        }
    }

    private void checkWeather() {
        if (raceSession == null || !recorder.hasPosition()) return;
        lastWeatherCheck = System.currentTimeMillis();
        final double lat = recorder.currentLat();
        final double lon = recorder.currentLon();
        WeatherClient.fetchNow(this, lat, lon, new WeatherClient.NowCallback() {
            @Override
            public void onResult(WeatherClient.Now now) {
                if (raceSession == null || recorder == null) return;
                if (!raceSession.hasWeatherBaseline()) {
                    raceSession.setWeatherBaseline(now.temperature, now.rainProb);
                    announce("Previsión en la zona: " + Math.round(now.temperature)
                            + " grados, " + now.description.toLowerCase()
                            + ", probabilidad de lluvia " + Math.round(now.rainProb) + " por ciento.");
                    return;
                }
                String alert = raceSession.weatherAlert(now.temperature, now.rainProb, now.description);
                if (alert != null) announce(alert);
            }
        });
    }

    @Override
    public void onLocationChanged(Location location) {
        if (location.hasAccuracy()) lastAccuracy = location.getAccuracy();
        if (recorder != null) {
            recorder.add(location);
            if (!gpsGoodAnnounced && recorder.isRunning()
                    && location.hasAccuracy() && location.getAccuracy() <= 20f) {
                gpsGoodAnnounced = true;
                if (raceSession == null) announce("Señal GPS buena.");
                else announce("Señal GPS buena. Navegación activa.");
            }
        }
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
    }

    @Override
    public void onProviderEnabled(String provider) {
    }

    @Override
    public void onProviderDisabled(String provider) {
    }

    public TrackRecorder recorder() {
        return recorder;
    }

    public RaceSession raceSession() {
        return raceSession;
    }

    public Race race() {
        return race;
    }

    public SensorHub sensorHub() {
        return sensorHub;
    }

    public float accuracy() {
        return lastAccuracy;
    }

    public boolean hasFix() {
        return recorder != null && recorder.isRunning();
    }

    public void setUiVisible(boolean visible) {
        uiVisible = visible;
    }

    public void pauseOrResume() {
        if (recorder == null) return;
        if (recorder.isPaused()) {
            recorder.resume();
            announce("Actividad reanudada.");
        } else {
            boolean wasStopped = recorder.isAutoPaused();
            recorder.pause();
            if (!wasStopped) announce("Actividad parada.");
        }
        updateNotification();
    }

    public void stopAndSave() {
        finishAndSave(false);
    }

    /** Foto hecha durante la prueba: se guardará ligada a la actividad. */
    public void addPendingPhoto(String fileName, double lat, double lon, long takenMs) {
        Photo p = new Photo();
        p.file = fileName;
        p.lat = lat;
        p.lon = lon;
        p.takenMs = takenMs;
        p.caption = "";
        pendingPhotos.add(p);
    }

    private void finishAndSave(boolean showSavedNotification) {
        if (recorder == null || saving) return;
        saving = true;
        long id = -1;
        Ride ride = null;
        boolean savedRide = false;
        try {
            recorder.tick();
            ride = recorder.toRide(App.get(this).weightKg());
            ride.bikeId = bikeId;
            if (race != null) ride.name = race.name;
            List<TrackPoint> pts = recorder.snapshot();
            savedRide = ride.distanceM >= 5 && pts.size() >= 2;
            if (!savedRide) {
                id = -1;
            } else {
                id = App.get(this).db().insertRide(ride, pts);
                for (Photo p : pendingPhotos) {
                    p.rideId = id;
                    App.get(this).db().addPhoto(p);
                }
                for (SegmentMatcher.Result result : recorder.segmentResults()) {
                    Effort e = new Effort();
                    e.segmentId = result.segmentId;
                    e.activityId = id;
                    e.startMs = result.startMs;
                    e.elapsedS = result.elapsedS;
                    e.distanceM = result.distanceM;
                    e.avgSpeed = result.avgSpeed;
                    App.get(this).db().insertEffort(e);
                }
                CloudBackup.syncPendingAsync(this);
            }
        } catch (Exception ignored) {
        } finally {
            if (ride != null) {
                if (savedRide) finishVoice(buildFinalSummary(ride));
                else finishVoice("Actividad demasiado corta. No se ha guardado.");
            } else if (voice != null) {
                voice.shutdownNow();
                voice = null;
            }
            pendingPhotos.clear();
            recorder = null;
            raceSession = null;
            race = null;
            RaceHub.clearSession();
            currentSport = null;
            currentRaceId = null;
            currentBikeId = 0;
            bikeId = 0;
            running = false;
            stopLocation();
            if (bleSensors != null) {
                bleSensors.stop();
                bleSensors = null;
            }
            if (barometer != null) {
                barometer.stop();
                barometer = null;
            }
            sensorHub = null;
            handler.removeCallbacksAndMessages(null);
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
            stopForeground(true);
            saving = false;
            if (id > 0) {
                Intent saved = new Intent(ACTION_SAVED)
                        .setPackage(getPackageName())
                        .putExtra(EXTRA_ID, id);
                sendBroadcast(saved);
                if (showSavedNotification) showSavedNotification(id);
            }
            stopSelf();
        }
    }

    /** Aviso cada 2 km al correr o caminar con la media que se lleva. */
    private void announceProgressIfNeeded() {
        if (recorder == null || voice == null) return;
        if (!recorder.isRunning() || recorder.isPaused() || recorder.isAutoPaused()) return;
        if (!Sport.RUN.equals(recorder.sport) && !Sport.WALK.equals(recorder.sport)) return;

        int reachedKm = (int) Math.floor(recorder.distance() / 2000.0) * 2;
        if (reachedKm <= announcedKm) return;
        announcedKm = reachedKm;

        StringBuilder sb = new StringBuilder();
        sb.append("Llevas ").append(reachedKm).append(" kilómetros. ");
        sb.append("Desnivel acumulado ").append(Math.round(recorder.elevGain())).append(" metros. ");
        sb.append("Velocidad media ").append(spokenSpeed(recorder.avgSpeed())).append(". ");
        String pace = spokenPace(recorder.avgSpeed());
        if (pace != null) sb.append("Ritmo medio ").append(pace).append('.');
        announce(sb.toString());
    }

    private String buildFinalSummary(Ride ride) {
        StringBuilder sb = new StringBuilder("Actividad terminada. ");
        if (race != null) sb.append(race.name).append(". ");
        sb.append(spokenDistance(ride.distanceM)).append(". ");
        sb.append("Desnivel acumulado ").append(Math.round(ride.elevGain)).append(" metros. ");
        sb.append("Velocidad media ").append(spokenSpeed(ride.avgSpeed)).append(". ");
        if (!ride.isBike()) {
            String pace = spokenPace(ride.avgSpeed);
            if (pace != null) sb.append("Ritmo medio ").append(pace).append(". ");
        }
        sb.append("Tiempo en movimiento ").append(spokenDuration(ride.durationS)).append('.');
        return sb.toString();
    }

    private void announce(String text) {
        if (voice == null) return;
        boolean enabled = App.get(this).voiceEnabled();
        voice.setEnabled(enabled);
        if (enabled) voice.speak(text);
    }

    /** Deja sonar el último anuncio y apaga el motor TTS cuando termine. */
    private void finishVoice(String text) {
        if (voice == null) return;
        boolean enabled = App.get(this).voiceEnabled();
        voice.setEnabled(enabled);
        if (enabled) {
            voice.speak(text);
            voice.shutdownAfterSpeech(30000);
        } else {
            voice.shutdownNow();
        }
        voice = null;
    }

    private static String spokenDistance(double meters) {
        if (meters < 1000) {
            long m = Math.round(meters);
            return m + (m == 1 ? " metro" : " metros");
        }
        double km = meters / 1000.0;
        if (Math.abs(km - 1.0) < 0.005) return "1 kilómetro";
        return Format.number(km, 2) + " kilómetros";
    }

    private static String spokenSpeed(double metersPerSecond) {
        if (metersPerSecond < 0.25) return "sin datos";
        return Format.number(metersPerSecond * 3.6, 1) + " kilómetros por hora";
    }

    private static String spokenPace(double metersPerSecond) {
        if (metersPerSecond < 0.25) return null;
        double secPerKm = 1000.0 / metersPerSecond;
        if (secPerKm > 5999) return null;
        int total = (int) Math.round(secPerKm);
        int minutes = total / 60;
        int seconds = total % 60;
        StringBuilder sb = new StringBuilder();
        if (minutes > 0) {
            sb.append(minutes).append(minutes == 1 ? " minuto" : " minutos");
            if (seconds > 0) sb.append(" y ");
        }
        if (seconds > 0 || minutes == 0) {
            sb.append(seconds).append(seconds == 1 ? " segundo" : " segundos");
        }
        sb.append(" por kilómetro");
        return sb.toString();
    }

    private static String spokenDuration(long totalSeconds) {
        long seconds = Math.max(0, totalSeconds);
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        long rest = seconds % 60;
        if (hours == 0 && minutes == 0) {
            return rest + (rest == 1 ? " segundo" : " segundos");
        }
        StringBuilder sb = new StringBuilder();
        if (hours > 0) {
            sb.append(hours).append(hours == 1 ? " hora" : " horas");
        }
        if (minutes > 0) {
            if (hours > 0) sb.append(" y ");
            sb.append(minutes).append(minutes == 1 ? " minuto" : " minutos");
        }
        if (hours == 0 && rest > 0) {
            if (minutes > 0) sb.append(" y ");
            sb.append(rest).append(rest == 1 ? " segundo" : " segundos");
        }
        return sb.toString();
    }

    private Notification buildNotification() {
        String title = race != null ? "Soplao Cántabru · " + race.name
                : "Soplao Cántabru · " + sportName(recorder == null ? "run" : recorder.sport);
        String text = "Buscando señal GPS…";
        String actionLabel = "Pausar";
        String action = ACTION_PAUSE;
        if (recorder != null) {
            text = Format.distance(recorder.distance()) + " · " + Format.duration(recorder.durationS());
            if (raceSession != null && raceSession.hasPosition()) {
                double toNext = raceSession.distanceToNext();
                if (toNext > 0) {
                    text += " · Próx. " + Format.distance(toNext);
                }
            }
            if (recorder.isPaused()) {
                text = "En pausa · " + text;
                actionLabel = "Reanudar";
                action = ACTION_RESUME;
            }
        }

        Class<?> target = raceSession != null ? RaceActivity.class : RecordActivity.class;
        PendingIntent open = PendingIntent.getActivity(this, 1,
                new Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        PendingIntent toggle = PendingIntent.getService(this, 2,
                new Intent(this, TrackingService.class).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        PendingIntent stop = PendingIntent.getService(this, 3,
                new Intent(this, TrackingService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .setShowWhen(false)
                .setOnlyAlertOnce(true)
                .addAction(0, actionLabel, toggle)
                .addAction(0, "Terminar", stop)
                .build();
    }

    private void updateNotification() {
        if (!running) return;
        lastNotificationUpdate = System.currentTimeMillis();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_ID, buildNotification());
    }

    private void showSavedNotification(long id) {
        PendingIntent open = PendingIntent.getActivity(this, 4,
                new Intent(this, SummaryActivity.class).putExtra(EXTRA_ID, id),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Actividad guardada")
                .setContentText("Toca para ver el resumen de tu ruta.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIF_SAVED_ID, n);
    }

    private void createChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                "Grabación de rutas", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Muestra la ruta que estás grabando en segundo plano.");
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private String sportName(String sport) {
        if ("bike".equals(sport)) return "Bici";
        if ("walk".equals(sport)) return "Caminar";
        return "Correr";
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        stopLocation();
        if (recorder != null && !saving) {
            finishAndSave(true);
        }
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        if (bleSensors != null) {
            bleSensors.stop();
            bleSensors = null;
        }
        if (barometer != null) {
            barometer.stop();
            barometer = null;
        }
        if (voice != null) {
            voice.shutdownNow();
            voice = null;
        }
        running = false;
        super.onDestroy();
    }
}
