package com.drhowdydoo.appinfo.util;

import android.graphics.Outline;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Applies a circular crop only to legacy, non-adaptive application icons.
 * Adaptive icons keep the mask chosen by the device (for example, MIUI's squircle).
 */
public final class AppIconShape {

    private static final ViewOutlineProvider CIRCLE_OUTLINE = new ViewOutlineProvider() {
        @Override
        public void getOutline(@NonNull View view, @NonNull Outline outline) {
            outline.setOval(0, 0, view.getWidth(), view.getHeight());
        }
    };

    private AppIconShape() {
        // Utility class.
    }

    /**
     * Uses the platform/OEM adaptive mask for adaptive icons and a circle for all others.
     */
    public static void apply(@NonNull ImageView imageView, @Nullable Drawable icon) {
        if (containsAdaptiveIcon(icon)) {
            // AdaptiveIconDrawable already clips itself using the device's icon mask.
            imageView.setClipToOutline(false);
            imageView.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
        } else {
            // Legacy bitmap/vector icons do not carry an adaptive mask.
            imageView.setOutlineProvider(CIRCLE_OUTLINE);
            imageView.setClipToOutline(true);
        }
        imageView.invalidateOutline();
    }

    private static boolean containsAdaptiveIcon(@Nullable Drawable drawable) {
        if (drawable == null) {
            return false;
        }

        if (drawable instanceof AdaptiveIconDrawable) {
            return true;
        }

        // Some package managers wrap the app icon before returning it.
        if (drawable instanceof DrawableWrapper) {
            return containsAdaptiveIcon(((DrawableWrapper) drawable).getDrawable());
        }

        if (drawable instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) drawable;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) {
                if (containsAdaptiveIcon(layers.getDrawable(i))) {
                    return true;
                }
            }
        }

        return false;
    }
}
