package ru.voboost.agents.font.cyrillic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import android.content.Context;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.graphics.Typeface;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractDefinition;
import ru.voboost.agents.AgentContractExecutor;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

class FontCyrillicLifecycleTest {
    @AfterEach
    void clearStaticFixture() throws Exception {
        hooks().clear();
        set("active", Boolean.FALSE);
        set("runtimeContext", null);
        set("cleanupPending", Boolean.FALSE);
        set("expectedHookCount", 0);
        cache().clear();
    }

    @Test
    void defaultAgentFailsClosedWhenAndroidDiscoveryIsUnavailableAndStopsIdempotently() {
        FontCyrillicAgent agent = new FontCyrillicAgent();

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.start(AgentContext.create("font-cyrillic", new JSONObject()));
                    }
                });

        agent.stop();
        agent.stop();
    }

    @Test
    void assetHookCommitsWithAllSelectedHooksAndRollsBackWithThem() throws Exception {
        List<String> cleanup = new ArrayList<>();
        RecordingInstaller installer = new RecordingInstaller(cleanup, -1);
        start(installer, true, true);
        assertTrue(FontCyrillicSemiboldFix.installed());
        assertEquals(
                list("resourcesGetFont", "typedArrayGetFont", "assetsCreateFont", "oemGetter"),
                installer.installedTargets);
        for (HookMethod callback : installer.callbacks) {
            for (Method method : callback.getClass().getDeclaredMethods()) {
                assertFalse(method.getName().equals("before"));
            }
        }
        FontCyrillicSemiboldFix.stop();
        assertEquals(
                list("oemGetter", "assetsCreateFont", "typedArrayGetFont", "resourcesGetFont"),
                cleanup);
        assertFalse(FontCyrillicSemiboldFix.installed());

        for (int failAt : new int[] {2, 3}) {
            cleanup.clear();
            RecordingInstaller failing = new RecordingInstaller(cleanup, failAt);
            assertThrows(
                    IllegalStateException.class,
                    new Executable() {
                        @Override
                        public void execute() throws Throwable {
                            start(failing, true, true);
                        }
                    });
            assertFalse(FontCyrillicSemiboldFix.installed());
            assertTrue(hooks().isEmpty());
            assertEquals(
                    failAt == 2
                            ? list("typedArrayGetFont", "resourcesGetFont")
                            : list("assetsCreateFont", "typedArrayGetFont", "resourcesGetFont"),
                    cleanup);
        }
    }

    @Test
    void threeHooksCommitAndStopUnhooksInReverseOrder() throws Exception {
        List<String> cleanup = new ArrayList<>();
        RecordingInstaller installer = new RecordingInstaller(cleanup, -1);

        start(installer, true);

        assertTrue(FontCyrillicSemiboldFix.installed());
        assertEquals(
                list("resourcesGetFont", "typedArrayGetFont", "oemGetter"),
                installer.installedTargets);
        FontCyrillicSemiboldFix.stop();
        assertEquals(list("oemGetter", "typedArrayGetFont", "resourcesGetFont"), cleanup);
        assertFalse(FontCyrillicSemiboldFix.installed());
        assertTrue(hooks().isEmpty());
    }

    @Test
    void optionalOemHookMayBeAbsentWithoutWeakeningFrameworkHooks() throws Exception {
        RecordingInstaller installer = new RecordingInstaller(new ArrayList<String>(), -1);

        start(installer, false);

        assertEquals(list("resourcesGetFont", "typedArrayGetFont"), installer.installedTargets);
        assertTrue(FontCyrillicSemiboldFix.installed());
        FontCyrillicSemiboldFix.stop();
    }

    @Test
    void unsupportedOptionalExecutorCloseFailureIsRetainedForStopRetry() {
        RetryCloseExecutor executor = new RetryCloseExecutor(false, true);
        FontCyrillicAgent agent = agentWithExecutor(executor);

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        agent.selectOptionalOemGetter(
                                AgentContext.create("font-cyrillic", new JSONObject()));
                    }
                });
        assertEquals(1, executor.closeAttempts);

        agent.stop();

        assertEquals(2, executor.closeAttempts);
    }

    @Test
    void optionalProbeFailureStillClosesExecutor() {
        RetryCloseExecutor executor = new RetryCloseExecutor(true, false);
        FontCyrillicAgent agent = agentWithExecutor(executor);

        assertNull(
                agent.selectOptionalOemGetter(
                        AgentContext.create("font-cyrillic", new JSONObject())));
        assertEquals(1, executor.closeAttempts);

        agent.stop();

        assertEquals(1, executor.closeAttempts);
    }

    @Test
    void allFontHooksRunAfterTheStockLoaderAndNeverBeforeIt() throws Exception {
        RecordingInstaller installer = new RecordingInstaller(new ArrayList<String>(), -1);
        start(installer, true);

        assertEquals(3, installer.callbacks.size());
        for (HookMethod callback : installer.callbacks) {
            Set<String> overrides = new LinkedHashSet<>();
            for (Method method : callback.getClass().getDeclaredMethods()) {
                overrides.add(method.getName());
            }
            assertTrue(overrides.contains("after"));
            assertFalse(overrides.contains("before"));
        }
        FontCyrillicSemiboldFix.stop();
    }

    @Test
    void callbacksPreserveStockThrowableAndResult() throws Throwable {
        RecordingInstaller installer = new RecordingInstaller(new ArrayList<String>(), -1);
        start(installer, true);
        Throwable stockFailure = new IllegalStateException("stock-failure");
        Object stockResult = new Object();

        for (int index = 0; index < installer.callbacks.size(); index++) {
            FixtureHookParam param = callbackParam(index, stockResult, stockFailure);
            installer.callbacks.get(index).dispatchAfter(param);
            assertSame(stockResult, param.result());
            assertSame(stockFailure, param.throwable());
        }

        FontCyrillicSemiboldFix.stop();
    }

    @Test
    void recursionGuardAndStoppedLifecycleCannotReplaceStockResult() throws Throwable {
        RecordingInstaller installer = new RecordingInstaller(new ArrayList<String>(), -1);
        start(installer, true);
        Object stockResult = new Object();
        ThreadLocal<Boolean> resolving = resolving();
        resolving.set(Boolean.TRUE);
        try {
            for (int index = 0; index < installer.callbacks.size(); index++) {
                FixtureHookParam param = callbackParam(index, stockResult, null);
                installer.callbacks.get(index).dispatchAfter(param);
                assertSame(stockResult, param.result());
                assertNull(param.throwable());
            }
        } finally {
            resolving.remove();
        }

        FontCyrillicSemiboldFix.stop();
        for (int index = 0; index < installer.callbacks.size(); index++) {
            FixtureHookParam param = callbackParam(index, stockResult, null);
            installer.callbacks.get(index).dispatchAfter(param);
            assertSame(stockResult, param.result());
            assertNull(param.throwable());
        }
    }

    @Test
    void partialInstallRollsBackPreviouslyInstalledHook() throws Exception {
        List<String> cleanup = new ArrayList<>();
        RecordingInstaller installer = new RecordingInstaller(cleanup, 1);

        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        start(installer, true);
                    }
                });

        assertEquals(list("resourcesGetFont"), cleanup);
        assertTrue(hooks().isEmpty());
        assertFalse((Boolean) get("cleanupPending"));
    }

    @Test
    void failedUnhookBlocksStartUntilCleanupRetrySucceeds() throws Exception {
        RetryableHookHandle retained = new RetryableHookHandle("resourcesGetFont", null);
        hooks().add(retained);
        set("active", Boolean.TRUE);
        set("expectedHookCount", 1);

        assertStopFails();
        assertTrue((Boolean) get("cleanupPending"));
        assertEquals(1, retained.unhookAttempts);
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() throws Throwable {
                        start(new RecordingInstaller(new ArrayList<String>(), -1), true);
                    }
                });

        retained.fail = false;
        FontCyrillicSemiboldFix.stop();
        assertEquals(2, retained.unhookAttempts);
        assertTrue(hooks().isEmpty());
        assertFalse((Boolean) get("cleanupPending"));
    }

    @Test
    void stopClearsFailureBreakerEvenWhenPhysicalUnhookRemainsPending() throws Exception {
        Object resources = new Object();
        cache().putTransientFailure(resources, "font/semibold#1", 0L);
        hooks().add(new RetryableHookHandle("resourcesGetFont", null));
        set("active", Boolean.TRUE);
        set("expectedHookCount", 1);

        assertStopFails();

        assertEquals(0, cache().size());
    }

    @Test
    void lateAndOldLifecycleFailuresCannotRepopulateClearedBreaker() throws Exception {
        Object resources = new Object();
        AgentContext oldOwner = AgentContext.create("font-cyrillic", new JSONObject());
        AgentContext newOwner = AgentContext.create("font-cyrillic", new JSONObject());
        set("active", Boolean.TRUE);
        set("runtimeContext", newOwner);

        assertNull(
                FontCyrillicSemiboldFix.rememberTransientFailureIfActive(
                        oldOwner, resources, "font/semibold#1", 1_000L));
        set("active", Boolean.FALSE);
        assertNull(
                FontCyrillicSemiboldFix.rememberTransientFailureIfActive(
                        newOwner, resources, "font/semibold#1", 1_001L));
        assertEquals(0, cache().size());
    }

    @Test
    void eligibilityDoesNotDependOnResourceNameOrStockResult() {
        assertTrue(FontCyrillicSemiboldFix.shouldAttemptResolution(new Object(), 42));
        assertFalse(FontCyrillicSemiboldFix.shouldAttemptResolution(null, 42));
        assertFalse(FontCyrillicSemiboldFix.shouldAttemptResolution(new Object(), 0));
        assertFalse(FontCyrillicSemiboldFix.shouldAttemptResolution(new Object(), null));
    }

    private static void start(RecordingInstaller installer, boolean includeOem) throws Exception {
        start(installer, includeOem, false);
    }

    private static void start(
            RecordingInstaller installer, boolean includeOem, boolean includeAssets)
            throws Exception {
        FontCyrillicSemiboldFix.start(
                AgentContext.create("font-cyrillic", new JSONObject()),
                fixture("resourcesGetFont", Integer.TYPE),
                fixture("typedArrayGetFont", Integer.TYPE),
                fixture("getResourceId", Integer.TYPE, Integer.TYPE),
                fixture("getResources"),
                includeAssets
                        ? fixture("assetsCreateFont", AssetManager.class, String.class)
                        : null,
                includeOem ? fixture("oemGetter", Context.class, Integer.TYPE) : null,
                FontCyrillicTypefaceFactory.forTesting(
                        TestBuilder.class.getDeclaredConstructor(ByteBuffer.class),
                        TestBuilder.class.getDeclaredMethod("build")),
                installer);
    }

    private static void assertStopFails() {
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        FontCyrillicSemiboldFix.stop();
                    }
                });
    }

    private static FontCyrillicAgent agentWithExecutor(AgentContractExecutor executor) {
        return new FontCyrillicAgent(
                new FontCyrillicAgent.ContractExecutorFactory() {
                    @Override
                    public AgentContractExecutor create(AgentContext context) {
                        return executor;
                    }
                });
    }

    private static Method fixture(String name, Class<?>... parameters) throws Exception {
        return Fixtures.class.getDeclaredMethod(name, parameters);
    }

    private static FixtureHookParam callbackParam(
            int callbackIndex, Object stockResult, Throwable stockFailure) {
        if (callbackIndex == 0) {
            return new FixtureHookParam(null, new Object[] {null, 42}, stockResult, stockFailure);
        }
        if (callbackIndex == 1) {
            Object typedArray = new Object();
            return new FixtureHookParam(
                    typedArray, new Object[] {typedArray, 0}, stockResult, stockFailure);
        }
        return new FixtureHookParam(null, new Object[] {null, null, 42}, stockResult, stockFailure);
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

        static Typeface assetsCreateFont(AssetManager assets, String path) {
            return null;
        }

        static Typeface oemGetter(Context context, int id) {
            return null;
        }
    }

    private static final class RetryCloseExecutor extends AgentContractExecutor {
        private final boolean failSelection;
        private boolean failClose;
        private int closeAttempts;

        RetryCloseExecutor(boolean failSelection, boolean failClose) {
            this.failSelection = failSelection;
            this.failClose = failClose;
        }

        @Override
        public String packageName() {
            return "fixture";
        }

        @Override
        public String processName() {
            return "fixture";
        }

        @Override
        public boolean hasClass(String name) {
            if (failSelection) throw new IllegalStateException("selection-failure");
            return false;
        }

        @Override
        public boolean hasMethod(
                String owner, String name, String descriptor, boolean staticMember) {
            if (failSelection) throw new IllegalStateException("selection-failure");
            return false;
        }

        @Override
        public boolean hasField(
                String owner, String name, String descriptor, boolean staticMember) {
            return false;
        }

        @Override
        public boolean hasService(String name) {
            return false;
        }

        @Override
        public Object readStaticFieldMember(
                String owner,
                String name,
                String descriptor,
                String member,
                String memberDescriptor) {
            return null;
        }

        @Override
        public Object read(AgentContractDefinition.ReadDefinition definition) {
            return null;
        }

        @Override
        public ActionResult execute(AgentContractDefinition.ActionDefinition action) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ObserverHandle observe(
                List<AgentContractDefinition.ReadDefinition> reads, Runnable callback) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void close() {
            closeAttempts++;
            if (failClose) {
                failClose = false;
                throw new IllegalStateException("close-failure");
            }
        }
    }

    private static final class TestBuilder {
        TestBuilder(ByteBuffer ignored) {}

        @SuppressWarnings("unused")
        Typeface build() {
            return null;
        }
    }

    private static final class RecordingInstaller implements FontCyrillicSemiboldFix.HookInstaller {
        final List<String> cleanup;
        final int failAt;
        final List<String> installedTargets = new ArrayList<>();
        final List<HookMethod> callbacks = new ArrayList<>();
        int attempts;

        RecordingInstaller(List<String> cleanup, int failAt) {
            this.cleanup = cleanup;
            this.failAt = failAt;
        }

        @Override
        public HookHandle install(Method target, HookMethod callback) {
            int ordinal = attempts++;
            if (ordinal == failAt) return new InactiveHookHandle();
            installedTargets.add(target.getName());
            callbacks.add(callback);
            return new RetryableHookHandle(target.getName(), cleanup, false);
        }
    }

    private static final class InactiveHookHandle implements HookHandle {
        @Override
        public boolean installed() {
            return false;
        }

        @Override
        public void unhook() {}
    }

    private static final class RetryableHookHandle implements HookHandle {
        final String name;
        final List<String> cleanup;
        boolean installed = true;
        boolean fail;
        int unhookAttempts;

        RetryableHookHandle(String name, List<String> cleanup) {
            this(name, cleanup, true);
        }

        RetryableHookHandle(String name, List<String> cleanup, boolean fail) {
            this.name = name;
            this.cleanup = cleanup;
            this.fail = fail;
        }

        @Override
        public boolean installed() {
            return installed;
        }

        @Override
        public void unhook() {
            unhookAttempts++;
            if (fail) throw new IllegalStateException("still installed");
            installed = false;
            if (cleanup != null) cleanup.add(name);
        }
    }

    private static final class FixtureHookParam implements HookParam {
        private final Object receiver;
        private final Object[] arguments;
        private Object result;
        private Throwable throwable;

        FixtureHookParam(Object receiver, Object[] arguments, Object result, Throwable throwable) {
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
            throw new AssertionError("font AFTER callback must not invoke the original method");
        }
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

    private static List<String> list(String... values) {
        List<String> result = new ArrayList<>();
        for (String value : values) result.add(value);
        return result;
    }
}
