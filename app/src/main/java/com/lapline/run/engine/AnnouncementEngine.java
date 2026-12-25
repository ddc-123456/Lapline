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

    // Pace judgment state
    private int lastSegmentIndex;
    private long offPaceSinceMs = -1;
    private long lastSlowRemindMs = -1;
    private boolean offPaceStarted;
    private boolean wasOffPace;
    private long backOnPaceSinceMs = -1;
    private long lastEvaluateMs = -1;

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
        lastSegmentIndex = 0;
        offPaceSinceMs = -1;
        lastSlowRemindMs = -1;
        offPaceStarted = false;
        wasOffPace = false;
        backOnPaceSinceMs = -1;
        lastEvaluateMs = -1;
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
        String text = "开始跑步，目标 " + target;
        if (config.planName != null) text = "开始计划「" + config.planName + "」，目标 " + target;
        if (config.hasSegments()) {
            text += "，共 " + config.segments.size() + " 段";
            PlanSegment first = config.segment(0);
            if (first != null && first.paceSecPerKm > 0) {
                text += "，第一段目标配速 " + Formatters.paceSpoken(first.paceSecPerKm);
            }
        }
        lastSegmentIndex = 0;
        return new Announcement(AnnouncementKind.START, text);
    }

    public Announcement onPause() {
        resetPaceJudgment();
        return new Announcement(AnnouncementKind.PAUSED, "已暂停");
    }

    public Announcement onResume() {
        resetPaceJudgment();
        return new Announcement(AnnouncementKind.RESUMED, "继续跑步");
    }

    public Announcement onFinish(RunSnapshot snapshot) {
        return new Announcement(AnnouncementKind.FINISH_SUMMARY,
                "本次跑步 " + Formatters.distanceSpoken(snapshot.distanceM)
                        + "，用时 " + Formatters.durationSpoken(snapshot.elapsedMs)
                        + "，平均配速 " + Formatters.paceSpoken(snapshot.avgPaceSecPerKm));
    }

    private void resetPaceJudgment() {
        offPaceSinceMs = -1;
        lastSlowRemindMs = -1;
        offPaceStarted = false;
        wasOffPace = false;
        backOnPaceSinceMs = -1;
    }

    /** Evaluates progress-driven announcements from a snapshot. Returns new announcements only. */
    public List<Announcement> evaluate(RunSnapshot s) {
        List<Announcement> out = new ArrayList<>();
        if (s.state != RunState.RUNNING) {
            lastGpsState = s.gpsState;
            resetPaceJudgment();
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
        lastEvaluateMs = s.elapsedMs;

        // Plan segment switch (only announced when the plan has more than one segment).
        if (s.segmentCount > 1 && s.segmentIndex != lastSegmentIndex && s.segmentIndex > lastSegmentIndex) {
            lastSegmentIndex = s.segmentIndex;
            PlanSegment seg = s.planSegments.get(Math.min(s.segmentIndex, s.planSegments.size() - 1));
            String text = "进入第 " + (s.segmentIndex + 1) + " 段";
            if (seg.paceSecPerKm > 0) text += "，目标配速 " + Formatters.paceSpoken(seg.paceSecPerKm);
            out.add(new Announcement(AnnouncementKind.SEGMENT, text));
            resetPaceJudgment();
        }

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
            double segPace = s.segmentTargetPaceSecPerKm;
            if (segPace > 0) {
                text += "，本段目标配速 " + Formatters.paceSpoken(segPace);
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

        if (!s.goalAchieved) evaluatePace(s, out);
        return out;
    }

    /**
     * Pace judgment: when the current (smoothed) pace is slower than the segment target by more
     * than PACE_TOLERANCE_SEC for PACE_SUSTAIN_MS, remind how far behind; when back within
     * tolerance for PACE_RECOVER_MS after being slow, encourage once.
     */
    private void evaluatePace(RunSnapshot s, List<Announcement> out) {
        double target = s.segmentTargetPaceSecPerKm;
        double pace = s.currentPaceSecPerKm;
        if (target <= 0 || pace <= 0 || s.gpsState != GpsState.OK) {
            offPaceSinceMs = -1;
            backOnPaceSinceMs = -1;
            return;
        }
        long now = s.elapsedMs;
        double over = pace - target;
        if (over > RunConfig.PACE_TOLERANCE_SEC) {
            backOnPaceSinceMs = -1;
            if (!offPaceStarted) {
                offPaceStarted = true;
                offPaceSinceMs = now;
                lastSlowRemindMs = -1;
            }
            if (now - offPaceSinceMs >= RunConfig.PACE_SUSTAIN_MS) {
                if (lastSlowRemindMs < 0) {
                    lastSlowRemindMs = now;
                    wasOffPace = true;
                    int diff = (int) Math.round(over);
                    out.add(new Announcement(AnnouncementKind.PACE_SLOW,
                            "配速比目标慢了 " + diff + " 秒，稍微提一点"));
                } else if (now - lastSlowRemindMs >= RunConfig.PACE_COOLDOWN_MS) {
                    lastSlowRemindMs = now;
                    int diff = (int) Math.round(over);
                    out.add(new Announcement(AnnouncementKind.PACE_SLOW,
                            "还是有点慢，比目标慢了 " + diff + " 秒，加快一点点"));
                }
            }
        } else {
            offPaceStarted = false;
            offPaceSinceMs = -1;
            if (over <= 0 && wasOffPace) {
                if (backOnPaceSinceMs < 0) backOnPaceSinceMs = now;
                if (now - backOnPaceSinceMs >= RunConfig.PACE_RECOVER_MS) {
                    wasOffPace = false;
                    backOnPaceSinceMs = -1;
                    lastSlowRemindMs = -1;
                    out.add(new Announcement(AnnouncementKind.PACE_RECOVERED,
                            "回到目标配速了，做得很好"));
                }
            } else {
                backOnPaceSinceMs = -1;
            }
        }
    }
}