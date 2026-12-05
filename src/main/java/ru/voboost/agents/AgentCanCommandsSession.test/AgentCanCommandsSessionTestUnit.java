package ru.voboost.agents;

import static org.junit.jupiter.api.Assertions.*;
import static ru.voboost.agents.AgentCanCommandsTestUnit.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class AgentCanCommandsSessionTestUnit {
    static final class Channel implements AgentCanCommands.Channel {
        volatile long epoch = 7;
        volatile String latest;
        final ConcurrentLinkedQueue<String> deliveries = new ConcurrentLinkedQueue<>();
        final List<String> reports =
                java.util.Collections.synchronizedList(new ArrayList<String>());
        final AtomicInteger ready = new AtomicInteger();
        final AtomicInteger observations = new AtomicInteger();

        public long epoch() {
            return epoch;
        }

        public String take(String source) {
            return deliveries.poll();
        }

        public String peek(String source) {
            return latest;
        }

        public boolean ready(String source, boolean available) {
            if (available) ready.incrementAndGet();
            return true;
        }

        public boolean observe(
                String source, int acc, String state, int value, long sampledBootMs) {
            assertEquals(SOURCE, source);
            assertEquals(2, acc);
            assertEquals("IVI_SOC_MODESET", state);
            assertEquals(2, value);
            assertTrue(sampledBootMs > 0);
            observations.incrementAndGet();
            return true;
        }

        public boolean report(AgentCanCommands.Identity identity, String operation) {
            reports.add(identity.commandId + ":" + operation);
            return true;
        }

        void publish(String phase, long id, int value) throws Exception {
            latest = command(phase, id, value);
            deliveries.add(latest);
        }

        long count(String value) {
            return reports.stream().filter(value::equals).count();
        }
    }

    static final class Target implements AgentCanCommandsSession.Target {
        volatile Object component = new Object();
        volatile boolean valid = true;
        volatile Runnable onCurrent, onInvoke;
        final AtomicInteger calls = new AtomicInteger();
        Throwable invokeFailure, validationFailure, observationFailure;
        AgentCanCommandsSession.Observation observation;

        public Object current() {
            Runnable action = onCurrent;
            if (action != null) action.run();
            return component;
        }

        public AgentCanCommandsSession.Observation observe(Object component) throws Throwable {
            if (observationFailure != null) throw observationFailure;
            return observation;
        }

        public boolean valid(Object component, AgentCanCommands.Identity identity)
                throws Throwable {
            if (validationFailure != null) throw validationFailure;
            return valid
                    && "IVI_SOC_MODESET".equals(identity.state)
                    && (identity.value == 2 || identity.value == 5);
        }

        public void invoke(Object component, AgentCanCommands.Identity identity) throws Throwable {
            calls.incrementAndGet();
            Runnable action = onInvoke;
            if (action != null) action.run();
            if (invokeFailure != null) throw invokeFailure;
        }
    }

    static final class Fixture {
        final Channel channel = new Channel();
        final Target target = new Target();
        final AtomicInteger faults = new AtomicInteger();
        final AgentCanCommandsSession session;

        Fixture() throws Throwable {
            this(null);
        }

        Fixture(Object component) throws Throwable {
            if (component != null) target.component = component;
            session =
                    new AgentCanCommandsSession(
                            SOURCE,
                            20,
                            target,
                            new AgentCanCommandsSession.Worker() {
                                public AgentScheduler.Task start(Runnable action) {
                                    return new AgentScheduler.Task() {
                                        public void cancel() {}
                                    };
                                }
                            },
                            channel,
                            new AgentCanCommandsSession.Diagnostics() {
                                public void failure(String reason, Throwable failure) {
                                    faults.incrementAndGet();
                                }

                                public void healthy() {}
                            });
            session.install();
            register();
        }

        void register() throws Throwable {
            JSONObject receipt =
                    new JSONObject()
                            .put("ownerSession", OWNER)
                            .put("bootId", BOOT)
                            .put("source", SOURCE)
                            .put("pid", 20)
                            .put("endpointEpoch", 9)
                            .put("available", true);
            channel.deliveries.add(
                    new JSONObject()
                            .put("status", "native-transport-registered")
                            .put("receipt", receipt)
                            .toString());
            session.step();
        }

        void offer(long id) throws Throwable {
            channel.publish("offered", id, 5);
            session.step();
        }

        void execute(long id) throws Throwable {
            channel.publish("execute", id, 5);
            session.step();
        }
    }

    @Test
    void anOfferOnlyClaimsAndExecutionIsExactlyOnceAcrossRepeatedDeliveries() throws Throwable {
        Fixture f = new Fixture();
        f.offer(1);
        assertEquals(0, f.target.calls.get());
        assertEquals(1, f.channel.count("1:claim"));
        f.execute(1);
        assertEquals(1, f.target.calls.get());
        assertEquals(1, f.channel.count("1:accepted"));
        f.execute(1);
        assertEquals(1, f.target.calls.get());
        assertEquals(2, f.channel.count("1:accepted"));
    }

    @Test
    void idlePeekDoesNotFloodClaimsButExplicitRedeliveryCanRecoverALostClaim() throws Throwable {
        Fixture f = new Fixture();
        f.offer(1);
        for (int i = 0; i < 20; i++) f.session.step();
        assertEquals(1, f.channel.count("1:claim"));
        f.channel.publish("offered", 1, 5);
        f.session.step();
        assertEquals(2, f.channel.count("1:claim"));
        assertEquals(0, f.target.calls.get());
    }

    @Test
    void executeWithoutAnOfferAndForeignSessionCannotInvokeTheSetter() throws Throwable {
        Fixture f = new Fixture();
        f.execute(1);
        assertEquals(0, f.target.calls.get());
        f.offer(2);
        JSONObject foreign = new JSONObject(command("execute", 2, 5));
        foreign.getJSONObject("command")
                .getJSONObject("identity")
                .put("ownerSession", "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
        f.channel.latest = foreign.toString();
        f.channel.deliveries.add(f.channel.latest);
        f.session.step();
        assertEquals(0, f.target.calls.get());
    }

    @Test
    void queuedCancellationIsTerminalAndALateExecuteCannotResurrectIt() throws Throwable {
        Fixture f = new Fixture();
        f.offer(1);
        f.channel.publish("cancelled", 1, 5);
        f.session.step();
        f.execute(1);
        assertEquals(0, f.target.calls.get());
        assertEquals(2, f.channel.count("1:cancelled"));
    }

    @Test
    void temporaryMissingGrantDoesNotPoisonAnOtherwiseUnexecutedIdentity() throws Throwable {
        Fixture f = new Fixture();
        f.offer(1);
        f.channel.deliveries.add(command("execute", 1, 5));
        f.channel.latest = null;
        f.session.step();
        assertEquals(0, f.target.calls.get());
        assertEquals(0, f.channel.count("1:cancelled"));
        f.execute(1);
        assertEquals(1, f.target.calls.get());
    }

    @Test
    void aGrantChangeWhileWaitingForTheComponentCannotExecuteTheOldChoice() throws Throwable {
        Fixture f = new Fixture();
        f.offer(1);
        f.target.onCurrent =
                new Runnable() {
                    public void run() {
                        try {
                            f.channel.latest = command("cancelled", 1, 5);
                        } catch (Exception error) {
                            throw new AssertionError(error);
                        }
                    }
                };
        f.execute(1);
        assertEquals(0, f.target.calls.get());
    }

    @Test
    void anOldCorrelatedReportDoesNotHideANewerGrant() throws Throwable {
        Fixture f = new Fixture();
        f.offer(1);
        f.execute(1);
        f.channel.latest = command("offered", 2, 5);
        f.channel.deliveries.add(
                new JSONObject()
                        .put("status", "native-command-reported")
                        .put("identity", identity(1, 5))
                        .put("result", "accepted")
                        .toString());
        f.session.step();
        assertEquals(1, f.channel.count("2:claim"));
        assertEquals(1, f.target.calls.get());
    }

    @Test
    void capabilityFailureIsKnownNotInvokedButASetterExceptionIsUnknownAndNotReplayed()
            throws Throwable {
        Fixture rejected = new Fixture();
        rejected.target.validationFailure = new IllegalStateException("missing method");
        rejected.offer(1);
        rejected.execute(1);
        assertEquals(0, rejected.target.calls.get());
        assertEquals(1, rejected.channel.count("1:failed"));
        Fixture partial = new Fixture();
        partial.target.invokeFailure = new IllegalStateException("after possible effect");
        partial.offer(1);
        partial.execute(1);
        partial.execute(1);
        assertEquals(1, partial.target.calls.get());
        assertEquals(2, partial.channel.count("1:unknown"));
    }

    @Test
    void closeCancelsQueuedExecutionWithoutWaitingOnTheComponentMonitor() throws Throwable {
        Fixture f = new Fixture();
        f.offer(1);
        f.session.close();
        f.execute(1);
        assertEquals(0, f.target.calls.get());
    }

    @Test
    void closeRetainsRealInFlightDebtAndANewReadyBarrierWaitsOnTheSameOemReceiver()
            throws Throwable {
        Fixture f = new Fixture();
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        f.target.onInvoke =
                new Runnable() {
                    public void run() {
                        entered.countDown();
                        try {
                            assertTrue(release.await(2, TimeUnit.SECONDS));
                        } catch (InterruptedException failure) {
                            throw new AssertionError(failure);
                        }
                    }
                };
        f.offer(1);
        f.channel.publish("execute", 1, 5);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread executing =
                new Thread(
                        new Runnable() {
                            public void run() {
                                try {
                                    f.session.step();
                                } catch (Throwable error) {
                                    failure.set(error);
                                }
                            }
                        });
        executing.start();
        assertTrue(entered.await(1, TimeUnit.SECONDS));
        assertThrows(IllegalStateException.class, f.session::close);
        assertEquals(0, f.channel.count("1:cancelled"));
        CountDownLatch replacementDiscovery = new CountDownLatch(1);
        Target replacementTarget = new Target();
        replacementTarget.component = f.target.component;
        replacementTarget.onCurrent =
                new Runnable() {
                    public void run() {
                        replacementDiscovery.countDown();
                    }
                };
        Channel replacementChannel = new Channel();
        AgentCanCommandsSession replacement =
                new AgentCanCommandsSession(
                        SOURCE,
                        20,
                        replacementTarget,
                        new AgentCanCommandsSession.Worker() {
                            public AgentScheduler.Task start(Runnable action) {
                                return new AgentScheduler.Task() {
                                    public void cancel() {}
                                };
                            }
                        },
                        replacementChannel,
                        new AgentCanCommandsSession.Diagnostics() {
                            public void failure(String reason, Throwable error) {
                                failure.set(error);
                            }

                            public void healthy() {}
                        });
        replacement.install();
        Thread ready =
                new Thread(
                        new Runnable() {
                            public void run() {
                                try {
                                    replacement.step();
                                } catch (Throwable error) {
                                    failure.set(error);
                                }
                            }
                        });
        ready.start();
        assertTrue(replacementDiscovery.await(1, TimeUnit.SECONDS));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
        while (ready.getState() != Thread.State.BLOCKED && System.nanoTime() < deadline)
            Thread.yield();
        assertEquals(Thread.State.BLOCKED, ready.getState());
        assertEquals(0, replacementChannel.ready.get());
        release.countDown();
        executing.join(1000);
        ready.join(1000);
        assertFalse(executing.isAlive());
        assertFalse(ready.isAlive());
        assertNull(failure.get());
        assertEquals(1, replacementChannel.ready.get());
        assertEquals(1, f.channel.count("1:accepted"));
        assertDoesNotThrow(f.session::close);
        replacement.close();
    }

    @Test
    void wrongRevisionForTheSameCommandCannotReuseItsAcceptedIdentity() throws Throwable {
        Fixture f = new Fixture();
        f.offer(1);
        JSONObject conflict = new JSONObject(command("execute", 1, 5));
        conflict.getJSONObject("command").getJSONObject("identity").put("revision", 4);
        f.channel.latest = conflict.toString();
        f.channel.deliveries.add(f.channel.latest);
        assertThrows(IllegalArgumentException.class, f.session::step);
        assertEquals(0, f.target.calls.get());
    }

    @Test
    void ownerRestartWithoutPipeEpochChangeRequiresFreshRegistrationAndRejectsTheOldOwner()
            throws Throwable {
        Fixture f = new Fixture();
        f.offer(1);
        f.channel.latest = null;
        f.channel.deliveries.add("{\"status\":\"unavailable\"}");
        f.session.step();
        String nextOwner = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
        JSONObject receipt =
                new JSONObject()
                        .put("ownerSession", nextOwner)
                        .put("bootId", BOOT)
                        .put("source", SOURCE)
                        .put("pid", 20)
                        .put("endpointEpoch", 9)
                        .put("available", true);
        f.channel.deliveries.add(
                new JSONObject()
                        .put("status", "native-transport-registered")
                        .put("receipt", receipt)
                        .toString());
        f.session.step();
        for (String phase : new String[] {"offered", "execute"}) {
            JSONObject body = new JSONObject(command(phase, 1, 5));
            body.getJSONObject("command").getJSONObject("identity").put("ownerSession", nextOwner);
            f.channel.latest = body.toString();
            f.channel.deliveries.add(f.channel.latest);
            f.session.step();
        }
        assertEquals(1, f.target.calls.get());
        f.execute(1);
        assertEquals(1, f.target.calls.get());
    }

    @Test
    void unavailableDoesNotFloodReadinessOrDiscardACompletedIdentity() throws Throwable {
        Fixture f = new Fixture();
        f.offer(1);
        f.execute(1);
        f.channel.latest = null;
        f.channel.deliveries.add("{\"status\":\"unavailable\"}");
        f.session.step();
        for (int i = 0; i < 20; i++) f.session.step();
        assertEquals(1, f.channel.ready.get());
        f.register();
        f.execute(1);
        assertEquals(1, f.target.calls.get());
        assertEquals(2, f.channel.count("1:accepted"));
    }

    static final class Activity {
        static Activity current;
        public Map<String, Object> services = new LinkedHashMap<>();

        public static Activity current() {
            return current;
        }
    }

    static final class Service {
        public Object component;
    }

    @Test
    void discoveryReadsTheActualServiceAndRejectsAmbiguousOrMissingComponents() throws Exception {
        Activity.current = new Activity();
        Service service = new Service();
        service.component = new Object();
        Activity.current.services.put("one", service);
        java.lang.reflect.Method current = Activity.class.getMethod("current");
        java.lang.reflect.Field services = Activity.class.getField("services"),
                component = Service.class.getField("component");
        assertSame(
                service.component,
                AgentCanCommandsSession.discover(
                        current, services, Service.class, component, Object.class));
        Activity.current.services.put("same alias", service);
        assertSame(
                service.component,
                AgentCanCommandsSession.discover(
                        current, services, Service.class, component, Object.class));
        Activity.current.services.put("other", new Service());
        assertThrows(
                IllegalStateException.class,
                () ->
                        AgentCanCommandsSession.discover(
                                current, services, Service.class, component, Object.class));
        Activity.current.services.clear();
        assertNull(
                AgentCanCommandsSession.discover(
                        current, services, Service.class, component, Object.class));
        Activity.current = null;
        assertNull(
                AgentCanCommandsSession.discover(
                        current, services, Service.class, component, Object.class));
    }

    static final class Symbol {
        public static final Symbol MODE = new Symbol();
    }

    @Test
    void publishesCurrentObservationWithoutInvokingACommandOrFlooding() throws Throwable {
        Fixture f = new Fixture();
        f.target.observation =
                new AgentCanCommandsSession.Observation(2, "IVI_SOC_MODESET", 2, 100);
        f.session.step();
        assertEquals(1, f.channel.observations.get());
        for (int i = 0; i < 10; i++) f.session.step();
        assertEquals(1, f.channel.observations.get());
        assertEquals(0, f.target.calls.get());
        f.session.close();
        f.session.step();
        assertEquals(1, f.channel.observations.get());
    }

    @Test
    void observationFailureDoesNotBlockAnExplicitCommand() throws Throwable {
        Fixture f = new Fixture();
        f.target.observationFailure = new IllegalStateException("OEM read temporarily unavailable");
        f.offer(1);
        f.execute(1);
        assertEquals(1, f.target.calls.get());
        assertEquals(1, f.channel.count("1:accepted"));
    }

    static final class WrongComponent {
        public int set(Symbol symbol, int value) {
            return value;
        }
    }

    static final class Component {
        Symbol state;
        int value;

        public int acc() {
            return 2;
        }

        public int get(Symbol symbol) {
            return value;
        }

        public void set(Symbol symbol, int next) {
            state = symbol;
            value = next;
        }
    }

    @Test
    void boundTargetUsesTheActualComponentAndExactOemSymbol() throws Throwable {
        Map<String, Object> handles = new LinkedHashMap<>();
        handles.put("command-set", Component.class.getMethod("set", Symbol.class, int.class));
        handles.put("command-get", Component.class.getMethod("get", Symbol.class));
        handles.put("command-acc", Component.class.getMethod("acc"));
        handles.put("command-current-thread", Activity.class.getMethod("current"));
        handles.put("command-services", Activity.class.getField("services"));
        handles.put("command-component", Service.class.getField("component"));
        handles.put("command-service", Service.class);
        handles.put("command-state", Symbol.class.getField("MODE"));
        AgentContractBinding binding =
                new AgentContractBinding(
                        null, null, null, new AgentContractResolvedBindings(handles));
        AgentScheduler scheduler =
                new AgentScheduler() {
                    @Override
                    public void runOnMainThreadAndWait(Runnable action) {
                        action.run();
                    }
                };
        Map<String, AgentCanCommandsSession.State> states = new LinkedHashMap<>();
        states.put("IVI_SOC_MODESET", new AgentCanCommandsSession.State("command-state", 2, 5));
        AgentCanCommandsSession.BoundTarget target =
                new AgentCanCommandsSession.BoundTarget(SOURCE, scheduler, binding, states);
        Map<String, Object> wrong = new LinkedHashMap<>(handles);
        wrong.put("command-set", WrongComponent.class.getMethod("set", Symbol.class, int.class));
        AgentContractBinding wrongBinding =
                new AgentContractBinding(
                        null, null, null, new AgentContractResolvedBindings(wrong));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new AgentCanCommandsSession.BoundTarget(
                                SOURCE, scheduler, wrongBinding, states));
        Activity.current = new Activity();
        Service service = new Service();
        Component actual = new Component();
        service.component = actual;
        Activity.current.services.put("canbus", service);
        try {
            assertSame(actual, target.current());
            AgentCanCommands.Identity identity =
                    AgentCanCommands.command(SOURCE, command("execute", 1, 5)).identity;
            target.invoke(actual, identity);
            assertSame(Symbol.MODE, actual.state);
            assertEquals(5, actual.value);
            AgentCanCommands.Identity disallowed =
                    AgentCanCommands.command(SOURCE, command("execute", 2, 3)).identity;
            assertFalse(target.valid(actual, disallowed));
            // P11: an out-of-range OEM read reports what it returned, five records at once.
            actual.value = 0;
            try (Records records = new Records()) {
                for (int i = 0; i < 1000; i++) assertNull(target.observe(actual));
                List<Object[]> unreadable = records.probes("observe-null");
                assertTrue(
                        unreadable.size() >= 5 && unreadable.size() <= 6, "" + unreadable.size());
                JSONObject fields = Records.record(unreadable.get(0)).getJSONObject("fields");
                assertEquals("value-range", fields.getString("reason"));
                assertEquals(2, fields.getInt("acc"));
                assertEquals(0, fields.getInt("value"));
                assertTrue(
                        records.levels("observe-null")
                                .equals(Collections.nCopies(unreadable.size(), AgentLog.DEBUG)));
                actual.value = 5;
                assertEquals(5, target.observe(actual).value);
                assertEquals(unreadable.size(), records.probes("observe-null").size());
            }
        } finally {
            Activity.current = null;
        }
    }

    /** Captures every agent log line while a test owns the sink. */
    static final class Records implements AutoCloseable {
        private final List<Object[]> entries =
                Collections.synchronizedList(new ArrayList<Object[]>());

        Records() {
            AgentLog.setSinkForTest(
                    new AgentLog.Sink() {
                        @Override
                        public void write(
                                long timestampMs, int level, String agent, String message) {
                            entries.add(new Object[] {level, message});
                        }
                    });
        }

        @Override
        public void close() {
            AgentLog.setSinkForTest(null);
        }

        /** The transport probes with `outcome`, each as its level and decoded record. */
        List<Object[]> probes(String outcome) throws Exception {
            List<Object[]> found = new ArrayList<>();
            synchronized (entries) {
                for (Object[] entry : entries) {
                    String message = (String) entry[1];
                    if (!message.startsWith(AgentDiagnostics.PREFIX)) continue;
                    JSONObject record =
                            new JSONObject(message.substring(AgentDiagnostics.PREFIX.length()));
                    if ("can.transport".equals(record.optString("event"))
                            && outcome.equals(record.optString("outcome")))
                        found.add(new Object[] {entry[0], record});
                }
            }
            return found;
        }

        List<Integer> levels(String outcome) throws Exception {
            List<Integer> found = new ArrayList<>();
            for (Object[] probe : probes(outcome)) found.add((Integer) probe[0]);
            return found;
        }

        static JSONObject record(Object[] probe) {
            return (JSONObject) probe[1];
        }
    }

    @Test
    void anAbsentTargetIsOneDebugRecordPerTwoSeconds() throws Throwable {
        // P11: a thousand steps while the OEM component is missing stay at the first record.
        Fixture f = new Fixture();
        try (Records records = new Records()) {
            f.channel.epoch = 8;
            f.target.component = null;
            for (int i = 0; i < 1000; i++) f.session.step();
            List<Object[]> absent = records.probes("target-absent");
            assertTrue(absent.size() >= 1 && absent.size() <= 2, "" + absent.size());
            JSONObject first = Records.record(absent.get(0));
            assertEquals(8, first.getJSONObject("fields").getLong("epoch"));
            assertEquals(SOURCE, first.getString("agent"));
            assertEquals(
                    Collections.nCopies(absent.size(), AgentLog.DEBUG),
                    records.levels("target-absent"));
            assertTrue(records.probes("ready-sent").isEmpty());
        }
    }

    @Test
    void theFirstReadinessOfEachPipeEpochIsOneInfoRecord() throws Throwable {
        // P11: the dispatch-to-readiness gap is anchored once per pipe epoch.
        try (Records records = new Records()) {
            Fixture f = new Fixture();
            for (int i = 0; i < 20; i++) f.session.step();
            f.channel.epoch = 9;
            f.session.step();
            for (int i = 0; i < 20; i++) f.session.step();
            List<Object[]> ready = records.probes("ready-sent");
            assertEquals(2, ready.size());
            assertEquals(7, Records.record(ready.get(0)).getJSONObject("fields").getLong("epoch"));
            assertEquals(9, Records.record(ready.get(1)).getJSONObject("fields").getLong("epoch"));
            assertEquals(Collections.nCopies(2, AgentLog.INFO), records.levels("ready-sent"));
            assertTrue(records.probes("target-absent").isEmpty());
        }
    }
}
