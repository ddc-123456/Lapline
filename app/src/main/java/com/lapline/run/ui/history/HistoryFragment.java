package com.lapline.run.ui.history;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.lapline.run.MainActivity;
import com.lapline.run.R;
import com.lapline.run.data.PolylineCodec;
import com.lapline.run.data.RecordRepository;
import com.lapline.run.data.RunRecord;
import com.lapline.run.databinding.FragmentHistoryBinding;
import com.lapline.run.databinding.ItemHistoryRecordBinding;
import com.lapline.run.engine.Formatters;
import com.lapline.run.engine.TrackPoint;
import com.lapline.run.map.LatLng;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class HistoryFragment extends Fragment {
    private FragmentHistoryBinding binding;
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentHistoryBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        binding.btnEmptyAction.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).showSetup();
        });
        RecordRepository.get(requireContext()).records().observe(getViewLifecycleOwner(), this::render);
    }

    private void render(List<RunRecord> records) {
        if (binding == null) return;
        int count = records == null ? 0 : records.size();
        binding.tvSubtitle.setText(getString(R.string.history_subtitle, count));
        binding.emptyView.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        binding.listContainer.setVisibility(count == 0 ? View.GONE : View.VISIBLE);

        binding.listContainer.removeAllViews();
        if (count == 0) return;

        Calendar cal = Calendar.getInstance();
        long monthStart = monthStartMs(cal);
        double monthMeters = 0;
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (RunRecord r : records) {
            if (r.startTimeMs >= monthStart) monthMeters += r.distanceM;
            ItemHistoryRecordBinding item = ItemHistoryRecordBinding.inflate(inflater, binding.listContainer, false);
            item.tvDate.setText(dateFormat.format(new Date(r.startTimeMs)));
            item.tvDistance.setText(Formatters.distanceKm(r.distanceM));
            item.tvMetaDuration.setText(getString(R.string.history_meta_duration) + " " + Formatters.duration(r.durationMs));
            item.tvMetaPace.setText(getString(R.string.history_meta_pace) + " " + Formatters.pace(r.avgPaceSecPerKm));
            item.tvBadge.setVisibility(r.goalAchieved ? View.VISIBLE : View.GONE);
            if (r.planName != null && !r.planName.trim().isEmpty()) {
                item.tvPlanLine.setVisibility(View.VISIBLE);
                item.tvPlanLine.setText(getString(R.string.record_plan_line, r.planName.trim()));
            } else {
                item.tvPlanLine.setVisibility(View.GONE);
            }

            List<TrackPoint> points = PolylineCodec.decode(r.polyline);
            List<LatLng> track = new ArrayList<>();
            for (TrackPoint p : points) track.add(new LatLng(p.lat, p.lng));
            item.thumbMap.setTrack(track);
            item.thumbMap.fitTrack();

            item.getRoot().setOnClickListener(v -> {
                if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).showDetail(r.id);
            });
            item.getRoot().setOnLongClickListener(v -> {
                new AlertDialog.Builder(requireContext())
                        .setMessage(R.string.history_delete_confirm)
                        .setPositiveButton(android.R.string.ok, (d, w) ->
                                RecordRepository.get(requireContext()).delete(r.id))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
                return true;
            });
            binding.listContainer.addView(item.getRoot());
        }
        binding.tvMonthKm.setText(String.format(Locale.US, "%.1f", monthMeters / 1000.0));
    }

    private long monthStartMs(Calendar cal) {
        Calendar c = (Calendar) cal.clone();
        c.set(Calendar.DAY_OF_MONTH, 1);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
