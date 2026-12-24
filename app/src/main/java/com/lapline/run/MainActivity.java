package com.lapline.run;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.lapline.run.databinding.ActivityMainBinding;
import com.lapline.run.service.RunController;
import com.lapline.run.ui.detail.DetailFragment;
import com.lapline.run.ui.history.HistoryFragment;
import com.lapline.run.ui.running.RunningFragment;
import com.lapline.run.ui.setup.SetupFragment;

public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.tabSetup.setOnClickListener(v -> showSetup());
        binding.tabHistory.setOnClickListener(v -> showHistory());
        registerBackCallback();

        if (savedInstanceState == null) {
            if (RunController.get().isRunning()) {
                showRunning();
            } else {
                showSetup();
            }
        } else {
            Fragment current = getSupportFragmentManager().findFragmentById(R.id.container);
            if (current instanceof RunningFragment && !RunController.get().isRunning()) {
                showSetup();
            } else {
                restoreNavForCurrentFragment();
            }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (RunController.get().isRunning()) showRunning();
    }

    public void showSetup() {
        replace(new SetupFragment(), "setup");
        setNav(true, true);
    }

    public void showHistory() {
        replace(new HistoryFragment(), "history");
        setNav(true, false);
    }

    public void showRunning() {
        replace(new RunningFragment(), "running");
        setNav(false, false);
    }

    public void showDetail(long recordId) {
        replace(DetailFragment.newInstance(recordId), "detail");
        setNav(false, false);
    }

    private void replace(Fragment fragment, String tag) {
        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        tx.replace(R.id.container, fragment, tag);
        tx.commitAllowingStateLoss();
    }

    private void restoreNavForCurrentFragment() {
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.container);
        if (current instanceof SetupFragment) {
            setNav(true, true);
        } else if (current instanceof HistoryFragment) {
            setNav(true, false);
        } else {
            setNav(false, false);
        }
    }

    private void setNav(boolean visible, boolean setupSelected) {
        binding.bottomNav.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible) return;
        int ink = getColor(R.color.ink);
        int muted = getColor(R.color.ink_muted);
        binding.tabSetup.setTextColor(setupSelected ? ink : muted);
        binding.tabHistory.setTextColor(setupSelected ? muted : ink);
        binding.tabSetup.setTypeface(null, setupSelected ? Typeface.BOLD : Typeface.NORMAL);
        binding.tabHistory.setTypeface(null, setupSelected ? Typeface.NORMAL : Typeface.BOLD);
    }

    /**
     * Android 16 (targetSdk 36+) dispatches back through OnBackPressedDispatcher;
     * overriding Activity.onBackPressed() is no longer called for predictive back.
     */
    private void registerBackCallback() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                Fragment current = getSupportFragmentManager().findFragmentById(R.id.container);
                if (current instanceof RunningFragment) {
                    if (RunController.get().isRunning()) {
                        // Running must not be dismissed by back; use pause/end controls.
                        return;
                    }
                    showSetup();
                    return;
                }
                if (current instanceof DetailFragment) {
                    showHistory();
                    return;
                }
                if (current instanceof HistoryFragment) {
                    showSetup();
                    return;
                }
                // Root (setup): let the system handle back (exit to launcher).
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                setEnabled(true);
            }
        });
    }
}
