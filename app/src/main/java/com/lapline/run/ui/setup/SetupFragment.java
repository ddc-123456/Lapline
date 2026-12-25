package com.lapline.run.ui.setup;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.lapline.run.MainActivity;
import com.lapline.run.R;
import com.lapline.run.databinding.FragmentSetupBinding;
import com.lapline.run.engine.Formatters;
import com.lapline.run.engine.RunConfig;
import com.lapline.run.engine.TargetType;
import com.lapline.run.service.RunController;
import com.lapline.run.service.RunService;

import java.util.ArrayList;
import java.util.List;

public class SetupFragment extends Fragment {
    private FragmentSetupBinding binding;
    private boolean durationMode = false;
    private double distanceKm = 5.0;
    private int durationMinutes = 20;
    private final List<View> presetViews = new ArrayList<>();
    private boolean starting;
    private LocationManager locationManager;
    private LocationListener setupLocationListener;

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                Boolean fine = result.get(Manifest.permission.ACCESS_FINE_LOCATION);
                if (Boolean.TRUE.equals(fine) || hasLocationPermission()) {
                    startRun();
                } else {
                    binding.tvPermHint.setText(R.string.setup_perm_denied);
                    binding.tvPermHint.setClickable(true);
                }
            });

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            durationMode = savedInstanceState.getBoolean("durationMode", false);
            distanceKm = savedInstanceState.getDouble("distanceKm", 5.0);
            durationMinutes = savedInstanceState.getInt("durationMinutes", 20);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("durationMode", durationMode);
        outState.putDouble("distanceKm", distanceKm);
        outState.putInt("durationMinutes", durationMinutes);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentSetupBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.tvPermHint.setOnClickListener(v -> {
            if (!hasLocationPermission()) {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + requireContext().getPackageName()));
                startActivity(i);
            }
        });
        binding.segDistance.setOnClickListener(v -> {
            durationMode = false;
            render();
        });
        binding.segDuration.setOnClickListener(v -> {
            durationMode = true;
            render();
        });
        binding.btnMinus.setOnClickListener(v -> step(-1));
        binding.btnPlus.setOnClickListener(v -> step(1));
        binding.btnStart.setOnClickListener(v -> onStartClicked());
        binding.cardPlansEntry.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).showPlanList(true);
        });
        render();
        com.lapline.run.plan.PlanRepository.get(requireContext()).plans()
                .observe(getViewLifecycleOwner(), this::renderPlanEntry);
    }

    private void renderPlanEntry(java.util.List<com.lapline.run.plan.TrainingPlan> plans) {
        if (binding == null) return;
        int count = plans == null ? 0 : plans.size();
        binding.tvPlansSubtitle.setText(count > 0
                ? getString(R.string.setup_plans_count, count)
                : getString(R.string.setup_plans_empty));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding == null) return;
        if (RunController.get().isRunning()) {
            if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).showRunning();
            return;
        }
        if (hasLocationPermission()) {
            binding.tvPermHint.setText(R.string.setup_perm_hint);
            binding.tvPermHint.setClickable(false);
        } else {
            binding.tvPermHint.setText(R.string.setup_perm_denied);
            binding.tvPermHint.setClickable(true);
        }
        refreshGpsPill();
    }

    @Override
    public void onPause() {
        super.onPause();
        stopSetupUpdates();
    }

    private void stopSetupUpdates() {
        if (locationManager != null && setupLocationListener != null) {
            try {
                locationManager.removeUpdates(setupLocationListener);
            } catch (SecurityException ignored) { }
        }
        setupLocationListener = null;
    }

    /** Reflects real GPS state on the setup pill instead of staying on the static "搜索中". */
    private void refreshGpsPill() {
        if (binding == null) return;
        if (!hasLocationPermission()) {
            binding.tvGpsPill.setText(R.string.pill_gps_no_permission);
            return;
        }
        if (locationManager == null) {
            locationManager = (LocationManager) requireContext().getSystemService(Context.LOCATION_SERVICE);
        }
        if (locationManager == null) return;
        boolean gpsOn = providerEnabled(LocationManager.GPS_PROVIDER);
        boolean netOn = providerEnabled(LocationManager.NETWORK_PROVIDER);
        if (!gpsOn && !netOn) {
            binding.tvGpsPill.setText(R.string.pill_gps_disabled);
            return;
        }
        Location last = bestLastKnown();
        if (last != null && System.currentTimeMillis() - last.getTime() < 5 * 60 * 1000L) {
            showGpsAccuracy(last.hasAccuracy() ? last.getAccuracy() : 99f);
            return;
        }
        binding.tvGpsPill.setText(R.string.pill_gps_searching);
        if (setupLocationListener != null) return;
        setupLocationListener = new LocationListener() {
            @Override
            public void onLocationChanged(@NonNull Location location) {
                if (binding == null) return;
                showGpsAccuracy(location != null && location.hasAccuracy() ? location.getAccuracy() : 99f);
                stopSetupUpdates();
            }
        };
        boolean requested = false;
        if (gpsOn) requested |= requestSingle(LocationManager.GPS_PROVIDER);
        // Network (Wi-Fi/cell) fix is instant indoors, where GNSS may never lock.
        if (netOn) requested |= requestSingle(LocationManager.NETWORK_PROVIDER);
        if (!requested) setupLocationListener = null;
    }

    private boolean providerEnabled(String provider) {
        try {
            return locationManager != null && locationManager.isProviderEnabled(provider);
        } catch (Exception e) {
            return false;
        }
    }

    private boolean requestSingle(String provider) {
        try {
            locationManager.requestSingleUpdate(provider, setupLocationListener, Looper.getMainLooper());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Most recent last-known fix across GPS, network, fused and passive providers. */
    private Location bestLastKnown() {
        Location best = null;
        String[] providers = {
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                "fused",
                LocationManager.PASSIVE_PROVIDER,
        };
        for (String provider : providers) {
            Location l;
            try {
                l = locationManager.getLastKnownLocation(provider);
            } catch (Exception ignored) {
                continue;
            }
            if (l == null) continue;
            if (best == null || l.getTime() > best.getTime()) best = l;
        }
        return best;
    }

    private void showGpsAccuracy(float accuracy) {
        binding.tvGpsPill.setText(accuracy <= 30f ? R.string.pill_gps_ok : R.string.pill_gps_weak);
    }

    private void step(int dir) {
        if (durationMode) {
            durationMinutes = Math.max(5, Math.min(600, durationMinutes + dir * 5));
        } else {
            distanceKm = Math.max(0.5, Math.min(100.0, distanceKm + dir * 0.5));
        }
        render();
    }

    private void render() {
        boolean dist = !durationMode;
        binding.segDistance.setBackgroundResource(dist ? R.drawable.bg_seg_on : 0);
        binding.segDuration.setBackgroundResource(dist ? 0 : R.drawable.bg_seg_on);
        binding.segDistance.setTextColor(getResources().getColor(dist ? R.color.ink : R.color.ink_muted, null));
        binding.segDuration.setTextColor(getResources().getColor(dist ? R.color.ink_muted : R.color.ink, null));
        binding.segDistance.setTypeface(null, dist ? Typeface.BOLD : Typeface.NORMAL);
        binding.segDuration.setTypeface(null, dist ? Typeface.NORMAL : Typeface.BOLD);

        if (dist) {
            binding.tvValue.setText(Formatters.distanceKm(distanceKm * 1000.0));
            binding.tvUnit.setText(R.string.unit_km);
        } else {
            binding.tvValue.setText(String.valueOf(durationMinutes));
            binding.tvUnit.setText(R.string.unit_min);
        }
        renderPresets(dist);
    }

    private void renderPresets(boolean dist) {
        binding.layoutPresets.removeAllViews();
        presetViews.clear();
        int[] distPresets = {1, 3, 5, 10};
        int[] durPresets = {10, 20, 30, 60};
        int[] values = dist ? distPresets : durPresets;
        for (int v : values) {
            TextView tv = new TextView(requireContext());
            tv.setText(String.valueOf(v));
            tv.setGravity(Gravity.CENTER);
            tv.setTextSize(15);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            int padH = dp(16);
            int padV = dp(9);
            tv.setPadding(padH, padV, padH, padV);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(10));
            tv.setLayoutParams(lp);
            boolean selected = dist ? Math.abs(distanceKm - v) < 0.01 : durationMinutes == v;
            tv.setBackgroundResource(selected ? R.drawable.bg_preset_on : R.drawable.bg_preset);
            tv.setTextColor(getResources().getColor(selected ? R.color.white : R.color.ink, null));
            if (dist) {
                tv.setOnClickListener(x -> {
                    distanceKm = v;
                    render();
                });
            } else {
                tv.setOnClickListener(x -> {
                    durationMinutes = v;
                    render();
                });
            }
            binding.layoutPresets.addView(tv);
            presetViews.add(tv);
        }
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private void onStartClicked() {
        if (starting) return;
        if (hasLocationPermission()) {
            startRun();
            return;
        }
        List<String> perms = new ArrayList<>();
        perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        permissionLauncher.launch(perms.toArray(new String[0]));
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void startRun() {
        if (starting) return;
        starting = true;
        TargetType type = durationMode ? TargetType.DURATION : TargetType.DISTANCE;
        double value;
        try {
            value = durationMode
                    ? RunConfig.durationMinutes(durationMinutes).targetValue
                    : RunConfig.distanceKm(distanceKm).targetValue;
        } catch (IllegalArgumentException e) {
            starting = false;
            return;
        }
        Intent i = new Intent(requireContext(), RunService.class)
                .setAction(RunService.ACTION_START)
                .putExtra(RunService.EXTRA_TARGET_TYPE, type.name())
                .putExtra(RunService.EXTRA_TARGET_VALUE, value);
        ContextCompat.startForegroundService(requireContext(), i);
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showRunning();
        }
        starting = false;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
