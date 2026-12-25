package com.lapline.run.ui.detail;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.lapline.run.data.PolylineCodec;
import com.lapline.run.data.RecordRepository;
import com.lapline.run.data.RunRecord;
import com.lapline.run.databinding.FragmentFullMapBinding;
import com.lapline.run.engine.TrackPoint;
import com.lapline.run.map.LatLng;
import com.lapline.run.map.MapView;
import com.lapline.run.map.MapViewFactory;

import java.util.ArrayList;
import java.util.List;

/** Full-screen interactive map for a finished record: pan/zoom freely, back returns to detail. */
public class FullMapFragment extends Fragment {
    private static final String ARG_ID = "recordId";
    private FragmentFullMapBinding binding;
    private MapView map;
    private List<LatLng> pendingTrack;
    private long recordId = -1;

    public static FullMapFragment newInstance(long recordId) {
        FullMapFragment f = new FullMapFragment();
        Bundle b = new Bundle();
        b.putLong(ARG_ID, recordId);
        f.setArguments(b);
        return f;
    }

    public long recordId() {
        return recordId;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentFullMapBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        recordId = getArguments() == null ? -1 : getArguments().getLong(ARG_ID, -1);
        binding.btnFullBack.setOnClickListener(v ->
                requireActivity().getOnBackPressedDispatcher().onBackPressed());
        map = MapViewFactory.create(requireContext(), binding.fullMapContainer);
        map.setInteractive(true);
        if (pendingTrack != null) applyTrack(pendingTrack);
        RecordRepository.get(requireContext()).find(recordId, record -> {
            if (getActivity() == null) return;
            getActivity().runOnUiThread(() -> {
                if (binding == null) return;
                render(record);
            });
        });
    }

    private void render(RunRecord r) {
        if (r == null) return;
        List<TrackPoint> pts = PolylineCodec.decode(r.polyline);
        List<LatLng> track = new ArrayList<>();
        for (TrackPoint p : pts) track.add(new LatLng(p.lat, p.lng));
        pendingTrack = track;
        applyTrack(track);
    }

    private void applyTrack(List<LatLng> track) {
        if (map == null) return;
        map.setTrack(track);
        if (track.size() >= 2) {
            map.setEndpoints(track.get(0), track.get(track.size() - 1));
        }
        map.fitTrack();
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
