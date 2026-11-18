package com.qinggan.setting.netlib.widget;

/** Lifecycle-only test seam; deliberately does not reproduce OEM pixels or animation. */
public final class LoadingView extends android.view.View {
    public static boolean failTheme;
    public boolean running;
    public int starts;
    public int stops;
    public int themes;
    public int themeColor;
    public int startRadius;
    public int endRadius;
    public LoadingView(android.content.Context context, android.util.AttributeSet attributes) {
        super(context, attributes);
    }
    public void setRadiusSize(int start, int end) { startRadius = start; endRadius = end; }
    public void start() { running = true; starts++; setVisibility(VISIBLE); }
    public void stop() { running = false; stops++; setVisibility(GONE); }
    public void updateTheme(int color) { if (failTheme) throw new IllegalStateException("fixture-theme-unavailable"); themes++; themeColor = color; }
}
