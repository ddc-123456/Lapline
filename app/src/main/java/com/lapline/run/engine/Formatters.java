package com.lapline.run.engine;

import java.util.Locale;

public final class Formatters {
    private Formatters() {}

    /** Distance in kilometers with two decimals, e.g. 3.00 */
    public static String distanceKm(double meters) {
        return String.format(Locale.US, "%.2f", meters / 1000.0);
    }

    /** Elapsed time: mm:ss under an hour, h:mm:ss otherwise. */
    public static String duration(long ms) {
        long totalSec = Math.max(0, ms / 1000);
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        if (h > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        }
        return String.format(Locale.US, "%02d:%02d", m, s);
    }

    /** Pace in seconds per km as mm'ss", or "--'--" when invalid/negative. */
    public static String pace(double secPerKm) {
        if (secPerKm <= 0 || Double.isNaN(secPerKm) || secPerKm > 3600) return "--'--\"";
        long total = Math.round(secPerKm);
        long m = total / 60;
        long s = total % 60;
        return String.format(Locale.US, "%02d'%02d\"", m, s);
    }

    /** Spoken pace, e.g. "6 分 8 秒". */
    public static String paceSpoken(double secPerKm) {
        if (secPerKm <= 0 || Double.isNaN(secPerKm) || secPerKm > 3600) return "未知";
        long total = Math.round(secPerKm);
        long m = total / 60;
        long s = total % 60;
        if (s == 0) return m + " 分钟";
        return m + " 分 " + s + " 秒";
    }

    /** Spoken distance, e.g. "3.5 公里" or "500 米". */
    public static String distanceSpoken(double meters) {
        if (meters < 1000) return Math.round(meters) + " 米";
        double km = meters / 1000.0;
        String s = String.format(Locale.US, "%.2f", km);
        while (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        return s + " 公里";
    }

    /** Spoken duration, e.g. "18 分 24 秒". */
    public static String durationSpoken(long ms) {
        long totalSec = Math.max(0, ms / 1000);
        long h = totalSec / 3600;
        long m = (totalSec % 3600) / 60;
        long s = totalSec % 60;
        StringBuilder sb = new StringBuilder();
        if (h > 0) sb.append(h).append(" 小时 ");
        if (m > 0 || h > 0) sb.append(m).append(" 分 ");
        sb.append(s).append(" 秒");
        return sb.toString();
    }
}
