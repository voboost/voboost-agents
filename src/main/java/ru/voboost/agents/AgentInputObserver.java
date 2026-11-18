package ru.voboost.agents;

import org.json.JSONObject;

/** Bounded lifecycle for OEM input hooks; vehicle control belongs to the native daemon. */
public abstract class AgentInputObserver implements AgentAsync {
    private final String source;
    private AgentContext context;
    private AgentReadinessCallback callback;
    private AgentScheduler.Task task;
    private AgentContractExecutor executor;
    private AgentContractBinding binding;
    private Input input;
    private boolean ready;
    private String failure;
    private long epoch;

    protected AgentInputObserver(String source) {
        this.source = source;
    }

    protected abstract AgentContractCatalog catalog();

    public interface Input extends AutoCloseable {
        void install() throws Throwable;

        default String role() {
            return "input-observer";
        }
    }

    protected abstract Input createInput(AgentContext context, AgentContractBinding binding)
            throws Throwable;

    protected void updateInput(AgentConfig config) {}

    protected boolean nativeControlAvailable(AgentContext context) {
        return true;
    }

    protected String unavailableMessage(String language) {
        return ru.voboost.ui.Lang.of(
                        "en", "The vehicle controls are unavailable. Reopen the vehicle settings.",
                        "ru",
                                "Органы управления машины недоступны. Откройте настройки машины"
                                        + " заново.",
                        "zh", "车辆控制不可用，请重新打开车辆设置。")
                .resolve(language);
    }

    @Override
    public final synchronized AgentStartHandle startAsync(
            AgentContext replacement, long generation, AgentReadinessCallback readiness) {
        if (replacement == null || readiness == null || generation < 0)
            throw new IllegalArgumentException("input-observer-start-invalid");
        if (context != null || binding != null || executor != null || input != null)
            throw new IllegalStateException("input-observer-already-started");
        context = replacement;
        callback = readiness;
        ready = false;
        failure = null;
        final long owner = ++epoch;
        replacement
                .scheduler()
                .retry(
                        new AgentScheduler.RetryPolicy(25, 200),
                        new AgentScheduler.RetryStep() {
                            @Override
                            public AgentScheduler.Decision step() throws Throwable {
                                return activate(owner);
                            }
                        },
                        new AgentScheduler.TaskRegistration() {
                            @Override
                            public void registered(AgentScheduler.Task registered) {
                                synchronized (AgentInputObserver.this) {
                                    task = registered;
                                    if (context == null) registered.cancel();
                                }
                            }
                        },
                        new AgentScheduler.RetryCompletion() {
                            @Override
                            public void completed(
                                    AgentScheduler.Task completed,
                                    AgentScheduler.CompletionReason reason) {
                                finish(owner, completed, reason);
                            }
                        });
        return new AgentStartHandle() {
            @Override
            public void cancel() {
                stopIfCurrent(owner);
            }
        };
    }

    private synchronized AgentScheduler.Decision activate(long owner) throws Throwable {
        if (context == null || epoch != owner) return AgentScheduler.Decision.STOP;
        try {
            if (!nativeControlAvailable(context)) {
                failure = "native-controller-unavailable";
                return AgentScheduler.Decision.STOP;
            }
            executor = AgentContractExecutor.create(context);
            AgentContractSelection selected =
                    new AgentContractSelector().select(source, executor, catalog());
            if (!selected.isSelected()) {
                failure = selected.reason();
                closeResources();
                return selected.status() == AgentContractSelection.Status.PENDING
                        ? AgentScheduler.Decision.RETRY
                        : AgentScheduler.Decision.STOP;
            }
            binding = selected.bind(executor);
            input = createInput(context, binding);
            input.install();
            ready = true;
            callback.ready(details(input.role()));
            return AgentScheduler.Decision.STOP;
        } catch (Throwable error) {
            ready = false;
            failure = "input-observer-install-failed";
            Throwable primary = error;
            try {
                closeResources();
            } catch (Throwable cleanup) {
                if (cleanup != primary) {
                    if (AgentContractFailures.isFatal(cleanup)
                            && !AgentContractFailures.isFatal(primary)) {
                        cleanup.addSuppressed(primary);
                        primary = cleanup;
                    } else {
                        primary.addSuppressed(cleanup);
                    }
                }
            }
            AgentContractFailures.rethrowIfFatal(primary);
            AgentDiagnostics.error(source, "input.install", failure);
            return AgentScheduler.Decision.STOP;
        }
    }

    private synchronized void finish(
            long owner, AgentScheduler.Task completed, AgentScheduler.CompletionReason reason) {
        if (epoch != owner || task != completed) return;
        task = null;
        if (context == null || ready || reason == AgentScheduler.CompletionReason.CANCELLED) return;
        String message = failure == null ? "input-observer-unavailable" : failure;
        callback.failed(message, details(message));
    }

    private JSONObject details(String reason) {
        JSONObject details = new JSONObject();
        try {
            details.put("role", input == null ? "input-observer" : input.role());
            details.put("controller", "native");
            details.put("reason", reason);
            if (!"input-observer".equals(reason) && !"command-transport".equals(reason))
                details.put(
                        "message", unavailableMessage(java.util.Locale.getDefault().getLanguage()));
        } catch (org.json.JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        return details;
    }

    @Override
    public final synchronized void onConfigChanged(AgentConfig config) {
        if (context != null) updateInput(config);
    }

    @Override
    public final AgentStopMode stopMode() {
        return AgentStopMode.IN_PLACE;
    }

    private synchronized void stopIfCurrent(long owner) {
        if (epoch == owner) stop();
    }

    @Override
    public final synchronized void stop() {
        ++epoch;
        context = null;
        callback = null;
        ready = false;
        if (task != null) {
            task.cancel();
            task = null;
        }
        try {
            closeResources();
        } catch (Exception failure) {
            throw new IllegalStateException("input-observer-cleanup-pending", failure);
        }
    }

    private void closeResources() throws Exception {
        if (input != null) {
            input.close();
            input = null;
        }
        if (binding != null) {
            binding.close();
            binding = null;
            executor = null;
        } else if (executor != null) {
            executor.close();
            executor = null;
        }
    }
}
