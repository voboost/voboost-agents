package ru.voboost.agents.vehicle.drive.pedestrianwarning;

import java.util.ArrayList;
import java.util.List;

import org.json.JSONObject;

import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.AgentInputObserver;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Source-probed UI intent; feedback and unrelated CAN setters never become user choices. */
final class VehicleDrivePedestrianWarningIntentSession implements AgentInputObserver.Input {
    private static final String SOURCE = "vehicle-drive-pedestrian-warning";
    private final AgentContext context;
    private final AgentContractBinding binding;
    private final List<HookHandle> hooks = new ArrayList<>();
    private final ThreadLocal<Integer> clickDepth = new ThreadLocal<>();
    private boolean closed;
    private int callbacks;

    VehicleDrivePedestrianWarningIntentSession(AgentContext context, AgentContractBinding binding) {
        this.context = context;
        this.binding = binding;
    }

    static String choice(int sound) {
        if (sound == 1) return "on";
        if (sound == 2) return "off";
        return null;
    }

    @Override
    public synchronized void install() throws Throwable {
        if (closed || !binding.revalidate().sameContract())
            throw new IllegalStateException("pedestrian-input-contract-changed");
        final Object state = binding.field("intent-state").get(null);
        if (binding.bindings().contains("intent-write")) {
            installLauncher(state);
            return;
        }
        add(
                context.hooker()
                        .hook(
                                binding.method("intent-click"),
                                new HookMethod() {
                                    @Override
                                    protected void before(HookParam parameter) {
                                        Object[] args = parameter.args();
                                        if (args.length != 3
                                                || args[1] != state
                                                || !(args[2] instanceof Integer)) return;
                                        String target = choice(((Integer) args[2]).intValue());
                                        if (target == null) return;
                                        submit(target);
                                    }
                                }));
    }

    private void installLauncher(final Object state) throws Throwable {
        HookMethod setter =
                new HookMethod() {
                    @Override
                    protected void before(HookParam parameter) {
                        Integer depth = clickDepth.get();
                        Object[] args = parameter.args();
                        if (depth == null
                                || depth <= 0
                                || args.length < 3
                                || args[1] != state
                                || !(args[2] instanceof Integer)) return;
                        String target = choice(((Integer) args[2]).intValue());
                        if (target == null) return;
                        submit(target);
                    }
                };
        add(context.hooker().hook(binding.method("intent-write"), setter));
        add(context.hooker().hook(binding.method("intent-write-back"), setter));
        add(
                context.hooker()
                        .hook(
                                binding.method("intent-click"),
                                new HookMethod() {
                                    @Override
                                    protected void before(HookParam parameter) {
                                        synchronized (
                                                VehicleDrivePedestrianWarningIntentSession.this) {
                                            if (closed) {
                                                return;
                                            }
                                            Integer depth = clickDepth.get();
                                            clickDepth.set(depth == null ? 1 : depth + 1);
                                            callbacks++;
                                        }
                                    }

                                    @Override
                                    protected void after(HookParam parameter) {
                                        synchronized (
                                                VehicleDrivePedestrianWarningIntentSession.this) {
                                            Integer depth = clickDepth.get();
                                            if (depth == null) return;
                                            if (depth <= 1) clickDepth.remove();
                                            else clickDepth.set(depth - 1);
                                            callbacks--;
                                            if (closed && callbacks == 0) {
                                                try {
                                                    close();
                                                } catch (RuntimeException failure) {
                                                    ru.voboost.agents.AgentDiagnostics.error(
                                                            SOURCE,
                                                            "intent.cleanup",
                                                            "hook-cleanup-pending");
                                                }
                                            }
                                        }
                                    }
                                }));
    }

    private void add(HookHandle hook) {
        hooks.add(hook);
        if (!hook.installed()) throw new IllegalStateException("pedestrian-input-hook-unavailable");
    }

    private synchronized void submit(String choice) {
        if (closed || !binding.revalidate().sameContract()) return;
        long request =
                AgentEvents.submitOwnedIntent(SOURCE, "option", SOURCE + "/intent:" + choice);
        if (request < 0) {
            context.reportRetryableFault(
                    "vehicle-intent", "pedestrian-intent-delivery-unavailable", new JSONObject());
            notifyDeliveryFailure();
        } else {
            context.clearFault("vehicle-intent");
        }
    }

    static String deliveryFailure(String language) {
        return ru.voboost.ui.Lang.of(
                        "en",
                        "Pedestrian warning: the choice could not be saved for the next start.",
                        "ru",
                        "Звук предупреждения пешеходов: не удалось сохранить выбор для следующего"
                                + " запуска.",
                        "zh",
                        "行人提示音：无法为下次启动保存选择。")
                .resolve(language);
    }

    private void notifyDeliveryFailure() {
        try {
            ru.voboost.ui.Events.get()
                    .emit(
                            "ui-qinggan",
                            "toast",
                            deliveryFailure(java.util.Locale.getDefault().getLanguage()));
        } catch (Throwable failure) {
            ru.voboost.agents.AgentContractFailures.rethrowIfFatal(failure);
            ru.voboost.agents.AgentDiagnostics.error(
                    "vehicle-drive-pedestrian-warning", "intent.notification", "unavailable");
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        RuntimeException failure = null;
        for (int index = hooks.size() - 1; index >= 0; --index) {
            // The click hook is installed last. Existing callbacks retain both setter guards.
            if (callbacks > 0 && index < 2) continue;
            try {
                hooks.get(index).unhook();
                hooks.remove(index);
            } catch (RuntimeException error) {
                if (failure == null) failure = error;
                else failure.addSuppressed(error);
            }
        }
        if (callbacks > 0) {
            IllegalStateException pending =
                    new IllegalStateException("pedestrian-input-callback-cleanup-pending");
            if (failure != null) pending.addSuppressed(failure);
            throw pending;
        }
        if (failure != null) throw failure;
    }
}
