package com.example.driversafe.ui.main;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;

import com.example.driversafe.data.Prefs;
import com.example.driversafe.domain.DrivingState;
import com.example.driversafe.service.DrivingService;

public class MainViewModel extends AndroidViewModel {
    private final Prefs prefs;

    public MainViewModel(@NonNull Application application) {
        super(application);
        prefs = new Prefs(application);
    }

    public LiveData<DrivingState.Snapshot> state() {
        return DrivingState.live();
    }

    public boolean isRunning() {
        return DrivingState.get().running;
    }

    public boolean overlayEnabled() {
        return prefs.overlay() || prefs.alertPopup();
    }

    public boolean keepScreen() {
        return prefs.keepScreen();
    }

    public void start() {
        DrivingService.start(getApplication());
    }

    public void stop() {
        DrivingService.stop(getApplication());
    }
}
