package com.lapline.run;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.lapline.run.databinding.ActivityMainBinding;
import com.lapline.run.service.RunController;
import com.lapline.run.ui.detail.DetailFragment;
import com.lapline.run.ui.history.HistoryFragment;
import com.lapline.run.ui.running.RunningFragment;
import com.lapline.run.ui.settings.SettingsFragment;
import com.lapline.run.ui.setup.SetupFragment;
import com.lapline.run.util.AppPrefs;
import com.lapline.run.util.UiTransitions;

public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.tabSetup.setOnClickListener(v -> showSetup());
        binding.tabHistory.setOnClickListener(v -> showHistory());
        binding.tabSettings.setOnClickListener(v -> showSettings());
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
        setNav(true, 0);
    }

    public void showHistory() {
        replace(new HistoryFragment(), "history");
        setNav(true, 1);
    }

    public void showSettings() {
        replace(new SettingsFragment(), "settings");
        setNav(true, 2);
    }

    public void showRunning() {
        replace(new RunningFragment(), "running");
        setNav(false, -1);
    }

    public void showDetail(long recordId) {
        replace(DetailFragment.newInstance(recordId), "detail");
        setNav(false, -1);
    }

    private void replace(Fragment fragment, String tag) {
        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        UiTransitions.apply(tx, AppPrefs.transitionStyle(this));
        tx.replace(R.id.container, fragment, tag);
        tx.commitAllowingStateLoss();
    }

    private void restoreNavForCurrentFragment() {
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.container);
        if (current instanceof SetupFragment) {
            setNav(true, 0);
        } else if (current instanceof HistoryFragment) {
            setNav(true, 1);
        } else if (current instanceof SettingsFragment) {
            setNav(true, 2);
        } else {
            setNav(false, -1);
        }
    }

    private void setNav(boolean visible, int selectedTab) {
        binding.bottomNav.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible) return;
        int ink = getColor(R.color.ink);
        int muted = getColor(R.color.ink_muted);
        TextView[] tabs = {binding.tabSetup, binding.tabHistory, binding.tabSettings};
        for (int i = 0; i < tabs.length; i++) {
            boolean on = i == selectedTab;
            tabs[i].setSelected(on);
            tabs[i].setTextColor(on ? ink : muted);
            tabs[i].setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    private void registerBackCallback() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                Fragment current = getSupportFragmentManager().findFragmentById(R.id.container);
                if (current instanceof RunningFragment) {
                    if (RunController.get().isRunning()) {
                        return;
                    }
                    showSetup();
                    return;
                }
                if (current instanceof DetailFragment) {
                    showHistory();
                    return;
                }
                if (current instanceof HistoryFragment || current instanceof SettingsFragment) {
                    showSetup();
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                setEnabled(true);
            }
        });
    }
}
