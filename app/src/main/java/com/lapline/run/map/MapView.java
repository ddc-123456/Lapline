package com.lapline.run.map;

import java.util.List;

/**
 * Map abstraction. Implementations may draw a lightweight grid (no SDK) or wrap
 * a real map SDK. Callers only depend on this interface.
 */
public interface MapView {
    void setTrack(List<LatLng> points);

    void updatePosition(LatLng head, float accuracy, float heading);

    void setFollow(boolean enabled);

    void fitTrack();

    /** Static start/end markers for a finished track (detail view). */
    default void setEndpoints(LatLng start, LatLng end) {}

    default void setInteractive(boolean enabled) {}

    default void onStart() {}

    default void onResume() {}

    default void onPause() {}

    default void onStop() {}

    default void onDestroy() {}
}
