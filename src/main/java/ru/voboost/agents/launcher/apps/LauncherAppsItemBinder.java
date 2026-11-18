package ru.voboost.agents.launcher.apps;

import ru.voboost.agents.*;
import ru.voboost.agents.AgentDiagnostics;

/** Full managed before-binding contract for registered installed beans. */
public final class LauncherAppsItemBinder {
    private static final String AGENT_ID = "launcher-apps";

    public enum Result {
        PASS_THROUGH,
        BOUND,
        FAILED
    }

    public interface MetadataProvider {
        Object icon(LauncherAppsInstalledAppDescriptor descriptor) throws Throwable;
    }

    public interface BindingTarget {
        void resetRecycledState();

        void setLabel(String label);

        void setIcon(Object icon);

        void setItemTag(Object bean);

        void show();

        void hide();
    }

    public interface FailureListener {
        void onBinderMetadataFailure(String packageName);

        default void onBindingFailure(String packageName, String stage, Throwable failure) {
            onBinderMetadataFailure(packageName);
        }

        default void onStaleBinding(String packageName) {
            onBinderMetadataFailure(packageName);
        }
    }

    private final LauncherAppsItemRegistry registry;
    private final FailureListener failureListener;
    private final LauncherAppsFirstBindEvidence evidence;

    public LauncherAppsItemBinder(
            LauncherAppsItemRegistry registry, FailureListener failureListener) {
        this(registry, failureListener, new LauncherAppsFirstBindEvidence());
    }

    LauncherAppsItemBinder(
            LauncherAppsItemRegistry registry,
            FailureListener failureListener,
            LauncherAppsFirstBindEvidence evidence) {
        if (registry == null || failureListener == null || evidence == null) {
            throw new IllegalArgumentException("item-binder-input-required");
        }
        this.registry = registry;
        this.failureListener = failureListener;
        this.evidence = evidence;
    }

    public Result bind(
            Object bean,
            long currentGeneration,
            BindingTarget target,
            MetadataProvider metadataProvider) {
        LauncherAppsItemRegistry.Registration registration = registry.find(bean);
        if (registration == null) {
            AgentDiagnostics.debug(AGENT_ID, "item.bind", "passed-through-unmanaged-item");
            return Result.PASS_THROUGH;
        }
        if (registration.generation() != currentGeneration) {
            // A synthetic bean has no OEM resource ID; it must never fall through.
            if (target == null) throw new IllegalArgumentException("stale-binding-target-required");
            target.hide();
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "item.bind",
                    "deferred-stale-managed-item",
                    "package_name",
                    registration.descriptor().packageName(),
                    "registered_generation",
                    registration.generation(),
                    "generation",
                    currentGeneration);
            failureListener.onStaleBinding(registration.descriptor().packageName());
            return Result.FAILED;
        }
        LauncherAppsInstalledAppDescriptor descriptor = registration.descriptor();
        boolean first =
                evidence.claim(
                        descriptor.packageName(), registration.screenId(), currentGeneration);
        if (target == null || metadataProvider == null) {
            if (first)
                evidence.report(
                        descriptor.packageName(),
                        registration.screenId(),
                        currentGeneration,
                        "failed");
            throw new IllegalArgumentException("binding-target-required");
        }
        String stage = "metadata";
        try {
            Object icon = metadataProvider.icon(descriptor);
            if (icon == null) throw new IllegalStateException("missing-application-icon");
            stage = "reset";
            target.resetRecycledState();
            stage = "label";
            target.setLabel(descriptor.label());
            stage = "icon";
            target.setIcon(icon);
            stage = "tag";
            target.setItemTag(bean);
            stage = "show";
            target.show();
            if (first)
                evidence.report(
                        descriptor.packageName(),
                        registration.screenId(),
                        currentGeneration,
                        "bound");
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "item.bind",
                    "bound",
                    "package_name",
                    descriptor.packageName(),
                    "generation",
                    currentGeneration,
                    "screen",
                    registration.screenId());
            return Result.BOUND;
        } catch (Throwable failure) {
            Throwable cleanupFailure = null;
            try {
                target.hide();
            } catch (Throwable hideFailure) {
                cleanupFailure = hideFailure;
                AgentDiagnostics.error(
                        AGENT_ID,
                        "item.hide",
                        "failed-after-bind-error",
                        "package_name",
                        descriptor.packageName(),
                        "error_type",
                        AgentDiagnostics.failureClass(hideFailure),
                        "error_message",
                        AgentDiagnostics.failureMessage(hideFailure),
                        "stack",
                        AgentDiagnostics.failureStack(hideFailure));
            }
            if (first)
                evidence.report(
                        descriptor.packageName(),
                        registration.screenId(),
                        currentGeneration,
                        "failed");
            rethrowFatalAfterHide(failure, cleanupFailure);
            AgentDiagnostics.error(
                    AGENT_ID,
                    "item.bind",
                    "failed",
                    "package_name",
                    descriptor.packageName(),
                    "generation",
                    currentGeneration,
                    "screen",
                    registration.screenId(),
                    "stage",
                    stage,
                    "error_type",
                    AgentDiagnostics.failureClass(failure),
                    "error_message",
                    AgentDiagnostics.failureMessage(failure),
                    "stack",
                    AgentDiagnostics.failureStack(failure));
            failureListener.onBindingFailure(descriptor.packageName(), stage, failure);
            return Result.FAILED;
        }
    }

    private static void rethrowFatalAfterHide(Throwable failure, Throwable cleanupFailure) {
        if (isFatal(failure)) {
            if (cleanupFailure != null && cleanupFailure != failure) {
                failure.addSuppressed(cleanupFailure);
            }
            AgentContractFailures.rethrowIfFatal(failure);
        }
        if (isFatal(cleanupFailure)) {
            if (failure != cleanupFailure) cleanupFailure.addSuppressed(failure);
            AgentContractFailures.rethrowIfFatal(cleanupFailure);
        }
    }

    private static boolean isFatal(Throwable failure) {
        return failure instanceof VirtualMachineError || failure instanceof ThreadDeath;
    }
}
