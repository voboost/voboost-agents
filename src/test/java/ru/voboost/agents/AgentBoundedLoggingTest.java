package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Actual Java producers at the JNI boundary; no subprocess or duplicated producer source. */
class AgentBoundedLoggingTest {
    private final List<String> records = Collections.synchronizedList(new ArrayList<String>());

    private void record() {
        AgentLog.setSinkForTest(
                new AgentLog.Sink() {
                    public void write(long timestamp, int level, String source, String message) {
                        records.add(level + ":" + source + ":" + message);
                    }
                });
    }

    @AfterEach
    void reset() {
        AgentLog.setSinkForTest(null);
        AgentStatusTransport.setEmitterForTest(null);
        AgentContextRegistry.clear();
    }

    public static Object original(Object value) {
        return value;
    }

    public static Object failingOriginal(Object value) {
        throw new IllegalStateException("original failure");
    }

    private static final ThreadDeath FATAL = new ThreadDeath();

    public static Object fatalOriginal(Object value) {
        throw FATAL;
    }

    private Object invokeOem(Method target, Object[] arguments) throws Throwable {
        Method invoke =
                Class.forName("ru.voboost.agents.launcher.apps.LauncherAppsRuntime")
                        .getDeclaredMethod("invoke", Method.class, Object.class, Object[].class);
        invoke.setAccessible(true);
        try {
            return invoke.invoke(null, new Object[] {target, null, arguments});
        } catch (java.lang.reflect.InvocationTargetException failure) {
            throw failure.getCause();
        }
    }

    @Test
    void oemSuccessIsBounded() throws Throwable {
        record();
        Method target = getClass().getMethod("original", Object.class);
        for (int value = 0; value < 1000; value++)
            assertEquals(value, invokeOem(target, new Object[] {value}));
        assertEquals(0, records.size());
    }

    @Test
    void oemFailuresAndFatalPropagationRemain() throws Throwable {
        record();
        Method target = getClass().getMethod("failingOriginal", Object.class);
        for (int value = 0; value < 3; value++) {
            try {
                invokeOem(target, new Object[] {value});
                fail("target must fail");
            } catch (IllegalStateException failure) {
                assertTrue(failure.getCause() instanceof IllegalStateException);
            }
            try {
                invokeOem(target, new Object[0]);
                fail("reflection must fail");
            } catch (IllegalStateException failure) {
                assertTrue(failure.getCause() instanceof IllegalArgumentException);
            }
        }
        assertEquals(6, records.size());
        for (String record : records) {
            assertTrue(record.startsWith(AgentLog.ERROR + ":"));
            JSONObject event =
                    new JSONObject(
                            record.substring(
                                    record.indexOf(AgentDiagnostics.PREFIX)
                                            + AgentDiagnostics.PREFIX.length()));
            JSONObject fields = event.getJSONObject("fields");
            assertEquals("oem.invoke", event.getString("event"));
            for (String field : new String[] {"target", "error_type", "error_message", "stack"})
                assertFalse(fields.getString(field).isEmpty(), field);
        }
        try {
            invokeOem(getClass().getMethod("fatalOriginal", Object.class), new Object[] {0});
            fail("fatal must escape");
        } catch (ThreadDeath fatal) {
            assertSame(FATAL, fatal);
        }
        assertEquals(6, records.size(), "fatal propagation cannot fabricate a nonfatal error");
    }

    @Test
    void fenceLifecycleAndFailuresRemain() throws Exception {
        record();
        AgentCallbackFence fence = new AgentCallbackFence();
        assertNull(fence.enter());
        int rejected = records.size();
        for (int poll = 0; poll < 1000; poll++) assertNull(fence.enter());
        assertEquals(rejected, records.size(), "same rejected admission is reported once");
        fence.open();
        AgentCallbackFence.Ticket ticket = fence.enter();
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() {
                        fence.open();
                    }
                });
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() {
                        fence.drain();
                    }
                });
        ticket.close();
        fence.closeAndDrain();
        final AgentCallbackFence waiting = new AgentCallbackFence();
        java.lang.reflect.Field inFlight = AgentCallbackFence.class.getDeclaredField("inFlight");
        inFlight.setAccessible(true);
        inFlight.setInt(waiting, 1);
        Thread.currentThread().interrupt();
        try {
            assertThrows(
                    IllegalStateException.class,
                    new org.junit.jupiter.api.function.Executable() {
                        public void execute() {
                            waiting.drain();
                        }
                    });
        } finally {
            Thread.interrupted();
        }
        assertThrows(
                IllegalStateException.class,
                new org.junit.jupiter.api.function.Executable() {
                    public void execute() {
                        waiting.drain();
                    }
                });
        inFlight.setInt(waiting, 0);
        String joined = records.toString();
        for (String detail :
                new String[] {
                    "not-accepting", "busy", "reentrant", "interrupted", "timeout", "done"
                }) assertTrue(joined.contains(detail), detail);
    }

    @Test
    void normalCallbacksAreBounded() throws Throwable {
        record();
        AgentCallbackFence fence = new AgentCallbackFence();
        fence.open();
        Method method = getClass().getMethod("original", Object.class);
        HookCallback callback = new HookCallback(new HookMethod() {}, method);
        callback.setBackup(method);
        records.clear();
        for (int index = 0; index < 1000; index++) {
            AgentCallbackFence.Ticket ticket = fence.enter();
            try {
                assertEquals(index, callback.invoke(new Object[] {null, index}));
                AgentContextRegistry.agents();
                AgentContextRegistry.contexts();
                AgentContextRegistry.agent("missing");
                AgentContextRegistry.context("missing");
            } finally {
                ticket.close();
            }
        }
        assertEquals(0, records.size(), "successful callback/getter loop must be silent");
        fence.closeAndDrain();
    }

    @Test
    void everyRealOriginalFailureBeyondSixteenIsAnError() throws Exception {
        record();
        Method method = getClass().getMethod("failingOriginal", Object.class);
        HookCallback callback = new HookCallback(new HookMethod() {}, method);
        callback.setBackup(method);
        for (int index = 0; index < 25; index++) {
            final int value = index;
            assertThrows(
                    IllegalStateException.class,
                    new org.junit.jupiter.api.function.Executable() {
                        public void execute() throws Throwable {
                            callback.invoke(new Object[] {null, value});
                        }
                    });
        }
        assertEquals(25, records.size());
        for (String record : records) {
            assertTrue(record.startsWith(AgentLog.ERROR + ":"));
            assertTrue(record.contains("original"));
        }
    }

    @Test
    void statusFreshnessPublishesEverySampleDespiteUnchangedReadiness() throws Exception {
        final List<String> documents = new ArrayList<>();
        AgentStatusTransport.setEmitterForTest(
                new AgentStatusTransport.Emitter() {
                    public void emit(long timestamp, String process, String document) {
                        documents.add(document);
                    }
                });
        for (int index = 1; index <= 50; index++) {
            JSONObject observation =
                    new JSONObject().put("sequence", index).put("observedAtBootMs", index * 1000L);
            AgentStatusTransport.publish(
                    new AgentStatusDocument(
                            "process",
                            "generation",
                            "catalog",
                            1,
                            Collections.singletonList(
                                    new AgentStatusDocument.Entry(
                                            "pw", 1, "active", "ready", observation))));
        }
        assertEquals(50, documents.size());
        for (int index = 1; index <= 50; index++) {
            JSONObject details =
                    new JSONObject(documents.get(index - 1))
                            .getJSONArray("agents")
                            .getJSONObject(0)
                            .getJSONObject("details");
            assertEquals(index, details.getInt("sequence"));
            assertEquals(index * 1000L, details.getLong("observedAtBootMs"));
        }
    }

    @Test
    void waitingReasonChangesAndRecoveryAreOwnerLocalAndNotTimeLimited() {
        AgentDiagnosticTransition state = new AgentDiagnosticTransition();
        assertTrue(state.changed("waiting", "transport-unavailable"));
        for (int poll = 0; poll < 1000; poll++)
            assertFalse(state.changed("waiting", "transport-unavailable"));
        assertTrue(state.changed("waiting", "service-not-ready"));
        assertFalse(state.changed("waiting", "service-not-ready"));
        assertTrue(state.changed("active", "ready"));
        assertFalse(state.changed("active", "ready"));
        assertTrue(state.changed("waiting", "transport-unavailable"));
        assertTrue(new AgentDiagnosticTransition().changed("waiting", "transport-unavailable"));
        state.reset();
        assertTrue(state.changed("waiting", "transport-unavailable"));
    }

    @Test
    void productionDiagnosticsHaveNoDirectOutputBypasses() throws Exception {
        java.nio.file.Path root = java.nio.file.Paths.get("src/main/java");
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(root)) {
            java.util.Iterator<java.nio.file.Path> paths = files.iterator();
            while (paths.hasNext()) {
                java.nio.file.Path path = paths.next();
                if (!path.toString().endsWith(".java")) continue;
                String source =
                        new String(
                                java.nio.file.Files.readAllBytes(path),
                                java.nio.charset.StandardCharsets.UTF_8);
                assertFalse(source.contains("android.util.Log"), path.toString());
                assertFalse(source.contains("System.err"), path.toString());
                assertFalse(source.contains(".printStackTrace("), path.toString());
                if (source.contains("System.out")) {
                    assertTrue(
                            path.endsWith("AgentPwTransportMain.java")
                                    || path.endsWith("I18nRuNoneCleanup.java")
                                    || path.endsWith("I18nEnNoneCleanup.java"),
                            "stdout is reserved for machine protocols: " + path);
                }
            }
        }
    }
}
