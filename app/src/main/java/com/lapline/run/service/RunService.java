package com.lapline.run.service;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.lapline.run.MainActivity;
import com.lapline.run.R;
import com.lapline.run.data.RecordRepository;
import com.lapline.run.engine.Announcement;
import com.lapline.run.engine.Formatters;
import com.lapline.run.engine.RunConfig;
import com.lapline.run.engine.RunSnapshot;
import com.lapline.run.engine.RunState;
import com.lapline.run.engine.TargetType;
import com.lapline.run.engine.TrackPoint;
import com.lapline.run.speech.Speaker;

import java.util.List;

/** Foreground service driving the running session: location, sensors, TTS, notification. */
public final class RunService extends Service implements LocationListener, SensorEventListener {
    public static final String ACTION_START = "com.lapline.run.action.START";
    public static final String ACTION_PAUSE = "com.lapline.run.action.PAUSE";
    public static final String ACTION_RESUME = "com.lapline.run.action.RESUME";
    public static final String ACTION_FINISH = "com.lapline.run.action.FINISH";
    public static final String EXTRA_TARGET_TYPE = "targetType";
    public static final String EXTRA_TARGET_VALUE = "targetValue";
    public static final String EXTRA_PLAN_ID = "planId";
    public static final String EXTRA_PLAN_JSON = "planJson";

    private static final String CHANNEL_ID = "run";
    private static final int NOTIFICATION_ID = 1001;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final RunController controller = RunController.get();
    private Speaker speaker;
    private LocationManager locationManager;
    private SensorManager sensorManager;
    private int lastStepCounter = -1;
    private boolean locationRegistered;
    private boolean sensorRegistered;

    private static final long READY_TIMEOUT_MS = 15 * 60 * 1000L;
    private long readySinceMs;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            long now = System.currentTimeMillis();
            RunSnapshot snap = controller.snapshot(now);
            if (snap.state == RunState.PAUSED && !snap.started && readySinceMs > 0
                    && now - readySinceMs >= READY_TIMEOUT_MS) {
                // Left on the ready screen for too long: drop the session quietly.
                handleFinish();
                return;
            }
            List<Announcement> announcements = controller.onTick(now);
            speakAll(announcements);
            updateNotification();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        speaker = new Speaker(this, com.lapline.run.util.AppPrefs.duckMusic(this));
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || intent.getAction() == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        switch (intent.getAction()) {
            case ACTION_START:
                handleStart(intent);
                break;
            case ACTION_PAUSE:
                if (!controller.isRunning()) break;
                controller.pause(System.currentTimeMillis());
                speakAll(controller.drainAnnouncements());
                updateNotification();
                break;
            case ACTION_RESUME:
                if (!controller.isRunning()) break;
                controller.resume(System.currentTimeMillis());
                speakAll(controller.drainAnnouncements());
                updateNotification();
                break;
            case ACTION_FINISH:
                handleFinish();
                break;
            default:
                stopSelf();
        }
        return START_STICKY;
    }

    private void handleStart(Intent intent) {
        if (controller.isRunning()) {
            updateNotification();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            stopSelf();
            return;
        }
        String planJson = intent.getStringExtra(EXTRA_PLAN_JSON);
        RunConfig config = null;
        if (planJson != null && !planJson.isEmpty()) {
            try {
                config = com.lapline.run.plan.PlanJson.parse(planJson).toRunConfig();
            } catch (Exception e) {
                config = null;
            }
        }
        if (config == null) {
            String type = intent.getStringExtra(EXTRA_TARGET_TYPE);
            double value = intent.getDoubleExtra(EXTRA_TARGET_VALUE, 0);
            try {
                config = new RunConfig(
                        TargetType.valueOf(type == null ? TargetType.DISTANCE.name() : type), value,
                        com.lapline.run.util.AppPrefs.announceIntervalM(this),
                        com.lapline.run.util.AppPrefs.countdownThresholdsM(this));
            } catch (IllegalArgumentException e) {
                stopSelf();
                return;
            }
        }
        handler.removeCallbacks(delayedStop);
        long now = System.currentTimeMillis();
        controller.start(config, now);
        readySinceMs = now;
        speakAll(controller.drainAnnouncements());
        startForegroundCompat();
        startLocation();
        startSensor();
        handler.removeCallbacks(ticker);
        handler.postDelayed(ticker, 1000);
        updateNotification();
    }

    private static final long STOP_MAX_WAIT_MS = 15000;
    private long stopRequestedAtMs;

    /** Stops the service once pending TTS speech has finished (or after a hard timeout). */
    private final Runnable delayedStop = new Runnable() {
        @Override
        public void run() {
            if (controller.isRunning()) return;
            boolean speakerIdle = speaker == null || speaker.isIdle();
            boolean timedOut = System.currentTimeMillis() - stopRequestedAtMs >= STOP_MAX_WAIT_MS;
            if (speakerIdle || timedOut) {
                stopSelf();
            } else {
                handler.postDelayed(this, 300);
            }
        }
    };

    private void handleFinish() {
        if (!controller.isRunning()) {
            // Possibly a duplicate FINISH while the summary is still playing; leave it be.
            return;
        }
        handler.removeCallbacks(ticker);
        handler.removeCallbacks(delayedStop);
        readySinceMs = 0;
        long now = System.currentTimeMillis();
        if (!controller.snapshot(now).started) {
            // Left the ready screen without starting: no empty record, no finish summary.
            controller.finish(now);
            stopLocation();
            stopSensor();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return;
        }
        RunSnapshot snap = controller.finish(now);
        // Speak FINISH_SUMMARY (and anything still pending) exactly once.
        speakAll(controller.drainAnnouncements());
        RecordRepository.get(this).save(snap, controller.startTimeMs(), now, id -> { });
        stopLocation();
        stopSensor();
        stopForeground(STOP_FOREGROUND_REMOVE);
        // Let the finish-summary announcement finish (or 15s max) before tearing down TTS.
        stopRequestedAtMs = now;
        handler.postDelayed(delayedStop, 300);
    }

    private void startForegroundCompat() {
        Notification n = buildNotification(controller.snapshot(System.currentTimeMillis()));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, n,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } else {
            startForeground(NOTIFICATION_ID, n);
        }
    }

    private void startLocation() {
        if (locationRegistered || locationManager == null) return;
        try {
            locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper());
            locationRegistered = true;
        } catch (SecurityException ignored) {
            locationRegistered = false;
        }
    }

    private void stopLocation() {
        if (locationRegistered && locationManager != null) {
            locationManager.removeUpdates(this);
            locationRegistered = false;
        }
    }

    private void startSensor() {
        if (sensorRegistered || sensorManager == null) return;
        Sensor step = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        if (step == null) return;
        lastStepCounter = -1;
        sensorRegistered = sensorManager.registerListener(
                this, step, SensorManager.SENSOR_DELAY_NORMAL);
    }

    private void stopSensor() {
        if (sensorRegistered && sensorManager != null) {
            sensorManager.unregisterListener(this);
            sensorRegistered = false;
        }
    }

    @Override
    public void onLocationChanged(Location location) {
        if (location == null) return;
        long now = System.currentTimeMillis();
        TrackPoint p = new TrackPoint(location.getLatitude(), location.getLongitude(),
                location.hasAccuracy() ? location.getAccuracy() : 99f,
                location.getTime(), location.hasSpeed() ? location.getSpeed() : -1f);
        controller.onLocation(p, now);
        speakAll(controller.drainAnnouncements());
        updateNotification();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || event.sensor == null
                || event.sensor.getType() != Sensor.TYPE_STEP_COUNTER || event.values.length == 0) return;
        int total = Math.round(event.values[0]);
        if (lastStepCounter < 0) {
            lastStepCounter = total;
            return;
        }
        int delta = total - lastStepCounter;
        lastStepCounter = total;
        if (delta > 0) controller.onSteps(delta, System.currentTimeMillis());
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) { }

    @Override
    public void onProviderEnabled(String provider) { }

    @Override
    public void onProviderDisabled(String provider) { }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    private void speakAll(List<Announcement> list) {
        if (list == null || list.isEmpty() || speaker == null) return;
        if (!com.lapline.run.util.AppPrefs.ttsEnabled(this)) return;
        List<String> texts = new java.util.ArrayList<>(list.size());
        for (Announcement a : list) texts.add(a.text);
        speaker.speakAll(texts);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm == null) return;
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
    }

    private void updateNotification() {
        if (!controller.isRunning()) return;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.notify(NOTIFICATION_ID, buildNotification(controller.snapshot(System.currentTimeMillis())));
    }

    private Notification buildNotification(RunSnapshot snap) {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        boolean paused = snap.state == RunState.PAUSED;
        boolean ready = paused && !snap.started;
        String action = paused ? ACTION_RESUME : ACTION_PAUSE;
        PendingIntent toggle = PendingIntent.getService(this, 1,
                new Intent(this, RunService.class).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent finish = PendingIntent.getService(this, 2,
                new Intent(this, RunService.class).setAction(ACTION_FINISH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String text = ready ? "点我开始跑步"
                : Formatters.distanceKm(snap.distanceM) + " 公里 · "
                + Formatters.duration(snap.elapsedMs) + " · 配速 "
                + Formatters.pace(snap.currentPaceSecPerKm);
        String title = ready ? "准备开始 · 目标跑" : paused ? "已暂停 · 目标跑" : "正在跑步";
        String toggleLabel = paused ? (ready ? "开始" : "继续") : "暂停";

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(0, toggleLabel, toggle)
                .addAction(0, "结束", finish)
                .build();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(ticker);
        stopLocation();
        stopSensor();
        if (speaker != null) {
            speaker.shutdown();
            speaker = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
