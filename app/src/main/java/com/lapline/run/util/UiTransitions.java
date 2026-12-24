package com.lapline.run.util;

import androidx.fragment.app.FragmentTransaction;

import com.lapline.run.R;

/** Applies the user-selected fragment transition style. */
public final class UiTransitions {
    private UiTransitions() {}

    public static void apply(FragmentTransaction tx, String style) {
        if (style == null) style = AppPrefs.TRANSITION_SLIDE;
        switch (style) {
            case AppPrefs.TRANSITION_NONE:
                break;
            case AppPrefs.TRANSITION_FADE:
                tx.setCustomAnimations(R.anim.fade_in, R.anim.fade_out);
                break;
            case AppPrefs.TRANSITION_SLIDE:
            default:
                tx.setCustomAnimations(R.anim.slide_in_right, R.anim.slide_out_left);
                break;
        }
    }
}
