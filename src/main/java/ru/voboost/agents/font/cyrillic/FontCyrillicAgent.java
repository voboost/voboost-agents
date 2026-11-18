package ru.voboost.agents.font.cyrillic;

import ru.voboost.agents.Agent;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractCatalog;
import ru.voboost.agents.AgentContractExecutor;
import ru.voboost.agents.AgentContractFailures;
import ru.voboost.agents.AgentContractRevalidation;
import ru.voboost.agents.AgentContractSelection;
import ru.voboost.agents.AgentContractSelector;
import ru.voboost.agents.AgentDiagnostics;

/** Exact in-memory semibold remediation in every accepted OEM UI process. */
public final class FontCyrillicAgent implements Agent {
    static final String AGENT_ID = "font-cyrillic";
    private final ContractExecutorFactory contractExecutorFactory;
    private AgentContractBinding binding;
    private AgentContractBinding optionalOemBinding;
    private AgentContractExecutor optionalOemExecutor;
    private FontCyrillicPaintObserver paintObserver;

    interface ContractExecutorFactory {
        AgentContractExecutor create(AgentContext context);
    }

    public FontCyrillicAgent() {
        this(
                new ContractExecutorFactory() {
                    @Override
                    public AgentContractExecutor create(AgentContext context) {
                        return AgentContractExecutor.create(context);
                    }
                });
    }

    FontCyrillicAgent(ContractExecutorFactory contractExecutorFactory) {
        if (contractExecutorFactory == null) {
            throw new IllegalArgumentException("font-cyrillic-executor-factory-required");
        }
        this.contractExecutorFactory = contractExecutorFactory;
    }

    @Override
    public void start(AgentContext context) {
        AgentDiagnostics.debug(AGENT_ID, "agent.start", "requested");
        AgentContractExecutor executor = contractExecutorFactory.create(context);
        try {
            AgentContractCatalog catalog = FontCyrillicContracts.catalog();
            AgentContractSelection selection =
                    new AgentContractSelector().select(AGENT_ID, executor, catalog);
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "agent.contract",
                    selection.status().name(),
                    "reason",
                    selection.reason(),
                    "selected",
                    selection.selectedId() == null ? "none" : selection.selectedId());
            if (!selection.isSelected()) {
                throw new IllegalStateException("font-cyrillic-" + selection.reason());
            }
            binding = selection.bind(executor);
            AgentContractRevalidation revalidation = binding.revalidate();
            AgentDiagnostics.debug(
                    AGENT_ID,
                    "agent.contract.revalidate",
                    revalidation.status().name(),
                    "reason",
                    revalidation.reason(),
                    "selected",
                    revalidation.selectedId() == null ? "none" : revalidation.selectedId(),
                    "same_contract",
                    revalidation.sameContract());
            if (!revalidation.sameContract()) {
                throw new IllegalStateException(
                        "font-cyrillic-contract-drift:" + revalidation.reason());
            }
            java.lang.reflect.Method optionalOemGetter = selectOptionalOemGetter(context);
            FontCyrillicSemiboldFix.start(
                    context,
                    binding.method("resources-get-font"),
                    binding.method("typed-array-get-font"),
                    binding.method("typed-array-get-resource-id"),
                    binding.method("typed-array-get-resources"),
                    binding.method("assets-create-font"),
                    optionalOemGetter,
                    FontCyrillicTypefaceFactory.resolve(context.targetClassLoader()));
            if (!FontCyrillicSemiboldFix.installed()) {
                throw new IllegalStateException("OEM semibold capability hook unavailable");
            }
            paintObserver = FontCyrillicPaintObserver.start(context);
        } catch (Throwable failure) {
            try {
                closeBindings(executor);
            } catch (Throwable cleanup) {
                AgentContractFailures.rethrowIfFatal(cleanup);
                failure.addSuppressed(cleanup);
            }
            AgentContractFailures.rethrowIfFatal(failure);
            logFailure("agent.start", "capability-unavailable", failure);
            if (failure instanceof RuntimeException) throw (RuntimeException) failure;
            throw new IllegalStateException("font-cyrillic-start-failed", failure);
        }
        AgentDiagnostics.info(AGENT_ID, "agent.start", "initialized");
    }

    @Override
    public void stop() {
        AgentDiagnostics.debug(
                AGENT_ID,
                "agent.stop",
                "requested",
                "hook_installed",
                FontCyrillicSemiboldFix.installed());
        RuntimeException failure = null;
        if (paintObserver != null) {
            paintObserver.stop();
            paintObserver = null;
        }
        try {
            FontCyrillicSemiboldFix.stop();
        } catch (RuntimeException cleanup) {
            logCleanupFailure("stop", "semibold-hook", cleanup);
            failure = cleanup;
        }
        if (optionalOemBinding != null) {
            try {
                optionalOemBinding.close();
                optionalOemBinding = null;
            } catch (RuntimeException cleanup) {
                logCleanupFailure("stop", "optional-binding", cleanup);
                if (failure == null) failure = cleanup;
                else failure.addSuppressed(cleanup);
            }
        }
        if (optionalOemBinding == null && optionalOemExecutor != null) {
            try {
                optionalOemExecutor.close();
                optionalOemExecutor = null;
            } catch (RuntimeException cleanup) {
                logCleanupFailure("stop", "optional-executor", cleanup);
                if (failure == null) failure = cleanup;
                else failure.addSuppressed(cleanup);
            }
        }
        if (binding != null) {
            try {
                binding.close();
                binding = null;
            } catch (RuntimeException cleanup) {
                logCleanupFailure("stop", "primary-binding", cleanup);
                if (failure == null) failure = cleanup;
                else failure.addSuppressed(cleanup);
            }
        }
        AgentDiagnostics.info(AGENT_ID, "agent.stop", "stopped");
        if (failure != null) throw failure;
    }

    java.lang.reflect.Method selectOptionalOemGetter(AgentContext context) {
        if (optionalOemBinding != null || optionalOemExecutor != null) {
            throw new IllegalStateException("font-cyrillic-optional-contract-already-owned");
        }
        optionalOemExecutor = contractExecutorFactory.create(context);
        AgentContractCatalog optionalCatalog = FontCyrillicOptionalOemContracts.catalog();
        AgentContractSelection optional =
                new AgentContractSelector()
                        .select(optionalCatalog.feature(), optionalOemExecutor, optionalCatalog);
        AgentDiagnostics.debug(
                AGENT_ID,
                "agent.contract.optional",
                optional.status().name(),
                "reason",
                optional.reason(),
                "selected",
                optional.selectedId() == null ? "none" : optional.selectedId());
        if (!optional.isSelected()) {
            closeOptionalOemExecutor();
            return null;
        }
        AgentContractBinding selected = optional.bind(optionalOemExecutor);
        optionalOemBinding = selected;
        optionalOemExecutor = null;
        AgentContractRevalidation current = optionalOemBinding.revalidate();
        if (!current.sameContract()) {
            optionalOemBinding.close();
            optionalOemBinding = null;
            AgentDiagnostics.debug(
                    AGENT_ID, "agent.contract.optional", "drifted", "reason", current.reason());
            return null;
        }
        return optionalOemBinding.method("oem-typeface-getter");
    }

    private void closeOptionalOemExecutor() {
        AgentContractExecutor executor = optionalOemExecutor;
        if (executor == null) return;
        executor.close();
        optionalOemExecutor = null;
    }

    private void closeBindings(AgentContractExecutor primaryExecutor) {
        RuntimeException failure = null;
        if (optionalOemBinding != null) {
            try {
                optionalOemBinding.close();
                optionalOemBinding = null;
            } catch (RuntimeException cleanup) {
                logCleanupFailure("rollback", "optional-binding", cleanup);
                failure = cleanup;
            }
        }
        if (optionalOemBinding == null && optionalOemExecutor != null) {
            try {
                closeOptionalOemExecutor();
            } catch (RuntimeException cleanup) {
                logCleanupFailure("rollback", "optional-executor", cleanup);
                if (failure == null) failure = cleanup;
                else failure.addSuppressed(cleanup);
            }
        }
        if (binding != null) {
            try {
                binding.close();
                binding = null;
            } catch (RuntimeException cleanup) {
                logCleanupFailure("rollback", "primary-binding", cleanup);
                if (failure == null) failure = cleanup;
                else failure.addSuppressed(cleanup);
            }
        } else {
            try {
                primaryExecutor.close();
            } catch (RuntimeException cleanup) {
                logCleanupFailure("rollback", "primary-executor", cleanup);
                if (failure == null) failure = cleanup;
                else failure.addSuppressed(cleanup);
            }
        }
        if (failure != null) throw failure;
    }

    private static void logCleanupFailure(String phase, String resource, Throwable failure) {
        AgentDiagnostics.error(
                AGENT_ID,
                "resource.cleanup",
                "failed",
                "phase",
                phase,
                "resource",
                resource,
                "error_type",
                AgentDiagnostics.failureClass(failure),
                "error_message",
                AgentDiagnostics.failureMessage(failure),
                "stack",
                AgentDiagnostics.failureStack(failure));
    }

    private static void logFailure(String event, String outcome, Throwable failure) {

        AgentDiagnostics.error(
                AGENT_ID,
                event,
                outcome,
                "error_type",
                AgentDiagnostics.failureClass(failure),
                "error_message",
                AgentDiagnostics.failureMessage(failure),
                "stack",
                AgentDiagnostics.failureStack(failure));
    }
}
