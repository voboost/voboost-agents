package ru.voboost.agents.launcher.apps;

import static org.junit.Assert.*;

import java.io.File;
import java.util.concurrent.atomic.AtomicInteger;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class LauncherAppsFramelessIconTest {
    @Test public void originalFiguralAlphaKeepsEveryEdgeAndHoleWithoutNativeFrame() {
        Bitmap input=ring(false), snapshot=input.copy(Bitmap.Config.ARGB_8888,false);
        Bitmap result=render(input,true,false,material(false));
        assertComponentsPreserved(input,result);
        assertTrue("input remains immutable",input.sameAs(snapshot));
        assertEquals(0,Color.alpha(result.getPixel(0,0)));
        assertEquals(0,Color.alpha(result.getPixel(12,12)));
        assertTrue("material comes from the native blue steel",Color.blue(result.getPixel(17,10))>Color.red(result.getPixel(17,10)));
    }

    @Test public void successfulFlatFieldMatteRemovesFrameAndPreservesAntialias() {
        Bitmap input=ring(true),expected=ring(false);
        int[] pixels=new int[24*24];
        input.getPixels(pixels,0,24,0,0,24,24);
        int[] matte=LauncherAppsIconMatte.silhouette(pixels,24,24);
        assertNotNull("flat-field matte is proven before geometry normalization",matte);
        Bitmap coverage=filled(24,Color.TRANSPARENT);
        coverage.setPixels(matte,0,24,0,0,24,24);
        assertAlphaEquals(expected,coverage);
        Bitmap result=render(input,true,false,material(false));
        assertComponentsPreserved(expected,result);
        boolean partial=false;
        for(int y=0;y<result.getHeight();y++)for(int x=0;x<result.getWidth();x++) {
            int alpha=Color.alpha(result.getPixel(x,y));
            if(alpha>0 && alpha<255)partial=true;
        }
        assertTrue("normalized matte retains antialiased coverage",partial);
        assertEquals(0,Color.alpha(result.getPixel(0,0)));
        assertEquals(0,Color.alpha(result.getPixel(12,12)));
    }

    @Test public void opaqueAmbiguousBackgroundRetainsTheCurrentCloudSpaceFrame() {
        Bitmap result=render(gradient(),true,false,material(false));
        assertEquals(255,Color.alpha(result.getPixel(0,0)));
        assertEquals(0xff303030,result.getPixel(0,0));
    }

    @Test public void roundedGradientFieldDoesNotMasqueradeAsAuthoredTransparentSymbol() {
        Bitmap original=gradient();
        for(int y=0;y<24;y++)for(int x=0;x<24;x++)
            if((x<3 || x>20) && (y<3 || y>20))original.setPixel(x,y,Color.TRANSPARENT);
        LauncherAppsIconResolution.Selection selected=LauncherAppsAdaptiveForeground.coverage(
                original.copy(Bitmap.Config.ARGB_8888,false),"rounded-field");
        assertNull("alpha only around tile corners is insufficient separation evidence",selected.pixels);
        Bitmap rendered=render(original,true,false,material(false));
        assertEquals("ambiguous rounded field retains the OEM fallback rim",0xff303030,rendered.getPixel(0,0));
    }

    @Test public void authoredVectorWithAntialiasedRectangularFieldRetainsFrame() throws Throwable {
        Bitmap input=filled(24,Color.WHITE);
        for(int y=0;y<24;y++)for(int x=0;x<24;x++)
            if(x==0 || y==0 || x==23 || y==23)input.setPixel(x,y,Color.argb(1,255,255,255));
        // Opaque anchors keep the alpha-one rim inside the bounded source crop.
        input.setPixel(0,0,Color.WHITE);
        input.setPixel(23,23,Color.WHITE);
        java.lang.reflect.Method coverage=LauncherAppsAdaptiveForeground.class.getDeclaredMethod(
                "coverage",Bitmap.class,String.class,Bitmap.class,boolean.class);
        coverage.setAccessible(true);
        LauncherAppsIconResolution.Selection selected=(LauncherAppsIconResolution.Selection)coverage.invoke(
                null,input.copy(Bitmap.Config.ARGB_8888,false),"authored-vector-rim",null,true);
        assertNull("an alpha-one rim cannot prove a filled vector field is a symbol",selected.pixels);
        assertFalse(selected.authoredCoverage);
        assertEquals("adaptive-opaque-foreground-ambiguous",selected.quality);
        Bitmap framed=render(input,true,false,material(false));
        assertEquals("rejected vector field retains the native frame",255,Color.alpha(framed.getPixel(0,0)));
        selected=(LauncherAppsIconResolution.Selection)coverage.invoke(
                null,ring(false),"authored-vector-figure",null,true);
        assertNotNull("a nonrectangular vector ring remains authored coverage",selected.pixels);
        Bitmap frameless=render(selected.pixels,true,true,material(false));
        assertEquals(0,Color.alpha(frameless.getPixel(0,0)));
        assertEquals(0,Color.alpha(frameless.getPixel(12,12)));
        selected.pixels.recycle();
    }

    @Test public void authoredVectorWithOnlyFaintPerimeterSamplesFallsBackWithoutCrashing() throws Throwable {
        Bitmap input=filled(24,Color.WHITE);
        for(int y=0;y<24;y++)for(int x=0;x<24;x++)
            if(x==0 || y==0 || x==23 || y==23)input.setPixel(x,y,Color.argb(1,255,255,255));
        input.setPixel(0,0,Color.argb(4,255,255,255));
        input.setPixel(23,23,Color.argb(4,255,255,255));
        java.lang.reflect.Method coverage=LauncherAppsAdaptiveForeground.class.getDeclaredMethod(
                "coverage",Bitmap.class,String.class,Bitmap.class,boolean.class);
        coverage.setAccessible(true);
        LauncherAppsIconResolution.Selection selected=(LauncherAppsIconResolution.Selection)coverage.invoke(
                null,input.copy(Bitmap.Config.ARGB_8888,false),"authored-vector-faint-rim",null,true);
        assertNull("faint perimeter cannot prove a separable field",selected.pixels);
        assertFalse(selected.authoredCoverage);
        assertEquals("adaptive-opaque-foreground-ambiguous",selected.quality);
        assertEquals(255,Color.alpha(render(input,true,false,material(false)).getPixel(0,0)));
    }

    @Test public void runtimeReferenceRgbCannotChangeFiguralMaterial() {
        Bitmap first=render(ring(false),true,false,material(false));
        Bitmap second=render(ring(false),true,false,material(true));
        assertAlphaEquals(first,second);
        assertTrue("same geometry uses one fixed material despite native reference RGB",first.sameAs(second));
    }

    @Test public void colorRenderingDoesNotAdoptFramelessMetalPolicy() {
        Bitmap original=ring(false);
        Bitmap before=render(original,false,false,material(false));
        Bitmap after=render(original,false,true,material(true));
        assertTrue("right and Speedy Dash preserve prior colors and geometry",before.sameAs(after));
    }

    @Test public void diskCacheCannotReuseAnActualV2FramedPolicyKey() throws Throwable {
        String legacy="3c72511e6b604461a25eecdffe2d9854f1c49e6e9610a0c3dadf850c09b910eb";
        String current=LauncherAppsIconCache.key("frameless-policy-fixture","same-style");
        assertNotEquals("actual frozen v2 key must not alias the frameless policy",legacy,current);
        File directory=new File(RuntimeEnvironment.getApplication().getCacheDir(),"frameless-version-cache");
        LauncherAppsIconCache cache=new LauncherAppsIconCache(directory);
        LauncherAppsIconCache.Publication publication=new LauncherAppsIconCache.Publication(){@Override public boolean current(){return true;}};
        cache.prepare(legacy,new LauncherAppsIconCache.Renderer(){@Override public Bitmap render(){return filled(24,0xff303030);}},publication);
        cache.close();
        cache=new LauncherAppsIconCache(directory);
        AtomicInteger renders=new AtomicInteger();
        LauncherAppsIconCache.Result result=cache.prepare(current,new LauncherAppsIconCache.Renderer(){@Override public Bitmap render(){renders.incrementAndGet();return ring(false);}},publication);
        assertEquals(1,renders.get());
        assertEquals(0,Color.alpha(result.pixels.getPixel(0,0)));
        cache.close();
        cache=new LauncherAppsIconCache(directory);
        result=cache.prepare(current,new LauncherAppsIconCache.Renderer(){@Override public Bitmap render(){throw new AssertionError("new cached alpha must be read from disk");}},publication);
        assertEquals("disk",result.source);
        assertEquals(0,Color.alpha(result.pixels.getPixel(0,0)));
        cache.close();
    }

    @Test public void framedAndFramelessSourceIdentitiesDoNotAliasPreparedPixels() throws Throwable {
        LauncherAppsIconCache cache=LauncherAppsIconCache.memoryOnly();
        try {
            LauncherAppsIconRenderPlan plan=plan(RuntimeEnvironment.getApplication().getResources(),material(false),true);
            LauncherAppsIconRenderPlan.Prepared framed=plan.prepare(cache,"package-version1-gradient",source(gradient()),publication());
            LauncherAppsIconRenderPlan.Prepared free=plan.prepare(cache,"package-version2-alpha",source(ring(false)),publication());
            assertNotEquals(framed.cacheKey,free.cacheKey);
            assertEquals(255,Color.alpha(framed.getBitmap().getPixel(0,0)));
            assertEquals(0,Color.alpha(free.getBitmap().getPixel(0,0)));
        } finally {cache.close();}
    }

    @Test public void standaloneTransparentRasterAndVectorBecomeValidatedCoverage() throws Throwable {
        LauncherAppsOrderPersistenceTest.Fixture fixture=new LauncherAppsOrderPersistenceTest.Fixture();
        try {
            Resources resources=fixture.application.getResources();
            for(String[] resource:new String[][]{{"authored_alpha_fixture","mipmap"},{"authored_ring_vector_fixture","drawable"}}) {
                int id=resources.getIdentifier(resource[0],resource[1],"com.qinggan.app.launcher");
                LauncherAppsIconResolution.Selection selected=LauncherAppsIconResolution.select(resources,id);
                assertNotNull(selected.pixels);assertTrue(selected.authoredCoverage);
                assertEquals(0,Color.alpha(selected.pixels.getPixel(selected.pixels.getWidth()/2,selected.pixels.getHeight()/2)));
                selected.pixels.recycle();
            }
        } finally {fixture.runtime.stop();}
    }

    static void assertComponentsPreserved(Bitmap before, Bitmap after) {
        assertEquals("resizing preserves separate foreground shapes", components(before), components(after));
    }

    private static int components(Bitmap bitmap) {
        int width = bitmap.getWidth(), height = bitmap.getHeight(), count = 0;
        boolean[] seen = new boolean[width * height];
        java.util.ArrayDeque<Integer> pending = new java.util.ArrayDeque<>();
        for (int start = 0; start < seen.length; start++) {
            if (seen[start] || Color.alpha(bitmap.getPixel(start % width, start / width)) < 128) continue;
            count++;
            seen[start] = true;
            pending.add(start);
            while (!pending.isEmpty()) {
                int index = pending.remove(), x = index % width, y = index / width;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx, ny = y + dy;
                    if (nx < 0 || nx >= width || ny < 0 || ny >= height) continue;
                    int next = ny * width + nx;
                    if (!seen[next] && Color.alpha(bitmap.getPixel(nx, ny)) >= 128) {
                        seen[next] = true;
                        pending.add(next);
                    }
                }
            }
        }
        return count;
    }

    static LauncherAppsIconRenderPlan plan(Resources resources,Bitmap music,boolean steel) {
        Bitmap frame=filled(24,0xff303030),surface=Bitmap.createBitmap(24,24,Bitmap.Config.ARGB_8888);
        for(int y=2;y<22;y++)for(int x=2;x<22;x++)surface.setPixel(x,y,0xffeeeeee);
        return new LauncherAppsIconRenderPlan(resources,surface,frame,surface,filled(24,Color.WHITE),
                24,24,steel,"native-theme","density",steel?0:1,music);
    }

    static Bitmap render(Bitmap input,boolean steel,boolean authored,Bitmap music) {
        Resources resources=Resources.getSystem();
        Bitmap surface=Bitmap.createBitmap(24,24,Bitmap.Config.ARGB_8888);
        for(int y=2;y<22;y++)for(int x=2;x<22;x++)surface.setPixel(x,y,0xffeeeeee);
        LauncherAppsIconDrawable drawable=new LauncherAppsIconDrawable(new BitmapDrawable(resources,input),
                new ColorDrawable(Color.WHITE),steel,new LauncherAppsIconDrawable.NativeStyle(
                new ColorDrawable(0xff303030),new BitmapDrawable(resources,surface),new ColorDrawable(Color.WHITE),
                new BitmapDrawable(resources,music)),authored);
        drawable.setBounds(0,0,24,24);Bitmap output=filled(24,Color.TRANSPARENT);drawable.draw(new Canvas(output));drawable.release();return output;
    }
    static Bitmap material(boolean mirror) {
        Bitmap bitmap=filled(24,Color.TRANSPARENT);
        for(int y=4;y<20;y++)for(int x=4;x<20;x++){
            int value=60+3*(mirror?23-x:x)+2*(23-y);
            bitmap.setPixel(x,y,Color.rgb(value-8,value,value+8));
        }
        return bitmap;
    }
    static Bitmap gradient() {
        Bitmap result=filled(24,Color.WHITE);
        for(int y=0;y<24;y++)for(int x=0;x<24;x++)result.setPixel(x,y,Color.rgb(80+4*x+2*y,10+2*x,160-2*y));
        return result;
    }
    static Bitmap ring(boolean background) {
        Bitmap bitmap=filled(24,background?Color.WHITE:Color.TRANSPARENT);
        for(int y=0;y<24;y++)for(int x=0;x<24;x++) {
            double d=(x+.5-12)*(x+.5-12)+(y+.5-12)*(y+.5-12);
            int alpha=d>16 && d<36?255:(d>9 && d<49?96:0);
            if(background)bitmap.setPixel(x,y,Color.rgb(255-alpha,255-alpha,255-alpha));
            else bitmap.setPixel(x,y,Color.argb(alpha,30,30,30));
        }
        return bitmap;
    }
    static Bitmap filled(int size,int color){Bitmap b=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);b.eraseColor(color);b.setDensity(Bitmap.DENSITY_NONE);return b;}
    static LauncherAppsIconRenderPlan.Source source(final Bitmap bitmap){return new LauncherAppsIconRenderPlan.Source(){@Override public Bitmap load(){return bitmap;}};}
    static LauncherAppsIconCache.Publication publication(){return new LauncherAppsIconCache.Publication(){@Override public boolean current(){return true;}};}
    static void assertAlphaEquals(Bitmap first,Bitmap second) {
        assertEquals(first.getWidth(),second.getWidth());assertEquals(first.getHeight(),second.getHeight());
        for(int y=0;y<first.getHeight();y++)for(int x=0;x<first.getWidth();x++)assertEquals("alpha at "+x+","+y,Color.alpha(first.getPixel(x,y)),Color.alpha(second.getPixel(x,y)));
    }
}
