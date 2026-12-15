package com.example.driversafe.service;

import android.os.Handler;
import android.os.SystemClock;

import androidx.annotation.Nullable;

import com.example.driversafe.domain.DrivingAlert;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Serialises voice announcements on the main thread: at most one is spoken at a time, consecutive
 * announcements are at least {@link #MIN_GAP_MS} apart, and every announcement is re-validated
 * against the current driving state right before it is delivered, so stale or wrong messages are
 * dropped instead of being read out late.
 */
final class AnnouncementQueue {
    static final long MIN_GAP_MS = 5_000;

    static final class Message {
        final String title;
        final String text;
        final DrivingAlert.Level level;
        /** False when the user muted voice for this alert type; the popup is still shown. */
        final boolean speak;

        Message(String title, String text, DrivingAlert.Level level) {
            this(title, text, level, true);
        }

        Message(String title, String text, DrivingAlert.Level level, boolean speak) {
            this.title = title;
            this.text = text;
            this.level = level;
            this.speak = speak;
        }
    }

    /** Rebuilds the message from the current state; null when it is no longer valid. */
    interface Resolver {
        @Nullable Message resolve();
    }

    interface Output {
        /**
         * Shows and speaks {@code m}. Returns true when speech started; {@link #onSpeechFinished()}
         * must then be called once it ends.
         */
        boolean deliver(String key, Message m);
    }

    private static final class Entry {
        final String key;
        final int priority;
        final long expiresAt;
        final long seq;
        final Resolver resolver;
        @Nullable final Runnable onDrop;

        Entry(String key, int priority, long expiresAt, long seq, Resolver resolver, @Nullable Runnable onDrop) {
            this.key = key;
            this.priority = priority;
            this.expiresAt = expiresAt;
            this.seq = seq;
            this.resolver = resolver;
            this.onDrop = onDrop;
        }
    }

    private final Handler handler;
    private final Output output;
    private final Map<String, Entry> pending = new LinkedHashMap<>();
    private final Runnable drainRunnable = this::drain;
    private boolean busy;
    private long readyAt;
    private long seq;

    AnnouncementQueue(Handler handler, Output output) {
        this.handler = handler;
        this.output = output;
    }

    /**
     * Queues (or replaces) the announcement for {@code key}. Higher priority goes first; it is
     * discarded, running {@code onDrop}, if it cannot be delivered within {@code ttlMs} or its
     * resolver rejects it.
     */
    void offer(String key, int priority, long ttlMs, Resolver resolver, @Nullable Runnable onDrop) {
        Entry old = pending.remove(key);
        if (old != null && old.onDrop != null) old.onDrop.run();
        pending.put(key, new Entry(key, priority, SystemClock.elapsedRealtime() + ttlMs, seq++, resolver, onDrop));
        drain();
    }

    boolean isPending(String key) {
        return pending.containsKey(key);
    }

    /** Forgets everything queued (without drop callbacks) and the pacing state. */
    void clear() {
        pending.clear();
        handler.removeCallbacks(drainRunnable);
        busy = false;
        readyAt = 0;
    }

    /** Called on the main thread when the current utterance has finished, failed or was stopped. */
    void onSpeechFinished() {
        if (!busy) return;
        busy = false;
        readyAt = SystemClock.elapsedRealtime() + MIN_GAP_MS;
        drain();
    }

    private void drain() {
        handler.removeCallbacks(drainRunnable);
        if (busy || pending.isEmpty()) return;
        long now = SystemClock.elapsedRealtime();
        if (now < readyAt) {
            handler.postDelayed(drainRunnable, readyAt - now);
            return;
        }
        while (!pending.isEmpty()) {
            Entry e = null;
            for (Entry c : pending.values()) {
                if (e == null || c.priority > e.priority || (c.priority == e.priority && c.seq < e.seq)) e = c;
            }
            pending.remove(e.key);
            Message m = now > e.expiresAt ? null : e.resolver.resolve();
            if (m == null) {
                if (e.onDrop != null) e.onDrop.run();
                continue;
            }
            if (output.deliver(e.key, m)) {
                busy = true;
            } else {
                readyAt = now + MIN_GAP_MS;
                if (!pending.isEmpty()) handler.postDelayed(drainRunnable, MIN_GAP_MS);
            }
            return;
        }
    }
}
