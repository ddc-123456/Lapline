package com.lapline.run.util;

import androidx.fragment.app.FragmentTransaction;

import com.lapline.run.R;

/**
 * Applies the user-selected fragment transition style.
 * For the slide style, forward moves the new page in from the right; backward
 * (returning to an earlier page/tab) moves it in from the left.
 */
public final class UiTransitions {
    private UiTransitions() {}

    public static void apply(FragmentTransaction tx, String style, boolean forward) {
        if (style == null) style = AppPrefs.TRANSITION_SLIDE;
        switch (style) {
            case AppPrefs.TRANSITION_NONE:
                break;
            case AppPrefs.TRANSITION_FADE:
                tx.setCustomAnimations(R.anim.fade_in, R.anim.fade_out);
                break;
            case AppPrefs.TRANSITION_SLIDE:
            default:
                if (forward) {
                    tx.setCustomAnimations(R.anim.slide_in_right, R.anim.slide_out_left);
                } else {
                    tx.setCustomAnimations(R.anim.slide_in_left, R.anim.slide_out_right);
                }
                break;
        }
    }
}
