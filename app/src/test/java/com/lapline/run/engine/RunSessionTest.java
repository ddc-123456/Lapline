package com.lapline.run.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class RunSessionTest {
    private static final double LAT0 = 23.0;
    private static final double LNG0 = 113.0;
    /** GeoUtil.distanceMeters(23,113,24,113) measured by GeoUtilTest (~111194.93 m). */
    private static final double METERS_PER_DEG_LAT = GeoUtil.distanceMeters(23, 113, 24, 113);

    private static TrackPoint at(double northMeters, long timeMs) {
        return new TrackPoint(LAT0 + northMeters / METERS_PER_DEG_LAT, LNG0, 5f, timeMs, 3f);
    }

    @Test
    public void startEmitsStartAnnouncement() {
        RunSession s = new RunSession();
        s.start(RunConfig.distanceKm(5), 1000);
        List<Announcement> out = s.drainPending();
        assertEquals(1, out.size());
        assertEquals(AnnouncementKind.START, out.get(0).kind);
        assertTrue(out.get(0).text.contains("5 公里"));
    }

    @Test
    public void prepareStaysPausedUntilFirstResume() {
        RunSession s = new RunSession();
        s.prepare(RunConfig.distanceKm(5), 1000);
        assertTrue(s.drainPending().isEmpty());
        RunSnapshot ready = s.snapshot(5000);
        assertEquals(RunState.PAUSED, ready.state);
        assertFalse(ready.started);
        assertEquals(0, ready.elapsedMs);
        // Fixes and steps before the first resume must not record anything.
        s.onLocation(at(10, 2000), 2000);
        s.onSteps(5, 2000);
        s.onTick(3000);
        assertEquals(0.0, s.snapshot(5000).distanceM, 0.0);
        assertEquals(0, s.snapshot(5000).totalSteps);
        assertTrue(s.drainPending().isEmpty());

        s.resume(10000);
        List<Announcement> out = s.drainPending();
        assertEquals(1, out.size());
        assertEquals(AnnouncementKind.START, out.get(0).kind);
        RunSnapshot running = s.snapshot(12000);
        assertEquals(RunState.RUNNING, running.state);
        assertTrue(running.started);
        assertEquals(2000, running.elapsedMs);
        s.onLocation(at(0, 11000), 11000);
        s.onLocation(at(5, 12000), 12000);
        assertEquals(5.0, s.snapshot(12000).distanceM, 0.05);
    }

    @Test
    public void readyStateLocksGpsWithoutRecording() {
        RunSession s = new RunSession();
        s.prepare(RunConfig.distanceKm(5), 1000);
        s.onLocation(new TrackPoint(LAT0, LNG0, 5f, 2000, 0f), 2000);
        RunSnapshot snap = s.snapshot(2000);
        assertEquals(GpsState.OK, snap.gpsState);
        assertFalse(snap.started);
        assertEquals(0.0, snap.distanceM, 0.0);
        assertTrue(snap.track.isEmpty());
        assertTrue(s.drainPending().isEmpty());
        // The first fix after 开始 is only the origin, so standing still in ready adds no distance.
        s.resume(5000);
        s.drainPending();
        s.onLocation(at(3, 6000), 6000);
        assertEquals(0.0, s.snapshot(6000).distanceM, 0.0);
        s.onLocation(at(8, 7000), 7000);
        assertEquals(5.0, s.snapshot(7000).distanceM, 0.05);
    }

    @Test
    public void prepareAfterPreviousRunResetsStarted() {
        RunSession s = new RunSession();
        s.start(RunConfig.distanceKm(5), 0);
        s.resume(0);
        s.pause(1000);
        assertTrue(s.hasStarted());
        s.prepare(RunConfig.distanceKm(5), 2000);
        assertFalse(s.hasStarted());
        RunSnapshot snap = s.snapshot(3000);
        assertEquals(RunState.PAUSED, snap.state);
        assertFalse(snap.started);
        assertEquals(0, snap.elapsedMs);
        assertEquals(0.0, snap.distanceM, 0.0);
        assertTrue(s.drainPending().isEmpty());
    }

    @Test
    public void planAnnouncementsStartOnFirstResume() {
        RunSession s = new RunSession();
        s.prepare(new RunConfig(TargetType.DISTANCE, 1000, 500.0), 0);
        assertTrue(s.drainPending().isEmpty());
        s.resume(1000);
        List<Announcement> start = s.drainPending();
        assertEquals(1, start.size());
        assertEquals(AnnouncementKind.START, start.get(0).kind);
        // 500 m interval from the plan config must be live after the first resume.
        long t = 1000;
        for (int i = 1; i <= 110; i++) {
            t = 1000 + i * 1000L;
            s.onLocation(at(i * 5.0, t), t);
        }
        List<Announcement> out = s.drainPending();
        boolean split = false;
        for (Announcement a : out) if (a.kind == AnnouncementKind.KM_SPLIT) split = true;
        assertTrue(split);
    }

    @Test
    public void finishWhilePausedAfterStartStillSummarizes() {
        RunSession s = new RunSession();
        s.prepare(RunConfig.distanceKm(5), 0);
        s.resume(1000);
        s.drainPending();
        for (int i = 1; i <= 5; i++) s.onLocation(at(i * 10.0, 1000 + i * 1000L), 1000 + i * 1000L);
        s.pause(6000);
        s.drainPending();
        s.finish(8000);
        List<Announcement> out = s.drainPending();
        boolean summary = false;
        for (Announcement a : out) if (a.kind == AnnouncementKind.FINISH_SUMMARY) summary = true;
        assertTrue(summary);
        assertTrue(s.snapshot(8000).started);
    }

    @Test
    public void pauseAfterStartThenResumeSaysResume() {
        RunSession s = new RunSession();
        s.prepare(RunConfig.distanceKm(5), 0);
        s.resume(1000);
        s.drainPending();
        s.pause(5000);
        List<Announcement> paused = s.drainPending();
        assertEquals(1, paused.size());
        assertEquals(AnnouncementKind.PAUSED, paused.get(0).kind);
        s.resume(9000);
        List<Announcement> resumed = s.drainPending();
        assertEquals(1, resumed.size());
        assertEquals(AnnouncementKind.RESUMED, resumed.get(0).kind);
    }

    @Test
    public void finishBeforeStartEmitsNoSummary() {
        RunSession s = new RunSession();
        s.prepare(RunConfig.distanceKm(5), 0);
        s.finish(3000);
        assertTrue(s.drainPending().isEmpty());
        RunSnapshot snap = s.snapshot(3000);
        assertEquals(RunState.FINISHED, snap.state);
        assertFalse(snap.started);
    }

    @Test
    public void distanceAccumulatesAndFiltersJumps() {
        RunSession s = new RunSession();
        s.start(RunConfig.distanceKm(5), 1000);
        s.drainPending();
        long t = 1000;
        for (int i = 1; i <= 11; i++) {
            t = 1000 + i * 1000L;
            s.onLocation(at(i * 2.5, t), t);
        }
        assertEquals(25.0, s.snapshot(t).distanceM, 0.05);
        // 500 m in one second is an impossible jump and must be rejected
        s.onLocation(at(525, t + 1000), t + 1000);
        assertEquals(25.0, s.snapshot(t + 1000).distanceM, 0.05);
    }

    @Test
    public void badAccuracyIsFiltered() {
        RunSession s = new RunSession();
        s.start(RunConfig.distanceKm(5), 1000);
        s.drainPending();
        s.onLocation(new TrackPoint(LAT0, LNG0, 50f, 2000, 2f), 2000);
        assertTrue(Double.isNaN(s.snapshot(2000).lastLat));
    }

    @Test
    public void pauseDoesNotAccumulateDistanceOrTime() {
        RunSession s = new RunSession();
        s.start(RunConfig.distanceKm(5), 0);
        s.drainPending();
        for (int i = 1; i <= 11; i++) s.onLocation(at(i * 5.0, i * 1000L), i * 1000L);
        assertEquals(50.0, s.snapshot(10000).distanceM, 0.05);
        s.pause(10000);
        long before = s.snapshot(10000).elapsedMs;
        // paused for 60s: elapsed must not advance, distance must not grow
        assertEquals(before, s.snapshot(70000).elapsedMs);
        s.resume(70000);
        s.drainPending();
        // first fix after resume sets a new origin; second fix 5 m later adds 5 m
        s.onLocation(at(1000, 71000), 71000);
        s.onLocation(at(1005, 72000), 72000);
        RunSnapshot snap = s.snapshot(72000);
        assertEquals(55.0, snap.distanceM, 0.05);
        assertEquals(12000, snap.elapsedMs);
    }

    @Test
    public void kmSplitRecordedAndGoalAnnounced() {
        RunSession s = new RunSession();
        s.start(RunConfig.distanceKm(1), 0);
        s.drainPending();
        long t = 0;
        for (int i = 1; i <= 201; i++) {
            t = i * 1000L;
            s.onLocation(at(i * 5.0, t), t);
        }
        RunSnapshot snap = s.snapshot(t);
        assertEquals(1000.0, snap.distanceM, 0.01);
        assertTrue(snap.goalAchieved);
        assertEquals(1.0f, snap.progress, 0.001f);
        assertEquals(0.0, snap.remaining, 0.01);
        assertEquals(1, snap.splits.size());
        assertEquals(1000.0, snap.splits.get(0).distanceM, 0.01);
        assertEquals(201.0, snap.splits.get(0).paceSecPerKm, 0.1);
        List<Announcement> out = s.onTick(t);
        boolean goalDone = false, km = false, half = false, near = false;
        for (Announcement a : out) {
            if (a.kind == AnnouncementKind.GOAL_DONE) goalDone = true;
            if (a.kind == AnnouncementKind.KM_SPLIT) km = true;
            if (a.kind == AnnouncementKind.HALF) half = true;
            if (a.kind == AnnouncementKind.NEAR_END) near = true;
        }
        assertTrue(goalDone);
        assertTrue(km);
        assertTrue(half);
        assertTrue(near);
        // continuing past goal must not re-announce
        s.onLocation(at(1005, t + 2000), t + 2000);
        List<Announcement> later = s.onTick(t + 2000);
        for (Announcement a : later) assertFalse(a.kind == AnnouncementKind.GOAL_DONE);
        assertEquals(1.0f, s.snapshot(t + 2000).progress, 0.001f);
    }

    @Test
    public void durationGoalAchievesOnTick() {
        RunSession s = new RunSession();
        s.start(RunConfig.durationMinutes(5), 0);
        s.drainPending();
        s.onTick(299000);
        assertFalse(s.snapshot(299000).goalAchieved);
        List<Announcement> tickOut = s.onTick(300000);
        RunSnapshot snap = s.snapshot(300000);
        assertTrue(snap.goalAchieved);
        assertEquals(1.0f, snap.progress, 0.001f);
        boolean done = false;
        for (Announcement a : tickOut) {
            if (a.kind == AnnouncementKind.GOAL_DONE) done = true;
        }
        assertTrue(done);
    }

    @Test
    public void gpsLostAndRestoredAnnounced() {
        RunSession s = new RunSession();
        s.start(RunConfig.distanceKm(5), 0);
        s.drainPending();
        s.onLocation(at(0, 1000), 1000);
        s.onTick(1000);
        List<Announcement> out = s.onTick(17000);
        boolean lost = false;
        for (Announcement a : out) if (a.kind == AnnouncementKind.GPS_LOST) lost = true;
        assertTrue(lost);
        s.onLocation(at(5, 18000), 18000);
        boolean restored = false;
        for (Announcement a : s.drainPending()) {
            if (a.kind == AnnouncementKind.GPS_RESTORED) restored = true;
        }
        assertTrue(restored);
    }

    @Test
    public void finalPartialSplitAddedOnFinish() {
        RunSession s = new RunSession();
        s.start(RunConfig.distanceKm(5), 0);
        s.drainPending();
        for (int i = 1; i <= 51; i++) s.onLocation(at(i * 5.0, i * 1000L), i * 1000L);
        s.finish(50000);
        RunSnapshot snap = s.snapshot(50000);
        assertEquals(RunState.FINISHED, snap.state);
        assertEquals(1, snap.splits.size());
        assertEquals(250.0, snap.splits.get(0).distanceM, 0.05);
    }

    @Test
    public void finishLeavesSummaryAnnouncementForDrain() {
        RunSession s = new RunSession();
        s.start(RunConfig.distanceKm(5), 0);
        s.drainPending();
        for (int i = 1; i <= 5; i++) s.onLocation(at(i * 10.0, i * 1000L), i * 1000L);
        s.finish(5000);
        List<Announcement> out = s.drainPending();
        boolean summary = false;
        for (Announcement a : out) if (a.kind == AnnouncementKind.FINISH_SUMMARY) summary = true;
        assertTrue(summary);
    }

    @Test
    public void resumeAfterLongPauseDoesNotEmitGpsLost() {
        RunSession s = new RunSession();
        s.start(RunConfig.distanceKm(5), 0);
        s.drainPending();
        s.onLocation(at(0, 1000), 1000);
        s.onTick(1000);
        s.pause(2000);
        s.drainPending();
        s.resume(120000);
        s.drainPending();
        List<Announcement> out = s.onTick(121000);
        for (Announcement a : out) {
            assertFalse(a.kind == AnnouncementKind.GPS_LOST);
        }
    }

    @Test
    public void totalStepsResetBetweenRunsAndAvgCadenceTracked() {
        RunSession s = new RunSession();
        s.start(RunConfig.distanceKm(5), 0);
        for (int i = 1; i <= 15; i++) s.onSteps(3, i * 1000L);
        s.onTick(15000);
        RunSnapshot first = s.snapshot(15000);
        assertEquals(45, first.totalSteps);
        assertEquals(180, first.avgCadenceSpm);
        assertEquals(180, first.maxCadenceSpm);
        s.finish(15000);
        s.start(RunConfig.distanceKm(5), 20000);
        assertEquals(0, s.snapshot(20000).totalSteps);
    }

    @Test
    public void minDistanceTargetDoesNotAnnounceNearEndImmediately() {
        RunSession s = new RunSession();
        s.start(RunConfig.distanceKm(0.5), 0);
        s.drainPending();
        s.onTick(1000);
        for (Announcement a : s.drainPending()) {
            assertFalse(a.kind == AnnouncementKind.NEAR_END);
        }
    }

    @Test
    public void durationTargetEqualToNearEndThresholdDoesNotAnnounceImmediately() {
        RunSession s = new RunSession();
        s.start(RunConfig.durationMinutes(5), 0);
        s.drainPending();
        for (Announcement a : s.onTick(1000)) {
            assertFalse(a.kind == AnnouncementKind.NEAR_END);
        }
    }

    @Test
    public void halfKilometerIntervalAnnouncesEveryHalf() {
        RunSession s = new RunSession();
        s.start(new RunConfig(TargetType.DISTANCE, 5000, 500.0), 0);
        s.drainPending();
        // 5 m/s, 160 s => 800 m
        long t = 0;
        for (int i = 1; i <= 160; i++) {
            t = i * 1000L;
            s.onLocation(at(i * 5.0, t), t);
        }
        int halfCount = 0;
        for (Announcement a : s.drainPending()) {
            if (a.kind == AnnouncementKind.KM_SPLIT && a.text.startsWith("已经跑了 500 米")) halfCount++;
        }
        assertEquals(1, halfCount);
        // advance to 1000 m: the next announcement should be the full kilometre
        for (int i = 161; i <= 205; i++) {
            t = i * 1000L;
            s.onLocation(at(i * 5.0, t), t);
        }
        List<Announcement> out = s.drainPending();
        boolean nextHalf = false;
        for (Announcement a : out) {
            if (a.kind == AnnouncementKind.KM_SPLIT && a.text.startsWith("已经跑了 1 公里")) nextHalf = true;
        }
        assertTrue(nextHalf);
        // advance to 1600 m: 1500 m must read "1.5 公里", not "2 公里"
        for (int i = 206; i <= 320; i++) {
            t = i * 1000L;
            s.onLocation(at(i * 5.0, t), t);
        }
        boolean oneAndHalf = false;
        for (Announcement a : s.drainPending()) {
            if (a.kind == AnnouncementKind.KM_SPLIT && a.text.startsWith("已经跑了 1.5 公里")) oneAndHalf = true;
        }
        assertTrue(oneAndHalf);
    }

    @Test
    public void countdownAnnouncesConfiguredRemainingThresholds() {
        RunSession s = new RunSession();
        s.start(new RunConfig(TargetType.DISTANCE, 1000, 1000.0, new int[]{300, 100}), 0);
        s.drainPending();
        long t = 0;
        // 5 m/s up to 950 m => remaining 50 m
        for (int i = 1; i <= 190; i++) {
            t = i * 1000L;
            s.onLocation(at(i * 5.0, t), t);
        }
        java.util.List<String> nearTexts = new java.util.ArrayList<>();
        for (Announcement a : s.drainPending()) {
            if (a.kind == AnnouncementKind.NEAR_END) nearTexts.add(a.text);
        }
        assertEquals(2, nearTexts.size());
        assertTrue(nearTexts.get(0).contains("300 米"));
        assertTrue(nearTexts.get(1).contains("100 米"));
    }

    @Test
    public void defaultCountdownHasAllFiveThresholds() {
        RunSession s = new RunSession();
        s.start(RunConfig.distanceKm(1), 0);
        s.drainPending();
        long t = 0;
        for (int i = 1; i <= 201; i++) {
            t = i * 1000L;
            s.onLocation(at(i * 5.0, t), t);
        }
        int near = 0;
        for (Announcement a : s.drainPending()) if (a.kind == AnnouncementKind.NEAR_END) near++;
        assertEquals(5, near);
    }

    @Test
    public void cadenceTrackerComputesSpm() {
        CadenceTracker c = new CadenceTracker();
        c.resetWindow(0);
        for (int i = 1; i <= 15; i++) c.addSteps(i * 1000L, 3); // 3 steps/s = 180 spm
        assertEquals(180, c.cadenceSpm(15000));
        assertEquals(45, c.totalSteps());
    }

    @Test
    public void paceCalculatorReturnsValueAfterWindow() {
        PaceCalculator p = new PaceCalculator();
        for (int i = 0; i <= 20; i++) p.add(i * 1000L, i * 3.0);
        assertEquals(333.3, p.paceSecPerKm(20000), 1.0);
    }

    @Test
    public void formatters() {
        assertEquals("3.00", Formatters.distanceKm(3000));
        assertEquals("18:24", Formatters.duration(18 * 60 * 1000 + 24 * 1000));
        assertEquals("1:02:03", Formatters.duration(3723000));
        assertEquals("06'08\"", Formatters.pace(368));
        assertEquals("--'--\"", Formatters.pace(-1));
        assertEquals("6 分 8 秒", Formatters.paceSpoken(368));
        assertEquals("3.5 公里", Formatters.distanceSpoken(3500));
        assertEquals("500 米", Formatters.distanceSpoken(500));
        assertEquals("18 分 24 秒", Formatters.durationSpoken(18 * 60 * 1000 + 24 * 1000));
    }
}
