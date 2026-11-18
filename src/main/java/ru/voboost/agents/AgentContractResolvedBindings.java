package ru.voboost.agents;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Immutable exact handles resolved while a contract is selected. */
public final class AgentContractResolvedBindings {
    private final Map<String, Object> values;

    AgentContractResolvedBindings(Map<String, Object> values) {
        this.values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    public Class<?> type(String name) {
        return require(name, Class.class);
    }

    public Constructor<?> constructor(String name) {
        return require(name, Constructor.class);
    }

    public Method method(String name) {
        return require(name, Method.class);
    }

    public Field field(String name) {
        return require(name, Field.class);
    }

    public boolean contains(String name) {
        return values.containsKey(name);
    }

    public int size() {
        return values.size();
    }

    /** Exact structural identity used to fence mutations against binding drift. */
    boolean sameHandles(AgentContractResolvedBindings other) {
        return other != null && values.equals(other.values);
    }

    private <T> T require(String name, Class<T> type) {
        Object value = values.get(name);
        if (!type.isInstance(value)) {
            throw new IllegalArgumentException("unknown-or-wrong-contract-binding:" + name);
        }
        return type.cast(value);
    }
}
