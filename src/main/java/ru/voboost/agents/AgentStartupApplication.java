package ru.voboost.agents;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Producer-owned desired-state verification, delivered through the current fenced lifecycle. */
public final class AgentStartupApplication {
    public enum Outcome {
        MATCHED_NOOP,
        WRITE_VERIFIED
    }

    public static final class Semantic {
        public final String name;
        public final boolean desired;
        public final boolean actual;

        public Semantic(String name, boolean desired, boolean actual) {
            if (name == null || name.isEmpty() || name.length() > 96 || desired != actual) {
                throw new IllegalArgumentException("unconfirmed-startup-semantic");
            }
            this.name = name;
            this.desired = desired;
            this.actual = actual;
        }
    }

    public final Outcome outcome;
    public final String contract;
    public final String intent;
    public final List<Semantic> semantics;
    public final long observedAtBootMs;

    public AgentStartupApplication(
            Outcome outcome,
            String contract,
            String intent,
            List<Semantic> semantics,
            long observedAtBootMs) {
        if (outcome == null
                || contract == null
                || contract.isEmpty()
                || contract.length() > 96
                || intent == null
                || intent.isEmpty()
                || intent.length() > 64
                || semantics == null
                || semantics.isEmpty()
                || semantics.size() > 16
                || observedAtBootMs < 0) {
            throw new IllegalArgumentException("invalid-startup-application");
        }
        Set<String> names = new HashSet<>();
        List<Semantic> copy = new ArrayList<>();
        for (Semantic semantic : semantics) {
            if (semantic == null || !names.add(semantic.name)) {
                throw new IllegalArgumentException("duplicate-startup-semantic");
            }
            copy.add(semantic);
        }
        this.outcome = outcome;
        this.contract = contract;
        this.intent = intent;
        this.semantics = Collections.unmodifiableList(copy);
        this.observedAtBootMs = observedAtBootMs;
    }
}
