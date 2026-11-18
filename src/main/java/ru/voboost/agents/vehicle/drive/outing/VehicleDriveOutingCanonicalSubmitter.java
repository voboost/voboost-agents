package ru.voboost.agents.vehicle.drive.outing;

import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.common.CommonAgentOptionPayload;

/**
 * Canonical writer for the Outing editor axes (stage 012, review-tail A3): each editor fold the
 * settings-side publication accepts is submitted to the daemon as exactly ONE own-source typed
 * Option mutation — the changed axis only, never a re-submit of the other axis from a stale local
 * config. The wire is the same the Settings panel radio rows emit ({@code
 * CommonAgentOptionPayload.optionPayload} + this agent's OWN E-line source, stage 013: the daemon
 * accepts a non-settings source only for its OWN typed option line, so the editor endpoint
 * (vehicle-drive-outing resident in the vehiclesetting process) can never borrow Settings panel
 * authority). The daemon's per-key options commit never touches the other axis, and because the
 * local fold never reaches the runtime policy, the confirmed daemon snapshot delivered through
 * onConfigChanged stays the only authority.
 *
 * <p>Fail-closed by construction: a pipe failure is a silent no-op (the same contract {@link
 * AgentEvents#emit} gives every other writer) and returns false, so the editor row rolls back to
 * its confirmed value; the pane never pretends a durable commit happened.
 */
public final class VehicleDriveOutingCanonicalSubmitter {

    static final String AGENT_ID = VehicleDriveOutingAgent.AGENT_ID;
    static final String EXIT_TARGET_KEY = "exit-target";
    static final String ABOVE_SPEED_KEY = "above-speed";

    private VehicleDriveOutingCanonicalSubmitter() {}

    /**
     * The single editor fold applier for the Outing publication: one editor event carries its own
     * changed axis only, so the observed pair is (changedKey, newValue); the confirmation of the
     * other axis belongs to the canonical document, not to the local editor object.
     */
    public static java.util.function.BiConsumer<String, String> singleAxisApplier() {
        return new java.util.function.BiConsumer<String, String>() {
            @Override
            public void accept(String optionKey, String newValue) {
                // A rejected submission is a FAILED submission: the editor
                // must optimistically accept nothing (the publication
                // treats a thrown applier as submit-failed and rolls the
                // row back to its confirmed revision at once).
                if (!submit(optionKey, newValue)) {
                    throw new IllegalStateException(
                            "outing-canonical-submission-rejected: " + optionKey);
                }
            }
        };
    }

    /** Submit one editor axis fold; never throws, never fabricates an ack. */
    static boolean submit(String optionKey, String value) {
        return submitRequest(optionKey, value) >= 0L;
    }

    static long submitRequest(String optionKey, String value) {
        try {
            String payload = CommonAgentOptionPayload.optionPayload(AGENT_ID, optionKey, value);
            long requestId = AgentEvents.emit(AGENT_ID, "option", payload);
            if (requestId < 0L) {
                AgentDiagnostics.error(
                        AGENT_ID,
                        "outing.canonical",
                        "emit-failed",
                        "key",
                        optionKey,
                        "value",
                        value);
                return -1L;
            }
            AgentDiagnostics.info(
                    AGENT_ID,
                    "outing.canonical",
                    "submitted",
                    "key",
                    optionKey,
                    "value",
                    value,
                    "request",
                    requestId);
            return requestId;
        } catch (Throwable failure) {
            AgentDiagnostics.error(
                    AGENT_ID,
                    "outing.canonical",
                    "failed",
                    "key",
                    optionKey,
                    "exception",
                    AgentDiagnostics.failureClass(failure));
            return -1L;
        }
    }
}
