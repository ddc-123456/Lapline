package com.lapline.run.plan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Announce interval labels and presets shared by the editor, settings and preview pages. */
public class PlanFormattersTest {
    @Test
    public void labelsPresetIntervals() {
        assertEquals("每公里", PlanFormatters.intervalLabel(1000));
        assertEquals("每半公里", PlanFormatters.intervalLabel(500));
        assertEquals("每 1/3 公里", PlanFormatters.intervalLabel(1000.0 / 3.0));
        assertEquals("每 200 米", PlanFormatters.intervalLabel(200));
        assertEquals("每 100 米", PlanFormatters.intervalLabel(100));
    }

    @Test
    public void labelsAiGeneratedIntervals() {
        // The AI prompt asks for 333 for "every 1/3 km"; rounding on save must still read naturally.
        assertEquals("每 1/3 公里", PlanFormatters.intervalLabel(333));
        assertEquals("每 2 公里", PlanFormatters.intervalLabel(2000));
        assertEquals("每 250 米", PlanFormatters.intervalLabel(250));
    }

    @Test
    public void presetDetectionToleratesRounding() {
        for (double v : PlanFormatters.INTERVAL_PRESETS) {
            assertTrue(PlanFormatters.isPresetInterval(v));
        }
        assertTrue(PlanFormatters.isPresetInterval(333));
        assertTrue(PlanFormatters.isPresetInterval(332));
        assertTrue(PlanFormatters.isPresetInterval(335));
        assertFalse(PlanFormatters.isPresetInterval(250));
        assertFalse(PlanFormatters.isPresetInterval(750));
    }

    @Test
    public void boundaryAndNearbyValues() {
        assertEquals("每公里", PlanFormatters.intervalLabel(0));
        assertEquals("每公里", PlanFormatters.intervalLabel(-10));
        assertEquals("每 1500 米", PlanFormatters.intervalLabel(1500));
        assertEquals("每 5 公里", PlanFormatters.intervalLabel(5000));
        assertEquals("每 1/3 公里", PlanFormatters.intervalLabel(333.33));
        assertEquals("每 2 公里", PlanFormatters.intervalLabel(2001));
        assertEquals("每 1990 米", PlanFormatters.intervalLabel(1990));
    }

    @Test
    public void sameIntervalMatchesDisplayedBucket() {
        assertTrue(PlanFormatters.sameInterval(333, 1000.0 / 3.0));
        assertTrue(PlanFormatters.sameInterval(332, 333.33));
        assertTrue(PlanFormatters.sameInterval(1000, 1002));
        assertFalse(PlanFormatters.sameInterval(500, 1000));
        assertFalse(PlanFormatters.sameInterval(250, 200));
    }
}
