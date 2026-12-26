package com.lapline.run.ui.settings;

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

import java.util.ArrayList;
import java.util.List;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.lapline.run.R;
import com.lapline.run.data.RecordRepository;
import com.lapline.run.databinding.FragmentSettingsBinding;
import com.lapline.run.speech.Speaker;
import com.lapline.run.util.AppPrefs;

public class SettingsFragment extends Fragment {
    private FragmentSettingsBinding binding;
    private Speaker speaker;
    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> refreshPermissions());

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSettingsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.tvVersion.setText(getString(R.string.settings_version, versionName()));

        // Map key
        binding.etKey.setText(AppPrefs.savedTencentKey(requireContext()));
        updateKeyStatus();
        binding.btnSaveKey.setOnClickListener(v -> {
            AppPrefs.setSavedTencentKey(requireContext(), binding.etKey.getText().toString());
            updateKeyStatus();
            Toast.makeText(requireContext(), R.string.settings_key_saved, Toast.LENGTH_SHORT).show();
        });

        // Switches
        binding.swTts.setChecked(AppPrefs.ttsEnabled(requireContext()));
        binding.swTts.setOnCheckedChangeListener((b, on) -> AppPrefs.setTtsEnabled(requireContext(), on));
        binding.swDuck.setChecked(AppPrefs.duckMusic(requireContext()));
        binding.swDuck.setOnCheckedChangeListener((b, on) -> AppPrefs.setDuckMusic(requireContext(), on));
        binding.swKeepScreen.setChecked(AppPrefs.keepScreenOn(requireContext()));
        binding.swKeepScreen.setOnCheckedChangeListener((b, on) -> AppPrefs.setKeepScreenOn(requireContext(), on));

        // Transition style
        String style = AppPrefs.transitionStyle(requireContext());
        if (AppPrefs.TRANSITION_FADE.equals(style)) binding.rgTransition.check(R.id.rb_fade);
        else if (AppPrefs.TRANSITION_NONE.equals(style)) binding.rgTransition.check(R.id.rb_none);
        else binding.rgTransition.check(R.id.rb_slide);
        binding.rgTransition.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.rb_fade) AppPrefs.setTransitionStyle(requireContext(), AppPrefs.TRANSITION_FADE);
            else if (checkedId == R.id.rb_none) AppPrefs.setTransitionStyle(requireContext(), AppPrefs.TRANSITION_NONE);
            else AppPrefs.setTransitionStyle(requireContext(), AppPrefs.TRANSITION_SLIDE);
        });

        bindCountdown(binding.swCd500, 500);
        bindCountdown(binding.swCd400, 400);
        bindCountdown(binding.swCd300, 300);
        bindCountdown(binding.swCd200, 200);
        bindCountdown(binding.swCd100, 100);

        renderIntervalOptions();

        binding.rowTestVoice.setOnClickListener(v -> testVoice());
        binding.rowLocationPerm.setOnClickListener(v -> openAppSettings());
        binding.rowNotificationPerm.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && !hasNotificationPermission()) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
            } else {
                openAppSettings();
            }
        });
        binding.rowClearRecords.setOnClickListener(v -> confirmClearRecords());
        binding.cardAiEntry.setOnClickListener(v -> {
            if (getActivity() instanceof com.lapline.run.MainActivity) {
                ((com.lapline.run.MainActivity) getActivity())
                        .showAiSettings(com.lapline.run.ui.plan.AiSettingsFragment.ORIGIN_SETTINGS);
            }
        });
    }

    private void refreshAiStatus() {
        if (binding == null) return;
        boolean on = com.lapline.run.ai.AiSettings.load(requireContext()).configured();
        binding.tvAiStatus.setText(on ? R.string.ai_status_configured : R.string.ai_status_unconfigured);
        binding.tvAiStatus.setTextColor(getResources().getColor(on ? R.color.teal_deep : R.color.ink_muted, null));
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshPermissions();
        refreshAiStatus();
    }

    private void renderIntervalOptions() {
        if (binding == null) return;
        binding.layoutIntervalOptions.removeAllViews();
        double current = AppPrefs.announceIntervalM(requireContext());
        List<Double> values = new ArrayList<>();
        for (double v : com.lapline.run.plan.PlanFormatters.INTERVAL_PRESETS) values.add(v);
        if (!com.lapline.run.plan.PlanFormatters.isPresetInterval(current)) values.add(current);
        float d = getResources().getDisplayMetrics().density;
        for (double v : values) {
            android.widget.TextView chip = new android.widget.TextView(requireContext());
            chip.setText(com.lapline.run.plan.PlanFormatters.intervalLabel(v));
            chip.setGravity(android.view.Gravity.CENTER);
            chip.setTextSize(13);
            chip.setTypeface(null, android.graphics.Typeface.BOLD);
            chip.setPadding(Math.round(12 * d), Math.round(8 * d), Math.round(12 * d), Math.round(8 * d));
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Math.round(8 * d));
            chip.setLayoutParams(lp);
            boolean selected = com.lapline.run.plan.PlanFormatters.sameInterval(v, current);
            chip.setBackgroundResource(selected ? R.drawable.bg_preset_on : R.drawable.bg_preset);
            chip.setTextColor(getResources().getColor(selected ? R.color.white : R.color.ink, null));
            chip.setOnClickListener(x -> {
                AppPrefs.setAnnounceIntervalM(requireContext(), v);
                renderIntervalOptions();
            });
            binding.layoutIntervalOptions.addView(chip);
        }
    }

    private void bindCountdown(android.widget.Switch sw, int thresholdM) {
        sw.setChecked(AppPrefs.countdownEnabled(requireContext(), thresholdM));
        sw.setOnCheckedChangeListener((b, on) ->
                AppPrefs.setCountdownEnabled(requireContext(), thresholdM, on));
    }

    private void updateKeyStatus() {
        boolean configured = !AppPrefs.effectiveTencentKey(requireContext()).isEmpty();
        binding.tvKeyStatus.setText(configured ? R.string.settings_key_configured : R.string.settings_key_missing);
        binding.tvKeyStatus.setBackgroundResource(configured ? R.drawable.bg_badge_done : R.drawable.bg_badge_fail);
        binding.tvKeyStatus.setTextColor(getResources().getColor(configured ? R.color.teal_deep : R.color.ink_muted, null));
    }

    private void refreshPermissions() {
        if (binding == null) return;
        boolean loc = ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        boolean notif = hasNotificationPermission();
        setPermRow(binding.tvLocationPerm, loc);
        setPermRow(binding.tvNotificationPerm, notif);
    }

    private boolean hasNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true;
        return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void setPermRow(android.widget.TextView tv, boolean granted) {
        tv.setText(granted ? R.string.settings_allowed : R.string.settings_denied);
        tv.setTextColor(getResources().getColor(granted ? R.color.teal_deep : R.color.ink_muted, null));
    }

    private void openAppSettings() {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + requireContext().getPackageName()));
        startActivity(i);
    }

    private void testVoice() {
        if (speaker == null) speaker = new Speaker(requireContext(), AppPrefs.duckMusic(requireContext()));
        speaker.speak(getString(R.string.settings_voice_sample));
    }

    private void confirmClearRecords() {
        new AlertDialog.Builder(requireContext())
                .setMessage(R.string.settings_clear_confirm_msg)
                .setPositiveButton(R.string.settings_clear_yes, (d, w) -> {
                    RecordRepository.get(requireContext()).clearAll();
                    Toast.makeText(requireContext(), R.string.settings_cleared, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.settings_cancel, null)
                .show();
    }

    private String versionName() {
        try {
            return requireContext().getPackageManager()
                    .getPackageInfo(requireContext().getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0.1.0";
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (speaker != null) {
            speaker.shutdown();
            speaker = null;
        }
        binding = null;
    }
}
