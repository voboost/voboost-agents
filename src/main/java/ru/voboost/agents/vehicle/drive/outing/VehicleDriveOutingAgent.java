package ru.voboost.agents.vehicle.drive.outing;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentAsync;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentStartHandle;

/** Logical multi-process entrypoint for the Outing UI and vehicle policy. */
public final class VehicleDriveOutingAgent implements AgentAsync {
    public static final String AGENT_ID = "vehicle-drive-outing";

    private AgentAsync delegate;

    @Override
    public AgentStartHandle startAsync(
            AgentContext context, long generation, AgentReadinessCallback callback)
            throws Throwable {
        String process = currentProcessName();
        AgentDiagnostics.debug(AGENT_ID, "agent.start", "routing", "process", process);
        if ("com.qinggan.app.vehicle".equals(process)) {
            delegate = new VehicleDriveOutingPolicyRuntime();
        } else if ("com.qinggan.app.vehiclesetting".equals(process)) {
            delegate = new VehicleDriveOutingSettingsRuntime();
        } else {
            AgentDiagnostics.error(AGENT_ID, "profile.gate", "unsupported", "process", process);
            throw new IllegalStateException("unsupported outing process: " + process);
        }
        AgentDiagnostics.debug(
                AGENT_ID, "agent.start", "routed", "runtime", delegate.getClass().getSimpleName());
        return delegate.startAsync(context, generation, callback);
    }

    @Override
    public void onConfigChanged(AgentConfig config) {
        if (delegate != null) {
            AgentDiagnostics.debug(AGENT_ID, "agent.config", "forwarded");
            delegate.onConfigChanged(config);
        } else {
            AgentDiagnostics.debug(AGENT_ID, "agent.config", "ignored-not-running");
        }
    }

    @Override
    public void stop() {
        if (delegate != null) {
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "agent.stop",
                    "forwarded",
                    "runtime",
                    delegate.getClass().getSimpleName());
            delegate.stop();
        } else {
            AgentDiagnostics.debug(AGENT_ID, "agent.stop", "already-stopped");
        }
    }

    private static String currentProcessName() {
        try {
            return VehicleDriveOutingPolicyIdentity.readProcessCmdline();
        } catch (Exception failure) {
            throw new IllegalStateException("outing-process-name-unavailable", failure);
        }
    }
}
