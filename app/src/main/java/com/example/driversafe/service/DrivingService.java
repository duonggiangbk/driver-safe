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
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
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
    /** Debug builds only: drive a fake GPS route. Extras: route="lat,lng;lat,lng;..." or lat/lng/bearing/dist, speed (km/h). */
    public static final String ACTION_SIM_START = "com.example.driversafe.SIM_START";
    /** Debug builds only: change simulated speed. Extra: speed (km/h). */
    public static final String ACTION_SIM_SPEED = "com.example.driversafe.SIM_SPEED";
    /** Debug builds only: stop simulation and resume real GPS. */
    public static final String ACTION_SIM_STOP = "com.example.driversafe.SIM_STOP";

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
    private static final long LOOKAHEAD_MS = 2_000;
    private static final float CAMERA_NEAR_M = 150f;
    /** Consecutive fixes that must agree before a hazard / next-limit / overspeed is announced. */
    private static final int CONFIRM_FIXES = 2;
    /** Consecutive "no limit change ahead" readings before the next-limit announcement is re-armed. */
    private static final int NEXT_LIMIT_CLEAR_FIXES = 3;
    /** Releases audio focus even if the TTS engine never reports the end of an utterance. */
    private static final long SPEECH_TIMEOUT_MS = 20_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AnnouncementQueue announcer = new AnnouncementQueue(handler, this::deliverAnnouncement);
    private final Runnable speechTimeout = this::onUtteranceFinished;
    /** Nearest hazard ahead at the latest fix and how many consecutive fixes have agreed on it. */
    @Nullable private String currentHazardId;
    private int currentHazardCount;
    private int pendingNextLimit;
    private int pendingNextLimitCount;
    private int zeroNextLimitCount;
    private int overspeedCount;
    private int lastSpeedKmh;
    private int lastLimitKmh;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** Speed limit of the matched navbridge road segment (0 = unknown). */
    private int lastRoadLimit;
    @Nullable private String streetName;
    private long lastUnderspeedVoice;
    private final Set<String> announced = new HashSet<>();
    /** Cameras that already got the short-range ("within 150 m") reminder. */
    private final Set<String> nearAnnounced = new HashSet<>();
    private final float[] distance = new float[1];
    private final float[] lookaheadDist = new float[1];
    private int nextLimitKmh;
    private int nextLimitDistM;
    private long lastLookahead;
    private int lastAnnouncedNextLimit;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;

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
    private GpsSimulator simulator;
    @Nullable private BroadcastReceiver simReceiver;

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
        locationManager = getSystemService(LocationManager.class);
        createChannel();
        audioManager = getSystemService(AudioManager.class);
        AudioAttributes speech = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(speech)
                .build();
        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) return;
            // Navigation-guidance usage routes speech to the car speakers over Android Auto and ducks music.
            tts.setAudioAttributes(speech);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { handler.post(DrivingService.this::onUtteranceFinished); }
                @Override public void onError(String id) { handler.post(DrivingService.this::onUtteranceFinished); }
                @Override public void onStop(String id, boolean interrupted) {
                    handler.post(DrivingService.this::onUtteranceFinished);
                }
            });
            int r = tts.setLanguage(new Locale("vi", "VN"));
            ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED;
            if (!ttsReady) Log.w(TAG, "Vietnamese TTS voice not available");
        });
        try {
            tone = new ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90);
        } catch (RuntimeException e) {
            Log.w(TAG, "ToneGenerator unavailable", e);
        }
        simulator = new GpsSimulator(handler, this::onLocationChanged, () -> {
            if (running) requestGpsUpdates();
        });
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            simReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    handleSimulation(intent);
                }
            };
            IntentFilter filter = new IntentFilter();
            filter.addAction(ACTION_SIM_START);
            filter.addAction(ACTION_SIM_SPEED);
            filter.addAction(ACTION_SIM_STOP);
            ContextCompat.registerReceiver(this, simReceiver, filter, ContextCompat.RECEIVER_EXPORTED);
        }
    }

    private void handleSimulation(Intent intent) {
        String action = intent.getAction();
        if (ACTION_SIM_STOP.equals(action)) {
            boolean wasActive = simulator.isActive();
            simulator.stop();
            if (wasActive && running) requestGpsUpdates();
            return;
        }
        float speed = parseFloat(intent.getStringExtra("speed"), 60f);
        if (ACTION_SIM_SPEED.equals(action)) {
            simulator.setSpeed(speed);
            return;
        }
        if (!running) {
            Log.w(TAG, "SIM_START ignored: driving not started");
            return;
        }
        List<double[]> route = new ArrayList<>();
        String spec = intent.getStringExtra("route");
        if (spec != null) {
            for (String pair : spec.split(";")) {
                String[] p = pair.trim().split(",");
                if (p.length == 2) {
                    double lat = parseDouble(p[0]), lng = parseDouble(p[1]);
                    if (!Double.isNaN(lat) && !Double.isNaN(lng)) route.add(new double[]{lat, lng});
                }
            }
        } else {
            double lat = parseDouble(intent.getStringExtra("lat"));
            double lng = parseDouble(intent.getStringExtra("lng"));
            if (!Double.isNaN(lat) && !Double.isNaN(lng)) {
                double bearing = parseFloat(intent.getStringExtra("bearing"), 0f);
                double dist = parseFloat(intent.getStringExtra("dist"), 2000f);
                route.add(new double[]{lat, lng});
                route.add(GpsSimulator.destination(lat, lng, bearing, dist));
            }
        }
        if (route.size() < 2) {
            Log.w(TAG, "SIM_START needs route=\"lat,lng;lat,lng\" or lat/lng/bearing");
            return;
        }
        locationManager.removeUpdates(this);
        simulator.start(route, speed);
    }

    private static float parseFloat(@Nullable String s, float fallback) {
        double v = parseDouble(s);
        return Double.isNaN(v) ? fallback : (float) v;
    }

    private static double parseDouble(@Nullable String s) {
        if (s == null) return Double.NaN;
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private void requestGpsUpdates() {
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper());
        } catch (SecurityException | IllegalArgumentException e) {
            Log.e(TAG, "GPS updates unavailable", e);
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
        announcer.clear();
        handler.removeCallbacks(speechTimeout);
        abandonFocus();
        currentHazardId = null;
        currentHazardCount = 0;
        pendingNextLimit = 0;
        pendingNextLimitCount = 0;
        zeroNextLimitCount = 0;
        overspeedCount = 0;
        announced.clear();
        nearAnnounced.clear();
        nextLimitKmh = 0;
        nextLimitDistM = 0;
        lastLookahead = 0;
        lastAnnouncedNextLimit = 0;
        signLimitKmh = 0;
        residentialLimitKmh = 0;
        drivingMillis = 0;
        lastRestReminderMillis = 0;
        lastLocation = null;
        lastFixElapsed = 0;
        lastRoadLimit = 0;
        streetName = null;
        requestGpsUpdates();
        handler.post(watchdog);
        if ((prefs.overlay() || prefs.alertPopup()) && Settings.canDrawOverlays(this)) {
            startService(new Intent(this, OverlayService.class));
        }
        publish(false, 0, 0, 0, false, false, null, 0);
    }

    private void stopDriving() {
        running = false;
        simulator.stop();
        handler.removeCallbacks(watchdog);
        stopSpeech();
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
                publish(false, 0, currentLimit(null), 0, false, false, null, 0);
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
        int speedKmh = location.hasSpeed()
                ? Math.round(location.getSpeed() * 3.6f)
                : derivedSpeedKmh(lastLocation, location);
        if (lastFixElapsed != 0 && speedKmh >= MOVING_KMH) {
            drivingMillis += Math.min(now - lastFixElapsed, 5000);
        }
        lastFixElapsed = now;
        lastLocation = location;
        WazeSegmentSource.Match road = repository.roadAt(location, lastRoadLimit);
        lastRoadLimit = road != null ? road.limitKmh : 0;
        streetName = road != null ? road.street : null;

        Hazard next = repository.nearestAhead(location, prefs.warnDistanceM(), distance);
        float nextDist = next != null ? distance[0] : 0;
        if (next != null && next.id.equals(currentHazardId)) {
            currentHazardCount++;
        } else {
            currentHazardId = next != null ? next.id : null;
            currentHazardCount = next != null ? 1 : 0;
        }
        if (next != null) {
            if (nextDist <= PASSED_SIGN_M) applySign(next);
            if (currentHazardCount >= CONFIRM_FIXES) announceHazard(next, nextDist);
        }
        forgetFarHazards(location);

        int limit = currentLimit(next);
        lookAheadLimit(location, limit, now);
        boolean over = limit > 0 && speedKmh > limit + prefs.toleranceKmh();
        lastSpeedKmh = speedKmh;
        lastLimitKmh = limit;
        if (over) {
            overspeedCount++;
            warnOverspeed(limit, now);
        } else {
            overspeedCount = 0;
        }
        int minLimit = 0;
        boolean under = !over && minLimit > 0 && speedKmh >= MOVING_KMH && speedKmh < minLimit;
        if (under && now - lastUnderspeedVoice > UNDERSPEED_REPEAT_MS) {
            lastUnderspeedVoice = now;
            String text = getString(R.string.announce_underspeed, minLimit);
            String title = getString(R.string.alert_underspeed_title);
            announcer.offer("underspeed", 1, 10_000,
                    () -> new AnnouncementQueue.Message(title, text, DrivingAlert.Level.WARNING,
                            prefs.voiceOverspeed()), null);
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


    /** Finds the next speed-limit change along the heading and announces it once. */
    /** Speed from distance/time between consecutive fixes, for providers that report no speed. */
    private static int derivedSpeedKmh(@Nullable Location prev, Location cur) {
        if (prev == null) return 0;
        long dtNanos = cur.getElapsedRealtimeNanos() - prev.getElapsedRealtimeNanos();
        if (dtNanos < 500_000_000L || dtNanos > 10_000_000_000L) return 0;
        float kmh = prev.distanceTo(cur) / (dtNanos / 1e9f) * 3.6f;
        return kmh > 300f ? 0 : Math.round(kmh);
    }

    private void lookAheadLimit(Location location, int limit, long now) {
        if (now - lastLookahead < LOOKAHEAD_MS) return;
        lastLookahead = now;
        int nl = repository.nextLimitChange(location, limit, lookaheadDist);
        if (nl <= 0) {
            nextLimitKmh = 0;
            nextLimitDistM = 0;
            pendingNextLimit = 0;
            pendingNextLimitCount = 0;
            // Only forget the last announcement after several empty lookups, so a flickering
            // lookup does not re-announce the same upcoming limit.
            if (++zeroNextLimitCount >= NEXT_LIMIT_CLEAR_FIXES) lastAnnouncedNextLimit = 0;
            return;
        }
        zeroNextLimitCount = 0;
        nextLimitKmh = nl;
        nextLimitDistM = Math.round(lookaheadDist[0]);
        if (nl == pendingNextLimit) {
            pendingNextLimitCount++;
        } else {
            pendingNextLimit = nl;
            pendingNextLimitCount = 1;
        }
        if (pendingNextLimitCount >= CONFIRM_FIXES && nl != lastAnnouncedNextLimit) {
            lastAnnouncedNextLimit = nl;
            String title = getString(R.string.alert_next_limit_title, nl);
            announcer.offer("nextlimit", 1, 10_000, () -> {
                if (nextLimitKmh != nl || nextLimitDistM <= 0) return null;
                String text = getString(R.string.announce_next_limit, nl,
                        Math.round(nextLimitDistM / 10f) * 10);
                return new AnnouncementQueue.Message(title, text, DrivingAlert.Level.WARNING,
                        prefs.voiceSpeedLimit());
            }, () -> {
                if (lastAnnouncedNextLimit == nl) lastAnnouncedNextLimit = 0;
            });
        }
    }

    /**
     * Queues the announcement for a confirmed hazard ahead. The text is rebuilt from the latest fix
     * when it is actually spoken, and dropped if the hazard is no longer ahead or already passed.
     */
    private void announceHazard(Hazard next, float nextDist) {
        String id = next.id;
        boolean camera = next.type == Hazard.Type.CAMERA;
        String title = HazardText.label(this, next);
        if (!announced.contains(id)) {
            announced.add(id);
            if (nextDist <= CAMERA_NEAR_M) nearAnnounced.add(id);
            announcer.offer(id, camera ? 2 : 1, 15_000, () -> {
                float d = distanceToCurrent(next);
                if (d <= PASSED_SIGN_M) return null;
                return new AnnouncementQueue.Message(title, HazardText.announcement(this, next, d),
                        camera ? DrivingAlert.Level.CRITICAL : DrivingAlert.Level.WARNING,
                        camera ? prefs.voiceCamera() : prefs.voiceHazard());
            }, () -> {
                announced.remove(id);
                nearAnnounced.remove(id);
            });
        } else if (camera && nextDist <= CAMERA_NEAR_M && nextDist > PASSED_SIGN_M
                && !nearAnnounced.contains(id) && !announcer.isPending(id)) {
            nearAnnounced.add(id);
            announcer.offer(id + "#near", 2, 8_000, () -> {
                float d = distanceToCurrent(next);
                if (d <= PASSED_SIGN_M || d > CAMERA_NEAR_M) return null;
                int rounded = Math.round(d / 10f) * 10;
                String text = next.limitKmh > 0
                        ? getString(R.string.announce_camera_near, rounded, next.limitKmh)
                        : getString(R.string.announce_camera_near_nolimit, rounded);
                return new AnnouncementQueue.Message(title, text, DrivingAlert.Level.CRITICAL,
                        prefs.voiceCamera());
            }, () -> nearAnnounced.remove(id));
        }
    }

    /** Distance from the latest fix to a hazard, or -1 if it is no longer the hazard ahead. */
    private float distanceToCurrent(Hazard h) {
        Location here = lastLocation;
        if (!running || here == null || !h.id.equals(currentHazardId)) return -1f;
        float[] r = new float[1];
        Location.distanceBetween(here.getLatitude(), here.getLongitude(), h.lat, h.lon, r);
        return r[0];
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
        if (signLimitKmh == 0 && lastRoadLimit > 0) {
            limit = limit > 0 ? Math.min(limit, lastRoadLimit) : lastRoadLimit;
        }
        return limit;
    }

    /** Lets a hazard be announced again once the driver has moved well away from it. */
    private void forgetFarHazards(Location here) {
        if (announced.isEmpty()) return;
        float forgetM = prefs.warnDistanceM() * 2f + 200f;
        float[] r = new float[1];
        announced.removeIf(id -> {
            Hazard h = repository.findById(id);
            if (h == null) return true;
            Location.distanceBetween(here.getLatitude(), here.getLongitude(), h.lat, h.lon, r);
            return r[0] > forgetM;
        });
        nearAnnounced.retainAll(announced);
    }

    private void warnOverspeed(int limit, long now) {
        if (prefs.overspeedBeep() && tone != null && now - lastBeep > BEEP_REPEAT_MS) {
            lastBeep = now;
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 400);
        }
        if (overspeedCount >= CONFIRM_FIXES && now - lastOverspeedVoice > OVERSPEED_REPEAT_MS) {
            lastOverspeedVoice = now;
            String title = getString(R.string.alert_overspeed_title);
            announcer.offer("overspeed", 2, 6_000, () -> {
                // Re-check at speaking time: the driver may already have slowed down.
                if (!running || lastLimitKmh <= 0
                        || lastSpeedKmh <= lastLimitKmh + prefs.toleranceKmh()) return null;
                return new AnnouncementQueue.Message(title,
                        getString(R.string.announce_overspeed, lastLimitKmh), DrivingAlert.Level.CRITICAL,
                        prefs.voiceOverspeed());
            }, null);
        }
    }

    private void checkRest() {
        long restMs = prefs.restMinutes() * 60_000L;
        if (restMs <= 0) return;
        if (drivingMillis - lastRestReminderMillis >= restMs) {
            lastRestReminderMillis = drivingMillis;
            String text = getString(R.string.announce_rest, prefs.restMinutes());
            String title = getString(R.string.alert_rest_title);
            announcer.offer("rest", 0, 60_000,
                    () -> new AnnouncementQueue.Message(title, text, DrivingAlert.Level.WARNING,
                            prefs.voiceRest()), null);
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
                    .setSilent(popupShown || OverlayService.appVisible())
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

    /**
     * Shows the alert and speaks it. Returns true while speech is in progress; the queue then
     * waits for {@link #onUtteranceFinished()} before starting its 5 s gap.
     */
    private boolean deliverAnnouncement(String key, AnnouncementQueue.Message m) {
        postAlert(m.title, m.text, m.level);
        if (!m.speak || !prefs.voice() || tts == null || !ttsReady) return false;
        if (audioManager != null && focusRequest != null) audioManager.requestAudioFocus(focusRequest);
        int result = tts.speak(m.text, TextToSpeech.QUEUE_FLUSH, null, key);
        if (result == TextToSpeech.SUCCESS) {
            handler.removeCallbacks(speechTimeout);
            handler.postDelayed(speechTimeout, SPEECH_TIMEOUT_MS);
            return true;
        }
        abandonFocus();
        return false;
    }

    /** Runs on the main thread when an utterance ends (done, error, stopped or timed out). */
    private void onUtteranceFinished() {
        handler.removeCallbacks(speechTimeout);
        abandonFocus();
        announcer.onSpeechFinished();
    }

    /** Releases the ducking focus so other apps' media returns to full volume. */
    private void abandonFocus() {
        if (audioManager != null && focusRequest != null) {
            audioManager.abandonAudioFocusRequest(focusRequest);
        }
    }

    private void stopSpeech() {
        announcer.clear();
        handler.removeCallbacks(speechTimeout);
        if (tts != null) tts.stop();
        abandonFocus();
    }

    private void publish(boolean hasFix, int speed, int limit, int minLimit, boolean over, boolean under,
                         Hazard next, int nextDist) {
        boolean showNext = hasFix && nextLimitKmh > 0;
        DrivingState.publish(new DrivingState.Snapshot(running, hasFix, speed, limit, over, next, nextDist,
                drivingMillis, minLimit, under, streetName,
                showNext ? nextLimitKmh : 0, showNext ? nextLimitDistM : 0));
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
            publish(false, 0, currentLimit(null), 0, false, false, null, 0);
            updateNotification(getString(R.string.notif_gps_off));
        }
    }

    @Override
    public void onProviderEnabled(@NonNull String provider) {}

    @Override
    public void onDestroy() {
        running = false;
        simulator.stop();
        if (simReceiver != null) {
            unregisterReceiver(simReceiver);
            simReceiver = null;
        }
        stopSpeech();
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
