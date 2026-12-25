package com.lapline.run.ui.plan;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.lapline.run.MainActivity;
import com.lapline.run.R;
import com.lapline.run.databinding.FragmentPlanListBinding;
import com.lapline.run.databinding.ItemPlanCardBinding;
import com.lapline.run.plan.PlanDraft;
import com.lapline.run.plan.PlanFormatters;
import com.lapline.run.plan.PlanRepository;
import com.lapline.run.plan.TrainingPlan;
import com.lapline.run.service.RunController;
import com.lapline.run.service.RunService;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Training plan list: cards with edit / start buttons, long-press delete, empty state. */
public class PlanListFragment extends Fragment {
    private FragmentPlanListBinding binding;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA);
    private List<TrainingPlan> currentPlans = new ArrayList<>();
    private TrainingPlan pendingStart;

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (hasLocationPermission()) {
                    if (pendingStart != null) startPlanRun(pendingStart);
                } else {
                    if (binding != null) showPermissionDialog();
                }
                pendingStart = null;
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentPlanListBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.btnPlanBack.setOnClickListener(v ->
                requireActivity().getOnBackPressedDispatcher().onBackPressed());
        binding.tvAiStatus.setOnClickListener(v -> openAiSettings());
        binding.btnNew.setOnClickListener(v -> openCreate());
        binding.btnEmptyAi.setOnClickListener(v -> openCreate());
        binding.btnEmptyManual.setOnClickListener(v -> openManualCreate());
        binding.tvEmptyConfig.setOnClickListener(v -> openAiSettings());
        PlanRepository.get(requireContext()).plans().observe(getViewLifecycleOwner(), this::render);
    }

    private void render(List<TrainingPlan> plans) {
        if (binding == null) return;
        currentPlans = plans == null ? new ArrayList<>() : new ArrayList<>(plans);
        int count = currentPlans.size();
        binding.tvSubtitle.setText(getString(R.string.plan_list_subtitle, count));
        binding.emptyView.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        binding.btnNew.setVisibility(count == 0 ? View.GONE : View.VISIBLE);
        binding.tvEmptyConfig.setVisibility(aiConfigured() ? View.GONE : View.VISIBLE);
        binding.tvAiStatus.setText(aiConfigured() ? R.string.plan_pill_ai_on : R.string.plan_pill_ai_off);
        binding.tvAiStatus.setTextColor(getResources().getColor(
                aiConfigured() ? R.color.teal_deep : R.color.ink_muted, null));

        binding.listContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (TrainingPlan plan : currentPlans) {
            ItemPlanCardBinding card = ItemPlanCardBinding.inflate(inflater, binding.listContainer, false);
            card.tvName.setText(plan.name);
            card.tvUpdated.setText(getString(R.string.plan_card_updated, dateFormat.format(new Date(plan.updatedAtMs))));
            card.tvTarget.setText(PlanFormatters.targetNumber(plan));
            card.tvUnit.setText(PlanFormatters.targetUnit(plan));
            card.tvSegments.setText(getString(R.string.plan_card_segments, plan.segments.size()));
            card.tvSummary.setText(PlanFormatters.segmentSummary(plan));
            card.btnEdit.setOnClickListener(v -> openEdit(plan));
            card.btnStart.setOnClickListener(v -> onStartClicked(plan));
            card.getRoot().setOnClickListener(v -> openEdit(plan));
            card.getRoot().setOnLongClickListener(v -> {
                confirmDelete(plan);
                return true;
            });
            binding.listContainer.addView(card.getRoot());
        }
    }

    private boolean aiConfigured() {
        return com.lapline.run.ai.AiSettings.load(requireContext()).configured();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding == null) return;
        binding.tvEmptyConfig.setVisibility(aiConfigured() ? View.GONE : View.VISIBLE);
        binding.tvAiStatus.setText(aiConfigured() ? R.string.plan_pill_ai_on : R.string.plan_pill_ai_off);
        binding.tvAiStatus.setTextColor(getResources().getColor(
                aiConfigured() ? R.color.teal_deep : R.color.ink_muted, null));
    }

    private void openCreate() {
        if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).showPlanCreate();
    }

    private void openManualCreate() {
        PlanDraft.get().clearAiResult();
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showPlanEdit(MainActivity.EDIT_NEW, -1, MainActivity.EDIT_FROM_LIST);
        }
    }

    private void openEdit(TrainingPlan plan) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showPlanEdit(MainActivity.EDIT_EXISTING, plan.id, MainActivity.EDIT_FROM_LIST);
        }
    }

    private void openAiSettings() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showAiSettings(AiSettingsFragment.ORIGIN_PLAN_LIST);
        }
    }

    private void confirmDelete(TrainingPlan plan) {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.plan_delete_title)
                .setMessage(R.string.plan_delete_msg)
                .setPositiveButton(R.string.plan_delete_yes, (d, w) -> {
                    PlanRepository.get(requireContext()).delete(plan.id);
                    Toast.makeText(requireContext(), R.string.plan_deleted, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.settings_cancel, null)
                .show();
    }

    private void onStartClicked(TrainingPlan plan) {
        if (RunController.get().isRunning()) {
            if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).showRunning();
            return;
        }
        if (hasLocationPermission()) {
            startPlanRun(plan);
            return;
        }
        pendingStart = plan;
        List<String> perms = new ArrayList<>();
        perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        permissionLauncher.launch(perms.toArray(new String[0]));
    }

    private void startPlanRun(TrainingPlan plan) {
        try {
            plan.toRunConfig();
        } catch (IllegalArgumentException e) {
            Toast.makeText(requireContext(), R.string.plan_err_unknown, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(requireContext(), RunService.class)
                .setAction(RunService.ACTION_START)
                .putExtra(RunService.EXTRA_PLAN_ID, plan.id)
                .putExtra(RunService.EXTRA_PLAN_JSON, com.lapline.run.plan.PlanJson.toJson(plan).toString());
        ContextCompat.startForegroundService(requireContext(), i);
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showRunning();
        }
    }

    private void showPermissionDialog() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.plan_perm_title)
                .setMessage(R.string.plan_perm_msg)
                .setPositiveButton(R.string.plan_perm_settings, (d, w) -> {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + requireContext().getPackageName())));
                })
                .setNegativeButton(R.string.settings_cancel, null)
                .show();
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
