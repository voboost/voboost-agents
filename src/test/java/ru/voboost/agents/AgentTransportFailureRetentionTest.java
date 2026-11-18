package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class AgentTransportFailureRetentionTest {
    @Test
    void aRecoveredTransportReportsTheNextOutageAndChangedFailureClass() {
        final int[] mode = {1};
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    @Override
                    public void emit(long request, String source, String type, String payload) {
                        if (mode[0] == 0) throw new UnsatisfiedLinkError("private payload");
                        if (mode[0] == 2) throw new NoSuchMethodError("private method");
                        if (mode[0] == 3) throw new IllegalStateException("private payload");
                    }

                    @Override
                    public String takeMutationAck(long request) {
                        return null;
                    }
                });
        assertTrue(AgentEvents.emit("private", "private", "private") >= 0);
        mode[0] = 0;
        try (AgentLogCapture capture = new AgentLogCapture()) {
            assertEquals(-1, AgentEvents.emit("private", "private", "private"));
            assertEquals(-1, AgentEvents.emit("private", "private", "private"));
            mode[0] = 1;
            assertTrue(AgentEvents.emit("private", "private", "private") >= 0);
            mode[0] = 0;
            assertEquals(-1, AgentEvents.emit("private", "private", "private"));
            mode[0] = 2;
            assertEquals(-1, AgentEvents.emit("private", "private", "private"));
            mode[0] = 3;
            assertEquals(-1, AgentEvents.emit("private", "private", "private"));
            assertEquals(-1, AgentEvents.emit("private", "private", "private"));
            assertEquals(5, capture.errors.size(), capture.errors.toString());
            assertFalse(capture.errors.toString().contains("private"));
        } finally {
            AgentEvents.installNativeBridge(null);
        }
    }

    @Test
    void concurrentCallsReportOneContinuousLinkageOutage() throws Exception {
        AgentTransportDiagnostics original = AgentEvents.transportDiagnostics;
        AgentEvents.transportDiagnostics = new AgentTransportDiagnostics("events");
        AgentEvents.installNativeBridge(
                new AgentEvents.NativeBridge() {
                    @Override
                    public void emit(long request, String source, String type, String payload) {
                        throw new UnsatisfiedLinkError("private payload");
                    }

                    @Override
                    public String takeMutationAck(long request) {
                        return null;
                    }
                });
        final java.util.concurrent.CountDownLatch start =
                new java.util.concurrent.CountDownLatch(1);
        java.util.List<Thread> workers = new java.util.ArrayList<>();
        try (AgentLogCapture capture = new AgentLogCapture()) {
            for (int i = 0; i < 12; i++) {
                Thread worker =
                        new Thread(
                                new Runnable() {
                                    @Override
                                    public void run() {
                                        try {
                                            start.await();
                                        } catch (InterruptedException interrupted) {
                                            Thread.currentThread().interrupt();
                                            return;
                                        }
                                        for (int i = 0; i < 100; i++)
                                            AgentEvents.emit("private", "private", "private");
                                    }
                                });
                worker.setDaemon(true);
                workers.add(worker);
                worker.start();
            }
            start.countDown();
            for (Thread worker : workers) {
                worker.join(5000);
                assertFalse(worker.isAlive(), "transport callback did not finish");
            }
            assertEquals(1, capture.errors.size(), capture.errors.toString());
            assertFalse(capture.errors.toString().contains("private"));
        } finally {
            AgentEvents.installNativeBridge(null);
            AgentEvents.transportDiagnostics = original;
        }
    }

    @Test
    void stateWritesRetainSanitizedNativeAndValueConversionFailures() {
        AgentTransportDiagnostics original = AgentState.transportDiagnostics;
        AgentState.transportDiagnostics = new AgentTransportDiagnostics("state");
        try (AgentLogCapture capture = new AgentLogCapture()) {
            AgentState.set("private-source", "private-key", "private-value");
            AgentState.set("private-source", "private-key", (Object) "private-value");
            AgentState.set(
                    "private-source",
                    "private-key",
                    new Object() {
                        @Override
                        public String toString() {
                            throw new IllegalArgumentException("private-value");
                        }
                    });
            AgentState.set(
                    "private-source",
                    "private-key",
                    new Object() {
                        @Override
                        public String toString() {
                            throw new IllegalArgumentException("private-value");
                        }
                    });
            assertEquals(3, capture.errors.size(), capture.errors.toString());
            assertTrue(capture.errors.get(0).contains("UnsatisfiedLinkError"));
            assertTrue(capture.errors.get(1).contains("IllegalArgumentException"));
            assertFalse(capture.errors.toString().contains("private"));
        } finally {
            AgentState.transportDiagnostics = original;
        }
    }
}
