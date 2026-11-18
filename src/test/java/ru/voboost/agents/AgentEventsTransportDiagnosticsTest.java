package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import org.junit.jupiter.api.Test;

class AgentEventsTransportDiagnosticsTest {
    @Test
    void unregisteredNativeMethodsFailClosedAndReportSanitizedLinkageFailures() throws Exception {
        final List<String> records = new ArrayList<>();
        AgentTransportDiagnostics original = AgentEvents.transportDiagnostics;
        java.lang.reflect.Field bridgeField = AgentEvents.class.getDeclaredField("nativeBridge");
        bridgeField.setAccessible(true);
        AgentEvents.NativeBridge originalBridge = (AgentEvents.NativeBridge) bridgeField.get(null);
        AgentEvents.transportDiagnostics =
                new AgentTransportDiagnostics(
                        new AgentTransportDiagnostics.FailureReporter() {
                            public void report(String operation, String exceptionClass) {
                                records.add(operation + ":" + exceptionClass);
                            }
                        });
        AgentEvents.installNativeBridge(null);
        try {
            // Host JVM has no registered implant JNI methods: exercise the actual native branch.
            assertEquals(
                    -1L, AgentEvents.emit("private-source", "private-type", "private-payload"));
            assertNull(AgentEvents.pollMutationAck(1L));
            assertEquals(-1L, AgentEvents.submitOwnedIntent("private", "private", "private"));
            assertEquals(
                    java.util.Arrays.asList(
                            "emit:java.lang.UnsatisfiedLinkError",
                            "poll-ack:java.lang.UnsatisfiedLinkError",
                            "owned-intent:java.lang.UnsatisfiedLinkError"),
                    records);
            assertNull(AgentEvents.pollMutationAck(1L));
            assertEquals(3, records.size());
        } finally {
            AgentEvents.installNativeBridge(originalBridge);
            AgentEvents.transportDiagnostics = original;
        }
    }

    @Test
    void thrownTransportErrorsAreBoundedWithoutPayloadOrMessage() {
        final List<String> records = new ArrayList<>();
        AgentTransportDiagnostics original = AgentEvents.transportDiagnostics;
        AgentEvents.transportDiagnostics =
                new AgentTransportDiagnostics(
                        new AgentTransportDiagnostics.FailureReporter() {
                            public void report(String operation, String exceptionClass) {
                                records.add(operation + ":" + exceptionClass);
                            }
                        });
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    public void emit(long request, String source, String type, String payload) {
                        throw new UnsatisfiedLinkError("private-source private-payload");
                    }

                    public String takeMutationAck(long request) {
                        throw new IllegalStateException("private-ack");
                    }

                    public boolean submitOwnedIntent(
                            long request, String source, String type, String payload) {
                        throw new LinkageError("private-intent");
                    }
                });
        try {
            for (int i = 0; i < 100; i++) {
                assertEquals(
                        -1L, AgentEvents.emit("private-source", "private-type", "private-payload"));
                assertNull(AgentEvents.pollMutationAck(1));
                assertEquals(-1L, AgentEvents.submitOwnedIntent("private", "private", "private"));
            }
            assertEquals(102, records.size());
            assertEquals("emit:java.lang.UnsatisfiedLinkError", records.get(0));
            assertEquals("owned-intent:java.lang.LinkageError", records.get(2));
            assertEquals(
                    100,
                    java.util.Collections.frequency(
                            records, "poll-ack:java.lang.IllegalStateException"));
        } finally {
            AgentEvents.installNativeBridge(null);
            AgentEvents.transportDiagnostics = original;
        }
    }

    @Test
    void ordinaryPendingAckAndRejectedOwnedIntentAreNotTransportFailures() {
        final List<String> records = new ArrayList<>();
        AgentTransportDiagnostics original = AgentEvents.transportDiagnostics;
        AgentEvents.transportDiagnostics =
                new AgentTransportDiagnostics(
                        new AgentTransportDiagnostics.FailureReporter() {
                            public void report(String operation, String exceptionClass) {
                                records.add(operation);
                            }
                        });
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    public void emit(long request, String source, String type, String payload) {}

                    public String takeMutationAck(long request) {
                        return null;
                    }
                });
        try {
            for (int i = 0; i < 100; i++) {
                assertTrue(AgentEvents.emit("launcher", "visibility", "data") >= 0);
                assertNull(AgentEvents.pollMutationAck(1));
                assertNull(AgentEvents.pollMutationAck(-1));
                assertEquals(-1L, AgentEvents.submitOwnedIntent("launcher", "visibility", "data"));
            }
            assertTrue(records.isEmpty());
        } finally {
            AgentEvents.installNativeBridge(null);
            AgentEvents.transportDiagnostics = original;
        }
    }

    @Test
    void concurrentOutageReportsOnceAndBrokenReporterCannotEscape() throws Exception {
        final java.util.concurrent.atomic.AtomicInteger count =
                new java.util.concurrent.atomic.AtomicInteger();
        final AgentTransportDiagnostics diagnostics =
                new AgentTransportDiagnostics(
                        new AgentTransportDiagnostics.FailureReporter() {
                            public void report(String operation, String exceptionClass) {
                                count.incrementAndGet();
                                throw new AssertionError("logger unavailable");
                            }
                        });
        final CountDownLatch start = new CountDownLatch(1);
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            Thread thread =
                    new Thread(
                            new Runnable() {
                                public void run() {
                                    try {
                                        start.await();
                                    } catch (InterruptedException failure) {
                                        throw new AssertionError(failure);
                                    }
                                    for (int j = 0; j < 100; j++)
                                        diagnostics.failed("poll-ack", new LinkageError("secret"));
                                }
                            });
            threads.add(thread);
            thread.start();
        }
        start.countDown();
        for (Thread thread : threads) thread.join();
        assertEquals(1, count.get());
    }
}
