package com.lapline.run.engine;

import java.util.ArrayDeque;
import java.util.Deque;

/** Rolling-window current pace from accepted (timeMs, cumulativeDistanceM) samples. */
public final class PaceCalculator {
    private static final class Sample {
        final long timeMs;
        final double distM;
        Sample(long timeMs, double distM) { this.timeMs = timeMs; this.distM = distM; }
    }

    private final Deque<Sample> samples = new ArrayDeque<>();

    public void clear() {
        samples.clear();
    }

    public void add(long timeMs, double cumulativeDistanceM) {
        samples.addLast(new Sample(timeMs, cumulativeDistanceM));
        while (samples.size() > 2 && timeMs - samples.peekFirst().timeMs > RunConstants.PACE_WINDOW_MS * 2) {
            samples.removeFirst();
        }
    }

    /** Returns seconds per km, or -1 when the window is not yet reliable. */
    public double paceSecPerKm(long nowMs) {
        if (samples.isEmpty()) return -1;
        long cutoff = nowMs - RunConstants.PACE_WINDOW_MS;
        Sample first = null;
        for (Sample s : samples) {
            if (s.timeMs >= cutoff) { first = s; break; }
        }
        if (first == null) return -1;
        Sample last = samples.peekLast();
        long dt = last.timeMs - first.timeMs;
        double dist = last.distM - first.distM;
        if (dt < RunConstants.PACE_MIN_WINDOW_MS || dist < RunConstants.PACE_MIN_DISTANCE_M) return -1;
        return (dt / 1000.0) / (dist / 1000.0);
    }
}
