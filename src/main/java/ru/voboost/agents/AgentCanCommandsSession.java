package ru.voboost.agents;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;

/** Executes daemon commands through the existing OEM component without intercepting OEM calls. */
public final class AgentCanCommandsSession implements AgentInputObserver.Input {
    @Override
    public String role() {
        return "command-transport";
    }

    public static final class State {
        final String binding;
        final int[] values;

        public State(String binding, int... values) {
            if (binding == null || binding.isEmpty() || values == null || values.length == 0)
                throw new IllegalArgumentException("can-command-state-invalid");
            for (int value : values)
                if (value < 0 || value > 255)
                    throw new IllegalArgumentException("can-command-state-value-invalid");
            this.binding = binding;
            this.values = values.clone();
        }

        boolean allows(int value) {
            for (int candidate : values) if (candidate == value) return true;
            return false;
        }
    }

    static final class Observation {
        final int acc, value;
        final String state;
        final long sampledBootMs;

        Observation(int acc, String state, int value, long sampledBootMs) {
            this.acc = acc;
            this.state = state;
            this.value = value;
            this.sampledBootMs = sampledBootMs;
        }
    }

    interface Target {
        Object current() throws Throwable;

        Observation observe(Object component) throws Throwable;

        boolean valid(Object component, AgentCanCommands.Identity identity) throws Throwable;

        void invoke(Object component, AgentCanCommands.Identity identity) throws Throwable;
    }

    interface Worker {
        AgentScheduler.Task start(Runnable work);
    }

    interface Diagnostics {
        void failure(String reason, Throwable failure);

        void healthy();
    }

    private final String source;
    private final int pid;
    private final Target target;
    private final Worker worker;
    private final Diagnostics diagnostics;
    private final AgentCanCommands.Channel channel;
    private final Object lock = new Object();
    private AgentScheduler.Task task;
    private volatile boolean closed;
    private boolean installed, executing, registered;
    private Object component;
    private long epoch, readyAttempt, observationAttempt;
    private String ownerSession, bootId, lastFailure, handledGrant;
    private AgentCanCommands.Identity active;
    private AgentCanCommands.Result terminal;
    // P11: bounded probes of the command-transport session.
    private long readyLoggedEpoch;
    private final AgentProbeCadence absentProbe = new AgentProbeCadence(1, 2_000_000_000L);

    public AgentCanCommandsSession(
            final AgentContext context,
            final AgentContractBinding binding,
            Map<String, State> states) {
        this(
                context.agentId(),
                android.os.Process.myPid(),
                new BoundTarget(context.agentId(), context.scheduler(), binding, states),
                new Worker() {
                    @Override
                    public AgentScheduler.Task start(Runnable work) {
                        return context.scheduler().submit(work);
                    }
                },
                AgentCanCommands.channel(),
                new Diagnostics() {
                    @Override
                    public void failure(String reason, Throwable failure) {
                        AgentDiagnostics.error(
                                context.agentId(),
                                "can-command",
                                reason,
                                "exception",
                                AgentDiagnostics.failureClass(failure));
                        context.reportRetryableFault(
                                "can-command-transport", reason, new JSONObject());
                    }

                    @Override
                    public void healthy() {
                        context.clearFault("can-command-transport");
                    }
                });
    }

    AgentCanCommandsSession(
            String source,
            int pid,
            Target target,
            Worker worker,
            AgentCanCommands.Channel channel,
            Diagnostics diagnostics) {
        if (source == null
                || !source.matches("[a-z0-9][a-z0-9-]{0,95}")
                || pid <= 1
                || target == null
                || worker == null
                || channel == null
                || diagnostics == null)
            throw new IllegalArgumentException("can-command-session-invalid");
        this.source = source;
        this.pid = pid;
        this.target = target;
        this.worker = worker;
        this.channel = channel;
        this.diagnostics = diagnostics;
    }

    @Override
    public void install() {
        synchronized (lock) {
            if (closed || installed)
                throw new IllegalStateException("can-command-session-closed-or-installed");
            installed = true;
            task =
                    worker.start(
                            new Runnable() {
                                @Override
                                public void run() {
                                    while (!closed && !Thread.currentThread().isInterrupted()) {
                                        try {
                                            step();
                                            Thread.sleep(registered ? 20L : 100L);
                                        } catch (InterruptedException interrupted) {
                                            Thread.currentThread().interrupt();
                                            return;
                                        } catch (Throwable failure) {
                                            AgentContractFailures.rethrowIfFatal(failure);
                                            failed("can-command-transport-unavailable", failure);
                                            try {
                                                Thread.sleep(200L);
                                            } catch (InterruptedException interrupted) {
                                                Thread.currentThread().interrupt();
                                                return;
                                            }
                                        }
                                    }
                                }
                            });
            if (closed) task.cancel();
        }
    }

    void step() throws Throwable {
        if (closed) return;
        long observedEpoch = channel.epoch();
        if (observedEpoch == 0) {
            registered = false;
            component = null;
            handledGrant = null;
            return;
        }
        if (observedEpoch != epoch) {
            epoch = observedEpoch;
            ownerSession = null;
            bootId = null;
            registered = false;
            readyAttempt = 0;
            observationAttempt = 0;
            handledGrant = null;
        }
        if (!registered) {
            Object observed = target.current();
            if (observed == null) {
                // P11: the OEM component is not discovered yet; at most one record per 2 s.
                if (absentProbe.admit(System.nanoTime()))
                    AgentDiagnostics.debug(
                            source,
                            "can.transport",
                            "target-absent",
                            "epoch",
                            epoch,
                            "observedAtBootMs",
                            AgentDiagnostics.bootTimeMs());
                return;
            }
            // Shared OEM receiver, not a helper-class static: generations wait for the same
            // actual invocation to finish without making the UI stop callback wait.
            synchronized (observed) {
                if (closed) return;
                component = observed;
                long now = System.nanoTime();
                if (readyAttempt == 0 || now - readyAttempt >= 500_000_000L) {
                    channel.ready(source, true);
                    readyAttempt = now;
                    // P11: the first readiness announcement of a pipe epoch is one fact.
                    if (readyLoggedEpoch != epoch) {
                        readyLoggedEpoch = epoch;
                        AgentDiagnostics.info(
                                source,
                                "can.transport",
                                "ready-sent",
                                "epoch",
                                epoch,
                                "observedAtBootMs",
                                AgentDiagnostics.bootTimeMs());
                    }
                }
            }
        }
        long now = System.nanoTime();
        if (registered && (observationAttempt == 0 || now - observationAttempt >= 500_000_000L)) {
            try {
                Observation observation;
                synchronized (component) {
                    if (closed) return;
                    observation = target.observe(component);
                }
                if (observation != null && observation.sampledBootMs > 0) {
                    channel.observe(
                            source,
                            observation.acc,
                            observation.state,
                            observation.value,
                            observation.sampledBootMs);
                }
            } catch (Throwable failure) {
                AgentContractFailures.rethrowIfFatal(failure);
                failed("can-observation-unavailable", failure);
            }
            observationAttempt = now;
        }
        String raw = channel.take(source);
        if (raw != null) consume(raw);
        String grant = channel.peek(source);
        if (grant == null) {
            handledGrant = null;
        } else if (!grant.equals(handledGrant)) {
            consume(grant);
        }
    }

    private void consume(String raw) throws Throwable {
        AgentCanCommands.Command command = AgentCanCommands.command(source, raw);
        if (command != null) handledGrant = raw;
        JSONObject outcome = new JSONObject(raw);
        String status = outcome.getString("status");
        if ("native-transport-registered".equals(status)) {
            JSONObject receipt = outcome.getJSONObject("receipt");
            if (receipt.getLong("pid") != pid)
                throw new IllegalArgumentException("can-command-target-pid-differs");
            if (ownerSession != null
                    && (!ownerSession.equals(receipt.getString("ownerSession"))
                            || !bootId.equals(receipt.getString("bootId"))))
                throw new IllegalArgumentException("can-command-owner-session-differs");
            ownerSession = receipt.getString("ownerSession");
            bootId = receipt.getString("bootId");
            boolean wasRegistered = registered;
            registered = receipt.getBoolean("available");
            if (registered && !wasRegistered) handledGrant = null;
            return;
        }
        if ("native-vehicle-observed".equals(status)) {
            if (registered && !outcome.getString("bootId").equals(bootId)) {
                throw new IllegalArgumentException("can-observation-boot-differs");
            }
            if ("can-observation-unavailable".equals(lastFailure)) {
                lastFailure = null;
                diagnostics.healthy();
            }
            return;
        }
        if ("unavailable".equals(status)) {
            registered = false;
            ownerSession = null;
            bootId = null;
            handledGrant = null;
            readyAttempt = System.nanoTime();
            return;
        }
        if (command == null || !registered) return;
        receive(command);
    }

    void receive(AgentCanCommands.Command command) throws Throwable {
        AgentCanCommands.Identity identity = command.identity;
        AgentCanCommands.Result replay = null;
        synchronized (lock) {
            if (closed
                    || !registered
                    || !source.equals(identity.source)
                    || !identity.ownerSession.equals(ownerSession)
                    || !identity.bootId.equals(bootId)) return;
            if (executing) return;
            if (active != null) {
                if (active.ownerSession.equals(identity.ownerSession)
                        && identity.commandId < active.commandId) return;
                if (active.commandId == identity.commandId
                        && active.ownerSession.equals(identity.ownerSession)) {
                    if (!active.equals(identity))
                        throw new IllegalArgumentException("can-command-identity-conflicts");
                    replay = terminal;
                } else if (executing) {
                    return;
                } else {
                    // A newer owner-issued identity supersedes a queued, uninvoked offer.
                    active = null;
                }
            }
            if (active == null) {
                if (command.phase != AgentCanCommands.Phase.OFFERED) return;
                active = identity;
                terminal = null;
            }
        }
        if (replay != null) {
            channel.report(identity, operation(replay));
            return;
        }
        if (command.phase == AgentCanCommands.Phase.OFFERED) {
            AgentDiagnostics.debug(
                    source,
                    "can.command",
                    "claim-requested",
                    "commandId",
                    identity.commandId,
                    "observedAtBootMs",
                    AgentDiagnostics.bootTimeMs());
            channel.report(identity, "claim");
            return;
        }
        if (command.phase == AgentCanCommands.Phase.CANCELLED) {
            complete(identity, AgentCanCommands.Result.CANCELLED);
            return;
        }
        Object observed = target.current();
        if (observed == null || observed != component) {
            registered = false;
            readyAttempt = 0;
            channel.ready(source, false);
            complete(identity, AgentCanCommands.Result.FAILED);
            return;
        }
        AgentCanCommands.Result result;
        synchronized (observed) {
            synchronized (lock) {
                if (closed || !active.equals(identity)) {
                    result = AgentCanCommands.Result.CANCELLED;
                } else if (channel.epoch() != epoch
                        || !AgentCanCommands.current(channel, source, identity)) {
                    // An unavailable grant is not evidence that this identity was cancelled.
                    // A later validated Execute may still perform its first invocation.
                    return;
                } else {
                    executing = true;
                    result = null;
                }
            }
            if (result == null) {
                try {
                    boolean valid;
                    try {
                        valid = target.valid(observed, identity);
                    } catch (Throwable failure) {
                        AgentContractFailures.rethrowIfFatal(failure);
                        valid = false;
                        failed("can-command-capability-unavailable", failure);
                    }
                    if (!valid) {
                        result = AgentCanCommands.Result.FAILED;
                    } else {
                        try {
                            AgentDiagnostics.debug(
                                    source,
                                    "can.command.invoke",
                                    "begin",
                                    "commandId",
                                    identity.commandId,
                                    "state",
                                    identity.state,
                                    "value",
                                    identity.value,
                                    "observedAtBootMs",
                                    AgentDiagnostics.bootTimeMs());
                            target.invoke(observed, identity);
                            result = AgentCanCommands.Result.ACCEPTED;
                        } catch (Throwable failure) {
                            result = AgentCanCommands.Result.UNKNOWN;
                            failed("can-command-execution-unknown", failure);
                            AgentContractFailures.rethrowIfFatal(failure);
                        }
                    }
                } finally {
                    synchronized (lock) {
                        executing = false;
                    }
                }
            }
        }
        complete(identity, result);
    }

    private void complete(AgentCanCommands.Identity identity, AgentCanCommands.Result result) {
        synchronized (lock) {
            if (active == null || !active.equals(identity)) return;
            terminal = result;
        }
        AgentDiagnostics.debug(
                source,
                "can.command.result",
                operation(result),
                "commandId",
                identity.commandId,
                "state",
                identity.state,
                "value",
                identity.value,
                "observedAtBootMs",
                AgentDiagnostics.bootTimeMs());
        channel.report(identity, operation(result));
        if (result == AgentCanCommands.Result.ACCEPTED && lastFailure != null) {
            lastFailure = null;
            diagnostics.healthy();
        }
    }

    private static String operation(AgentCanCommands.Result result) {
        return result.name().toLowerCase(java.util.Locale.ROOT);
    }

    private void failed(String reason, Throwable failure) {
        if (closed || reason.equals(lastFailure)) return;
        lastFailure = reason;
        diagnostics.failure(reason, failure);
    }

    @Override
    public void close() {
        AgentScheduler.Task owned;
        synchronized (lock) {
            closed = true;
            owned = task;
            task = null;
        }
        if (owned != null) owned.cancel();
        channel.ready(source, false);
        synchronized (lock) {
            if (executing) throw new IllegalStateException("can-command-execution-pending");
        }
    }

    static Object discover(
            Method currentThread,
            Field services,
            Class<?> serviceType,
            Field component,
            Class<?> componentType)
            throws ReflectiveOperationException {
        Object owner = currentThread.invoke(null);
        if (owner == null) return null;
        Object collection = services.get(owner);
        if (!(collection instanceof Map)) return null;
        Object selected = null;
        for (Object value : ((Map<?, ?>) collection).values()) {
            if (!serviceType.isInstance(value)) continue;
            if (selected != null && selected != value)
                throw new IllegalStateException("can-service-instance-ambiguous");
            selected = value;
        }
        if (selected == null) return null;
        Object actual = component.get(selected);
        return actual != null && componentType.isInstance(actual) ? actual : null;
    }

    static final class BoundTarget implements Target {
        private static final int NULL_RECORDS = 5;
        private static final long NULL_INTERVAL_NS = 2_000_000_000L;
        private final String source;
        private final AgentScheduler scheduler;
        private final AgentContractBinding binding;
        private final Map<String, State> states;
        private final Method setter, getter, currentThread, accGetter;
        private final Field services, component;
        private final Class<?> serviceType;
        // P11: an OEM read outside the reportable range; five at once, then one per 2 s.
        private final AgentProbeCadence nullProbe =
                new AgentProbeCadence(NULL_RECORDS, NULL_INTERVAL_NS);

        BoundTarget(
                String source,
                AgentScheduler scheduler,
                AgentContractBinding binding,
                Map<String, State> states) {
            if (source == null
                    || scheduler == null
                    || binding == null
                    || states == null
                    || states.isEmpty())
                throw new IllegalArgumentException("can-command-capability-required");
            this.source = source;
            this.scheduler = scheduler;
            this.binding = binding;
            this.states = Collections.unmodifiableMap(new LinkedHashMap<>(states));
            setter = binding.method("command-set");
            getter = binding.method("command-get");
            accGetter = binding.method("command-acc");
            currentThread = binding.method("command-current-thread");
            services = binding.field("command-services");
            component = binding.field("command-component");
            serviceType = binding.type("command-service");
            if (accGetter.getReturnType() != Integer.TYPE
                    || Modifier.isStatic(accGetter.getModifiers())
                    || accGetter.getParameterTypes().length != 0
                    || setter.getReturnType() != Void.TYPE
                    || Modifier.isStatic(setter.getModifiers())
                    || setter.getParameterTypes().length != 2
                    || setter.getParameterTypes()[1] != Integer.TYPE
                    || Modifier.isStatic(getter.getModifiers())
                    || getter.getReturnType() != Integer.TYPE
                    || getter.getParameterTypes().length != 1
                    || getter.getParameterTypes()[0] != setter.getParameterTypes()[0]
                    || !Modifier.isStatic(currentThread.getModifiers())
                    || currentThread.getParameterTypes().length != 0
                    || Modifier.isStatic(services.getModifiers())
                    || !services.getDeclaringClass().isAssignableFrom(currentThread.getReturnType())
                    || !Map.class.isAssignableFrom(services.getType())
                    || Modifier.isStatic(component.getModifiers())
                    || !component.getDeclaringClass().isAssignableFrom(serviceType))
                throw new IllegalArgumentException("can-command-capability-shape-differs");
            for (Map.Entry<String, State> entry : this.states.entrySet()) {
                if (entry.getKey() == null
                        || !entry.getKey().matches("[A-Z][A-Z0-9_]{0,95}")
                        || !Modifier.isStatic(
                                binding.field(entry.getValue().binding).getModifiers()))
                    throw new IllegalArgumentException("can-command-state-capability-differs");
            }
        }

        @Override
        public Object current() {
            final AtomicReference<Object> result = new AtomicReference<>();
            scheduler.runOnMainThreadAndWait(
                    new Runnable() {
                        @Override
                        public void run() {
                            try {
                                result.set(
                                        discover(
                                                currentThread,
                                                services,
                                                serviceType,
                                                component,
                                                setter.getDeclaringClass()));
                            } catch (ReflectiveOperationException failure) {
                                throw new IllegalStateException(
                                        "can-service-instance-unavailable", failure);
                            }
                        }
                    });
            return result.get();
        }

        @Override
        public Observation observe(Object actual) throws Throwable {
            long sampled = AgentDiagnostics.bootTimeMs();
            int acc = (Integer) accGetter.invoke(actual);
            if (acc < 0 || acc > 2 || states.size() != 1) {
                observeNull(acc, -1, acc < 0 || acc > 2 ? "acc-range" : "states");
                return null;
            }
            Map.Entry<String, State> state = states.entrySet().iterator().next();
            Object symbol = binding.field(state.getValue().binding).get(null);
            int value = (Integer) getter.invoke(actual, symbol);
            int maximum = "IVI_SOC_MODESET".equals(state.getKey()) ? 7 : 2;
            if (value < 1 || value > maximum) {
                observeNull(acc, value, "value-range");
                return null;
            }
            return new Observation(acc, state.getKey(), value, sampled);
        }

        /** P11: what the OEM read returned outside the reportable range, never its text. */
        private void observeNull(int acc, int value, String reason) {
            if (!nullProbe.admit(System.nanoTime())) return;
            AgentDiagnostics.debug(
                    source,
                    "can.transport",
                    "observe-null",
                    "reason",
                    reason,
                    "acc",
                    acc,
                    "value",
                    value,
                    "observedAtBootMs",
                    AgentDiagnostics.bootTimeMs());
        }

        @Override
        public boolean valid(Object actual, AgentCanCommands.Identity identity) throws Throwable {
            State state = states.get(identity.state);
            if (state == null
                    || !state.allows(identity.value)
                    || !binding.revalidate().sameContract()) return false;
            Object symbol = binding.field(state.binding).get(null);
            return getter.getDeclaringClass().isInstance(actual)
                    && setter.getParameterTypes()[0].isInstance(symbol);
        }

        @Override
        public void invoke(Object actual, AgentCanCommands.Identity identity) throws Throwable {
            Object symbol = binding.field(states.get(identity.state).binding).get(null);
            try {
                setter.invoke(actual, symbol, identity.value);
            } catch (InvocationTargetException failure) {
                throw failure.getCause() == null ? failure : failure.getCause();
            }
        }
    }
}
