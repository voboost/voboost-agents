package ru.voboost.agents.launcher.apps;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractRevalidation;

/** Exact OEM handles resolved once from the selected authored contract. */
public final class LauncherAppsCapabilities {
    private final AgentContractBinding binding;

    LauncherAppsCapabilities(AgentContractBinding binding) {
        if (binding == null) throw new IllegalArgumentException("launcher-binding-required");
        this.binding = binding;
    }

    public boolean secondaryGrid() {
        return true;
    }

    public boolean nxp() {
        return LauncherAppsContractSelector.NXP.equals(binding.id());
    }

    public String contractId() {
        return binding.id();
    }

    public String family() {
        return nxp() ? "nxp-grid+secondary" : "base-grid+secondary";
    }

    public Method method(String key) {
        return binding.method(key);
    }

    public Field field(String key) {
        return binding.field(key);
    }

    public Constructor<?> constructor(String key) {
        return binding.constructor(key);
    }

    void requireCurrentContract() {
        AgentContractRevalidation revalidation = binding.revalidate();
        if (!revalidation.sameContract()) {
            throw new IllegalStateException(
                    "launcher-contract-changed:"
                            + revalidation.status()
                            + ":"
                            + revalidation.reason());
        }
    }

    void close() {
        binding.close();
    }
}
