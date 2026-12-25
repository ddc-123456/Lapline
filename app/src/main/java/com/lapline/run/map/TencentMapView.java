package com.lapline.run.map;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;

import com.lapline.run.util.AppPrefs;
import com.tencent.tencentmap.mapsdk.maps.CameraUpdateFactory;
import com.tencent.tencentmap.mapsdk.maps.TencentMap;
import com.tencent.tencentmap.mapsdk.maps.TencentMapOptions;
import com.tencent.tencentmap.mapsdk.maps.UiSettings;
import com.tencent.tencentmap.mapsdk.maps.model.BitmapDescriptor;
import com.tencent.tencentmap.mapsdk.maps.model.BitmapDescriptorFactory;
import com.tencent.tencentmap.mapsdk.maps.model.CameraPosition;
import com.tencent.tencentmap.mapsdk.maps.model.LatLngBounds;
import com.tencent.tencentmap.mapsdk.maps.model.Marker;
import com.tencent.tencentmap.mapsdk.maps.model.MarkerOptions;
import com.tencent.tencentmap.mapsdk.maps.model.Polyline;
import com.tencent.tencentmap.mapsdk.maps.model.PolylineOptions;

import java.util.ArrayList;
import java.util.List;

/**
 * Real-map implementation backed by the Tencent Map Vector SDK. Tracks are drawn
 * as a teal polyline; the current position is a teal dot with a white ring.
 */
public class TencentMapView extends FrameLayout implements MapView {
    private static final float DEFAULT_ZOOM = 16.5f;

    private final com.tencent.tencentmap.mapsdk.maps.MapView mapView;
    private final TencentMap tencentMap;

    private Polyline polyline;
    private int polylineCount;
    private Marker headMarker;
    private BitmapDescriptor headIcon;
    private Marker startMarker;
    private Marker endMarker;
    private BitmapDescriptor startIcon;
    private BitmapDescriptor endIcon;
    private LatLng startPoint;
    private LatLng endPoint;
    private boolean loaded;
    private boolean follow = true;
    private boolean destroyed;
    private boolean autoFitPending;
    private boolean interactive;

    private final List<LatLng> track = new ArrayList<>();
    private LatLng head;
    private float zoom = DEFAULT_ZOOM;
    /** True while the camera zoom should be taken from the live camera (after fit / user zoom). */
    private boolean zoomFromCamera;
    private TencentMap.OnMapLoadedCallback mapLoadedCallback;

    public TencentMapView(Context context) {
        this(context, null);
    }

    public TencentMapView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        TencentMapOptions options = new TencentMapOptions();
        options.setMapKey(AppPrefs.effectiveTencentKey(context));
        mapView = new com.tencent.tencentmap.mapsdk.maps.MapView(context, options);
        addView(mapView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        tencentMap = mapView.getMap();
        configureUi();
        tencentMap.setOnCameraChangeListener(new TencentMap.OnCameraChangeListener() {
            @Override
            public void onCameraChange(CameraPosition position) {
                if (position != null && position.zoom > 0) {
                    zoom = position.zoom;
                }
            }

            @Override
            public void onCameraChangeFinished(CameraPosition position) {
                if (position != null && position.zoom > 0) zoom = position.zoom;
            }
        });
        mapLoadedCallback = new TencentMap.OnMapLoadedCallback() {
            @Override
            public void onMapLoaded() {
                if (destroyed) return;
                loaded = true;
                applyOverlays();
                if (autoFitPending) {
                    autoFitPending = false;
                    fitTrackInternal();
                } else if (follow && head != null) {
                    moveToHead(true);
                }
            }
        };
        tencentMap.setOnMapLoadedCallback(mapLoadedCallback);
    }

    private void configureUi() {
        UiSettings ui = tencentMap.getUiSettings();
        ui.setZoomControlsEnabled(false);
        ui.setCompassEnabled(false);
        ui.setMyLocationButtonEnabled(false);
        ui.setScaleViewEnabled(false);
        ui.setAllGesturesEnabled(false);
    }

    private void ensureIcon() {
        if (headIcon != null) return;
        float density = getResources().getDisplayMetrics().density;
        int size = Math.round(22 * density);
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        float cx = size / 2f;
        float cy = size / 2f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0x2E0FA99A);
        c.drawCircle(cx, cy, cx, p);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(cx, cy, cx * 0.66f, p);
        p.setColor(0xFF0FA99A);
        c.drawCircle(cx, cy, cx * 0.44f, p);
        headIcon = BitmapDescriptorFactory.fromBitmap(bmp);
    }

    private void ensureEndpointIcons() {
        if (startIcon != null && endIcon != null) return;
        float density = getResources().getDisplayMetrics().density;
        int size = Math.round(18 * density);
        float cx = size / 2f;
        float cy = size / 2f;
        float stroke = 3f * density;

        Bitmap startBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(startBmp);
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setColor(0xFFFFFFFF);
        sc.drawCircle(cx, cy, cx - stroke / 2f, sp);
        sp.setStyle(Paint.Style.STROKE);
        sp.setStrokeWidth(stroke);
        sp.setColor(0xFF0FA99A);
        sc.drawCircle(cx, cy, cx - stroke / 2f, sp);
        startIcon = BitmapDescriptorFactory.fromBitmap(startBmp);

        Bitmap endBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas ec = new Canvas(endBmp);
        Paint ep = new Paint(Paint.ANTI_ALIAS_FLAG);
        ep.setColor(0xFFFFFFFF);
        ec.drawCircle(cx, cy, cx, ep);
        ep.setColor(0xFF0FA99A);
        ec.drawCircle(cx, cy, cx - stroke, ep);
        endIcon = BitmapDescriptorFactory.fromBitmap(endBmp);
    }

    private boolean ready() {
        return loaded && !destroyed;
    }

    @Override
    public void setEndpoints(LatLng start, LatLng end) {
        startPoint = start;
        endPoint = end;
        if (ready()) applyEndpoints();
    }

    private void applyEndpoints() {
        if (startPoint == null && endPoint == null) return;
        ensureEndpointIcons();
        if (startPoint != null) {
            com.tencent.tencentmap.mapsdk.maps.model.LatLng pos = toSdk(startPoint);
            if (startMarker == null) {
                startMarker = tencentMap.addMarker(new MarkerOptions(pos)
                        .icon(startIcon).anchor(0.5f, 0.5f).zIndex(11));
            } else {
                startMarker.setPosition(pos);
            }
        }
        if (endPoint != null) {
            com.tencent.tencentmap.mapsdk.maps.model.LatLng pos = toSdk(endPoint);
            if (endMarker == null) {
                endMarker = tencentMap.addMarker(new MarkerOptions(pos)
                        .icon(endIcon).anchor(0.5f, 0.5f).zIndex(12));
            } else {
                endMarker.setPosition(pos);
            }
        }
    }

    @Override
    public void setTrack(List<LatLng> points) {
        track.clear();
        if (points != null) track.addAll(points);
        if (ready()) applyTrackIncremental();
    }

    @Override
    public void updatePosition(LatLng pos, float accuracy, float heading) {
        if (pos == null) return;
        boolean moved = head == null || head.lat != pos.lat || head.lng != pos.lng;
        head = pos;
        if (!ready() || !moved) return;
        com.tencent.tencentmap.mapsdk.maps.model.LatLng sdkPos = toSdk(pos);
        if (headMarker == null) {
            ensureIcon();
            headMarker = tencentMap.addMarker(new MarkerOptions(sdkPos)
                    .icon(headIcon)
                    .anchor(0.5f, 0.5f)
                    .zIndex(10));
        } else {
            headMarker.setPosition(sdkPos);
        }
        if (follow) moveToHead(true);
    }

    @Override
    public void setFollow(boolean enabled) {
        follow = enabled;
    }

    @Override
    public void setInteractive(boolean enabled) {
        interactive = enabled;
        UiSettings ui = tencentMap.getUiSettings();
        ui.setScrollGesturesEnabled(enabled);
        ui.setZoomGesturesEnabled(enabled);
        ui.setFlingGestureEnabled(enabled);
        ui.setRotateGesturesEnabled(false);
        ui.setTiltGesturesEnabled(false);
    }

    @Override
    public void fitTrack() {
        if (!ready()) {
            autoFitPending = true;
            return;
        }
        fitTrackInternal();
    }

    private void fitTrackInternal() {
        if (track.isEmpty() && head == null) return;
        double minLat = Double.MAX_VALUE, maxLat = -Double.MAX_VALUE;
        double minLng = Double.MAX_VALUE, maxLng = -Double.MAX_VALUE;
        for (LatLng p : track) {
            minLat = Math.min(minLat, p.lat);
            maxLat = Math.max(maxLat, p.lat);
            minLng = Math.min(minLng, p.lng);
            maxLng = Math.max(maxLng, p.lng);
        }
        if (head != null) {
            minLat = Math.min(minLat, head.lat);
            maxLat = Math.max(maxLat, head.lat);
            minLng = Math.min(minLng, head.lng);
            maxLng = Math.max(maxLng, head.lng);
        }
        boolean degenerate = (maxLat - minLat) < 1e-7 && (maxLng - minLng) < 1e-7;
        if (track.size() < 2 || degenerate) {
            LatLng center = head != null ? head : track.get(0);
            tencentMap.moveCamera(CameraUpdateFactory.newLatLngZoom(toSdk(center), DEFAULT_ZOOM));
            zoom = DEFAULT_ZOOM;
            zoomFromCamera = false;
            return;
        }
        LatLngBounds.Builder b = LatLngBounds.builder();
        b.include(toSdk(new LatLng(minLat, minLng)));
        b.include(toSdk(new LatLng(maxLat, maxLng)));
        int padding = Math.round(56 * getResources().getDisplayMetrics().density);
        tencentMap.moveCamera(CameraUpdateFactory.newLatLngBounds(b.build(), padding));
        zoomFromCamera = true;
    }

    private void applyOverlays() {
        applyTrackIncremental();
        applyEndpoints();
        if (head != null) {
            ensureIcon();
            if (headMarker == null) {
                headMarker = tencentMap.addMarker(new MarkerOptions(toSdk(head))
                        .icon(headIcon)
                        .anchor(0.5f, 0.5f)
                        .zIndex(10));
            } else {
                headMarker.setPosition(toSdk(head));
            }
        }
    }

    /** Appends new points to the existing polyline; only full reset / shrink requires setPoints. */
    private void applyTrackIncremental() {
        if (track.isEmpty()) {
            if (polyline != null) {
                polyline.remove();
                polyline = null;
            }
            polylineCount = 0;
            return;
        }
        if (polyline == null || track.size() < polylineCount) {
            List<com.tencent.tencentmap.mapsdk.maps.model.LatLng> pts = toSdkList(track);
            if (polyline == null) {
                float widthPx = 6f * getResources().getDisplayMetrics().density;
                polyline = tencentMap.addPolyline(new PolylineOptions()
                        .addAll(pts)
                        .color(0xFF0FA99A)
                        .width(widthPx)
                        .zIndex(1));
            } else {
                polyline.setPoints(pts);
            }
            polylineCount = track.size();
            return;
        }
        if (track.size() > polylineCount) {
            List<com.tencent.tencentmap.mapsdk.maps.model.LatLng> delta =
                    toSdkList(track.subList(polylineCount, track.size()));
            polyline.appendPoints(delta);
            polylineCount = track.size();
        }
    }

    private static List<com.tencent.tencentmap.mapsdk.maps.model.LatLng> toSdkList(List<LatLng> src) {
        List<com.tencent.tencentmap.mapsdk.maps.model.LatLng> out = new ArrayList<>(src.size());
        for (LatLng p : src) out.add(toSdk(p));
        return out;
    }

    private void moveToHead(boolean animate) {
        if (head == null) return;
        if (zoomFromCamera) {
            try {
                float live = tencentMap.getCameraPosition().zoom;
                if (live > 0) zoom = live;
            } catch (RuntimeException ignored) {
                // Camera not ready yet; keep the last known zoom.
            }
        }
        com.tencent.tencentmap.mapsdk.maps.model.LatLng target = toSdk(head);
        if (animate) {
            tencentMap.animateCamera(CameraUpdateFactory.newLatLngZoom(target, zoom), 500, null);
        } else {
            tencentMap.moveCamera(CameraUpdateFactory.newLatLngZoom(target, zoom));
        }
    }

    /** GPS fixes are WGS-84; Tencent tiles are GCJ-02. Convert before handing anything to the SDK. */
    private static com.tencent.tencentmap.mapsdk.maps.model.LatLng toSdk(LatLng p) {
        LatLng g = CoordTransform.wgs84ToGcj02(p.lat, p.lng);
        return new com.tencent.tencentmap.mapsdk.maps.model.LatLng(g.lat, g.lng);
    }

    public boolean isInteractive() {
        return interactive;
    }

    @Override
    public void onStart() {
        if (!destroyed) mapView.onStart();
    }

    @Override
    public void onResume() {
        if (!destroyed) mapView.onResume();
    }

    @Override
    public void onPause() {
        if (!destroyed) mapView.onPause();
    }

    @Override
    public void onStop() {
        if (!destroyed) mapView.onStop();
    }

    @Override
    public void onDestroy() {
        if (destroyed) return;
        destroyed = true;
        loaded = false;
        if (mapLoadedCallback != null) {
            tencentMap.removeOnMapLoadedCallback(mapLoadedCallback);
            mapLoadedCallback = null;
        }
        mapView.onDestroy();
        headIcon = null;
    }
}
