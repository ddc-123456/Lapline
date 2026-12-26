package com.lapline.run;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.lapline.run.databinding.ActivityMainBinding;
import com.lapline.run.service.RunController;
import com.lapline.run.ui.detail.DetailFragment;
import com.lapline.run.ui.detail.FullMapFragment;
import com.lapline.run.ui.history.HistoryFragment;
import com.lapline.run.ui.plan.AiSettingsFragment;
import com.lapline.run.ui.plan.PlanCreateFragment;
import com.lapline.run.ui.plan.PlanEditFragment;
import com.lapline.run.ui.plan.PlanListFragment;
import com.lapline.run.ui.plan.PlanPreviewFragment;
import com.lapline.run.ui.running.RunningFragment;
import com.lapline.run.ui.settings.SettingsFragment;
import com.lapline.run.ui.setup.SetupFragment;
import com.lapline.run.util.AppPrefs;
import com.lapline.run.util.UiTransitions;

public class MainActivity extends AppCompatActivity {
    private static final int TAB_SETUP = 0;
    private static final int TAB_HISTORY = 1;
    private static final int TAB_SETTINGS = 2;
    private static final int TAB_NONE = -1;

    public static final String EDIT_NEW = "new";
    public static final String EDIT_EXISTING = "existing";
    public static final String EDIT_PREVIEW = "preview";
    public static final String EDIT_FROM_LIST = "list";
    public static final String EDIT_FROM_CREATE = "create";
    public static final String EDIT_FROM_PREVIEW = "preview";

    private ActivityMainBinding binding;
    private int currentTab = TAB_SETUP;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        androidx.core.view.WindowInsetsControllerCompat bars =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(true);
        bars.setAppearanceLightNavigationBars(true);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        applySystemBarInsets();

        binding.tabSetup.setOnClickListener(v -> showSetup());
        binding.tabHistory.setOnClickListener(v -> showHistory());
        binding.tabSettings.setOnClickListener(v -> showSettings());
        registerBackCallback();

        if (savedInstanceState == null) {
            if (RunController.get().isRunning()) {
                showRunning();
            } else {
                showSetup(false);
            }
        } else {
            Fragment current = getSupportFragmentManager().findFragmentById(R.id.container);
            currentTab = tabOf(current);
            if (current instanceof RunningFragment && !RunController.get().isRunning()) {
                showSetup(false);
            } else {
                restoreNavForCurrentFragment();
            }
        }
    }

    /** Keeps content clear of the status bar, gesture bar and keyboard on edge-to-edge devices. */
    private void applySystemBarInsets() {
        final int baseBottomMargin = binding.bottomNav.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams
                ? ((android.view.ViewGroup.MarginLayoutParams) binding.bottomNav.getLayoutParams()).bottomMargin : 0;
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            int bottom = Math.max(bars.bottom, ime.bottom);
            binding.container.setPadding(0, bars.top, 0, bottom);
            android.view.ViewGroup.MarginLayoutParams lp =
                    (android.view.ViewGroup.MarginLayoutParams) binding.bottomNav.getLayoutParams();
            lp.bottomMargin = baseBottomMargin + bars.bottom;
            binding.bottomNav.setLayoutParams(lp);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(binding.getRoot());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (RunController.get().isRunning()) showRunning();
    }

    public void showSetup() {
        showSetup(true);
    }

    private void showSetup(boolean fromTab) {
        boolean forward = fromTab && TAB_SETUP > currentTab;
        replace(new SetupFragment(), "setup", forward);
        currentTab = TAB_SETUP;
        setNav(true, TAB_SETUP);
    }

    public void showHistory() {
        boolean forward = TAB_HISTORY > currentTab;
        replace(new HistoryFragment(), "history", forward);
        currentTab = TAB_HISTORY;
        setNav(true, TAB_HISTORY);
    }

    public void showSettings() {
        boolean forward = TAB_SETTINGS > currentTab;
        replace(new SettingsFragment(), "settings", forward);
        currentTab = TAB_SETTINGS;
        setNav(true, TAB_SETTINGS);
    }

    public void showRunning() {
        replace(new RunningFragment(), "running", true);
        currentTab = TAB_NONE;
        setNav(false, TAB_NONE);
    }

    public void showDetail(long recordId) {
        replace(DetailFragment.newInstance(recordId), "detail", true);
        currentTab = TAB_NONE;
        setNav(false, TAB_NONE);
    }

    public void showFullMap(long recordId) {
        replace(FullMapFragment.newInstance(recordId), "full_map", true);
        currentTab = TAB_NONE;
        setNav(false, TAB_NONE);
    }

    public void showPlanList(boolean forward) {
        replace(new PlanListFragment(), "plan_list", forward);
        currentTab = TAB_NONE;
        setNav(false, TAB_NONE);
    }

    public void showPlanCreate() {
        showPlanCreate(true);
    }

    public void showPlanCreate(boolean forward) {
        replace(new PlanCreateFragment(), "plan_create", forward);
        currentTab = TAB_NONE;
        setNav(false, TAB_NONE);
    }

    public void showPlanPreview() {
        showPlanPreview(true);
    }

    public void showPlanPreview(boolean forward) {
        replace(new PlanPreviewFragment(), "plan_preview", forward);
        currentTab = TAB_NONE;
        setNav(false, TAB_NONE);
    }

    public void showPlanEdit(String mode, long planId, String origin) {
        replace(PlanEditFragment.newInstance(mode, planId, origin), "plan_edit", true);
        currentTab = TAB_NONE;
        setNav(false, TAB_NONE);
    }

    public void showAiSettings(String origin) {
        replace(AiSettingsFragment.newInstance(origin), "ai_settings", true);
        currentTab = TAB_NONE;
        setNav(false, TAB_NONE);
    }


    public void aiSettingsBack(String origin) {
        if (AiSettingsFragment.ORIGIN_PLAN_LIST.equals(origin)) {
            showPlanList(false);
        } else if (AiSettingsFragment.ORIGIN_CREATE.equals(origin)) {
            replace(new PlanCreateFragment(), "plan_create", false);
            currentTab = TAB_NONE;
            setNav(false, TAB_NONE);
        } else if (AiSettingsFragment.ORIGIN_PREVIEW.equals(origin)) {
            replace(new PlanPreviewFragment(), "plan_preview", false);
            currentTab = TAB_NONE;
            setNav(false, TAB_NONE);
        } else {
            replace(new SettingsFragment(), "settings", false);
            currentTab = TAB_SETTINGS;
            setNav(true, TAB_SETTINGS);
        }
    }

    /** forward=true: new page slides in from the right; false: slides in from the left. */
    private void replace(Fragment fragment, String tag, boolean forward) {
        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        UiTransitions.apply(tx, AppPrefs.transitionStyle(this), forward);
        tx.replace(R.id.container, fragment, tag);
        tx.commitAllowingStateLoss();
    }

    private void restoreNavForCurrentFragment() {
        Fragment current = getSupportFragmentManager().findFragmentById(R.id.container);
        if (current instanceof SetupFragment) {
            setNav(true, TAB_SETUP);
        } else if (current instanceof HistoryFragment) {
            setNav(true, TAB_HISTORY);
        } else if (current instanceof SettingsFragment) {
            setNav(true, TAB_SETTINGS);
        } else {
            setNav(false, TAB_NONE);
        }
    }

    private int tabOf(Fragment f) {
        if (f instanceof SetupFragment) return TAB_SETUP;
        if (f instanceof HistoryFragment) return TAB_HISTORY;
        if (f instanceof SettingsFragment) return TAB_SETTINGS;
        return TAB_NONE;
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
                        ((RunningFragment) current).handleBackKey();
                        return;
                    }
                    showSetup(false);
                    return;
                }
                if (current instanceof FullMapFragment) {
                    long id = ((FullMapFragment) current).recordId();
                    replace(DetailFragment.newInstance(id), "detail", false);
                    return;
                }
                if (current instanceof DetailFragment) {
                    replace(new HistoryFragment(), "history", false);
                    currentTab = TAB_HISTORY;
                    setNav(true, TAB_HISTORY);
                    return;
                }
                if (current instanceof PlanListFragment) {
                    showSetup(false);
                    return;
                }
                if (current instanceof PlanCreateFragment) {
                    if (((PlanCreateFragment) current).handleBackKey()) return;
                    return;
                }
                if (current instanceof PlanPreviewFragment) {
                    if (((PlanPreviewFragment) current).handleBackKey()) return;
                    return;
                }
                if (current instanceof PlanEditFragment) {
                    if (((PlanEditFragment) current).handleBackKey()) return;
                    return;
                }
                if (current instanceof AiSettingsFragment) {
                    if (((AiSettingsFragment) current).handleBackKey()) return;
                    return;
                }
                if (current instanceof HistoryFragment || current instanceof SettingsFragment) {
                    showSetup(false);
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                setEnabled(true);
            }
        });
    }
}
