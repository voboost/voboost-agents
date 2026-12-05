package ru.voboost.agents.vehicle.drive.forcedev;

import java.lang.reflect.InvocationTargetException;

import ru.voboost.agents.AgentConfig;
import ru.voboost.agents.AgentContext;
import ru.voboost.agents.AgentContractBinding;
import ru.voboost.agents.AgentContractFailures;
import ru.voboost.agents.AgentDiagnostics;
import ru.voboost.agents.AgentEvents;
import ru.voboost.agents.HookHandle;
import ru.voboost.agents.HookMethod;
import ru.voboost.agents.HookParam;

/** Owned OEM user-input observation and the existing authenticated enum mutation route. */
final class VehicleDriveForcedEvIntentSession
        implements ru.voboost.agents.AgentInputObserver.Input {
    static final String OPTION = "intent";
    static final String OBSERVE = "observe";
    static final String ON = "on";
    static final String OFF = "off";
    private static final String AGENT_ID = "vehicle-drive-forced-ev";
    private static final String OPEN_EVENT = "notify_force_ev_open";

    private final AgentContext context;
    private final AgentContractBinding binding;
    private VehicleDriveForcedEvSettingsElectric electric;
    private HookHandle clickHook;
    private HookHandle publishHook;
    private HookHandle cycleHook;
    private VehicleDriveForcedEvMemory memory;
    private String confirmed;
    private String pending;
    private boolean localOff;
    private boolean closed;

    VehicleDriveForcedEvIntentSession(AgentContext context, AgentContractBinding binding) {
        this.context = context;
        this.binding = binding;
        confirmed = choice(context.config());
    }

    static String choice(AgentConfig config) {
        String value = config == null ? null : config.get(OPTION, String.class);
        if (value == null || OBSERVE.equals(value)) return OBSERVE;
        if (ON.equals(value) || OFF.equals(value)) return value;
        throw new IllegalArgumentException("forced-ev-intent-invalid");
    }

    @Override
    public void install() throws Throwable {
        if (!binding.revalidate().sameContract()) {
            throw new IllegalStateException("forced-ev-input-contract-changed");
        }
        if (binding.bindings().contains("intent-drawer-state")) {
            installDrawer();
            return;
        }
        if (binding.bindings().contains("electric-callback")) {
            electric = new VehicleDriveForcedEvSettingsElectric(context, binding);
            electric.install();
        }
        final Object state = binding.field("intent-state").get(null);
        if ("free-ui-intent-v1".equals(binding.id())) {
            memory = new VehicleDriveForcedEvMemory();
            try {
                memory.install(
                        context,
                        state,
                        new java.util.function.BooleanSupplier() {
                            @Override
                            public boolean getAsBoolean() {
                                return active();
                            }
                        },
                        new java.util.function.BooleanSupplier() {
                            @Override
                            public boolean getAsBoolean() {
                                return restoreForcedEv();
                            }
                        });
            } catch (ReflectiveOperationException | RuntimeException unavailable) {
                memory.close();
                memory = null;
                AgentDiagnostics.error(AGENT_ID, "profile.hook", "unavailable");
            }
        }
        // Free uses the verified OEM Electric constant; Dreamer's separate
        // Forced-EV switch has the source-proven boolean domain 0/1.
        final int off =
                binding.bindings().contains("intent-off-value")
                        ? binding.field("intent-off-value").getInt(null)
                        : 0;
        clickHook =
                context.hooker()
                        .hook(
                                binding.method("intent-click"),
                                new HookMethod() {
                                    @Override
                                    protected void before(HookParam parameter) {
                                        Object[] args = parameter.args();
                                        if (args.length != 3
                                                || state != args[1]
                                                || !Integer.valueOf(off).equals(args[2])) return;
                                        synchronized (VehicleDriveForcedEvIntentSession.this) {
                                            if (closed) return;
                                            if (electric != null) electric.cancelForOff();
                                            submit(OFF);
                                        }
                                    }
                                });
        if (!clickHook.installed()) throw new IllegalStateException("forced-ev-input-off-hook");
        publishHook =
                context.hooker()
                        .hook(
                                binding.method("event-publish"),
                                new HookMethod() {
                                    @Override
                                    protected void before(HookParam parameter) {
                                        Object[] args = parameter.args();
                                        if (args.length != 2 || args[1] == null) return;
                                        try {
                                            if (OPEN_EVENT.equals(
                                                    binding.method("event-type-get")
                                                            .invoke(args[1]))) {
                                                submit(ON);
                                            }
                                        } catch (Throwable failure) {
                                            if (failure instanceof InvocationTargetException
                                                    && failure.getCause() != null)
                                                failure = failure.getCause();
                                            AgentContractFailures.rethrowIfFatal(failure);
                                            AgentDiagnostics.error(
                                                    AGENT_ID, "intent.input", "event-unreadable");
                                        }
                                    }
                                });
        if (!publishHook.installed()) throw new IllegalStateException("forced-ev-input-on-hook");
    }

    private void installDrawer() throws Throwable {
        final int forced = binding.field("intent-force-value").getInt(null);
        clickHook =
                context.hooker()
                        .hook(
                                binding.method("intent-click"),
                                new HookMethod() {
                                    @Override
                                    protected void before(HookParam parameter) {
                                        Object[] args = parameter.args();
                                        // true is the switch click; false is ordinary power-mode
                                        // cycling.
                                        // The latter deliberately retains sticky user intent.
                                        if (args.length != 2
                                                || !Boolean.TRUE.equals(args[1])
                                                || args[0] == null) return;
                                        try {
                                            if (!Boolean.TRUE.equals(
                                                    binding.method("intent-drawer-family")
                                                            .invoke(null))) return;
                                            if (binding.field("intent-drawer-state").getInt(args[0])
                                                    == forced) {
                                                AgentDiagnostics.info(
                                                        AGENT_ID,
                                                        "intent.input",
                                                        "drawer-off-observed");
                                                submit(OFF);
                                            }
                                        } catch (Throwable failure) {
                                            if (failure instanceof InvocationTargetException
                                                    && failure.getCause() != null)
                                                failure = failure.getCause();
                                            AgentContractFailures.rethrowIfFatal(failure);
                                            AgentDiagnostics.error(
                                                    AGENT_ID,
                                                    "intent.input",
                                                    "drawer-state-unreadable");
                                        }
                                    }
                                });
        if (!clickHook.installed()) throw new IllegalStateException("forced-ev-drawer-off-hook");
        final Object state = binding.field("intent-state").get(null);
        cycleHook =
                context.hooker()
                        .hook(
                                binding.method("intent-cycle-write"),
                                new HookMethod() {
                                    @Override
                                    protected void before(HookParam parameter) {
                                        synchronized (VehicleDriveForcedEvIntentSession.this) {
                                            Object[] args = parameter.args();
                                            if (args.length != 3
                                                    || args[1] != state
                                                    || !Integer.valueOf(2).equals(args[2])) return;
                                            boolean rewrite = restoreForcedEv();
                                            if (rewrite) args[2] = forced;
                                            AgentDiagnostics.debug(
                                                    AGENT_ID,
                                                    "drawer.electric-command",
                                                    rewrite ? "rewritten" : "unchanged",
                                                    "savedIntent",
                                                    confirmed,
                                                    "localOff",
                                                    localOff);
                                        }
                                    }
                                });
        if (!cycleHook.installed()) throw new IllegalStateException("forced-ev-cycle-hook");
        // ON opens the OEM disclaimer in VehicleSetting. Its existing confirmed
        // notify_force_ev_open observer is the sole ON input authority.
    }

    private synchronized boolean active() {
        return !closed;
    }

    private synchronized boolean restoreForcedEv() {
        return !closed && ON.equals(confirmed) && !localOff;
    }

    private synchronized void submit(String choice) {
        if (closed) return;
        if (OFF.equals(choice)) {
            localOff = true;
            pending = null;
        }
        if (!binding.revalidate().sameContract()) return;
        String priorPending = pending;
        pending = choice;
        long request =
                AgentEvents.submitOwnedIntent(
                        AGENT_ID, "option", AGENT_ID + "/" + OPTION + ":" + choice);
        if (request < 0L) {
            pending = priorPending;
            AgentDiagnostics.error(AGENT_ID, "intent.delivery", "ownership-rejected");
            context.reportRetryableFault(
                    "vehicle-intent",
                    "forced-ev-intent-delivery-unavailable",
                    new org.json.JSONObject());
            notifyDeliveryFailure();
            return;
        }
        context.clearFault("vehicle-intent");
        AgentDiagnostics.debug(AGENT_ID, "intent.delivery", "owned-pending");
    }

    synchronized void confirmed(AgentConfig config) {
        String replacement = choice(config);
        // Unrelated configuration updates can repeat an older saved ON.
        if (ON.equals(replacement) && (!ON.equals(confirmed) || ON.equals(pending))) {
            localOff = false;
        }
        confirmed = replacement;
        if (OFF.equals(confirmed) && electric != null) electric.cancelForOff();
        if (confirmed.equals(pending)) pending = null;
    }

    static String deliveryFailure(String language) {
        return ru.voboost.ui.Lang.of(
                        "en",
                        "Forced EV: the choice could not be saved for the next start.",
                        "ru",
                        "Forced EV: не удалось сохранить выбор для следующего запуска.",
                        "zh",
                        "强制纯电模式：无法为下次启动保存选择。")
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
                    "vehicle-drive-forced-ev", "intent.notification", "unavailable");
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        if (memory != null) {
            memory.close();
            memory = null;
        }
        if (electric != null) {
            electric.close();
            electric = null;
        }
        pending = null;
        RuntimeException failure = null;
        try {
            if (clickHook != null) {
                clickHook.unhook();
                clickHook = null;
            }
        } catch (RuntimeException exception) {
            failure = exception;
        }
        try {
            if (publishHook != null) {
                publishHook.unhook();
                publishHook = null;
            }
        } catch (RuntimeException exception) {
            if (failure == null) failure = exception;
            else if (failure != exception) failure.addSuppressed(exception);
        }
        try {
            if (cycleHook != null) {
                cycleHook.unhook();
                cycleHook = null;
            }
        } catch (RuntimeException exception) {
            if (failure == null) failure = exception;
            else if (failure != exception) failure.addSuppressed(exception);
        }
        if (failure != null) throw failure;
    }
}
