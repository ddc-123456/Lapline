package com.lapline.run.map;

import android.content.Context;
import android.util.Log;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.lapline.run.util.AppPrefs;

/** Creates the real Tencent map when a key is configured, otherwise falls back to the offline grid map. */
public final class MapViewFactory {
    private static final String TAG = "MapViewFactory";

    private MapViewFactory() {}

    public static MapView create(Context context, FrameLayout container) {
        String key = AppPrefs.effectiveTencentKey(context);
        if (key != null && !key.trim().isEmpty()) {
            TencentMapView map = null;
            try {
                map = new TencentMapView(context);
                container.addView(map, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                return map;
            } catch (Exception | LinkageError t) {
                Log.e(TAG, "Tencent map unavailable, falling back to grid map", t);
                if (map != null) map.onDestroy();
                container.removeAllViews();
                Toast.makeText(context, "地图 SDK 加载失败，已切换离线轨迹视图", Toast.LENGTH_LONG).show();
            }
        }
        GridMapView grid = new GridMapView(context);
        container.addView(grid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        return grid;
    }
}
