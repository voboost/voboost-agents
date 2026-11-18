package ru.voboost.agents.launcher.apps;

import static org.junit.jupiter.api.Assertions.*;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import ru.voboost.agents.*;

class LauncherAgentSidebarCompositionTest {
    @Test
    void missingActualDockMethodDoesNotDisableExistingCoreApps() throws Throwable {
        LauncherAgent wrapper = new LauncherAgent();
        MissingDockSidebar dock = new MissingDockSidebar(false);
        Core core = new Core();
        Readiness readiness = new Readiness();
        wrapper.startLauncherRole(null, 7, readiness, dock, core);
        assertTrue(core.started);
        assertEquals(1, dock.stopCalls);
        assertEquals("unavailable-oem-contract", readiness.details.getString("sidebar"));
        assertEquals("apps", readiness.details.getString("executor"));
        assertNull(readiness.failure);
        wrapper.stop();
        assertTrue(core.stopped);
        assertEquals(1, dock.stopCalls); // Failed ancillary runtime was fully released.
    }

    @Test
    void rollbackFailureIsRetainedAndNeverReportedAsActive() throws Throwable {
        LauncherAgent wrapper = new LauncherAgent();
        MissingDockSidebar dock = new MissingDockSidebar(true);
        Core core = new Core();
        Readiness readiness = new Readiness();
        IllegalStateException failure =
                assertThrows(
                        IllegalStateException.class,
                        new org.junit.jupiter.api.function.Executable() {
                            @Override
                            public void execute() throws Throwable {
                                wrapper.startLauncherRole(null, 7, readiness, dock, core);
                            }
                        });
        assertEquals("launcher-sidebar-cleanup-pending", failure.getMessage());
        assertFalse(core.started);
        assertNull(readiness.details);
        assertEquals(AgentStopMode.RESTART_PROCESS, wrapper.stopMode());
        wrapper.stop(); // Retry closes the retained ancillary owner.
        assertEquals(2, dock.stopCalls);
        assertEquals(AgentStopMode.IN_PLACE, wrapper.stopMode());
    }

    @Test
    void supportedDockAndUnsupportedPlatformPublishDifferentStatuses() throws Throwable {
        LauncherAgent wrapper = new LauncherAgent();
        Readiness supported = new Readiness();
        wrapper.startLauncherRole(
                null,
                1,
                supported,
                new Agent() {
                    @Override
                    public void start(AgentContext context) {}
                },
                new Core());
        assertEquals("active", supported.details.getString("sidebar"));
        wrapper.stop();
        Readiness skipped = new Readiness();
        wrapper.startLauncherRole(null, 2, skipped, null, new Core());
        assertEquals("unsupported-android-version", skipped.details.getString("sidebar"));
        wrapper.stop();
    }

    @Test
    void coreFailureStillStopsAnAlreadyStartedDock() throws Throwable {
        LauncherAgent wrapper = new LauncherAgent();
        final int[] stopped = {0};
        Readiness readiness = new Readiness();
        wrapper.startLauncherRole(
                null,
                7,
                readiness,
                new Agent() {
                    @Override
                    public void start(AgentContext context) {}

                    @Override
                    public void stop() {
                        stopped[0]++;
                    }
                },
                new Core() {
                    @Override
                    public AgentStartHandle startAsync(
                            AgentContext context,
                            long generation,
                            AgentReadinessCallback callback) {
                        callback.failed("core-failed", new JSONObject());
                        return AgentStartHandle.NONE;
                    }
                });
        assertEquals("core-failed", readiness.failure);
        assertEquals("stopped", readiness.details.getString("sidebar"));
        assertEquals(1, stopped[0]);
    }

    private static final class MissingDock {
        /* An OEM shape without the required dismiss method. */
    }

    private static final class MissingDockSidebar implements Agent {
        final boolean failFirstCleanup;
        int stopCalls;

        MissingDockSidebar(boolean failFirstCleanup) {
            this.failFirstCleanup = failFirstCleanup;
        }

        @Override
        public void start(AgentContext context) throws Throwable {
            MissingDock.class.getDeclaredMethod("dismiss");
        }

        @Override
        public void stop() {
            if (++stopCalls == 1 && failFirstCleanup)
                throw new IllegalStateException("unhook-pending");
        }
    }

    private static class Core implements AgentAsync {
        boolean started, stopped;

        @Override
        public AgentStartHandle startAsync(
                AgentContext context, long generation, AgentReadinessCallback callback)
                throws Throwable {
            started = true;
            callback.ready(new JSONObject().put("executor", "apps"));
            return AgentStartHandle.NONE;
        }

        @Override
        public void stop() {
            stopped = true;
        }
    }

    private static final class Readiness implements AgentReadinessCallback {
        JSONObject details;
        String failure;

        @Override
        public void ready(JSONObject details) {
            this.details = details;
        }

        @Override
        public void failed(String reason, JSONObject details) {
            failure = reason;
            this.details = details;
        }
    }
}
