package com.lapline.run.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.lapline.run.engine.RunConfig;
import com.lapline.run.engine.RunSnapshot;
import com.lapline.run.engine.RunState;

import org.junit.Test;

/** The controller bridges the service and UI; the record start time must be the moment 开始 is tapped. */
public class RunControllerTest {
    @Test
    public void startTimeMovesToFirstResumeAndStaysThere() {
        RunController c = RunController.get();
        c.start(RunConfig.distanceKm(5), 1000);
        RunSnapshot ready = c.snapshot(1500);
        assertEquals(RunState.PAUSED, ready.state);
        assertFalse(ready.started);
        assertEquals(1000, c.startTimeMs());

        c.resume(5000);
        assertTrue(c.snapshot(5000).started);
        assertEquals(5000, c.startTimeMs());

        c.pause(8000);
        c.resume(12000);
        assertEquals(5000, c.startTimeMs());

        c.finish(15000);
        assertEquals(RunState.FINISHED, c.snapshot(15000).state);
    }

    @Test
    public void newRunGetsNewSessionId() {
        RunController c = RunController.get();
        c.start(RunConfig.distanceKm(5), 1000);
        int first = c.snapshot(1000).sessionId;
        c.finish(2000);
        c.start(RunConfig.distanceKm(5), 3000);
        int second = c.snapshot(3000).sessionId;
        assertTrue(second > first);
        c.finish(4000);
    }
}
