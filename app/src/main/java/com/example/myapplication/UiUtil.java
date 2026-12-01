package com.example.myapplication;

import android.app.Activity;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/** Same edge-to-edge handling MainActivity uses, shared by the sign-in and onboarding screens. */
final class UiUtil {

    private UiUtil() { }

    /** Pads the content so it clears the status bar, nav bar (and keyboard is handled by adjustResize). */
    static void applySystemBarPadding(Activity activity) {
        ViewCompat.setOnApplyWindowInsetsListener(activity.findViewById(android.R.id.content), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }
}
