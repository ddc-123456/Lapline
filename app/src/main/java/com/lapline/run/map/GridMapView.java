package com.lapline.run.map;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Lightweight offline map stand-in: light grid background, teal track line and
 * current-position marker. No map SDK or network required.
 */
public class GridMapView extends View implements MapView {
    private final List<LatLng> track = new ArrayList<>();
    private LatLng head;
    private boolean follow = true;

    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint road = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint roadThin = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint park = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint headHalo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint headWhite = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint headDot = new Paint(Paint.ANTI_ALIAS_FLAG);

    private static final double MIN_SPAN_DEG = 0.0025; // ~250m minimum view span
    private double centerLat = 23.0;
    private double centerLng = 113.0;
    private double spanLat = MIN_SPAN_DEG;

    public GridMapView(Context context) {
        this(context, null);
    }

    public GridMapView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        bg.setColor(Color.parseColor("#E9F2F0"));
        road.setColor(Color.WHITE);
        road.setStrokeWidth(dp(9));
        road.setStrokeCap(Paint.Cap.ROUND);
        road.setStyle(Paint.Style.STROKE);
        roadThin.setColor(Color.WHITE);
        roadThin.setStrokeWidth(dp(5));
        roadThin.setStrokeCap(Paint.Cap.ROUND);
        roadThin.setStyle(Paint.Style.STROKE);
        park.setColor(Color.parseColor("#CBE3C4"));
        trackPaint.setColor(Color.parseColor("#0FA99A"));
        trackPaint.setStrokeWidth(dp(7));
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setStrokeJoin(Paint.Join.ROUND);
        trackPaint.setStyle(Paint.Style.STROKE);
        headHalo.setColor(Color.parseColor("#2E0FA99A"));
        headWhite.setColor(Color.WHITE);
        headDot.setColor(Color.parseColor("#0FA99A"));
    }

    private float dp(float v) {
        return getResources().getDisplayMetrics().density * v;
    }

    @Override
    public void setTrack(List<LatLng> points) {
        boolean wasEmpty = track.isEmpty();
        track.clear();
        if (points != null) track.addAll(points);
        // Only auto-fit when the track first appears; later updates keep following the head.
        if (wasEmpty && !track.isEmpty()) fitTrack();
        invalidate();
    }

    @Override
    public void updatePosition(LatLng pos, float accuracy, float heading) {
        this.head = pos;
        if (pos != null) {
            centerLat = pos.lat;
            centerLng = pos.lng;
        }
        invalidate();
    }

    @Override
    public void setFollow(boolean enabled) {
        this.follow = enabled;
    }

    @Override
    public void fitTrack() {
        if (track.isEmpty()) return;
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
        centerLat = (minLat + maxLat) / 2;
        centerLng = (minLng + maxLng) / 2;
        double dLat = Math.max(maxLat - minLat, 1e-6);
        double dLng = Math.max(maxLng - minLng, 1e-6) / Math.max(0.2, Math.cos(Math.toRadians(centerLat)));
        spanLat = Math.max(MIN_SPAN_DEG, Math.max(dLat, dLng) * 1.6);
    }

    private double pxPerDegLng() {
        return getWidth() / (spanLat * Math.max(0.2, Math.cos(Math.toRadians(centerLat))));
    }

    private double pxPerDegLat() {
        return getHeight() / spanLat;
    }

    private float screenX(double lng) {
        return (float) (getWidth() / 2.0 + (lng - centerLng) * pxPerDegLng());
    }

    private float screenY(double lat) {
        return (float) (getHeight() / 2.0 - (lat - centerLat) * pxPerDegLat());
    }

    private float centerX() {
        return getWidth() / 2f;
    }

    private float centerY() {
        return getHeight() / 2f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w == 0 || h == 0) return;

        canvas.drawRect(0, 0, w, h, bg);

        // Stylized parks fixed relative to the view
        float parkSize = Math.min(w, h) * 0.28f;
        canvas.drawRoundRect(w * 0.1f, h * 0.12f, w * 0.1f + parkSize, h * 0.12f + parkSize * 0.85f,
                dp(20), dp(20), park);
        canvas.drawRoundRect(w * 0.62f, h * 0.66f, w * 0.62f + parkSize, h * 0.66f + parkSize * 0.8f,
                dp(20), dp(20), park);

        // Roads
        canvas.drawLine(0, h * 0.34f, w, h * 0.34f, road);
        canvas.drawLine(0, h * 0.72f, w, h * 0.72f, road);
        canvas.drawLine(w * 0.28f, 0, w * 0.28f, h, roadThin);
        canvas.drawLine(w * 0.72f, 0, w * 0.72f, h, roadThin);

        // Track
        if (track.size() >= 2) {
            Path p = new Path();
            boolean first = true;
            for (LatLng ll : track) {
                float x = screenX(ll.lng);
                float y = screenY(ll.lat);
                if (first) { p.moveTo(x, y); first = false; } else { p.lineTo(x, y); }
            }
            canvas.drawPath(p, trackPaint);
        }

        LatLng marker = head != null ? head : (track.isEmpty() ? null : track.get(track.size() - 1));
        if (marker != null) {
            float x = screenX(marker.lng);
            float y = screenY(marker.lat);
            canvas.drawCircle(x, y, dp(16), headHalo);
            canvas.drawCircle(x, y, dp(10), headWhite);
            canvas.drawCircle(x, y, dp(6), headDot);
        }
    }
}
