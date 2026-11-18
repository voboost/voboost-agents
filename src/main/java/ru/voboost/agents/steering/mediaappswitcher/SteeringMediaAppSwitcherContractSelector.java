package ru.voboost.agents.steering.mediaappswitcher;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractExecutor;
import ru.voboost.agents.AgentContractSelection;
import ru.voboost.agents.AgentContractSelector;

/** Selects the exact stable KeyManager translator ABI before shared-hook registration. */
final class SteeringMediaAppSwitcherContractSelector {
    AgentContractBinding select(AgentContext context) {
        AgentContractExecutor probe = AgentContractExecutor.create(context);
        boolean transferred = false;
        try {
            AgentContractSelection selection =
                    new AgentContractSelector()
                            .select(
                                    SteeringMediaAppSwitcherAgent.AGENT_ID,
                                    probe,
                                    SteeringMediaAppSwitcherContracts.catalog());
            if (!selection.isSelected()) throw new IllegalStateException(selection.reason());
            AgentContractBinding binding = selection.bind(probe);
            transferred = true;
            return binding;
        } finally {
            if (!transferred) probe.close();
        }
    }
}
