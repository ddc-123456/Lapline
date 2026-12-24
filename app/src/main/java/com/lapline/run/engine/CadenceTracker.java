package com.lapline.run.engine;

import java.util.ArrayDeque;
import java.util.Deque;

/** Step cadence over a trailing window. */
public final class CadenceTracker {
    private static final class StepSample {
        final long timeMs;
        final int steps;
        StepSample(long timeMs, int steps) { this.timeMs = timeMs; this.steps = steps; }
    }

    private final Deque<StepSample> samples = new ArrayDeque<>();
    private int totalSteps;
    private long trackingStartMs = -1;

    public void resetWindow(long nowMs) {
        samples.clear();
        trackingStartMs = nowMs;
    }

    /** Full reset for a brand new run: clears total steps as well. */
    public void resetAll(long nowMs) {
        samples.clear();
        trackingStartMs = nowMs;
        totalSteps = 0;
    }

    public void addSteps(long timeMs, int stepDelta) {
        if (stepDelta <= 0) return;
        if (trackingStartMs < 0) trackingStartMs = timeMs;
        totalSteps += stepDelta;
        samples.addLast(new StepSample(timeMs, stepDelta));
        while (!samples.isEmpty() && timeMs - samples.peekFirst().timeMs > RunConstants.CADENCE_WINDOW_MS) {
            samples.removeFirst();
        }
    }

    public int totalSteps() {
        return totalSteps;
    }

    /** Steps per minute over the trailing window, or 0 when not enough data. */
    public int cadenceSpm(long nowMs) {
        if (samples.isEmpty() || trackingStartMs < 0) return 0;
        long span = Math.min(RunConstants.CADENCE_WINDOW_MS, nowMs - trackingStartMs);
        if (span < 5000) return 0;
        long cutoff = nowMs - RunConstants.CADENCE_WINDOW_MS;
        int steps = 0;
        for (StepSample s : samples) {
            if (s.timeMs >= cutoff) steps += s.steps;
        }
        return (int) Math.round(steps * 60000.0 / span);
    }
}
