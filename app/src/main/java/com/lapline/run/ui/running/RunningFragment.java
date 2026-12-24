package com.lapline.run.ui.running;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.lapline.run.MainActivity;
import com.lapline.run.R;
import com.lapline.run.databinding.FragmentRunningBinding;
import com.lapline.run.engine.Formatters;
import com.lapline.run.engine.GpsState;
import com.lapline.run.engine.RunSnapshot;
import com.lapline.run.engine.RunState;
import com.lapline.run.engine.TargetType;
import com.lapline.run.engine.TrackPoint;
import com.lapline.run.map.LatLng;
import com.lapline.run.map.MapView;
import com.lapline.run.map.MapViewFactory;
import com.lapline.run.service.RunController;
import com.lapline.run.service.RunService;
import com.lapline.run.util.AppPrefs;

import java.util.ArrayList;
import java.util.List;

public class RunningFragment extends Fragment {
    private FragmentRunningBinding binding;
    private final RunController controller = RunController.get();
    private boolean navigated;
    private MapView map;
    private int lastTrackSize = -1;
    private double lastHeadLat = Double.NaN;
    private double lastHeadLng = Double.NaN;

    private final RunController.Listener listener = this::render;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentRunningBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.btnPause.setOnClickListener(v -> {
            RunSnapshot s = controller.snapshot(System.currentTimeMillis());
            boolean paused = s.state == RunState.PAUSED;
            startService(paused ? RunService.ACTION_RESUME : RunService.ACTION_PAUSE);
        });
        binding.btnEnd.setOnClickListener(v -> confirmEnd());
        map = MapViewFactory.create(requireContext(), binding.mapContainer);
        map.setFollow(true);
        map.setInteractive(false);
        lastTrackSize = -1;
        lastHeadLat = Double.NaN;
        lastHeadLng = Double.NaN;
        if (getActivity() != null && AppPrefs.keepScreenOn(requireContext())) {
            getActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        render(controller.snapshot(System.currentTimeMillis()));
        // If the service never started (e.g. session died with the process), go back to setup.
        binding.getRoot().postDelayed(() -> {
            if (binding == null) return;
            if (controller.snapshot(System.currentTimeMillis()).state == RunState.IDLE
                    && getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).showSetup();
            }
        }, 3000);
    }

    private void confirmEnd() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.running_end_confirm_title)
                .setPositiveButton(R.string.running_end_confirm_yes, (d, w) -> {
                    startService(RunService.ACTION_FINISH);
                })
                .setNegativeButton(R.string.running_end_confirm_no, null)
                .show();
    }

    private void startService(String action) {
        Context ctx = requireContext();
        Intent i = new Intent(ctx, RunService.class).setAction(action);
        if (RunService.ACTION_FINISH.equals(action) || RunService.ACTION_PAUSE.equals(action)
                || RunService.ACTION_RESUME.equals(action)) {
            ctx.startService(i);
        } else {
            androidx.core.content.ContextCompat.startForegroundService(ctx, i);
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        if (map != null) map.onStart();
        controller.addListener(listener);
        render(controller.snapshot(System.currentTimeMillis()));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (map != null) map.onResume();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (map != null) map.onPause();
    }

    @Override
    public void onStop() {
        super.onStop();
        controller.removeListener(listener);
        if (map != null) map.onStop();
    }

    @Override
    public void onDestroyView() {
        if (map != null) {
            map.onDestroy();
            map = null;
        }
        super.onDestroyView();
        if (getActivity() != null) {
            getActivity().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        binding = null;
    }

    private void render(RunSnapshot s) {
        if (binding == null) return;
        if (s.state == RunState.IDLE) return; // service may still be starting; see onViewCreated timeout

        if (s.state == RunState.FINISHED && !navigated) {
            navigated = true;
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).showHistory();
            }
            return;
        }

        binding.tvDistance.setText(Formatters.distanceKm(s.distanceM));
        binding.tvElapsed.setText(getString(R.string.running_elapsed_prefix, Formatters.duration(s.elapsedMs)));
        binding.tvTotalTime.setText(Formatters.duration(s.elapsedMs));
        binding.tvPace.setText(Formatters.pace(s.currentPaceSecPerKm));
        binding.tvCadence.setText(s.cadenceSpm > 0 ? String.valueOf(s.cadenceSpm) : "--");

        boolean paused = s.state == RunState.PAUSED;
        binding.btnPause.setText(paused ? R.string.running_resume : R.string.running_pause);
        binding.btnPause.setBackgroundResource(paused ? R.drawable.bg_button_teal : R.drawable.bg_button_primary);
        binding.tvPausedHint.setVisibility(paused ? View.VISIBLE : View.GONE);
        binding.tvGpsHint.setVisibility(s.gpsState == GpsState.SEARCHING && !paused ? View.VISIBLE : View.GONE);

        // GPS pill
        switch (s.gpsState) {
            case OK:
                binding.tvGps.setText(R.string.pill_gps_ok);
                break;
            case WEAK:
                binding.tvGps.setText(R.string.pill_gps_weak);
                break;
            case LOST:
                binding.tvGps.setText(R.string.pill_gps_lost);
                break;
            default:
                binding.tvGps.setText(R.string.pill_gps_searching);
                break;
        }

        // Goal island
        if (s.goalType == TargetType.DISTANCE) {
            binding.tvGoalTitle.setText(getString(R.string.running_goal_distance,
                    Formatters.distanceKm(s.goalValue)));
            if (s.goalAchieved) {
                double over = Math.max(0, s.distanceM - s.goalValue);
                binding.tvGoalRemain.setText(getString(R.string.running_goal_done)
                        + (over >= 1 ? " · " + getString(R.string.running_exceeded_distance, Formatters.distanceKm(over)) : ""));
            } else {
                binding.tvGoalRemain.setText(getString(R.string.running_remain_distance,
                        Formatters.distanceKm(s.remaining)));
            }
        } else {
            binding.tvGoalTitle.setText(getString(R.string.running_goal_duration,
                    String.valueOf(Math.round(s.goalValue / 60.0))));
            if (s.goalAchieved) {
                binding.tvGoalRemain.setText(R.string.running_goal_done);
            } else {
                binding.tvGoalRemain.setText(getString(R.string.running_remain_duration,
                        String.valueOf(Math.max(1, Math.round(s.remaining / 60.0)))));
            }
        }
        int pct = Math.round(s.progress * 100);
        binding.tvGoalPct.setText(pct + "%");
        binding.progressFill.post(() -> {
            if (binding == null) return;
            FrameLayout parent = (FrameLayout) binding.progressFill.getParent();
            int widths = parent.getWidth();
            ViewGroup.LayoutParams lp = binding.progressFill.getLayoutParams();
            lp.width = Math.max(0, Math.round(widths * Math.min(1f, s.progress)));
            binding.progressFill.setLayoutParams(lp);
        });

        // Map: only push when the track grew or the head actually moved (render fires ~3-4 Hz).
        if (map == null) return;
        if (s.track.size() != lastTrackSize) {
            List<LatLng> pts = new ArrayList<>(s.track.size());
            for (TrackPoint p : s.track) pts.add(new LatLng(p.lat, p.lng));
            map.setTrack(pts);
            lastTrackSize = s.track.size();
        }
        if (!Double.isNaN(s.lastLat) && !Double.isNaN(s.lastLng)
                && (s.lastLat != lastHeadLat || s.lastLng != lastHeadLng)) {
            map.updatePosition(new LatLng(s.lastLat, s.lastLng), 0, -1);
            lastHeadLat = s.lastLat;
            lastHeadLng = s.lastLng;
        }
    }
}
