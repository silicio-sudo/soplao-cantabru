package com.soplaocantabru.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.soplaocantabru.app.map.MapView;
import com.soplaocantabru.app.map.OfflineMaps;
import com.soplaocantabru.app.route.GeocoderClient;
import com.soplaocantabru.app.route.RoutePlan;
import com.soplaocantabru.app.route.Router;
import com.soplaocantabru.app.ui.Ui;
import com.soplaocantabru.app.util.Format;
import com.soplaocantabru.app.util.Geo;
import com.soplaocantabru.app.util.WeatherClient;
import com.soplaocantabru.app.voice.VoiceCoach;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Planificador de rutas A → B, previsión de lluvia a lo largo del recorrido y
 * modo de seguimiento con GPS.
 */
public class RouteActivity extends Activity implements LocationListener {

    private static final int REQ_LOCATION = 72;

    private MapView map;
    private EditText fromInput;
    private EditText toInput;
    private LinearLayout suggestions;
    private LinearLayout summaryPanel;
    private LinearLayout weatherPanel;
    private LinearLayout navPanel;
    private View routePanel;
    private LinearLayout weatherRows;
    private TextView status;
    private TextView summaryDistance;
    private TextView summaryDuration;
    private TextView btnCalc;
    private TextView btnLast;
    private TextView btnWeather;
    private TextView btnFollow;
    private TextView btnRouteOffline;
    private TextView weatherTitle;
    private TextView weatherDetail;
    private TextView weatherNow;
    private TextView weather1h;
    private TextView weather2h;
    private TextView sportBike;
    private TextView sportRun;
    private TextView sportWalk;
    private TextView navInstruction;
    private TextView navSub;
    private TextView navRemaining;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private double fromLat = Double.NaN;
    private double fromLon = Double.NaN;
    private double toLat = Double.NaN;
    private double toLon = Double.NaN;
    private String fromLabel = "";
    private String toLabel = "";
    private String sport = Sport.BIKE;

    private RoutePlan plan;
    private boolean settingText;
    private boolean planning;
    private boolean weatherLoading;
    private boolean waitingFix;
    private boolean pendingNav;
    private int searchGeneration;
    private int weatherGeneration;
    private String searchField = "";
    private Runnable searchTask;
    private long departureOffsetH;

    private boolean navMode;
    private int nearestIndex = -1;
    private int announcedStep = -1;
    private boolean announcedOffRoute;
    private boolean announcedArrival;
    private VoiceCoach voice;
    private LocationManager locationManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_route);

        map = findViewById(R.id.route_map);
        fromInput = findViewById(R.id.route_from);
        toInput = findViewById(R.id.route_to);
        suggestions = findViewById(R.id.route_suggestions);
        summaryPanel = findViewById(R.id.summary_panel);
        weatherPanel = findViewById(R.id.weather_panel);
        navPanel = findViewById(R.id.nav_panel);
        routePanel = findViewById(R.id.route_panel);
        weatherRows = findViewById(R.id.weather_rows);
        status = findViewById(R.id.route_status);
        summaryDistance = findViewById(R.id.summary_distance);
        summaryDuration = findViewById(R.id.summary_duration);
        btnCalc = findViewById(R.id.btn_calc);
        btnLast = findViewById(R.id.btn_last);
        btnWeather = findViewById(R.id.btn_weather);
        btnFollow = findViewById(R.id.btn_follow);
        btnRouteOffline = findViewById(R.id.btn_route_offline);
        weatherTitle = findViewById(R.id.weather_title);
        weatherDetail = findViewById(R.id.weather_detail);
        weatherNow = findViewById(R.id.weather_now);
        weather1h = findViewById(R.id.weather_1h);
        weather2h = findViewById(R.id.weather_2h);
        sportBike = findViewById(R.id.sport_bike);
        sportRun = findViewById(R.id.sport_run);
        sportWalk = findViewById(R.id.sport_walk);
        navInstruction = findViewById(R.id.nav_instruction);
        navSub = findViewById(R.id.nav_sub);
        navRemaining = findViewById(R.id.nav_remaining);

        sport = App.get(this).lastSport();
        if (!Sport.valid(sport)) sport = Sport.BIKE;

        map.setOnline(App.get(this).onlineMaps());
        map.setOnMapTapListener(this::onMapTap);
        map.setFollow(false);

        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);

        findViewById(R.id.btn_back).setOnClickListener(v -> onBackPressed());
        findViewById(R.id.btn_route_center).setOnClickListener(v -> {
            if (navMode) {
                map.setFollow(true);
            } else if (plan != null) {
                map.fitRoute();
            } else {
                map.setFollow(true);
            }
        });
        findViewById(R.id.btn_from_gps).setOnClickListener(v -> useCurrentLocation());
        findViewById(R.id.btn_calc).setOnClickListener(v -> calculate());
        findViewById(R.id.btn_last).setOnClickListener(v -> showLastRoute());
        findViewById(R.id.btn_weather).setOnClickListener(v -> {
            weatherPanel.setVisibility(View.VISIBLE);
            analyzeWeather();
        });
        findViewById(R.id.btn_follow).setOnClickListener(v -> startNavigation());
        findViewById(R.id.btn_route_offline).setOnClickListener(v -> downloadRouteMap());
        findViewById(R.id.btn_route_clear).setOnClickListener(v -> clearAll());
        findViewById(R.id.btn_nav_exit).setOnClickListener(v -> confirmExitNavigation());

        sportBike.setOnClickListener(v -> selectSport(Sport.BIKE));
        sportRun.setOnClickListener(v -> selectSport(Sport.RUN));
        sportWalk.setOnClickListener(v -> selectSport(Sport.WALK));
        weatherNow.setOnClickListener(v -> setDepartureOffset(0));
        weather1h.setOnClickListener(v -> setDepartureOffset(1));
        weather2h.setOnClickListener(v -> setDepartureOffset(2));

        fromInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (settingText) return;
                fromLat = Double.NaN;
                fromLon = Double.NaN;
                fromLabel = s.toString();
                if (waitingFix && !navMode) {
                    waitingFix = false;
                    stopLocation();
                }
                scheduleSearch("from", s.toString());
            }
        });
        toInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (settingText) return;
                toLat = Double.NaN;
                toLon = Double.NaN;
                toLabel = s.toString();
                scheduleSearch("to", s.toString());
            }
        });

        styleSportChips();
        styleDepartureChips();

        if (Router.load(this) != null) btnLast.setVisibility(View.VISIBLE);

        Location last = lastKnownLocation();
        if (last != null) {
            setFrom(last.getLatitude(), last.getLongitude(), "Mi ubicación");
        } else {
            setTextSilently(fromInput, "Mi ubicación");
        }
        setStatus("Elige origen y destino", R.color.muted);

        routePanel.post(() -> {
            map.setBottomInset(routePanel.getHeight());
            if (plan != null) map.fitRoute();
        });
    }

    private void updateMapInset() {
        if (routePanel == null) return;
        map.setBottomInset(routePanel.getVisibility() == View.VISIBLE
                ? routePanel.getHeight() : 0);
    }

    private void selectSport(String value) {
        if (value.equals(sport)) return;
        sport = value;
        App.get(this).setLastSport(value);
        styleSportChips();
        if (plan != null) calculate();
    }

    private void styleSportChips() {
        chipOn(sportBike, Sport.BIKE.equals(sport));
        chipOn(sportRun, Sport.RUN.equals(sport));
        chipOn(sportWalk, Sport.WALK.equals(sport));
    }

    private void styleDepartureChips() {
        chipOn(weatherNow, departureOffsetH == 0);
        chipOn(weather1h, departureOffsetH == 1);
        chipOn(weather2h, departureOffsetH == 2);
    }

    private void chipOn(TextView chip, boolean selected) {
        chip.setBackgroundResource(selected ? R.drawable.chip_on : R.drawable.chip_off);
        chip.setTextColor(selected ? getColor(R.color.white) : getColor(R.color.muted));
    }

    private void setDepartureOffset(long hours) {
        departureOffsetH = hours;
        styleDepartureChips();
        analyzeWeather();
    }

    private void scheduleSearch(String field, String text) {
        searchField = field;
        searchGeneration++;
        final int generation = searchGeneration;
        if (searchTask != null) handler.removeCallbacks(searchTask);
        searchTask = null;
        String value = text == null ? "" : text.trim();
        if (value.length() < 3 || value.equalsIgnoreCase("Mi ubicación")) {
            suggestions.setVisibility(View.GONE);
            return;
        }
        searchTask = () -> GeocoderClient.search(this, value,
                new GeocoderClient.SearchCallback() {
                    @Override
                    public void onResult(List<GeocoderClient.Place> places, String error) {
                        if (generation != searchGeneration || isFinishing()) return;
                        if (error != null && places.isEmpty()) {
                            setStatus(error, R.color.red);
                            suggestions.setVisibility(View.GONE);
                            return;
                        }
                        showSuggestions(field, places);
                    }
                });
        handler.postDelayed(searchTask, 700);
    }

    private void showSuggestions(String field, List<GeocoderClient.Place> places) {
        suggestions.removeAllViews();
        if (places.isEmpty()) {
            suggestions.setVisibility(View.GONE);
            setStatus("Sin resultados. Prueba con otra dirección.", R.color.muted);
            return;
        }
        suggestions.setVisibility(View.VISIBLE);
        int max = Math.min(5, places.size());
        for (int i = 0; i < max; i++) {
            final GeocoderClient.Place place = places.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackgroundResource(R.drawable.bg_input);
            row.setPadding(Ui.dp(this, 11), Ui.dp(this, 8),
                    Ui.dp(this, 11), Ui.dp(this, 8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(this, 4);
            row.setLayoutParams(lp);
            row.setClickable(true);
            row.setFocusable(true);

            TextView title = Ui.text(this, place.shortLabel, 12,
                    getColor(R.color.text), true);
            row.addView(title);
            TextView sub = Ui.text(this, place.label, 9,
                    getColor(R.color.muted), false);
            sub.setMaxLines(2);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(sub);

            row.setOnClickListener(v -> selectPlace(field, place));
            suggestions.addView(row);
        }
        setStatus("Toca una dirección de la lista", R.color.muted);
    }

    private void selectPlace(String field, GeocoderClient.Place place) {
        hideKeyboard();
        suggestions.setVisibility(View.GONE);
        searchGeneration++;
        if ("from".equals(field)) {
            if (waitingFix && !navMode) {
                waitingFix = false;
                stopLocation();
            }
            setFrom(place.lat, place.lon, place.shortLabel);
        } else {
            setTo(place.lat, place.lon, place.shortLabel);
        }
        maybeCalculate();
    }

    private void setFrom(double lat, double lon, String label) {
        fromLat = lat;
        fromLon = lon;
        fromLabel = label == null ? "Mi ubicación" : label;
        setTextSilently(fromInput, fromLabel);
    }

    private void setTo(double lat, double lon, String label) {
        toLat = lat;
        toLon = lon;
        toLabel = label == null ? "" : label;
        setTextSilently(toInput, toLabel);
    }

    private void setTextSilently(EditText input, String value) {
        settingText = true;
        input.setText(value);
        if (input == toInput) toInput.setSelection(toInput.getText().length());
        if (input == fromInput) fromInput.setSelection(fromInput.getText().length());
        settingText = false;
    }

    private void maybeCalculate() {
        if (planning || navMode) return;
        if (!Double.isNaN(fromLat) && !Double.isNaN(toLat)) {
            calculate();
        }
    }

    private void calculate() {
        if (planning) return;
        if (Double.isNaN(fromLat) || Double.isNaN(fromLon)) {
            useCurrentLocation();
            setStatus("Esperando tu ubicación para el origen…", R.color.muted);
            return;
        }
        if (Double.isNaN(toLat) || Double.isNaN(toLon)) {
            setStatus("Escribe un destino o toca el mapa", R.color.red);
            return;
        }
        if (Geo.distance(fromLat, fromLon, toLat, toLon) < 15) {
            setStatus("El origen y el destino están en el mismo sitio", R.color.red);
            return;
        }
        planning = true;
        btnCalc.setAlpha(0.5f);
        setStatus("Calculando ruta…", R.color.accent);
        Router.route(this, sport, fromLat, fromLon, toLat, toLon,
                fromLabel, toLabel, (result, error) -> {
                    planning = false;
                    btnCalc.setAlpha(1f);
                    if (error != null || result == null) {
                        setStatus(error == null ? "No se pudo calcular la ruta" : error, R.color.red);
                        return;
                    }
                    plan = result;
                    Router.save(this, plan);
                    btnLast.setVisibility(View.VISIBLE);
                    renderPlan();
                    analyzeWeather();
                });
    }

    private void renderPlan() {
        if (plan == null) return;
        summaryPanel.setVisibility(View.VISIBLE);
        summaryDistance.setText(Format.distance(plan.distanceM));
        summaryDuration.setText(Format.durationShort((long) plan.durationS));
        setStatus("Ruta lista · " + PlanSummary.quality(plan), R.color.green);

        List<double[]> points = new ArrayList<>();
        for (RoutePlan.Point p : plan.points) {
            points.add(new double[]{p.lat, p.lon});
        }
        map.setRoute(points);
        map.setWeatherDots(new ArrayList<>());
        if (fromLabel != null && !fromLabel.isEmpty()) setTextSilently(fromInput, fromLabel);
        if (toLabel != null && !toLabel.isEmpty()) setTextSilently(toInput, toLabel);
    }

    private void analyzeWeather() {
        if (plan == null) {
            Toast.makeText(this, "Primero calcula una ruta", Toast.LENGTH_SHORT).show();
            return;
        }
        weatherPanel.setVisibility(View.VISIBLE);
        weatherRows.removeAllViews();
        weatherLoading = true;
        final int generation = ++weatherGeneration;
        weatherTitle.setText("Consultando el tiempo de la ruta…");
        weatherTitle.setTextColor(getColor(R.color.text));
        weatherDetail.setText("Previsión a la hora en que pasarás por cada punto.");
        long departure = System.currentTimeMillis() + departureOffsetH * 3600000L;
        WeatherClient.fetchRouteForecast(this, plan, departure,
                new WeatherClient.RouteCallback() {
                    @Override
                    public void onResult(WeatherClient.RouteForecast forecast) {
                        if (generation != weatherGeneration || isFinishing()) return;
                        weatherLoading = false;
                        if (forecast.error != null || forecast.points.isEmpty()) {
                            weatherTitle.setText("No se pudo consultar el tiempo");
                            weatherTitle.setTextColor(getColor(R.color.red));
                            weatherDetail.setText(forecast.error == null
                                    ? "Prueba otra vez cuando tengas conexión."
                                    : forecast.error);
                            return;
                        }
                        showForecast(forecast);
                    }
                });
    }

    private void showForecast(WeatherClient.RouteForecast forecast) {
        String departure = Format.time(forecast.departureMs);
        if (forecast.rain) {
            weatherTitle.setText("🌧️ Va a llover en la ruta");
            weatherTitle.setTextColor(getColor(R.color.red));
            StringBuilder d = new StringBuilder();
            d.append("Lluvia probable en ").append(forecast.rainyCount)
                    .append(" de ").append(forecast.points.size()).append(" puntos");
            if (forecast.maxProbability > 0) {
                d.append(" · máx. ").append(String.format(Locale.getDefault(), "%.0f%%",
                        forecast.maxProbability));
            }
            if (forecast.maxPrecipitation > 0) {
                d.append(" · ").append(String.format(Locale.getDefault(), "%.1f mm",
                        forecast.maxPrecipitation));
            }
            if (forecast.firstRain != null) {
                d.append(" · km ").append(Format.number(forecast.firstRain.km, 1));
                d.append(" a las ").append(Format.time(forecast.firstRain.etaMs));
            }
            d.append(" · salida ").append(departure);
            weatherDetail.setText(d.toString());
        } else if (forecast.maxProbability >= 30) {
            weatherTitle.setText("🌦️ Puede caer alguna gota");
            weatherTitle.setTextColor(0xFFEAB308);
            weatherDetail.setText("Probabilidad máxima "
                    + String.format(Locale.getDefault(), "%.0f%%", forecast.maxProbability)
                    + " · salida " + departure);
        } else {
            weatherTitle.setText("☀️ No se espera lluvia");
            weatherTitle.setTextColor(getColor(R.color.green));
            weatherDetail.setText("Probabilidad máxima "
                    + String.format(Locale.getDefault(), "%.0f%%", forecast.maxProbability)
                    + " · salida " + departure);
        }

        weatherRows.removeAllViews();
        TextView header = Ui.label(this, "PUNTOS DE LA RUTA");
        header.setPadding(0, Ui.dp(this, 3), 0, Ui.dp(this, 5));
        weatherRows.addView(header);

        List<MapView.WeatherDot> dots = new ArrayList<>();
        for (WeatherClient.RoutePoint point : forecast.points) {
            addWeatherRow(point);
            int color;
            if (point.rain || point.probability >= 50) color = getColor(R.color.red);
            else if (point.probability >= 25) color = 0xFFEAB308;
            else color = getColor(R.color.green);
            String label = point.probability >= 25
                    ? String.format(Locale.getDefault(), "%.0f%%", point.probability)
                    : null;
            dots.add(new MapView.WeatherDot(point.lat, point.lon, color, label));
        }
        map.setWeatherDots(dots);
    }

    private void addWeatherRow(WeatherClient.RoutePoint point) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = Ui.text(this, "km " + Format.number(point.km, 1)
                + " · " + Format.time(point.etaMs), 11, getColor(R.color.text), true);
        left.addView(title);

        String desc = WeatherClient.icon(point.code) + " " + point.description
                + " · " + String.format(Locale.getDefault(), "%.0f°C", point.temperature);
        if (point.windKmh >= 5) {
            desc += " · viento " + String.format(Locale.getDefault(), "%.0f km/h", point.windKmh);
        }
        TextView sub = Ui.text(this, desc, 9, getColor(R.color.muted), false);
        sub.setPadding(0, Ui.dp(this, 2), 0, 0);
        left.addView(sub);
        row.addView(left);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(android.view.Gravity.END);
        int color = point.rain ? getColor(R.color.red)
                : (point.probability >= 25 ? 0xFFEAB308 : getColor(R.color.green));
        TextView prob = Ui.text(this, String.format(Locale.getDefault(), "%.0f%%",
                point.probability), 15, color, true);
        prob.setGravity(android.view.Gravity.END);
        right.addView(prob);
        TextView rain = Ui.text(this, point.rain ? "lluvia" : "seco", 9,
                getColor(R.color.muted), false);
        rain.setGravity(android.view.Gravity.END);
        right.addView(rain);
        row.addView(right);

        weatherRows.addView(row);
        View divider = new View(this);
        divider.setBackgroundColor(getColor(R.color.divider));
        divider.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));
        weatherRows.addView(divider);
    }

    private void onMapTap(double lat, double lon) {
        if (navMode) return;
        setStatus("Buscando la dirección del punto…", R.color.muted);
        map.setWeatherDots(Collections.singletonList(
                new MapView.WeatherDot(lat, lon, getColor(R.color.accent), "DESTINO")));
        GeocoderClient.reverse(this, lat, lon, (place, error) -> {
            if (isFinishing()) return;
            if (place == null) {
                setTo(lat, lon, String.format(Locale.US, "%.5f, %.5f", lat, lon));
            } else {
                setTo(lat, lon, place.shortLabel);
            }
            setStatus("Destino elegido en el mapa", R.color.green);
            maybeCalculate();
        });
    }

    private void useCurrentLocation() {
        if (!hasLocationPermission()) {
            waitingFix = true;
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, REQ_LOCATION);
            return;
        }
        Location last = lastKnownLocation();
        if (last != null) {
            setFrom(last.getLatitude(), last.getLongitude(), "Mi ubicación");
            if (!Double.isNaN(toLat)) maybeCalculate();
            return;
        }
        waitingFix = true;
        setStatus("Buscando señal GPS…", R.color.accent);
        startLocationUpdates();
    }

    private void showLastRoute() {
        RoutePlan saved = Router.load(this);
        if (saved == null || saved.points.size() < 2) {
            Toast.makeText(this, "No hay ninguna ruta guardada", Toast.LENGTH_SHORT).show();
            return;
        }
        plan = saved;
        fromLabel = saved.fromLabel;
        toLabel = saved.toLabel;
        RoutePlan.Point first = saved.points.get(0);
        RoutePlan.Point last = saved.points.get(saved.points.size() - 1);
        fromLat = first.lat;
        fromLon = first.lon;
        toLat = last.lat;
        toLon = last.lon;
        setTextSilently(fromInput, fromLabel);
        setTextSilently(toInput, toLabel);
        renderPlan();
        analyzeWeather();
        setStatus("Última ruta cargada", R.color.green);
    }

    private void clearAll() {
        if (navMode) stopNavigation();
        plan = null;
        fromLat = fromLon = toLat = toLon = Double.NaN;
        fromLabel = "";
        toLabel = "";
        setTextSilently(fromInput, "");
        setTextSilently(toInput, "");
        fromInput.setHint("Mi ubicación");
        toInput.setHint("Escribe el destino o toca el mapa");
        summaryPanel.setVisibility(View.GONE);
        weatherPanel.setVisibility(View.GONE);
        suggestions.setVisibility(View.GONE);
        weatherRows.removeAllViews();
        map.clearRoute();
        setStatus("Elige origen y destino", R.color.muted);
    }

    private void startNavigation() {
        if (plan == null) {
            Toast.makeText(this, "Primero calcula una ruta", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!hasLocationPermission()) {
            pendingNav = true;
            requestPermissions(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
            }, REQ_LOCATION);
            return;
        }
        navMode = true;
        pendingNav = false;
        nearestIndex = -1;
        announcedStep = -1;
        announcedOffRoute = false;
        announcedArrival = false;
        findViewById(R.id.route_panel).setVisibility(View.GONE);
        navPanel.setVisibility(View.VISIBLE);
        updateMapInset();
        navInstruction.setText("Buscando GPS…");
        navInstruction.setTextColor(getColor(R.color.text));
        navSub.setText("Acércate al punto de salida");
        navSub.setTextColor(getColor(R.color.accent));
        navRemaining.setText(Format.distance(plan.distanceM) + " · "
                + Format.durationShort((long) plan.durationS));
        map.setLiveMode(true);
        map.setFollow(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        voice = new VoiceCoach(this, App.get(this).voiceEnabled());
        voice.speak("Siguiendo la ruta. " + plan.steps.size() + " indicaciones.");
        startLocationUpdates();
        Location last = lastKnownLocation();
        if (last != null) onLocationChanged(last);
    }

    private void confirmExitNavigation() {
        new AlertDialog.Builder(this)
                .setTitle("¿Salir de la navegación?")
                .setMessage("La ruta seguirá guardada para volver a usarla.")
                .setPositiveButton("SALIR", (d, w) -> stopNavigation())
                .setNegativeButton("SEGUIR", null)
                .show();
    }

    private void stopNavigation() {
        navMode = false;
        stopLocation();
        navPanel.setVisibility(View.GONE);
        findViewById(R.id.route_panel).setVisibility(View.VISIBLE);
        updateMapInset();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        map.setLiveMode(false);
        map.setFollow(false);
        if (plan != null) map.fitRoute();
        if (voice != null) {
            voice.shutdownNow();
            voice = null;
        }
    }

    private void updateNavigation(Location location) {
        if (plan == null) return;
        float accuracy = location.hasAccuracy() ? location.getAccuracy() : 0;
        map.setLive(location.getLatitude(), location.getLongitude(), accuracy);
        if (accuracy > 100) {
            navSub.setText("GPS impreciso (±" + Math.round(accuracy) + " m)");
            navSub.setTextColor(getColor(R.color.red));
            return;
        }

        int index = plan.nearestIndex(location.getLatitude(), location.getLongitude(), nearestIndex);
        if (index < 0) return;
        nearestIndex = index;
        RoutePlan.Point point = plan.points.get(index);
        double remaining = Math.max(0, plan.totalDistance() - point.dist);
        double offRoute = Geo.distance(location.getLatitude(), location.getLongitude(),
                point.lat, point.lon);

        int nextIndex = -1;
        RoutePlan.Step next = null;
        for (int i = 0; i < plan.steps.size(); i++) {
            RoutePlan.Step step = plan.steps.get(i);
            if (step.startDist > point.dist + 5) {
                next = step;
                nextIndex = i;
                break;
            }
        }

        boolean arrived = remaining < 35 || next == null;
        if (arrived) {
            navInstruction.setText("HAS LLEGADO");
            navInstruction.setTextColor(getColor(R.color.green));
            navSub.setText(plan.toLabel == null || plan.toLabel.isEmpty()
                    ? "Fin de la ruta" : plan.toLabel);
            navSub.setTextColor(getColor(R.color.green));
            if (!announcedArrival) {
                announcedArrival = true;
                if (voice != null) voice.speak("Has llegado a tu destino.");
            }
        } else if (offRoute > 75) {
            navInstruction.setText("⚠ FUERA DE RUTA");
            navInstruction.setTextColor(getColor(R.color.red));
            navSub.setText("Vuelve a la ruta · a " + Format.distance(offRoute));
            navSub.setTextColor(getColor(R.color.red));
            if (!announcedOffRoute) {
                announcedOffRoute = true;
                if (voice != null) voice.speak("Te has salido de la ruta.");
            }
        } else {
            if (offRoute < 50) announcedOffRoute = false;
            navInstruction.setTextColor(getColor(R.color.text));
            navSub.setTextColor(getColor(R.color.accent));
            String instruction = next.instruction == null || next.instruction.isEmpty()
                    ? "Sigue la ruta" : next.instruction;
            navInstruction.setText(instruction);
            double distanceTo = Math.max(0, next.startDist - point.dist);
            navSub.setText(distanceTo > 30
                    ? "En " + Format.distance(distanceTo)
                    : "Ahora");
            if (nextIndex != announcedStep && distanceTo < 220) {
                announcedStep = nextIndex;
                if (voice != null) {
                    String spoken = instruction;
                    if (distanceTo > 40) spoken += " en " + spokenDistance(distanceTo);
                    voice.speak(spoken);
                }
            }
        }

        long eta = plan.totalDistance() > 0
                ? (long) (plan.durationS * (remaining / plan.totalDistance())) : 0;
        String gps = accuracy > 0 ? " · GPS ±" + Math.round(accuracy) + " m" : "";
        navRemaining.setText("Quedan " + Format.distance(remaining) + " · "
                + Format.durationShort(eta) + gps);
    }

    private static String spokenDistance(double meters) {
        if (meters < 1000) {
            long m = Math.max(10, Math.round(meters / 10.0) * 10);
            return m + (m == 1 ? " metro" : " metros");
        }
        return Format.number(meters / 1000.0, 1) + " kilómetros";
    }

    private void downloadRouteMap() {
        if (plan == null) {
            Toast.makeText(this, "Primero calcula una ruta", Toast.LENGTH_SHORT).show();
            return;
        }
        OfflineMaps.Region region = OfflineMaps.planRoute(plan, 12, 15, 1.6);
        int tiles = OfflineMaps.tileCount(region);
        if (tiles > OfflineMaps.MAX_TILES) {
            region = OfflineMaps.planRoute(plan, 12, 14, 1.6);
            tiles = OfflineMaps.tileCount(region);
        }
        if (tiles > OfflineMaps.MAX_TILES) {
            new AlertDialog.Builder(this)
                    .setTitle("Ruta demasiado larga")
                    .setMessage("Para guardar el mapa de esta ruta hacen falta "
                            + tiles + " teselas. Usa la pantalla MAPA OFFLINE para "
                            + "descargar solo la zona que necesites.")
                    .setPositiveButton("ENTENDIDO", null)
                    .show();
            return;
        }
        region.name = "Ruta " + (plan.fromLabel == null ? "" : plan.fromLabel)
                + " → " + (plan.toLabel == null ? "" : plan.toLabel);
        final OfflineMaps.Region target = region;
        final int totalTiles = tiles;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), Ui.dp(this, 4));
        TextView message = Ui.text(this, "Preparando " + totalTiles + " teselas ("
                + OfflineMaps.formatBytes(OfflineMaps.estimateBytes(totalTiles)) + ")…",
                12, getColor(R.color.text), false);
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 5));
        barLp.topMargin = Ui.dp(this, 12);
        bar.setLayoutParams(barLp);
        box.addView(message);
        box.addView(bar);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Mapa de la ruta")
                .setView(box)
                .setNegativeButton("CANCELAR", null)
                .create();
        OfflineMaps.Job[] jobRef = new OfflineMaps.Job[1];
        dialog.setOnCancelListener(d -> {
            if (jobRef[0] != null) jobRef[0].cancel();
        });
        dialog.show();
        final TextView cancelButton = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (cancelButton != null) {
            cancelButton.setOnClickListener(v -> {
                if (jobRef[0] != null) jobRef[0].cancel();
                cancelButton.setText("Cancelando…");
                cancelButton.setEnabled(false);
            });
        }
        jobRef[0] = OfflineMaps.download(this, target, new OfflineMaps.Callback() {
            @Override
            public void onProgress(int done, int total, int failed) {
                if (isFinishing() || isDestroyed()) return;
                bar.setProgress(total <= 0 ? 0 : (int) (done * 100L / total));
                message.setText("Descargando… " + done + "/" + total
                        + (failed > 0 ? " · " + failed + " fallidas" : ""));
            }

            @Override
            public void onFinished(boolean ok, String text, OfflineMaps.Region finished) {
                if (isFinishing() || isDestroyed()) return;
                dialog.dismiss();
                Toast.makeText(RouteActivity.this, text, Toast.LENGTH_LONG).show();
                if (ok) setStatus("Mapa de la ruta guardado · "
                        + OfflineMaps.formatBytes(finished.bytes), R.color.green);
            }
        });
    }

    private void setStatus(String text, int colorRes) {
        status.setText(text);
        status.setTextColor(getColor(colorRes));
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressWarnings("MissingPermission")
    private void startLocationUpdates() {
        if (!hasLocationPermission()) return;
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER,
                    1000, 0, this, Looper.getMainLooper());
        } catch (Exception ignored) {
        }
        try {
            locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER,
                    3000, 0, this, Looper.getMainLooper());
        } catch (Exception ignored) {
        }
    }

    private void stopLocation() {
        try {
            locationManager.removeUpdates(this);
        } catch (Exception ignored) {
        }
    }

    @SuppressWarnings("MissingPermission")
    private Location lastKnownLocation() {
        if (!hasLocationPermission()) return null;
        try {
            Location best = null;
            for (String provider : new String[]{LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER}) {
                Location l = locationManager.getLastKnownLocation(provider);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public void onLocationChanged(Location location) {
        if (waitingFix) {
            waitingFix = false;
            setFrom(location.getLatitude(), location.getLongitude(), "Mi ubicación");
            setTextSilently(fromInput, "Mi ubicación");
            if (!navMode) stopLocation();
            if (pendingNav) {
                pendingNav = false;
                startNavigation();
                return;
            }
            maybeCalculate();
        }
        if (navMode) updateNavigation(location);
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

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_LOCATION) return;
        if (!hasLocationPermission()) {
            setStatus("Sin permiso de ubicación no puedo usar el GPS", R.color.red);
            pendingNav = false;
            waitingFix = false;
            return;
        }
        if (pendingNav) {
            pendingNav = false;
            startNavigation();
        } else {
            useCurrentLocation();
        }
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            View focus = getCurrentFocus();
            if (imm != null && focus != null) {
                imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (navMode || waitingFix) startLocationUpdates();
    }

    @Override
    protected void onStop() {
        stopLocation();
        super.onStop();
    }

    @Override
    public void onBackPressed() {
        if (navMode) {
            confirmExitNavigation();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        stopLocation();
        if (voice != null) {
            voice.shutdownNow();
            voice = null;
        }
        super.onDestroy();
    }

    /** Texto corto con la calidad de la ruta calculada. */
    private static final class PlanSummary {
        static String quality(RoutePlan plan) {
            if (plan == null || plan.points.isEmpty()) return "";
            if (plan.steps.isEmpty()) return "sin indicaciones";
            return plan.steps.size() + " indicaciones";
        }
    }
}
