package com.lapline.run.plan;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.lapline.run.engine.PlanSegment;
import com.lapline.run.engine.TargetType;

import org.junit.Test;

import java.util.List;

/** Shared plan validation rules used by preview, editor and loading. */
public class PlanValidatorTest {
    private static TrainingPlan distancePlan() {
        TrainingPlan p = new TrainingPlan();
        p.name = "周末 10 公里";
        p.targetType = TargetType.DISTANCE;
        p.targetValue = 10000;
        p.segments.add(new PlanSegment(5000, 360));
        p.segments.add(new PlanSegment(5000, 420));
        return p;
    }

    @Test
    public void acceptsValidDistancePlan() {
        List<String> errors = PlanValidator.validate(distancePlan());
        assertTrue(errors.toString(), errors.isEmpty());
    }

    @Test
    public void acceptsValidDurationPlan() {
        TrainingPlan p = new TrainingPlan();
        p.name = "30 分钟轻松跑";
        p.targetType = TargetType.DURATION;
        p.targetValue = 1800;
        p.announceIntervalM = 500;
        p.countdownThresholdsM = new int[]{500, 100};
        p.segments.add(new PlanSegment(900, 0));
        p.segments.add(new PlanSegment(900, 380));
        assertTrue(PlanValidator.validate(p).isEmpty());
    }

    @Test
    public void rejectsEmptyNameAndPelativeArray() {
        TrainingPlan p = distancePlan();
        p.name = "  ";
        assertFalse(PlanValidator.validate(p).isEmpty());
        p.name = "a".repeat(31);
        assertFalse(PlanValidator.validate(p).isEmpty());
    }

    @Test
    public void rejectsGoalOutOfRange() {
        TrainingPlan p = distancePlan();
        p.targetValue = 100;
        p.segments.clear();
        p.segments.add(new PlanSegment(100, 0));
        assertFalse(PlanValidator.validate(p).isEmpty());

        TrainingPlan q = distancePlan();
        q.targetType = TargetType.DURATION;
        q.targetValue = 60;
        q.segments.clear();
        q.segments.add(new PlanSegment(60, 0));
        assertFalse(PlanValidator.validate(q).isEmpty());
    }

    @Test
    public void rejectsSegmentSumMismatch() {
        TrainingPlan p = distancePlan();
        p.segments.set(1, new PlanSegment(4950, 0));
        List<String> errors = PlanValidator.validate(p);
        assertFalse(errors.isEmpty());
        assertTrue(errors.get(0).contains("合计"));
    }

    @Test
    public void allowsSmallRoundingSlackWithinOneMeter() {
        TrainingPlan p = distancePlan();
        p.segments.set(1, new PlanSegment(5000.5, 0));
        p.targetValue = 10000.2;
        assertTrue(PlanValidator.validate(p).isEmpty());
    }

    @Test
    public void rejectsPaceOutOfRange() {
        TrainingPlan p = distancePlan();
        p.segments.set(0, new PlanSegment(5000, 100));
        assertFalse(PlanValidator.validate(p).isEmpty());
        p.segments.set(0, new PlanSegment(5000, 1000));
        assertFalse(PlanValidator.validate(p).isEmpty());
    }

    @Test
    public void rejectsTooShortSegmentAndTooManySegments() {
        TrainingPlan p = distancePlan();
        p.targetValue = 5050;
        p.segments.set(0, new PlanSegment(50, 0));
        p.segments.set(1, new PlanSegment(5000, 0));
        assertFalse(PlanValidator.validate(p).isEmpty());

        TrainingPlan many = new TrainingPlan();
        many.name = "many";
        many.targetType = TargetType.DISTANCE;
        many.targetValue = 2100;
        for (int i = 0; i < 21; i++) many.segments.add(new PlanSegment(100, 0));
        assertFalse(PlanValidator.validate(many).isEmpty());
    }

    @Test
    public void rejectsClarificationOnlyPlan() {
        TrainingPlan p = new TrainingPlan();
        p.clarification = "你想跑多远？";
        assertFalse(PlanValidator.validate(p).isEmpty());
    }

    @Test
    public void reportsPaceTargets() {
        assertTrue(PlanValidator.hasPaceTargets(distancePlan()));
        TrainingPlan none = distancePlan();
        none.segments.set(0, new PlanSegment(5000, 0));
        none.segments.set(1, new PlanSegment(5000, 0));
        assertFalse(PlanValidator.hasPaceTargets(none));
    }
}
