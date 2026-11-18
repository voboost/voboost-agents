package ru.voboost.ui.qinggan;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;

import com.qinggan.theme.SkinResourceManager;

/**
 * Runtime resource-name resolution against the host Settings/VehicleSetting
 * package. Numeric resource ids are unstable across firmware builds, so every
 * OEM drawable/color/dimension is resolved by NAME at runtime; skin-aware
 * lookups go through SkinResourceManager (the OEM skin engine's own source).
 */
public final class Resource {
    private Resource() {}

    /** getIdentifier by name within the given type of the host package. */
    public static int id(Context context, String type, String name) {
        Resources resources = context.getResources();
        int resolved = resources.getIdentifier(name, type, context.getPackageName());
        if (resolved == 0) {
            // Cross-package fallback: some names live in the shared pateo package.
            resolved = resources.getIdentifier(name, type, "com.pateo.material");
        }
        return resolved;
    }

    /** Skin-aware drawable lookup by resource name. */
    public static Drawable drawable(Context context, String name) {
        int resolved = id(context, "drawable", name);
        if (resolved == 0) {
            return null;
        }
        SkinResourceManager skin = SkinResourceManager.getInstance(context);
        if (skin == null) {
            // No skin engine in this process (netlib/theme package absent):
            // callers already treat a null drawable as "leave the default".
            return null;
        }
        return skin.getDrawable(resolved);
    }

    /** Skin-aware color lookup by resource name. */
    public static int color(Context context, String name) {
        int resolved = id(context, "color", name);
        if (resolved == 0) {
            return 0;
        }
        SkinResourceManager skin = SkinResourceManager.getInstance(context);
        if (skin == null) {
            return 0;
        }
        return skin.getColor(resolved);
    }

    /**
     * ColorStateList lookup by resource name. Color selectors compile under
     * either the color or the drawable type (the OEM references
     * radio_button_text_color_selector as @drawable), so both are probed.
     */
    static android.content.res.ColorStateList colorStateList(Context context, String name) {
        Resources resources = context.getResources();
        int resolved = id(context, "color", name);
        if (resolved == 0) {
            resolved = id(context, "drawable", name);
        }
        if (resolved == 0) {
            return null;
        }
        try {
            SkinResourceManager skin = SkinResourceManager.getInstance(context);
            return skin == null
                    ? resources.getColorStateList(resolved)
                    : "color".equals(resources.getResourceTypeName(resolved))
                            ? skinColorStates(context, skin, resolved)
                            : skin.convertToColorStateList(resources, resolved);
        } catch (Throwable failure) {
            return null;
        }
    }

    /** The OEM text-color binding uses the color-aware QGM converter, not the drawable converter. */
    private static android.content.res.ColorStateList skinColorStates(
            Context context, SkinResourceManager skin, int resolved) {
        try {
            Class<?> manager =
                    Class.forName(
                            "com.qinggan.QGMskin.manager.loader.QGMSkinManager",
                            false,
                            context.getClassLoader());
            Object instance = manager.getMethod("getInstance").invoke(null);
            return (android.content.res.ColorStateList)
                    manager.getMethod("convertToColorStateList", int.class)
                            .invoke(instance, resolved);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            // Preserve the existing effective skin color when this optional OEM API is absent.
            return android.content.res.ColorStateList.valueOf(skin.getColor(resolved));
        }
    }

    public static int dp(Context context, float value) {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        return Math.round(value * metrics.density);
    }
}
