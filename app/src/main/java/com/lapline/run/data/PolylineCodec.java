package com.lapline.run.data;

import com.lapline.run.engine.TrackPoint;

import java.util.ArrayList;
import java.util.List;

/** Google Encoded Polyline (precision 1e5) for compact trajectory storage. */
public final class PolylineCodec {
    private PolylineCodec() {}

    public static String encode(List<TrackPoint> points) {
        if (points == null || points.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        long lastLat = 0;
        long lastLng = 0;
        for (TrackPoint p : points) {
            long lat = Math.round(p.lat * 1e5);
            long lng = Math.round(p.lng * 1e5);
            encodeValue(lat - lastLat, sb);
            encodeValue(lng - lastLng, sb);
            lastLat = lat;
            lastLng = lng;
        }
        return sb.toString();
    }

    public static List<TrackPoint> decode(String encoded) {
        List<TrackPoint> out = new ArrayList<>();
        if (encoded == null || encoded.isEmpty()) return out;
        int index = 0;
        long lat = 0;
        long lng = 0;
        while (index < encoded.length()) {
            long dLat = decodeValue(encoded, index);
            index = nextIndex;
            long dLng = decodeValue(encoded, index);
            index = nextIndex;
            lat += dLat;
            lng += dLng;
            out.add(new TrackPoint(lat / 1e5, lng / 1e5, 0f, 0L, -1f));
        }
        return out;
    }

    private static int nextIndex;

    private static void encodeValue(long value, StringBuilder sb) {
        long v = value < 0 ? ~(value << 1) : (value << 1);
        while (v >= 0x20) {
            sb.append((char) ((0x20 | (v & 0x1f)) + 63));
            v >>= 5;
        }
        sb.append((char) (v + 63));
    }

    private static long decodeValue(String encoded, int start) {
        int shift = 0;
        long result = 0;
        int i = start;
        while (i < encoded.length()) {
            int b = encoded.charAt(i) - 63;
            i++;
            result |= (long) (b & 0x1f) << shift;
            shift += 5;
            if (b < 0x20) break;
        }
        nextIndex = i;
        return ((result & 1) != 0 ? ~(result >> 1) : (result >> 1));
    }
}
