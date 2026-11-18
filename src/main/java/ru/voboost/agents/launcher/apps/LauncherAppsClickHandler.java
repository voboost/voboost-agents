package ru.voboost.agents.launcher.apps;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentDiagnostics;

/** Identity-gated screen-aware installed-package click handling. */
public final class LauncherAppsClickHandler {
    private static final String AGENT_ID = "launcher-apps";

    public interface LaunchIntentResolver {
        Object resolve(LauncherAppsInstalledAppDescriptor descriptor) throws Throwable;
    }

    public interface LauncherInvoker {
        void start(Object context, Object intent, int screenId) throws Throwable;
    }

    public interface ReconcileRequester {
        void requestPackageReconcile(String packageName);
    }

    private final LauncherAppsItemRegistry registry;
    private final LaunchIntentResolver intentResolver;
    private final LauncherInvoker launcherInvoker;
    private final ReconcileRequester reconcileRequester;

    public LauncherAppsClickHandler(
            LauncherAppsItemRegistry registry,
            LaunchIntentResolver intentResolver,
            LauncherInvoker launcherInvoker,
            ReconcileRequester reconcileRequester) {
        if (registry == null
                || intentResolver == null
                || launcherInvoker == null
                || reconcileRequester == null) {
            throw new IllegalArgumentException("click-handler-input-required");
        }
        this.registry = registry;
        this.intentResolver = intentResolver;
        this.launcherInvoker = launcherInvoker;
        this.reconcileRequester = reconcileRequester;
    }

    /** @return true when the OEM click must be short-circuited. */
    public boolean handle(Object bean, long currentGeneration, Object context, int screenId) {
        LauncherAppsItemRegistry.Registration registration = registry.find(bean);
        if (registration == null) {
            AgentDiagnostics.debug(AGENT_ID, "app.launch", "passed-through-unmanaged-item");
            return false;
        }
        if (registration.generation() != currentGeneration) {
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "app.launch",
                    "passed-through-stale-item",
                    "item_generation",
                    registration.generation(),
                    "current_generation",
                    currentGeneration);
            return false;
        }
        LauncherAppsInstalledAppDescriptor descriptor = registration.descriptor();
        try {
            Object intent = intentResolver.resolve(descriptor);
            if (intent == null) {
                AgentDiagnostics.debug(
                        AGENT_ID,
                        "app.launch",
                        "intent-unavailable",
                        "package_name",
                        descriptor.packageName());
                reconcileRequester.requestPackageReconcile(descriptor.packageName());
                return true;
            }
            launcherInvoker.start(context, intent, screenId);
            AgentDiagnostics.info(
                    AGENT_ID,
                    "app.launch",
                    "started",
                    "package_name",
                    descriptor.packageName(),
                    "screen_id",
                    screenId);
            return true;
        } catch (Throwable failure) {
            AgentContractFailures.rethrowIfFatal(failure);
            AgentDiagnostics.error(
                    AGENT_ID,
                    "app.launch",
                    "failed",
                    "package_name",
                    descriptor.packageName(),
                    "screen_id",
                    screenId,
                    "error_type",
                    AgentDiagnostics.failureClass(failure),
                    "error_message",
                    AgentDiagnostics.failureMessage(failure),
                    "stack",
                    AgentDiagnostics.failureStack(failure));
            reconcileRequester.requestPackageReconcile(descriptor.packageName());
            return true;
        }
    }
}
