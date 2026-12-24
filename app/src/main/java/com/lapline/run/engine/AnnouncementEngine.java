package com.lapline.run.engine;

import java.util.ArrayList;
import java.util.List;

/** Decides when to speak and what to say. All thresholds are constants for easy tuning. */
public final class AnnouncementEngine {
    public static final double NEAR_END_DISTANCE_M = 500;
    public static final long NEAR_END_DURATION_MS = 5 * 60 * 1000L;

    private int announcedSteps;
    private boolean halfAnnounced;
    private boolean nearEndAnnounced;
    private boolean goalDoneAnnounced;
    private boolean gpsLost;
    private double intervalM = 1000.0;
    private GpsState lastGpsState;

    public void reset() {
        announcedSteps = 0;
        intervalM = 1000.0;
        halfAnnounced = false;
        nearEndAnnounced = false;
        goalDoneAnnounced = false;
        gpsLost = false;
        lastGpsState = null;
    }

    public Announcement onStart(RunConfig config) {
        intervalM = config.announceIntervalM;
        // A target that already starts at or below the near-end threshold has no
        // "crossing" moment; never announce it right after the start.
        if (config.targetType == TargetType.DISTANCE) {
            nearEndAnnounced = config.targetValue <= NEAR_END_DISTANCE_M;
        } else {
            nearEndAnnounced = config.targetValue * 1000.0 <= NEAR_END_DURATION_MS;
        }
        String target = config.targetType == TargetType.DISTANCE
                ? Formatters.distanceSpoken(config.targetValue)
                : Math.round(config.targetValue / 60.0) + " 分钟";
        return new Announcement(AnnouncementKind.START, "开始跑步，目标 " + target);
    }

    public Announcement onPause() {
        return new Announcement(AnnouncementKind.PAUSED, "已暂停");
    }

    public Announcement onResume() {
        return new Announcement(AnnouncementKind.RESUMED, "继续跑步");
    }

    public Announcement onFinish(RunSnapshot snapshot) {
        return new Announcement(AnnouncementKind.FINISH_SUMMARY,
                "本次跑步 " + Formatters.distanceSpoken(snapshot.distanceM)
                        + "，用时 " + Formatters.durationSpoken(snapshot.elapsedMs)
                        + "，平均配速 " + Formatters.paceSpoken(snapshot.avgPaceSecPerKm));
    }

    /** Evaluates progress-driven announcements from a snapshot. Returns new announcements only. */
    public List<Announcement> evaluate(RunSnapshot s) {
        List<Announcement> out = new ArrayList<>();
        if (s.state != RunState.RUNNING) {
            // still track gps state changes while paused/resumed without emitting here
            lastGpsState = s.gpsState;
            return out;
        }
        if (s.gpsState == GpsState.LOST && lastGpsState != GpsState.LOST) {
            if (!gpsLost) {
                gpsLost = true;
                out.add(new Announcement(AnnouncementKind.GPS_LOST, "GPS 信号丢失"));
            }
        } else if (s.gpsState != GpsState.LOST && lastGpsState == GpsState.LOST) {
            if (gpsLost) {
                gpsLost = false;
                out.add(new Announcement(AnnouncementKind.GPS_RESTORED, "GPS 信号已恢复"));
            }
        }
        lastGpsState = s.gpsState;

        int steps = (int) Math.floor(s.distanceM / intervalM);
        while (announcedSteps < steps) {
            announcedSteps++;
            double announcedM = announcedSteps * intervalM;
            String text = "已经跑了 " + (announcedM >= 999.5 ? (int) Math.round(announcedM / 1000.0) + " 公里" : Math.round(announcedM) + " 米") + "，当前配速 "
                    + Formatters.paceSpoken(s.currentPaceSecPerKm);
            if (s.goalType == TargetType.DISTANCE) {
                text += "，距离目标还剩 " + Formatters.distanceSpoken(Math.max(0, s.remaining));
            } else {
                text += "，已用时 " + Formatters.durationSpoken(s.elapsedMs);
            }
            out.add(new Announcement(AnnouncementKind.KM_SPLIT, text));
            if (s.goalAchieved) break;
        }

        if (!halfAnnounced && s.progress >= 0.5f) {
            halfAnnounced = true;
            out.add(new Announcement(AnnouncementKind.HALF, "已经完成一半了"));
        }

        boolean near = s.goalType == TargetType.DISTANCE
                ? s.remaining < NEAR_END_DISTANCE_M
                : s.remaining * 1000.0 < NEAR_END_DURATION_MS;
        if (!nearEndAnnounced && !s.goalAchieved && near) {
            nearEndAnnounced = true;
            String text = s.goalType == TargetType.DISTANCE
                    ? "距离目标还剩 500 米"
                    : "距离目标还剩 5 分钟";
            out.add(new Announcement(AnnouncementKind.NEAR_END, text));
        }

        if (s.goalAchieved && !goalDoneAnnounced) {
            goalDoneAnnounced = true;
            out.add(new Announcement(AnnouncementKind.GOAL_DONE, "目标完成"));
        }
        return out;
    }
}
