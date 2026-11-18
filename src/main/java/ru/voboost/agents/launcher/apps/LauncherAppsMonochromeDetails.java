package ru.voboost.agents.launcher.apps;

/** Detects opaque colour detail replaced by a closed hole in an otherwise matching mask. */
final class LauncherAppsMonochromeDetails {
    private LauncherAppsMonochromeDetails() {}

    static boolean lost(
            int[] foreground,
            int width,
            int height,
            int[] monochrome,
            int monoWidth,
            int monoHeight) {
        if (width < 8
                || height < 8
                || monoWidth < 8
                || monoHeight < 8
                || (long) width * height != foreground.length
                || (long) monoWidth * monoHeight != monochrome.length) return false;
        if (matchingDetail(
                foreground, foreground, width, height, monochrome, monoWidth, monoHeight))
            return true;
        // Shadows and detached keys can change the crop and the relative layout of author
        // layers. Prove the detail against their matching dominant parent instead.
        int extent = 128;
        int fw = Math.max(8, width * extent / Math.max(width, height));
        int fh = Math.max(8, height * extent / Math.max(width, height));
        int mw = Math.max(8, monoWidth * extent / Math.max(monoWidth, monoHeight));
        int mh = Math.max(8, monoHeight * extent / Math.max(monoWidth, monoHeight));
        int[] color = sample(foreground, width, height, fw, fh);
        int[] mono = sample(monochrome, monoWidth, monoHeight, mw, mh);
        boolean exterior = false;
        for (boolean value : outside(color, fw, fh)) exterior |= value;
        if (!exterior) return false;
        int[] parent = dominant(color, fw, fh, true);
        int[] monoParent = dominant(mono, mw, mh, false);
        int[] fb = bounds(parent, fw, fh), mb = bounds(monoParent, mw, mh);
        if (fb == null || mb == null) return false;
        int w = fb[2] - fb[0] + 2, h = fb[3] - fb[1] + 2;
        int monow = mb[2] - mb[0] + 2, monoh = mb[3] - mb[1] + 2;
        return matchingDetail(
                crop(color, fw, fb), crop(parent, fw, fb), w, h, crop(mono, mw, mb), monow, monoh);
    }

    private static boolean matchingDetail(
            int[] foreground,
            int[] geometry,
            int width,
            int height,
            int[] monochrome,
            int monoWidth,
            int monoHeight) {
        if (Math.abs((long) width * monoHeight - (long) monoWidth * height) * 100
                > (long) width * monoHeight * 4) return false;
        int extent =
                Math.min(128, Math.min(Math.max(width, height), Math.max(monoWidth, monoHeight)));
        int w = Math.max(8, width * extent / Math.max(width, height));
        int h = Math.max(8, height * extent / Math.max(width, height));
        int[] color = sample(foreground, width, height, w, h);
        int[] mono = sample(monochrome, monoWidth, monoHeight, w, h);
        boolean[] outside = outside(mono, w, h),
                colorOutside = outside(sample(geometry, width, height, w, h), w, h);
        int union = 0, difference = 0, exterior = 0;
        for (int i = 0; i < mono.length; i++) {
            if (colorOutside[i]) exterior++;
            if (!outside[i] || !colorOutside[i]) union++;
            if (outside[i] != colorOutside[i]) difference++;
        }
        // The author foreground must have a real alpha exterior and the same outer shape.
        if (exterior == 0 || union < 16 || difference * 100L > union * 4L) return false;
        boolean[] visited = outside.clone();
        int[] queue = new int[mono.length];
        for (int i = 0; i < mono.length; i++) {
            if (visited[i] || alpha(mono[i]) >= 128) continue;
            int count = component(mono, visited, queue, w, h, i);
            if (count < Math.max(4, union / 1000)) continue;
            int core = 0, opaque = 0, ring = 0;
            long red = 0, green = 0, blue = 0;
            for (int j = 0; j < count; j++) {
                int index = queue[j], x = index % w, y = index / w;
                if (clearCore(mono, w, h, x, y)) {
                    core++;
                    if (alpha(color[index]) >= 240) opaque++;
                }
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx, yy = y + dy;
                        if (xx < 0 || xx >= w || yy < 0 || yy >= h) continue;
                        int neighbor = yy * w + xx;
                        if (alpha(mono[neighbor]) < 240 || alpha(color[neighbor]) < 240) continue;
                        red += channel(color[neighbor], 16);
                        green += channel(color[neighbor], 8);
                        blue += channel(color[neighbor], 0);
                        ring++;
                    }
            }
            if (core < 4 || opaque * 100L < core * 95L || ring < 4) continue;
            int contrast = 0;
            for (int j = 0; j < count; j++) {
                int index = queue[j];
                if (!clearCore(mono, w, h, index % w, index / w)) continue;
                int pixel = color[index];
                if (alpha(pixel) >= 240
                        && Math.max(
                                        Math.abs(channel(pixel, 16) - red / ring),
                                        Math.max(
                                                Math.abs(channel(pixel, 8) - green / ring),
                                                Math.abs(channel(pixel, 0) - blue / ring)))
                                >= 48) contrast++;
            }
            if (contrast * 100L >= core * 80L) return true;
        }
        return false;
    }

    private static int[] dominant(int[] pixels, int width, int height, boolean coherentColor) {
        boolean[] visited = new boolean[pixels.length];
        int[] queue = new int[pixels.length], result = new int[pixels.length];
        int largest = 0, opaque = 0;
        for (int pixel : pixels) if (alpha(pixel) >= 240) opaque++;
        for (int start = 0; start < pixels.length; start++) {
            if (visited[start] || alpha(pixels[start]) < 240) continue;
            int count = 1;
            queue[0] = start;
            visited[start] = true;
            for (int head = 0; head < count; head++) {
                int x = queue[head] % width, y = queue[head] / width;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx, yy = y + dy;
                        if (xx < 0 || xx >= width || yy < 0 || yy >= height) continue;
                        int index = yy * width + xx;
                        if (visited[index] || alpha(pixels[index]) < 240) continue;
                        if (coherentColor && distance(pixels[index], pixels[start]) > 32) continue;
                        visited[index] = true;
                        queue[count++] = index;
                    }
            }
            if (count <= largest) continue;
            largest = count;
            java.util.Arrays.fill(result, 0);
            for (int i = 0; i < count; i++) result[queue[i]] = pixels[queue[i]];
        }
        return largest >= 16 && largest * 4 >= opaque ? result : new int[pixels.length];
    }

    private static int distance(int a, int b) {
        return Math.max(
                Math.abs(channel(a, 16) - channel(b, 16)),
                Math.max(
                        Math.abs(channel(a, 8) - channel(b, 8)),
                        Math.abs(channel(a, 0) - channel(b, 0))));
    }

    private static int[] bounds(int[] pixels, int width, int height) {
        int left = width, top = height, right = 0, bottom = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                if (alpha(pixels[y * width + x]) >= 240) {
                    left = Math.min(left, x);
                    top = Math.min(top, y);
                    right = Math.max(right, x + 1);
                    bottom = Math.max(bottom, y + 1);
                }
        return left < right && top < bottom ? new int[] {left, top, right, bottom} : null;
    }

    private static int[] crop(int[] pixels, int width, int[] bounds) {
        int w = bounds[2] - bounds[0] + 2, h = bounds[3] - bounds[1] + 2;
        int[] result = new int[w * h];
        for (int y = 1; y < h - 1; y++)
            for (int x = 1; x < w - 1; x++)
                result[y * w + x] = pixels[(bounds[1] + y - 1) * width + bounds[0] + x - 1];
        return result;
    }

    private static int[] sample(int[] pixels, int width, int height, int w, int h) {
        int[] result = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                result[y * w + x] =
                        pixels[
                                Math.min(height - 1, (2 * y + 1) * height / (2 * h)) * width
                                        + Math.min(width - 1, (2 * x + 1) * width / (2 * w))];
        return result;
    }

    private static boolean[] outside(int[] pixels, int width, int height) {
        boolean[] result = new boolean[pixels.length];
        int[] queue = new int[pixels.length];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                if (x != 0 && y != 0 && x != width - 1 && y != height - 1) continue;
                int index = y * width + x;
                if (!result[index] && alpha(pixels[index]) < 128)
                    component(pixels, result, queue, width, height, index);
            }
        return result;
    }

    private static int component(
            int[] pixels, boolean[] visited, int[] queue, int width, int height, int start) {
        int count = 1;
        queue[0] = start;
        visited[start] = true;
        for (int head = 0; head < count; head++) {
            int x = queue[head] % width, y = queue[head] / width;
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    int xx = x + dx, yy = y + dy;
                    if (xx < 0 || xx >= width || yy < 0 || yy >= height) continue;
                    int index = yy * width + xx;
                    if (visited[index] || alpha(pixels[index]) >= 128) continue;
                    visited[index] = true;
                    queue[count++] = index;
                }
        }
        return count;
    }

    private static boolean clearCore(int[] pixels, int width, int height, int x, int y) {
        if (x == 0 || y == 0 || x == width - 1 || y == height - 1) return false;
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -1; dx <= 1; dx++)
                if (alpha(pixels[(y + dy) * width + x + dx]) > 16) return false;
        return true;
    }

    private static int alpha(int pixel) {
        return pixel >>> 24;
    }

    private static int channel(int pixel, int shift) {
        return (pixel >>> shift) & 255;
    }
}
