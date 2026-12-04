package com.example.driversafe.car;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;
import androidx.car.app.Screen;
import androidx.car.app.Session;
import androidx.core.content.ContextCompat;

import com.example.driversafe.service.DrivingService;

class DriverSafeSession extends Session {

    @NonNull
    @Override
    public Screen onCreateScreen(@NonNull Intent intent) {
        if (ContextCompat.checkSelfPermission(getCarContext(),
                Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            DrivingService.start(getCarContext());
        }
        return new DrivingScreen(getCarContext());
    }
}
