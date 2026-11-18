package ru.voboost.agents;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/** Immutable root-owned vehicle facts carried by one desired-state lifecycle. */
public final class AgentRuntimeFacts {
    public enum Axis {
        CHIP("chip"),
        VEHICLE("vehicle"),
        ANDROID("android"),
        POWERTRAIN("powertrain"),
        MARKET("market");

        private final String wireName;

        Axis(String wireName) {
            this.wireName = wireName;
        }

        public String wireName() {
            return wireName;
        }

        static Axis fromWireName(String name) {
            for (Axis axis : values()) if (axis.wireName.equals(name)) return axis;
            return null;
        }
    }

    public enum UnknownReason {
        PROBE_UNAVAILABLE("probe-unavailable"),
        PERMISSION_DENIED("permission-denied"),
        UNRECOGNIZED_VALUE("unrecognized-value"),
        CONFLICTING_SOURCES("conflicting-sources"),
        MALFORMED_OUTPUT("malformed-output");

        private final String wireName;

        UnknownReason(String wireName) {
            this.wireName = wireName;
        }

        public String wireName() {
            return wireName;
        }

        static UnknownReason fromWireName(String name) {
            for (UnknownReason reason : values()) if (reason.wireName.equals(name)) return reason;
            return null;
        }
    }

    /** One typed fact: exactly one of value and unknownReason is present. */
    public static final class Fact {
        private final Object value;
        private final UnknownReason unknownReason;

        private Fact(Object value, UnknownReason unknownReason) {
            this.value = value;
            this.unknownReason = unknownReason;
        }

        static Fact known(Object value) {
            return new Fact(Objects.requireNonNull(value, "runtime-fact-value"), null);
        }

        static Fact unknown(UnknownReason reason) {
            return new Fact(null, Objects.requireNonNull(reason, "runtime-fact-unknown-reason"));
        }

        public boolean isKnown() {
            return unknownReason == null;
        }

        public Object value() {
            return value;
        }

        public UnknownReason unknownReason() {
            return unknownReason;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Fact)) return false;
            Fact that = (Fact) other;
            return Objects.equals(value, that.value) && unknownReason == that.unknownReason;
        }

        @Override
        public int hashCode() {
            return Objects.hash(value, unknownReason);
        }
    }

    private final Map<Axis, Fact> facts;

    AgentRuntimeFacts(Map<Axis, Fact> facts) {
        EnumMap<Axis, Fact> copy = new EnumMap<>(Axis.class);
        if (facts != null) copy.putAll(facts);
        if (copy.size() != Axis.values().length)
            throw new IllegalArgumentException("incomplete-runtime-facts");
        this.facts = Collections.unmodifiableMap(copy);
    }

    /** Safe standalone default for tests and non-managed nested contexts. */
    public static AgentRuntimeFacts allUnknown(UnknownReason reason) {
        EnumMap<Axis, Fact> values = new EnumMap<>(Axis.class);
        for (Axis axis : Axis.values()) values.put(axis, Fact.unknown(reason));
        return new AgentRuntimeFacts(values);
    }

    /** Exact known facts, primarily for trusted in-process construction and tests. */
    public static AgentRuntimeFacts known(
            String chip, String vehicle, int android, String powertrain, String market) {
        if ((!"8155".equals(chip) && !"nxp".equals(chip))
                || (!"free".equals(vehicle) && !"dreamer".equals(vehicle))
                || (android != 9 && android != 11)
                || (!"ev".equals(powertrain) && !"hybrid".equals(powertrain))
                || (!"china".equals(market) && !"global".equals(market))) {
            throw new IllegalArgumentException("invalid-runtime-fact-value");
        }
        EnumMap<Axis, Fact> values = new EnumMap<>(Axis.class);
        values.put(Axis.CHIP, Fact.known(chip));
        values.put(Axis.VEHICLE, Fact.known(vehicle));
        values.put(Axis.ANDROID, Fact.known(Integer.valueOf(android)));
        values.put(Axis.POWERTRAIN, Fact.known(powertrain));
        values.put(Axis.MARKET, Fact.known(market));
        return new AgentRuntimeFacts(values);
    }

    public Fact fact(Axis axis) {
        return facts.get(Objects.requireNonNull(axis, "runtime-fact-axis"));
    }

    public Fact fact(String axis) {
        Axis typed = Axis.fromWireName(axis);
        return typed == null ? null : facts.get(typed);
    }

    public Map<Axis, Fact> asMap() {
        return facts;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AgentRuntimeFacts
                && facts.equals(((AgentRuntimeFacts) other).facts);
    }

    @Override
    public int hashCode() {
        return facts.hashCode();
    }
}
