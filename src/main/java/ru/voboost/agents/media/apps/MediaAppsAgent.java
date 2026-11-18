package ru.voboost.agents.media.apps;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentAsync;
import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentProcessName;
import ru.voboost.agents.AgentReadinessCallback;
import ru.voboost.agents.AgentStartHandle;

/** Logical multi-process entrypoint for stock integration of external media apps. */
public final class MediaAppsAgent implements AgentAsync {
    static final String AGENT_ID = "media-apps";

    private AgentAsync delegate;

    @Override
    public AgentStartHandle startAsync(
            AgentContext context, long generation, AgentReadinessCallback callback)
            throws Throwable {
        // Review-tail B1: the shared authoritative helper — an absent name
        // fails closed as unsupported (never a PID guess), and foreign or
        // empty names do not widen the targets below.
        String process = AgentProcessName.current();
        if (process != null) {
            AgentDiagnostics.debug(AGENT_ID, "process.select", "requested", "process", process);
        }
        if ("com.qinggan.app.launcher".equals(process)) {
            delegate = new MediaAppsSourceRuntime();
        } else if ("com.qinggan.media".equals(process)) {
            delegate = new MediaAppsWindowRuntime();
        } else {
            AgentDiagnostics.error(AGENT_ID, "process.select", "unsupported", "process", process);
            throw new IllegalStateException("unsupported media-apps process: " + process);
        }
        AgentDiagnostics.info(
                AGENT_ID,
                "process.select",
                "selected",
                "process",
                process,
                "runtime",
                delegate.getClass().getSimpleName());
        return delegate.startAsync(context, generation, callback);
    }

    @Override
    public void onConfigChanged(AgentConfig config) {
        if (delegate != null) {
            delegate.onConfigChanged(config);
        } else {
            AgentDiagnostics.debug(AGENT_ID, "agent.config", "ignored-not-started");
        }
    }

    @Override
    public void stop() {
        if (delegate != null) {
            delegate.stop();
        } else {
            AgentDiagnostics.debug(AGENT_ID, "agent.stop", "ignored-not-started");
        }
        delegate = null;
    }
}
