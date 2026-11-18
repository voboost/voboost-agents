package ru.voboost.agents.keyboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.IdentityHashMap;
import java.util.List;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractExecutor;
import ru.voboost.agents.AgentContractResolvedBindings;
import ru.voboost.agents.AgentContractSelection;
import ru.voboost.agents.AgentContractSelector;
import ru.voboost.agents.AgentDiagnostics;

/** Runtime projection of the generated keyboard ABI catalog. */
public final class KeyboardContractRuntime {
    public static final String FEATURE = "keyboard-layout";
    public static final String COMMON = "qgime-common-singleton-v1";
    public static final String LIFECYCLE = "qgime-lifecycle-switcher-v1";

    private KeyboardContractRuntime() {}

    /** A structurally selected lifecycle ABI whose runtime owner is not created yet. */
    public static final class ReadinessUnavailableException extends IllegalStateException {
        ReadinessUnavailableException(String reason) {
            super(reason);
        }
    }

    public static final class Selected implements AutoCloseable {
        public final String id;
        public final AgentContractResolvedBindings bindings;
        private final AgentContractBinding binding;

        private Selected(AgentContractBinding binding) {
            this.binding = binding;
            this.id = binding.id();
            this.bindings = binding.bindings();
        }

        public boolean revalidateSameContract() {
            return binding.revalidate().sameContract();
        }

        @Override
        public void close() {
            binding.close();
        }
    }

    /**
     * Host-test seam: wrap an already-selected binding (the production
     * path is {@link #select}; fixture suites may bind an isolated slice
     * loader through the read-only fixture executor).
     */
    public static Selected selected(AgentContractBinding binding) {
        return new Selected(binding);
    }

    public static Selected select(AgentContext context, String agentId) {
        AgentContractExecutor probe = AgentContractExecutor.create(context);
        boolean transferred = false;
        try {
            AgentContractSelection selection =
                    new AgentContractSelector().select(FEATURE, probe, KeyboardContracts.catalog());
            AgentDiagnostics.debug(
                    agentId,
                    "keyboard.contract",
                    selection.status().name(),
                    "selected",
                    selection.selectedId() == null ? "none" : selection.selectedId(),
                    "reason",
                    selection.reason());
            if (!selection.isSelected()) {
                throw new IllegalStateException("keyboard-contract-" + selection.reason());
            }
            Selected selected = new Selected(selection.bind(probe));
            transferred = true;
            return selected;
        } finally {
            if (!transferred) probe.close();
        }
    }

    /** Resolve either the singleton ABI or the lifecycle-owned switcher retained by QingganIME. */
    public static Object resolveInputModeSwitcher(Selected selected) {
        try {
            if (COMMON.equals(selected.id)) {
                Method getter = selected.bindings.method("switcher-get-instance");
                Object instance = getter.invoke(null);
                if (instance == null)
                    throw new ReadinessUnavailableException("keyboard-switcher-not-ready");
                return instance;
            }
            if (LIFECYCLE.equals(selected.id)) {
                Class<?> ime = selected.bindings.type("qinggan-ime-class");
                Field field = selected.bindings.field("ime-switcher");
                Object application = selected.bindings.method("skin-get-instance").invoke(null);
                if (application == null)
                    throw new ReadinessUnavailableException("keyboard-lifecycle-app-not-created");
                Object service = selectUniqueImeService(ime, application);
                Object instance = field.get(service);
                if (instance == null)
                    throw new ReadinessUnavailableException(
                            "keyboard-lifecycle-switcher-not-ready");
                return instance;
            }
            throw new IllegalStateException("keyboard-contract-unknown");
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("keyboard-switcher-resolution-failed", failure);
        }
    }

    static Object selectUniqueImeService(Class<?> ime, Object application)
            throws IllegalAccessException {
        IdentityHashMap<Object, Boolean> candidates = new IdentityHashMap<>();
        for (Field registry : application.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(registry.getModifiers())
                    || !List.class.isAssignableFrom(registry.getType())) continue;
            registry.setAccessible(true);
            Object raw = registry.get(application);
            if (!(raw instanceof List<?>)) continue;
            for (Object candidate : (List<?>) raw) {
                if (ime.isInstance(candidate)) candidates.put(candidate, Boolean.TRUE);
            }
        }
        if (candidates.isEmpty()) {
            throw new ReadinessUnavailableException("keyboard-lifecycle-ime-not-created");
        }
        if (candidates.size() != 1) {
            throw new IllegalStateException("keyboard-lifecycle-ime-ambiguous");
        }
        return candidates.keySet().iterator().next();
    }
}
