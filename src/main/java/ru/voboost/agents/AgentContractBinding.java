package ru.voboost.agents;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Selected typed contract; every mutation revalidates exact-one selection first. */
public final class AgentContractBinding {
    public enum SemanticState {
        MATCH,
        NO_MATCH,
        UNKNOWN
    }

    private final AgentContractDefinition definition;
    private final AgentContractCatalog catalog;
    private final AgentContractExecutor executor;
    private final AgentContractResolvedBindings bindings;
    private final List<AgentContractExecutor.ObserverHandle> observers = new ArrayList<>();
    private final Map<String, String> readTransitions = new LinkedHashMap<>();
    private boolean closed;
    private boolean closing;

    AgentContractBinding(
            AgentContractDefinition definition,
            AgentContractCatalog catalog,
            AgentContractExecutor executor,
            AgentContractResolvedBindings bindings) {
        this.definition = definition;
        this.catalog = catalog;
        this.executor = executor;
        this.bindings = bindings;
    }

    public String id() {
        return definition.id();
    }

    public AgentContractResolvedBindings bindings() {
        return bindings;
    }

    public Class<?> type(String name) {
        return bindings.type(name);
    }

    public java.lang.reflect.Constructor<?> constructor(String name) {
        return bindings.constructor(name);
    }

    public java.lang.reflect.Method method(String name) {
        return bindings.method(name);
    }

    public java.lang.reflect.Field field(String name) {
        return bindings.field(name);
    }

    /** Reports an immutable capability declared by the selected structural contract. */
    public boolean supportsAction(String name) {
        return definition.hasAction(name);
    }

    /** Re-runs exact-one selection without replacing or copying this binding's resolved handles. */
    public synchronized AgentContractRevalidation revalidate() {
        if (closed || closing) {
            return logRevalidation(
                    new AgentContractRevalidation(
                            AgentContractSelection.Status.UNSUPPORTED,
                            "contract-binding-closed",
                            null,
                            false));
        }
        AgentContractSelection current =
                new AgentContractSelector().revalidate(definition.feature(), executor, catalog);
        boolean same =
                current.isSelected()
                        && definition.id().equals(current.selectedId())
                        && bindings.sameHandles(current.bindings());
        return logRevalidation(
                new AgentContractRevalidation(
                        current.status(), current.reason(), current.selectedId(), same));
    }

    public synchronized SemanticState semantic(String name) {
        if (closed || closing) {
            logRead(name, "none", AgentContractExecutor.unavailableValue(), SemanticState.UNKNOWN);
            return SemanticState.UNKNOWN;
        }
        AgentContractDefinition.SemanticDefinition semantic = definition.semantic(name);
        AgentContractDefinition.ReadDefinition read = definition.read(semantic.read);
        Object observed = executor.read(read, bindings);
        long observedAtBootMs = executor.observedAtBootMs();
        SemanticState state = evaluate(read, semantic, observed);
        logRead(name, read.name, observed, state);
        logReadTiming(name, read.name, observed, state, observedAtBootMs);
        return state;
    }

    public synchronized AgentContractSemanticSnapshot snapshot(String... names) {
        if (names == null || names.length == 0) {
            throw new IllegalArgumentException("contract-snapshot-semantics-required");
        }
        if (closed || closing) {
            AgentDiagnostics.debug(
                    definition.feature(),
                    "contract.binding.snapshot",
                    "CLOSED",
                    "contract",
                    definition.id(),
                    "semanticCount",
                    names.length);
            return unknownSnapshot(names);
        }
        Map<String, AgentContractDefinition.SemanticDefinition> semantics = new LinkedHashMap<>();
        Map<String, AgentContractDefinition.ReadDefinition> reads = new LinkedHashMap<>();
        Map<String, Object> observed = new LinkedHashMap<>();
        Map<String, SemanticState> states = new LinkedHashMap<>();
        Map<String, Long> readTimes = new LinkedHashMap<>();
        for (String name : names) {
            if (name == null || semantics.containsKey(name)) {
                throw new IllegalArgumentException("duplicate-contract-snapshot-semantic");
            }
            AgentContractDefinition.SemanticDefinition semantic = definition.semantic(name);
            semantics.put(name, semantic);
            if (!reads.containsKey(semantic.read)) {
                reads.put(semantic.read, definition.read(semantic.read));
            }
        }
        for (Map.Entry<String, AgentContractDefinition.ReadDefinition> read : reads.entrySet()) {
            observed.put(read.getKey(), executor.read(read.getValue(), bindings));
            readTimes.put(read.getKey(), executor.observedAtBootMs());
        }
        for (Map.Entry<String, AgentContractDefinition.SemanticDefinition> semantic :
                semantics.entrySet()) {
            AgentContractDefinition.ReadDefinition read = reads.get(semantic.getValue().read);
            Object value = observed.get(read.name);
            SemanticState state = evaluate(read, semantic.getValue(), value);
            states.put(semantic.getKey(), state);
            logRead(semantic.getKey(), read.name, value, state);
            logReadTiming(semantic.getKey(), read.name, value, state, readTimes.get(read.name));
        }
        AgentDiagnostics.debug(
                definition.feature(),
                "contract.binding.snapshot",
                states.containsValue(SemanticState.UNKNOWN) ? "INCOMPLETE" : "COMPLETE",
                "contract",
                definition.id(),
                "readCount",
                reads.size(),
                "semanticCount",
                states.size());
        return new AgentContractSemanticSnapshot(states);
    }

    public synchronized AgentContractExecutor.ActionResult execute(String name) {
        if (closed || closing) {
            return logAction(name, AgentContractExecutor.ActionResult.terminal());
        }
        // No mid-process revalidation: resolved classes cannot change within
        // one process lifetime, so the one-shot selection at bind time is the
        // only contract check (agent-contract design, 2026-09-20).
        AgentContractExecutor.ActionResult result =
                executor.execute(definition.action(name), bindings);
        return logAction(name, result);
    }

    private AgentContractExecutor.ActionResult logAction(
            String name, AgentContractExecutor.ActionResult result) {
        AgentDiagnostics.debug(
                definition.feature(),
                "contract.binding.action",
                result.accepted() ? "ACCEPTED" : result.retryable() ? "PENDING" : "REJECTED",
                "contract",
                definition.id(),
                "action",
                name,
                "attempted",
                result.attempted(),
                "retryable",
                result.retryable(),
                "ackClass",
                result.resultClass(),
                "ackValue",
                result.resultValue());
        return result;
    }

    private void logRead(String semantic, String read, Object observed, SemanticState state) {
        AgentDiagnostics.debug(
                definition.feature(),
                "contract.binding.read",
                state.name(),
                "contract",
                definition.id(),
                "read",
                read,
                "semantic",
                semantic,
                "domain",
                "none".equals(read) ? "[]" : diagnosticDomain(definition.read(read)),
                "valueClass",
                observed == null ? "null" : observed.getClass().getSimpleName(),
                "value",
                AgentContractExecutor.unavailable(observed)
                        ? "unavailable"
                        : AgentContractExecutor.diagnosticScalar(observed));
    }

    private void logReadTiming(
            String semantic, String read, Object value, SemanticState state, long bootMs) {
        String record = readTiming(semantic, read, value, state, bootMs);
        if (record != null) AgentLog.info(definition.feature(), record);
    }

    String readTiming(
            String semantic, String read, Object value, SemanticState state, long bootMs) {
        if (!("vehicle-drive-forced-ev".equals(definition.feature())
                        && ("forced-ev".equals(semantic) || "drive-electric".equals(semantic)))
                && !("vehicle-drive-pedestrian-warning".equals(definition.feature())
                        && "disabled".equals(semantic))) return null;
        String status =
                AgentContractExecutor.unavailable(value)
                        ? "unavailable"
                        : value == null ? "null" : "returned";
        String transition = status + ":" + state.name();
        String previous = readTransitions.put(semantic, transition);
        if (transition.equals(previous)) return null;
        return AgentDiagnostics.format(
                definition.feature(),
                "vehicle.state",
                state.name(),
                "contract",
                definition.id(),
                "read",
                read,
                "semantic",
                semantic,
                "readStatus",
                status,
                "stateMatched",
                state == SemanticState.MATCH,
                "baseline",
                previous == null,
                "clockDomain",
                "android.elapsedRealtime",
                "observedAtBootMs",
                bootMs,
                "value",
                AgentContractExecutor.diagnosticScalar(value));
    }

    private static String diagnosticDomain(AgentContractDefinition.ReadDefinition read) {
        StringBuilder domain = new StringBuilder("[");
        for (Object value : read.allowedValues) {
            if (domain.length() > 1) domain.append(',');
            domain.append(AgentContractExecutor.diagnosticScalar(value));
        }
        return domain.append(']').toString();
    }

    private AgentContractRevalidation logRevalidation(AgentContractRevalidation result) {
        AgentDiagnostics.debug(
                definition.feature(),
                "contract.binding.revalidate",
                result.status().name(),
                "contract",
                definition.id(),
                "reason",
                result.reason(),
                "selected",
                result.selectedId() == null ? "none" : result.selectedId(),
                "sameContract",
                result.sameContract());
        return result;
    }

    public synchronized boolean verify(String name) {
        if (closed || closing) {
            AgentDiagnostics.debug(
                    definition.feature(),
                    "contract.binding.verify",
                    "CLOSED",
                    "contract",
                    definition.id(),
                    "verification",
                    name);
            return false;
        }
        AgentContractDefinition.VerificationDefinition verification = definition.verification(name);
        SemanticState state = semantic(verification.semantic);
        AgentDiagnostics.debug(
                definition.feature(),
                "contract.binding.verify",
                state.name(),
                "contract",
                definition.id(),
                "verification",
                name,
                "semantic",
                verification.semantic);
        return state == SemanticState.MATCH;
    }

    public int verificationAttempts(String name) {
        return definition.verification(name).attempts;
    }

    public long verificationIntervalMs(String name) {
        return definition.verification(name).intervalMs;
    }

    public synchronized AgentContractExecutor.ObserverHandle observe(Runnable callback) {
        if (closed || closing) throw new IllegalStateException("agent-contract-binding-closed");
        AgentContractExecutor.ObserverHandle handle =
                executor.observe(definition.observableReads(), callback);
        observers.add(handle);
        return handle;
    }

    public synchronized void close() {
        if (closed) return;
        closing = true;
        RuntimeException failure = null;
        for (AgentContractExecutor.ObserverHandle observer : new ArrayList<>(observers)) {
            try {
                observer.close();
                observers.remove(observer);
            } catch (RuntimeException cleanupFailure) {
                if (failure == null) failure = cleanupFailure;
                else failure.addSuppressed(cleanupFailure);
            }
        }
        if (failure == null) {
            try {
                executor.close();
            } catch (RuntimeException cleanupFailure) {
                failure = cleanupFailure;
            }
        }
        if (failure == null) {
            closed = true;
            closing = false;
        }
        if (failure != null) throw failure;
    }

    static boolean isAllowed(AgentContractDefinition.ReadDefinition read, Object observed) {
        if (observed == null || AgentContractExecutor.unavailable(observed)) return false;
        for (Object allowed : read.allowedValues) {
            if (sameScalar(allowed, observed)) return true;
        }
        return false;
    }

    static boolean sameScalar(Object expected, Object actual) {
        if (expected instanceof Integer && actual instanceof Number) {
            return ((Integer) expected).longValue() == ((Number) actual).longValue();
        }
        return expected != null && expected.equals(actual);
    }

    private static SemanticState evaluate(
            AgentContractDefinition.ReadDefinition read,
            AgentContractDefinition.SemanticDefinition semantic,
            Object observed) {
        if (!isAllowed(read, observed)) return SemanticState.UNKNOWN;
        for (Object expected : semantic.equalsAny) {
            if (sameScalar(expected, observed)) return SemanticState.MATCH;
        }
        return SemanticState.NO_MATCH;
    }

    private static AgentContractSemanticSnapshot unknownSnapshot(String[] names) {
        Map<String, SemanticState> states = new LinkedHashMap<>();
        for (String name : names) {
            if (name == null || states.put(name, SemanticState.UNKNOWN) != null) {
                throw new IllegalArgumentException("duplicate-contract-snapshot-semantic");
            }
        }
        return new AgentContractSemanticSnapshot(states);
    }
}
