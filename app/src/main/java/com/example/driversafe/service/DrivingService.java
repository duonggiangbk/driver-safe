package com.example.driversafe.service;

import com.example.driversafe.R;
import com.example.driversafe.data.*;
import com.example.driversafe.domain.*;
import com.example.driversafe.service.*;
import com.example.driversafe.ui.*;
import com.example.driversafe.ui.main.*;
import com.example.driversafe.ui.settings.*;


import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.car.app.notification.CarAppExtender;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Foreground service: tracks GPS speed, announces hazards ahead and warns on over-speed. */
public class DrivingService extends Service implements LocationListener {
    private static final String TAG = "DrivingService";
    public static final String ACTION_START = "com.example.driversafe.START";
    public static final String ACTION_STOP = "com.example.driversafe.STOP";

    private static final String CHANNEL_ID = "driving";
    private static final int NOTIFICATION_ID = 1;
    private static final String ALERT_CHANNEL_ID = "alerts_v2";
    private static final int ALERT_NOTIFICATION_ID = 2;
    private static final long ALERT_TIMEOUT_MS = 8_000;
    private static final long FIX_TIMEOUT_MS = 10_000;
    private static final long OVERSPEED_REPEAT_MS = 15_000;
    private static final long BEEP_REPEAT_MS = 3_000;
    private static final float PASSED_SIGN_M = 40f;
    private static final int RESIDENTIAL_LIMIT_KMH = 50;
    private static final float MOVING_KMH = 5f;
    private static final long UNDERSPEED_REPEAT_MS = 15_000;
    private static final long OSM_RETRY_MS = 60_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private OsmDataSource osm;
    private int currentTileX = Integer.MIN_VALUE;
    private int currentTileY = Integer.MIN_VALUE;
    private volatile boolean osmLoadFailed;
    private long lastOsmAttempt;
    private int[] roadLimits = {0, 0};
    private long lastUnderspeedVoice;
    private final Set<String> announced = new HashSet<>();
    private final float[] distance = new float[1];

    private Prefs prefs;
    private HazardRepository repository;
    private LocationManager locationManager;
    private TextToSpeech tts;
    private boolean ttsReady;
    private ToneGenerator tone;

    private boolean running;
    private long lastFixElapsed;
    private Location lastLocation;
    private int signLimitKmh;
    private int residentialLimitKmh;
    private long lastOverspeedVoice;
    private long lastBeep;
    private long drivingMillis;
    private long lastRestReminderMillis;
    private int lastNotifiedSpeed = -1;

    public static void start(Context context) {
        Intent i = new Intent(context, DrivingService.class).setAction(ACTION_START);
        ContextCompat.startForegroundService(context, i);
    }

    public static void stop(Context context) {
        context.startService(new Intent(context, DrivingService.class).setAction(ACTION_STOP));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        repository = new HazardRepository(this);
        osm = new OsmDataSource(this);
        locationManager = getSystemService(LocationManager.class);
        createChannel();
        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) return;
            int r = tts.setLanguage(new Locale("vi", "VN"));
            ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED;
            if (!ttsReady) Log.w(TAG, "Vietnamese TTS voice not available");
        });
        try {
            tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90);
        } catch (RuntimeException e) {
            Log.w(TAG, "ToneGenerator unavailable", e);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            stopDriving();
            return START_NOT_STICKY;
        }
        if (!running) startDriving();
        return START_STICKY;
    }

    private void startDriving() {
        Notification n = buildNotification(getString(R.string.notif_waiting_gps));
        try {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } catch (RuntimeException e) {
            Log.e(TAG, "Cannot start foreground service", e);
            stopSelf();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            stopDriving();
            return;
        }
        running = true;
        announced.clear();
        signLimitKmh = 0;
        residentialLimitKmh = 0;
        drivingMillis = 0;
        lastRestReminderMillis = 0;
        lastLocation = null;
        lastFixElapsed = 0;
        currentTileX = Integer.MIN_VALUE;
        currentTileY = Integer.MIN_VALUE;
        roadLimits = new int[]{0, 0};
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper());
        } catch (SecurityException | IllegalArgumentException e) {
            Log.e(TAG, "GPS updates unavailable", e);
        }
        handler.post(watchdog);
        if ((prefs.overlay() || prefs.alertPopup()) && Settings.canDrawOverlays(this)) {
            startService(new Intent(this, OverlayService.class));
        }
        publish(false, 0, 0, 0, false, false, null, 0);
    }

    private void stopDriving() {
        running = false;
        handler.removeCallbacks(watchdog);
        locationManager.removeUpdates(this);
        stopService(new Intent(this, OverlayService.class));
        DrivingState.reset();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            if (lastFixElapsed != 0 && SystemClock.elapsedRealtime() - lastFixElapsed > FIX_TIMEOUT_MS) {
                publish(false, 0, currentLimit(null), roadLimits[1], false, false, null, 0);
                updateNotification(getString(R.string.notif_waiting_gps));
                lastNotifiedSpeed = -1;
            }
            handler.postDelayed(this, 2000);
        }
    };

    @Override
    public void onLocationChanged(@NonNull Location location) {
        if (!running) return;
        long now = SystemClock.elapsedRealtime();
        int speedKmh = location.hasSpeed() ? Math.round(location.getSpeed() * 3.6f) : 0;
        if (lastFixElapsed != 0 && speedKmh >= MOVING_KMH) {
            drivingMillis += Math.min(now - lastFixElapsed, 5000);
        }
        lastFixElapsed = now;
        lastLocation = location;
        maybeLoadOsm(location, now);
        roadLimits = repository.roadLimitsAt(location);

        Hazard next = repository.nearestAhead(location, prefs.warnDistanceM(), distance);
        float nextDist = next != null ? distance[0] : 0;
        if (next != null) {
            if (nextDist <= PASSED_SIGN_M) applySign(next);
            if (!announced.contains(next.id)) {
                announced.add(next.id);
                String text = HazardText.announcement(this, next, nextDist);
                speak(text, next.id);
                postAlert(HazardText.label(this, next), text,
                        next.type == Hazard.Type.CAMERA ? DrivingAlert.Level.CRITICAL : DrivingAlert.Level.WARNING);
            }
        }
        forgetFarHazards(location);

        int limit = currentLimit(next);
        boolean over = limit > 0 && speedKmh > limit + prefs.toleranceKmh();
        if (over) warnOverspeed(limit, now);
        int minLimit = roadLimits[1];
        boolean under = !over && minLimit > 0 && speedKmh >= MOVING_KMH && speedKmh < minLimit;
        if (under && now - lastUnderspeedVoice > UNDERSPEED_REPEAT_MS) {
            lastUnderspeedVoice = now;
            String text = getString(R.string.announce_underspeed, minLimit);
            speak(text, "underspeed");
            postAlert(getString(R.string.alert_underspeed_title), text, DrivingAlert.Level.WARNING);
        }

        checkRest();
        publish(true, speedKmh, limit, minLimit, over, under, next, Math.round(nextDist));
        if (speedKmh != lastNotifiedSpeed) {
            lastNotifiedSpeed = speedKmh;
            String text = limit > 0
                    ? getString(R.string.notif_speed_limit, speedKmh, limit)
                    : getString(R.string.notif_speed, speedKmh);
            updateNotification(text);
        }
    }

    /**
     * Loads OpenStreetMap cameras and road speed limits for the 3x3 tiles around the driver in the
     * background whenever the driver enters a new tile (cached tiles work offline).
     */
    private void maybeLoadOsm(Location here, long now) {
        if (!prefs.osmDownload()) return;
        int tx = OsmDataSource.tileX(here.getLongitude());
        int ty = OsmDataSource.tileY(here.getLatitude());
        boolean moved = tx != currentTileX || ty != currentTileY;
        boolean retry = osmLoadFailed && now - lastOsmAttempt > OSM_RETRY_MS;
        if (!moved && !retry) return;
        currentTileX = tx;
        currentTileY = ty;
        lastOsmAttempt = now;
        osmLoadFailed = false;
        executor.execute(() -> {
            Map<String, Hazard> hazards = new LinkedHashMap<>();
            List<RoadSegment> roads = new ArrayList<>();
            boolean failed = false;
            // Center tile first so nearby data is available as soon as possible.
            int[][] order = {{0, 0}, {-1, -1}, {0, -1}, {1, -1}, {-1, 0}, {1, 0}, {-1, 1}, {0, 1}, {1, 1}};
            for (int i = 0; i < order.length; i++) {
                if (Thread.currentThread().isInterrupted()) return;
                OsmDataSource.Result r = osm.loadTile(tx + order[i][0], ty + order[i][1], true);
                if (r == null) {
                    failed = true;
                } else {
                    for (Hazard h : r.hazards) hazards.put(h.id, h);
                    roads.addAll(r.segments);
                }
                if (i == 0 || i == order.length - 1) {
                    List<Hazard> hz = new ArrayList<>(hazards.values());
                    List<RoadSegment> rd = new ArrayList<>(roads);
                    handler.post(() -> {
                        if (running && currentTileX == tx && currentTileY == ty) repository.setOsm(hz, rd);
                    });
                }
            }
            osmLoadFailed = failed;
        });
    }

    /** Applies a sign once the driver has reached it. */
    private void applySign(Hazard h) {
        switch (h.type) {
            case SPEED_LIMIT:
                signLimitKmh = h.limitKmh;
                break;
            case RESIDENTIAL_START:
                residentialLimitKmh = h.limitKmh > 0 ? h.limitKmh : RESIDENTIAL_LIMIT_KMH;
                break;
            case RESIDENTIAL_END:
                residentialLimitKmh = 0;
                break;
            default:
                break;
        }
    }

    /** The strictest applicable limit: posted sign, residential zone, or a camera being approached. */
    private int currentLimit(@Nullable Hazard next) {
        int limit = signLimitKmh;
        if (residentialLimitKmh > 0) limit = limit > 0 ? Math.min(limit, residentialLimitKmh) : residentialLimitKmh;
        if (next != null && next.type == Hazard.Type.CAMERA && next.limitKmh > 0) {
            limit = limit > 0 ? Math.min(limit, next.limitKmh) : next.limitKmh;
        }
        // A posted sign the driver has passed takes priority; otherwise use the mapped road limit.
        if (signLimitKmh == 0 && roadLimits[0] > 0) {
            limit = limit > 0 ? Math.min(limit, roadLimits[0]) : roadLimits[0];
        }
        return limit;
    }

    /** Lets a hazard be announced again once the driver has moved well away from it. */
    private void forgetFarHazards(Location here) {
        if (announced.isEmpty()) return;
        float forgetM = prefs.warnDistanceM() * 2f + 200f;
        float[] r = new float[1];
        announced.removeIf(id -> {
            for (Hazard h : repository.all()) {
                if (!h.id.equals(id)) continue;
                Location.distanceBetween(here.getLatitude(), here.getLongitude(), h.lat, h.lon, r);
                return r[0] > forgetM;
            }
            return true;
        });
    }

    private void warnOverspeed(int limit, long now) {
        if (prefs.overspeedBeep() && tone != null && now - lastBeep > BEEP_REPEAT_MS) {
            lastBeep = now;
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 400);
        }
        if (now - lastOverspeedVoice > OVERSPEED_REPEAT_MS) {
            lastOverspeedVoice = now;
            String text = getString(R.string.announce_overspeed, limit);
            speak(text, "overspeed");
            postAlert(getString(R.string.alert_overspeed_title), text, DrivingAlert.Level.CRITICAL);
        }
    }

    private void checkRest() {
        long restMs = prefs.restMinutes() * 60_000L;
        if (restMs <= 0) return;
        if (drivingMillis - lastRestReminderMillis >= restMs) {
            lastRestReminderMillis = drivingMillis;
            String text = getString(R.string.announce_rest, prefs.restMinutes());
            speak(text, "rest");
            postAlert(getString(R.string.alert_rest_title), text, DrivingAlert.Level.WARNING);
        }
    }

    /**
     * Raises an alert on every surface: the over-app popup (OverlayService), the Android Auto
     * screen (DrivingScreen) and a heads-up notification, which Android Auto mirrors on the car
     * display through {@link CarAppExtender}.
     */
    private void postAlert(String title, String text, DrivingAlert.Level level) {
        DrivingAlert.post(title, text, level);
        boolean automotive = getPackageManager().hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE);
        boolean popupShown = prefs.alertPopup() && Settings.canDrawOverlays(this);
        if (automotive && popupShown) return;
        try {
            PendingIntent open = PendingIntent.getActivity(this, 2,
                    new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = new NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_driving)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(false)
                    .setTimeoutAfter(ALERT_TIMEOUT_MS)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
                    .extend(new CarAppExtender.Builder()
                            .setImportance(NotificationManager.IMPORTANCE_HIGH)
                            .setContentTitle(title)
                            .setContentText(text)
                            .setSmallIcon(R.drawable.ic_stat_driving)
                            .setContentIntent(open)
                            .build())
                    .build();
            getSystemService(NotificationManager.class).notify(ALERT_NOTIFICATION_ID, n);
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot post alert notification", e);
        }
    }

    private void speak(String text, String utteranceId) {
        if (!prefs.voice() || tts == null || !ttsReady) return;
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, utteranceId);
    }

    private void publish(boolean hasFix, int speed, int limit, int minLimit, boolean over, boolean under,
                         Hazard next, int nextDist) {
        DrivingState.publish(new DrivingState.Snapshot(running, hasFix, speed, limit, over, next, nextDist,
                drivingMillis, minLimit, under));
    }

    private void createChannel() {
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID, getString(R.string.channel_driving),
                NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        NotificationChannel alerts = new NotificationChannel(ALERT_CHANNEL_ID, getString(R.string.channel_alerts),
                NotificationManager.IMPORTANCE_HIGH);
        alerts.setSound(null, null);
        alerts.setShowBadge(false);
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(ch);
        nm.createNotificationChannel(alerts);
    }

    private Notification buildNotification(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, DrivingService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_driving)
                .setContentTitle(getString(R.string.notif_title))
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
                .addAction(R.drawable.ic_stop, getString(R.string.action_stop), stop)
                .build();
    }

    private void updateNotification(String text) {
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, buildNotification(text));
    }

    @Override
    public void onProviderDisabled(@NonNull String provider) {
        if (running) {
            publish(false, 0, currentLimit(null), roadLimits[1], false, false, null, 0);
            updateNotification(getString(R.string.notif_gps_off));
        }
    }

    @Override
    public void onProviderEnabled(@NonNull String provider) {}

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        locationManager.removeUpdates(this);
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (tone != null) tone.release();
        DrivingState.reset();
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) { return null; }
}
