package ru.voboost.agents.launcher.apps;

/** Uses fixed regional OEM chroma without runtime palette analysis or brightness changes. */
final class LauncherAppsMetalPalette {
    private LauncherAppsMetalPalette() {}

    static int tint(int pixel) {
        return tint(pixel, 0, 0);
    }

    /** Highlight chroma replaces the shaded body chroma, while alpha and encoded Y remain owned by the caller. */
    static int tint(int pixel, double shadowWeight, double highlightWeight) {
        double value =
                .2126 * ((pixel >>> 16) & 255)
                        + .7152 * ((pixel >>> 8) & 255)
                        + .0722 * (pixel & 255);
        int index = Math.min(255, (int) Math.round(value));
        int body = LauncherAppsStockMetalPalette.TONES[index];
        int shadow = LauncherAppsStockMetalPalette.SHADOW_TONES[index];
        int highlight = LauncherAppsStockMetalPalette.HIGHLIGHT_TONES[index];
        shadowWeight = Math.max(0, Math.min(1, shadowWeight));
        highlightWeight = Math.max(0, Math.min(1, highlightWeight));
        double bodyY = luminance(body);
        double shadowY = luminance(shadow);
        double highlightY = luminance(highlight);
        int color = pixel & 0xff000000;
        for (int c = 0; c < 3; c++) {
            int shift = 16 - c * 8;
            double chroma = ((body >>> shift) & 255) - bodyY;
            chroma += ((((shadow >>> shift) & 255) - shadowY) - chroma) * shadowWeight;
            chroma += ((((highlight >>> shift) & 255) - highlightY) - chroma) * highlightWeight;
            color |= Math.max(0, Math.min(255, (int) Math.round(value + chroma))) << shift;
        }
        return color;
    }

    private static double luminance(int pixel) {
        return .2126 * ((pixel >>> 16) & 255)
                + .7152 * ((pixel >>> 8) & 255)
                + .0722 * (pixel & 255);
    }
}
