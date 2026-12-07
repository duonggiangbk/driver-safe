package com.example.driversafe.car;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.support.v4.media.MediaBrowserCompat;
import android.support.v4.media.MediaDescriptionCompat;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.Observer;
import androidx.media.MediaBrowserServiceCompat;

import com.example.driversafe.R;
import com.example.driversafe.domain.DrivingAlert;
import com.example.driversafe.domain.DrivingState;
import com.example.driversafe.service.DrivingService;
import com.example.driversafe.ui.HazardText;

import java.util.ArrayList;
import java.util.List;

/** Android Auto media-type integration: play = start monitoring, pause/stop = stop. */
public class DriverSafeMediaService extends MediaBrowserServiceCompat {
    private static final String ROOT_ID = "root";
    private static final String ITEM_TOGGLE = "toggle";
    private static final String ITEM_STATUS = "status";
    private static final long REFRESH_MS = 1_000;
    private static final long ALERT_FRESH_MS = 5_000;

    private MediaSessionCompat session;
    private long lastRefresh;
    private boolean lastRunning;
    private int lastAlertId = -1;

    private final Observer<DrivingState.Snapshot> stateObserver = s -> {
        long now = SystemClock.elapsedRealtime();
        boolean runningChanged = s.running != lastRunning;
        if (!runningChanged && now - lastRefresh < REFRESH_MS) return;
        lastRefresh = now;
        lastRunning = s.running;
        updateSession(s);
        notifyChildrenChanged(ROOT_ID);
    };

    private final Observer<DrivingAlert> alertObserver = a -> {
        if (a == null || a.id == lastAlertId || !a.isFresh(ALERT_FRESH_MS)) return;
        lastAlertId = a.id;
        currentAlert = a;
        lastRefresh = SystemClock.elapsedRealtime();
        updateSession(DrivingState.get());
    };

    @Nullable private DrivingAlert currentAlert;

    @Override
    public void onCreate() {
        super.onCreate();
        session = new MediaSessionCompat(this, "DriverSafe");
        session.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { start(); }
            @Override public void onPause() { stop(); }
            @Override public void onStop() { stop(); }
            @Override public void onPlayFromMediaId(String mediaId, Bundle extras) {
                if (ITEM_TOGGLE.equals(mediaId) && DrivingState.get().running) stop();
                else start();
            }
        });
        setSessionToken(session.getSessionToken());
        DrivingState.Snapshot s = DrivingState.get();
        lastRunning = s.running;
        updateSession(s);
        session.setActive(true);
        DrivingState.live().observeForever(stateObserver);
        DrivingAlert.live().observeForever(alertObserver);
    }

    @Override
    public void onDestroy() {
        DrivingState.live().removeObserver(stateObserver);
        DrivingAlert.live().removeObserver(alertObserver);
        session.setActive(false);
        session.release();
        super.onDestroy();
    }

    private void start() {
        DrivingService.start(this);
    }

    private void stop() {
        DrivingService.stop(this);
    }

    @Nullable
    @Override
    public BrowserRoot onGetRoot(@NonNull String clientPackageName, int clientUid,
                                 @Nullable Bundle rootHints) {
        return new BrowserRoot(ROOT_ID, null);
    }

    @Override
    public void onLoadChildren(@NonNull String parentId,
                               @NonNull Result<List<MediaBrowserCompat.MediaItem>> result) {
        List<MediaBrowserCompat.MediaItem> items = new ArrayList<>();
        if (ROOT_ID.equals(parentId)) {
            DrivingState.Snapshot s = DrivingState.get();
            items.add(playable(ITEM_TOGGLE,
                    getString(s.running ? R.string.action_stop : R.string.action_start),
                    getString(R.string.app_name)));
            items.add(playable(ITEM_STATUS, statusTitle(s), statusSubtitle(s)));
        }
        result.sendResult(items);
    }

    private MediaBrowserCompat.MediaItem playable(String id, String title, String subtitle) {
        MediaDescriptionCompat d = new MediaDescriptionCompat.Builder()
                .setMediaId(id)
                .setTitle(title)
                .setSubtitle(subtitle)
                .build();
        return new MediaBrowserCompat.MediaItem(d, MediaBrowserCompat.MediaItem.FLAG_PLAYABLE);
    }

    private void updateSession(DrivingState.Snapshot s) {
        int state = s.running ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_STOPPED;
        long actions = PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID
                | (s.running
                ? PlaybackStateCompat.ACTION_PAUSE | PlaybackStateCompat.ACTION_STOP
                : PlaybackStateCompat.ACTION_PLAY);
        session.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(state, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1f)
                .build());
        DrivingAlert alert = currentAlert != null && currentAlert.isFresh(ALERT_FRESH_MS)
                ? currentAlert : null;
        // Text is drawn inside the artwork (beside play/pause); keep host text blank so it
        // doesn't overlay the dashboard image.
        Bitmap art = AutoDashboardRenderer.render(this, s, alert, autoTitle(s), autoSubtitle(s));
        String title = " ";
        String subtitle = " ";
        session.setMetadata(new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, ITEM_STATUS)
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, subtitle)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, subtitle)
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, getString(R.string.app_name))
                .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
                .putBitmap(MediaMetadataCompat.METADATA_KEY_ART, art)
                .putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, art)
                .build());
    }

    private String autoTitle(DrivingState.Snapshot s) {
        if (!s.running) return getString(R.string.auto_idle);
        if (!s.hasFix) return getString(R.string.auto_waiting_gps);
        String limit = s.limitKmh > 0 ? String.valueOf(s.limitKmh) : "--";
        return getString(R.string.auto_speed_title, s.speedKmh, limit);
    }

    private String autoSubtitle(DrivingState.Snapshot s) {
        if (!s.running || !s.hasFix) return getString(R.string.app_name);
        StringBuilder b = new StringBuilder();
        if (s.nextHazard != null) {
            b.append(getString(R.string.auto_camera_dist, s.nextHazardDistanceM));
        } else {
            b.append(getString(R.string.no_hazard));
        }
        if (s.nextLimitKmh > 0) {
            b.append(" · ").append(getString(R.string.auto_sign_dist,
                    s.nextLimitKmh, s.nextLimitDistanceM));
        }
        return b.toString();
    }

    private String statusTitle(DrivingState.Snapshot s) {
        if (!s.running) return getString(R.string.status_idle);
        if (!s.hasFix) return getString(R.string.notif_waiting_gps);
        return getString(R.string.notif_speed, s.speedKmh);
    }

    private String statusSubtitle(DrivingState.Snapshot s) {
        if (!s.running || !s.hasFix) return getString(R.string.app_name);
        StringBuilder b = new StringBuilder(s.limitKmh > 0
                ? getString(R.string.limit_value, s.limitKmh)
                : getString(R.string.limit_unknown));
        if (s.minLimitKmh > 0) b.append(" · ").append(getString(R.string.min_limit_value, s.minLimitKmh));
        b.append(" · ").append(s.nextHazard != null
                ? getString(R.string.next_hazard, HazardText.label(this, s.nextHazard),
                        s.nextHazardDistanceM)
                : getString(R.string.no_hazard));
        return b.toString();
    }
}
