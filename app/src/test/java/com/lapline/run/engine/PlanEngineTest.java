package com.lapline.run.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Plan segments, segment switch announcements and pace judgment. */
public class PlanEngineTest {
    private static final double LAT0 = 23.0;
    private static final double LNG0 = 113.0;
    private static final double METERS_PER_DEG_LAT = GeoUtil.distanceMeters(23, 113, 24, 113);

    private static TrackPoint at(double northMeters, long timeMs) {
        return new TrackPoint(LAT0 + northMeters / METERS_PER_DEG_LAT, LNG0, 5f, timeMs, 3f);
    }

    private static RunConfig twoSegmentPlan() {
        List<PlanSegment> segs = Arrays.asList(
                new PlanSegment(5000, 360),
                new PlanSegment(5000, 420));
        return new RunConfig(TargetType.DISTANCE, 10000, 1000.0,
                RunConfig.DEFAULT_COUNTDOWN_M, segs, "10公里渐进跑");
    }

    @Test
    public void configRejectsBadSegments() {
        try {
            new RunConfig(TargetType.DISTANCE, 10000, 1000.0, RunConfig.DEFAULT_COUNTDOWN_M,
                    Arrays.asList(new PlanSegment(5000, 360)), null);
            fail("sum mismatch must throw");
        } catch (IllegalArgumentException expected) { }
        try {
            new RunConfig(TargetType.DISTANCE, 10000, 1000.0, RunConfig.DEFAULT_COUNTDOWN_M,
                    Arrays.asList(new PlanSegment(5000, 100), new PlanSegment(5000, 360)), null);
            fail("pace out of range must throw");
        } catch (IllegalArgumentException expected) { }
        try {
            new RunConfig(TargetType.DURATION, 300, 1000.0, RunConfig.DEFAULT_COUNTDOWN_M,
                    Arrays.asList(new PlanSegment(5000, 360)), null);
            fail("duration target with metre segments must throw");
        } catch (IllegalArgumentException expected) { }
    }

    @Test
    public void startAnnouncementMentionsPlanAndFirstSegment() {
        RunSession s = new RunSession();
        s.start(twoSegmentPlan(), 0);
        List<Announcement> out = s.drainPending();
        assertEquals(1, out.size());
        assertTrue(out.get(0).text.contains("10公里渐进跑"));
        assertTrue(out.get(0).text.contains("2 段"));
        assertTrue(out.get(0).text.contains("6 分钟"));
    }

    @Test
    public void snapshotReportsCurrentSegmentAndTargetPace() {
        RunSession s = new RunSession();
        s.start(twoSegmentPlan(), 0);
        s.drainPending();
        long t = 0;
        // 6 m/s => 5000 m at ~834 s; target pace 360 (faster than target: no slow reminder)
        for (int i = 1; i <= 830; i++) {
            t = i * 1000L;
            s.onLocation(at(i * 6.0, t), t);
        }
        RunSnapshot first = s.snapshot(t);
        assertEquals(0, first.segmentIndex);
        assertEquals(2, first.segmentCount);
        assertEquals(360.0, first.segmentTargetPaceSecPerKm, 0.01);
        assertEquals("10公里渐进跑", first.planName);

        for (int i = 831; i <= 840; i++) {
            t = i * 1000L;
            s.onLocation(at(i * 6.0, t), t);
        }
        RunSnapshot second = s.snapshot(t);
        assertEquals(1, second.segmentIndex);
        assertEquals(420.0, second.segmentTargetPaceSecPerKm, 0.01);
        boolean switched = false;
        for (Announcement a : s.drainPending()) {
            if (a.kind == AnnouncementKind.SEGMENT && a.text.contains("第 2 段")
                    && a.text.contains("7 分钟")) switched = true;
        }
        assertTrue(switched);
    }

    @Test
    public void durationPlanSegmentUsesElapsedTime() {
        List<PlanSegment> segs = Arrays.asList(
                new PlanSegment(600, 360),
                new PlanSegment(600, 420));
        RunConfig cfg = new RunConfig(TargetType.DURATION, 1200, 1000.0,
                RunConfig.DEFAULT_COUNTDOWN_M, segs, "20分钟两段");
        RunSession s = new RunSession();
        s.start(cfg, 0);
        s.drainPending();
        s.onTick(599000);
        assertEquals(0, s.snapshot(599000).segmentIndex);
        s.onTick(601000);
        assertEquals(1, s.snapshot(601000).segmentIndex);
        assertEquals(420.0, s.snapshot(601000).segmentTargetPaceSecPerKm, 0.01);
    }

    @Test
    public void continuousSlowPaceRemindsThenEncouragesOnRecovery() {
        List<PlanSegment> segs = Arrays.asList(
                new PlanSegment(5000, 240),
                new PlanSegment(5000, 240));
        RunConfig cfg = new RunConfig(TargetType.DISTANCE, 10000, 1000.0,
                RunConfig.DEFAULT_COUNTDOWN_M, segs, "配速判定");
        RunSession s = new RunSession();
        s.start(cfg, 0);
        s.drainPending();
        long t = 0;
        double dist = 0;
        // 4 m/s => 250 s/km, target 240, over = 10 <= 20 tolerance: no reminders
        for (int i = 1; i <= 60; i++) {
            t = i * 1000L;
            dist += 4.0;
            s.onLocation(at(dist, t), t);
        }
        for (Announcement a : s.drainPending()) {
            assertFalse(a.kind == AnnouncementKind.PACE_SLOW || a.kind == AnnouncementKind.PACE_RECOVERED);
        }
        // slow to 3.6 m/s => 277.8 s/km, over ~38 > 20; run 30 s so the window settles and sustain is met
        List<String> slowTexts = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            t = (60 + i) * 1000L;
            dist += 3.6;
            s.onLocation(at(dist, t), t);
            for (Announcement a : s.drainPending()) {
                if (a.kind == AnnouncementKind.PACE_SLOW) slowTexts.add(a.text);
            }
        }
        assertFalse(slowTexts.isEmpty());
        assertTrue(slowTexts.get(0).contains("慢了"));
        // speed to 4.3 m/s => 232.6 s/km, below target 240: window flushes then recovery is announced
        boolean encouraged = false;
        for (int i = 1; i <= 30; i++) {
            t = (90 + i) * 1000L;
            dist += 4.3;
            s.onLocation(at(dist, t), t);
            for (Announcement a : s.drainPending()) {
                if (a.kind == AnnouncementKind.PACE_RECOVERED && a.text.contains("做得很好")) encouraged = true;
            }
        }
        assertTrue(encouraged);
    }

    @Test
    public void paceReminderRepeatsAfterCooldown() {
        List<PlanSegment> segs = Arrays.asList(
                new PlanSegment(5000, 300),
                new PlanSegment(5000, 300));
        RunConfig cfg = new RunConfig(TargetType.DISTANCE, 10000, 5000.0,
                RunConfig.DEFAULT_COUNTDOWN_M, segs, "冷却");
        RunSession s = new RunSession();
        s.start(cfg, 0);
        s.drainPending();
        long t = 0;
        double dist = 0;
        int slowCount = 0;
        // 3 m/s => 333 s/km, over 33 > 20
        for (int i = 1; i <= 60; i++) {
            t = i * 1000L;
            dist += 3.0;
            s.onLocation(at(dist, t), t);
            for (Announcement a : s.drainPending()) {
                if (a.kind == AnnouncementKind.PACE_SLOW) slowCount++;
            }
        }
        // first reminder ~15 s, second after +30 s cooldown => 2 total in 60 s
        assertEquals(2, slowCount);
    }

    @Test
    public void noPaceJudgmentWhenSegmentHasNoTarget() {
        RunConfig cfg = new RunConfig(TargetType.DISTANCE, 5000, 1000.0,
                RunConfig.DEFAULT_COUNTDOWN_M, null, null);
        RunSession s = new RunSession();
        s.start(cfg, 0);
        s.drainPending();
        long t = 0;
        for (int i = 1; i <= 60; i++) {
            t = i * 1000L;
            s.onLocation(at(i * 3.0, t), t);
        }
        for (Announcement a : s.drainPending()) {
            assertFalse(a.kind == AnnouncementKind.PACE_SLOW || a.kind == AnnouncementKind.PACE_RECOVERED);
        }
    }
}
