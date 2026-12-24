package com.lapline.run.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Decides when to speak and what to say. All thresholds are constants for easy tuning. */
public final class AnnouncementEngine {
    public static final long NEAR_END_DURATION_MS = 5 * 60 * 1000L;

    private int announcedSteps;
    private boolean halfAnnounced;
    private boolean nearEndAnnounced;
    private boolean goalDoneAnnounced;
    private boolean gpsLost;
    private double intervalM = 1000.0;
    private int[] countdownThresholdsM = new int[0];
    private boolean[] countdownAnnounced = new boolean[0];
    private GpsState lastGpsState;

    public void reset() {
        announcedSteps = 0;
        intervalM = 1000.0;
        halfAnnounced = false;
        nearEndAnnounced = false;
        goalDoneAnnounced = false;
        gpsLost = false;
        countdownThresholdsM = new int[0];
        countdownAnnounced = new boolean[0];
        lastGpsState = null;
    }

    public Announcement onStart(RunConfig config) {
        intervalM = config.announceIntervalM;
        // Countdown thresholds (e.g. 500/400/300/200/100 m remaining), sorted descending.
        countdownThresholdsM = config.countdownThresholdsM == null
                ? new int[0] : config.countdownThresholdsM.clone();
        Arrays.sort(countdownThresholdsM);
        // reverse to descending order
        for (int i = 0, j = countdownThresholdsM.length - 1; i < j; i++, j--) {
            int tmp = countdownThresholdsM[i];
            countdownThresholdsM[i] = countdownThresholdsM[j];
            countdownThresholdsM[j] = tmp;
        }
        countdownAnnounced = new boolean[countdownThresholdsM.length];
        // A target that already starts at or below a threshold has no "crossing" moment.
        if (config.targetType == TargetType.DISTANCE) {
            for (int i = 0; i < countdownThresholdsM.length; i++) {
                countdownAnnounced[i] = config.targetValue <= countdownThresholdsM[i];
            }
            nearEndAnnounced = true;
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
            String text = "已经跑了 " + Formatters.distanceSpoken(announcedM) + "，当前配速 "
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

        if (s.goalType == TargetType.DISTANCE) {
            if (!s.goalAchieved) {
                double remaining = Math.max(0, s.remaining);
                for (int i = 0; i < countdownThresholdsM.length; i++) {
                    if (!countdownAnnounced[i] && remaining <= countdownThresholdsM[i]) {
                        countdownAnnounced[i] = true;
                        out.add(new Announcement(AnnouncementKind.NEAR_END,
                                "距离目标还剩 " + countdownThresholdsM[i] + " 米"));
                    }
                }
            }
        } else {
            boolean near = s.remaining * 1000.0 < NEAR_END_DURATION_MS;
            if (!nearEndAnnounced && !s.goalAchieved && near) {
                nearEndAnnounced = true;
                out.add(new Announcement(AnnouncementKind.NEAR_END, "距离目标还剩 5 分钟"));
            }
        }

        if (s.goalAchieved && !goalDoneAnnounced) {
            goalDoneAnnounced = true;
            out.add(new Announcement(AnnouncementKind.GOAL_DONE, "目标完成"));
        }
        return out;
    }
}
