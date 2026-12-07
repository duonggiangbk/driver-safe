package com.example.driversafe.domain;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.example.driversafe.data.Hazard;

/** Domain state holder exposing the latest driving snapshot as LiveData. */
public final class DrivingState {
    public static final class Snapshot {
        public final boolean running;
        public final boolean hasFix;
        public final int speedKmh;
        public final int limitKmh;
        public final boolean overSpeed;
        public final Hazard nextHazard;
        public final int nextHazardDistanceM;
        public final long drivingMillis;
        /** Minimum speed of the current road in km/h, 0 when none. */
        public final int minLimitKmh;
        public final boolean underSpeed;
        /** Current street name from navbridge segments, null when unknown. */
        public final String streetName;
        /** Upcoming speed limit ahead on the route in km/h, 0 when unknown. */
        public final int nextLimitKmh;
        public final int nextLimitDistanceM;

        public Snapshot(boolean running, boolean hasFix, int speedKmh, int limitKmh, boolean overSpeed,
                        Hazard nextHazard, int nextHazardDistanceM, long drivingMillis,
                        int minLimitKmh, boolean underSpeed, String streetName,
                        int nextLimitKmh, int nextLimitDistanceM) {
            this.running = running;
            this.hasFix = hasFix;
            this.speedKmh = speedKmh;
            this.limitKmh = limitKmh;
            this.overSpeed = overSpeed;
            this.nextHazard = nextHazard;
            this.nextHazardDistanceM = nextHazardDistanceM;
            this.drivingMillis = drivingMillis;
            this.minLimitKmh = minLimitKmh;
            this.underSpeed = underSpeed;
            this.streetName = streetName;
            this.nextLimitKmh = nextLimitKmh;
            this.nextLimitDistanceM = nextLimitDistanceM;
        }
    }

    private static final Snapshot IDLE = new Snapshot(false, false, 0, 0, false, null, 0, 0, 0, false, null, 0, 0);
    private static final MutableLiveData<Snapshot> LIVE = new MutableLiveData<>(IDLE);
    private static volatile Snapshot current = IDLE;

    private DrivingState() {}

    public static Snapshot get() { return current; }

    /** Observable stream of snapshots, delivered on the main thread. */
    public static LiveData<Snapshot> live() { return LIVE; }

    public static void publish(Snapshot s) {
        current = s;
        LIVE.postValue(s);
    }

    public static void reset() { publish(IDLE); }
}