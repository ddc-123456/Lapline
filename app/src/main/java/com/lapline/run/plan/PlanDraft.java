package com.lapline.run.plan;

/** In-memory drafts kept across fragment navigation (fragments are replaced, not put on a back stack). */
public final class PlanDraft {
    private static PlanDraft instance;

    /** Text typed on PlanCreateFragment (kept when visiting AI settings / preview / edit). */
    public String prompt = "";
    /** Plan produced by AI or edited in PlanEdit; shown on preview until saved. */
    public TrainingPlan plan;
    /** Plan id when a flow was started from planning to edit (not saved yet). */
    public long editingPlanId = -1;

    private PlanDraft() {}

    public static synchronized PlanDraft get() {
        if (instance == null) instance = new PlanDraft();
        return instance;
    }

    public void clearAiResult() {
        plan = null;
        editingPlanId = -1;
    }

    public void clearPrompt() {
        prompt = "";
    }

    public void clearAll() {
        prompt = "";
        plan = null;
        editingPlanId = -1;
    }
}
