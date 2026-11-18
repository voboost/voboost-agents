package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsFramelessGeometryTest {
    @Test
    public void youtubeAspectUsesStandaloneWidthWithoutStretching() {
        Rect bounds = visible(render(208, 144, false));
        assertEquals(148, bounds.width());
        assertTrue(Math.abs(bounds.height() - 148f * 144 / 208) <= 1);
        assertInsideEnvelope(bounds);
    }

    @Test
    public void tallFigureUsesHeightLimitWithoutClipping() {
        Bitmap rendered = render(144, 300, false);
        assertTrue(visible(rendered, 32).bottom <= 136);
        Rect bounds = visible(rendered);
        assertEquals(135, bounds.height());
        assertEquals(1, bounds.top);
        assertEquals(19, 155 - bounds.bottom);
        assertTrue(Math.abs(bounds.width() - 135f * 144 / 300) <= 1);
        assertInsideEnvelope(bounds);
    }

    @Test
    public void squareFigureUsesSmallerEnvelopeAxis() {
        Rect bounds = visible(render(300, 300, false));
        assertEquals(120, bounds.width());
        assertEquals(120, bounds.height());
        assertInsideEnvelope(bounds);
    }

    @Test
    public void smallOnlyRasterIsMattedAtWorkingResolutionAndFitsEnvelope() {
        Rect bounds = visible(render(40, 30, false));
        assertEquals(148, bounds.width());
        assertTrue(Math.abs(bounds.height() - 148f * 30 / 40) <= 1);
        assertInsideEnvelope(bounds);
    }

    @Test
    public void retainedBackgroundKeepsNativeFrameGeometry() {
        Rect bounds = visible(render(208, 144, true));
        assertEquals(new Rect(26, 26, 125, 125), bounds);
    }

    @Test
    public void sparseEnclosedFigureUsesAvailableSquareWithoutStretching() {
        Bitmap input = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888);
        android.graphics.Path diamond = new android.graphics.Path();
        diamond.moveTo(200, 40);
        diamond.lineTo(360, 200);
        diamond.lineTo(200, 360);
        diamond.lineTo(40, 200);
        diamond.close();
        android.graphics.Paint paint =
                new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setStyle(android.graphics.Paint.Style.STROKE);
        paint.setStrokeWidth(16);
        new Canvas(input).drawPath(diamond, paint);
        Rect bounds = visible(render(input, false));
        assertTrue(bounds.toString(), bounds.width() >= 133 && bounds.width() <= 135);
        assertTrue(bounds.toString(), bounds.height() >= 133 && bounds.height() <= 135);
    }

    @Test
    public void lowWideFiguresKeepTheirPixelsAndPlacement() {
        // Wide wordmarks and low symbols already clear the label.
        for (int[] size : new int[][] {{148, 40}, {120, 90}, {100, 100}, {148, 60}}) {
            Bitmap input = silhouette(150, 1, 25, size[0], size[1]);
            assertSame(input, LauncherAppsIconDrawable.labelClearance(input));
        }
    }

    @Test
    public void figureMovesBeforeItShrinksAndScalesWithViewport() {
        for (int density : new int[] {1, 2, 3}) {
            Bitmap input = silhouette(150 * density, 20 * density, 30 * density,
                    60 * density, 110 * density);
            Rect bounds = visible(LauncherAppsIconDrawable.labelClearance(input));
            assertEquals(110 * density, bounds.height());
            assertEquals(60 * density, bounds.width());
            assertEquals(136 * density, bounds.bottom);
            assertEquals(19 * density, 155 * density - bounds.bottom);
        }
    }

    @Test
    public void tallFigureShrinksOnlyToAvailableSpaceAtEachDensity() {
        for (int density : new int[] {1, 2, 3}) {
            Bitmap input = silhouette(150 * density, 40 * density, density,
                    60 * density, 148 * density);
            Rect bounds = visible(LauncherAppsIconDrawable.labelClearance(input));
            assertEquals(density, bounds.top);
            assertEquals(136 * density, bounds.bottom);
            assertTrue(Math.abs(bounds.width() - 60f * density * 135 / 148) <= 1);
        }
    }

    private static Bitmap silhouette(int extent, int left, int top, int width, int height) {
        Bitmap input = Bitmap.createBitmap(extent, extent, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(input);
        android.graphics.Paint paint = new android.graphics.Paint();
        paint.setColor(Color.WHITE);
        canvas.drawRect(left, top, left + width, top + height, paint);
        return input;
    }

    @Test
    public void preparedWideFigureUsesExpandedViewportOnlyForLowAspect() {
        Resources resources = Resources.getSystem();
        Bitmap nativeBody = silhouette(150, 26, 26, 99, 99);
        BitmapDrawable body = new BitmapDrawable(resources, nativeBody);
        for (int[] size : new int[][] {{600, 200}, {600, 340}}) {
            Bitmap source = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
            source.eraseColor(Color.WHITE);
            LauncherAppsIconDrawable drawable = new LauncherAppsIconDrawable(
                    new BitmapDrawable(resources, source), body, true,
                    new LauncherAppsIconDrawable.NativeStyle(body, body, body, body), true, false);
            Bitmap result = drawable.preparedPixels(150, 150);
            Rect bounds = visible(result);
            if (size[0] >= size[1] * 2) {
                assertEquals(202, result.getWidth());
                assertEquals(200, bounds.width());
                assertTrue(visible(result, 32).bottom <= 136);
            } else assertEquals(150, result.getWidth());
            drawable.release();
        }
    }

    @Test
    public void preparedFallbackPreservesOrdinaryCanvasTransform() {
        Resources resources = Resources.getSystem();
        Bitmap source = silhouette(300, 30, 60, 220, 80);
        Bitmap reference = silhouette(150, 25, 25, 100, 100);
        for (boolean steel : new boolean[] {true, false}) {
            LauncherAppsIconDrawable drawable = new LauncherAppsIconDrawable(
                    new BitmapDrawable(resources, source), new BitmapDrawable(resources, reference), steel);
            drawable.setBounds(0, 0, 150, 150);
            Bitmap expected = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
            drawable.draw(new Canvas(expected));
            Bitmap prepared = drawable.preparedPixels(150, 150);
            assertEquals(150, prepared.getWidth());
            assertEquals(150, prepared.getHeight());
            assertTrue(expected.sameAs(prepared));
            drawable.release();
        }
    }

    @Test
    public void expandedPreparedViewRestoresNativeWidthOnReuse() {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        android.widget.LinearLayout item = new android.widget.LinearLayout(context);
        android.view.View icon = new android.view.View(context);
        icon.setLayoutParams(new android.widget.LinearLayout.LayoutParams(150, 150));
        android.widget.TextView label = new android.widget.TextView(context);
        LauncherAppsAndroidBindingTarget target = new LauncherAppsAndroidBindingTarget(item, icon, label);
        Bitmap pixels = Bitmap.createBitmap(202, 150, Bitmap.Config.ARGB_8888);
        target.setIcon(new LauncherAppsIconRenderPlan.Prepared(context.getResources(), pixels));
        assertEquals(202, icon.getLayoutParams().width);
        new LauncherAppsAndroidBindingTarget(item, icon, label);
        assertEquals(150, icon.getLayoutParams().width);
        target.setIcon(new LauncherAppsIconRenderPlan.Prepared(context.getResources(), pixels));
        target.resetRecycledState();
        assertEquals(150, icon.getLayoutParams().width);
        assertEquals(150, icon.getLayoutParams().height);
        target.setIcon(new LauncherAppsIconRenderPlan.Prepared(context.getResources(), pixels));
        LauncherAppsAndroidBindingTarget.restoreNativeWidth(icon);
        assertEquals(150, icon.getLayoutParams().width);
        target.setIcon(new LauncherAppsIconRenderPlan.Prepared(context.getResources(), pixels));
        LauncherAppsAndroidBindingTarget.restoreNativeWidths();
        assertEquals(150, icon.getLayoutParams().width);
        assertEquals(150, icon.getLayoutParams().height);
    }

    private static Bitmap render(int sourceWidth, int sourceHeight, boolean retained) {
        Bitmap input =
                Bitmap.createBitmap(sourceWidth + 40, sourceHeight + 40, Bitmap.Config.ARGB_8888);
        for (int y = 20; y < sourceHeight + 20; y++)
            for (int x = 20; x < sourceWidth + 20; x++) input.setPixel(x, y, Color.WHITE);
        return render(input, retained);
    }

    private static Bitmap render(Bitmap input, boolean retained) {
        Bitmap nativeBody = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
        for (int y = 26; y < 125; y++)
            for (int x = 26; x < 125; x++) nativeBody.setPixel(x, y, 0xff607080);
        Resources resources = Resources.getSystem();
        BitmapDrawable body = new BitmapDrawable(resources, nativeBody);
        LauncherAppsIconDrawable drawable =
                new LauncherAppsIconDrawable(
                        new BitmapDrawable(resources, input),
                        body,
                        true,
                        new LauncherAppsIconDrawable.NativeStyle(body, body, body, body),
                        true,
                        retained);
        drawable.setBounds(0, 0, 150, 150);
        Bitmap output = Bitmap.createBitmap(150, 150, Bitmap.Config.ARGB_8888);
        drawable.draw(new Canvas(output));
        drawable.release();
        return output;
    }

    private static Rect visible(Bitmap bitmap) {
        return visible(bitmap, 128);
    }

    private static Rect visible(Bitmap bitmap, int threshold) {
        Rect bounds = new Rect();
        boolean found = false;
        for (int y = 0; y < bitmap.getHeight(); y++)
            for (int x = 0; x < bitmap.getWidth(); x++)
                if (Color.alpha(bitmap.getPixel(x, y)) >= threshold) {
                    if (!found) {
                        bounds.set(x, y, x + 1, y + 1);
                        found = true;
                    } else bounds.union(x, y, x + 1, y + 1);
                }
        assertTrue(found);
        return bounds;
    }

    private static void assertInsideEnvelope(Rect bounds) {
        assertTrue(new Rect(1, 1, 149, 149).contains(bounds));
    }
}
