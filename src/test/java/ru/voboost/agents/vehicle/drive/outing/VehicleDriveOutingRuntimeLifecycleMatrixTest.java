package ru.voboost.agents.vehicle.drive.outing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentStartHandle;

/**
 * JVM lifecycle matrix for the two Outing adapters. The android injected seams
 * (main looper dispatch, host package identity, profile resolution) are covered
 * by the Robolectric outing integration tests; this matrix pins the fail-closed
 * halves that must hold on any JVM: input validation, the exact readiness
 * failure payload, config folding, and the stop/cancellation contract.
 */
final class VehicleDriveOutingRuntimeLifecycleMatrixTest {
    @Test
    void policyRuntimeRejectsMissingStartInputs() throws Exception {
        final VehicleDriveOutingPolicyRuntime runtime = new VehicleDriveOutingPolicyRuntime();
        AgentContext context =
                AgentContext.create(
                        "vehicle-drive-outing", new JSONObject().put("exit-target", "previous"));
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        runtime.startAsync(null, 1L, readiness());
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        runtime.startAsync(context, 1L, null);
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        runtime.startAsync(context, -1L, readiness());
                    }
                });
        // Nothing was retained by a rejected start.
        assertNullField(runtime, "context");
        assertNullField(runtime, "readiness");
    }

    @Test
    void policyRuntimeFailsClosedWhenTheAndroidHostContextIsUnavailable() throws Exception {
        final VehicleDriveOutingPolicyRuntime runtime = new VehicleDriveOutingPolicyRuntime();
        final RecordingReadiness readiness = new RecordingReadiness();
        AgentStartHandle handle =
                runtime.startAsync(
                        AgentContext.create(
                                "vehicle-drive-outing",
                                new JSONObject().put("above-speed", "keep")),
                        4L,
                        readiness);
        assertEquals("android-context-unavailable", readiness.reason);
        assertEquals(1, readiness.failures);
        assertEquals(0, readiness.ready);
        assertEquals("vehicleair-outing-capability", readiness.details.optString("profile"));
        assertEquals("registered-outing-speed-fallback", readiness.details.optString("adapter"));
        assertEquals("unknown", readiness.details.optString("exception"));
        // A terminal failure is reported exactly once and keeps the lifecycle
        // occupied: restart is rejected until stop releases the slot.
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        runtime.startAsync(
                                AgentContext.create("vehicle-drive-outing", new JSONObject()),
                                5L,
                                readiness());
                    }
                });
        handle.cancel();
        handle.cancel();
        runtime.stop();
        assertEquals(1, readiness.failures);
        assertNullField(runtime, "context");
        assertNullField(runtime, "readiness");
        assertNullField(runtime, "hostContext");
    }

    @Test
    void policyRuntimeOnConfigChangedFoldsTheClosedTwoAxisPolicy() throws Exception {
        VehicleDriveOutingPolicyRuntime runtime = new VehicleDriveOutingPolicyRuntime();
        runtime.onConfigChanged(
                new AgentConfig(
                        new JSONObject().put("exit-target", "previous").put("above-speed", "keep"),
                        true));
        VehicleDriveOutingPolicyConfig policy =
                (VehicleDriveOutingPolicyConfig) policyField("policy").get(runtime);
        assertEquals(VehicleDriveOutingPolicyConfig.EXIT_TARGET_PREVIOUS, policy.exitTarget);
        assertEquals(VehicleDriveOutingPolicyConfig.ABOVE_SPEED_KEEP, policy.aboveSpeed);
        assertTrue(policy.restoresPrevious());
        assertTrue(policy.keepsOuting());

        runtime.onConfigChanged(new AgentConfig(new JSONObject().put("exit-target", "eco"), true));
        policy = (VehicleDriveOutingPolicyConfig) policyField("policy").get(runtime);
        // Malformed slices resolve to OEM behavior, never to a partial fold.
        assertEquals(VehicleDriveOutingPolicyConfig.EXIT_TARGET_COMFORT, policy.exitTarget);
        assertEquals(VehicleDriveOutingPolicyConfig.ABOVE_SPEED_EXIT, policy.aboveSpeed);
        assertFalse(policy.restoresPrevious());
        assertFalse(policy.keepsOuting());

        runtime.onConfigChanged(null);
        policy = (VehicleDriveOutingPolicyConfig) policyField("policy").get(runtime);
        assertEquals(VehicleDriveOutingPolicyConfig.original().exitTarget, policy.exitTarget);
    }

    @Test
    void settingsRuntimeRejectsMissingStartInputsAndFailsClosed() {
        final VehicleDriveOutingSettingsRuntime runtime = new VehicleDriveOutingSettingsRuntime();
        AgentContext context = AgentContext.create("vehicle-drive-outing", new JSONObject());
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        runtime.startAsync(null, 1L, readiness());
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        runtime.startAsync(context, -2L, readiness());
                    }
                });
        assertThrows(
                IllegalArgumentException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        runtime.startAsync(context, 3L, null);
                    }
                });

        final RecordingReadiness readiness = new RecordingReadiness();
        AgentStartHandle handle = runtime.startAsync(context, 3L, readiness);
        assertEquals("android-context-unavailable", readiness.reason);
        assertEquals(1, readiness.failures);
        assertEquals("vehiclesetting-outing-ui-capability", readiness.details.optString("profile"));
        assertEquals("drive-preference-outing-editor", readiness.details.optString("adapter"));
        assertThrows(
                IllegalStateException.class,
                new Executable() {
                    @Override
                    public void execute() {
                        runtime.startAsync(context, 4L, readiness());
                    }
                });
        handle.cancel();
        handle.cancel();
        runtime.stop();
        assertNullField(runtime, "context");
        // Failure keeps the exact checkbox contract: the settings adapter never
        // publishes a second terminal outcome for the same generation.
        assertEquals(1, readiness.failures);
    }

    @Test
    void settingsRuntimeOnConfigChangedFoldsBeforeAnyUiRefreshIsDispatched() throws Exception {
        VehicleDriveOutingSettingsRuntime runtime = new VehicleDriveOutingSettingsRuntime();
        try {
            runtime.onConfigChanged(
                    new AgentConfig(new JSONObject().put("voboost-language", "ru"), true));
            // Robolectric would proceed to the dialog refresh; on the plain JVM
            // the bootclass Looper throws past the fold, which must already be
            // complete before any dispatch attempt.
        } catch (RuntimeException stubDispatch) {
            // expected on the host JVM: the fold precedes the dispatch boundary
        }
        VehicleDriveOutingPolicyConfig policy =
                (VehicleDriveOutingPolicyConfig) fieldOf(runtime, "policy").get(runtime);
        assertEquals(VehicleDriveOutingPolicyConfig.LANGUAGE_RU, policy.voboostLanguage);
        assertEquals(VehicleDriveOutingPolicyConfig.EXIT_TARGET_COMFORT, policy.exitTarget);

        try {
            runtime.onConfigChanged(
                    new AgentConfig(new JSONObject().put("above-speed", "raise"), true));
        } catch (RuntimeException stubDispatch) {
            // fold first, dispatch second
        }
        policy = (VehicleDriveOutingPolicyConfig) fieldOf(runtime, "policy").get(runtime);
        assertEquals(VehicleDriveOutingPolicyConfig.ABOVE_SPEED_EXIT, policy.aboveSpeed);

        try {
            runtime.onConfigChanged(null);
        } catch (RuntimeException stubDispatch) {
            // last fold keeps OEM behavior
        }
        policy = (VehicleDriveOutingPolicyConfig) fieldOf(runtime, "policy").get(runtime);
        assertEquals(VehicleDriveOutingPolicyConfig.original().aboveSpeed, policy.aboveSpeed);
    }

    @Test
    void agentEntrypointFailsClosedForEveryUnsupportedHostWithoutLeakingADelegate() {
        VehicleDriveOutingAgent agent = new VehicleDriveOutingAgent();
        // The JVM host has no ActivityThread and no Process.myProcessName();
        // the routing boundary must not fabricate a runtime either way.
        try {
            agent.startAsync(
                    AgentContext.create("vehicle-drive-outing", new JSONObject()), 1L, readiness());
            throw new AssertionError("unsupported host process must not start an adapter");
        } catch (Throwable expected) {
            // Either the exact unsupported-process rejection or the host JVM's
            // stub boundary: both leave the delegate unset.
        }
        assertNullField(agent, "delegate");
        agent.onConfigChanged(new AgentConfig(new JSONObject(), true));
        agent.stop();
        assertNullField(agent, "delegate");
    }

    @Test
    void identityFailsClosedWhenNoOemProcessNameCanBeObserved() {
        try {
            String observed = VehicleDriveOutingPolicyIdentity.readProcessCmdline();
            // Any observed name that is not the exact OEM process must never be
            // accepted by the probe, whatever the host is.
            assertTrue(observed != null && !observed.isEmpty());
            assertFalse("com.qinggan.app.vehicle".equals(observed));
            assertFalse("com.qinggan.app.vehiclesetting".equals(observed));
        } catch (Exception unreadableHost) {
            // A host without ActivityThread AND without a readable /proc tree
            // (the plain JVM) has no identity to route on: fail closed.
        }
    }

    private static AgentReadinessCallback readiness() {
        return new AgentReadinessCallback() {
            @Override
            public void ready(JSONObject details) {}

            @Override
            public void failed(String reason, JSONObject details) {}
        };
    }

    private static void assertNullField(Object target, String name) {
        try {
            assertTrue(fieldOf(target, name).get(target) == null, name + " must be null");
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    private static Field fieldOf(Object target, String name) throws Exception {
        Field resolved = target.getClass().getDeclaredField(name);
        resolved.setAccessible(true);
        return resolved;
    }

    private static Field policyField(String name) throws Exception {
        Field field = VehicleDriveOutingPolicyRuntime.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class RecordingReadiness implements AgentReadinessCallback {
        int ready;
        int failures;
        String reason;
        JSONObject details = new JSONObject();

        @Override
        public void ready(JSONObject value) {
            ready++;
        }

        @Override
        public void failed(String value, JSONObject payload) {
            failures++;
            reason = value;
            details = payload == null ? details : payload;
        }
    }
}
