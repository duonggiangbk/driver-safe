package com.example.driversafe.car;

import android.content.pm.ApplicationInfo;

import androidx.annotation.NonNull;
import androidx.car.app.CarAppService;
import androidx.car.app.Session;
import androidx.car.app.validation.HostValidator;

/**
 * Android Auto / Android Automotive entry point (Car App Library, category POI).
 *
 * <p>Flow: host binds this service -> {@link DriverSafeSession} -> {@link DrivingScreen}.
 * All driving UI/logic (status, speed limit, hazards, alerts, Start/Stop) lives in
 * {@link DrivingScreen}; this class only validates the host and creates the session.
 */
public class DriverSafeCarAppService extends CarAppService {

    @NonNull
    @Override
    public HostValidator createHostValidator() {
        boolean debuggable = (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        if (debuggable) {
            // Allows the Desktop Head Unit and test hosts during development.
            return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR;
        }
        return new HostValidator.Builder(getApplicationContext())
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build();
    }

    @NonNull
    @Override
    public Session onCreateSession() {
        return new DriverSafeSession();
    }
}