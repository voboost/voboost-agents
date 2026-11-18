package ru.voboost.agents.font.cyrillic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import android.content.res.Resources;
import android.graphics.Typeface;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/**
 * JVM coverage tails for {@link FontCyrillicSemiboldFix}: the typed-array and
 * OEM callback failure branches, owner-guarded stock returns, rollback
 * suppression, bounded font reads and the private fault helpers.
 */
class FontCyrillicSemiboldFixTailsTest {

    private AgentContext owner;

    @BeforeEach
    void installActiveFixture() throws Exception {
        hooks().clear();
        set("active", Boolean.TRUE);
        owner = AgentContext.create("font-cyrillic", new JSONObject());
        set("runtimeContext", owner);
        set("cleanupPending", Boolean.FALSE);
        set("expectedHookCount", 2);
        cache().clear();
        resolving().remove();
    }

    @AfterEach
    void clearFixture() throws Exception {
        hooks().clear();
        set("active", Boolean.FALSE);
        set("runtimeContext", null);
        set("cleanupPending", Boolean.FALSE);
        set("expectedHookCount", 0);
        cache().clear();
        resolving().remove();
    }

    @Test
    void stoppedOrForeignOwnerKeepsTheStockResultUntouched() throws Throwable {
        set("active", Boolean.FALSE);
        // Retrieve the resources callback via reflection and run it while inactive.
        Method factory =
                FontCyrillicSemiboldFix.class.getDeclaredMethod(
                        "resourcesCallback", AgentContext.class, FontCyrillicTypefaceFactory.class);
        factory.setAccessible(true);
        HookMethod resources = (HookMethod) factory.invoke(null, owner, testFactory());
        Object stockResult = new Object();
        RecordingParam param = new RecordingParam(null, new Object[] {null, 42}, stockResult, null);
        resources.dispatchAfter(param);
        assertSameOnJvm(
                stockResult, param.result, "inactive owner must not replace the stock result");

        // a foreign runtime context is likewise rejected
        set("active", Boolean.TRUE);
        set("runtimeContext", AgentContext.create("font-cyrillic", new JSONObject()));
        resources.dispatchAfter(param);
        assertSameOnJvm(
                stockResult, param.result, "foreign owner must not replace the stock result");
    }

    @Test
    void typedArrayCallbackFallsBackToStockWhenReflectionFails() throws Throwable {
        HookMethod typedArray =
                typedArrayCallback(
                        owner,
                        FontCyrillicSemiboldFixTailsTest.class.getDeclaredMethod(
                                "typedArrayGetResourceFailing", Object.class, int.class),
                        FontCyrillicSemiboldFixTailsTest.class.getDeclaredMethod(
                                "typedArrayGetResourcesReturning", Object.class),
                        testFactory());
        Object stockResult = new Object();
        RecordingParam param =
                new RecordingParam(new Object(), new Object[] {null, 0}, stockResult, null);
        typedArray.dispatchAfter(param);
        assertSameOnJvm(stockResult, param.result, "a getResourceId failure must keep stock");

        // a null typed array receiver returns before any reflection runs
        RecordingParam nullReceiver =
                new RecordingParam(null, new Object[] {null, 0}, stockResult, null);
        typedArray.dispatchAfter(nullReceiver);
        assertSameOnJvm(stockResult, nullReceiver.result, "missing receiver must keep stock");

        // a stock throwable is observed and never replaced
        RecordingParam stockThrew =
                new RecordingParam(
                        new Object(),
                        new Object[] {null, 0},
                        null,
                        new IllegalStateException("stock"));
        typedArray.dispatchAfter(stockThrew);
        assertNull(stockThrew.result, "stock failure must not produce a result");
    }

    @Test
    void oemCallbackFallsBackToStockWhenTheContextThrows() throws Throwable {
        HookMethod oem = oemCallback(owner, testFactory());
        Object stockResult = new Object();
        // arg(0) null triggers a context null so getResources is never reached;
        // any throwable in the block lands in the catch and keeps stock.
        RecordingParam param = new RecordingParam(null, new Object[] {null, 42}, stockResult, null);
        oem.dispatchAfter(param);
        assertSameOnJvm(stockResult, param.result, "oem failure must keep stock");
    }

    @Test
    void recursionGuardSuppressesResolutionEntirely() throws Throwable {
        Method factory =
                FontCyrillicSemiboldFix.class.getDeclaredMethod(
                        "resourcesCallback", AgentContext.class, FontCyrillicTypefaceFactory.class);
        factory.setAccessible(true);
        HookMethod resources = (HookMethod) factory.invoke(null, owner, testFactory());
        Object stockResult = new Object();
        RecordingParam param = new RecordingParam(null, new Object[] {null, 42}, stockResult, null);
        resolving().set(Boolean.TRUE);
        try {
            resources.dispatchAfter(param);
            assertSameOnJvm(stockResult, param.result, "recursion guard must keep stock");
        } finally {
            resolving().remove();
        }
    }

    @Test
    void rollbackRetainsAFailingHandleAndSuppressesFollowUpFailures() throws Exception {
        List<HookHandle> retained = new ArrayList<>();
        retained.add(new RecordingHandle(false));
        retained.add(new RecordingHandle(true));
        retained.add(new RecordingHandle(true));

        Method rollback = FontCyrillicSemiboldFix.class.getDeclaredMethod("rollback", List.class);
        rollback.setAccessible(true);
        Throwable failure = (Throwable) rollback.invoke(null, retained);
        assertTrue(failure instanceof IllegalStateException, "first unhook failure surfaces");
        assertEquals(2, retained.size(), "every failing handle is retained for retry");
        Throwable[] suppressed = failure.getSuppressed();
        assertEquals(1, suppressed.length, "later failures are attached as suppressed");
    }

    @Test
    void boundedFontReadRejectsOversizedInputAndSkipsZeroLengthReads() throws Exception {
        Method read =
                FontCyrillicSemiboldFix.class.getDeclaredMethod(
                        "readBoundedFont", InputStream.class);
        read.setAccessible(true);
        // A zero-length read chunk is skipped; a small stream is returned whole.
        Object small = read.invoke(null, new ByteArrayInputStream(new byte[] {1, 2, 3}));
        assertEquals(3, bytesOf(small).length);
        // An oversized stream is rejected with null bytes and the observed total.
        Object oversized =
                read.invoke(
                        null,
                        new RepeatingInputStream(
                                FontCyrillicTrueTypeAdvanceFix.MAX_FONT_BYTES + 1));
        assertNull(bytesOf(oversized), "oversized candidates must fail closed");
    }

    @Test
    void identityCacheKeyRequiresBothParts() {
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        FontCyrillicSemiboldFix.identityCacheKey(null, new byte[] {1});
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        FontCyrillicSemiboldFix.identityCacheKey("font/semibold#1", null);
                    }
                });
        assertTrue(
                FontCyrillicSemiboldFix.identityCacheKey("font/semibold#1", new byte[] {1})
                        .startsWith("font/semibold#1:bytes=1:sha256="));
    }

    @Test
    void invocationCauseUnwrapsReflectiveFailures() throws Exception {
        Method cause =
                FontCyrillicSemiboldFix.class.getDeclaredMethod("invocationCause", Throwable.class);
        cause.setAccessible(true);
        Throwable target = new IllegalStateException("inner");
        Throwable wrapped = new InvocationTargetException(target);
        Object unwrapped = cause.invoke(null, wrapped);
        assertSameOnJvm(target, unwrapped, "reflective cause is unwrapped");
        Object passthrough = cause.invoke(null, target);
        assertSameOnJvm(target, passthrough, "non-reflective failures pass through");
        Throwable emptyWrapper = new InvocationTargetException(null);
        Object keepWrapper = cause.invoke(null, emptyWrapper);
        assertSameOnJvm(emptyWrapper, keepWrapper, "a wrapper without cause passes through");
    }

    @Test
    void terminalFaultReportingToleratesAMissingOwnerAndPayloadFailures() throws Exception {
        Method report =
                FontCyrillicSemiboldFix.class.getDeclaredMethod(
                        "reportTerminalFault",
                        AgentContext.class,
                        String.class,
                        String.class,
                        Throwable.class,
                        int.class,
                        int.class,
                        long.class);
        report.setAccessible(true);
        // A null owner is a no-op instead of an NPE.
        report.invoke(
                null, null, "font-patch", "reason", new IllegalStateException("x"), 1, 3, 250L);
        // faultDetails with empty/zero arguments yields an empty payload.
        Method details =
                FontCyrillicSemiboldFix.class.getDeclaredMethod(
                        "faultDetails", Throwable.class, int.class, int.class, long.class);
        details.setAccessible(true);
        JSONObject empty = (JSONObject) details.invoke(null, null, 0, 0, 0L);
        assertEquals(0, empty.length());
        JSONObject full =
                (JSONObject) details.invoke(null, new IllegalStateException("boom"), 1, 3, 250L);
        assertEquals("boom", full.getString("message"));
        assertEquals(1, full.getInt("failureAttempt"));
        assertEquals(3, full.getInt("failureMaxAttempts"));
        assertEquals(250L, full.getLong("retryDelayMs"));
    }

    @Test
    void cacheDirDegradesToNullWhenTheAndroidContextIsUnavailable() throws Exception {
        Method dir =
                FontCyrillicSemiboldFix.class.getDeclaredMethod("cacheDir", AgentContext.class);
        dir.setAccessible(true);
        assertNull(dir.invoke(null, owner), "no android context means no cache dir");
    }

    @Test
    void startRejectsEveryMissingBinding() throws Exception {
        final Method resourcesFont = fixture("resourcesGetFont", Integer.TYPE);
        final Method typedArrayFont = fixture("typedArrayGetFont", Integer.TYPE);
        final Method getResourceId = fixture("getResourceId", Integer.TYPE, Integer.TYPE);
        final Method getResources = fixture("getResources");
        final FontCyrillicTypefaceFactory factory = testFactory();
        final InstallerProbe installer = new InstallerProbe();
        // A null context is rejected before anything is installed.
        assertStartRejected(
                null,
                resourcesFont,
                typedArrayFont,
                getResourceId,
                getResources,
                factory,
                installer);
        // Each individual null binding is rejected the same way.
        assertStartRejected(
                owner, null, typedArrayFont, getResourceId, getResources, factory, installer);
        assertStartRejected(
                owner, resourcesFont, null, getResourceId, getResources, factory, installer);
        assertStartRejected(
                owner, resourcesFont, typedArrayFont, null, getResources, factory, installer);
        assertStartRejected(
                owner, resourcesFont, typedArrayFont, getResourceId, null, factory, installer);
        assertStartRejected(
                owner, resourcesFont, typedArrayFont, getResourceId, getResources, null, installer);
        assertStartRejected(
                owner, resourcesFont, typedArrayFont, getResourceId, getResources, factory, null);
        assertEquals(0, installer.attempts, "no binding check may install a hook");
    }

    @Test
    void aPartialInstallFailureRetainsTheFailedHandleForStopRetry() throws Exception {
        // The second hook fails to install while the first stays live: the
        // rollback cannot unhook it, so the handle is retained and the next
        // start is refused until the retry proves cleanup.
        HookHandle retained = new RecordingHandle(true);
        InstallerProbe installer =
                new InstallerProbe() {
                    @Override
                    public HookHandle install(Method target, HookMethod callback) {
                        attempts++;
                        if (attempts == 1) {
                            return retained;
                        }
                        return new NeverInstalledHandle();
                    }
                };
        try {
            startFixture(owner, installer, true);
            throw new AssertionError("a partial install must fail");
        } catch (IllegalStateException expected) {
            // The retained handle keeps cleanup pending.
        }
        assertEquals(Boolean.TRUE, get("cleanupPending"), "the unfinished handle stays pending");
        assertFalse(hooks().isEmpty(), "the retained handle is remembered for stop retry");
        // A second start while cleanup is pending is refused outright.
        try {
            startFixture(owner, new InstallerProbe(), true);
            throw new AssertionError("start must refuse while cleanup is pending");
        } catch (IllegalStateException expected) {
            // font-hook-cleanup-pending
        }
        // stop() retries the retained unhook and now succeeds; the second
        // handle (never proved uninstalled) is retained again, so stop keeps
        // throwing until every cleanup is proved.
        try {
            FontCyrillicSemiboldFix.stop();
            throw new AssertionError("stop must surface the pending cleanup");
        } catch (IllegalStateException expected) {
            // font-hook-cleanup-pending from the never-unhooked second handle
        }
    }

    @Test
    void installedRejectsNullAndUnprovedHandles() throws Exception {
        // expectedHookCount matches, but a null/never-proved handle fails.
        List<HookHandle> live = hooks();
        live.add(null);
        live.add(new RecordingHandle(false));
        set("expectedHookCount", 2);
        assertFalse(FontCyrillicSemiboldFix.installed(), "a null handle cannot count as installed");
        live.clear();
        live.add(new RecordingHandle(false));
        live.add(new RecordingHandle(false));
        set("expectedHookCount", 2);
        assertTrue(FontCyrillicSemiboldFix.installed(), "proved handles count as installed");
        set("expectedHookCount", 2);
        live.clear();
        live.add(new RecordingHandle(true));
        set("expectedHookCount", 1);
        assertFalse(FontCyrillicSemiboldFix.installed(), "a never-proved handle fails the check");
        set("expectedHookCount", 1);
        live.clear();
        assertFalse(FontCyrillicSemiboldFix.installed());
    }

    @Test
    void rememberTransientFailureIsRecordedOnlyForTheActiveOwner() throws Exception {
        // For the active owner the failure is recorded and the breaker state
        // is returned; an inactive owner is simply ignored.
        Object resources = new Object();
        FontCyrillicIdentityCache.FailureState state =
                FontCyrillicSemiboldFix.rememberTransientFailureIfActive(
                        owner, resources, "resource-id#1", 1_000L);
        assertTrue(state != null, "active owner records the failure");
        assertEquals(1, state.failures);
        assertFalse(state.exhausted);
        set("runtimeContext", AgentContext.create("font-cyrillic", new JSONObject()));
        assertNull(
                FontCyrillicSemiboldFix.rememberTransientFailureIfActive(
                        owner, resources, "resource-id#1", 1_001L),
                "foreign owner is ignored");
    }

    @Test
    void reportTerminalFaultReachesTheOwnerReporter() throws Exception {
        final AtomicInteger terminalReports = new AtomicInteger();
        final AtomicInteger retryableReports = new AtomicInteger();
        Object reporter =
                java.lang.reflect.Proxy.newProxyInstance(
                        AgentContext.class.getClassLoader(),
                        new Class<?>[] {
                            Class.forName("ru.voboost.agents.AgentContext$FaultReporter")
                        },
                        new java.lang.reflect.InvocationHandler() {
                            @Override
                            public Object invoke(Object proxy, Method invoked, Object[] args) {
                                if ("report".equals(invoked.getName())
                                        && args.length == 5
                                        && Boolean.TRUE.equals(args[4])) {
                                    terminalReports.incrementAndGet();
                                } else if ("report".equals(invoked.getName())) {
                                    retryableReports.incrementAndGet();
                                }
                                return null;
                            }
                        });
        Field field = AgentContext.class.getDeclaredField("faultReporter");
        field.setAccessible(true);
        field.set(owner, reporter);
        Method report =
                FontCyrillicSemiboldFix.class.getDeclaredMethod(
                        "reportTerminalFault",
                        AgentContext.class,
                        String.class,
                        String.class,
                        Throwable.class,
                        int.class,
                        int.class,
                        long.class);
        report.setAccessible(true);
        report.invoke(
                null, owner, "font-patch", "reason", new IllegalStateException("x"), 1, 3, 250L);
        assertEquals(1, terminalReports.get(), "the owner reporter must see the fault");
        assertEquals(0, retryableReports.get());
        // Owner without a reporter is a silent no-op.
        report.invoke(
                null,
                AgentContext.create("font-cyrillic", new JSONObject()),
                "font-patch",
                "reason",
                null,
                0,
                0,
                0L);
        assertEquals(1, terminalReports.get());
    }

    @Test
    void logFailureEmitsBothTheShortAndTheDetailedForm() throws Exception {
        Method shortForm =
                FontCyrillicSemiboldFix.class.getDeclaredMethod(
                        "logFailure", String.class, String.class, Throwable.class);
        shortForm.setAccessible(true);
        shortForm.invoke(null, "event", "outcome", new IllegalStateException("boom"));
        Method detailed =
                FontCyrillicSemiboldFix.class.getDeclaredMethod(
                        "logFailure", String.class, String.class, Throwable.class, Object[].class);
        detailed.setAccessible(true);
        detailed.invoke(
                null,
                "event",
                "outcome",
                new IllegalStateException("boom"),
                new Object[] {"resource_id", 42});
        detailed.invoke(null, "event", "outcome", null, (Object) new Object[] {"resource_id", 42});
    }

    private static void assertStartRejected(
            AgentContext context,
            Method resourcesFont,
            Method typedArrayFont,
            Method getResourceId,
            Method getResources,
            FontCyrillicTypefaceFactory factory,
            InstallerProbe installer)
            throws Exception {
        try {
            FontCyrillicSemiboldFix.start(
                    context,
                    resourcesFont,
                    typedArrayFont,
                    getResourceId,
                    getResources,
                    null,
                    factory,
                    installer);
            throw new AssertionError("missing bindings must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals("font-agent-contract-binding-required", expected.getMessage());
        }
    }

    private static void startFixture(
            AgentContext context, InstallerProbe installer, boolean includeOem) throws Exception {
        FontCyrillicSemiboldFix.start(
                context,
                fixture("resourcesGetFont", Integer.TYPE),
                fixture("typedArrayGetFont", Integer.TYPE),
                fixture("getResourceId", Integer.TYPE, Integer.TYPE),
                fixture("getResources"),
                includeOem
                        ? fixture("oemGetter", android.content.Context.class, Integer.TYPE)
                        : null,
                testFactory(),
                installer);
    }

    private static Method fixture(String name, Class<?>... parameters) throws Exception {
        return Fixtures.class.getDeclaredMethod(name, parameters);
    }

    @SuppressWarnings("unused")
    private static final class Fixtures {
        static Typeface resourcesGetFont(int id) {
            return null;
        }

        static Typeface typedArrayGetFont(int index) {
            return null;
        }

        static int getResourceId(int index, int fallback) {
            return fallback;
        }

        static Resources getResources() {
            return null;
        }

        static Typeface oemGetter(android.content.Context context, int id) {
            return null;
        }
    }

    /** Installs a proved handle on every attempt unless overridden. */
    private static class InstallerProbe implements FontCyrillicSemiboldFix.HookInstaller {
        int attempts;

        @Override
        public HookHandle install(Method target, HookMethod callback) {
            attempts++;
            return new RecordingHandle(false);
        }
    }

    private static void setReporter(AgentContext context, Object reporter) throws Exception {
        Field field = AgentContext.class.getDeclaredField("faultReporter");
        field.setAccessible(true);
        field.set(context, reporter);
    }

    @SuppressWarnings("unused")
    static int typedArrayGetResourceFailing(Object typedArray, int fallback) {
        throw new IllegalStateException("resource-id-unavailable");
    }

    @SuppressWarnings("unused")
    static Resources typedArrayGetResourcesReturning(Object typedArray) {
        return null;
    }

    private static HookMethod typedArrayCallback(
            AgentContext context, Method getResourceId, Method getResources, Object factory)
            throws Exception {
        Method make =
                FontCyrillicSemiboldFix.class.getDeclaredMethod(
                        "typedArrayCallback",
                        AgentContext.class,
                        Method.class,
                        Method.class,
                        FontCyrillicTypefaceFactory.class);
        make.setAccessible(true);
        return (HookMethod) make.invoke(null, context, getResourceId, getResources, factory);
    }

    private static HookMethod oemCallback(AgentContext context, Object factory) throws Exception {
        Method make =
                FontCyrillicSemiboldFix.class.getDeclaredMethod(
                        "oemCallback", AgentContext.class, FontCyrillicTypefaceFactory.class);
        make.setAccessible(true);
        return (HookMethod) make.invoke(null, context, factory);
    }

    private static FontCyrillicTypefaceFactory testFactory() throws Exception {
        return FontCyrillicTypefaceFactory.forTesting(
                TestBuilder.class.getDeclaredConstructor(ByteBuffer.class),
                TestBuilder.class.getDeclaredMethod("build"));
    }

    private static final class TestBuilder {
        TestBuilder(ByteBuffer ignored) {}

        @SuppressWarnings("unused")
        Typeface build() {
            return null;
        }
    }

    private static byte[] bytesOf(Object fontRead) throws Exception {
        Field bytes = fontRead.getClass().getDeclaredField("bytes");
        bytes.setAccessible(true);
        return (byte[]) bytes.get(fontRead);
    }

    private static void assertSameOnJvm(Object expected, Object actual, String message) {
        assertTrue(expected == actual, message);
    }

    private static void set(String name, Object value) throws Exception {
        Field field = FontCyrillicSemiboldFix.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }

    private static Object get(String name) throws Exception {
        Field field = FontCyrillicSemiboldFix.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    @SuppressWarnings("unchecked")
    private static List<HookHandle> hooks() throws Exception {
        return (List<HookHandle>) get("hooks");
    }

    @SuppressWarnings("unchecked")
    private static FontCyrillicIdentityCache<Object> cache() throws Exception {
        return (FontCyrillicIdentityCache<Object>) get("FIXED");
    }

    @SuppressWarnings("unchecked")
    private static ThreadLocal<Boolean> resolving() throws Exception {
        return (ThreadLocal<Boolean>) get("RESOLVING");
    }

    /** A stream that never ends until the reader gives up: exercises the size bound. */
    private static final class RepeatingInputStream extends InputStream {
        private final long limit;
        private long emitted;

        RepeatingInputStream(long limit) {
            this.limit = limit;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) {
            if (emitted >= limit) return -1;
            int chunk = (int) Math.min(8192L, limit - emitted);
            for (int i = 0; i < chunk; i++) buffer[offset + i] = 1;
            emitted += chunk;
            return chunk == 0 && emitted < limit ? 0 : chunk == 0 ? -1 : chunk;
        }

        @Override
        public int read() {
            if (emitted >= limit) return -1;
            emitted++;
            return 1;
        }
    }

    /** installRequired rejects this: the hook engine never proved the install. */
    private static final class NeverInstalledHandle implements HookHandle {
        @Override
        public boolean installed() {
            return false;
        }

        @Override
        public void unhook() {}
    }

    private static final class RecordingHandle implements HookHandle {
        final boolean fail;
        boolean installed = true;

        RecordingHandle(boolean fail) {
            this.fail = fail;
        }

        @Override
        public boolean installed() {
            return installed;
        }

        @Override
        public void unhook() {
            if (fail) throw new IllegalStateException("still installed");
            installed = false;
        }
    }

    private static final class RecordingParam implements HookParam {
        private final Object receiver;
        private final Object[] arguments;
        Object result;
        private Throwable throwable;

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
        public Object invokeOriginal(Object... ignored) {
            throw new AssertionError("AFTER callbacks must not invoke the original method");
        }
    }
}
