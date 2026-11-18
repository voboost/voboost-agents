package ru.voboost.agents;

import org.json.JSONObject;

/** Completion callback for an {@link AgentAsync} lifecycle generation. */
public interface AgentReadinessCallback {
    /** Report successful initial synchronization. */
    void ready(JSONObject details);

    /** Report a verified desired state independently of initial readiness. */
    default void application(AgentStartupApplication application) {}

    /** Current vehicle readback. UNKNOWN revokes a prior known observation. */
    default void vehicleObservation(AgentVehicleObservation observation) {}

    /** Report a stable failure reason and bounded diagnostic details. */
    void failed(String reason, JSONObject details);
}
