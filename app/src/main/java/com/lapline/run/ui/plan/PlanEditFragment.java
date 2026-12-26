package com.lapline.run.ui.plan;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.lapline.run.MainActivity;
import com.lapline.run.R;
import com.lapline.run.databinding.FragmentPlanEditBinding;
import com.lapline.run.databinding.ItemPlanSegmentEditBinding;
import com.lapline.run.engine.PlanSegment;
import com.lapline.run.engine.TargetType;
import com.lapline.run.plan.PlanDraft;
import com.lapline.run.plan.PlanFormatters;
import com.lapline.run.plan.PlanRepository;
import com.lapline.run.plan.PlanValidator;
import com.lapline.run.plan.TrainingPlan;
import com.lapline.run.util.AppPrefs;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Visual form editor for a training plan: name, goal, segments with optional pace, announce settings. */
public class PlanEditFragment extends Fragment {
    private static final String ARG_MODE = "mode";
    private static final String ARG_PLAN_ID = "planId";
    private static final String ARG_ORIGIN = "origin";

    private FragmentPlanEditBinding binding;
    private TrainingPlan plan;
    private String mode;
    private String origin;
    private boolean loading;
    private boolean dirty;
    private boolean attemptedSave;
    private boolean saving;
    private final List<SegmentRow> rows = new ArrayList<>();

    private static final class SegmentRow {
        ItemPlanSegmentEditBinding b;
        boolean updating;
    }

    public static PlanEditFragment newInstance(String mode, long planId, String origin) {
        PlanEditFragment f = new PlanEditFragment();
        Bundle b = new Bundle();
        b.putString(ARG_MODE, mode);
        b.putLong(ARG_PLAN_ID, planId);
        b.putString(ARG_ORIGIN, origin);
        f.setArguments(b);
        return f;
    }

    private String mode() {
        return getArguments() == null ? MainActivity.EDIT_NEW : getArguments().getString(ARG_MODE, MainActivity.EDIT_NEW);
    }

    private String origin() {
        return getArguments() == null ? MainActivity.EDIT_FROM_LIST : getArguments().getString(ARG_ORIGIN, MainActivity.EDIT_FROM_LIST);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentPlanEditBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mode = mode();
        origin = origin();
        binding.btnEditBack.setOnClickListener(v -> onBack());
        binding.segDistance.setOnClickListener(v -> onTargetTypeClicked(TargetType.DISTANCE));
        binding.segDuration.setOnClickListener(v -> onTargetTypeClicked(TargetType.DURATION));
        binding.btnAddSegment.setOnClickListener(v -> addSegment());
        binding.btnSave.setOnClickListener(v -> save());
        binding.rowDelete.setOnClickListener(v -> confirmDelete());
        bindCountdown(binding.swCd500, 500);
        bindCountdown(binding.swCd400, 400);
        bindCountdown(binding.swCd300, 300);
        bindCountdown(binding.swCd200, 200);
        bindCountdown(binding.swCd100, 100);
        binding.etName.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                if (loading || plan == null) return;
                plan.name = s == null ? "" : s.toString().trim();
                markDirty();
                refreshValidation();
            }
        });
        binding.etTarget.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                if (loading || plan == null) return;
                Double v = parseTarget(s == null ? "" : s.toString());
                plan.targetValue = v == null ? 0 : v;
                // Single segment follows the goal so manual creation stays valid by default.
                if (rows.size() == 1 && v != null) {
                    rows.get(0).updating = true;
                    rows.get(0).b.etSegValue.setText(formatSegmentInput(v));
                    rows.get(0).updating = false;
                    syncSegment(0, rows.get(0).b.etSegValue.getText().toString());
                }
                markDirty();
                refreshValidation();
            }
        });

        loadPlan();
    }

    private void loadPlan() {
        loading = true;
        if (MainActivity.EDIT_EXISTING.equals(mode)) {
            long id = getArguments() == null ? -1 : getArguments().getLong(ARG_PLAN_ID, -1);
            // A saved record normally carries the concrete origin; a crash-restored entry keeps the default and is fine.
            final android.app.Activity activity = getActivity();
            final android.content.Context appContext = requireContext().getApplicationContext();
            PlanRepository.get(appContext).find(id, found -> {
                if (activity == null) return;
                activity.runOnUiThread(() -> {
                    if (binding == null || !isAdded()) return;
                    if (found == null) {
                        Toast.makeText(appContext, R.string.plan_err_unknown, Toast.LENGTH_SHORT).show();
                        navigateBack();
                        return;
                    }
                    plan = found.copy();
                    initFromPlan();
                });
            });
            return;
        }
        if (MainActivity.EDIT_PREVIEW.equals(mode) && PlanDraft.get().plan != null) {
            plan = PlanDraft.get().plan.copy();
        } else {
            if (MainActivity.EDIT_PREVIEW.equals(mode)) {
                mode = MainActivity.EDIT_NEW;
                origin = MainActivity.EDIT_FROM_LIST;
            }
            plan = PlanRepository.blank();
            plan.announceIntervalM = AppPrefs.announceIntervalM(requireContext());
            plan.countdownThresholdsM = AppPrefs.countdownThresholdsM(requireContext());
        }
        initFromPlan();
    }

    private void initFromPlan() {
        if (plan.name == null) plan.name = "";
        loading = true;
        dirty = false;
        attemptedSave = false;
        boolean isNew = MainActivity.EDIT_NEW.equals(mode);
        binding.tvSource.setVisibility(View.VISIBLE);
        binding.tvSource.setText(MainActivity.EDIT_PREVIEW.equals(mode) ? R.string.plan_source_ai
                : isNew ? R.string.plan_source_manual : R.string.plan_source_manual);
        binding.tvKicker.setText(isNew ? R.string.plan_edit_kicker_new : R.string.plan_edit_kicker_edit);
        binding.tvTitle.setText(isNew ? R.string.plan_edit_title_new : R.string.plan_edit_title_edit);
        binding.tvSubtitle.setText(isNew ? R.string.plan_edit_subtitle_new : R.string.plan_edit_subtitle);
        binding.rowDelete.setVisibility(MainActivity.EDIT_EXISTING.equals(mode) ? View.VISIBLE : View.GONE);

        binding.etName.setText(plan.name == null ? "" : plan.name);
        boolean dist = plan.targetType == TargetType.DISTANCE;
        binding.etTarget.setInputType(InputType.TYPE_CLASS_NUMBER | (dist ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
        binding.etTarget.setHint(dist ? R.string.plan_edit_target_hint_distance : R.string.plan_edit_target_hint_duration);
        binding.tvTargetUnit.setText(dist ? R.string.plan_edit_target_distance_unit : R.string.plan_edit_target_duration_unit);
        binding.etTarget.setText(dist
                ? formatSegmentInput(plan.targetValue)
                : String.valueOf(Math.round(plan.targetValue / 60.0)));
        renderIntervalOptions();
        syncCountdownSwitches();
        loading = false;

        renderTypeSegment();
        renderSegments();
        refreshValidation();
    }

    private void renderIntervalOptions() {
        if (binding == null || plan == null) return;
        binding.layoutIntervalOptions.removeAllViews();
        List<Double> values = new ArrayList<>();
        for (double v : PlanFormatters.INTERVAL_PRESETS) values.add(v);
        if (!PlanFormatters.isPresetInterval(plan.announceIntervalM)) values.add(plan.announceIntervalM);
        for (double v : values) {
            TextView chip = new TextView(requireContext());
            chip.setText(PlanFormatters.intervalLabel(v));
            chip.setGravity(android.view.Gravity.CENTER);
            chip.setTextSize(13);
            chip.setTypeface(null, android.graphics.Typeface.BOLD);
            int padH = dp(12);
            int padV = dp(8);
            chip.setPadding(padH, padV, padH, padV);
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(8));
            chip.setLayoutParams(lp);
            boolean selected = PlanFormatters.sameInterval(v, plan.announceIntervalM);
            chip.setBackgroundResource(selected ? R.drawable.bg_preset_on : R.drawable.bg_preset);
            chip.setTextColor(getResources().getColor(selected ? R.color.white : R.color.ink, null));
            chip.setOnClickListener(x -> {
                if (plan == null) return;
                plan.announceIntervalM = v;
                markDirty();
                renderIntervalOptions();
            });
            binding.layoutIntervalOptions.addView(chip);
        }
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private void syncCountdownSwitches() {
        binding.swCd500.setChecked(contains(plan.countdownThresholdsM, 500));
        binding.swCd400.setChecked(contains(plan.countdownThresholdsM, 400));
        binding.swCd300.setChecked(contains(plan.countdownThresholdsM, 300));
        binding.swCd200.setChecked(contains(plan.countdownThresholdsM, 200));
        binding.swCd100.setChecked(contains(plan.countdownThresholdsM, 100));
    }

    private void bindCountdown(android.widget.Switch sw, int thresholdM) {
        sw.setChecked(plan != null && contains(plan.countdownThresholdsM, thresholdM));
        sw.setOnCheckedChangeListener((b, on) -> {
            if (loading || plan == null) return;
            plan.countdownThresholdsM = toggled(plan.countdownThresholdsM, thresholdM, on);
            markDirty();
        });
    }

    private static boolean contains(int[] arr, int v) {
        if (arr == null) return false;
        for (int x : arr) if (x == v) return true;
        return false;
    }

    private static int[] toggled(int[] arr, int v, boolean on) {
        java.util.TreeSet<Integer> set = new java.util.TreeSet<>();
        if (arr != null) for (int x : arr) if (x > 0) set.add(x);
        if (on) set.add(v); else set.remove(v);
        int[] out = new int[set.size()];
        int i = 0;
        for (Integer x : set.descendingSet()) out[i++] = x;
        return out;
    }

    private void renderTypeSegment() {
        boolean dist = plan.targetType == TargetType.DISTANCE;
        binding.segDistance.setBackgroundResource(dist ? R.drawable.bg_seg_on : 0);
        binding.segDuration.setBackgroundResource(dist ? 0 : R.drawable.bg_seg_on);
        binding.segDistance.setTextColor(getResources().getColor(dist ? R.color.ink : R.color.ink_muted, null));
        binding.segDuration.setTextColor(getResources().getColor(dist ? R.color.ink_muted : R.color.ink, null));
        binding.segDistance.setTypeface(null, dist ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        binding.segDuration.setTypeface(null, dist ? android.graphics.Typeface.NORMAL : android.graphics.Typeface.BOLD);
    }

    private void onTargetTypeClicked(TargetType next) {
        if (plan == null || plan.targetType == next) return;
        if (plan.segments.size() > 1) {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.plan_edit_switch_title)
                    .setMessage(R.string.plan_edit_switch_msg)
                    .setPositiveButton(R.string.plan_edit_switch_yes, (d, w) -> applyTargetType(next))
                    .setNegativeButton(R.string.settings_cancel, null)
                    .show();
        } else {
            applyTargetType(next);
        }
    }

    private void applyTargetType(TargetType next) {
        double keepPace = 0;
        if (!plan.segments.isEmpty()) {
            double p = plan.segments.get(0).paceSecPerKm;
            if (p >= com.lapline.run.engine.RunConfig.PACE_MIN_SEC_PER_KM
                    && p <= com.lapline.run.engine.RunConfig.PACE_MAX_SEC_PER_KM) {
                keepPace = p;
            }
        }
        plan.targetType = next;
        if (next == TargetType.DISTANCE) {
            plan.targetValue = 5000;
        } else {
            plan.targetValue = 1800;
        }
        plan.segments.clear();
        plan.segments.add(new PlanSegment(plan.targetValue, keepPace));
        loading = true;
        boolean dist = next == TargetType.DISTANCE;
        binding.etTarget.setInputType(InputType.TYPE_CLASS_NUMBER | (dist ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
        binding.etTarget.setHint(dist ? R.string.plan_edit_target_hint_distance : R.string.plan_edit_target_hint_duration);
        binding.tvTargetUnit.setText(dist ? R.string.plan_edit_target_distance_unit : R.string.plan_edit_target_duration_unit);
        binding.etTarget.setText(dist ? formatSegmentInput(plan.targetValue) : String.valueOf(Math.round(plan.targetValue / 60.0)));
        loading = false;
        renderTypeSegment();
        renderSegments();
        markDirty();
        refreshValidation();
    }

    private void renderSegments() {
        binding.segmentsContainer.removeAllViews();
        rows.clear();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = 0; i < plan.segments.size(); i++) {
            addSegmentRow(inflater, i, plan.segments.get(i));
        }
        boolean max = plan.segments.size() >= PlanValidator.MAX_SEGMENTS;
        binding.btnAddSegment.setEnabled(!max);
        binding.btnAddSegment.setAlpha(max ? 0.45f : 1f);
        binding.tvSegmentMax.setVisibility(max ? View.VISIBLE : View.GONE);
    }

    private void addSegmentRow(LayoutInflater inflater, int index, PlanSegment seg) {
        final int idx = index;
        ItemPlanSegmentEditBinding row = ItemPlanSegmentEditBinding.inflate(inflater, binding.segmentsContainer, false);
        SegmentRow sr = new SegmentRow();
        sr.b = row;
        rows.add(sr);
        row.tvSegIndex.setText(getString(R.string.plan_edit_segment_index, idx + 1));
        boolean dist = plan.targetType == TargetType.DISTANCE;
        row.tvSegUnit.setText(dist ? R.string.plan_edit_target_distance_unit : R.string.plan_edit_target_duration_unit);
        row.etSegValue.setInputType(InputType.TYPE_CLASS_NUMBER | (dist ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
        row.etSegValue.setText(formatSegmentInput(seg.value));
        if (seg.paceSecPerKm > 0) {
            int total = (int) Math.round(seg.paceSecPerKm);
            row.etPaceMin.setText(String.valueOf(total / 60));
            row.etPaceSec.setText(String.format(Locale.US, "%02d", total % 60));
        } else {
            row.etPaceMin.setText("");
            row.etPaceSec.setText("");
        }
        row.tvSegRemove.setVisibility(plan.segments.size() <= 1 ? View.GONE : View.VISIBLE);
        row.tvSegRemove.setOnClickListener(v -> removeSegment(idx));
        TextWatcher w = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                if (sr.updating || loading) return;
                syncSegmentRows(idx);
                markDirty();
                refreshValidation();
            }
        };
        row.etSegValue.addTextChangedListener(w);
        row.etPaceMin.addTextChangedListener(w);
        row.etPaceSec.addTextChangedListener(w);
        binding.segmentsContainer.addView(row.getRoot());
    }

    private void syncSegment(int index, String valueText) {
        updateSegment(index, valueText);
    }

    private void syncSegmentRows(int index) {
        if (index < 0 || index >= rows.size()) return;
        SegmentRow r = rows.get(index);
        updateSegment(index, r.b.etSegValue.getText().toString());
    }

    private void updateSegment(int index, String valueText) {
        if (index < 0 || index >= plan.segments.size()) return;
        SegmentRow r = rows.get(index);
        Double v = parseSegment(valueText, plan.targetType);
        int totalPace = 0;
        String paceText = r.b.etPaceMin.getText().toString().trim();
        String secText = r.b.etPaceSec.getText().toString().trim();
        if (!paceText.isEmpty() || !secText.isEmpty()) {
            int m = parseIntOr(paceText, 0);
            int s = parseIntOr(secText, 0);
            totalPace = m * 60 + s;
            if (s > 59) totalPace = -1;
        }
        plan.segments.set(index, new PlanSegment(v == null ? 0 : v, totalPace <= 0 ? 0 : totalPace));
        if (totalPace < 0) {
            // Mark with an out-of-range pace so the validator reports it.
            plan.segments.set(index, new PlanSegment(v == null ? 0 : v, 901));
        }
    }

    private int parseIntOr(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return def;
        }
    }

    private void removeSegment(int index) {
        if (index < 0 || index >= plan.segments.size() || plan.segments.size() <= 1) return;
        plan.segments.remove(index);
        renderSegments();
        markDirty();
        refreshValidation();
    }

    private void addSegment() {
        if (plan == null || plan.segments.size() >= PlanValidator.MAX_SEGMENTS) return;
        double sum = 0;
        for (PlanSegment s : plan.segments) sum += s.value;
        double rest = plan.targetValue - sum;
        double value;
        if (plan.targetType == TargetType.DISTANCE) {
            value = rest >= 100 ? rest : 100;
        } else {
            value = rest >= 30 ? rest : 30;
        }
        plan.segments.add(new PlanSegment(value, 0));
        renderSegments();
        markDirty();
        refreshValidation();
    }

    private Double parseTarget(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return null;
        try {
            double v = Double.parseDouble(s);
            if (Double.isNaN(v) || Double.isInfinite(v)) return null;
            return plan.targetType == TargetType.DISTANCE ? v * 1000.0 : v * 60.0;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Double parseSegment(String raw, TargetType type) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return null;
        try {
            double v = Double.parseDouble(s);
            if (Double.isNaN(v) || Double.isInfinite(v)) return null;
            return type == TargetType.DISTANCE ? v * 1000.0 : v * 60.0;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String formatSegmentInput(double value) {
        if (plan.targetType == TargetType.DISTANCE) return String.format(Locale.US, "%.2f", value / 1000.0);
        return String.valueOf(Math.round(value / 60.0));
    }

    private void markDirty() {
        dirty = true;
    }

    private void refreshValidation() {
        if (binding == null || plan == null) return;
        boolean dist = plan.targetType == TargetType.DISTANCE;
        // On a freshly opened blank form, don't paint every empty field red before the user has touched anything.
        boolean showErrors = attemptedSave || dirty || !MainActivity.EDIT_NEW.equals(mode);

        // Name
        boolean nameEmpty = plan.name == null || plan.name.trim().isEmpty();
        binding.etName.setBackgroundResource(nameEmpty && showErrors ? R.drawable.bg_field_error : R.drawable.bg_field);
        binding.tvNameError.setVisibility(nameEmpty && showErrors ? View.VISIBLE : View.GONE);

        // Target
        List<String> errors = PlanValidator.validate(plan);
        boolean targetBad = plan.targetValue <= 0
                || (dist ? (plan.targetValue < 500 || plan.targetValue > 100000)
                : (plan.targetValue < 300 || plan.targetValue > 36000));
        binding.etTarget.setBackgroundResource(targetBad && showErrors ? R.drawable.bg_field_error : R.drawable.bg_field);
        String targetErr = null;
        if (targetBad && showErrors) {
            if (plan.targetValue <= 0) {
                targetErr = getString(R.string.plan_err_target_empty);
            } else if (dist) {
                targetErr = getString(R.string.plan_err_target_distance);
            } else {
                targetErr = getString(R.string.plan_err_target_duration);
            }
        }
        binding.tvTargetError.setVisibility(targetErr != null ? View.VISIBLE : View.GONE);
        if (targetErr != null) binding.tvTargetError.setText(targetErr);

        // Segments
        for (int i = 0; i < rows.size(); i++) {
            SegmentRow r = rows.get(i);
            PlanSegment seg = i < plan.segments.size() ? plan.segments.get(i) : null;
            String valueRaw = r.b.etSegValue.getText().toString().trim();
            String segErr = null;
            boolean valueBad = false;
            boolean paceBad = false;
            if (seg == null) {
                segErr = dist ? getString(R.string.plan_err_seg_empty_distance, i + 1)
                        : getString(R.string.plan_err_seg_empty_duration, i + 1);
                valueBad = true;
            } else {
                if (valueRaw.isEmpty() || seg.value <= 0) {
                    segErr = dist ? getString(R.string.plan_err_seg_empty_distance, i + 1)
                            : getString(R.string.plan_err_seg_empty_duration, i + 1);
                    valueBad = true;
                } else if (dist && seg.value < PlanValidator.MIN_SEGMENT_DISTANCE_M) {
                    segErr = getString(R.string.plan_err_seg_distance, i + 1);
                    valueBad = true;
                } else if (dist && seg.value > 100000) {
                    segErr = getString(R.string.plan_err_seg_distance, i + 1);
                    valueBad = true;
                } else if (!dist && seg.value < PlanValidator.MIN_SEGMENT_DURATION_SEC) {
                    segErr = getString(R.string.plan_err_seg_duration, i + 1);
                    valueBad = true;
                } else if (!dist && seg.value > 36000) {
                    segErr = getString(R.string.plan_err_seg_duration, i + 1);
                    valueBad = true;
                }
                String paceMinRaw = r.b.etPaceMin.getText().toString().trim();
                String paceSecRaw = r.b.etPaceSec.getText().toString().trim();
                boolean hasPace = !paceMinRaw.isEmpty() || !paceSecRaw.isEmpty();
                if (hasPace) {
                    int m = parseIntOr(paceMinRaw, 0);
                    int s = parseIntOr(paceSecRaw, 0);
                    int total = m * 60 + s;
                    boolean ok = s <= 59 && total >= 150 && total <= 900;
                    if (!ok) {
                        paceBad = true;
                        if (segErr == null) segErr = getString(R.string.plan_err_seg_pace, i + 1);
                    }
                }
            }
            if (!showErrors) {
                segErr = null;
                paceBad = false;
            }
            r.b.etSegValue.setBackgroundResource(valueBad && showErrors ? R.drawable.bg_field_error : R.drawable.bg_field);
            r.b.etPaceMin.setBackgroundResource(paceBad ? R.drawable.bg_field_error : R.drawable.bg_field);
            r.b.etPaceSec.setBackgroundResource(paceBad ? R.drawable.bg_field_error : R.drawable.bg_field);
            r.b.tvSegError.setVisibility(segErr != null ? View.VISIBLE : View.GONE);
            if (segErr != null) r.b.tvSegError.setText(segErr);
        }

        // Total line
        double sum = 0;
        for (PlanSegment s : plan.segments) sum += s.value;
        boolean sumOk = Math.abs(sum - plan.targetValue) <= 1.0 && plan.targetValue > 0;
        String totalBase = getString(R.string.plan_segments_total, PlanFormatters.segmentValuePlain(plan, sum));
        binding.tvTotal.setText(sumOk ? totalBase + " " + getString(R.string.plan_edit_total_ok) : totalBase);
        binding.tvTotal.setTextColor(getResources().getColor(sumOk ? R.color.teal_deep : R.color.danger_ink, null));

        boolean ok = errors.isEmpty();
        binding.btnSave.setBackgroundResource(ok ? R.drawable.bg_button_primary : R.drawable.bg_button_secondary);
        binding.btnSave.setTextColor(getResources().getColor(ok ? R.color.white : R.color.ink_muted, null));
        binding.btnSave.setEnabled(ok);

        if (!errors.isEmpty() && showErrors) {
            binding.layoutErrors.setVisibility(View.VISIBLE);
            StringBuilder sb = new StringBuilder();
            int shown = Math.min(3, errors.size());
            for (int i = 0; i < shown; i++) {
                if (i > 0) sb.append('\n');
                sb.append(errors.get(i));
            }
            if (errors.size() > shown) sb.append('\n').append(getString(R.string.plan_err_more, errors.size() - shown));
            binding.tvErrors.setText(sb.toString());
        } else {
            binding.layoutErrors.setVisibility(View.GONE);
        }
    }

    private void save() {
        if (plan == null || !isAdded() || saving) return;
        attemptedSave = true;
        refreshValidation();
        if (!PlanValidator.validate(plan).isEmpty()) return;
        saving = true;
        binding.btnSave.setEnabled(false);
        TrainingPlan toSave = plan.copy();
        toSave.name = plan.name == null ? "" : plan.name.trim();
        if (toSave.id <= 0 && MainActivity.EDIT_EXISTING.equals(mode)) {
            toSave.id = getArguments() == null ? 0 : getArguments().getLong(ARG_PLAN_ID, 0);
        }
        final android.app.Activity activity = getActivity();
        final android.content.Context appContext = requireContext().getApplicationContext();
        PlanRepository.get(appContext).save(toSave, id -> {
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                saving = false;
                if (binding == null || !isAdded()) return;
                PlanDraft.get().clearAll();
                Toast.makeText(appContext, R.string.plan_saved, Toast.LENGTH_SHORT).show();
                if (activity instanceof MainActivity) {
                    ((MainActivity) activity).showPlanList(false);
                }
            });
        });
    }

    private void confirmDelete() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.plan_delete_title)
                .setMessage(R.string.plan_delete_msg)
                .setPositiveButton(R.string.plan_delete_yes, (d, w) -> {
                    long id = plan == null ? -1 : plan.id;
                    if (id <= 0 && getArguments() != null) id = getArguments().getLong(ARG_PLAN_ID, -1);
                    if (id > 0) PlanRepository.get(requireContext()).delete(id);
                    PlanDraft.get().clearAll();
                    Toast.makeText(requireContext(), R.string.plan_deleted, Toast.LENGTH_SHORT).show();
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).showPlanList(false);
                    }
                })
                .setNegativeButton(R.string.settings_cancel, null)
                .show();
    }

    private void onBack() {
        if (dirty) {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.discard_title)
                    .setMessage(R.string.discard_msg)
                    .setPositiveButton(R.string.discard_yes, (d, w) -> navigateBack())
                    .setNegativeButton(R.string.discard_no, null)
                    .show();
        } else {
            navigateBack();
        }
    }

    /** Called by MainActivity on back key. */
    public boolean handleBackKey() {
        onBack();
        return true;
    }

    private void navigateBack() {
        if (!(getActivity() instanceof MainActivity)) return;
        MainActivity a = (MainActivity) getActivity();
        if (MainActivity.EDIT_FROM_CREATE.equals(origin)) {
            a.showPlanCreate(false);
        } else if (MainActivity.EDIT_FROM_PREVIEW.equals(origin)) {
            a.showPlanPreview(false);
        } else {
            a.showPlanList(false);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
        rows.clear();
    }
}
