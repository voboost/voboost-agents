package ru.voboost.agents.launcher.apps;

import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.TextView;

import ru.voboost.agents.*;

/** Android binding clears managed content while preserving OEM animation ownership. */
public final class LauncherAppsAndroidBindingTarget
        implements LauncherAppsItemBinder.BindingTarget {
    private static final java.util.WeakHashMap<View, Integer> NATIVE_WIDTHS =
            new java.util.WeakHashMap<View, Integer>();
    private final View itemView;
    private final View iconView;
    private final TextView nameView;
    private final Drawable nativeIcon;
    private final boolean steelStyle;
    private final LauncherAppsIconDrawable.NativeStyle nativeStyle;

    public LauncherAppsAndroidBindingTarget(View itemView, View iconView, TextView nameView) {
        this(itemView, iconView, nameView, null);
    }

    public LauncherAppsAndroidBindingTarget(
            View itemView, View iconView, TextView nameView, Drawable nativeIcon) {
        this(itemView, iconView, nameView, nativeIcon, true);
    }

    public LauncherAppsAndroidBindingTarget(
            View itemView,
            View iconView,
            TextView nameView,
            Drawable nativeIcon,
            boolean steelStyle) {
        this(itemView, iconView, nameView, nativeIcon, steelStyle, null);
    }

    LauncherAppsAndroidBindingTarget(
            View itemView,
            View iconView,
            TextView nameView,
            Drawable nativeIcon,
            boolean steelStyle,
            LauncherAppsIconDrawable.NativeStyle nativeStyle) {
        if (itemView == null || iconView == null || nameView == null) {
            throw new IllegalArgumentException("binding-views-required");
        }
        restoreNativeWidth(iconView);
        this.itemView = itemView;
        this.iconView = iconView;
        this.nameView = nameView;
        this.nativeIcon = nativeIcon;
        this.steelStyle = steelStyle;
        this.nativeStyle = nativeStyle;
    }

    @Override
    public void resetRecycledState() {
        restoreNativeWidth(iconView);
        reset(itemView);
        reset(iconView);
        reset(nameView);
        if (iconView.getBackground() instanceof LauncherAppsIconDrawable)
            ((LauncherAppsIconDrawable) iconView.getBackground()).release();
        iconView.setBackground(null);
        nameView.setText(null);
    }

    /** The exact OEM AllAppAdapter.updateItemTheme label operation, without state changes. */
    void applyNativeLabelTheme(Object theme, java.lang.reflect.Method colorMethod)
            throws ReflectiveOperationException {
        android.content.Context context = nameView.getContext();
        int resource =
                context.getResources()
                        .getIdentifier("bubble_text_color", "color", context.getPackageName());
        if (resource == 0 || theme == null)
            throw new IllegalStateException("native-label-theme-unavailable");
        if (colorMethod == null) throw new IllegalStateException("native-label-method-unavailable");
        Object color = colorMethod.invoke(theme, resource);
        if (!(color instanceof Integer))
            throw new IllegalStateException("native-label-color-unavailable");
        nameView.setTextColor((Integer) color);
    }

    @Override
    public void setLabel(String label) {
        nameView.setText(label);
    }

    @Override
    public void setIcon(Object icon) {
        if (!(icon instanceof Drawable)) throw new IllegalArgumentException("drawable-required");
        restoreNativeWidth(iconView);
        if (icon instanceof LauncherAppsIconRenderPlan.Prepared) {
            android.graphics.Bitmap pixels =
                    ((LauncherAppsIconRenderPlan.Prepared) icon).getBitmap();
            android.view.ViewGroup.LayoutParams params = iconView.getLayoutParams();
            if (params != null
                    && params.width > 0
                    && params.height > 0
                    && pixels.getWidth() > pixels.getHeight()) {
                NATIVE_WIDTHS.put(iconView, params.width);
                params.width =
                        Math.round(params.height * (float) pixels.getWidth() / pixels.getHeight());
                iconView.setLayoutParams(params);
            }
        }
        iconView.setBackground(
                nativeIcon == null || icon instanceof LauncherAppsIconRenderPlan.Prepared
                        ? (Drawable) icon
                        : new LauncherAppsIconDrawable(
                                (Drawable) icon, nativeIcon, steelStyle, nativeStyle));
    }

    static void restoreNativeWidth(View view) {
        Integer width = NATIVE_WIDTHS.remove(view);
        android.view.ViewGroup.LayoutParams params = view.getLayoutParams();
        if (width != null && params != null) {
            params.width = width;
            view.setLayoutParams(params);
        }
    }

    static void restoreNativeWidths() {
        for (View view : new java.util.ArrayList<View>(NATIVE_WIDTHS.keySet())) {
            if (view != null) restoreNativeWidth(view);
        }
    }

    @Override
    public void setItemTag(Object bean) {
        itemView.setTag(bean);
    }

    @Override
    public void show() {
        itemView.setVisibility(View.VISIBLE);
        iconView.setVisibility(View.VISIBLE);
        nameView.setVisibility(View.VISIBLE);
    }

    @Override
    public void hide() {
        itemView.setVisibility(View.GONE);
    }

    Observation observe() {
        return new Observation(itemView, iconView, nameView);
    }

    /** Read-only values captured on each side of the managed binding boundary. */
    static final class Observation {
        final View item, icon, name;
        final Object itemTag, iconTag;
        final Drawable drawable;
        final String geometry, state, label, drawableState;

        Observation(View item, View icon, TextView name) {
            this.item = item;
            this.icon = icon;
            this.name = name;
            itemTag = item.getTag();
            iconTag = icon.getTag();
            drawable = icon.getBackground();
            geometry = geometry(item) + ";" + geometry(icon) + ";" + geometry(name);
            state = state(item) + ";" + state(icon) + ";" + state(name);
            label = name.getText() == null ? "" : name.getText().toString();
            drawableState =
                    drawable == null
                            ? "null"
                            : drawable.getBounds().toShortString()
                                    + ":"
                                    + drawable.getLevel()
                                    + ":"
                                    + java.util.Arrays.toString(drawable.getState());
            if (geometry.length() > 256
                    || state.length() > 256
                    || label.length() > 256
                    || drawableState.length() > 256) {
                throw new IllegalStateException("stock-observation-overflow");
            }
        }

        boolean same(Observation other) {
            return other != null
                    && item == other.item
                    && icon == other.icon
                    && name == other.name
                    && itemTag == other.itemTag
                    && iconTag == other.iconTag
                    && drawable == other.drawable
                    && geometry.equals(other.geometry)
                    && state.equals(other.state)
                    && label.equals(other.label)
                    && drawableState.equals(other.drawableState);
        }

        private static String geometry(View view) {
            android.view.ViewGroup.LayoutParams params = view.getLayoutParams();
            return view.getLeft()
                    + ","
                    + view.getTop()
                    + ","
                    + view.getRight()
                    + ","
                    + view.getBottom()
                    + ","
                    + view.getPaddingLeft()
                    + ","
                    + view.getPaddingTop()
                    + ","
                    + view.getPaddingRight()
                    + ","
                    + view.getPaddingBottom()
                    + ","
                    + (params == null ? "null" : params.width + "," + params.height);
        }

        private static String state(View view) {
            return view.getVisibility()
                    + ","
                    + view.isSelected()
                    + ","
                    + view.isActivated()
                    + ","
                    + view.isPressed()
                    + ","
                    + view.getAlpha()
                    + ","
                    + view.getRotation()
                    + ","
                    + view.getScaleX()
                    + ","
                    + view.getScaleY()
                    + ","
                    + view.getTranslationX()
                    + ","
                    + view.getTranslationY();
        }
    }

    private static void reset(View view) {
        // RecyclerView owns animation listeners and transforms, even while a holder is detached.
        // Cancelling here can synchronously recycle a holder inside its own bind callback.
        view.setVisibility(View.VISIBLE);
        view.setSelected(false);
        view.setActivated(false);
        view.setPressed(false);
    }
}
