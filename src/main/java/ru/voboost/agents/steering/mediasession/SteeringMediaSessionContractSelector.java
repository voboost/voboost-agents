package ru.voboost.agents.steering.mediasession;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractExecutor;
import ru.voboost.agents.AgentContractSelection;
import ru.voboost.agents.AgentContractSelector;

/** Selects the stable KeyManager translator ABI before shared-hook registration. */
final class SteeringMediaSessionContractSelector {
    AgentContractBinding select(AgentContext context) {
        AgentContractExecutor probe = AgentContractExecutor.create(context);
        boolean transferred = false;
        try {
            AgentContractSelection selection =
                    new AgentContractSelector()
                            .select(
                                    SteeringMediaSessionAgent.AGENT_ID,
                                    probe,
                                    SteeringMediaSessionContracts.catalog());
            if (!selection.isSelected()) throw new IllegalStateException(selection.reason());
            AgentContractBinding binding = selection.bind(probe);
            transferred = true;
            return binding;
        } finally {
            if (!transferred) probe.close();
        }
    }
}
