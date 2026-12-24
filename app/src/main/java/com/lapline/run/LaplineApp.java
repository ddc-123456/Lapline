package com.lapline.run;

import android.app.Application;

import com.lapline.run.util.AppPrefs;
import com.tencent.tencentmap.mapsdk.maps.TencentMapInitializer;

public class LaplineApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // Personal local app: consent to the SDK privacy policy up front so the map can initialize.
        // Skipped when no Tencent key is configured (the offline grid map is used instead).
        String key = AppPrefs.effectiveTencentKey(this);
        if (key != null && !key.trim().isEmpty()) {
            TencentMapInitializer.setAgreePrivacy(true);
        }
    }
}
