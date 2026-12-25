package com.lapline.run.map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.lapline.run.engine.GeoUtil;

import org.junit.Test;

public class CoordTransformTest {
    @Test
    public void beijingMatchesKnownGcj02() {
        LatLng g = CoordTransform.wgs84ToGcj02(39.915, 116.404);
        assertEquals(39.91640428150164, g.lat, 1e-6);
        assertEquals(116.41024449916938, g.lng, 1e-6);
    }

    @Test
    public void offsetIsHundredsOfMetersInChina() {
        LatLng g = CoordTransform.wgs84ToGcj02(23.06, 112.45);
        double d = GeoUtil.distanceMeters(23.06, 112.45, g.lat, g.lng);
        assertTrue("offset=" + d, d > 100 && d < 1000);
    }

    @Test
    public void outsideChinaIsUnchanged() {
        LatLng g = CoordTransform.wgs84ToGcj02(35.68, 139.76);
        assertEquals(35.68, g.lat, 1e-9);
        assertEquals(139.76, g.lng, 1e-9);
    }
}
