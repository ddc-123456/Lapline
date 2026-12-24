package com.lapline.run.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.lapline.run.engine.TrackPoint;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class PolylineCodecTest {
    @Test
    public void emptyRoundTrip() {
        assertEquals("", PolylineCodec.encode(new ArrayList<>()));
        assertTrue(PolylineCodec.decode("").isEmpty());
    }

    @Test
    public void knownGoogleExampleEncodes() {
        List<TrackPoint> pts = Arrays.asList(
                new TrackPoint(38.5, -120.2, 1f, 0, -1f),
                new TrackPoint(40.7, -120.95, 1f, 0, -1f),
                new TrackPoint(43.252, -126.453, 1f, 0, -1f));
        assertEquals("_p~iF~ps|U_ulLnnqC_mqNvxq`@", PolylineCodec.encode(pts));
    }

    @Test
    public void roundTripPreservesCoordinates() {
        List<TrackPoint> pts = Arrays.asList(
                new TrackPoint(23.12345, 113.54321, 5f, 0, 2f),
                new TrackPoint(23.12399, 113.54412, 5f, 0, 2f),
                new TrackPoint(23.12456, 113.54501, 5f, 0, 2f));
        List<TrackPoint> back = PolylineCodec.decode(PolylineCodec.encode(pts));
        assertEquals(pts.size(), back.size());
        for (int i = 0; i < pts.size(); i++) {
            assertEquals(pts.get(i).lat, back.get(i).lat, 1e-5);
            assertEquals(pts.get(i).lng, back.get(i).lng, 1e-5);
        }
    }
}
