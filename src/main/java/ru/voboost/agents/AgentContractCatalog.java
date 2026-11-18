package ru.voboost.agents;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable catalog loaded from one authenticated declarative source. */
public final class AgentContractCatalog {
    private final int schemaVersion;
    private final String feature;
    private final String sourceSha256;
    private final List<AgentContractDefinition> contracts;

    public AgentContractCatalog(
            int schemaVersion,
            String feature,
            String sourceSha256,
            List<AgentContractDefinition> contracts) {
        this.schemaVersion = schemaVersion;
        this.feature = feature;
        this.sourceSha256 = sourceSha256;
        this.contracts = Collections.unmodifiableList(new ArrayList<>(contracts));
    }

    public int schemaVersion() {
        return schemaVersion;
    }

    public String feature() {
        return feature;
    }

    public String sourceSha256() {
        return sourceSha256;
    }

    public List<AgentContractDefinition> contracts() {
        return contracts;
    }
}
