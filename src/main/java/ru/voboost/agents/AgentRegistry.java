package ru.voboost.agents;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Dynamic registry populated by the privileged loader before {@link AgentEntry#init}. */
public final class AgentRegistry {
    private AgentRegistry() {}

    @FunctionalInterface
    public interface AgentFactory {
        Agent create();
    }

    @FunctionalInterface
    public interface ExecutorFactory {
        AgentExecutor create();
    }

    private static final Map<String, AgentFactory> FACTORIES = new LinkedHashMap<>();
    private static final Map<String, Set<String>> PROCESSES = new LinkedHashMap<>();
    private static final Map<String, ExecutorFactory> EXECUTORS = new LinkedHashMap<>();
    private static final Map<String, Set<String>> EXECUTOR_PROCESSES = new LinkedHashMap<>();

    /**
     * Static bundle registration used by the generated registry while the
     * release ships one bundle DEX (single classloader). The dynamic
     * {@link #registerModule(String, String, String[], ClassLoader)} path remains the
     * target ABI for per-agent module DEX generations.
     */
    static synchronized void register(String id, String process, AgentFactory factory) {
        if (id == null || id.isEmpty()) throw new IllegalArgumentException("agent id is empty");
        if (process == null || process.isEmpty()) {
            throw new IllegalArgumentException("agent process is empty");
        }
        if (factory == null) throw new IllegalArgumentException("agent factory is null");
        FACTORIES.put(id, factory);
        Set<String> processes = PROCESSES.get(id);
        if (processes == null) {
            processes = new HashSet<>();
            PROCESSES.put(id, processes);
        }
        processes.add(process);
    }

    static AgentFactory factory(final Class<? extends Agent> type) {
        return new AgentFactory() {
            @Override
            public Agent create() {
                try {
                    return type.getDeclaredConstructor().newInstance();
                } catch (ReflectiveOperationException failure) {
                    if (failure instanceof java.lang.reflect.InvocationTargetException) {
                        AgentContractFailures.rethrowIfFatal(failure.getCause());
                    }
                    throw new IllegalStateException("cannot create " + type.getName(), failure);
                }
            }
        };
    }

    static synchronized void registerModule(
            String id, String entryClass, String[] declaredProcesses, ClassLoader moduleLoader) {
        if (id == null || id.isEmpty() || entryClass == null || entryClass.isEmpty()) {
            throw new IllegalArgumentException("module identity is empty");
        }
        if (moduleLoader == null) throw new IllegalArgumentException("module loader is null");
        if (declaredProcesses == null || declaredProcesses.length == 0) {
            throw new IllegalArgumentException("module processes are empty");
        }
        if (FACTORIES.containsKey(id)) throw new IllegalStateException("duplicate agent id: " + id);
        Set<String> processes = new HashSet<>();
        for (String process : declaredProcesses) {
            if (process == null || process.isEmpty()) {
                throw new IllegalArgumentException("module process is empty: " + id);
            }
            if (!processes.add(process)) {
                throw new IllegalArgumentException("duplicate module process: " + id);
            }
        }
        final Class<?> raw;
        try {
            raw = Class.forName(entryClass, true, moduleLoader);
        } catch (ClassNotFoundException failure) {
            throw new IllegalStateException("agent entry class is unavailable: " + id, failure);
        }
        if (!Agent.class.isAssignableFrom(raw)) {
            throw new IllegalStateException("agent entry does not implement Agent: " + id);
        }
        @SuppressWarnings("unchecked")
        Class<? extends Agent> type = (Class<? extends Agent>) raw;
        FACTORIES.put(id, factory(type));
        PROCESSES.put(id, processes);
    }

    /**
     * Register one process-matching executor module (catalog kind
     * "executor") before the first initialization. The entry class must
     * implement {@link AgentExecutor}; it is started outside the reconcile
     * cycle by {@link AgentEntry}.
     */
    public static synchronized void registerExecutor(
            String id, String entryClass, String[] declaredProcesses, ClassLoader moduleLoader) {
        if (id == null || id.isEmpty() || entryClass == null || entryClass.isEmpty()) {
            throw new IllegalArgumentException("executor identity is empty");
        }
        if (moduleLoader == null) throw new IllegalArgumentException("executor loader is null");
        if (declaredProcesses == null || declaredProcesses.length == 0) {
            throw new IllegalArgumentException("executor processes are empty");
        }
        if (FACTORIES.containsKey(id) || EXECUTORS.containsKey(id)) {
            throw new IllegalStateException("duplicate module id: " + id);
        }
        Set<String> processes = new HashSet<>();
        for (String process : declaredProcesses) {
            if (process == null || process.isEmpty()) {
                throw new IllegalArgumentException("executor process is empty: " + id);
            }
            if (!processes.add(process)) {
                throw new IllegalArgumentException("duplicate executor process: " + id);
            }
        }
        final Class<?> raw;
        try {
            raw = Class.forName(entryClass, true, moduleLoader);
        } catch (ClassNotFoundException failure) {
            throw new IllegalStateException("executor entry class is unavailable: " + id, failure);
        }
        if (!AgentExecutor.class.isAssignableFrom(raw)) {
            throw new IllegalStateException(
                    "executor entry does not implement AgentExecutor: " + id);
        }
        @SuppressWarnings("unchecked")
        final Class<? extends AgentExecutor> type = (Class<? extends AgentExecutor>) raw;
        EXECUTORS.put(
                id,
                new ExecutorFactory() {
                    @Override
                    public AgentExecutor create() {
                        try {
                            return type.getDeclaredConstructor().newInstance();
                        } catch (ReflectiveOperationException failure) {
                            throw new IllegalStateException(
                                    "cannot create " + type.getName(), failure);
                        }
                    }
                });
        EXECUTOR_PROCESSES.put(id, processes);
    }

    /** Executor ids registered for exactly this process. */
    public static synchronized java.util.List<String> executorIdsFor(String process) {
        java.util.List<String> ids = new java.util.ArrayList<>();
        for (Map.Entry<String, Set<String>> entry : EXECUTOR_PROCESSES.entrySet()) {
            if (entry.getValue().contains(process)) {
                ids.add(entry.getKey());
            }
        }
        return ids;
    }

    /** Returns a fresh executor instance, or null when unknown for the process. */
    public static synchronized AgentExecutor createExecutor(String id, String process) {
        Set<String> processes = EXECUTOR_PROCESSES.get(id);
        ExecutorFactory factory = EXECUTORS.get(id);
        if (processes == null || factory == null || !processes.contains(process)) {
            return null;
        }
        return factory.create();
    }

    /** Returns a fresh instance of one module registered for this process. */
    public static synchronized Agent create(String id) {
        AgentFactory factory = FACTORIES.get(id);
        return factory == null ? null : factory.create();
    }

    /**
     * Resolves an agent only for an exactly declared target process; the
     * registry keeps the id-to-processes map from registration.
     */
    public static synchronized Agent create(String id, String process) {
        Set<String> processes = PROCESSES.get(id);
        if (processes == null || !processes.contains(process)) {
            return null;
        }
        return create(id);
    }

    public static synchronized Set<String> ids() {
        Set<String> ids = new HashSet<>(FACTORIES.keySet());
        return ids;
    }

    public static synchronized Set<String> processesFor(String id) {
        Set<String> processes = PROCESSES.get(id);
        return processes == null ? new HashSet<>() : new HashSet<>(processes);
    }

    static synchronized void clear() {
        FACTORIES.clear();
        PROCESSES.clear();
        EXECUTORS.clear();
        EXECUTOR_PROCESSES.clear();
    }
}
