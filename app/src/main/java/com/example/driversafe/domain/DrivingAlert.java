package com.example.driversafe.domain;

import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

/** One-shot driving warning (camera ahead, over-speed, ...) shown as a dialog over other apps. */
public final class DrivingAlert {
    public enum Level { WARNING, CRITICAL }

    private static final MutableLiveData<DrivingAlert> LIVE = new MutableLiveData<>();
    private static int nextId = 1;

    public final int id;
    public final String title;
    public final String text;
    public final Level level;
    public final long createdElapsed;

    private DrivingAlert(int id, String title, String text, Level level) {
        this.id = id;
        this.title = title;
        this.text = text;
        this.level = level;
        this.createdElapsed = SystemClock.elapsedRealtime();
    }

    public static LiveData<DrivingAlert> live() { return LIVE; }

    /** Must be called on the main thread. */
    @NonNull
    public static DrivingAlert post(String title, String text, Level level) {
        DrivingAlert a = new DrivingAlert(nextId++, title, text, level);
        LIVE.setValue(a);
        return a;
    }

    /** Whether a late observer should still show this alert. */
    public boolean isFresh(long maxAgeMs) {
        return SystemClock.elapsedRealtime() - createdElapsed <= maxAgeMs;
    }
}
