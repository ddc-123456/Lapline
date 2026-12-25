package com.lapline.run.ui.plan;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.lapline.run.MainActivity;
import com.lapline.run.R;
import com.lapline.run.ai.AiClient;
import com.lapline.run.ai.AiErrorUi;
import com.lapline.run.ai.AiSettings;
import com.lapline.run.databinding.FragmentPlanPreviewBinding;
import com.lapline.run.databinding.ItemPlanSegmentRowBinding;
import com.lapline.run.engine.PlanSegment;
import com.lapline.run.engine.TargetType;
import com.lapline.run.plan.PlanDraft;
import com.lapline.run.plan.PlanFormatters;
import com.lapline.run.plan.PlanJson;
import com.lapline.run.plan.PlanRepository;
import com.lapline.run.plan.PlanValidator;
import com.lapline.run.plan.TrainingPlan;

import java.util.ArrayList;
import java.util.List;

/** AI result preview: read-only plan summary + clarification / feedback regenerate + save. */
public class PlanPreviewFragment extends Fragment {
    private FragmentPlanPreviewBinding binding;
    private TrainingPlan plan;
    private AiClient.Cancelable regenCall;
    private boolean regenerating;
    private boolean saving;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentPlanPreviewBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.btnPreviewBack.setOnClickListener(v -> onBack());
        binding.btnPreviewEdit.setOnClickListener(v -> onBack());
        binding.btnClarifyBack.setOnClickListener(v -> onBack());
        binding.btnEditPlan.setOnClickListener(v -> openEdit());
        binding.btnSave.setOnClickListener(v -> save());
        binding.aiErrorCard.btnAiRetry.setOnClickListener(v -> regenerate());
        binding.aiErrorCard.btnAiSettings.setOnClickListener(v ->
                openAiSettings());
        binding.etFeedback.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { updateRegenButton(); }
        });
        binding.btnRegen.setOnClickListener(v -> regenerate());
        binding.btnRegenCancel.setOnClickListener(v -> cancelRegen());
        plan = PlanDraft.get().plan;
        render();
    }

    private void updateRegenButton() {
        if (binding == null) return;
        String fb = binding.etFeedback.getText() == null ? "" : binding.etFeedback.getText().toString().trim();
        boolean can = fb.length() >= 2 && !regenerating;
        binding.btnRegen.setBackgroundResource(can ? R.drawable.bg_button_primary : R.drawable.bg_button_secondary);
        binding.btnRegen.setTextColor(getResources().getColor(can ? R.color.white : R.color.ink_muted, null));
        binding.btnRegen.setEnabled(can);
    }

    private void render() {
        if (binding == null) return;
        boolean hasPlan = plan != null && (plan.clarification == null || plan.clarification.isEmpty());
        boolean hasClarification = plan != null && plan.clarification != null && !plan.clarification.isEmpty();
        boolean valid = hasPlan && PlanValidator.validate(plan).isEmpty();

        binding.cardClarify.setVisibility(hasClarification ? View.VISIBLE : View.GONE);
        binding.dockActions.setVisibility(hasPlan ? View.VISIBLE : View.GONE);
        if (hasClarification) binding.tvClarify.setText(plan.clarification);

        int segments = plan == null ? 0 : plan.segments.size();
        if (hasPlan) {
            binding.tvPlanName.setText(plan.name == null || plan.name.isEmpty() ? "训练计划" : plan.name);
            binding.tvPreviewSubtitle.setText(getString(R.string.plan_preview_subtitle, segments));
        } else if (hasClarification) {
            binding.tvPlanName.setText("还想确认一下");
            binding.tvPreviewSubtitle.setText("补充信息后重新生成");
        } else {
            binding.tvPlanName.setText("没有可预览的计划");
            binding.tvPreviewSubtitle.setText("");
        }
        binding.tvPreviewSubtitle.setVisibility(View.VISIBLE);

        binding.cardTarget.setVisibility(hasPlan ? View.VISIBLE : View.GONE);
        binding.cardSegments.setVisibility(hasPlan ? View.VISIBLE : View.GONE);
        binding.cardAnnounce.setVisibility(hasPlan ? View.VISIBLE : View.GONE);
        binding.cardFeedback.setVisibility(hasClarification ? View.GONE : View.VISIBLE);
        binding.btnPreviewEdit.setVisibility(hasPlan ? View.VISIBLE : View.GONE);
        binding.btnSave.setVisibility(hasPlan ? View.VISIBLE : View.GONE);
        binding.btnSave.setEnabled(valid);

        if (hasPlan) renderPlan();
        updateRegenButton();
        updateErrors();
    }

    private void renderPlan() {
        boolean dist = plan.targetType == TargetType.DISTANCE;
        binding.tvTargetTag.setText(dist ? R.string.plan_tag_distance : R.string.plan_tag_duration);
        binding.tvTargetValue.setText(PlanFormatters.targetNumber(plan));
        binding.tvTargetUnit.setText(PlanFormatters.targetUnit(plan));
        binding.tvTargetSegments.setText(getString(R.string.plan_card_segments, plan.segments.size()));

        List<String> errors = PlanValidator.validate(plan);
        if (errors.isEmpty()) {
            binding.tvSummaryState.setText(R.string.plan_preview_match_ok);
            binding.tvSummaryState.setTextColor(getResources().getColor(R.color.teal_deep, null));
        } else {
            binding.tvSummaryState.setText(errors.get(0));
            binding.tvSummaryState.setTextColor(getResources().getColor(R.color.danger_ink, null));
        }

        long estMs = PlanFormatters.estimatedDurationMs(plan);
        double estDist = PlanFormatters.estimatedDistanceM(plan);
        if (dist && estMs > 0) {
            binding.tvEstimate.setVisibility(View.VISIBLE);
            binding.tvEstimate.setText(getString(R.string.plan_preview_est_time,
                    com.lapline.run.engine.Formatters.duration(estMs)));
        } else if (!dist && estDist > 0) {
            binding.tvEstimate.setVisibility(View.VISIBLE);
            binding.tvEstimate.setText(getString(R.string.plan_preview_est_distance,
                    com.lapline.run.engine.Formatters.distanceKm(estDist) + " 公里"));
        } else {
            binding.tvEstimate.setVisibility(View.GONE);
        }

        renderSegments();
        binding.tvTotal.setText(getString(R.string.plan_segments_total_target,
                PlanFormatters.segmentValuePlain(plan, sumSegments()), PlanFormatters.targetWithUnit(plan)));
        binding.tvTotal.setTextColor(getResources().getColor(
                errors.isEmpty() ? R.color.teal_deep : R.color.danger_ink, null));

        binding.tvInterval.setText(PlanFormatters.intervalLabel(plan.announceIntervalM));
        binding.tvCountdown.setText(PlanFormatters.countdownLabel(plan.countdownThresholdsM));
    }

    private double sumSegments() {
        double sum = 0;
        for (PlanSegment s : plan.segments) sum += s.value;
        return sum;
    }

    private void renderSegments() {
        binding.segmentsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        List<String> allErrors = PlanValidator.validate(plan);
        for (int i = 0; i < plan.segments.size(); i++) {
            PlanSegment s = plan.segments.get(i);
            ItemPlanSegmentRowBinding row = ItemPlanSegmentRowBinding.inflate(inflater, binding.segmentsContainer, false);
            row.tvIndex.setText(String.valueOf(i + 1));
            row.tvSegValue.setText(PlanFormatters.segmentValue(plan, s));
            if (s.paceSecPerKm > 0) {
                row.tvSegPace.setText(getString(R.string.plan_segment_pace_at,
                        com.lapline.run.engine.Formatters.pace(s.paceSecPerKm)));
                row.tvSegPace.setTextColor(getResources().getColor(R.color.teal_deep, null));
            } else {
                row.tvSegPace.setText(R.string.plan_segment_no_pace);
                row.tvSegPace.setTextColor(getResources().getColor(R.color.ink_muted, null));
                row.tvSegPace.setTypeface(null, android.graphics.Typeface.NORMAL);
            }
            String estimate = PlanFormatters.segmentEstimate(plan, s);
            row.tvSegEstimate.setText(estimate);
            row.tvSegEstimate.setVisibility(estimate.isEmpty() ? View.GONE : View.VISIBLE);
            // Field-level error for this segment, if any.
            String lead = "第 " + (i + 1) + " 段";
            String segErr = null;
            for (String e : allErrors) {
                if (e.startsWith(lead) && !e.contains("合计")) { segErr = e; break; }
            }
            if (segErr != null) {
                row.tvSegError.setVisibility(View.VISIBLE);
                row.tvSegError.setText(segErr);
                row.tvSegValue.setTextColor(getResources().getColor(R.color.danger_ink, null));
            }
            row.divider.setVisibility(i == plan.segments.size() - 1 ? View.GONE : View.VISIBLE);
            binding.segmentsContainer.addView(row.getRoot());
        }
    }

    private void updateErrors() {
        if (binding == null) return;
        boolean hasPlan = plan != null && (plan.clarification == null || plan.clarification.isEmpty());
        List<String> errors = hasPlan ? PlanValidator.validate(plan) : new ArrayList<>();
        if (errors.isEmpty()) {
            binding.layoutErrors.setVisibility(View.GONE);
            binding.btnSave.setBackgroundResource(R.drawable.bg_button_primary);
            binding.btnSave.setTextColor(getResources().getColor(R.color.white, null));
            return;
        }
        binding.layoutErrors.setVisibility(View.VISIBLE);
        StringBuilder sb = new StringBuilder();
        int shown = Math.min(3, errors.size());
        for (int i = 0; i < shown; i++) {
            if (i > 0) sb.append('\n');
            sb.append(errors.get(i));
        }
        if (errors.size() > shown) sb.append('\n').append(getString(R.string.plan_err_more, errors.size() - shown));
        binding.tvErrors.setText(sb.toString());
        binding.btnSave.setBackgroundResource(R.drawable.bg_button_secondary);
        binding.btnSave.setTextColor(getResources().getColor(R.color.ink_muted, null));
    }

    private void regenerate() {
        if (regenerating || plan == null) return;
        String fb = binding.etFeedback.getText() == null ? "" : binding.etFeedback.getText().toString().trim();
        if (fb.length() < 2) return;
        AiSettings settings = AiSettings.load(requireContext());
        if (!settings.configured()) {
            binding.aiErrorCard.getRoot().setVisibility(View.VISIBLE);
            AiErrorUi.Info info = AiErrorUi.configMissing();
            binding.aiErrorCard.tvAiErrTitle.setText(info.title);
            binding.aiErrorCard.tvAiErrDetail.setText(info.detail);
            binding.aiErrorCard.btnAiSettings.setVisibility(View.VISIBLE);
            return;
        }
        String prompt = PlanDraft.get().prompt;
        regenerating = true;
        binding.aiErrorCard.getRoot().setVisibility(View.GONE);
        binding.etFeedback.setEnabled(false);
        binding.rowRegenIdle.setVisibility(View.GONE);
        binding.rowRegenBusy.setVisibility(View.VISIBLE);
        regenCall = AiClient.generatePlan(settings, prompt, fb, new AiClient.Callback<String>() {
            @Override
            public void onSuccess(String value) {
                if (binding == null || !regenerating) return;
                finishRegen();
                try {
                    TrainingPlan next = PlanJson.parse(value);
                    if (next.name != null && next.name.length() > 30) next.name = next.name.substring(0, 30);
                    PlanDraft.get().plan = next;
                    plan = next;
                    binding.etFeedback.setText("");
                    Toast.makeText(requireContext(), R.string.plan_regenerated, Toast.LENGTH_SHORT).show();
                    render();
                } catch (PlanJson.ParseException e) {
                    showRegenError("parse", e.getMessage());
                }
            }

            @Override
            public void onError(String message) {
                if (binding == null || !regenerating) return;
                finishRegen();
                showRegenError(null, message);
            }
        });
    }

    private void finishRegen() {
        regenerating = false;
        regenCall = null;
        if (binding == null) return;
        binding.etFeedback.setEnabled(true);
        binding.rowRegenIdle.setVisibility(View.VISIBLE);
        binding.rowRegenBusy.setVisibility(View.GONE);
        updateRegenButton();
    }

    private void showRegenError(String kind, String message) {
        AiErrorUi.Info info = AiErrorUi.info(kind, message);
        binding.aiErrorCard.getRoot().setVisibility(View.VISIBLE);
        binding.aiErrorCard.tvAiErrTitle.setText(info.title);
        binding.aiErrorCard.tvAiErrDetail.setText(info.detail);
        binding.aiErrorCard.btnAiSettings.setVisibility(info.showSettings ? View.VISIBLE : View.GONE);
    }

    private void cancelRegen() {
        if (!regenerating) return;
        if (regenCall != null) {
            regenCall.cancel();
            regenCall = null;
        }
        finishRegen();
    }

    private void save() {
        if (plan == null || saving) return;
        if (!PlanValidator.validate(plan).isEmpty()) return;
        saving = true;
        binding.btnSave.setEnabled(false);
        if (regenerating) cancelRegen();
        TrainingPlan toSave = plan.copy();
        final android.app.Activity activity = getActivity();
        final android.content.Context appContext = requireContext().getApplicationContext();
        PlanRepository.get(appContext).save(toSave, id -> {
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                saving = false;
                if (binding != null) {
                    binding.btnSave.setEnabled(true);
                    binding.btnSave.setBackgroundResource(R.drawable.bg_button_primary);
                    binding.btnSave.setTextColor(getResources().getColor(R.color.white, null));
                }
                PlanDraft.get().clearAll();
                Toast.makeText(appContext, R.string.plan_saved, Toast.LENGTH_SHORT).show();
                if (activity instanceof MainActivity) {
                    ((MainActivity) activity).showPlanList(false);
                }
            });
        });
    }

    private void openEdit() {
        if (plan == null) return;
        PlanDraft.get().plan = plan;
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showPlanEdit(MainActivity.EDIT_PREVIEW, -1, MainActivity.EDIT_FROM_PREVIEW);
        }
    }

    private void openAiSettings() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showAiSettings(AiSettingsFragment.ORIGIN_PREVIEW);
        }
    }

    private void onBack() {
        if (regenerating) cancelRegen();
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showPlanCreate(false);
        }
    }

    /** Called by MainActivity on back key. */
    public boolean handleBackKey() {
        onBack();
        return true;
    }

    @Override
    public void onDestroyView() {
        if (regenCall != null) {
            regenCall.cancel();
            regenCall = null;
        }
        regenerating = false;
        super.onDestroyView();
        binding = null;
    }
}
