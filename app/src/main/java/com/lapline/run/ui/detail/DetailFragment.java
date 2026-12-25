package com.lapline.run.ui.detail;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.lapline.run.MainActivity;
import com.lapline.run.R;
import com.lapline.run.data.PolylineCodec;
import com.lapline.run.data.RecordRepository;
import com.lapline.run.data.RunRecord;
import com.lapline.run.data.RunSplitEntity;
import com.lapline.run.databinding.FragmentDetailBinding;
import com.lapline.run.engine.Formatters;
import com.lapline.run.engine.TrackPoint;
import com.lapline.run.map.LatLng;
import com.lapline.run.map.MapView;
import com.lapline.run.map.MapViewFactory;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class DetailFragment extends Fragment {
    private static final String ARG_ID = "recordId";
    private FragmentDetailBinding binding;
    private MapView map;
    private List<LatLng> pendingTrack;

    public static DetailFragment newInstance(long recordId) {
        DetailFragment f = new DetailFragment();
        Bundle b = new Bundle();
        b.putLong(ARG_ID, recordId);
        f.setArguments(b);
        return f;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentDetailBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.btnBack.setOnClickListener(v ->
                requireActivity().getOnBackPressedDispatcher().onBackPressed());
        map = MapViewFactory.create(requireContext(), binding.detailMapContainer);
        // Card map stays locked so vertical drags scroll the page; tap opens the full-screen map.
        map.setInteractive(false);
        binding.mapClickOverlay.setOnClickListener(v -> {
            if (pendingTrack != null && pendingTrack.size() >= 2 && getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).showFullMap(recordId());
            }
        });
        if (pendingTrack != null) {
            map.setTrack(pendingTrack);
            if (pendingTrack.size() >= 2) {
                map.setEndpoints(pendingTrack.get(0), pendingTrack.get(pendingTrack.size() - 1));
            }
            map.fitTrack();
        }
        long id = getArguments() == null ? -1 : getArguments().getLong(ARG_ID, -1);
        RecordRepository repo = RecordRepository.get(requireContext());
        repo.find(id, record -> {
            if (binding == null || getActivity() == null) return;
            getActivity().runOnUiThread(() -> {
                if (binding == null) return;
                renderRecord(record);
            });
        });
        repo.splits(id, splits -> {
            if (getActivity() == null) return;
            getActivity().runOnUiThread(() -> {
                if (binding == null) return;
                renderSplits(splits);
            });
        });
    }

    private void renderRecord(RunRecord r) {
        if (r == null) return;
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA);
        binding.tvDate.setText(fmt.format(new Date(r.startTimeMs)));
        binding.tvGoalLine.setText(getString(R.string.detail_outdoor_goal, targetText(r)));
        if (r.planName != null && !r.planName.trim().isEmpty()) {
            binding.tvPlanLine.setVisibility(View.VISIBLE);
            binding.tvPlanLine.setText(getString(R.string.record_plan_line, r.planName.trim()));
        } else {
            binding.tvPlanLine.setVisibility(View.GONE);
        }
        binding.tvDistance.setText(Formatters.distanceKm(r.distanceM));
        binding.tvDuration.setText(Formatters.duration(r.durationMs));
        binding.tvAvgPace.setText(Formatters.pace(r.avgPaceSecPerKm));
        binding.tvAvgCadence.setText(r.avgCadenceSpm > 0 ? String.valueOf(r.avgCadenceSpm) : "--");
        binding.tvBadge.setText(r.goalAchieved ? R.string.detail_goal_done : R.string.detail_goal_failed);
        binding.tvBadge.setTextColor(getResources().getColor(
                r.goalAchieved ? R.color.teal_deep : R.color.ink_muted, null));
        binding.tvBadge.setBackgroundResource(
                r.goalAchieved ? R.drawable.bg_badge_done : R.drawable.bg_badge_fail);

        List<TrackPoint> pts = PolylineCodec.decode(r.polyline);
        List<LatLng> track = new ArrayList<>();
        for (TrackPoint p : pts) track.add(new LatLng(p.lat, p.lng));
        pendingTrack = track;
        if (map != null) {
            map.setTrack(track);
            if (track.size() >= 2) {
                map.setEndpoints(track.get(0), track.get(track.size() - 1));
            }
            map.fitTrack();
        }
        binding.tvMapTag.setText(track.size() < 2
                ? getString(R.string.detail_track_too_short)
                : getString(R.string.detail_location_unknown));
        binding.tvMapExpand.setVisibility(track.size() < 2 ? View.GONE : View.VISIBLE);
    }

    private long recordId() {
        return getArguments() == null ? -1 : getArguments().getLong(ARG_ID, -1);
    }

    private String targetText(RunRecord r) {
        if ("DURATION".equals(r.targetType)) {
            return String.format(Locale.US, "%.0f 分钟", r.targetValue / 60.0);
        }
        return Formatters.distanceKm(r.targetValue) + " 公里";
    }

    private void renderSplits(List<RunSplitEntity> splits) {
        if (splits == null) return;
        binding.tvSplitCount.setText(String.valueOf(splits.size()));
        binding.splitsContainer.removeAllViews();
        if (splits.isEmpty()) return;
        double fastest = Double.MAX_VALUE;
        for (RunSplitEntity s : splits) if (s.paceSecPerKm > 0) fastest = Math.min(fastest, s.paceSecPerKm);
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        double max = fastest == Double.MAX_VALUE ? 1 : fastest * 1.25;
        for (RunSplitEntity s : splits) {
            View row = inflater.inflate(R.layout.item_split_row, binding.splitsContainer, false);
            TextView tvIndex = row.findViewById(R.id.tv_index);
            TextView tvKm = row.findViewById(R.id.tv_km);
            View bar = row.findViewById(R.id.bar_fill);
            TextView tvPace = row.findViewById(R.id.tv_pace);
            tvIndex.setText(String.valueOf(s.index));
            if (s.distanceM >= 999.5) {
                tvKm.setText(getString(R.string.detail_km_row, String.valueOf(s.index)));
            } else {
                tvKm.setText(String.format(Locale.US, "%.2f", s.distanceM / 1000.0));
            }
            boolean best = s.paceSecPerKm > 0 && Math.abs(s.paceSecPerKm - fastest) < 0.01;
            bar.setBackgroundColor(getResources().getColor(best ? R.color.teal : R.color.teal_soft, null));
            float ratio = (float) Math.min(1.0, s.paceSecPerKm > 0 ? s.paceSecPerKm / max : 0.1);
            bar.post(() -> {
                ViewGroup.LayoutParams lp = bar.getLayoutParams();
                View parent = (View) bar.getParent();
                lp.width = (int) (parent.getWidth() * ratio);
                bar.setLayoutParams(lp);
            });
            tvPace.setText(Formatters.pace(s.paceSecPerKm));
            tvPace.setTextColor(getResources().getColor(best ? R.color.teal_deep : R.color.ink, null));
            binding.splitsContainer.addView(row);
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        if (map != null) map.onStart();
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
        if (map != null) map.onStop();
    }

    @Override
    public void onDestroyView() {
        if (map != null) {
            map.onDestroy();
            map = null;
        }
        super.onDestroyView();
        binding = null;
    }
}
