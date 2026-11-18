package ru.voboost.agents.launcher.apps;

/** Pixel-area integration for icon reduction; transparent RGB never contaminates visible edges. */
final class LauncherAppsIconSampling {
    private LauncherAppsIconSampling() {}

    static int[] reduce(
            int[] source,
            int width,
            int height,
            int outWidth,
            int outHeight,
            double scale,
            double offsetX,
            double offsetY,
            double clipLeft,
            double clipTop,
            double clipRight,
            double clipBottom) {
        if (width <= 0
                || height <= 0
                || source.length != width * height
                || outWidth <= 0
                || outHeight <= 0
                || !(scale > 0 && scale < 1))
            throw new IllegalArgumentException("icon-reduction-geometry");
        int[] result = new int[outWidth * outHeight];
        for (int y = 0; y < outHeight; y++) {
            double top = Math.max(y, clipTop), bottom = Math.min(y + 1, clipBottom);
            if (bottom <= top) continue;
            double sy0 = (top - offsetY) / scale, sy1 = (bottom - offsetY) / scale;
            for (int x = 0; x < outWidth; x++) {
                double left = Math.max(x, clipLeft), right = Math.min(x + 1, clipRight);
                if (right <= left) continue;
                double sx0 = (left - offsetX) / scale, sx1 = (right - offsetX) / scale;
                double alpha = 0, red = 0, green = 0, blue = 0;
                for (int sy = Math.max(0, (int) Math.floor(sy0));
                        sy < Math.min(height, (int) Math.ceil(sy1));
                        sy++) {
                    double wy = Math.min(sy + 1, sy1) - Math.max(sy, sy0);
                    for (int sx = Math.max(0, (int) Math.floor(sx0));
                            sx < Math.min(width, (int) Math.ceil(sx1));
                            sx++) {
                        double weight = wy * (Math.min(sx + 1, sx1) - Math.max(sx, sx0));
                        int pixel = source[sy * width + sx];
                        double coverage = (pixel >>> 24) * weight;
                        alpha += coverage;
                        red += ((pixel >>> 16) & 255) * coverage;
                        green += ((pixel >>> 8) & 255) * coverage;
                        blue += (pixel & 255) * coverage;
                    }
                }
                int a = channel(alpha * scale * scale);
                if (a != 0 && alpha > 0)
                    result[y * outWidth + x] =
                            (a << 24)
                                    | (channel(red / alpha) << 16)
                                    | (channel(green / alpha) << 8)
                                    | channel(blue / alpha);
            }
        }
        return result;
    }

    /** Keep subpixel body corners, but do not turn the remote OEM shadow into icon coverage. */
    static int[] cornerCoverage(int[] source, int width, int height, int threshold) {
        if (width <= 0
                || height <= 0
                || source.length != width * height
                || threshold < 1
                || threshold > 255) throw new IllegalArgumentException("icon-mask-geometry");
        int[] result = new int[source.length];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int alpha = source[y * width + x] >>> 24;
                boolean body = alpha >= threshold;
                if (alpha > 0 && !body)
                    for (int dy = -1; dy <= 1 && !body; dy++)
                        for (int dx = -1; dx <= 1; dx++) {
                            int nx = x + dx, ny = y + dy;
                            if (nx >= 0
                                    && ny >= 0
                                    && nx < width
                                    && ny < height
                                    && (source[ny * width + nx] >>> 24) >= threshold) {
                                body = true;
                                break;
                            }
                        }
                if (body && alpha > 0) result[y * width + x] = (alpha << 24) | 0xffffff;
            }
        return result;
    }

    private static int channel(double value) {
        return Math.max(0, Math.min(255, (int) Math.round(value)));
    }
}
