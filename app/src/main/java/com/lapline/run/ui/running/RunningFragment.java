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
    private long paceOffSinceMs = -1;
    private long paceRecoveredAtMs = -1;
    private boolean wasOffPace = false;
    private boolean hintSlowShown = false;
    private int paceHintToken = 0;
    private int lastSegmentIndex = -1;
    /** Session id of a FINISHED snapshot already stale when this page opened (left over from the previous run). */
    private int staleSessionId = -1;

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
            // First tap in the ready state is "开始", which is the same RESUME action.
            startService(paused ? RunService.ACTION_RESUME : RunService.ACTION_PAUSE);
        });
        binding.btnEnd.setOnClickListener(v -> confirmEnd());
        map = MapViewFactory.create(requireContext(), binding.mapContainer);
        map.setFollow(true);
        map.setInteractive(false);
        navigated = false;
        lastTrackSize = -1;
        lastHeadLat = Double.NaN;
        lastHeadLng = Double.NaN;
        if (getActivity() != null && AppPrefs.keepScreenOn(requireContext())) {
            getActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        RunSnapshot first = controller.snapshot(System.currentTimeMillis());
        // A FINISHED snapshot here is the previous run; RunService has not handled ACTION_START yet.
        staleSessionId = first.state == RunState.FINISHED ? first.sessionId : -1;
        render(first);
        // If the service never started (e.g. session died with the process), go back to setup.
        binding.getRoot().postDelayed(() -> {
            if (binding == null) return;
            RunSnapshot s = controller.snapshot(System.currentTimeMillis());
            if ((s.state == RunState.IDLE
                    || (s.state == RunState.FINISHED && s.sessionId == staleSessionId))
                    && getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).showSetup();
            }
        }, 3000);
    }

    /** Back key while on the running page: only the not-yet-started state can leave via the exit dialog. */
    public void handleBackKey() {
        RunSnapshot s = controller.snapshot(System.currentTimeMillis());
        if (s.state == RunState.PAUSED && !s.started) confirmEnd();
    }

    private void confirmEnd() {
        RunSnapshot s = controller.snapshot(System.currentTimeMillis());
        if (!s.started) {
            new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.running_exit_confirm_title)
                    .setPositiveButton(R.string.running_exit_confirm_yes, (d, w) ->
                            startService(RunService.ACTION_FINISH))
                    .setNegativeButton(R.string.running_exit_confirm_no, null)
                    .show();
            return;
        }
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

    private void renderPlanHints(RunSnapshot s, boolean paused) {
        boolean hasPlan = (s.planSegments != null && !s.planSegments.isEmpty()) || s.planName != null;
        long now = System.currentTimeMillis();

        if (s.segmentIndex != lastSegmentIndex) {
            lastSegmentIndex = s.segmentIndex;
            paceOffSinceMs = -1;
            paceRecoveredAtMs = -1;
            wasOffPace = false;
            hintSlowShown = false;
            hidePaceHint();
        }

        if (!hasPlan) {
            binding.tvSegment.setVisibility(View.GONE);
            binding.tvPaceTarget.setVisibility(View.GONE);
            binding.tvPaceHint.setVisibility(View.GONE);
            return;
        }

        // Segment info line inside the goal card.
        boolean allDone = s.goalAchieved && s.segmentIndex >= s.segmentCount - 1;
        if (s.segmentCount > 1 || s.planName != null) {
            binding.tvSegment.setVisibility(View.VISIBLE);
            if (allDone) {
                binding.tvSegment.setText(R.string.running_seg_done);
                binding.tvSegment.setTextColor(getResources().getColor(R.color.ink_muted, null));
            } else if (s.segmentTargetPaceSecPerKm > 0) {
                binding.tvSegment.setText(getString(R.string.running_seg_info,
                        s.segmentIndex + 1, s.segmentCount, Formatters.pace(s.segmentTargetPaceSecPerKm)));
                binding.tvSegment.setTextColor(getResources().getColor(R.color.ink, null));
            } else {
                binding.tvSegment.setText(getString(R.string.running_seg_info_nopace,
                        s.segmentIndex + 1, s.segmentCount));
                binding.tvSegment.setTextColor(getResources().getColor(R.color.ink, null));
            }
        } else {
            binding.tvSegment.setVisibility(View.GONE);
        }

        boolean hasPace = s.segmentTargetPaceSecPerKm > 0;
        boolean paceValid = s.currentPaceSecPerKm > 0 && s.gpsState == GpsState.OK;
        if (!hasPace || allDone) {
            binding.tvPaceTarget.setVisibility(View.GONE);
            hidePaceHint();
            binding.tvPace.setTextColor(getResources().getColor(R.color.teal_deep, null));
            paceOffSinceMs = -1;
            wasOffPace = false;
            hintSlowShown = false;
            return;
        }

        String target = Formatters.pace(s.segmentTargetPaceSecPerKm);
        if (!paceValid || paused) {
            binding.tvPaceTarget.setVisibility(View.VISIBLE);
            binding.tvPaceTarget.setText(getString(R.string.running_pace_target, target));
            binding.tvPaceTarget.setTextColor(getResources().getColor(R.color.ink_muted, null));
            binding.tvPaceTarget.setTypeface(null, android.graphics.Typeface.NORMAL);
            binding.tvPace.setTextColor(getResources().getColor(R.color.teal_deep, null));
            hidePaceHint();
            paceOffSinceMs = -1;
            wasOffPace = false;
            hintSlowShown = false;
            return;
        }

        double dev = s.currentPaceSecPerKm - s.segmentTargetPaceSecPerKm;
        boolean slow = dev > 20.0;
        if (slow) {
            if (paceOffSinceMs < 0) paceOffSinceMs = now;
            boolean sustained = now - paceOffSinceMs >= 2000;
            binding.tvPaceTarget.setVisibility(View.VISIBLE);
            if (sustained) {
                binding.tvPaceTarget.setText(getString(R.string.running_pace_slow, target));
                binding.tvPaceTarget.setTextColor(getResources().getColor(R.color.danger_ink, null));
                binding.tvPaceTarget.setTypeface(null, android.graphics.Typeface.BOLD);
                binding.tvPace.setTextColor(getResources().getColor(R.color.danger_ink, null));
                wasOffPace = true;
                paceRecoveredAtMs = -1;
                if (!hintSlowShown) {
                    hintSlowShown = true;
                    showPaceHint(getString(R.string.running_pace_hint_slow, target), true, false);
                }
            } else {
                binding.tvPaceTarget.setText(getString(R.string.running_pace_target, target));
                binding.tvPaceTarget.setTextColor(getResources().getColor(R.color.ink_muted, null));
                binding.tvPaceTarget.setTypeface(null, android.graphics.Typeface.NORMAL);
            }
        } else {
            paceOffSinceMs = -1;
            binding.tvPaceTarget.setVisibility(View.VISIBLE);
            binding.tvPaceTarget.setText(getString(R.string.running_pace_target, target));
            binding.tvPaceTarget.setTextColor(getResources().getColor(R.color.ink_muted, null));
            binding.tvPaceTarget.setTypeface(null, android.graphics.Typeface.NORMAL);
            binding.tvPace.setTextColor(getResources().getColor(R.color.teal_deep, null));
            boolean wasSlowHint = hintSlowShown;
            if (hintSlowShown) {
                // Back inside tolerance: drop the slow pill; the encouragement pill follows below.
                hintSlowShown = false;
                hidePaceHint();
            }
            if (wasOffPace) {
                if (paceRecoveredAtMs < 0) paceRecoveredAtMs = now;
                if (dev <= 0 && now - paceRecoveredAtMs >= 3000) {
                    wasOffPace = false;
                    hintSlowShown = false;
                    paceRecoveredAtMs = -1;
                    showPaceHint(getString(R.string.running_pace_hint_back), false, true);
                } else {
                    wasOffPace = true;
                }
            } else if (wasSlowHint) {
                wasOffPace = true;
                paceRecoveredAtMs = now;
            }
        }
    }

    private void showPaceHint(String text, boolean slow, boolean autoHide) {
        if (binding == null) return;
        final int token = ++paceHintToken;
        binding.tvPaceHint.setText(text);
        binding.tvPaceHint.setBackgroundResource(slow ? R.drawable.bg_badge_error : R.drawable.bg_badge_done);
        binding.tvPaceHint.setTextColor(getResources().getColor(slow ? R.color.danger_ink : R.color.teal_deep, null));
        binding.tvPaceHint.setVisibility(View.VISIBLE);
        if (autoHide) {
            binding.tvPaceHint.postDelayed(() -> {
                if (binding != null && token == paceHintToken) binding.tvPaceHint.setVisibility(View.GONE);
            }, 3000);
        }
    }

    private void hidePaceHint() {
        if (binding == null) return;
        paceHintToken++;
        binding.tvPaceHint.setVisibility(View.GONE);
    }

    private void render(RunSnapshot s) {
        if (binding == null) return;
        if (s.state == RunState.IDLE) return; // service may still be starting; see onViewCreated timeout

        if (s.state == RunState.FINISHED && !navigated) {
            // Right after a previous run ended, the snapshot can still be that run until RunService
            // handles ACTION_START. Wait for the new session instead of navigating away.
            if (s.sessionId == staleSessionId) return;
            navigated = true;
            if (getActivity() instanceof MainActivity) {
                if (s.started) ((MainActivity) getActivity()).showHistory();
                else ((MainActivity) getActivity()).showSetup();
            }
            return;
        }

        binding.tvDistance.setText(Formatters.distanceKm(s.distanceM));
        binding.tvElapsed.setText(getString(R.string.running_elapsed_prefix, Formatters.duration(s.elapsedMs)));
        binding.tvTotalTime.setText(Formatters.duration(s.elapsedMs));
        binding.tvPace.setText(Formatters.pace(s.currentPaceSecPerKm));
        binding.tvCadence.setText(s.cadenceSpm > 0 ? String.valueOf(s.cadenceSpm) : "--");

        boolean paused = s.state == RunState.PAUSED;
        boolean ready = paused && !s.started;
        if (ready) {
            binding.btnPause.setText(R.string.running_start);
        } else {
            binding.btnPause.setText(paused ? R.string.running_resume : R.string.running_pause);
        }
        binding.btnPause.setBackgroundResource(paused ? R.drawable.bg_button_teal : R.drawable.bg_button_primary);
        binding.tvPausedHint.setVisibility(paused ? View.VISIBLE : View.GONE);
        if (paused) {
            binding.tvPausedHint.setText(ready ? R.string.running_ready_hint : R.string.running_paused);
        }
        binding.tvGpsHint.setVisibility(s.gpsState == GpsState.SEARCHING && (!paused || ready) ? View.VISIBLE : View.GONE);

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

        // Plan segment + pace target hints
        renderPlanHints(s, paused);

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
