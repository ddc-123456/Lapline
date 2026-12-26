package com.lapline.run.service;

import com.lapline.run.engine.Announcement;
import com.lapline.run.engine.RunConfig;
import com.lapline.run.engine.RunSession;
import com.lapline.run.engine.RunSnapshot;
import com.lapline.run.engine.RunState;
import com.lapline.run.engine.TrackPoint;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Process-wide bridge between RunService (driver) and UI (observer).
 * All calls happen on the main thread.
 */
public final class RunController {
    public interface Listener {
        void onSnapshot(RunSnapshot snapshot);
    }

    private static final RunController INSTANCE = new RunController();

    private final RunSession session = new RunSession();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private long startTimeMs;
    private long endTimeMs;
    private long lastSnapshotAtMs;

    private RunController() {}

    public static RunController get() {
        return INSTANCE;
    }

    public void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public boolean isRunning() {
        RunState s = session.snapshot(System.currentTimeMillis()).state;
        return s == RunState.RUNNING || s == RunState.PAUSED;
    }

    public RunSnapshot snapshot(long nowMs) {
        return session.snapshot(nowMs);
    }

    public long startTimeMs() {
        return startTimeMs;
    }

    public long endTimeMs() {
        return endTimeMs;
    }

    public void start(RunConfig config, long nowMs) {
        startTimeMs = nowMs;
        endTimeMs = 0;
        // Enter the running screen paused; the first resume() starts the clock.
        session.prepare(config, nowMs);
        emit(nowMs);
    }

    public void pause(long nowMs) {
        session.pause(nowMs);
        emit(nowMs);
    }

    public void resume(long nowMs) {
        boolean wasStarted = session.hasStarted();
        session.resume(nowMs);
        // The record's start time is the moment the user actually taps 开始.
        if (!wasStarted && session.hasStarted()) startTimeMs = nowMs;
        emit(nowMs);
    }

    public RunSnapshot finish(long nowMs) {
        endTimeMs = nowMs;
        session.finish(nowMs);
        RunSnapshot snap = session.snapshot(nowMs);
        emit(nowMs);
        return snap;
    }

    public void onLocation(TrackPoint p, long nowMs) {
        session.onLocation(p, nowMs);
        emit(nowMs);
    }

    public void onSteps(int delta, long nowMs) {
        session.onSteps(delta, nowMs);
        emit(nowMs);
    }

    /** Periodic tick; returns announcements produced by time-based rules. */
    public List<Announcement> onTick(long nowMs) {
        List<Announcement> out = new ArrayList<>(session.onTick(nowMs));
        emit(nowMs);
        return out;
    }

    /** Drain announcements produced by state changes and location events. */
    public List<Announcement> drainAnnouncements() {
        return session.drainPending();
    }

    private void emit(long nowMs) {
        lastSnapshotAtMs = nowMs;
        RunSnapshot snap = session.snapshot(nowMs);
        for (Listener l : listeners) l.onSnapshot(snap);
    }

    public long lastSnapshotAtMs() {
        return lastSnapshotAtMs;
    }
}
