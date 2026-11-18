package ru.voboost.agents.launcher.apps;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractExecutor;
import ru.voboost.agents.AgentContractSelection;
import ru.voboost.agents.AgentContractSelector;

/** Selects and binds exactly one source-authored launcher contract. */
final class LauncherAppsContractSelector {
    static final String MODERN = "qinggan-base-v1";
    static final String NXP = "qinggan-nxp-v1";

    AgentContractBinding select(AgentContext context) {
        AgentContractExecutor probe = AgentContractExecutor.create(context);
        boolean transferred = false;
        try {
            AgentContractSelection selection =
                    new AgentContractSelector()
                            .select("launcher-apps", probe, LauncherAppsContracts.catalog());
            if (!selection.isSelected()) throw new IllegalStateException(selection.reason());
            AgentContractBinding binding = selection.bind(probe);
            transferred = true;
            return binding;
        } finally {
            if (!transferred) probe.close();
        }
    }
}
