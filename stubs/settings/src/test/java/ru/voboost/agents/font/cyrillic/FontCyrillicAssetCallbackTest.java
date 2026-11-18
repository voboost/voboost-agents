package ru.voboost.agents.font.cyrillic;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.res.AssetManager;
import android.graphics.Typeface;
import java.nio.ByteBuffer;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.HookParam;

@RunWith(RobolectricTestRunner.class)
public class FontCyrillicAssetCallbackTest {
    public static Typeface SERIF;
    private static byte[] built;

    @Test
    public void exactAssetRepairsExistingAliasAndPreservesUnrelatedAliasOnStop() throws Throwable {
        requireExternalOemFonts();
        Application app = RuntimeEnvironment.getApplication();
        Typeface stock = Typeface.createFromAsset(app.getAssets(), "font/regular.ttf");
        SERIF = stock;
        built = null;
        FontCyrillicAssetFix fix = fix(app);
        fix.activate();
        assertSame(Typeface.SANS_SERIF, SERIF);
        assertTrue(built != null);
        assertEquals(FontCyrillicRegularFix.OUTPUT_BYTES, built.length);
        assertNull(FontCyrillicRegularFix.patch(built));
        fix.stop();
        assertSame(stock, SERIF);

        SERIF = Typeface.MONOSPACE;
        fix = fix(app);
        fix.activate();
        assertSame(Typeface.MONOSPACE, SERIF);
        Param param = new Param(app.getAssets(), "font/regular.ttf", stock);
        fix.callback().dispatchAfter(param);
        assertSame(Typeface.SANS_SERIF, param.result());
        assertSame(Typeface.MONOSPACE, SERIF);
        fix.stop();
        assertSame(Typeface.MONOSPACE, SERIF);
    }

    @Test
    public void futureAssetLoadsAreCorrectedWhileOtherPathsAndExceptionsStayStock() throws Throwable {
        requireExternalOemFonts();
        Application app = RuntimeEnvironment.getApplication();
        Typeface stock = Typeface.createFromAsset(app.getAssets(), "font/regular.ttf");
        SERIF = Typeface.MONOSPACE;
        FontCyrillicAssetFix fix = fix(app);
        fix.activate();
        Param exact = new Param(app.getAssets(), "font/regular.ttf", stock);
        fix.callback().dispatchAfter(exact);
        assertSame(Typeface.SANS_SERIF, exact.result());
        SERIF = (Typeface) exact.result(); // OEM assignment after the factory returns.
        fix.stop();
        assertSame(stock, SERIF);

        fix = fix(app);
        fix.activate();
        Param other = new Param(app.getAssets(), "font/other.ttf", stock);
        fix.callback().dispatchAfter(other);
        assertSame(stock, other.result());
        Param thrown = new Param(app.getAssets(), "font/regular.ttf", stock);
        RuntimeException failure = new RuntimeException("stock loader failed");
        thrown.setThrowable(failure);
        fix.callback().dispatchAfter(thrown);
        assertSame(stock, thrown.result());
        assertSame(failure, thrown.throwable());
        fix.stop();
        Param stopped = new Param(app.getAssets(), "font/regular.ttf", stock);
        fix.callback().dispatchAfter(stopped);
        assertSame(stock, stopped.result());
    }

    private static FontCyrillicAssetFix fix(Application app) throws Exception {
        AgentContext owner = AgentFixtureContexts.create("font-cyrillic", new JSONObject(),
                AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"), app,
                FontCyrillicAssetCallbackTest.class.getClassLoader(), app.getPackageName());
        FontCyrillicTypefaceFactory factory = FontCyrillicTypefaceFactory.forTesting(
                Builder.class.getConstructor(ByteBuffer.class), Builder.class.getMethod("build"));
        return new FontCyrillicAssetFix(owner, factory,
                FontCyrillicAssetCallbackTest.class.getField("SERIF"));
    }

    @Test
    public void syntheticAssetLeavesTheCallbackAndExistingAliasUnchanged() throws Throwable {
        org.junit.Assume.assumeTrue(System.getProperty("oemFontFixturesDir", "").isEmpty());
        Application app = RuntimeEnvironment.getApplication();
        Typeface stock = Typeface.createFromAsset(app.getAssets(), "font/regular.ttf");
        SERIF = stock;
        built = null;
        FontCyrillicAssetFix fix = fix(app);
        fix.activate();
        assertSame(stock, SERIF);
        Param param = new Param(app.getAssets(), "font/regular.ttf", stock);
        fix.callback().dispatchAfter(param);
        assertSame(stock, param.result());
        assertNull(built);
        fix.stop();
        assertSame(stock, SERIF);
    }

    private static void requireExternalOemFonts() {
        org.junit.Assume.assumeTrue(
                "exact OEM callbacks require -PoemFontFixturesDir=<external-directory>",
                !System.getProperty("oemFontFixturesDir", "").isEmpty());
    }

    public static class Builder {
        public Builder(ByteBuffer bytes) {
            built = new byte[bytes.remaining()];
            bytes.get(built);
        }
        public Typeface build() { return Typeface.SANS_SERIF; }
    }

    private static class Param implements HookParam {
        private final Object[] args;
        private Object result;
        private Throwable throwable;
        Param(AssetManager assets, String path, Typeface stock) {
            args = new Object[] {null, assets, path}; result = stock;
        }
        public Object thiz() { return null; }
        public Object[] args() { return args; }
        public Object result() { return result; }
        public void setResult(Object value) { result = value; }
        public Throwable throwable() { return throwable; }
        public void setThrowable(Throwable value) { throwable = value; }
        public Object invokeOriginal(Object... args) { throw new AssertionError("AFTER only"); }
    }
}
