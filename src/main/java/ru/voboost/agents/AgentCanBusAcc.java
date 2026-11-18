package ru.voboost.agents;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.IdentityHashMap;
import java.util.Map;

/** OEM ACC observation, independent of CAN transport and vehicle switch values. */
public final class AgentCanBusAcc implements AutoCloseable {
    public static final int OFF = 0;
    public static final int ON = 2;
    public static final int UNKNOWN = -1;

    public static final class Sample {
        public final int value;
        public final long offGeneration;

        public Sample(int value, long offGeneration) {
            this.value = value;
            this.offGeneration = offGeneration;
        }
    }

    private static final Map<Method, Dispatch> DISPATCHES = new java.util.HashMap<>();

    private static final class Dispatch {
        final Map<Object, AgentCanBusAcc> listeners = new IdentityHashMap<>();
        HookHandle hook;
    }

    private final String owner;
    private final Object manager;
    private final Object listener;
    private final Method getter;
    private final Method unregister;
    private final Method callback;
    private int value = UNKNOWN;
    private long offGeneration;
    private long observation;
    private boolean closed;
    private boolean registered;

    private AgentCanBusAcc(
            String owner, Object manager, Object listener, AgentContractBinding binding) {
        this.owner = owner;
        this.manager = manager;
        this.listener = listener;
        getter = binding.method("acc-get");
        unregister = binding.method("listener-unregister");
        callback = binding.method("acc-callback");
    }

    public static AgentCanBusAcc open(AgentContext context, AgentContractBinding binding)
            throws Throwable {
        Object manager = invoke(binding.method("manager-factory"), null);
        if (manager == null) throw new IllegalStateException("canbus-acc-manager-unavailable");
        Object listener = binding.constructor("listener-constructor").newInstance();
        final AgentCanBusAcc session =
                new AgentCanBusAcc(context.agentId(), manager, listener, binding);
        synchronized (DISPATCHES) {
            Dispatch dispatch = DISPATCHES.get(session.callback);
            if (dispatch == null) {
                dispatch = new Dispatch();
                final Dispatch owned = dispatch;
                dispatch.hook =
                        context.hooker()
                                .hook(
                                        session.callback,
                                        new HookMethod() {
                                            @Override
                                            protected void before(HookParam parameter) {
                                                AgentCanBusAcc target;
                                                synchronized (DISPATCHES) {
                                                    target = owned.listeners.get(parameter.thiz());
                                                }
                                                Object[] arguments = parameter.args();
                                                if (target != null
                                                        && arguments.length == 2
                                                        && arguments[1] instanceof Integer) {
                                                    target.observe(
                                                            ((Integer) arguments[1]).intValue(),
                                                            "callback");
                                                }
                                            }
                                        });
                if (!dispatch.hook.installed()) {
                    throw new IllegalStateException("canbus-acc-callback-unavailable");
                }
                DISPATCHES.put(session.callback, dispatch);
            }
            dispatch.listeners.put(listener, session);
        }
        try {
            invoke(binding.method("listener-register"), manager, listener);
            session.registered = true;
            session.sample();
            AgentDiagnostics.debug(
                    session.owner,
                    "acc.listener",
                    "registered",
                    "callback",
                    session.callback.getDeclaringClass().getName() + ".onAccStateChanged(I)V");
            return session;
        } catch (Throwable failure) {
            session.close();
            throw failure;
        }
    }

    /** A callback delivered during the getter wins over that older getter result. */
    public Sample sample() throws Throwable {
        long before;
        synchronized (this) {
            if (closed) return new Sample(UNKNOWN, offGeneration);
            before = observation;
        }
        int current = ((Integer) invoke(getter, manager)).intValue();
        synchronized (this) {
            if (!closed && before == observation) observe(current, "getter");
            return new Sample(closed ? UNKNOWN : value, offGeneration);
        }
    }

    private synchronized void observe(int current, String source) {
        if (closed) return;
        observation++;
        int next = current == OFF || current == ON ? current : UNKNOWN;
        if (next == OFF && value != OFF) offGeneration++;
        if (next != value || "callback".equals(source)) {
            AgentDiagnostics.debug(
                    owner,
                    "acc.observe",
                    next != value ? "changed" : "unchanged",
                    "source",
                    source,
                    "value",
                    next,
                    "off_generation",
                    offGeneration);
        }
        value = next;
    }

    @Override
    public void close() {
        synchronized (this) {
            closed = true;
        }
        if (registered) {
            try {
                invoke(unregister, manager, listener);
                registered = false;
                AgentDiagnostics.debug(
                        owner,
                        "acc.listener",
                        "unregistered",
                        "callback",
                        callback.getDeclaringClass().getName() + ".onAccStateChanged(I)V");
            } catch (Throwable failure) {
                throw new IllegalStateException("canbus-acc-unregister-failed", failure);
            }
        }
        synchronized (DISPATCHES) {
            Dispatch dispatch = DISPATCHES.get(callback);
            if (dispatch == null) return;
            dispatch.listeners.remove(listener);
            if (dispatch.listeners.isEmpty()) {
                dispatch.hook.unhook();
                DISPATCHES.remove(callback);
            }
        }
    }

    private static Object invoke(Method method, Object receiver, Object... arguments)
            throws Throwable {
        try {
            return method.invoke(receiver, arguments);
        } catch (InvocationTargetException failure) {
            throw failure.getCause() == null ? failure : failure.getCause();
        }
    }
}
