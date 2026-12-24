package com.lapline.run.engine;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class GeoUtilTest {
    @Test
    public void equatorDegreeMatchesKnownMeter() {
        assertEquals(111194.93, GeoUtil.distanceMeters(0, 0, 1, 0), 1.0);
        assertEquals(111194.93, GeoUtil.distanceMeters(0, 0, 0, 1), 1.0);
    }

    @Test
    public void lat23DegreeLatitude() {
        System.out.println("LAT23=" + GeoUtil.distanceMeters(23, 113, 24, 113));
        System.out.println("LNG23=" + GeoUtil.distanceMeters(23, 113, 23, 114));
    }
}
