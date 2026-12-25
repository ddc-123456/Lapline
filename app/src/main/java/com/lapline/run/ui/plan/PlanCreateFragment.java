package com.lapline.run.ui.plan;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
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
import com.lapline.run.databinding.FragmentPlanCreateBinding;
import com.lapline.run.plan.PlanDraft;
import com.lapline.run.plan.PlanJson;
import com.lapline.run.plan.TrainingPlan;

/** New plan: natural-language description -> AI generation with cancel/error handling, or manual creation. */
public class PlanCreateFragment extends Fragment {
    private FragmentPlanCreateBinding binding;
    private AiClient.Cancelable request;
    private boolean generating;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentPlanCreateBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.btnCreateBack.setOnClickListener(v -> onBack());
        binding.tvAiStatus.setOnClickListener(v -> openAiSettings());
        binding.btnGenerate.setOnClickListener(v -> {
            if (generating) return;
            String prompt = text();
            if (prompt.length() < 2) {
                Toast.makeText(requireContext(), R.string.plan_create_hint, Toast.LENGTH_SHORT).show();
                return;
            }
            if (!AiSettings.load(requireContext()).configured()) {
                showConfigDialog();
                return;
            }
            generate(prompt);
        });
        binding.btnManual.setOnClickListener(v -> {
            if (generating) return;
            PlanDraft.get().clearAiResult();
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).showPlanEdit(MainActivity.EDIT_NEW, -1, MainActivity.EDIT_FROM_CREATE);
            }
        });
        binding.btnCancelGenerating.setOnClickListener(v -> cancelGeneration());
        binding.aiErrorCard.btnAiRetry.setOnClickListener(v -> {
            String prompt = text();
            if (prompt.length() >= 2) generate(prompt);
        });
        binding.aiErrorCard.btnAiSettings.setOnClickListener(v -> openAiSettings());

        binding.etPrompt.setText(PlanDraft.get().prompt);
        binding.etPrompt.setSelection(binding.etPrompt.getText().length());
        binding.etPrompt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                PlanDraft.get().prompt = s == null ? "" : s.toString();
                updateInputState();
                hideError();
            }
        });
        buildExampleChips();
        updateInputState();
        refreshAiStatus();
    }

    private String text() {
        return binding.etPrompt.getText() == null ? "" : binding.etPrompt.getText().toString().trim();
    }

    private void refreshAiStatus() {
        if (binding == null) return;
        boolean on = AiSettings.load(requireContext()).configured();
        binding.tvAiStatus.setText(on ? R.string.plan_pill_ai_on : R.string.plan_pill_ai_off);
        binding.tvAiStatus.setTextColor(getResources().getColor(on ? R.color.teal_deep : R.color.ink_muted, null));
    }

    private void buildExampleChips() {
        String[] examples = {
                getString(R.string.plan_create_example_1),
                getString(R.string.plan_create_example_2),
                getString(R.string.plan_create_example_3),
        };
        binding.layoutExamples.removeAllViews();
        float d = getResources().getDisplayMetrics().density;
        for (String ex : examples) {
            TextView chip = new TextView(requireContext());
            chip.setText(ex);
            chip.setTextSize(12);
            chip.setTextColor(getResources().getColor(R.color.ink, null));
            chip.setBackgroundResource(R.drawable.bg_preset);
            chip.setPadding((int) (12 * d), (int) (9 * d), (int) (12 * d), (int) (9 * d));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd((int) (8 * d));
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                if (generating) return;
                binding.etPrompt.setText(ex);
                binding.etPrompt.setSelection(binding.etPrompt.getText().length());
            });
            binding.layoutExamples.addView(chip);
        }
    }

    private void updateInputState() {
        if (binding == null) return;
        int len = text().length();
        binding.tvCounter.setText(getString(R.string.plan_create_counter, len));
        boolean can = len >= 2 && !generating;
        binding.btnGenerate.setBackgroundResource(can ? R.drawable.bg_button_primary : R.drawable.bg_button_secondary);
        binding.btnGenerate.setTextColor(getResources().getColor(can ? R.color.white : R.color.ink_muted, null));
        binding.btnGenerate.setText(generating ? R.string.plan_ai_busy : R.string.plan_create_ai);
        binding.btnGenerate.setEnabled(can);
        binding.btnManual.setEnabled(!generating);
        binding.btnManual.setAlpha(generating ? 0.4f : 1f);
        binding.etPrompt.setEnabled(!generating);
        binding.layoutExamples.setAlpha(generating ? 0.4f : 1f);
        binding.cardGenerating.setVisibility(generating ? View.VISIBLE : View.GONE);
    }

    private void showError(String kind, String message) {
        AiErrorUi.Info info = AiErrorUi.info(kind, message);
        binding.aiErrorCard.getRoot().setVisibility(View.VISIBLE);
        binding.aiErrorCard.tvAiErrTitle.setText(info.title);
        binding.aiErrorCard.tvAiErrDetail.setText(info.detail);
        binding.aiErrorCard.btnAiSettings.setVisibility(info.showSettings ? View.VISIBLE : View.GONE);
    }

    private void hideError() {
        if (binding != null) binding.aiErrorCard.getRoot().setVisibility(View.GONE);
    }

    private void showConfigDialog() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.ai_not_configured_title)
                .setMessage(R.string.ai_not_configured_msg)
                .setPositiveButton(R.string.ai_go_config, (d, w) -> openAiSettings())
                .setNegativeButton(R.string.settings_cancel, null)
                .show();
    }

    private void openAiSettings() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showAiSettings(AiSettingsFragment.ORIGIN_CREATE);
        }
    }

    private void generate(String prompt) {
        hideError();
        generating = true;
        updateInputState();
        binding.etPrompt.clearFocus();
        PlanDraft.get().clearAiResult();
        AiSettings settings = AiSettings.load(requireContext());
        request = AiClient.generatePlan(settings, prompt, null, new AiClient.Callback<String>() {
            @Override
            public void onSuccess(String value) {
                if (binding == null || !generating) return;
                generating = false;
                request = null;
                updateInputState();
                handleAiResult(value, prompt);
            }

            @Override
            public void onError(String message) {
                if (binding == null || !generating) return;
                generating = false;
                request = null;
                updateInputState();
                showError(null, message);
            }
        });
    }

    private void handleAiResult(String raw, String prompt) {
        TrainingPlan plan;
        try {
            plan = PlanJson.parse(raw);
        } catch (PlanJson.ParseException e) {
            showError("parse", e.getMessage());
            return;
        }
        if (plan.name != null && plan.name.length() > 30) {
            plan.name = plan.name.substring(0, 30);
        }
        PlanDraft draft = PlanDraft.get();
        draft.prompt = prompt;
        draft.plan = plan;
        draft.editingPlanId = -1;
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showPlanPreview();
        }
    }

    private void cancelGeneration() {
        if (!generating) return;
        generating = false;
        if (request != null) {
            request.cancel();
            request = null;
        }
        hideError();
        updateInputState();
    }

    private void onBack() {
        if (generating) {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.plan_generating_leave_title)
                    .setMessage(R.string.plan_generating_leave_msg)
                    .setPositiveButton(R.string.plan_generating_leave_yes, (d, w) -> {
                        cancelGeneration();
                    })
                    .setNegativeButton(R.string.plan_generating_leave_no, null)
                    .show();
            return;
        }
        if (!text().isEmpty()) {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.plan_create_leave_title)
                    .setMessage(R.string.plan_create_leave_msg)
                    .setPositiveButton(R.string.discard_yes, (d, w) -> {
                        PlanDraft.get().clearPrompt();
                        navigateBack();
                    })
                    .setNegativeButton(R.string.discard_no, null)
                    .show();
            return;
        }
        PlanDraft.get().clearPrompt();
        navigateBack();
    }

    /** Called by MainActivity when the back key is pressed on this page. */
    public boolean handleBackKey() {
        onBack();
        return true;
    }

    private void navigateBack() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showPlanList(false);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshAiStatus();
        updateInputState();
    }

    @Override
    public void onDestroyView() {
        if (request != null) {
            request.cancel();
            request = null;
        }
        generating = false;
        super.onDestroyView();
        binding = null;
    }
}
