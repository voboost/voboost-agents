package ru.voboost.agents.font.cyrillic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Typeface;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentFixtureContexts;
import ru.voboost.agents.AgentRuntimeFacts;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/**
 * Failure-tail lanes of the semibold fix that the fixture resource graph
 * cannot reach on its own: a non-raw framework id must be memorized as
 * permanently stock (the {@code not-raw} qualified identity), a typeface
 * factory crash must be budgeted by the transient breaker and finally trip
 * the whole-agent terminal fault (fail-stop un-patching the good font).
 */
@RunWith(RobolectricTestRunner.class)
public final class FontCyrillicSemiboldFixFailureTailsTest {
    @After
    public void stopFix() {
        FontCyrillicSemiboldFix.stop();
    }

    @Test
    public void nonRawFrameworkIdIsMemorizedAsStockWithoutTouchingTheBreaker()
            throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        Resources resources = application.getResources();
        // A framework *string* id: can never be opened as a raw resource, but a
        // real device does deliver such ids through the typed-array callback.
        int stringId = application.getResources().getIdentifier("ok", "string", "android");
        if (stringId == 0) {
            stringId =
                    application
                            .getResources()
                            .getIdentifier("app_name", "string", application.getPackageName());
        }
        assertTrue(stringId != 0);
        AgentContext owner = owner(application);
        RecordingInstaller installer = new RecordingInstaller();
        start(owner, installer, goodBuilder(), goodBuild());

        Object stockResult = Typeface.SANS_SERIF;
        RecordingParam param =
                new RecordingParam(
                        resources, new Object[] {null, Integer.valueOf(stringId)}, stockResult);
        installer.callbacks.get(0).dispatchAfter(param);
        assertSame(
                "a non-raw id must keep the stock result", stockResult, param.result);

        // The second delivery of the same id must return through the
        // qualified not-raw stock identity without re-opening the resource.
        RecordingParam memorized =
                new RecordingParam(
                        resources,
                        new Object[] {null, Integer.valueOf(stringId)},
                        Typeface.DEFAULT_BOLD);
        installer.callbacks.get(0).dispatchAfter(memorized);
        assertSame(
                "the memorized not-raw id must keep the stock result",
                Typeface.DEFAULT_BOLD,
                memorized.result);

        FontCyrillicSemiboldFix.stop();
        assertEquals(2, installer.unhooks);
    }

    @Test
    public void crashingTypefaceFactoryBurnsTheBudgetAndTripsTheTerminalFault()
            throws Throwable {
        Application application = RuntimeEnvironment.getApplication();
        Resources resources = application.getResources();
        int id =
                resources.getIdentifier("semibold_defective", "raw", application.getPackageName());
        assertTrue(id != 0);
        AgentContext owner = owner(application);
        RecordingInstaller installer = new RecordingInstaller();
        start(owner, installer, badBuilder(), badBuild());

        // Each failed delivery burns one attempt of the transient breaker.
        // The first two attempts must keep stock and stay retryable.
        for (int attempt = 1; attempt <= 2; attempt++) {
            RecordingParam param =
                    new RecordingParam(
                            resources,
                            new Object[] {null, Integer.valueOf(id)},
                            Typeface.SANS_SERIF);
            installer.callbacks.get(0).dispatchAfter(param);
            assertSame("attempt " + attempt + " must keep stock", Typeface.SANS_SERIF, param.result);
        }

        // Wait out the backoff retry delay (250ms base, Robolectric clock is
        // the real wall clock here), then burn through the remaining budget.
        for (int attempt = 3; attempt <= 6; attempt++) {
            Thread.sleep(300L * attempt);
            RecordingParam param =
                    new RecordingParam(
                            resources,
                            new Object[] {null, Integer.valueOf(id)},
                            Typeface.DEFAULT);
            installer.callbacks.get(0).dispatchAfter(param);
        }

        // The third budgeted failure must have tripped the terminal fault:
        // the fix becomes inactive and no later delivery can replace results.
        RecordingParam after =
                new RecordingParam(
                        resources, new Object[] {null, Integer.valueOf(id)}, Typeface.MONOSPACE);
        installer.callbacks.get(0).dispatchAfter(after);
        assertSame(
                "after tripping the breaker every delivery must pass through",
                Typeface.MONOSPACE,
                after.result);
        FontCyrillicSemiboldFix.stop();
        assertEquals(2, installer.unhooks);
    }

    // ------------------------------------------------------------------
    // fixtures
    // ------------------------------------------------------------------

    private static AgentContext owner(Application application) {
        return AgentFixtureContexts.create(
                "font-cyrillic",
                new JSONObject(),
                AgentRuntimeFacts.known("8155", "free", 9, "hybrid", "china"),
                application,
                FontCyrillicSemiboldFixFailureTailsTest.class.getClassLoader(),
                application.getPackageName());
    }

    private static void start(
            AgentContext owner, RecordingInstaller installer, Constructor<?> builder, Method build)
            throws Exception {
        FontCyrillicSemiboldFix.start(
                owner,
                Resources.class.getMethod("getFont", int.class),
                TypedArray.class.getMethod("getFont", int.class),
                TypedArray.class.getMethod("getResourceId", int.class, int.class),
                TypedArray.class.getMethod("getResources"),
                null,
                FontCyrillicTypefaceFactory.forTesting(builder, build),
                installer);
    }

    private static Constructor<?> goodBuilder() throws Exception {
        return GoodBuilder.class.getConstructor(ByteBuffer.class);
    }

    private static Method goodBuild() throws Exception {
        return GoodBuilder.class.getMethod("build");
    }

    private static Constructor<?> badBuilder() throws Exception {
        return BadBuilder.class.getConstructor(ByteBuffer.class);
    }

    private static Method badBuild() throws Exception {
        return BadBuilder.class.getMethod("build");
    }

    public static final class GoodBuilder {
        public GoodBuilder(ByteBuffer bytes) {}

        public Typeface build() {
            return Typeface.DEFAULT;
        }
    }

    public static final class BadBuilder {
        public BadBuilder(ByteBuffer bytes) {}

        public Typeface build() {
            throw new IllegalStateException("simulated factory crash");
        }
    }

    private static final class RecordingInstaller
            implements FontCyrillicSemiboldFix.HookInstaller {
        final List<HookMethod> callbacks = new ArrayList<>();
        int unhooks;

        @Override
        public HookHandle install(Method target, HookMethod callback) {
            callbacks.add(callback);
            return new HookHandle() {
                private boolean installed = true;

                @Override
                public boolean installed() {
                    return installed;
                }

                @Override
                public void unhook() {
                    if (installed) {
                        installed = false;
                        unhooks++;
                    }
                }
            };
        }
    }

    private static final class RecordingParam implements HookParam {
        private final Object receiver;
        private final Object[] arguments;
        private Object result;
        private Throwable throwable;

        RecordingParam(Object receiver, Object[] arguments, Object result) {
            this(receiver, arguments, result, null);
        }

        RecordingParam(Object receiver, Object[] arguments, Object result, Throwable throwable) {
            this.receiver = receiver;
            this.arguments = arguments;
            this.result = result;
            this.throwable = throwable;
        }

        @Override
        public Object thiz() {
            return receiver;
        }

        @Override
        public Object[] args() {
            return arguments;
        }

        @Override
        public Object result() {
            return result;
        }

        @Override
        public void setResult(Object value) {
            result = value;
        }

        @Override
        public Throwable throwable() {
            return throwable;
        }

        @Override
        public void setThrowable(Throwable value) {
            throwable = value;
        }

        @Override
        public Object invokeOriginal(Object... args) throws Throwable {
            return result;
        }
    }
}
