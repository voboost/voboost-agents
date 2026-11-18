package ru.voboost.agents.launcher.apps;

/** Conservative two-color matte. Unsupported artwork is returned unchanged by the caller. */
final class LauncherAppsIconMatte {
    private LauncherAppsIconMatte() {}

    /** Returns a new white alpha silhouette, or null when the input is ambiguous. */
    static int[] silhouette(int[] pixels, int width, int height) {
        if (width < 8 || height < 8 || (long) width * height != pixels.length) return null;
        int[] background = new int[3];
        int border = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = pixels[y * width + x];
                // Existing transparency already carries author intent; do not reinterpret it.
                if ((pixel >>> 24) != 255) return null;
                if (x != 0 && y != 0 && x != width - 1 && y != height - 1) continue;
                for (int c = 0; c < 3; c++) background[c] += channel(pixel, c);
                border++;
            }
        }
        for (int c = 0; c < 3; c++) background[c] = (background[c] + border / 2) / border;
        int farthest = 0, distance = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = pixels[y * width + x];
                int delta = distance(pixel, background);
                if ((x == 0 || y == 0 || x == width - 1 || y == height - 1) && delta > 6)
                    return null;
                if (delta > distance) {
                    distance = delta;
                    farthest = pixel;
                }
            }
        }
        if (distance < 48) return null;
        double length = 0;
        int[] direction = new int[3];
        for (int c = 0; c < 3; c++) {
            direction[c] = channel(farthest, c) - background[c];
            length += direction[c] * direction[c];
        }
        int[] result = new int[pixels.length];
        int solid = 0, intermediate = 0, empty = 0;
        for (int i = 0; i < pixels.length; i++) {
            double projection = 0;
            for (int c = 0; c < 3; c++)
                projection += (channel(pixels[i], c) - background[c]) * direction[c];
            double alpha = projection / length;
            if (alpha < -0.05 || alpha > 1.03) return null;
            for (int c = 0; c < 3; c++) {
                double expected = background[c] + alpha * direction[c];
                if (Math.abs(channel(pixels[i], c) - expected) > 6) return null;
            }
            int coverage = Math.max(0, Math.min(255, (int) Math.round(alpha * 255)));
            if (coverage <= 6) {
                coverage = 0;
                empty++;
            } else if (coverage >= 249) {
                coverage = 255;
                solid++;
            } else intermediate++;
            result[i] = coverage == 0 ? 0 : (coverage << 24) | 0xffffff;
        }
        // A flat symbol and a flat field must dominate; a smooth gradient is not a matte.
        if (solid < Math.max(4, pixels.length / 100)
                || empty < pixels.length / 5
                || intermediate > pixels.length * 15 / 100) return null;
        return result;
    }

    /** Removes a proven uniform field, including rounded alpha corners and multicolour symbols. */
    static int[] uniformField(int[] pixels, int width, int height) {
        if (width < 8 || height < 8 || (long) width * height != pixels.length) return null;
        int[] background = new int[3];
        int samples = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (x != 0 && y != 0 && x != width - 1 && y != height - 1) continue;
                int pixel = pixels[y * width + x];
                if ((pixel >>> 24) < 240) continue;
                for (int c = 0; c < 3; c++) background[c] += channel(pixel, c);
                samples++;
            }
        }
        if (samples < (2 * width + 2 * height - 4) / 4) return null;
        for (int c = 0; c < 3; c++) background[c] = (background[c] + samples / 2) / samples;
        boolean[] fieldEdge = fieldEdge(pixels, width, height, background);
        return removeField(pixels, width, height, background, fieldEdge, false);
    }

    private static int[] removeField(
            int[] pixels,
            int width,
            int height,
            int[] background,
            boolean[] fieldEdge,
            boolean dominant) {
        int[] contrast = new int[pixels.length];
        boolean[] solid = new boolean[pixels.length];
        int empty = 0, figure = 0, flat = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x, pixel = pixels[i];
                int delta = contrast[i] = distance(pixel, background);
                if ((pixel >>> 24) == 0
                        || (!dominant && delta <= 6)
                        || nearBlackUndershoot(pixel, background)
                        || fieldEdge[i]) {
                    contrast[i] = 0;
                    empty++;
                    continue;
                }
                if (!dominant && (x == 0 || y == 0 || x == width - 1 || y == height - 1)) {
                    // A weak translucent field edge is retained after unblending.
                    // Opaque or substantial edge artwork remains ambiguous.
                    if ((pixel >>> 24) >= 240 || (unblend(pixel, background) >>> 24) > 24)
                        return null;
                }
                figure++;
                if ((pixel >>> 24) < 240 || delta < 48) continue;
                boolean uniform = x > 0 && y > 0 && x < width - 1 && y < height - 1;
                if (!uniform) continue;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int neighbor = pixels[(y + dy) * width + x + dx];
                        if ((neighbor >>> 24) < 240 || colorDistance(pixel, neighbor) > 6)
                            uniform = false;
                    }
                if (uniform) {
                    solid[i] = true;
                    flat++;
                }
            }
        }
        // Noise/photos and fields without a distinct compact symbol are not safe mattes.
        if (figure < Math.max(4, pixels.length / 100)
                || empty < pixels.length / 5
                || flat < figure / 3) return null;
        int[] result = new int[pixels.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x, pixel = pixels[i];
                if ((pixel >>> 24) == 0 || (dominant ? fieldEdge[i] : contrast[i] <= 6)) continue;
                if (solid[i]
                        || (dominant
                                && (contrast[i] < 48
                                        || !nearField(fieldEdge, x, y, width, height)))) {
                    result[i] = pixel;
                    continue;
                }
                int reference = -1, nearest = Integer.MAX_VALUE;
                // Prefer a proven flat core. A thin stroke is a fallback only when its
                // stronger local colour can explain this pixel's antialias coverage.
                for (int pass = 0; pass < 2 && reference < 0; pass++) {
                    for (int dy = -6; dy <= 6; dy++) {
                        int yy = y + dy;
                        if (yy < 0 || yy >= height) continue;
                        for (int dx = -6; dx <= 6; dx++) {
                            int xx = x + dx, distance = dx * dx + dy * dy;
                            if (xx < 0 || xx >= width || distance == 0 || distance >= nearest)
                                continue;
                            int j = yy * width + xx;
                            if (pass == 0) {
                                if (!solid[j] || contrast[j] < contrast[i]) continue;
                            } else {
                                if ((pixels[j] >>> 24) < 240
                                        || contrast[j] < 48
                                        || contrast[j] <= contrast[i] + 6) continue;
                            }
                            if (coverage(pixel, pixels[j], background) < 0) continue;
                            reference = j;
                            nearest = distance;
                        }
                    }
                }
                if (reference < 0) {
                    // Keep unexplained weak details with their original composite,
                    // rather than erasing them or treating them as a solid field.
                    result[i] = contrast[i] < 48 ? unblend(pixel, background) : pixel;
                } else {
                    double coverage = coverage(pixel, pixels[reference], background);
                    int alpha = Math.min(255, (int) Math.round((pixel >>> 24) * coverage));
                    result[i] = alpha == 0 ? 0 : (alpha << 24) | (pixels[reference] & 0xffffff);
                }
            }
        }
        return result;
    }

    /** Removes a dominant edge-connected field while retaining contrasting corner artwork. */
    static int[] dominantField(int[] pixels, int width, int height) {
        if (width < 8 || height < 8 || (long) width * height != pixels.length) return null;
        int[] histogram = new int[32768];
        int samples = 0, selected = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                if (x != 0 && y != 0 && x != width - 1 && y != height - 1) continue;
                int pixel = pixels[y * width + x];
                if ((pixel >>> 24) < 32) continue;
                int bin = colorBin(pixel);
                histogram[bin]++;
                if (histogram[bin] > histogram[selected]) selected = bin;
                samples++;
            }
        if (samples < (2 * width + 2 * height - 4) / 4) return null;
        int[] background = new int[3];
        int count = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                if (x != 0 && y != 0 && x != width - 1 && y != height - 1) continue;
                int pixel = pixels[y * width + x];
                if ((pixel >>> 24) < 32 || colorBin(pixel) != selected) continue;
                for (int c = 0; c < 3; c++) background[c] += channel(pixel, c);
                count++;
            }
        if (count == 0) return null;
        for (int c = 0; c < 3; c++) background[c] = (background[c] + count / 2) / count;

        boolean[] visited = new boolean[pixels.length];
        int[] queue = new int[pixels.length];
        for (int seed = 0; seed < pixels.length; seed++) {
            int sx = seed % width, sy = seed / width;
            if (sx != 0 && sy != 0 && sx != width - 1 && sy != height - 1) continue;
            if (visited[seed] || !fieldPixel(pixels[seed], background)) continue;
            int head = 0, tail = 1, matching = 0, covered = 0;
            int fieldLeft = width, fieldRight = -1, fieldTop = height, fieldBottom = -1;
            int[] sides = new int[4];
            queue[0] = seed;
            visited[seed] = true;
            while (head < tail) {
                int i = queue[head++], x = i % width, y = i / width;
                if ((pixels[i] >>> 24) >= 32) {
                    fieldLeft = Math.min(fieldLeft, x);
                    fieldRight = Math.max(fieldRight, x);
                    fieldTop = Math.min(fieldTop, y);
                    fieldBottom = Math.max(fieldBottom, y);
                    if ((pixels[i] >>> 24) >= 240) covered++;
                    if (x == 0 || y == 0 || x == width - 1 || y == height - 1) matching++;
                    if (x == 0) sides[0]++;
                    if (x == width - 1) sides[1]++;
                    if (y == 0) sides[2]++;
                    if (y == height - 1) sides[3]++;
                }
                for (int direction = 0; direction < 4; direction++) {
                    if ((direction == 0 && x == 0)
                            || (direction == 1 && x == width - 1)
                            || (direction == 2 && y == 0)
                            || (direction == 3 && y == height - 1)) continue;
                    int j =
                            i
                                    + (direction == 0
                                            ? -1
                                            : direction == 1 ? 1 : direction == 2 ? -width : width);
                    if (!visited[j] && fieldPixel(pixels[j], background)) {
                        visited[j] = true;
                        queue[tail++] = j;
                    }
                }
            }
            int provenSides = 0;
            for (int i = 0; i < 4; i++) if (sides[i] >= (i < 2 ? height : width) / 4) provenSides++;
            // A header touching three edges is still artwork when other parts extend below it.
            if (fieldRight - fieldLeft + 1 < .75 * width
                    || fieldBottom - fieldTop + 1 < .75 * height) continue;
            if (provenSides < 3 || matching * 5 < samples * 3 || covered < pixels.length / 5)
                continue;
            boolean[] field = new boolean[pixels.length];
            for (int i = 0; i < tail; i++) field[queue[i]] = true;
            return removeField(pixels, width, height, background, field, true);
        }
        return null;
    }

    /** Removes multiple flat boundary colours only when the remaining mark is white. */
    static int[] multicolorField(int[] pixels, int width, int height) {
        if (width < 16 || height < 16 || pixels.length != width * height) return null;
        int[] histogram = new int[32768];
        int edge = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                if (x != 0 && y != 0 && x != width - 1 && y != height - 1) continue;
                int pixel = pixels[y * width + x];
                if ((pixel >>> 24) < 240) continue;
                histogram[colorBin(pixel)]++;
                edge++;
            }
        if (edge < 6) return null;
        java.util.ArrayList<int[]> fields = new java.util.ArrayList<>();
        int supported = 0;
        for (int pass = 0; pass < 3; pass++) {
            int bin = 0;
            for (int i = 1; i < histogram.length; i++) if (histogram[i] > histogram[bin]) bin = i;
            int count = histogram[bin];
            if (count < edge / 6) break;
            int[] color = {0, 0, 0};
            int samples = 0;
            for (int y = 0; y < height; y++)
                for (int x = 0; x < width; x++) {
                    if (x != 0 && y != 0 && x != width - 1 && y != height - 1) continue;
                    int pixel = pixels[y * width + x];
                    if (colorBin(pixel) != bin) continue;
                    for (int c = 0; c < 3; c++) color[c] += channel(pixel, c);
                    samples++;
                }
            for (int c = 0; c < 3; c++) color[c] /= samples;
            int max = Math.max(color[0], Math.max(color[1], color[2]));
            int min = Math.min(color[0], Math.min(color[1], color[2]));
            if (max - min < 100) return null;
            fields.add(color);
            supported += count;
            histogram[bin] = 0;
        }
        if (fields.size() < 2 || supported < edge * .7) return null;
        int[] result = new int[pixels.length];
        int empty = 0, solid = 0, intermediate = 0;
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            if ((pixel >>> 24) == 0) {
                empty++;
                continue;
            }
            boolean backgroundBlend = false;
            for (int a = 0; a < fields.size(); a++)
                for (int b = a + 1; b < fields.size(); b++) {
                    int[] first = fields.get(a), second = fields.get(b);
                    double projection = 0, length = 0;
                    for (int c = 0; c < 3; c++) {
                        double direction = second[c] - first[c];
                        projection += (channel(pixel, c) - first[c]) * direction;
                        length += direction * direction;
                    }
                    double fraction = projection / length;
                    if (fraction < -.06 || fraction > 1.06) continue;
                    boolean fits = true;
                    for (int c = 0; c < 3; c++)
                        if (Math.abs(
                                        channel(pixel, c)
                                                - (first[c] + fraction * (second[c] - first[c])))
                                > 10) fits = false;
                    backgroundBlend |= fits;
                }
            if (backgroundBlend) {
                empty++;
                continue;
            }
            double best = -1;
            for (int[] background : fields) {
                double projection = 0, length = 0;
                for (int c = 0; c < 3; c++) {
                    double direction = 255 - background[c];
                    projection += (channel(pixel, c) - background[c]) * direction;
                    length += direction * direction;
                }
                double alpha = projection / length;
                if (alpha < -.06 || alpha > 1.06) continue;
                boolean fits = true;
                for (int c = 0; c < 3; c++)
                    if (Math.abs(
                                    channel(pixel, c)
                                            - (background[c] + alpha * (255 - background[c])))
                            > 10) fits = false;
                if (fits) best = Math.max(best, Math.max(0, alpha));
            }
            if (best < 0)
                for (int a = 0; a < fields.size(); a++)
                    for (int b = a + 1; b < fields.size(); b++) {
                        int[] first = fields.get(a), second = fields.get(b);
                        double uu = 0, vv = 0, uv = 0, pu = 0, pv = 0;
                        for (int c = 0; c < 3; c++) {
                            double u = second[c] - first[c], v = 255 - first[c];
                            double p = channel(pixel, c) - first[c];
                            uu += u * u;
                            vv += v * v;
                            uv += u * v;
                            pu += p * u;
                            pv += p * v;
                        }
                        double determinant = uu * vv - uv * uv;
                        if (determinant <= 1) continue;
                        double fieldMix = (pu * vv - pv * uv) / determinant;
                        double white = (pv * uu - pu * uv) / determinant;
                        if (fieldMix < -.06 || white < -.06 || fieldMix + white > 1.06) continue;
                        boolean fits = true;
                        for (int c = 0; c < 3; c++)
                            if (Math.abs(
                                            channel(pixel, c)
                                                    - (first[c]
                                                            + fieldMix * (second[c] - first[c])
                                                            + white * (255 - first[c])))
                                    > 10) fits = false;
                        if (fits) best = Math.max(best, Math.max(0, white));
                    }
            if (best < 0) return null;
            int alpha = Math.max(0, Math.min(255, (int) Math.round(best * (pixel >>> 24))));
            if (alpha <= 8) {
                empty++;
                continue;
            }
            if (alpha >= 247) {
                alpha = 255;
                solid++;
            } else intermediate++;
            result[i] = (alpha << 24) | 0xffffff;
        }
        return empty >= pixels.length / 5
                        && solid >= pixels.length / 100
                        && intermediate <= pixels.length * .15
                ? result
                : null;
    }

    /** Handles a uniform field split by a mark joining two opposite boundaries. */
    static int[] splitField(int[] pixels, int width, int height) {
        if (width < 16 || height < 16 || pixels.length != width * height) return null;
        int[] corners = {
            pixels[0], pixels[width - 1], pixels[pixels.length - width], pixels[pixels.length - 1]
        };
        for (int candidate : corners) {
            if ((candidate >>> 24) < 240) continue;
            int votes = 0;
            for (int corner : corners) if (colorDistance(candidate, corner) <= 6) votes++;
            if (votes < 3) continue;
            int[] background = {
                channel(candidate, 0), channel(candidate, 1), channel(candidate, 2)
            };
            boolean[] field = new boolean[pixels.length];
            int[] queue = new int[pixels.length];
            int head = 0, tail = 0;
            for (int y = 0; y < height; y++)
                for (int x = 0; x < width; x++) {
                    int i = y * width + x;
                    if ((x == 0 || y == 0 || x == width - 1 || y == height - 1)
                            && fieldPixel(pixels[i], background)) {
                        field[i] = true;
                        queue[tail++] = i;
                    }
                }
            while (head < tail) {
                int i = queue[head++], x = i % width, y = i / width;
                for (int d = 0; d < 4; d++) {
                    if ((d == 0 && x == 0)
                            || (d == 1 && x == width - 1)
                            || (d == 2 && y == 0)
                            || (d == 3 && y == height - 1)) continue;
                    int j = i + (d == 0 ? -1 : d == 1 ? 1 : d == 2 ? -width : width);
                    if (!field[j] && fieldPixel(pixels[j], background)) {
                        field[j] = true;
                        queue[tail++] = j;
                    }
                }
            }
            int[] sides = new int[4];
            for (int y = 0; y < height; y++) {
                if (field[y * width]) sides[0]++;
                if (field[y * width + width - 1]) sides[1]++;
            }
            for (int x = 0; x < width; x++) {
                if (field[x]) sides[2]++;
                if (field[(height - 1) * width + x]) sides[3]++;
            }
            boolean opposite =
                    (sides[0] >= height * .8 && sides[1] >= height * .8)
                            || (sides[2] >= width * .8 && sides[3] >= width * .8);
            if (opposite && tail >= pixels.length / 5 && tail <= pixels.length * .95)
                return removeField(pixels, width, height, background, field, true);
        }
        return null;
    }

    /** Removes a separated triangular corner ribbon after the outer field has been proven. */
    static void removeCornerBadges(int[] pixels, int width, int height) {
        for (int corner = 0; corner < 4; corner++) {
            boolean right = (corner & 1) != 0, bottom = (corner & 2) != 0;
            int horizontal = cornerExtent(pixels, width, height, right, bottom, false);
            int vertical = cornerExtent(pixels, width, height, right, bottom, true);
            if (horizontal < width * .08
                    || horizontal > width * .45
                    || vertical < height * .08
                    || vertical > height * .45
                    || horizontal < .6 * vertical
                    || vertical < .6 * horizontal) continue;
            int support = 0, area = 0, gap = 0, samples = 0;
            double total = 0;
            for (int pixel : pixels) total += (pixel >>> 24) / 255.;
            for (int v = 0; v <= vertical; v++) {
                int edge = (int) Math.round(horizontal * (1 - (double) v / vertical));
                for (int u = 0; u <= edge; u++) {
                    int x = right ? width - 1 - u : u;
                    int y = bottom ? height - 1 - v : v;
                    area++;
                    if ((pixels[y * width + x] >>> 24) >= 96) support++;
                }
                int outside = edge + Math.max(2, width / 40);
                if (outside < width) {
                    int x = right ? width - 1 - outside : outside;
                    int y = bottom ? height - 1 - v : v;
                    samples++;
                    if ((pixels[y * width + x] >>> 24) < 32) gap++;
                }
            }
            if (support < .55 * area || support > .30 * total || gap < .75 * samples) continue;
            for (int v = 0; v <= vertical; v++)
                for (int u = 0; u <= horizontal; u++) {
                    if ((double) u / horizontal + (double) v / vertical > 1.04) continue;
                    int x = right ? width - 1 - u : u;
                    int y = bottom ? height - 1 - v : v;
                    pixels[y * width + x] = 0;
                }
        }
    }

    private static int cornerExtent(
            int[] pixels, int width, int height, boolean right, boolean bottom, boolean vertical) {
        int length = vertical ? height : width;
        boolean found = false;
        for (int offset = 0; offset < length / 2; offset++) {
            int u = vertical ? 0 : offset, v = vertical ? offset : 0;
            int x = right ? width - 1 - u : u, y = bottom ? height - 1 - v : v;
            if ((pixels[y * width + x] >>> 24) >= 96) found = true;
            else if (found) return offset;
            else if (offset > length * .16) return 0;
        }
        return 0;
    }

    /** Removes only a smooth, very dark perimeter-connected field; enclosed details survive. */
    static int[] darkField(int[] pixels, int width, int height) {
        if (width < 16 || height < 16 || (long) width * height != pixels.length) return null;
        int[] low = {255, 255, 255}, high = {0, 0, 0};
        int samples = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                if (x != 0 && y != 0 && x != width - 1 && y != height - 1) continue;
                int pixel = pixels[y * width + x];
                if ((pixel >>> 24) < 32) continue;
                if (.2126 * channel(pixel, 0)
                                + .7152 * channel(pixel, 1)
                                + .0722 * channel(pixel, 2)
                        > 35) return null;
                for (int c = 0; c < 3; c++) {
                    low[c] = Math.min(low[c], channel(pixel, c));
                    high[c] = Math.max(high[c], channel(pixel, c));
                }
                samples++;
            }
        if (samples < (2 * width + 2 * height - 4) / 2) return null;
        for (int c = 0; c < 3; c++) if (high[c] - low[c] > 140) return null;
        boolean[] field = new boolean[pixels.length];
        int[] queue = new int[pixels.length];
        int head = 0, tail = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                if ((x == 0 || y == 0 || x == width - 1 || y == height - 1)
                        && ((pixels[i] >>> 24) == 0 || inGamut(pixels[i], low, high, 4))) {
                    field[i] = true;
                    queue[tail++] = i;
                }
            }
        while (head < tail) {
            int i = queue[head++], x = i % width, y = i / width;
            for (int direction = 0; direction < 4; direction++) {
                if ((direction == 0 && x == 0)
                        || (direction == 1 && x == width - 1)
                        || (direction == 2 && y == 0)
                        || (direction == 3 && y == height - 1)) continue;
                int j =
                        i
                                + (direction == 0
                                        ? -1
                                        : direction == 1 ? 1 : direction == 2 ? -width : width);
                if (!field[j]
                        && ((pixels[j] >>> 24) == 0
                                || (inGamut(pixels[j], low, high, 4)
                                        && colorDistance(pixels[i], pixels[j]) <= 8))) {
                    field[j] = true;
                    queue[tail++] = j;
                }
            }
        }
        if (tail < pixels.length / 5 || tail > pixels.length * .98) return null;
        int[] result = pixels.clone();
        for (int i = 0; i < result.length; i++) if (field[i]) result[i] = 0;
        return result;
    }

    /** Separates a white mark only when every pixel fits a strongly chromatic field or its antialias. */
    static int[] chromaticField(int[] pixels, int width, int height) {
        if (width < 16 || height < 16 || pixels.length != width * height) return null;
        int[] low = {255, 255, 255}, high = {0, 0, 0};
        int inset = Math.min(2, Math.min(width, height) / 16);
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                if (x > inset && y > inset && x < width - 1 - inset && y < height - 1 - inset)
                    continue;
                int pixel = pixels[y * width + x];
                if ((pixel >>> 24) < 240) continue;
                for (int c = 0; c < 3; c++) {
                    low[c] = Math.min(low[c], channel(pixel, c));
                    high[c] = Math.max(high[c], channel(pixel, c));
                }
            }
        int dominant = 0;
        for (int c = 1; c < 3; c++) if (high[c] > high[dominant]) dominant = c;
        boolean dark = Math.max(high[0], Math.max(high[1], high[2])) <= 160;
        if (dark)
            for (int y = 0; y < height; y++)
                for (int x = 0; x < width; x++) {
                    int i = y * width + x;
                    if (x != 0 && y != 0 && x != width - 1 && y != height - 1) continue;
                    if ((pixels[i] >>> 24) < 240) continue;
                    if (x + 1 < width
                            && (y == 0 || y == height - 1)
                            && (pixels[i + 1] >>> 24) >= 240
                            && colorDistance(pixels[i], pixels[i + 1]) > 8) dark = false;
                    if (y + 1 < height
                            && (x == 0 || x == width - 1)
                            && (pixels[i + width] >>> 24) >= 240
                            && colorDistance(pixels[i], pixels[i + width]) > 8) dark = false;
                }
        boolean chromatic = high[dominant] - low[dominant] >= 160;
        for (int c = 0; c < 3; c++) if (c != dominant && high[c] > 100) chromatic = false;
        if (!dark && !chromatic) return null;
        // A nonlinear dark gradient may have its darkest point inside the tile.
        // Its upper boundary remains bounded by the proven smooth perimeter.
        if (dark) java.util.Arrays.fill(low, 0);
        int[] result = new int[pixels.length];
        int empty = 0, solid = 0, intermediate = 0;
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            if ((pixel >>> 24) < 32
                    || inGamut(
                            pixel, low, high, Math.max(8, 8 * 255 / Math.max(1, pixel >>> 24)))) {
                empty++;
                continue;
            }
            double coverage = 0;
            for (int c = 0; c < 3; c++)
                if (high[c] < 247)
                    coverage =
                            Math.max(
                                    coverage,
                                    (double) (channel(pixel, c) - high[c]) / (255 - high[c]));
            if (coverage <= 0 || coverage > 1) return null;
            for (int c = 0; c < 3; c++) {
                double background =
                        coverage >= .999
                                ? channel(pixel, c) - 255
                                : (channel(pixel, c) - coverage * 255) / (1 - coverage);
                if (coverage >= .999
                        ? Math.abs(background) > 8
                        : background < low[c] - 8 || background > high[c] + 8) return null;
            }
            int alpha = (int) Math.round(coverage * (pixel >>> 24));
            if (alpha >= 249) {
                alpha = pixel >>> 24;
                solid++;
            } else intermediate++;
            result[i] = (alpha << 24) | 0xffffff;
        }
        return empty >= pixels.length / 5
                        && solid >= pixels.length / 100
                        && intermediate <= pixels.length * .15
                ? result
                : null;
    }

    private static boolean inGamut(int pixel, int[] low, int[] high, int tolerance) {
        for (int c = 0; c < 3; c++)
            if (channel(pixel, c) < low[c] - tolerance || channel(pixel, c) > high[c] + tolerance)
                return false;
        return true;
    }

    private static int colorBin(int pixel) {
        return (channel(pixel, 0) >> 3) << 10
                | (channel(pixel, 1) >> 3) << 5
                | (channel(pixel, 2) >> 3);
    }

    private static boolean fieldPixel(int pixel, int[] background) {
        int alpha = pixel >>> 24;
        return alpha == 0
                || distance(pixel, background) <= 6
                || (alpha < 240 && distance(pixel, background) * alpha <= 6 * 255);
    }

    private static boolean nearField(boolean[] field, int x, int y, int width, int height) {
        for (int yy = Math.max(0, y - 1); yy <= Math.min(height - 1, y + 1); yy++)
            for (int xx = Math.max(0, x - 1); xx <= Math.min(width - 1, x + 1); xx++)
                if (field[yy * width + xx]) return true;
        return false;
    }

    /** Separates a flat symbol from a proven smooth planar field, never arbitrary gradients. */
    static int[] gradientField(int[] pixels, int width, int height) {
        if (width < 8 || height < 8 || (long) width * height != pixels.length) return null;
        double[][] plane = new double[3][3];
        double xx = 0, yy = 0;
        int samples = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                if (x != 0 && y != 0 && x != width - 1 && y != height - 1) continue;
                int pixel = pixels[y * width + x];
                if ((pixel >>> 24) < 240) return null;
                double px = (double) x / (width - 1) - .5;
                double py = (double) y / (height - 1) - .5;
                xx += px * px;
                yy += py * py;
                samples++;
                for (int c = 0; c < 3; c++) {
                    plane[c][0] += channel(pixel, c);
                    plane[c][1] += channel(pixel, c) * px;
                    plane[c][2] += channel(pixel, c) * py;
                }
            }
        double range = 0;
        for (int c = 0; c < 3; c++) {
            plane[c][0] /= samples;
            plane[c][1] /= xx;
            plane[c][2] /= yy;
            range = Math.max(range, Math.abs(plane[c][1]) + Math.abs(plane[c][2]));
        }
        if (range < 8 || range > 96) return null;
        int foreground = 0;
        double farthest = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int pixel = pixels[y * width + x];
                if ((pixel >>> 24) < 240) return null;
                double difference = 0;
                for (int c = 0; c < 3; c++) {
                    double background = field(plane, c, x, y, width, height);
                    if (background < -3 || background > 258) return null;
                    difference = Math.max(difference, Math.abs(channel(pixel, c) - background));
                }
                if ((x == 0 || y == 0 || x == width - 1 || y == height - 1) && difference > 3)
                    return null;
                if (difference > farthest) {
                    farthest = difference;
                    foreground = pixel;
                }
            }
        if (farthest < 48) return null;
        int[] result = new int[pixels.length];
        int empty = 0, solid = 0, intermediate = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int pixel = pixels[y * width + x];
                double length = 0, projection = 0;
                for (int c = 0; c < 3; c++) {
                    double background = field(plane, c, x, y, width, height);
                    double direction = channel(foreground, c) - background;
                    length += direction * direction;
                    projection += (channel(pixel, c) - background) * direction;
                }
                if (length < 48 * 48) return null;
                double coverage = projection / length;
                if (coverage < -.03 || coverage > 1.03) return null;
                for (int c = 0; c < 3; c++) {
                    double background = field(plane, c, x, y, width, height);
                    if (Math.abs(
                                    channel(pixel, c)
                                            - (background
                                                    + coverage
                                                            * (channel(foreground, c)
                                                                    - background)))
                            > 6) return null;
                }
                int alpha = Math.max(0, Math.min(255, (int) Math.round(coverage * 255)));
                if (alpha <= 6) {
                    alpha = 0;
                    empty++;
                } else if (alpha >= 249) {
                    alpha = 255;
                    solid++;
                } else intermediate++;
                result[y * width + x] = alpha == 0 ? 0 : (alpha << 24) | 0xffffff;
            }
        if (solid < Math.max(4, pixels.length / 100)
                || empty < pixels.length / 5
                || intermediate > pixels.length * 15 / 100) return null;
        return result;
    }

    private static double field(double[][] plane, int c, int x, int y, int width, int height) {
        return plane[c][0]
                + plane[c][1] * ((double) x / (width - 1) - .5)
                + plane[c][2] * ((double) y / (height - 1) - .5);
    }

    /** Only the translucent outer rim connected to a proven field edge is decorative. */
    private static boolean[] fieldEdge(int[] pixels, int width, int height, int[] background) {
        boolean[] edge = new boolean[pixels.length];
        int[] queue = new int[pixels.length];
        int head = 0, tail = 0;
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                if ((x == 0 || y == 0 || x == width - 1 || y == height - 1)
                        && ((pixels[i] >>> 24) < 240 || nearBlackUndershoot(pixels[i], background))
                        && fieldEdgePixel(pixels[i], background)) {
                    edge[i] = true;
                    queue[tail++] = i;
                }
            }
        while (head < tail) {
            int i = queue[head++], x = i % width, y = i / width;
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    if (Math.abs(dx) + Math.abs(dy) != 1) continue;
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || nx >= width || ny < 0 || ny >= height) continue;
                    int j = ny * width + nx;
                    if (!edge[j] && fieldEdgePixel(pixels[j], background)) {
                        edge[j] = true;
                        queue[tail++] = j;
                    }
                }
        }
        return edge;
    }

    private static boolean fieldEdgePixel(int pixel, int[] background) {
        int alpha = pixel >>> 24;
        return alpha == 0
                || nearBlackUndershoot(pixel, background)
                || (alpha < 240 && (unblend(pixel, background) >>> 24) <= 32);
    }

    private static boolean nearBlackUndershoot(int pixel, int[] background) {
        for (int c = 0; c < 3; c++)
            if (background[c] > 16
                    || channel(pixel, c) > background[c]
                    || background[c] - channel(pixel, c) > 12) return false;
        return true;
    }

    /** Minimal in-gamut coverage that reconstructs the input over the proven field. */
    private static int unblend(int pixel, int[] background) {
        double coverage = 0;
        for (int c = 0; c < 3; c++) {
            int delta = channel(pixel, c) - background[c];
            if (delta < 0) coverage = Math.max(coverage, -(double) delta / background[c]);
            else if (delta > 0)
                coverage = Math.max(coverage, (double) delta / (255 - background[c]));
        }
        if (coverage == 0) return 0;
        int alpha = Math.min(255, (int) Math.round((pixel >>> 24) * coverage));
        int result = alpha << 24;
        for (int c = 0; c < 3; c++) {
            int value =
                    (int)
                            Math.round(
                                    background[c] + (channel(pixel, c) - background[c]) / coverage);
            result |= Math.max(0, Math.min(255, value)) << (16 - c * 8);
        }
        return alpha == 0 ? 0 : result;
    }

    private static double coverage(int pixel, int foreground, int[] background) {
        double length = 0, projection = 0;
        for (int c = 0; c < 3; c++) {
            int direction = channel(foreground, c) - background[c];
            length += direction * direction;
            projection += (channel(pixel, c) - background[c]) * direction;
        }
        if (length == 0) return -1;
        double coverage = projection / length;
        if (coverage < 0 || coverage > 1.03) return -1;
        for (int c = 0; c < 3; c++)
            if (Math.abs(
                            channel(pixel, c)
                                    - (background[c]
                                            + coverage * (channel(foreground, c) - background[c])))
                    > 6) return -1;
        return Math.min(1, coverage);
    }

    private static int colorDistance(int first, int second) {
        int result = 0;
        for (int c = 0; c < 3; c++)
            result = Math.max(result, Math.abs(channel(first, c) - channel(second, c)));
        return result;
    }

    private static int distance(int pixel, int[] background) {
        int result = 0;
        for (int c = 0; c < 3; c++)
            result = Math.max(result, Math.abs(channel(pixel, c) - background[c]));
        return result;
    }

    private static int channel(int pixel, int c) {
        return (pixel >>> (16 - c * 8)) & 255;
    }
}
