package ru.voboost.ui.qinggan;

import java.util.WeakHashMap;

import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;

/**
 * Theme pass over composed views. The OEM skin engine has no delivery for
 * programmatically created containers: fragments themselves call updateTheme()
 * on their widgets (DisplayFragment.updateTheme etc.). We mirror that: after
 * composing and again on theme change, walk our subtree calling updateTheme()
 * on OEM widgets that expose it and re-resolving name-based backgrounds.
 *
 * <p>OEM widget classes are resolved reflectively and guarded: the theme pass
 * runs in every target process and not every process ships every widget
 * package (TitleSwitcherView lives in the setting app's netlib, absent from
 * vehiclesetting — a hard reference crashed the OutingEditor there).
 */
public final class Theme {
    /** Independent symbolic bindings owned by this view. */
    private static final class SkinColors {
        String background;
        String text;
        String textStates;
        String slider;
    }

    private static final WeakHashMap<View, SkinColors> SKIN_COLORS = new WeakHashMap<>();

    private static SkinColors colors(View view) {
        synchronized (SKIN_COLORS) {
            SkinColors colors = SKIN_COLORS.get(view);
            if (colors == null) {
                colors = new SkinColors();
                SKIN_COLORS.put(view, colors);
            }
            return colors;
        }
    }

    static void skinTextColor(android.widget.TextView view, String colorName) {
        colors(view).text = colorName;
        int color = Resource.color(view.getContext(), colorName);
        if (color != 0) view.setTextColor(color);
    }

    static void skinTextStates(android.widget.TextView view, String name) {
        colors(view).textStates = name;
        android.content.res.ColorStateList states =
                Resource.colorStateList(view.getContext(), name);
        if (states != null) view.setTextColor(states);
    }

    static void skinSlider(View view, String name) {
        colors(view).slider = name;
        Drawable drawable = Resource.drawable(view.getContext(), name);
        if (drawable == null) return;
        try {
            view.getClass().getMethod("setSliderDrawable", Drawable.class).invoke(view, drawable);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("oem-radio-slider-capability-missing", failure);
        }
    }

    /** updateTheme()-capable OEM widget classes, resolved lazily per process. */
    private static final WeakHashMap<String, Class<?>> THEME_WIDGETS = new WeakHashMap<>();

    private static Class<?> themeWidget(View view, String className) {
        synchronized (THEME_WIDGETS) {
            Class<?> resolved = THEME_WIDGETS.get(className);
            if (resolved == void.class) return null; // known absent in this process
            if (resolved != null) return resolved;
            try {
                resolved = Class.forName(className, false, view.getContext().getClassLoader());
            } catch (Throwable absence) {
                THEME_WIDGETS.put(className, void.class); // not shipped here
                return null;
            }
            THEME_WIDGETS.put(className, resolved);
            return resolved;
        }
    }

    private Theme() {}

    /** Applies the background by name and marks the view for the theme pass. */
    public static void skinBackground(View view, String drawableName) {
        colors(view).background = drawableName;
        Drawable background = Resource.drawable(view.getContext(), drawableName);
        if (background != null) view.setBackground(background);
    }

    /** Recursive updateTheme pass over a composed subtree. */
    public static void apply(View root) {
        if (root instanceof Button.ActionButton) ((Button.ActionButton) root).updateProgress();
        updateTheme(root, "com.qinggan.app.setting.widget.rc4.ItemSwitcherView");
        updateTheme(root, "com.qinggan.setting.netlib.widget.TitleSwitcherView");
        SkinColors colors;
        synchronized (SKIN_COLORS) {
            colors = SKIN_COLORS.get(root);
        }
        if (colors != null) {
            if (colors.background != null) skinBackground(root, colors.background);
            if (root instanceof android.widget.TextView) {
                android.widget.TextView text = (android.widget.TextView) root;
                if (colors.text != null) skinTextColor(text, colors.text);
                if (colors.textStates != null) skinTextStates(text, colors.textStates);
            }
            if (colors.slider != null) skinSlider(root, colors.slider);
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                apply(group.getChildAt(i));
            }
        }
    }

    /** Calls updateTheme() when the view is an instance of the named widget. */
    private static void updateTheme(View view, String className) {
        Class<?> widget = themeWidget(view, className);
        if (widget == null || !widget.isInstance(view)) return;
        try {
            widget.getMethod("updateTheme").invoke(view);
        } catch (Throwable failure) {
            // Best-effort theming; never let it break composition.
        }
    }
}
