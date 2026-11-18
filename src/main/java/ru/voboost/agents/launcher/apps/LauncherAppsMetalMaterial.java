package ru.voboost.agents.launcher.apps;

/** Restores intermediate body tones without changing native coverage or the contour's light. */
final class LauncherAppsMetalMaterial {
    private static final int RADIUS = 4;
    private static final double[] RANGE = new double[256];
    private static final double[] SPACE = new double[81];

    static {
        for (int index = 0; index < RANGE.length; index++)
            RANGE[index] = Math.exp(-index * index / (2.0 * 12 * 12));
        for (int dy = -RADIUS; dy <= RADIUS; dy++)
            for (int dx = -RADIUS; dx <= RADIUS; dx++)
                SPACE[(dy + RADIUS) * 9 + dx + RADIUS] =
                        Math.exp(-(dx * dx + dy * dy) / (2 * 1.25 * 1.25));
    }

    private LauncherAppsMetalMaterial() {}

    static int[] prepare(int[] pixels, int width, int height) {
        if (width <= 0 || height <= 0 || pixels.length != width * height)
            throw new IllegalArgumentException("material-size-required");
        int[] output = pixels.clone();
        int[] depth = depths(pixels, width, height);
        int[] light = new int[pixels.length];
        for (int index = 0; index < pixels.length; index++) light[index] = luma(pixels[index]);
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                if (depth[index] <= RADIUS) continue;
                double weight = Math.min(1, (depth[index] - RADIUS) / 3.0);
                weight = weight * weight * (3 - 2 * weight);
                double red = 0, green = 0, blue = 0, total = 0;
                for (int dy = -RADIUS; dy <= RADIUS; dy++)
                    for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                        int neighbor = (y + dy) * width + x + dx;
                        int pixel = pixels[neighbor];
                        if ((pixel >>> 24) == 0) continue;
                        double factor =
                                SPACE[(dy + RADIUS) * 9 + dx + RADIUS]
                                        * RANGE[Math.abs(light[index] - light[neighbor])];
                        red += ((pixel >>> 16) & 255) * factor;
                        green += ((pixel >>> 8) & 255) * factor;
                        blue += (pixel & 255) * factor;
                        total += factor;
                    }
                int original = pixels[index];
                output[index] =
                        (original & 0xff000000)
                                | (mix((original >>> 16) & 255, red / total, weight) << 16)
                                | (mix((original >>> 8) & 255, green / total, weight) << 8)
                                | mix(original & 255, blue / total, weight);
            }
        return output;
    }

    static int[] prepare(int[] pixels, int[] surface, int width, int height) {
        if (surface.length != pixels.length)
            throw new IllegalArgumentException("material-surface-size-required");
        int[] output = prepare(pixels, width, height);
        int[] frameBounds = bounds(pixels, width, height),
                surfaceBounds = bounds(surface, width, height);
        if (frameBounds == null || surfaceBounds == null) return output;
        int[] depth = depths(pixels, width, height);
        int end = -1;
        // Detect the native symbol below the upper reflection, never copy that symbol.
        for (int y = frameBounds[1] + 7; y <= (frameBounds[1] + frameBounds[3]) / 2; y++) {
            int details = 0;
            for (int x = frameBounds[0]; x < frameBounds[2]; x++) {
                int index = y * width + x;
                if (depth[index] < 7) continue;
                int reference = sample(surface, width, height, frameBounds, surfaceBounds, x, y);
                if (luma(reference) - luma(pixels[index]) > 32) details++;
            }
            if (details >= Math.max(3, (frameBounds[2] - frameBounds[0]) / 20)) {
                end = y;
                break;
            }
        }
        if (end < 0) return output;
        for (int y = frameBounds[1]; y < end; y++)
            for (int x = frameBounds[0]; x < frameBounds[2]; x++) {
                int index = y * width + x;
                if (depth[index] <= RADIUS) continue;
                double edge = smooth((depth[index] - RADIUS) / 3.0);
                double weight = edge * smooth((end - y) / 6.0);
                int reference = sample(surface, width, height, frameBounds, surfaceBounds, x, y);
                int current = output[index];
                for (int shift = 16; shift >= 0; shift -= 8)
                    current =
                            (current & ~(255 << shift))
                                    | (mix(
                                                    (output[index] >>> shift) & 255,
                                                    (reference >>> shift) & 255,
                                                    weight)
                                            << shift);
                output[index] = current;
            }
        return output;
    }

    private static double smooth(double value) {
        value = Math.max(0, Math.min(1, value));
        return value * value * (3 - 2 * value);
    }

    private static int[] bounds(int[] pixels, int width, int height) {
        int left = width, top = height, right = 0, bottom = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                if ((pixels[y * width + x] >>> 24) != 0) {
                    left = Math.min(left, x);
                    top = Math.min(top, y);
                    right = Math.max(right, x + 1);
                    bottom = Math.max(bottom, y + 1);
                }
        return right > left && bottom > top ? new int[] {left, top, right, bottom} : null;
    }

    private static int sample(
            int[] pixels, int width, int height, int[] from, int[] to, int x, int y) {
        double sx = to[0] + (x - from[0] + .5) * (to[2] - to[0]) / (from[2] - from[0]) - .5;
        double sy = to[1] + (y - from[1] + .5) * (to[3] - to[1]) / (from[3] - from[1]) - .5;
        int left = Math.max(0, Math.min(width - 1, (int) Math.floor(sx)));
        int top = Math.max(0, Math.min(height - 1, (int) Math.floor(sy)));
        int right = Math.min(width - 1, left + 1), bottom = Math.min(height - 1, top + 1);
        double fx = Math.max(0, Math.min(1, sx - left)), fy = Math.max(0, Math.min(1, sy - top));
        int result = 0;
        for (int shift = 16; shift >= 0; shift -= 8) {
            double upper =
                    ((pixels[top * width + left] >>> shift) & 255) * (1 - fx)
                            + ((pixels[top * width + right] >>> shift) & 255) * fx;
            double lower =
                    ((pixels[bottom * width + left] >>> shift) & 255) * (1 - fx)
                            + ((pixels[bottom * width + right] >>> shift) & 255) * fx;
            result |= (int) Math.round(upper * (1 - fy) + lower * fy) << shift;
        }
        return result;
    }

    private static int[] depths(int[] pixels, int width, int height) {
        int[] depth = new int[pixels.length];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                if ((pixels[index] >>> 24) != 0)
                    depth[index] =
                            1
                                    + Math.min(
                                            y == 0 ? 0 : depth[index - width],
                                            x == 0 ? 0 : depth[index - 1]);
            }
        for (int y = height - 1; y >= 0; y--)
            for (int x = width - 1; x >= 0; x--) {
                int index = y * width + x;
                if (depth[index] != 0)
                    depth[index] =
                            Math.min(
                                    depth[index],
                                    1
                                            + Math.min(
                                                    y + 1 == height ? 0 : depth[index + width],
                                                    x + 1 == width ? 0 : depth[index + 1]));
            }
        return depth;
    }

    private static int mix(int original, double filtered, double weight) {
        return (int) Math.round(original + (filtered - original) * weight);
    }

    private static int luma(int pixel) {
        return (int)
                Math.round(
                        .2126 * ((pixel >>> 16) & 255)
                                + .7152 * ((pixel >>> 8) & 255)
                                + .0722 * (pixel & 255));
    }
}
