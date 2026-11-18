package ru.voboost.agents;

/** Exact-one, zero, or ambiguous result of a non-mutating contract selection. */
public final class AgentContractSelection {
    public enum Status {
        SELECTED,
        PENDING,
        UNSUPPORTED,
        AMBIGUOUS
    }

    private final Status status;
    private final String reason;
    private final AgentContractDefinition definition;
    private final AgentContractRuntimeProbe probe;
    private final AgentContractCatalog catalog;
    private final AgentContractResolvedBindings bindings;

    AgentContractSelection(
            Status status,
            String reason,
            AgentContractDefinition definition,
            AgentContractRuntimeProbe probe,
            AgentContractCatalog catalog) {
        this.status = status;
        this.reason = reason;
        this.definition = definition;
        this.probe = probe;
        this.catalog = catalog;
        this.bindings =
                new AgentContractResolvedBindings(java.util.Collections.<String, Object>emptyMap());
    }

    AgentContractSelection(
            Status status,
            String reason,
            AgentContractDefinition definition,
            AgentContractRuntimeProbe probe,
            AgentContractCatalog catalog,
            AgentContractResolvedBindings bindings) {
        this.status = status;
        this.reason = reason;
        this.definition = definition;
        this.probe = probe;
        this.catalog = catalog;
        this.bindings = bindings;
    }

    public Status status() {
        return status;
    }

    public String reason() {
        return reason;
    }

    public boolean isSelected() {
        return status == Status.SELECTED;
    }

    public String selectedId() {
        return definition == null ? null : definition.id();
    }

    public AgentContractResolvedBindings bindings() {
        if (!isSelected())
            throw new IllegalStateException("contract-selection-not-selected:" + reason);
        return bindings;
    }

    public AgentContractBinding bind(AgentContractExecutor executor) {
        if (!isSelected() || definition == null) {
            throw new IllegalStateException("contract-selection-not-bindable:" + reason);
        }
        if (executor == null || executor != probe) {
            throw new IllegalArgumentException("contract-runtime-changed-before-bind");
        }
        return new AgentContractBinding(definition, catalog, executor, bindings);
    }
}
