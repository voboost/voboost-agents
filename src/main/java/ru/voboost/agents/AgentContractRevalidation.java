package ru.voboost.agents;

/** Non-mutating current-identity check for a previously selected contract binding. */
public final class AgentContractRevalidation {
    private final AgentContractSelection.Status status;
    private final String reason;
    private final String selectedId;
    private final boolean sameContract;

    AgentContractRevalidation(
            AgentContractSelection.Status status,
            String reason,
            String selectedId,
            boolean sameContract) {
        this.status = status;
        this.reason = reason;
        this.selectedId = selectedId;
        this.sameContract = sameContract;
    }

    public AgentContractSelection.Status status() {
        return status;
    }

    public String reason() {
        return reason;
    }

    public String selectedId() {
        return selectedId;
    }

    public boolean sameContract() {
        return sameContract;
    }
}
