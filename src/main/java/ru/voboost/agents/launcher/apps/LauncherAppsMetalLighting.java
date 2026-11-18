package ru.voboost.agents.launcher.apps;

import java.util.Arrays;

/** One directional exterior glint over a shared diagonal material; source alpha is unchanged. */
final class LauncherAppsMetalLighting {
    private LauncherAppsMetalLighting() {}

    static final class Field {
        final float[] coverage;
        final float[] rim;
        final float[] edge;
        final float[] broad;
        final float[] shadow;
        private final int[] bounds;

        Field(
                int[] bounds,
                float[] coverage,
                float[] rim,
                float[] broad,
                float[] shadow,
                float[] edge) {
            this.coverage = coverage;
            this.broad = broad;
            this.shadow = shadow;
            this.bounds = bounds;
            this.rim = rim;
            this.edge = edge;
        }

        double horizontal(int x, int y) {
            return (x + .5 - bounds[0]) / Math.max(1, bounds[2] - bounds[0]);
        }

        double vertical(int x, int y) {
            return (y + .5 - bounds[1]) / Math.max(1, bounds[3] - bounds[1]);
        }

        double body(int x, int y) {
            double u = horizontal(x, y), v = vertical(x, y);
            return material(u, v);
        }
    }

    /** Shared diagonal surface for the body and each independently selected accent. */
    static double material(double u, double v) {
        double lit = 1 - smooth(-.45, 1.20, v - .45 * u);
        double upper = 1.23 - .20 * u;
        double lower = .72 + .10 * u;
        return lower + (upper - lower) * lit;
    }

    static Field capture(int[] pixels, int width, int height, double bevel) {
        int[] labels = new int[pixels.length], queue = new int[pixels.length];
        int[] componentSpans = new int[16];
        int[] figure = {width, height, 0, 0};
        float[] rim = new float[pixels.length], broad = new float[pixels.length];
        float[] edge = new float[pixels.length];
        float[] shadow = new float[pixels.length], coverage = new float[pixels.length];
        int label = 0;
        for (int start = 0; start < pixels.length; start++) {
            if ((pixels[start] >>> 24) == 0 || labels[start] != 0) continue;
            label++;
            int head = 0, tail = 1;
            int[] bounds = {width, height, 0, 0}, histogram = new int[256];
            double mass = 0, centerX = 0, centerY = 0;
            queue[0] = start;
            labels[start] = label;
            while (head < tail) {
                int index = queue[head++], x = index % width, y = index / width;
                int alpha = pixels[index] >>> 24;
                histogram[alpha]++;
                mass += alpha;
                centerX += (x + .5) * alpha;
                centerY += (y + .5) * alpha;
                bounds[0] = Math.min(bounds[0], x);
                bounds[1] = Math.min(bounds[1], y);
                bounds[2] = Math.max(bounds[2], x + 1);
                bounds[3] = Math.max(bounds[3], y + 1);
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue;
                        int next = ny * width + nx;
                        if (labels[next] == 0 && (pixels[next] >>> 24) != 0) {
                            labels[next] = label;
                            queue[tail++] = next;
                        }
                    }
            }
            if (label >= componentSpans.length)
                componentSpans = Arrays.copyOf(componentSpans, componentSpans.length * 2);
            componentSpans[label] = Math.max(bounds[2] - bounds[0], bounds[3] - bounds[1]);
            figure[0] = Math.min(figure[0], bounds[0]);
            figure[1] = Math.min(figure[1], bounds[1]);
            figure[2] = Math.max(figure[2], bounds[2]);
            figure[3] = Math.max(figure[3], bounds[3]);
            int mode = 1;
            for (int alpha = 2; alpha < 256; alpha++)
                if (histogram[alpha] > histogram[mode]) mode = alpha;
            illuminate(
                    pixels,
                    width,
                    labels,
                    label,
                    bounds,
                    mode,
                    centerX / mass,
                    centerY / mass,
                    bevel,
                    rim,
                    broad,
                    shadow,
                    coverage,
                    edge);
        }
        soften(labels, coverage, width, height, bevel, rim, broad, edge);
        Field field = new Field(figure, coverage, rim, broad, shadow, edge);
        for (int i = 0; i < shadow.length; i++)
            if (labels[i] != 0) {
                // The plane owns luminance. Chroma follows that same continuous plane;
                // alpha cuts contribute only a small facet instead of independent dark halos.
                double plane = 1 - smooth(.76, 1.10, field.body(i % width, i / width));
                shadow[i] = (float) (.92 * plane + .08 * shadow[i]);
            }
        double figureSpan = Math.max(1, Math.max(figure[2] - figure[0], figure[3] - figure[1]));
        for (int i = 0; i < rim.length; i++)
            if (labels[i] != 0) {
                double u = field.horizontal(i % width, i / width);
                double v = field.vertical(i % width, i / width);
                // Local upward normals on separate rays cannot restart the shared light
                // in the lower-right shadow. Independent small parts keep their local relief.
                double shared = smooth(.30, .65, componentSpans[labels[i]] / figureSpan);
                double envelope = 1 - .99 * shared * smooth(.16, .43, u * v);
                double direction = (.80 + .20 * (1 - (u + v) / 2)) * envelope;
                rim[i] *= direction;
                edge[i] *= direction;
                broad[i] *= envelope;
            }
        return field;
    }

    private static void illuminate(
            int[] pixels,
            int width,
            int[] labels,
            int label,
            int[] bounds,
            int mode,
            double centerX,
            double centerY,
            double bevel,
            float[] rim,
            float[] broad,
            float[] shadow,
            float[] alpha,
            float[] edge) {
        int w = bounds[2] - bounds[0] + 2, h = bounds[3] - bounds[1] + 2;
        double[] coverage = new double[w * h];
        for (int y = bounds[1]; y < bounds[3]; y++)
            for (int x = bounds[0]; x < bounds[2]; x++) {
                int index = y * width + x;
                if (labels[index] == label) {
                    double value = Math.min(1, (double) (pixels[index] >>> 24) / mode);
                    coverage[(y - bounds[1] + 1) * w + x - bounds[0] + 1] = value;
                    alpha[index] = (float) value;
                }
            }
        // Preserve actual cuts for dark bevels; filled holes only suppress extra bright rims.
        double[] darkSurface = shadows(coverage, w, h, bevel * 1.5);
        for (int y = 1; y < h - 1; y++)
            for (int x = 1; x < w - 1; x++) {
                int index = (y + bounds[1] - 1) * width + x + bounds[0] - 1;
                if (labels[index] == label)
                    shadow[index] = (float) Math.max(0, Math.min(1, darkSurface[y * w + x]));
            }
        fillHoles(coverage, w, h);
        diffuse(coverage, w, h, width, labels, label, bounds, bevel, broad);
        double[] distance = distances(coverage, w, h, 6 * bevel);
        double sigma = bevel / Math.sqrt(2);
        int radius = Math.max(1, (int) Math.ceil(3 * sigma));
        double[] kernel = new double[2 * radius + 1], derivative = new double[kernel.length];
        double sum = 0;
        for (int k = -radius; k <= radius; k++) {
            kernel[k + radius] = Math.exp(-k * k / (2 * sigma * sigma));
            sum += kernel[k + radius];
        }
        for (int k = -radius; k <= radius; k++) {
            kernel[k + radius] /= sum;
            derivative[k + radius] = k * kernel[k + radius] / (sigma * sigma);
        }
        double[] horizontal = new double[coverage.length], slope = new double[coverage.length];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                for (int k = -radius; k <= radius; k++) {
                    int nx = x + k;
                    if (nx < 0 || nx >= w) continue;
                    horizontal[y * w + x] += coverage[y * w + nx] * kernel[k + radius];
                    slope[y * w + x] += coverage[y * w + nx] * derivative[k + radius];
                }
        double[] normalX = new double[coverage.length], normalY = new double[coverage.length];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                double dx = 0, dy = 0;
                for (int k = -radius; k <= radius; k++) {
                    int ny = y + k;
                    if (ny < 0 || ny >= h) continue;
                    dx += slope[ny * w + x] * kernel[k + radius];
                    dy += horizontal[ny * w + x] * derivative[k + radius];
                }
                double length = Math.hypot(dx, dy);
                double gx = 0, gy = 0;
                if (x > 0
                        && y > 0
                        && x < w - 1
                        && y < h - 1
                        && Double.isFinite(distance[y * w + x - 1])
                        && Double.isFinite(distance[y * w + x + 1])
                        && Double.isFinite(distance[(y - 1) * w + x])
                        && Double.isFinite(distance[(y + 1) * w + x])) {
                    gx =
                            signed(distance[y * w + x + 1], coverage[y * w + x + 1])
                                    - signed(distance[y * w + x - 1], coverage[y * w + x - 1]);
                    gy =
                            signed(distance[(y + 1) * w + x], coverage[(y + 1) * w + x])
                                    - signed(distance[(y - 1) * w + x], coverage[(y - 1) * w + x]);
                    double gradient = Math.hypot(gx, gy);
                    if (gradient != 0) {
                        gx /= gradient;
                        gy /= gradient;
                    }
                }
                // Gaussian normals define the bevel. Their finite kernel must not cut off
                // the broader shoulder: signed-distance normals take over continuously.
                double reliable = smooth(0, .08, length * sigma * Math.sqrt(2 * Math.PI));
                normalX[y * w + x] = gx + ((length == 0 ? 0 : dx / length) - gx) * reliable;
                normalY[y * w + x] = gy + ((length == 0 ? 0 : dy / length) - gy) * reliable;
            }
        double[] curvature = new double[coverage.length];
        for (int y = 1; y < h - 1; y++)
            for (int x = 1; x < w - 1; x++) {
                int i = y * w + x;
                curvature[i] =
                        -.5 * (normalX[i + 1] - normalX[i - 1] + normalY[i + w] - normalY[i - w]);
            }
        // Curvature is a low-frequency shape property; pixel-phase derivatives must not
        // turn a smooth rounded contour into alternating white teeth.
        curvature = blur(curvature, w, h, .75 * bevel);
        double cx = centerX + 1 - bounds[0], cy = centerY + 1 - bounds[1];
        for (int y = 1; y < h - 1; y++)
            for (int x = 1; x < w - 1; x++) {
                int local = y * w + x;
                int index = (y + bounds[1] - 1) * width + x + bounds[0] - 1;
                if (labels[index] != label || !Double.isFinite(distance[local])) continue;
                double nx = normalX[local], ny = normalY[local];
                double v = (y - .5) / (h - 2);
                double fade = Math.pow(1 - smooth(0, .92, v), 1.5);
                // A rounded corner turns into the right face gradually. Straight right-facing
                // ray flanks retain their dark facet instead of borrowing a top reflection.
                double bend = Math.max(0, curvature[local] * bevel);
                double rounded = bend * bend / (bend * bend + .0009);
                double straight = smooth(-.35, 0, nx);
                double turn = straight + (smooth(-1, 0, nx) - straight) * rounded;
                double top = Math.max(0, ny) * turn;
                double left = .42 * Math.max(0, nx) * (1 - smooth(0, 1, v));
                double right = .0125 * Math.max(0, -nx) * fade;
                // The signed transition rejects inner cavities without an angular cliff or a
                // visibility test that could erase an independent shelf beneath an overhang.
                double exterior = smooth(-sigma, sigma, nx * (cx - x - .5) + ny * (cy - y - .5));
                double direction = Math.min(1, left + .98 * top + right) * exterior;
                double d = Math.sqrt(distance[y * w + x]) * (coverage[y * w + x] >= .5 ? 1 : -1);
                // Integrate reflected energy only over the covered part of this pixel.
                // The inset band keeps the accepted native contour thickness.
                double band = 0, covered = 0;
                for (int sy = 0; sy < 8; sy++)
                    for (int sx = 0; sx < 8; sx++) {
                        double sample = d + ((sx + .5) / 8 - .5) * nx + ((sy + .5) / 8 - .5) * ny;
                        if (sample < 0) continue;
                        band += profile(sample, bevel);
                        covered++;
                    }
                double reflection = .96 * (covered == 0 ? 0 : band / covered);
                rim[index] = (float) (direction * reflection);
                // A blue-gray reflected facet continues to the bottom after white light fades.
                // It uses the same narrow band; its color belongs to the material renderer.
                edge[index] =
                        (float)
                                ((.32 - .14 * smooth(0, 1, v))
                                        * Math.max(0, nx)
                                        * exterior
                                        * reflection);
            }
    }

    /** A diffuse reflection uses unnormalized energy, so its long tail cannot snap off. */
    private static void diffuse(
            double[] coverage,
            int w,
            int h,
            int width,
            int[] labels,
            int label,
            int[] bounds,
            double bevel,
            float[] broad) {
        double sigma = 5 * bevel;
        int radius = Math.max(1, (int) Math.ceil(4 * sigma));
        double[] kernel = new double[2 * radius + 1], derivative = new double[kernel.length];
        double sum = 0;
        for (int k = -radius; k <= radius; k++) {
            kernel[k + radius] = Math.exp(-k * k / (2 * sigma * sigma));
            sum += kernel[k + radius];
        }
        for (int k = -radius; k <= radius; k++) {
            kernel[k + radius] /= sum;
            derivative[k + radius] = k * kernel[k + radius] / (sigma * sigma);
        }
        double[] horizontal = new double[coverage.length], slope = new double[coverage.length];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                for (int k = -radius; k <= radius; k++) {
                    int nx = x + k;
                    if (nx < 0 || nx >= w) continue;
                    horizontal[y * w + x] += coverage[y * w + nx] * kernel[k + radius];
                    slope[y * w + x] += coverage[y * w + nx] * derivative[k + radius];
                }
        double normalization = sigma * Math.sqrt(2 * Math.PI);
        for (int y = 1; y < h - 1; y++)
            for (int x = 1; x < w - 1; x++) {
                int index = (y + bounds[1] - 1) * width + x + bounds[0] - 1;
                if (labels[index] != label) continue;
                double dx = 0, dy = 0;
                for (int k = -radius; k <= radius; k++) {
                    int ny = y + k;
                    if (ny < 0 || ny >= h) continue;
                    dx += slope[ny * w + x] * kernel[k + radius];
                    dy += horizontal[ny * w + x] * derivative[k + radius];
                }
                double v = (y - .5) / (h - 2);
                double fade = Math.pow(1 - smooth(0, .92, v), 1.5);
                double u = (x - .5) / (w - 2);
                double offset = (u - .30) / .23;
                double crest = .48 + .52 * Math.exp(-.5 * offset * offset);
                // Both side reflections belong to the same upper light and dissolve down.
                // Filled holes cannot introduce independent white outlines.
                broad[index] =
                        (float)
                                (normalization
                                        * (.85 * Math.max(0, dy) * crest
                                                + (.20 * Math.max(0, dx) + .17 * Math.max(0, -dx))
                                                        * fade)
                                        * (1 - .35 * v));
            }
    }

    private static double signed(double distance, double coverage) {
        return Math.sqrt(distance) * (coverage >= .5 ? 1 : -1);
    }

    private static double[] blur(double[] values, int width, int height, double sigma) {
        int radius = Math.max(1, (int) Math.ceil(3 * sigma));
        double[] kernel = new double[2 * radius + 1];
        double sum = 0;
        for (int k = -radius; k <= radius; k++) {
            kernel[k + radius] = Math.exp(-k * k / (2 * sigma * sigma));
            sum += kernel[k + radius];
        }
        for (int k = 0; k < kernel.length; k++) kernel[k] /= sum;
        double[] horizontal = new double[values.length], result = new double[values.length];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                for (int k = -radius; k <= radius; k++)
                    horizontal[y * width + x] +=
                            values[y * width + Math.max(0, Math.min(width - 1, x + k))]
                                    * kernel[k + radius];
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++)
                for (int k = -radius; k <= radius; k++)
                    result[y * width + x] +=
                            horizontal[Math.max(0, Math.min(height - 1, y + k)) * width + x]
                                    * kernel[k + radius];
        return result;
    }

    private static void soften(
            int[] labels,
            float[] coverage,
            int width,
            int height,
            double bevel,
            float[] rim,
            float[] broad,
            float[] reflected) {
        double sigma = .30 * bevel;
        int radius = Math.max(1, (int) Math.ceil(3 * sigma));
        double[] kernel = new double[2 * radius + 1];
        for (int k = -radius; k <= radius; k++)
            kernel[k + radius] = Math.exp(-k * k / (2 * sigma * sigma));
        float[] sharpRim = rim.clone(), sharpBroad = broad.clone();
        float[] sharpReflected = reflected.clone();
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                if (labels[index] == 0) continue;
                double weight = 0, edge = 0, shoulder = 0, reflection = 0;
                for (int dy = -radius; dy <= radius; dy++)
                    for (int dx = -radius; dx <= radius; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue;
                        int next = ny * width + nx;
                        if (labels[next] != labels[index]) continue;
                        double w = coverage[next] * kernel[dx + radius] * kernel[dy + radius];
                        weight += w;
                        edge += w * sharpRim[next];
                        shoulder += w * sharpBroad[next];
                        reflection += w * sharpReflected[next];
                    }
                rim[index] = (float) (edge / weight);
                broad[index] = (float) (shoulder / weight);
                reflected[index] = (float) (reflection / weight);
            }
    }

    private static double[] shadows(double[] coverage, int w, int h, double sigma) {
        int radius = Math.max(1, (int) Math.ceil(3 * sigma));
        double[] kernel = new double[2 * radius + 1], derivative = new double[kernel.length];
        double sum = 0;
        for (int k = -radius; k <= radius; k++) {
            kernel[k + radius] = Math.exp(-k * k / (2 * sigma * sigma));
            sum += kernel[k + radius];
        }
        for (int k = -radius; k <= radius; k++) {
            kernel[k + radius] /= sum;
            derivative[k + radius] = k * kernel[k + radius] / (sigma * sigma);
        }
        double[] horizontal = new double[coverage.length], slope = new double[coverage.length];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                for (int k = -radius; k <= radius; k++) {
                    int nx = x + k;
                    if (nx < 0 || nx >= w) continue;
                    double value = coverage[y * w + nx];
                    horizontal[y * w + x] += value * kernel[k + radius];
                    slope[y * w + x] += value * derivative[k + radius];
                }
        double[] light = new double[coverage.length];
        double normalization = sigma * Math.sqrt(Math.PI);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                double dx = 0, dy = 0;
                for (int k = -radius; k <= radius; k++) {
                    int ny = y + k;
                    if (ny < 0 || ny >= h) continue;
                    dx += slope[ny * w + x] * kernel[k + radius];
                    dy += horizontal[ny * w + x] * derivative[k + radius];
                }
                // Dark facets follow the real alpha cuts, including closed holes.
                // This is an inferred bevel, not a reconstruction of authored relief.
                light[y * w + x] =
                        (.70 * Math.max(0, -dx) + .55 * Math.max(0, -dy)) * normalization;
            }
        return light;
    }

    private static double profile(double distance, double bevel) {
        return smooth(0, .25 * bevel, distance) * (1 - smooth(.85 * bevel, 1.25 * bevel, distance));
    }

    /** Distances to the same subpixel coverage contour; no replacement figure is rendered. */
    private static double[] distances(double[] coverage, int w, int h, double reach) {
        double[] distances = new double[coverage.length];
        Arrays.fill(distances, Double.POSITIVE_INFINITY);
        double[] px = new double[4], py = new double[4];
        for (int y = 0; y < h - 1; y++)
            for (int x = 0; x < w - 1; x++) {
                double a = coverage[y * w + x],
                        b = coverage[y * w + x + 1],
                        c = coverage[(y + 1) * w + x + 1],
                        d = coverage[(y + 1) * w + x];
                int count = 0;
                if ((a >= .5) != (b >= .5)) {
                    px[count] = x + (.5 - a) / (b - a);
                    py[count++] = y;
                }
                if ((b >= .5) != (c >= .5)) {
                    px[count] = x + 1;
                    py[count++] = y + (.5 - b) / (c - b);
                }
                if ((d >= .5) != (c >= .5)) {
                    px[count] = x + (.5 - d) / (c - d);
                    py[count++] = y + 1;
                }
                if ((a >= .5) != (d >= .5)) {
                    px[count] = x;
                    py[count++] = y + (.5 - a) / (d - a);
                }
                if (count == 2) {
                    segment(distances, w, h, px[0], py[0], px[1], py[1], reach);
                } else if (count == 4) {
                    // Resolve a saddle using the cell's coverage rather than a fixed diagonal.
                    boolean joined = (a >= .5) == ((a + b + c + d) / 4 >= .5);
                    int second = joined ? 1 : 3, fourth = joined ? 3 : 1;
                    segment(distances, w, h, px[0], py[0], px[second], py[second], reach);
                    segment(distances, w, h, px[2], py[2], px[fourth], py[fourth], reach);
                }
            }
        return distances;
    }

    private static void segment(
            double[] distances,
            int w,
            int h,
            double ax,
            double ay,
            double bx,
            double by,
            double reach) {
        int left = Math.max(0, (int) Math.floor(Math.min(ax, bx) - reach));
        int right = Math.min(w - 1, (int) Math.ceil(Math.max(ax, bx) + reach));
        int top = Math.max(0, (int) Math.floor(Math.min(ay, by) - reach));
        int bottom = Math.min(h - 1, (int) Math.ceil(Math.max(ay, by) + reach));
        double vx = bx - ax, vy = by - ay, square = vx * vx + vy * vy;
        for (int y = top; y <= bottom; y++)
            for (int x = left; x <= right; x++) {
                double t =
                        square == 0
                                ? 0
                                : Math.max(
                                        0, Math.min(1, ((x - ax) * vx + (y - ay) * vy) / square));
                double dx = x - ax - t * vx, dy = y - ay - t * vy;
                distances[y * w + x] = Math.min(distances[y * w + x], dx * dx + dy * dy);
            }
    }

    private static double smooth(double lower, double upper, double value) {
        double t = Math.max(0, Math.min(1, (value - lower) / (upper - lower)));
        return t * t * (3 - 2 * t);
    }

    /** Fill only this component's holes for lighting; another enclosed part stays independent. */
    private static void fillHoles(double[] coverage, int width, int height) {
        boolean[] exterior = new boolean[coverage.length];
        int[] queue = new int[coverage.length];
        int head = 0, tail = 1;
        queue[0] = 0;
        exterior[0] = true;
        while (head < tail) {
            int index = queue[head++], x = index % width, y = index / width;
            for (int direction = 0; direction < 4; direction++) {
                int nx = x + (direction == 0 ? -1 : direction == 1 ? 1 : 0);
                int ny = y + (direction == 2 ? -1 : direction == 3 ? 1 : 0);
                if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue;
                int next = ny * width + nx;
                if (!exterior[next] && coverage[next] == 0) {
                    exterior[next] = true;
                    queue[tail++] = next;
                }
            }
        }
        boolean[] filled = new boolean[coverage.length];
        head = tail = 0;
        for (int i = 0; i < coverage.length; i++)
            if (!exterior[i] && coverage[i] == 0) {
                queue[tail++] = i;
                filled[i] = true;
            }
        while (head < tail) {
            int index = queue[head++], x = index % width, y = index / width;
            coverage[index] = 1;
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue;
                    int next = ny * width + nx;
                    if (!exterior[next] && !filled[next] && coverage[next] < 1) {
                        filled[next] = true;
                        queue[tail++] = next;
                    }
                }
        }
    }
}
